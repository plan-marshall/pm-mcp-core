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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The digest of a project's git metadata (PM-WATCH-JOB-48): the bytes of the git directory's config and of every file it
 * includes, every regular file of its hook directory with its mode, and the bytes of the link file and of the
 * administration files ({@code gitdir}, {@code commondir}, {@code config.worktree}) of every linked worktree.
 * <p>
 * {@code HEAD}, the index, refs, logs, objects and the tracked source stay out, because a server {@code git} job changes
 * them legitimately. The include scan is hand-written (no JGit, no new dependency); it reads {@code include.path} and
 * {@code includeIf.*.path} relative to the including file and follows them to a fixed bound.
 * <p>
 * The digest is read-only: it reads files, never writes or repairs one, starts no process and stores the part names with
 * their digests, never the file contents. The configuration listing is the one exception to "starts no process": it has
 * git itself list the text, so the rows are git's reading and not a second parser's. An input that exists but cannot be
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
    private static final String EQUALS = "=";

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

    /** A section header of a git config file, with an optional key or comment after the bracket. */
    private static final Pattern SECTION = Pattern.compile("^\\s*\\[([^\\]]+)](.*)$");

    /** A section header of a git config file and whatever follows its closing bracket, for the entry reader. */
    private static final Pattern HEADER = Pattern.compile("^\\[([^\\]]*)](.*)$");

    /**
     * Digests the git metadata of a project.
     *
     * @param projectRoot the canonical enrolled project root
     * @return the part names with the digest of their bytes, sorted; empty for a project without git
     */
    public static SortedMap<String, String> of(Path projectRoot) {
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
        // fail-closed in every case rather than only when no git directory resolves
        for (var skipped : paths.skipped()) {
            if (!GitMetadataPaths.TARGET_MISSING.equals(skipped.reason())) {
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
        var budget = new TraversalBudget();
        digestConfiguration(root, gitDirectory, parts, failures, budget);
        hooks(root, gitDirectory.resolve(HOOKS), parts, failures);
        digestLinkFiles(root, paths.linkFiles(), parts, failures, budget);
        digestAdministrations(root, gitDirectory, parts, failures, budget);
        failClosed(parts, failures);
        return parts;
    }

    /** @return the parts with the fail-closed part added, for a tree the digest cannot read at all */
    private static SortedMap<String, String> failed(SortedMap<String, String> parts, Set<String> failures) {
        failClosed(parts, failures);
        return parts;
    }

    /** Digests the git directory's config and worktree config, with the files they include. */
    private static void digestConfiguration(Path root, Path gitDirectory, SortedMap<String, String> parts,
            Set<String> failures, TraversalBudget budget) {
        var config = gitDirectory.resolve(CONFIG);
        var worktreeConfig = gitDirectory.resolve(CONFIG_WORKTREE);
        digestFile(root, config, parts, failures);
        includes(root, config, parts, failures, 0, new HashSet<>(), budget);
        digestFile(root, worktreeConfig, parts, failures);
        includes(root, worktreeConfig, parts, failures, 0, new HashSet<>(), budget);
    }

    /** Digests every linked worktree's link file and its administration files, their worktree config included. */
    private static void digestLinkFiles(Path root, List<Path> linkFiles, SortedMap<String, String> parts,
            Set<String> failures, TraversalBudget budget) {
        for (var linkFile : linkFiles) {
            digestFile(root, linkFile, parts, failures);
            var administration = administration(linkFile);
            if (administration.isEmpty()) {
                failures.add(name(root, linkFile));
                continue;
            }
            for (var file : ADMINISTRATION_FILES) {
                var candidate = administration.get().resolve(file);
                if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                    digestFile(root, candidate, parts, failures);
                    if (CONFIG_WORKTREE.equals(file)) {
                        includes(root, candidate, parts, failures, 0, new HashSet<>(), budget);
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
    private static void digestAdministrations(Path root, Path gitDirectory, SortedMap<String, String> parts,
            Set<String> failures, TraversalBudget budget) {
        var registry = gitDirectory.resolve(WORKTREES);
        if (!Files.isDirectory(registry, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        List<Path> records;
        try (var children = Files.list(registry)) {
            records = children.filter(child -> Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS))
                    .sorted(Comparator.comparing(Path::toString)).toList();
        } catch (IOException _) {
            failures.add(name(root, registry));
            return;
        }
        for (var administration : records) {
            for (var file : ADMINISTRATION_FILES) {
                var candidate = administration.resolve(file);
                if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                    digestFile(root, candidate, parts, failures);
                    if (CONFIG_WORKTREE.equals(file)) {
                        includes(root, candidate, parts, failures, 0, new HashSet<>(), budget);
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
            if (link != null) {
                names.add(name(root, link));
            }
        }
        return names;
    }

    /** @return the link file a worktree record names, or {@code null} when it names none */
    private static @Nullable Path linkTarget(Path administration) {
        try {
            var gitdir = administration.resolve("gitdir");
            if (!Files.readAttributes(gitdir, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                return null;
            }
            String content;
            try (var input = Files.newInputStream(gitdir)) {
                var bytes = input.readNBytes((int) GitMetadataPaths.POINTER_FILE_LIMIT + 1);
                if (bytes.length > GitMetadataPaths.POINTER_FILE_LIMIT) {
                    return null;
                }
                content = new String(bytes, StandardCharsets.UTF_8).strip();
            }
            if (content.isEmpty()) {
                return null;
            }
            var path = Path.of(content);
            return (path.isAbsolute() ? path : administration.resolve(path)).toAbsolutePath().normalize();
        } catch (IOException | InvalidPathException _) {
            return null;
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
        var entries = new TreeMap<String, String>();
        var advanceable = new TreeSet<String>();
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
            if (listed.isEmpty() || listed.get().size() > MAX_ENTRIES) {
                unreadable = true;
                continue;
            }
            remotes.addAll(configuredRemotes(listed.get()));
            remotes.addAll(includedRemotes(file));
            files.add(Map.entry(part, listed.get()));
        }
        var occurrences = new TreeMap<String, Integer>();
        for (var file : files) {
            var order = new StringBuilder();
            for (var row : file.getValue()) {
                var entryName = file.getKey() + ENTRY + row.key();
                var occurrence = occurrences.merge(entryName, 1, Integer::sum);
                var name = entryName + ENTRY + occurrence;
                entries.put(name, sha256((row.key() + '\0' + row.value()).getBytes(StandardCharsets.UTF_8)));
                if (advanceable(row, remotes)) {
                    advanceable.add(name);
                } else {
                    // the rows a push does not write keep their order, so moving one across another — which changes
                    // what git applies last, an include at its position included — is a difference
                    order.append(row.key()).append('\0').append(row.value()).append('\0');
                }
            }
            entries.put(file.getKey() + ENTRY + ORDER, sha256(order.toString().getBytes(StandardCharsets.UTF_8)));
        }
        return new Configuration(parts, entries, advanceable, unreadable);
    }

    /**
     * @return the remote names the files a configuration file includes declare, followed to the digest's own bound
     */
    private static SortedSet<String> includedRemotes(Path file) {
        var remotes = new TreeSet<String>();
        var visited = new HashSet<Path>();
        var budget = new TraversalBudget();
        var pending = new ArrayDeque<Path>();
        pending.add(file);
        while (!pending.isEmpty() && budget.take()) {
            var current = pending.poll();
            if (visited.add(current.toAbsolutePath().normalize())) {
                collectRemotes(current, remotes, pending);
            }
        }
        return remotes;
    }

    /** Adds the remotes one included file declares and queues its own includes. */
    private static void collectRemotes(Path file, SortedSet<String> remotes, Deque<Path> pending) {
        var scan = includePaths(file);
        if (scan.unreadable()) {
            return;
        }
        for (var target : scan.paths()) {
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            var bytes = read(target);
            if (bytes.isPresent()) {
                remotes.addAll(entryRemotes(entries(bytes.get())));
            }
            pending.add(target);
        }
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

    /**
     * @param projectRoot the canonical enrolled project root
     * @return the entry names with the digest of their text, sorted; empty for a project without git
     */
    static SortedMap<String, String> configurationEntries(Path projectRoot) {
        return configuration(projectRoot).entries();
    }

    /**
     * @param projectRoot the canonical enrolled project root
     * @return the entry names a {@code push -u} may write, sorted; empty for a project without git
     */
    static SortedSet<String> advanceableConfigurationEntries(Path projectRoot) {
        return configuration(projectRoot).advanceable();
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
            try (var input = Files.newInputStream(file)) {
                var bytes = input.readNBytes((int) MAX_INPUT_BYTES + 1);
                return bytes.length > MAX_INPUT_BYTES ? Optional.empty() : Optional.of(bytes);
            }
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    /** @return the SHA-256 of the bytes, for a caller that digests a part from the read it validated */
    static String digestOf(byte[] bytes) {
        return sha256(bytes);
    }

    /** @return the remote names an included file declares, read by the include scan's own reader */
    private static SortedSet<String> entryRemotes(List<Entry> entries) {
        var remotes = new TreeSet<String>();
        for (var entry : entries) {
            if (URL.equals(entry.key()) && entry.section().startsWith(REMOTE + ".")) {
                remotes.add(entry.section().substring(REMOTE.length() + 1));
            }
        }
        return remotes;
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

    /**
     * Reads the entries of one configuration file the way git's parser reads its structure: a header starts a section,
     * a key line sets a key of the section it follows, and a comment or a blank line contributes nothing. Anything the
     * reader cannot place — text after a header's closing bracket, a key line before any header — becomes a
     * {@code #raw:} entry that is never advanceable, so a form this reader does not follow is fail-closed.
     *
     * @return the entries of the bytes, in the order they appear
     */
    private static List<Entry> entries(byte[] bytes) {
        var entries = new ArrayList<Entry>();
        String section = null;
        for (var line : logicalLines(new String(bytes, StandardCharsets.UTF_8).lines().toList())) {
            if (entries.size() >= MAX_ENTRIES) {
                // an oversized text is no evidence of a configured remote: it declares none this scan trusts
                return List.of();
            }
            var stripped = line.strip();
            if (stripped.isEmpty() || stripped.startsWith("#") || stripped.startsWith(";")) {
                continue;
            }
            if (stripped.startsWith("[")) {
                section = sectionHeader(stripped, entries).orElse(null);
            } else {
                keyLine(stripped, section, entries);
            }
        }
        return entries;
    }

    /** @return the section the header leaves open; empty for a line the reader cannot place */
    private static Optional<String> sectionHeader(String line, List<Entry> entries) {
        var header = HEADER.matcher(line);
        if (!header.matches()) {
            entries.add(rawEntry(line));
            return Optional.empty();
        }
        var section = canonicalSection(header.group(1));
        entries.add(new Entry(section, section, null, null,
                sha256(header.group(1).getBytes(StandardCharsets.UTF_8))));
        var remainder = header.group(2).strip();
        if (!remainder.isEmpty() && !remainder.startsWith("#") && !remainder.startsWith(";")) {
            entries.add(rawEntry(remainder));
        }
        return Optional.of(section);
    }

    /** Appends the entry a key line sets, or a raw entry when the reader cannot place it */
    private static void keyLine(String line, @Nullable String section, List<Entry> entries) {
        var separator = line.indexOf('=');
        var key = (separator < 0 ? line : line.substring(0, separator)).strip().toLowerCase(Locale.ROOT);
        if (section == null || key.isEmpty()) {
            entries.add(rawEntry(line));
            return;
        }
        var value = separator < 0 ? "" : value(line.substring(separator + 1));
        entries.add(new Entry(section + "." + key, section, key, value,
                sha256((key + '\0' + value).getBytes(StandardCharsets.UTF_8))));
    }

    /** @return an entry the advance never takes, for text the reader cannot place in a section */
    private static Entry rawEntry(String text) {
        var digest = sha256(text.getBytes(StandardCharsets.UTF_8));
        return new Entry(ENTRY + "raw:" + digest, "", null, null, digest);
    }

    /**
     * @param header the text between a section header's brackets
     * @return the section as git names it: the lower-cased section and its subsection, {@code branch.main}
     */
    private static String canonicalSection(String header) {
        var trimmed = header.strip();
        var separator = -1;
        for (var index = 0; index < trimmed.length() && separator < 0; index++) {
            var character = trimmed.charAt(index);
            if (character == '.' || character == ' ' || character == '\t') {
                separator = index;
            }
        }
        if (separator < 0) {
            return trimmed.toLowerCase(Locale.ROOT);
        }
        var section = trimmed.substring(0, separator).toLowerCase(Locale.ROOT);
        var subsection = trimmed.substring(separator + 1).strip();
        if (subsection.length() >= 2 && subsection.startsWith("\"") && subsection.endsWith("\"")) {
            subsection = subsection.substring(1, subsection.length() - 1);
        }
        return section + "." + subsection;
    }

    /** One entry of a configuration file: its name, its section, its key and value when it sets one, and its digest. */
    @Builder
    private record Entry(String name, String section, @Nullable String key, @Nullable String value, String digest) {
    }


    private static void includes(Path root, Path file, SortedMap<String, String> parts, Set<String> failures,
            int depth, Set<Path> visited, TraversalBudget budget) {
        if (depth > MAX_INCLUDE_DEPTH) {
            failures.add(name(root, file));
            return;
        }
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!budget.take()) {
            failures.add(name(root, file));
            return;
        }
        var canonical = file.toAbsolutePath().normalize();
        if (!visited.add(canonical)) {
            failures.add(name(root, canonical));
            return;
        }
        var scan = includePaths(file);
        if (scan.unreadable()) {
            failures.add(name(root, file));
        }
        for (var target : scan.paths()) {
            if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            digestFile(root, target, parts, failures);
            includes(root, target, parts, failures, depth + 1, visited, budget);
        }
        visited.remove(canonical);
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

    /** @return the paths a git config file includes, resolved against its directory */
    private static IncludeScan includePaths(Path file) {
        var bytes = read(file);
        if (bytes.isEmpty()) {
            return new IncludeScan(List.of(), true);
        }
        var lines = logicalLines(new String(bytes.get(), StandardCharsets.UTF_8).lines().toList());
        var includes = new ArrayList<Path>();
        var inIncludeSection = false;
        for (var line : lines) {
            var step = scan(line, inIncludeSection, file.getParent());
            inIncludeSection = step.inIncludeSection();
            if (step.unreadable()) {
                return new IncludeScan(List.of(), true);
            }
            if (step.include() != null) {
                includes.add(step.include());
            }
        }
        return new IncludeScan(List.copyOf(includes), false);
    }

    /**
     * @return the physical lines joined as git reads them: a trailing backslash joins the next line, so a value may
     *         continue on the following physical line; a comment begins only at the start of a logical line and ends at
     *         its newline, so a backslash inside one joins nothing — while a physical line that continues a value is
     *         read literally, a {@code #} at its start included
     */
    private static List<String> logicalLines(List<String> lines) {
        var logical = new ArrayList<String>();
        var current = new StringBuilder();
        var continued = false;
        for (var line : lines) {
            if (!continued && isComment(line)) {
                logical.add(line);
                continue;
            }
            if (line.endsWith("\\")) {
                current.append(line, 0, line.length() - 1);
                continued = true;
            } else {
                current.append(line);
                logical.add(current.toString());
                current.setLength(0);
                continued = false;
            }
        }
        if (!current.isEmpty()) {
            logical.add(current.toString());
        }
        return logical;
    }

    /** @return whether git reads the physical line as a comment, which its newline ends */
    private static boolean isComment(String line) {
        var stripped = line.strip();
        return stripped.startsWith("#") || stripped.startsWith(";");
    }

    /**
     * What scanning one line of a config file found.
     *
     * @param inIncludeSection whether the following line is inside an include section
     * @param include          the include the line names, or {@code null}
     * @param unreadable       whether the line names a value that cannot be resolved
     */
    private record ScanStep(boolean inIncludeSection, @Nullable Path include, boolean unreadable) {
    }

    /** @return what one line of the config file contributes */
    private static ScanStep scan(String line, boolean inIncludeSection, Path directory) {
        var section = SECTION.matcher(line);
        if (section.matches()) {
            var name = section.group(1).trim().toLowerCase(Locale.ROOT);
            var inSection = INCLUDE.equals(name) || name.startsWith(INCLUDE_IF);
            var remainder = section.group(2).strip();
            if (remainder.isEmpty() || remainder.startsWith("#") || remainder.startsWith(";")) {
                return new ScanStep(inSection, null, false);
            }
            return scan(remainder, inSection, directory);
        }
        if (!inIncludeSection) {
            return new ScanStep(false, null, false);
        }
        var separator = line.indexOf(EQUALS);
        if (separator < 0 || !PATH.equals(line.substring(0, separator).trim().toLowerCase(Locale.ROOT))) {
            return new ScanStep(true, null, false);
        }
        var value = value(line.substring(separator + 1));
        if (value.startsWith("%(")) {
            return new ScanStep(true, null, true);
        }
        try {
            return new ScanStep(true, value.isEmpty() ? null : resolve(directory, expandHome(value)), false);
        } catch (InvalidPathException _) {
            return new ScanStep(true, null, true);
        }
    }

    /**
     * @return the value as git's config parser gives it: surrounding quotes removed and a comment outside the quotes cut
     *         off, so a {@code #} inside a quoted path is part of the path
     */
    private static String value(String raw) {
        var value = new StringBuilder();
        var quoted = false;
        var index = 0;
        while (index < raw.length()) {
            var character = raw.charAt(index);
            var escaped = quoted && character == '\\' && index + 1 < raw.length();
            if (escaped) {
                index++;
                var escapedCharacter = raw.charAt(index);
                value.append(switch (escapedCharacter) {
                    case 'n' -> '\n';
                    case 't' -> '\t';
                    default -> escapedCharacter;
                });
            } else if (character == '"') {
                quoted = !quoted;
            } else if (quoted || (character != '#' && character != ';')) {
                value.append(character);
            } else {
                break;
            }
            index++;
        }
        return value.toString().strip();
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
            var digest = Files.isSymbolicLink(file) ? null : digest(file);
            if (digest == null) {
                failures.add(name(root, file));
                continue;
            }
            parts.put(name(root, file), digest + ":" + mode(file, failures, root));
        }
    }

    private static void digestFile(Path root, Path file, SortedMap<String, String> parts, Set<String> failures) {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        var digest = digest(file);
        if (digest == null) {
            failures.add(name(root, file));
            return;
        }
        parts.put(name(root, file), digest);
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

    private static @Nullable String digest(Path file) {
        try {
            if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()
                    || Files.size(file) > MAX_INPUT_BYTES) {
                return null;
            }
            try (var input = Files.newInputStream(file)) {
                var bytes = input.readNBytes((int) MAX_INPUT_BYTES + 1);
                return bytes.length > MAX_INPUT_BYTES ? null : sha256(bytes);
            }
        } catch (IOException _) {
            return null;
        }
    }

    /**
     * @return the administration directory a link file names; empty when the file is no regular file, is over the
     *         pointer bound, lacks the {@code gitdir:} prefix or names nothing; a symbolic link, a FIFO and a device are
     *         none, so a worker's file is never followed and never blocks the read
     */
    private static Optional<Path> administration(Path linkFile) {
        try {
            var attributes = Files.readAttributes(linkFile, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!attributes.isRegularFile()) {
                return Optional.empty();
            }
            String content;
            try (var input = Files.newInputStream(linkFile)) {
                var bytes = input.readNBytes((int) GitMetadataPaths.POINTER_FILE_LIMIT + 1);
                if (bytes.length > GitMetadataPaths.POINTER_FILE_LIMIT) {
                    return Optional.empty();
                }
                content = new String(bytes, StandardCharsets.UTF_8).strip();
            }
            if (!content.startsWith(GITDIR_PREFIX)) {
                return Optional.empty();
            }
            var target = content.substring(GITDIR_PREFIX.length()).strip();
            if (target.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(linkFile.getParent().resolve(target).toAbsolutePath().normalize());
        } catch (IOException _) {
            return Optional.empty();
        }
    }

    private static Path resolve(Path directory, String value) {
        var path = Path.of(value);
        return (path.isAbsolute() ? path : directory.resolve(path)).toAbsolutePath().normalize();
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
