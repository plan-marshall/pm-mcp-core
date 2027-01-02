/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.experimental.UtilityClass;

/**
 * The digest of a project's git metadata (PM-WATCH-JOB-48): the bytes of the git directory's config and of every file it
 * includes, every regular file of its hook directory with its mode, and the bytes of the link file and of the
 * administration files ({@code gitdir}, {@code commondir}, {@code config.worktree}) of every linked worktree.
 * <p>
 * {@code HEAD}, the index, refs, logs, objects and the tracked source stay out, because a server {@code git} job changes
 * them legitimately. The include scan takes the {@code include.path} and {@code includeIf.*.path} rows the configuration
 * listing returns and resolves them against the file that names them, so no second reader of git's grammar decides which
 * file is included; it follows them to a fixed bound.
 * <p>
 * The digest is read-only: it reads files, never writes or repairs one, starts no process and stores the part names with
 * their digests, never the file contents. The configuration listing is the exception to "starts no process": it has git
 * itself list the text of every configuration file and of every file they include, so the rows are git's reading and not
 * a second parser's. An input that exists but cannot be
 * read, an include cycle and a bound exceeded are the fail-closed part {@link #UNREADABLE}: an unreadable metadata tree is
 * a difference, never a pass. A
 * linked worktree whose directory was removed before {@code git worktree prune} is the opposite, a recorded and
 * tolerated state: the skipped record is named with its reason and contributes no part and no failure, because the
 * product creates and removes item worktrees (ADR {@code runtime-job/026}).
 * <p>
 * Specification: {@code doc/specification/job-runtime/02-confinement-and-environment.adoc} (Git Metadata); watch
 * {@code doc/implementation-watch/job-runtime.adoc} ({@code PM-WATCH-JOB-48}).
 *
 * @since 0.1
 */
@UtilityClass
public final class GitMetadataDigest {

    /** The part of a fail-closed digest: an input that could not be read, a cycle or a bound exceeded. */
    public static final String UNREADABLE = "unreadable";

    /**
     * The separator between a configuration file's part name and the name of one of its entries: the advance reads the
     * entries a {@code push} wrote from the file's own entry set, so a part a worker wrote stays a difference.
     */
    static final String ENTRY = "#";

    /** How deep an include chain is followed, the bound git itself applies to a running process. */
    static final int MAX_INCLUDE_DEPTH = 10;

    private static final String GITDIR_PREFIX = "gitdir:";
    private static final String CONFIG = "config";
    private static final String CONFIG_WORKTREE = "config.worktree";
    private static final String HOOKS = "hooks";
    private static final String WORKTREES = "worktrees";
    private static final String BRANCH = "branch";
    private static final String REMOTE = "remote";
    private static final String URL = "url";
    private static final String MERGE = "merge";
    private static final String INCLUDE = "include";
    private static final String INCLUDE_IF = "includeif";
    private static final String PATH = "path";

    /** The administration files of a linked worktree that are digested when they exist. */
    static final List<String> ADMINISTRATION_FILES = List.of("gitdir", "commondir", CONFIG_WORKTREE);

    /** The entry that digests the order of the rows a {@code push} does not write, one per configuration file. */
    private static final String ORDER = "order";

    /** Largest metadata input the digest reads; a larger file is fail-closed rather than read. */
    static final long MAX_INPUT_BYTES = 8L * 1024 * 1024;

    /** How many include files one digest may visit; a larger traversal is fail-closed. */
    private static final int MAX_INCLUDE_FILES = 1024;

    /** How many rows one configuration file may contribute; a larger text is fail-closed rather than read. */
    static final int MAX_ENTRIES = 100_000;

    /** The prefix of a value git expands itself, which this scan cannot resolve. */
    private static final String PREFIX_FUNCTION = "%(";

    /**
     * Digests the git metadata of a project.
     *
     * @param projectRoot the canonical enrolled project root
     * @return the part names with the digest of their bytes, sorted; empty for a project without git
     */
    public static SortedMap<String, String> of(Path projectRoot) {
        return of(projectRoot, _ -> false);
    }

