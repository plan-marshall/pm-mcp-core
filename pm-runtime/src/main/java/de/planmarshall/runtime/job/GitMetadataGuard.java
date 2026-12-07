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
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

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

    private static final String STORE = "store";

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
     * One monitor per project: {@code record}, {@code rebaseline} and the read-compute-write of {@code advance} run
     * under it, so two of them cannot interleave — a stale advance would otherwise overwrite a baseline another call
     * wrote in between, and could publish a readable baseline over a withheld one.
     */
    private final Map<Path, Object> monitors = new ConcurrentHashMap<>();

    private Object monitor(Path key) {
        return monitors.computeIfAbsent(key, _ -> new Object());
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
            if (unwritten.contains(key)) {
                return;
            }
            if (stored(store) instanceof Stored.Unreadable) {
                return;
            }
            var digest = GitMetadataDigest.of(key);
            if (digest.containsKey(GitMetadataDigest.UNREADABLE)) {
                if (acceptedUnreadable(store)) {
                    return;
                }
                write(key, store, GitMetadataBaseline.withholding());
                return;
            }
            if (stored(store) instanceof Stored.Readable) {
                return;
            }
            write(key, store, GitMetadataBaseline.of(digest));
        }
    }

    /** @return whether the operator accepted an unreadable tree and the store holds that acceptance */
    private static boolean acceptedUnreadable(GitMetadataBaselineStore store) {
        return stored(store) instanceof Stored.Readable(var baseline) && !baseline.withheld()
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
        if (unwritten.contains(key)) {
            return unreadable();
        }
        return switch (stored(store)) {
            case Stored.Unreadable() -> unreadable();
            case Stored.Absent() -> new Unchanged();
            case Stored.Readable(var baseline) -> baseline.withheld()
                    ? unreadable()
                    : differences(baseline.parts(), GitMetadataDigest.of(key));
        };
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
            write(key, store, GitMetadataBaseline.of(GitMetadataDigest.of(key)));
        }
    }

    /**
     * Moves the baseline over the parts a legitimate server {@code git} job changed, and over those only (ADR
     * {@code runtime-job/026}). The caller advances only after a job whose pre-check read {@link Unchanged} and that
     * ended {@code succeeded}.
     * <p>
     * A worktree operation advances the parts of the one worktree its argv names, passed as {@code worktreeParts}: a
     * part that exists on both sides is kept as the baseline holds it, so a worker's write stays a difference, and no
     * other worktree's part is touched. A {@code push} advances a configuration part only when every entry that changed
     * since the job's own snapshot, taken before it started, is a key a {@code push -u} writes — a
     * {@code branch.<name>} header, a {@code branch.<name>.remote} naming a configured remote and a
     * {@code branch.<name>.merge} — so a worker's entry in the window stays a difference and a form the reader cannot
     * place is fail-closed. Nothing is advanced for a project whose baseline is absent, withheld or refused, nor for an
     * unreadable tree, which turns the baseline {@code withheld}.
     *
     * @param projectRoot            the canonical enrolled project root
     * @param store                  the project's baseline store
     * @param advance                what the job's operation can change
     * @param worktreeParts          the part names of the worktree the job names; empty for another operation
     * @param configurationSnapshot  the configuration entries as they were before the job started; empty for another
     *                               operation
     */
    public void advance(Path projectRoot, GitMetadataBaselineStore store, Advance advance,
            SortedSet<String> worktreeParts, SortedMap<String, String> configurationSnapshot) {
        var key = key(projectRoot);
        Objects.requireNonNull(store, STORE);
        Objects.requireNonNull(advance, "advance");
        Objects.requireNonNull(worktreeParts, "worktreeParts");
        Objects.requireNonNull(configurationSnapshot, "configurationSnapshot");
        synchronized (monitor(key)) {
            if (advance == Advance.NONE || unwritten.contains(key)) {
                return;
            }
            if (!(stored(store) instanceof Stored.Readable(var baseline)) || baseline.withheld()) {
                return;
            }
            var current = GitMetadataDigest.of(key);
            if (current.containsKey(GitMetadataDigest.UNREADABLE)) {
                write(key, store, GitMetadataBaseline.withholding());
                return;
            }
            var advanced = switch (advance) {
                case WORKTREE -> advancedWorktreeParts(key, baseline.parts(), current, worktreeParts);
                case BRANCH_CONFIG -> advancedConfigurationParts(key, baseline.parts(), current,
                        configurationSnapshot);
                case NONE -> baseline.parts();
            };
            if (!advanced.equals(baseline.parts())) {
                write(key, store, GitMetadataBaseline.of(advanced));
            }
        }
    }

    /**
     * Takes the target worktree's parts the job created and drops those it removed; a part on both sides stays as it is,
     * and a part the job's own operation does not derive — a {@code config.worktree}, or a {@code commondir} that leaves
     * the git directory — is never taken, so what a worker wrote in the window stays a difference.
     */
    private static SortedMap<String, String> advancedWorktreeParts(Path root, Map<String, String> baseline,
            Map<String, String> current, SortedSet<String> worktreeParts) {
        var advanced = new TreeMap<>(baseline);
        for (var name : worktreeParts) {
            if (current.containsKey(name) && !baseline.containsKey(name)) {
                if (derivedWorktreePart(root, name)) {
                    advanced.put(name, current.get(name));
                }
            } else if (baseline.containsKey(name) && !current.containsKey(name)) {
                advanced.remove(name);
            }
        }
        return advanced;
    }

    /**
     * @return whether the job's own {@code git worktree} operation derives the part: its link file, its {@code gitdir},
     *         and a {@code commondir} that names a relative path inside the git directory. A {@code config.worktree} is
     *         never derived, and neither is a {@code commondir} whose value a worker chose to leave the git directory.
     */
    private static boolean derivedWorktreePart(Path root, String name) {
        if (name.equals(GitMetadataPaths.GIT) || name.endsWith("/" + GitMetadataPaths.GIT)
                || name.endsWith("/gitdir")) {
            return true;
        }
        if (!name.endsWith("/commondir")) {
            return false;
        }
        var file = root.resolve(name);
        try {
            var value = Files.readString(file).strip();
            var target = Path.of(value);
            if (target.isAbsolute()) {
                return false;
            }
            var administration = file.getParent();
            var resolved = administration.resolve(target).toAbsolutePath().normalize();
            return resolved.startsWith(administration.getParent().getParent());
        } catch (IOException | InvalidPathException _) {
            return false;
        }
    }

    /**
     * Takes a configuration part only when every entry that changed since the job's snapshot is one a {@code push -u}
     * writes, so a worker's entry in the window stays a difference.
     */
    private static SortedMap<String, String> advancedConfigurationParts(Path root, Map<String, String> baseline,
            Map<String, String> current, Map<String, String> snapshot) {
        var after = GitMetadataDigest.configurationEntries(root);
        var advanceable = GitMetadataDigest.advanceableConfigurationEntries(root);
        var names = new TreeSet<String>();
        names.addAll(snapshot.keySet());
        names.addAll(after.keySet());
        var changed = new TreeSet<String>();
        for (var name : names) {
            if (!Objects.equals(snapshot.get(name), after.get(name))) {
                changed.add(name);
            }
        }
        var advanced = new TreeMap<>(baseline);
        if (changed.isEmpty() || !advanceable.containsAll(changed)) {
            return advanced;
        }
        for (var name : GitMetadataDigest.configurationParts(root)) {
            if (current.containsKey(name)) {
                advanced.put(name, current.get(name));
            }
        }
        return advanced;
    }

    private void write(Path key, GitMetadataBaselineStore store, GitMetadataBaseline baseline) {
        try {
            store.write(baseline);
            unwritten.remove(key);
        } catch (UncheckedIOException _) {
            // a write that failed before its rename left the store as it was; after it, only the durability failed. The
            // project is held either way, so it is never compared silently against a baseline the store may not hold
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

    private static Stored stored(GitMetadataBaselineStore store) {
        try {
            return store.read().<Stored>map(Stored.Readable::new).orElseGet(Stored.Absent::new);
        } catch (StoreRefusal | UncheckedIOException _) {
            return new Stored.Unreadable();
        }
    }

    private static Path key(Path projectRoot) {
        return Objects.requireNonNull(projectRoot, "projectRoot").toAbsolutePath().normalize();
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
