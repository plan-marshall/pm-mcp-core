/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The snapshot of a plan task (PM-IMPL-7): the sorted path-and-content digest set of the worktree's paths changed since
 * the base, taken when the task starts and when it ends.
 * <p>
 * A snapshot is either {@link State#MEASURED}, holding one {@link Entry} per changed path in path order, or
 * {@link State#UNAVAILABLE}, holding the reason it could not be taken and no entry. An unavailable snapshot is never an
 * empty set: an empty measured snapshot says that no path differs from the base, an unavailable one says nothing about
 * the tree. An entry whose digest is {@code null} is a path changed since the base that the worktree no longer holds.
 * <p>
 * The paths a task changed are the paths whose digest differs between the previous task's end snapshot and this task's
 * end snapshot ({@link #changedPathsSince(TaskSnapshot)}): a path only one of the two holds, or one both hold with
 * different digests. The first task's predecessor is the base, the empty measured set. Because every task is measured
 * against its predecessor's end, the changed paths of two tasks never share a range, and a commit between two tasks,
 * which changes no content, changes no snapshot.
 *
 * @param state   whether the snapshot was taken
 * @param reason  why the snapshot could not be taken; non-null exactly when it is unavailable
 * @param entries the changed paths with their content digests, sorted by path; empty when unavailable
 * @param takenAt when the snapshot was taken
 * @since 0.1
 */
@Builder
public record TaskSnapshot(State state, @Nullable String reason, List<Entry> entries, Instant takenAt) {

    private static final Pattern SHA256 = Pattern.compile("[0-9a-f]{64}");

    /** Whether a snapshot was taken. */
    public enum State {
        /** The digest set was read from the worktree. */
        MEASURED("measured"),
        /** The digest set could not be read; the snapshot says nothing about the tree. */
        UNAVAILABLE("unavailable");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<State> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One changed path of a snapshot.
     *
     * @param path   the repository-relative path
     * @param digest the SHA-256 digest of the path's content in the worktree, or {@code null} when the worktree no
     *               longer holds the path
     * @since 0.1
     */
    public record Entry(String path, @Nullable String digest) {

        /**
         * @throws NullPointerException     if the path is {@code null}
         * @throws IllegalArgumentException if the path is empty or the digest is no SHA-256
         */
        public Entry {
            Objects.requireNonNull(path, "path");
            if (path.isEmpty()) {
                throw new IllegalArgumentException("A snapshot entry's path must not be empty");
            }
            if (digest != null && !SHA256.matcher(digest).matches()) {
                throw new IllegalArgumentException("A snapshot entry's digest is no SHA-256: " + digest);
            }
        }
    }

    /**
     * Validates the snapshot and sorts its entries by path.
     *
     * @throws NullPointerException     if the state, the entries, an entry or the instant is {@code null}
     * @throws IllegalArgumentException if a measured snapshot carries a reason or names a path twice, or an unavailable
     *                                  one carries no reason or an entry
     */
    public TaskSnapshot {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(entries, "entries");
        Objects.requireNonNull(takenAt, "takenAt");
        var sorted = new ArrayList<Entry>(entries.size());
        for (var entry : entries) {
            sorted.add(Objects.requireNonNull(entry, "entry"));
        }
        sorted.sort(Comparator.comparing(Entry::path));
        entries = List.copyOf(sorted);
        if (state == State.MEASURED) {
            if (reason != null) {
                throw new IllegalArgumentException("A measured snapshot carries no reason");
            }
            var paths = new HashSet<String>();
            for (var entry : entries) {
                if (!paths.add(entry.path())) {
                    throw new IllegalArgumentException("A snapshot names the path twice: " + entry.path());
                }
            }
        } else {
            if (reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("An unavailable snapshot carries its reason");
            }
            if (!entries.isEmpty()) {
                throw new IllegalArgumentException("An unavailable snapshot carries no entry");
            }
        }
    }

    /**
     * @param entries the changed paths with their digests, in any order
     * @param takenAt when the snapshot was taken
     * @return the measured snapshot
     * @throws IllegalArgumentException if a path occurs twice
     */
    public static TaskSnapshot measured(Collection<Entry> entries, Instant takenAt) {
        return new TaskSnapshot(State.MEASURED, null, List.copyOf(Objects.requireNonNull(entries, "entries")),
                takenAt);
    }

    /**
     * @param reason  why the snapshot could not be taken
     * @param takenAt when the attempt was made
     * @return the unavailable snapshot
     * @throws IllegalArgumentException if the reason is blank
     */
    public static TaskSnapshot unavailable(String reason, Instant takenAt) {
        return new TaskSnapshot(State.UNAVAILABLE, Objects.requireNonNull(reason, "reason"), List.of(), takenAt);
    }

    /** @return whether the snapshot was taken */
    public boolean measured() {
        return state == State.MEASURED;
    }

    /**
     * The paths that differ between a predecessor's end snapshot and this snapshot.
     *
     * @param previousEnd the end snapshot of the previous task, or {@code null} for the first task, whose predecessor
     *                    is the base
     * @return the differing paths, sorted and possibly empty; empty when this snapshot or the predecessor's is
     *         unavailable, because nothing can then be attributed
     */
    public Optional<List<String>> changedPathsSince(@Nullable TaskSnapshot previousEnd) {
        if (!measured() || (previousEnd != null && !previousEnd.measured())) {
            return Optional.empty();
        }
        var before = new TreeMap<String, Optional<String>>();
        if (previousEnd != null) {
            previousEnd.entries().forEach(entry -> before.put(entry.path(), Optional.ofNullable(entry.digest())));
        }
        var changed = new TreeSet<String>();
        var seen = new HashSet<String>();
        for (var entry : entries) {
            seen.add(entry.path());
            var previous = before.get(entry.path());
            if (previous == null || !previous.equals(Optional.ofNullable(entry.digest()))) {
                changed.add(entry.path());
            }
        }
        before.keySet().stream().filter(path -> !seen.contains(path)).forEach(changed::add);
        return Optional.of(List.copyOf(changed));
    }
}