    /**
     * Digests the git metadata of a project in which this process creates or removes a worktree meanwhile.
     *
     * @param projectRoot the canonical enrolled project root
     * @param changing    whether a part belongs to such a worktree, asked after the files were read: one that cannot be
     *                    read is then no failure, since git writes and deletes these files one by one
     * @return as {@link #of(Path)}
     */
    static SortedMap<String, String> of(Path projectRoot, Predicate<String> changing) {
        Objects.requireNonNull(projectRoot, "projectRoot");
        var root = projectRoot.toAbsolutePath().normalize();
        var paths = GitMetadataPaths.of(root);
        var parts = new TreeMap<String, String>();
        var failures = new TreeSet<String>();
        for (var refusal : paths.refused()) {
            failures.add(name(root, refusal.path()));
        }
        // a skipped worktree record is no part of the digest: the tree it names goes unread. A record whose target was
        // removed before `git worktree prune` is a recorded, tolerated state (the product creates and removes item
        // worktrees, and the advance drops the removed worktree's parts); a record that cannot be read stays
        // fail-closed in every case rather than only when no git directory resolves. The one exception is the record of a
        // tree that is being created anew, which git writes and deletes file by file
        for (var skipped : paths.skipped()) {
            if (!GitMetadataPaths.TARGET_MISSING.equals(skipped.reason()) && !isBeingRenewed(root, skipped.path())) {
                failures.add(name(root, skipped.path()));
            }
        }
        var gitDirectory = paths.gitDirectory();
        if (gitDirectory == null) {
            return failed(parts, failures);
        }
        if (!Files.isDirectory(gitDirectory, LinkOption.NOFOLLOW_LINKS)) {
            // a git file that names no directory leaves the tree unreadable, never an empty digest to baseline
            failures.add(name(root, gitDirectory));
            return failed(parts, failures);
        }
        var inclusion = new Inclusion(root, parts, failures, new TraversalBudget());
        digestConfiguration(inclusion, gitDirectory);
        hooks(root, gitDirectory.resolve(HOOKS), parts, failures);
        digestLinkFiles(inclusion, paths.linkFiles());
        digestAdministrations(inclusion, gitDirectory);
        var refused = paths.refused().stream().map(refusal -> name(root, refusal.path())).toList();
        failures.removeIf(name -> !refused.contains(name) && changing.test(name));
        failClosed(parts, failures);
        return parts;
    }

    /**
     * @param pointer the {@code gitdir} file of a worktree record
     * @return whether it belongs to a tree whose renewal has begun and is not over: its note is written before the first
     *         change and deleted after the last ({@link de.planmarshall.core.spi.TreeRenewalPort})
     */
    private static boolean isBeingRenewed(Path root, Path pointer) {
        var trees = root.resolve(OccupiedTrees.WORKTREES);
        try (var notes = Files.list(trees.resolveSibling("renewals"))) {
            return notes.anyMatch(note -> TreePreparation.isEntryOf(pointer.getParent(),
                    trees.resolve(note.getFileName())));
        } catch (IOException | UncheckedIOException _) {
            return false;
        }
    }

    /**
     * One digest's include traversal: the parts it fills, its failures, the targets on the path currently followed (the
     * cycle check), the targets already completed (a shared include is read once) and the aggregate
     * {@link TraversalBudget}.
     */
    private static final class Inclusion {

        private final Path root;
        private final SortedMap<String, String> parts;
        private final Set<String> failures;
        private final Set<Path> active = new HashSet<>();
        private final Set<Path> completed = new HashSet<>();
        private final TraversalBudget budget;

        Inclusion(Path root, SortedMap<String, String> parts, Set<String> failures, TraversalBudget budget) {
            this.root = root;
            this.parts = parts;
            this.failures = failures;
            this.budget = budget;
        }

        Path root() {
            return root;
        }

        SortedMap<String, String> parts() {
            return parts;
        }

        Set<String> failures() {
            return failures;
        }

        Set<Path> active() {
            return active;
        }

        Set<Path> completed() {
            return completed;
        }

        TraversalBudget budget() {
            return budget;
        }
    }

    /** @return the parts with the fail-closed part added, for a tree the digest cannot read at all */
    private static SortedMap<String, String> failed(SortedMap<String, String> parts, Set<String> failures) {
        failClosed(parts, failures);
        return parts;
    }

