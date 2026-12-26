/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The port that reads from git what the attribution of a finding to a fix and the size of the fixes need (Store Schemas
 * § Fix Attribution and § Fix Size, PM-WF-7): the changed files between two revisions with their hunks, and the merge
 * base of two revisions.
 * <p>
 * Its answers mirror {@code GitOperations.diff} and {@code GitOperations.mergeBase} of the git provider: rename
 * detection is off, so a rename is a deletion and an addition, and a hunk carries no context line. A revision is a full
 * commit id, or one followed by {@code ^} for its first parent. The port has no adapter in this repository; it is owed to
 * the assembly.
 *
 * @since 0.1
 */
public interface FixDiffReader {

    /**
     * Reads the changed files between two revisions.
     *
     * @param oldRevision the revision on the old side
     * @param newRevision the revision on the new side
     * @param paths       the repository-relative paths, or the prefixes that end at a path segment, to narrow the answer
     *                    to; empty for the whole tree
     * @return the changed files, or why they could not be read
     */
    Answer<List<ChangedFile>> diff(String oldRevision, String newRevision, List<String> paths);

    /**
     * Reads the merge base of two revisions. A commit is an ancestor of another one, or that commit itself, exactly when
     * it is the merge base of the two.
     *
     * @param first  a revision
     * @param second another revision
     * @return the full id of the merge base, or why there is none; two histories without a common ancestor are
     *         {@link Failed}
     */
    Answer<String> mergeBase(String first, String second);

    /**
     * What a read of the repository gave.
     *
     * @param <T> the value a read gives
     * @since 0.1
     */
    // the parameter is the value, which the permitted record Read carries
    @SuppressWarnings("java:S2326")
    sealed interface Answer<T> permits Read, Unresolved, Failed {
    }

    /**
     * The value was read.
     *
     * @param value the value
     * @param <T>   the value a read gives
     * @since 0.1
     */
    record Read<T>(T value) implements Answer<T> {

        /** @throws NullPointerException if the value is {@code null} */
        public Read {
            Objects.requireNonNull(value, "value");
        }
    }

    /**
     * The repository was read and holds no such revision.
     *
     * @param revision the revision that does not resolve, as it was asked for
     * @param <T>      the value a read would give
     * @since 0.1
     */
    record Unresolved<T>(String revision) implements Answer<T> {

        /** @throws NullPointerException if the revision is {@code null} */
        public Unresolved {
            Objects.requireNonNull(revision, "revision");
        }
    }

    /**
     * The repository gave no value, so nothing is known about what was asked.
     *
     * @param detail why
     * @param <T>    the value a read would give
     * @since 0.1
     */
    record Failed<T>(String detail) implements Answer<T> {

        /** @throws NullPointerException if the detail is {@code null} */
        public Failed {
            Objects.requireNonNull(detail, "detail");
        }
    }

    /** How a file differs between the two revisions. */
    enum ChangeKind {
        /** The file is only on the new side. */
        ADDED,
        /** The file is only on the old side. */
        DELETED,
        /** The file is on both sides and changed. */
        MODIFIED
    }

    /**
     * One changed file.
     *
     * @param path         the repository-relative path
     * @param changeKind   how the file changed
     * @param binary       whether the file is binary; a binary file counts no lines and has no hunk
     * @param linesAdded   the number of lines added
     * @param linesRemoved the number of lines removed
     * @param hunks        the hunks in the order of the file; empty for a binary file and a change of the mode alone
     * @since 0.1
     */
    @Builder
    record ChangedFile(String path, ChangeKind changeKind, boolean binary, int linesAdded, int linesRemoved,
    @Nullable List<Hunk> hunks) {

        /** @throws NullPointerException if the path or the kind is {@code null} */
        public ChangedFile {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(changeKind, "changeKind");
            hunks = hunks == null ? List.of() : List.copyOf(hunks);
        }
    }

    /**
     * One hunk, in the coordinates of a unified diff header without context lines. A line is counted from 1; the start
     * of an empty range is the line before it, 0 at the start of the file.
     *
     * @param oldStart the first line on the old side
     * @param oldCount the number of lines on the old side
     * @param newStart the first line on the new side
     * @param newCount the number of lines on the new side
     * @since 0.1
     */
    @Builder
    record Hunk(int oldStart, int oldCount, int newStart, int newCount) {

        /**
         * @param line a line of the new side
         * @return whether the hunk wrote the line
         */
        boolean wrote(int line) {
            return newCount > 0 && newStart <= line && line < newStart + newCount;
        }

        /**
         * @param line a line of the new side that the hunk did not write
         * @return whether the hunk lies before the line, so that it moved it
         */
        boolean liesBefore(int line) {
            return newCount == 0 ? newStart < line : newStart + newCount <= line;
        }
    }
}
