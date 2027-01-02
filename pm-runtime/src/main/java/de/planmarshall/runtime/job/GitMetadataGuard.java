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

import static de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.GitMetadataBaseline;
import de.planmarshall.core.store.GitMetadataBaselineStore;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The baseline of a project's git metadata and its comparison (PM-WATCH-JOB-48): {@code record} takes the digest at a
 * worker's spawn, {@code verify} compares the metadata at the two points the specification names, {@code rebaseline} is
 * the operator's act that ends a hold, and {@code advance} moves the baseline over the parts a legitimate server
 * {@code git} job changed. The guard never changes a file of the project and never repairs the git metadata.
 * <p>
 * The baseline is persisted below the project's store (ADR {@code runtime-job/026}): the first spawn of a project the
 * store holds no baseline for takes it, a later spawn keeps the stored one, and a runtime restart reads it instead of
 * baselining the tree as it then stands, so a tree tampered with before the restart is a difference and not the new
 * baseline. Ending the running worker does not revert what that worker wrote. A baseline of a tree that was unreadable
 * when it would have been taken is stored {@code withheld}: every comparison answers {@code Changed} with the
 * fail-closed part until the operator's {@code rebaseline} accepts the state.
 * <p>
 * A store that cannot be written, or whose document is refused, is read as the fail-closed part
 * {@code unreadable}: the guard neither repairs nor overwrites it from {@code record}, {@code verify} or
 * {@code advance} (only the operator's {@code rebaseline} replaces it), and a project without a baseline it can vouch
 * for is never silently compared. The hold of a write that failed is not cleared by a later spawn.
 * <p>
 * A project without git has the empty baseline ({@code record} stores the empty digest), so a {@code .git} created
 * later is a difference and answers {@code Changed}.
 *
 * @since 0.1
 */
public final class GitMetadataGuard {

    private static final CuiLogger LOGGER = new CuiLogger(GitMetadataGuard.class);

    private static final String STORE = "store";

    /** The prefix of a link file's record, and the names of a worktree record's administration files. */
    private static final String GITDIR_PREFIX = "gitdir:";
    private static final String WORKTREES = "worktrees";
    private static final String GITDIR = "gitdir";
    private static final String CONFIG_WORKTREE = "config.worktree";

    /** The number of monitors one JVM holds for the projects it guards: a bounded set. */
    private static final int MONITOR_COUNT = 64;

    /**
     * The monitors of this JVM, indexed by the canonical project path's hash: a bounded set, so a long-lived runtime
     * cannot grow it without bound. Two projects may share one monitor, which serialises them without changing the
     * result. The file lock of the store carries the same exclusion across processes.
     */
    private static final Object[] MONITORS = monitors();

    private static Object[] monitors() {
        var created = new Object[MONITOR_COUNT];
        for (var index = 0; index < MONITOR_COUNT; index++) {
            created[index] = new Object();
        }
        return created;
    }

    /**
     * The parts a legitimate server {@code git} job may advance the baseline over: the operations whose argv names
     * them, and nothing else.
     */
    public enum Advance {

        /** The job is no git operation whose parts are known: nothing is advanced. */
        NONE,

        /** The job created or removed a linked worktree: its link and administration files move in or out. */
        WORKTREE,

        /** The job changed the branch-tracking configuration: the configuration parts are taken. */
        BRANCH_CONFIG
    }

    /**
     * The projects whose baseline could not be written in this runtime: a project holds no baseline the store can
     * vouch for, so every comparison answers {@link Changed} with the fail-closed part until a write succeeds.
     */
    private final Set<Path> unwritten = ConcurrentHashMap.newKeySet();

    /**
     * The projects whose last read-modify-write did not obtain the store's lock: a hold for that operation only, cleared
     * by the next operation that obtains the lock and reads a consistent stored state, so the guard's own hold never
     * outlives the contention. A lock that stays untaken keeps it, and so does a stored baseline the comparison refuses
     * or withholds. The project-level hold the change sink raises on the
     * comparison taken while it is set is the operator's {@code rebaseline} to release, as for any difference (ADR
     * {@code runtime-job/027}).
     */
    private final Set<Path> lockNotTaken = ConcurrentHashMap.newKeySet();

    /** The worktrees this process creates, removes or renews at the moment. */
    private final Set<Path> changing = ConcurrentHashMap.newKeySet();

    private final AtomicLong endedChanges = new AtomicLong();

    /**
     * The monitors of this JVM, indexed by the canonical project path's hash: {@code record}, {@code rebaseline} and the
     * read-compute-write of {@code advance} run under one, so two of them cannot interleave — a stale advance would
     * otherwise overwrite a baseline another call wrote in between, and could publish a readable baseline over a
     * withheld one.
     */
    private static Object monitor(Path key) {
        return MONITORS[Math.floorMod(key.hashCode(), MONITOR_COUNT)];
    }

    /**
     * Takes the baseline of a project when the store holds none and its metadata can be read. A stored baseline, of a
     * readable tree or {@code withheld} for an unreadable one, is kept, so a later spawn never re-blesses what a worker
     * wrote in between and a withheld project is cleared by the operator's act alone.
     * <p>
     * A tree that is unreadable now takes the {@code withheld} baseline, also when the store held a readable one: the
     * stored parts no longer describe the tree, and every comparison is refused until the operator's
     * {@link #rebaseline(Path, GitMetadataBaselineStore)}.
     *
     * @param projectRoot the canonical enrolled project root
     * @param store       the project's baseline store
     */
    // java:S6213 does not apply: the specification names the method 'record' for the baseline it takes at a worker's
    // spawn, so the name is part of the plan's contract.
    @SuppressWarnings("java:S6213")
    public void record(Path projectRoot, GitMetadataBaselineStore store) {
        var key = key(projectRoot);
        Objects.requireNonNull(store, STORE);
        synchronized (monitor(key)) {
            locked(key, store, () -> recordLocked(key, store));
        }
    }

    private void recordLocked(Path key, GitMetadataBaselineStore store) {
        if (unwritten.contains(key)) {
            return;
        }
        var stored = stored(key, store);
        if (stored instanceof Stored.Unreadable
                || (stored instanceof Stored.Readable(var held) && held.withheld())) {
            // a refused or withheld baseline keeps the hold: this operation read no state to compare against
            return;
        }
        lockNotTaken.remove(key);
        var digest = digest(key);
        if (digest.containsKey(GitMetadataDigest.UNREADABLE)) {
            if (acceptedUnreadable(key, store)) {
                return;
            }
            write(key, store, GitMetadataBaseline.withholding());
            return;
        }
        if (stored instanceof Stored.Readable) {
            return;
        }
        write(key, store, GitMetadataBaseline.of(digest));
    }

    /** @return whether the operator accepted an unreadable tree and the store holds that acceptance */
    private static boolean acceptedUnreadable(Path key, GitMetadataBaselineStore store) {
        return stored(key, store) instanceof Stored.Readable(var baseline) && !baseline.withheld()
                && baseline.parts().containsKey(GitMetadataDigest.UNREADABLE);
    }

    /**
     * Compares the project's git metadata with the stored baseline.
     *
     * @param projectRoot the canonical enrolled project root
     * @param store       the project's baseline store
     * @return {@link Unchanged} for a project without a baseline or with an unchanged metadata tree, otherwise
     *         {@link Changed} with the parts that differ; an unreadable stored baseline is {@link Changed} with the
     *         fail-closed part
     */
    public Verdict verify(Path projectRoot, GitMetadataBaselineStore store) {
        var key = key(projectRoot);
        Objects.requireNonNull(store, STORE);
        if (unwritten.contains(key) || lockNotTaken.contains(key)) {
            return unreadable();
        }
        return switch (stored(key, store)) {
            case Stored.Unreadable() -> unreadable();
            case Stored.Absent() -> new Unchanged();
            case Stored.Readable(var baseline) -> baseline.withheld()
                    ? unreadable()
                    : differences(baseline.parts(), digest(key));
        };
    }

    /**
     * The digests the metadata of the project has now, in the baseline's vocabulary: the current side of a
     * {@link Changed} verdict, for the facts of the cause the change raises.
     *
     * @param projectRoot the canonical enrolled project root
     * @return the current digest of every part the digest walk reads, by part name
     */
    public SortedMap<String, String> currentDigests(Path projectRoot) {
        return digest(key(projectRoot));
    }

    /**
     * Moves the baseline to the metadata as it is now: the operator's act that ends a hold. An unreadable tree can be
     * accepted this way, which stores the fail-closed part as the baseline and ends the refusal.
     *
     * @param projectRoot the canonical enrolled project root
     * @param store       the project's baseline store
     */
    public void rebaseline(Path projectRoot, GitMetadataBaselineStore store) {
        var key = key(projectRoot);
        Objects.requireNonNull(store, STORE);
        synchronized (monitor(key)) {
            locked(key, store, () -> write(key, store, GitMetadataBaseline.of(digest(key))));
        }
    }

    /**
     * Moves the baseline to the metadata as it is now only when the live digests still equal {@code shown}, compared
     * under the guard's monitor and the baseline store's lock; when they differ, nothing is written and {@code false}
     * is answered. The deferred assembly adapter implements the {@code HoldActs.GitBaseline} seam over this
     * compare-and-write operation.
     *
     * @param projectRoot the canonical enrolled project root
     * @param store       the project's baseline store
     * @param shown       the digests the operator was shown and confirmed
     * @return {@code true} if the baseline was written, {@code false} if the metadata changed since shown or the
     *         store could not be written
     */
    public boolean rebaseline(Path projectRoot, GitMetadataBaselineStore store, SortedMap<String, String> shown) {
        var key = key(projectRoot);
        Objects.requireNonNull(store, STORE);
        Objects.requireNonNull(shown, "shown");
        var written = new boolean[1];
        synchronized (monitor(key)) {
            locked(key, store, () -> {
                var current = digest(key);
                if (!current.equals(shown)) {
                    return;
                }
                write(key, store, GitMetadataBaseline.of(current));
                written[0] = true;
            });
        }
        return written[0];
    }

    /**
     * Moves the baseline over the parts a legitimate server {@code git} job changed, and over those only (ADR
     * {@code runtime-job/026}). The caller advances only after a job whose pre-check read {@link Unchanged} and that
     * ended {@code succeeded}.
     * <p>
     * A worktree operation advances the parts of the one worktree its argv names, passed as {@code worktreeParts}: a
     * part that exists on both sides is kept as the baseline holds it, unless the job's operation rewrote it and the
     * bytes prove the derivation — a moved or repaired record's {@code gitdir} — so a worker's entry outside the
     * eligible set stays a difference, and no other worktree's part is touched. A {@code push} advances a configuration part only when every entry that changed
     * since the job's own snapshot, taken before it started, is a key a {@code push -u} writes — a
     * {@code branch.<name>.remote} naming a configured remote and a {@code branch.<name>.merge} — read as git lists the
     * text, so a worker's entry in the window stays a difference and a text git cannot list is fail-closed. A worktree part is taken only when the job's own operation derives it from the read it is
     * validated on: a link file that names its record back, a {@code gitdir} that names its link back, and a
     * {@code commondir} that names the git directory itself. Nothing is advanced for a project whose baseline is absent,
     * withheld or refused, nor for an unreadable tree, which turns the baseline {@code withheld}.
     * <p>
     * This overload serves a caller that names no {@code git worktree} subcommand: the runner always passes the
     * subcommand of the operation it ran, so no production code names none, and the tests state with it that no rewrite
     * of a record's {@code gitdir} is derived.
     *
     * @param projectRoot            the canonical enrolled project root
     * @param store                  the project's baseline store
     * @param advance                what the job's operation can change
     * @param worktreeParts          the part names of the worktree the job names; empty for another operation
     * @param configurationSnapshot  the configuration entries as they were before the job started; empty for another
     *                               operation
     */
    public void advance(Path projectRoot, GitMetadataBaselineStore store, Advance advance,
            SortedSet<String> worktreeParts, GitMetadataDigest.Configuration configurationSnapshot) {
        advance(projectRoot, store, advance, worktreeParts, configurationSnapshot, null);
    }

    /**
     * @param projectRoot            the canonical enrolled project root
     * @param store                  the project's baseline store
     * @param advance                what the job's operation can change
     * @param worktreeParts          the part names of the worktree the job names; empty for another operation
     * @param configurationSnapshot  the configuration entries as they were before the job started; empty for another
     *                               operation
     * @param worktreeSubcommand     the {@code git worktree} subcommand that ran, or {@code null} when the caller names
     *                               none; only {@code move} and {@code repair} derive a rewritten record {@code gitdir}
     */
    public void advance(Path projectRoot, GitMetadataBaselineStore store, Advance advance,
            SortedSet<String> worktreeParts, GitMetadataDigest.Configuration configurationSnapshot,
            @Nullable String worktreeSubcommand) {
        var key = key(projectRoot);
        Objects.requireNonNull(store, STORE);
        Objects.requireNonNull(advance, "advance");
        Objects.requireNonNull(worktreeParts, "worktreeParts");
        Objects.requireNonNull(configurationSnapshot, "configurationSnapshot");
        var configuration = advance == Advance.BRANCH_CONFIG ? GitMetadataDigest.configuration(key)
                : GitMetadataDigest.Configuration.NONE;
        synchronized (monitor(key)) {
            locked(key, store, () -> advanceLocked(key, store, advance, worktreeParts, configurationSnapshot,
                    configuration, worktreeSubcommand));
        }
    }

    private void advanceLocked(Path key, GitMetadataBaselineStore store, Advance advance,
            SortedSet<String> worktreeParts, GitMetadataDigest.Configuration configurationSnapshot,
            GitMetadataDigest.Configuration configuration, @Nullable String worktreeSubcommand) {
        if (advance == Advance.NONE || unwritten.contains(key)) {
            return;
        }
        var stored = stored(key, store);
        if (stored instanceof Stored.Unreadable
                || (stored instanceof Stored.Readable(var held) && held.withheld())) {
            // a refused or withheld baseline keeps the hold: this operation read no state to advance over
            return;
        }
        lockNotTaken.remove(key);
        if (!(stored instanceof Stored.Readable(var baseline))) {
            return;
        }
        var current = digest(key);
        if (current.containsKey(GitMetadataDigest.UNREADABLE)) {
            if (baseline.parts().containsKey(GitMetadataDigest.UNREADABLE)) {
                // an operator-accepted unreadable baseline stays accepted; an advance does not re-withhold it
                return;
            }
            write(key, store, GitMetadataBaseline.withholding());
            return;
        }
        var advanced = switch (advance) {
            case WORKTREE -> advancedWorktreeParts(key, baseline.parts(), current, worktreeParts, worktreeSubcommand);
            case BRANCH_CONFIG -> configurationMatchesDigest(configuration, current)
                    ? advancedConfigurationParts(baseline.parts(), configurationSnapshot, configuration)
                    : baseline.parts();
            case NONE -> baseline.parts();
        };
        if (!advanced.equals(baseline.parts())) {
            write(key, store, GitMetadataBaseline.of(advanced));
        }
    }

    /**
     * @return whether the configuration the advance read before the lock is the one the locked digest took, so the
     *         entries a baseline would persist are the entries of the tree the baseline is compared with; a read the
     *         lock window's write has superseded advances nothing, so the next comparison reports the difference
     */
    private static boolean configurationMatchesDigest(GitMetadataDigest.Configuration configuration,
            SortedMap<String, String> digest) {
        for (var part : configuration.parts().entrySet()) {
            if (!Objects.equals(digest.get(part.getKey()), part.getValue())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Takes the target worktree's parts the job created, drops those it removed, and takes a part both sides hold only
     * when the job's own operation rewrote it and the bytes prove the derivation: a {@code git worktree move} and a
     * {@code git worktree repair} rewrite the record's {@code gitdir}, so a legitimate move is advanced and a
     * {@code config.worktree} a worker wrote in the window stays a difference.
     */
    private static SortedMap<String, String> advancedWorktreeParts(Path root, Map<String, String> baseline,
            Map<String, String> current, SortedSet<String> worktreeParts, @Nullable String worktreeSubcommand) {
        var advanced = new TreeMap<>(baseline);
        for (var name : worktreeParts) {
            if (current.containsKey(name) && (!baseline.containsKey(name)
                    || (rewritesGitdir(worktreeSubcommand) && kind(name) == PartKind.GITDIR
                    && !Objects.equals(baseline.get(name), current.get(name))))) {
                // only a move or a repair rewrites a record's gitdir; every other part both sides hold stays as the
                // baseline holds it, so a worker's rewrite of it — a lock window's appended byte included — stays a
                // difference
                takeDerived(root, current, name, advanced);
            } else if (!current.containsKey(name) && baseline.containsKey(name) && removable(root, name)) {
                advanced.remove(name);
            }
        }
        return advanced;
    }

    /** @return whether the {@code git worktree} subcommand itself rewrites the record's {@code gitdir} */
    private static boolean rewritesGitdir(@Nullable String worktreeSubcommand) {
        return "move".equals(worktreeSubcommand) || "repair".equals(worktreeSubcommand);
    }

    /** Takes a part's current digest when the job's operation derives it, and the read agrees with the digest it names. */
    private static void takeDerived(Path root, Map<String, String> current, String name,
            Map<String, String> advanced) {
        var derived = derivedWorktreePart(root, name);
        if (derived.isPresent() && derived.get().equals(current.get(name))) {
            advanced.put(name, derived.get());
        }
    }

    /**
     * @return the digest of the part when the job's own {@code git worktree} operation derives it, from the same read the
     *         derivation is checked on; empty for a {@code config.worktree}, a link file that names no record back, a
     *         {@code gitdir} that names no link back, and a {@code commondir} that is not the git directory
     */
    private static Optional<String> derivedWorktreePart(Path root, String name) {
        var file = root.resolve(name);
        var bytes = readBounded(file);
        if (bytes.isEmpty()) {
            return Optional.empty();
        }
        var derived = switch (kind(name)) {
            case LINK -> namesRecordBack(root, file, bytes.get());
            case GITDIR -> namesLinkBack(file, bytes.get());
            case COMMONDIR -> namesGitDirectory(root, file, bytes.get());
            case OTHER -> false;
        };
        return derived ? Optional.of(GitMetadataDigest.digestOf(bytes.get())) : Optional.empty();
    }

    /** @return the bytes of a worker-writable part; empty when it is absent, over its bound or unreadable */
    private static Optional<byte[]> readBounded(Path file) {
        try {
            if (!Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                return Optional.empty();
            }
        } catch (IOException _) {
            return Optional.empty();
        }
        return GitMetadataDigest.openNoFollow(file, GitMetadataDigest.MAX_INPUT_BYTES);
    }

    /**
     * @return whether the job's operation can have removed the part: a link file leaves with its worktree directory, and
     *         a record's administration file leaves only with the record itself, so the part's own directory must be
     *         gone. A part whose directory still exists was not removed by the operation, and a worker's deletion of it
     *         stays a difference.
     */
    private static boolean removable(Path root, String name) {
        var file = root.resolve(name).toAbsolutePath().normalize();
        return !Files.exists(file.getParent(), LinkOption.NOFOLLOW_LINKS);
    }

    /** The kinds of part a {@code git worktree} operation derives. */
    private enum PartKind {
        LINK, GITDIR, COMMONDIR, OTHER
    }

    private static PartKind kind(String name) {
        if (GitMetadataPaths.GIT.equals(name) || name.endsWith("/" + GitMetadataPaths.GIT)) {
            return PartKind.LINK;
        }
        if (name.endsWith("/gitdir")) {
            return PartKind.GITDIR;
        }
        return name.endsWith("/commondir") ? PartKind.COMMONDIR : PartKind.OTHER;
    }

    /** @return whether the link file names a record under the worktree registry, and that record names the link back */
    private static boolean namesRecordBack(Path root, Path link, byte[] bytes) {
        var target = pointer(new String(bytes, StandardCharsets.UTF_8), GITDIR_PREFIX);
        if (target.isEmpty()) {
            return false;
        }
        Path administration;
        try {
            administration = link.getParent().resolve(target.get()).toAbsolutePath().normalize();
        } catch (InvalidPathException _) {
            return false;
        }
        var gitDirectory = GitMetadataPaths.of(root).gitDirectory();
        if (gitDirectory == null || !administration.startsWith(gitDirectory.resolve(WORKTREES))) {
            return false;
        }
        return recordNames(administration.resolve(GITDIR), link);
    }

    /** @return whether the record's {@code gitdir} names the link file */
    private static boolean recordNames(Path gitdir, Path link) {
        var content = content(gitdir);
        if (content.isEmpty()) {
            return false;
        }
        try {
            return gitdir.getParent().resolve(content.get()).toAbsolutePath().normalize()
                    .equals(link.toAbsolutePath().normalize());
        } catch (InvalidPathException _) {
            return false;
        }
    }

    /** @return whether the {@code gitdir} record names a link file that names the record back */
    private static boolean namesLinkBack(Path gitdir, byte[] bytes) {
        var administration = gitdir.getParent();
        var target = pointer(new String(bytes, StandardCharsets.UTF_8), "");
        if (target.isEmpty()) {
            return false;
        }
        try {
            return namesBack(administration.resolve(target.get()), administration);
        } catch (InvalidPathException _) {
            return false;
        }
    }

    /** @return whether the {@code commondir} names the git directory itself */
    private static boolean namesGitDirectory(Path root, Path commondir, byte[] bytes) {
        var gitDirectory = GitMetadataPaths.of(root).gitDirectory();
        if (gitDirectory == null) {
            return false;
        }
        var value = new String(bytes, StandardCharsets.UTF_8).strip();
        if (value.isEmpty()) {
            return false;
        }
        try {
            var target = Path.of(value);
            return !target.isAbsolute()
                    && commondir.getParent().resolve(target).toAbsolutePath().normalize().equals(gitDirectory);
        } catch (InvalidPathException _) {
            return false;
        }
    }

    /** @return whether the link file names the administration directory back */
    private static boolean namesBack(Path link, Path administration) {
        var content = content(link);
        if (content.isEmpty() || !content.get().startsWith(GITDIR_PREFIX)) {
            return false;
        }
        try {
            return link.getParent().resolve(content.get().substring(GITDIR_PREFIX.length()).strip())
                    .toAbsolutePath().normalize().equals(administration);
        } catch (InvalidPathException _) {
            return false;
        }
    }

    /** @return the stripped content of a worker-writable pointer file; empty when it is over its bound or unreadable */
    private static Optional<String> content(Path file) {
        return readBounded(file).map(bytes -> new String(bytes, StandardCharsets.UTF_8).strip());
    }

    /** @return the value after the prefix; empty when the text lacks it or names nothing */
    private static Optional<String> pointer(String content, String prefix) {
        var stripped = content.strip();
        if (!stripped.startsWith(prefix)) {
            return Optional.empty();
        }
        var value = stripped.substring(prefix.length()).strip();
        return value.isEmpty() ? Optional.empty() : Optional.of(value);
    }

    /**
     * Takes the configuration parts only when every entry that changed since the job's snapshot is one a {@code push -u}
     * writes, and takes them from the same read the decision was made on, so a value a worker wrote between two reads is
     * never persisted. The read is taken before the store lock, so no lock a job waits on is held while git lists a
     * configuration file.
     */
    private static SortedMap<String, String> advancedConfigurationParts(Map<String, String> baseline,
            GitMetadataDigest.Configuration snapshot, GitMetadataDigest.Configuration configuration) {
        var advanced = new TreeMap<>(baseline);
        if (snapshot.unreadable() || configuration.unreadable()) {
            // a text git cannot list is never advanced: the rows of a refused text are no evidence of a push's write
            return advanced;
        }
        for (var part : configuration.parts().keySet()) {
            if (!Objects.equals(snapshot.parts().get(part), baseline.get(part))) {
                // the snapshot is not the baseline, so a write before it is not the job's: advance nothing
                return advanced;
            }
        }
        var names = new TreeSet<String>();
        names.addAll(snapshot.entries().keySet());
        names.addAll(configuration.entries().keySet());
        var changed = new TreeSet<String>();
        for (var name : names) {
            if (!Objects.equals(snapshot.entries().get(name), configuration.entries().get(name))) {
                changed.add(name);
            }
        }
        if (changed.isEmpty() || !configuration.advanceable().containsAll(changed)) {
            return advanced;
        }
        configuration.parts().forEach((part, digest) -> {
            if (!part.endsWith("/" + CONFIG_WORKTREE)) {
                advanced.put(part, digest);
            }
        });
        return advanced;
    }

    private void write(Path key, GitMetadataBaselineStore store, GitMetadataBaseline baseline) {
        try {
            store.write(baseline);
            unwritten.remove(key);
            lockNotTaken.remove(key);
        } catch (UncheckedIOException e) {
            // a write that failed before its rename left the store as it was; after it, only the durability failed. The
            // project is held either way, so it is never compared silently against a baseline the store may not hold
            LOGGER.warn(e, WARN.GIT_METADATA_STORAGE_FAULT, key, "written", e.getMessage());
            unwritten.add(key);
        }
    }

    /**
     * Runs a read-modify-write of the store under its advisory lock, so two runtimes on one project's store serialise
     * it. A lock that cannot be taken is a hold of this operation, never a comparison against a state the store may not
     * hold: a lock another holder released is retried by the next operation, a lock file that cannot be opened holds the
     * project until the storage fault is gone. The action ends the hold where it reads a consistent stored state (a
     * {@code rebaseline}'s write ends it too); a lock that stays untaken, and a stored baseline the comparison refuses
     * or withholds, keep it.
     */
    private void locked(Path key, GitMetadataBaselineStore store, Runnable action) {
        try {
            store.locked(action);
        } catch (GitMetadataBaselineStore.LockNotTakenException e) {
            LOGGER.warn(e, WARN.GIT_METADATA_STORAGE_FAULT, key, "locked", e.getMessage());
            lockNotTaken.add(key);
        } catch (UncheckedIOException e) {
            LOGGER.warn(e, WARN.GIT_METADATA_STORAGE_FAULT, key, "locked", e.getMessage());
            unwritten.add(key);
        }
    }

    private static Verdict differences(SortedMap<String, String> baseline, SortedMap<String, String> current) {
        var parts = GitMetadataDigest.differences(baseline, current);
        return parts.isEmpty() ? new Unchanged() : new Changed(parts);
    }

    private static Verdict unreadable() {
        return new Changed(new TreeSet<>(Set.of(GitMetadataDigest.UNREADABLE)));
    }

    private static Stored stored(Path key, GitMetadataBaselineStore store) {
        try {
            return store.read().<Stored>map(Stored.Readable::new).orElseGet(Stored.Absent::new);
        } catch (StoreRefusal | UncheckedIOException e) {
            LOGGER.warn(e, WARN.GIT_METADATA_STORAGE_FAULT, key, "read", e.getMessage());
            return new Stored.Unreadable();
        }
    }

    /**
     * This process begins to create, to remove or to renew a worktree. Until {@link #endChange} git writes or deletes
     * its files one by one, and one that cannot be read does not make the metadata unreadable; every other one still
     * does.
     *
     * @param worktree the canonical root of the worktree
     */
    void beginChange(Path worktree) {
        changing.add(worktree);
    }

    /** @param worktree the canonical root of the worktree whose change has ended, however it did */
    void endChange(Path worktree) {
        // counted first: a reading that no longer finds the change reads the files again
        endedChanges.incrementAndGet();
        changing.remove(worktree);
    }

    /** @return how many changes of worktrees have ended, so that a comparison sees whether one did while it read */
    long endedChanges() {
        return endedChanges.get();
    }

    /** Reads the files again when they could not be read and a change ended meanwhile, which may have been the reason. */
    private SortedMap<String, String> digest(Path key) {
        while (true) {
            var ended = endedChanges.get();
            var digest = GitMetadataDigest.of(key,
                    part -> changing.stream().anyMatch(tree -> GitMetadataDigest.isPartOf(key, tree, part)));
            if (!digest.containsKey(GitMetadataDigest.UNREADABLE) || ended == endedChanges.get()) {
                return digest;
            }
        }
    }

    private static Path key(Path projectRoot) {
        var normalized = Objects.requireNonNull(projectRoot, "projectRoot").toAbsolutePath().normalize();
        try {
            return normalized.toRealPath();
        } catch (IOException _) {
            return normalized;
        }
    }

    /** What the store held at the moment of the read. */
    private sealed interface Stored permits Stored.Absent, Stored.Readable, Stored.Unreadable {

        /** The project holds no baseline. */
        record Absent() implements Stored {
        }

        /** The project holds a readable baseline. */
        record Readable(GitMetadataBaseline baseline) implements Stored {
        }

        /** The project holds a document that is refused, torn or foreign, or one that cannot be read. */
        record Unreadable() implements Stored {
        }
    }

    /** What a comparison found. */
    public sealed interface Verdict permits Unchanged, Changed {
    }

    /** The git metadata is unchanged, or the project holds no baseline to compare with. */
    public record Unchanged() implements Verdict {
    }

    /**
     * The git metadata differs.
     *
     * @param parts the names of the parts that differ, sorted; never their contents
     * @since 0.1
     */
    public record Changed(SortedSet<String> parts) implements Verdict {

        /** @throws NullPointerException if the parts are {@code null} */
        public Changed {
            Objects.requireNonNull(parts, "parts");
            parts = Collections.unmodifiableSortedSet(new TreeSet<>(parts));
        }
    }
}