    /** Digests the git directory's config and worktree config, with the files they include. */
    private static void digestConfiguration(Inclusion inclusion, Path gitDirectory) {
        var config = gitDirectory.resolve(CONFIG);
        var worktreeConfig = gitDirectory.resolve(CONFIG_WORKTREE);
        digestFile(inclusion.root(), config, inclusion.parts(), inclusion.failures());
        follow(inclusion, config);
        digestFile(inclusion.root(), worktreeConfig, inclusion.parts(), inclusion.failures());
        follow(inclusion, worktreeConfig);
    }

    /** Digests every linked worktree's link file and its administration files, their worktree config included. */
    private static void digestLinkFiles(Inclusion inclusion, List<Path> linkFiles) {
        var root = inclusion.root();
        for (var linkFile : linkFiles) {
            digestFile(root, linkFile, inclusion.parts(), inclusion.failures());
            var administration = administration(linkFile);
            if (administration.isEmpty()) {
                inclusion.failures().add(name(root, linkFile));
                continue;
            }
            for (var file : ADMINISTRATION_FILES) {
                var candidate = administration.get().resolve(file);
                if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                    digestFile(root, candidate, inclusion.parts(), inclusion.failures());
                    if (CONFIG_WORKTREE.equals(file)) {
                        follow(inclusion, candidate);
                    }
                }
            }
        }
    }

    /**
     * Digests the administration files of every record below the worktree registry, whatever its link file resolves to,
     * so a stale record's {@code commondir} and {@code config.worktree} are digested while it is stale and a later
     * {@code worktree repair}, {@code move} or {@code add} that makes it live cannot bless what a worker prepared.
     */
    private static void digestAdministrations(Inclusion inclusion, Path gitDirectory) {
        var registry = gitDirectory.resolve(WORKTREES);
        if (!Files.isDirectory(registry, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        List<Path> records;
        try (var children = Files.list(registry)) {
            records = children.filter(child -> Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS))
                    .sorted(Comparator.comparing(Path::toString)).toList();
        } catch (IOException _) {
            inclusion.failures().add(name(inclusion.root(), registry));
            return;
        }
        for (var administration : records) {
            for (var file : ADMINISTRATION_FILES) {
                var candidate = administration.resolve(file);
                if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                    digestFile(inclusion.root(), candidate, inclusion.parts(), inclusion.failures());
                    if (CONFIG_WORKTREE.equals(file)) {
                        follow(inclusion, candidate);
                    }
                }
            }
        }
    }

    /** Adds the fail-closed part when any input could not be read, so such a tree can never compare equal to a clean one. */
    private static void failClosed(SortedMap<String, String> parts, Set<String> failures) {
        if (!failures.isEmpty()) {
            parts.put(UNREADABLE, sha256(String.join("\n", failures).getBytes(StandardCharsets.UTF_8)));
        }
    }

    /**
     * @param baseline the parts of a recorded baseline
     * @param current  the parts read now
     * @return the names of the parts whose digest differs, or that only one side has
     */
    public static SortedSet<String> differences(Map<String, String> baseline, Map<String, String> current) {
        Objects.requireNonNull(baseline, "baseline");
        Objects.requireNonNull(current, "current");
        var names = new TreeSet<String>();
        names.addAll(baseline.keySet());
        names.addAll(current.keySet());
        var changed = new TreeSet<String>();
        for (var name : names) {
            if (!Objects.equals(baseline.get(name), current.get(name))) {
                changed.add(name);
            }
        }
        return changed;
    }

    /**
     * @param projectRoot the canonical enrolled project root
     * @param linkName    the part name of a linked worktree's {@code .git} link file
     * @return the part names of that worktree: its link file and its administration files; empty when the link file is
     *         absent or names no administration directory
     */
    public static SortedSet<String> worktreePartNames(Path projectRoot, String linkName) {
        var root = projectRoot.toAbsolutePath().normalize();
        var names = new TreeSet<String>();
        if (linkName.isEmpty()) {
            return names;
        }
        var link = Path.of(linkName);
        var absolute = link.isAbsolute() ? link : root.resolve(link);
        if (!Files.exists(absolute, LinkOption.NOFOLLOW_LINKS)) {
            return names;
        }
        var administration = administration(absolute);
        if (administration.isEmpty()) {
            return names;
        }
        names.add(linkName);
        for (var file : ADMINISTRATION_FILES) {
            var candidate = administration.get().resolve(file);
            if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                names.add(name(root, candidate));
            }
        }
        return names;
    }

    /**
     * @param projectRoot the canonical enrolled project root
     * @return the part names of every worktree record below the registry, its link file included, whether the record is
     *         live or stale; the parts a {@code git worktree prune} removes
     */
    public static SortedSet<String> worktreePartNames(Path projectRoot) {
        var root = projectRoot.toAbsolutePath().normalize();
        var names = new TreeSet<String>();
        var gitDirectory = GitMetadataPaths.of(root).gitDirectory();
        if (gitDirectory == null) {
            return names;
        }
        var registry = gitDirectory.resolve(WORKTREES);
        if (!Files.isDirectory(registry, LinkOption.NOFOLLOW_LINKS)) {
            return names;
        }
        List<Path> records;
        try (var children = Files.list(registry)) {
            records = children.filter(child -> Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS))
                    .sorted(Comparator.comparing(Path::toString)).toList();
        } catch (IOException _) {
            return names;
        }
        for (var administration : records) {
            for (var file : ADMINISTRATION_FILES) {
                var candidate = administration.resolve(file);
                if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                    names.add(name(root, candidate));
                }
            }
            var link = linkTarget(administration);
            link.ifPresent(target -> names.add(name(root, target)));
        }
        return names;
    }

    /** @return the link file a worktree record names; empty when it names none */
    private static Optional<Path> linkTarget(Path administration) {
        var gitdir = administration.resolve("gitdir");
        try {
            if (!Files.readAttributes(gitdir, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                return Optional.empty();
            }
        } catch (IOException _) {
            return Optional.empty();
        }
        var content = pointerText(gitdir, GitMetadataPaths.POINTER_FILE_LIMIT);
        if (content.isEmpty() || content.get().isEmpty()) {
            return Optional.empty();
        }
        try {
            var path = Path.of(content.get());
            return Optional.of((path.isAbsolute() ? path : administration.resolve(path)).toAbsolutePath().normalize());
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    /**
     * The configuration of a project as one read: the part names of its files with the digest of their bytes, the
     * entries of those same bytes as git lists them, and the entries a {@code push -u} may write. One read per file, so
     * the part an advance persists is the part its decision was made on. An entry name is stable across a rewrite: a key
     * is its {@code section.key}, an occurrence of a repeated key carries the position git gave it, and an entry's
     * digest is the digest of its text.
     *
     * @param parts       the configuration files' part names with the digest of their bytes
     * @param entries     the entry names with the digest of their text, one name per occurrence, plus one
     *                    {@code <file>#order} entry per file for the order of the rows a {@code push} does not write
     * @param advanceable the entry names a {@code push -u} may write
     * @param unreadable  whether a present configuration file could not be listed as git reads it
     * @since 0.1
     */
    @Builder
    public record Configuration(SortedMap<String, String> parts, SortedMap<String, String> entries,
    SortedSet<String> advanceable, boolean unreadable) {

        /** The configuration of a project the digest read nothing for. */
        public static final Configuration NONE = new Configuration(new TreeMap<>(), new TreeMap<>(),
                new TreeSet<>(), false);
    }

    /**
     * @param projectRoot the canonical enrolled project root
     * @return the configuration of the project as one read; empty for a project without git
     */
    // java:S135 does not apply: one pass over the configuration files, an absent file skipping it
    @SuppressWarnings("java:S135")
    public static Configuration configuration(Path projectRoot) {
        var root = projectRoot.toAbsolutePath().normalize();
        var parts = new TreeMap<String, String>();
        var files = new ArrayList<Map.Entry<String, List<GitConfigurationListing.Row>>>();
        var remotes = new TreeSet<String>();
        var unreadable = false;
        for (var file : configurationFiles(root)) {
            var bytes = read(file);
            if (bytes.isEmpty()) {
                // an absent optional file contributes nothing; a present file this read refused is unreadable, so an
                // advance is never decided on a text the digest could not list
                unreadable |= Files.exists(file, LinkOption.NOFOLLOW_LINKS);
                continue;
            }
            var part = name(root, file);
            parts.put(part, sha256(bytes.get()));
            var listed = GitConfigurationListing.of(bytes.get());
            if (listed.isEmpty()) {
                unreadable = true;
                continue;
            }
            remotes.addAll(configuredRemotes(listed.get()));
            remotes.addAll(includedRemotes(file, listed.get()));
            files.add(Map.entry(part, listed.get()));
        }
        var entries = new TreeMap<String, String>();
        var advanceable = new TreeSet<String>();
        rows(files, remotes, entries, advanceable);
        return new Configuration(parts, entries, advanceable, unreadable);
    }

    /**
     * Names every row of the listed files by its part, key and occurrence, and digests the order of the rows a
     * {@code push} does not write.
     */
    private static void rows(List<Map.Entry<String, List<GitConfigurationListing.Row>>> files, SortedSet<String> remotes,
            Map<String, String> entries, SortedSet<String> advanceable) {
        var occurrences = new TreeMap<String, Integer>();
        for (var file : files) {
            var order = new StringBuilder();
            for (var row : file.getValue()) {
                var entryName = file.getKey() + ENTRY + row.key();
                var occurrence = occurrences.merge(entryName, 1, Integer::sum);
                var name = entryName + ENTRY + occurrence;
                entries.put(name, sha256(((row.valuePresent() ? 'v' : 'n') + row.key() + '\0' + row.value())
                        .getBytes(StandardCharsets.UTF_8)));
                if (advanceable(row, remotes)) {
                    advanceable.add(name);
                } else {
                    // the rows a push does not write keep their order, so moving one of them across another of them —
                    // which changes what git applies last, an include at its position included — is a difference
                    order.append(row.valuePresent() ? 'v' : 'n').append(row.key()).append('\0').append(row.value())
                            .append('\0');
                }
            }
            entries.put(file.getKey() + ENTRY + ORDER, sha256(order.toString().getBytes(StandardCharsets.UTF_8)));
        }
    }

    /**
     * @param file the configuration file whose include rows are read
     * @param rows the rows git lists of it, the same read its part was hashed from
     * @return the remote names the files a configuration file includes declare, followed to the digest's own bound
     */
    private static SortedSet<String> includedRemotes(Path file, List<GitConfigurationListing.Row> rows) {
        var remotes = new TreeSet<String>();
        var budget = new TraversalBudget();
        var pending = new ArrayDeque<Path>();
        var listed = new HashSet<Path>();
        listed.add(file.toAbsolutePath().normalize());
        if (!budget.take()) {
            return remotes;
        }
        collectRemotes(file, rows, remotes, pending, listed, budget);
        while (!pending.isEmpty()) {
            var next = pending.poll();
            collectRemotes(next, listedRowsOf(next), remotes, pending, listed, budget);
        }
        return remotes;
    }

    /**
     * Adds the remotes the rows of one included file declare and queues its own includes. Every distinct target is queued
     * once, however many rows name it, and listed once when it is dequeued; the rows it is processed with are the one
     * listing both the remote set and the include paths are read from, so no target's listing is retained while another
     * is pending. Each queued target is charged to the traversal budget, and a budget that runs out ends the scan, so the
     * remote set is then incomplete and the advance stays fail-closed.
     */
    // java:S135 does not apply: one pass over the listed targets, where a repeat, an exhausted budget and a missing
    // target each end that pass rather than nesting the rest of it
    @SuppressWarnings("java:S135")
    private static void collectRemotes(Path file, List<GitConfigurationListing.Row> rows, SortedSet<String> remotes,
            Deque<Path> pending, Set<Path> listed, TraversalBudget budget) {
        remotes.addAll(configuredRemotes(rows));
        var scan = includePaths(file, rows);
        if (scan.unreadable()) {
            return;
        }
        for (var target : scan.paths()) {
            if (!listed.add(target.toAbsolutePath().normalize())) {
                continue;
            }
            if (!budget.take()) {
                // no further listed target is trusted: an unseen remote is never advanced over
                return;
            }
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                // a path git cannot resolve takes none of its remote names with it, so the advance stays fail-closed
                continue;
            }
            pending.add(target);
        }
    }

    /** @return the rows git lists of a file; no row when it cannot be read or the text is refused */
    private static List<GitConfigurationListing.Row> listedRowsOf(Path file) {
        return read(file).map(GitMetadataDigest::listedRows).orElse(List.of());
    }

    /** @return the rows git lists of a text, or no row when it refuses the text or is over the row bound */
    private static List<GitConfigurationListing.Row> listedRows(byte[] bytes) {
        return GitConfigurationListing.of(bytes).orElse(List.of());
    }

    /**
     * @return whether a {@code push -u} writes the row: a {@code branch.<name>.merge} or a
     *         {@code branch.<name>.remote} naming a configured remote
     */
    private static boolean advanceable(GitConfigurationListing.Row row, SortedSet<String> remotes) {
        var key = row.key();
        if (!key.startsWith(BRANCH + ".")) {
            return false;
        }
        if (key.endsWith("." + MERGE)) {
            return true;
        }
        return key.endsWith("." + REMOTE) && remotes.contains(row.value());
    }

    /** @return the configuration files the digest covers: the git directory's and every worktree's */
    private static List<Path> configurationFiles(Path root) {
        var paths = GitMetadataPaths.of(root);
        var directory = paths.gitDirectory();
        if (directory == null) {
            return List.of();
        }
        var files = new ArrayList<Path>();
        files.add(directory.resolve(CONFIG));
        files.add(directory.resolve(CONFIG_WORKTREE));
        for (var linkFile : paths.linkFiles()) {
            administration(linkFile)
                    .ifPresent(administrationDirectory -> files.add(administrationDirectory.resolve(CONFIG_WORKTREE)));
        }
        return files;
    }

    /** @return the bytes of a configuration file; empty when it is absent, unreadable or over its bound */
    private static Optional<byte[]> read(Path file) {
        try {
            if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                return Optional.empty();
            }
        } catch (IOException _) {
            return Optional.empty();
        }
        return openNoFollow(file, MAX_INPUT_BYTES);
    }

    /**
     * @param file  the file to open
     * @param limit the largest input this read accepts
     * @return the bytes, at most {@code limit + 1}; empty when the open refuses a symbolic link, the file cannot be read
     *         or it is over the limit, so a link a worker swapped in after a check is refused at the open itself
     */
    static Optional<byte[]> openNoFollow(Path file, long limit) {
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            var bytes = input.readNBytes((int) limit + 1);
            return bytes.length > limit ? Optional.empty() : Optional.of(bytes);
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    /**
     * @param file  the pointer file of a worktree administration directory
     * @param limit the largest pointer text this read accepts
     * @return the text, decoded strictly and stripped; empty for a link, an over-bound file or malformed input, so two
     *         pointer files that differ only in a malformed byte are never read as one
     */
    static Optional<String> pointerText(Path file, long limit) {
        return openNoFollow(file, limit).flatMap(GitMetadataDigest::strictUtf8).map(String::strip);
    }

    /** @return the text the bytes decode to strictly; empty when they are not valid UTF-8 */
    private static Optional<String> strictUtf8(byte[] bytes) {
        try {
            return Optional.of(StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString());
        } catch (CharacterCodingException _) {
            return Optional.empty();
        }
    }

    /** @return the SHA-256 of the bytes, for a caller that digests a part from the read it validated */
    static String digestOf(byte[] bytes) {
        return sha256(bytes);
    }

    /** @return the remote names the configuration declares by a {@code remote.<name>.url} row */
    private static SortedSet<String> configuredRemotes(List<GitConfigurationListing.Row> rows) {
        var remotes = new TreeSet<String>();
        for (var row : rows) {
            var key = row.key();
            if (key.startsWith(REMOTE + ".") && key.endsWith("." + URL)
                    && key.length() > REMOTE.length() + URL.length() + 2) {
                remotes.add(key.substring(REMOTE.length() + 1, key.length() - URL.length() - 1));
            }
        }
        return remotes;
    }

    // java:S135 does not apply: one pass over the listed targets, where a completed target, a cycle, a missing target
    // and an exhausted budget each end that pass rather than nesting the rest of it
    @SuppressWarnings("java:S135")
    private static void includes(Inclusion inclusion, Path file, int depth) {
        var canonical = file.toAbsolutePath().normalize();
        if (inclusion.completed().contains(canonical)) {
            // a shared include is digested and listed once, however many parents name it
            return;
        }
        if (!inclusion.active().add(canonical)) {
            inclusion.failures().add(name(inclusion.root(), canonical));
            return;
        }
        var scan = includePaths(file);
        if (scan.unreadable()) {
            inclusion.failures().add(name(inclusion.root(), file));
        }
        for (var target : scan.paths()) {
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                // a path git cannot resolve is a difference (the operator's decision, R07), never a skipped target
                inclusion.failures().add(name(inclusion.root(), target));
                continue;
            }
            if (depth + 1 > MAX_INCLUDE_DEPTH || !inclusion.budget().take()) {
                // a target the scan will not follow is refused before it is read, never after
                inclusion.failures().add(name(inclusion.root(), target));
                continue;
            }
            digestFile(inclusion.root(), target, inclusion.parts(), inclusion.failures());
            includes(inclusion, target, depth + 1);
        }
        inclusion.active().remove(canonical);
        inclusion.completed().add(canonical);
    }

    /** Digests the file and follows its includes, the root of one traversal; the budget is charged for the root here. */
    private static void follow(Inclusion inclusion, Path file) {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!inclusion.budget().take()) {
            inclusion.failures().add(name(inclusion.root(), file));
            return;
        }
        includes(inclusion, file, 0);
    }

    /** The aggregate budget of one digest's include traversal, so a fan-out cannot multiply the work. */
    private static final class TraversalBudget {

        private int remaining = MAX_INCLUDE_FILES;

        /** @return whether one more file may be visited */
        boolean take() {
            return remaining-- > 0;
        }
    }

    /** The paths a git config file includes, and whether a value could not be resolved. */
    private record IncludeScan(List<Path> paths, boolean unreadable) {
    }

    /** The include scan of a text the runtime cannot read as git reads it: the fail-closed part of a traversal. */
    private static final IncludeScan UNREADABLE_SCAN = new IncludeScan(List.of(), true);

    /**
     * @return the paths a git config file includes, taken from the {@code include.path} and {@code includeIf.*.path}
     *         rows git lists of its bytes and resolved against the file that names them; unreadable when the text cannot
     *         be listed, is over the row bound or names a value that cannot be resolved
     */
    private static IncludeScan includePaths(Path file) {
        var bytes = read(file);
        if (bytes.isEmpty()) {
            return UNREADABLE_SCAN;
        }
        var listed = GitConfigurationListing.of(bytes.get());
        if (listed.isEmpty()) {
            // a text git cannot list is no evidence of an include this scan trusts
            return UNREADABLE_SCAN;
        }
        return includePaths(file, listed.get());
    }

    /**
     * @param file the file the rows were listed from
     * @param rows the rows git lists of it
     * @return the distinct paths the include rows name, resolved against the file's directory; unreadable when a value
     *         cannot be resolved, while the resolvable sibling targets stay listed; unreadable alone for more distinct
     *         targets than the traversal admits
     */
    // java:S135 does not apply: one pass over the rows, where an empty value skips and an unresolvable value marks
    // the scan unreadable before the rest of the rows are read
    @SuppressWarnings("java:S135")
    private static IncludeScan includePaths(Path file, List<GitConfigurationListing.Row> rows) {
        var includes = new LinkedHashSet<Path>();
        var unreadable = false;
        for (var row : rows) {
            if (!isIncludePath(row.key())) {
                continue;
            }
            if (row.value().isEmpty()) {
                // a bare include.path and an explicit empty value read alike in the listing, and both name no target:
                // git refuses the former and applies no include for it, so nothing can be missed
                continue;
            }
            var resolved = resolveInclude(file.getParent(), row.value());
            if (resolved.isEmpty()) {
                // the unresolvable value is the fail-closed part, but the resolvable siblings stay covered
                unreadable = true;
                continue;
            }
            includes.add(resolved.get());
        }
        if (includes.size() > MAX_INCLUDE_FILES) {
            // a text that names more targets than the traversal admits is fail-closed, never followed in part
            return UNREADABLE_SCAN;
        }
        return new IncludeScan(List.copyOf(includes), unreadable);
    }

    /**
     * @param directory the directory of the file that names the include
     * @param value     the value git lists for the include path
     * @return the path the value names; empty when it is a value git expands itself or not a path this runtime resolves,
     *         including a `~user` form git expands to that user's home
     */
    private static Optional<Path> resolveInclude(Path directory, String value) {
        if (value.startsWith(PREFIX_FUNCTION)) {
            return Optional.empty();
        }
        if (value.startsWith("~") && !"~".equals(value) && !value.startsWith("~/")) {
            // git expands ~user to that user's home; this runtime does not resolve another user's home, so the
            // include is a failure the digest cannot resolve rather than a path relative to the naming file
            return Optional.empty();
        }
        try {
            return Optional.of(resolve(directory, expandHome(value)));
        } catch (InvalidPathException _) {
            return Optional.empty();
        }
    }

    /** @return whether the row's key names an include the scan follows */
    private static boolean isIncludePath(String key) {
        return (INCLUDE + "." + PATH).equals(key) || (key.startsWith(INCLUDE_IF + ".") && key.endsWith("." + PATH));
    }

    private static String expandHome(String value) {
        if ("~".equals(value)) {
            return System.getProperty("user.home");
        }
        return value.startsWith("~/") ? System.getProperty("user.home") + value.substring(1) : value;
    }

    private static void hooks(Path root, Path directory, SortedMap<String, String> parts, Set<String> failures) {
        if (Files.isSymbolicLink(directory)) {
            failures.add(name(root, directory));
            return;
        }
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        List<Path> files;
        try (var children = Files.list(directory)) {
            files = children.filter(child -> !Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS))
                    .sorted(Comparator.comparing(Path::toString)).toList();
        } catch (IOException _) {
            failures.add(name(root, directory));
            return;
        }
        for (var file : files) {
            var digest = Files.isSymbolicLink(file) ? Optional.<String>empty() : digest(file);
            if (digest.isEmpty()) {
                failures.add(name(root, file));
                continue;
            }
            parts.put(name(root, file), digest.get() + ":" + mode(file, failures, root));
        }
    }

    private static void digestFile(Path root, Path file, SortedMap<String, String> parts, Set<String> failures) {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        var digest = digest(file);
        if (digest.isEmpty()) {
            failures.add(name(root, file));
            return;
        }
        parts.put(name(root, file), digest.get());
    }

    private static String mode(Path file, Set<String> failures, Path root) {
        try {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS);
            return PosixFilePermissions.toString(permissions);
        } catch (IOException _) {
            failures.add(name(root, file));
            return UNREADABLE;
        } catch (UnsupportedOperationException _) {
            return "unknown";
        }
    }

    /** @return the digest of a regular file within the bound; empty when it is no regular file, over the bound or unreadable */
    private static Optional<String> digest(Path file) {
        try {
            if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()
                    || Files.size(file) > MAX_INPUT_BYTES) {
                return Optional.empty();
            }
        } catch (IOException _) {
            return Optional.empty();
        }
        return openNoFollow(file, MAX_INPUT_BYTES).map(GitMetadataDigest::sha256);
    }

    /**
     * @return the administration directory a link file names; empty when the file is no regular file, is over the
     *         pointer bound, lacks the {@code gitdir:} prefix or names nothing; a symbolic link, a FIFO and a device are
     *         none, so a worker's file is never followed and never blocks the read
     */
    private static Optional<Path> administration(Path linkFile) {
        try {
            if (!Files.readAttributes(linkFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                return Optional.empty();
            }
        } catch (IOException _) {
            return Optional.empty();
        }
        var content = pointerText(linkFile, GitMetadataPaths.POINTER_FILE_LIMIT);
        if (content.isEmpty() || !content.get().startsWith(GITDIR_PREFIX)) {
            return Optional.empty();
        }
        var target = content.get().substring(GITDIR_PREFIX.length()).strip();
        if (target.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(linkFile.getParent().resolve(target).toAbsolutePath().normalize());
    }

    private static Path resolve(Path directory, String value) {
        var path = Path.of(value);
        return (path.isAbsolute() ? path : directory.resolve(path)).toAbsolutePath().normalize();
    }

    /**
     * @param root the canonical enrolled project root
     * @param tree the canonical root of a worktree, which need not exist
     * @param part the name of a part
     * @return whether the part is the link file of the worktree or one of its administration files; not when the entry
     *         cannot be looked at
     */
    static boolean isPartOf(Path root, Path tree, String part) {
        if (part.equals(name(root, tree.resolve(GitMetadataPaths.GIT)))) {
            return true;
        }
        var entries = root.resolve(GitMetadataPaths.GIT).resolve(WORKTREES);
        var path = root.resolve(part);
        try {
            return !path.equals(entries) && path.startsWith(entries)
                    && TreePreparation.isEntryOf(entries.resolve(entries.relativize(path).getName(0)), tree);
        } catch (UncheckedIOException _) {
            return false;
        }
    }

    private static String name(Path root, Path path) {
        var absolute = path.toAbsolutePath().normalize();
        if (absolute.startsWith(root)) {
            return root.relativize(absolute).toString();
        }
        return absolute.toString();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is available on every Java platform", e);
        }
    }
}
