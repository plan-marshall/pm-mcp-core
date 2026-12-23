/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The one worktree-read port of the plans of the epic (Operator decision 2026-12-11, grilling pass 4, J4): the git
 * reads a footprint capture and its consumers need from the plan's own worktree, each answering a value or a failure.
 * <p>
 * The port is declared in {@code pm-core} and has one adapter, owed to {@code plan-marshall-mcp}: the merge base of
 * {@code HEAD} and {@code origin/<base_branch>}, the commits the local base trails, {@code git diff --name-status -M
 * <base_ref>...HEAD}, {@code git status --porcelain=v1 -z --untracked-files=all} and {@code git diff --numstat -M
 * <base_ref>...HEAD}. The status read enumerates every individual untracked file, never a directory entry.
 * {@link #contentDigests(List)} is the content-digest read of the task snapshot, {@link #treeAt(String)} the read of
 * the tree at a revision the change map crawls its base side from ({@code git ls-tree -r} and {@code git cat-file} over
 * the git objects, never a checkout), and {@code PLAN-CL-83} reuses the status read. No adapter and no git process lives
 * in this repository.
 *
 * @since 0.1
 */
public interface WorktreeGitRead {

    /**
     * @param baseBranch the base branch
     * @return the merge base of {@code HEAD} and {@code origin/<baseBranch>}
     */
    Result<String> mergeBase(String baseBranch);

    /**
     * @param baseBranch the base branch
     * @return how many commits the local base branch trails {@code origin/<baseBranch>}
     */
    Result<Integer> commitsBehind(String baseBranch);

    /**
     * @param baseRef the merge base
     * @return the entries of {@code git diff --name-status -M <baseRef>...HEAD}
     */
    Result<List<DiffEntry>> diffNameStatus(String baseRef);

    /**
     * @return the standard output of {@code git status --porcelain=v1 -z --untracked-files=all}
     */
    Result<String> statusPorcelain();

    /**
     * @param baseRef the merge base
     * @return the standard output of {@code git diff --numstat -M <baseRef>...HEAD}
     */
    Result<String> diffNumstat(String baseRef);

    /**
     * Reads the content digest of each given path in the worktree, as the task snapshot needs it (PM-IMPL-7): the
     * digest covers the content the worktree holds now, committed or not.
     *
     * @param paths the repository-relative paths, each once
     * @return one {@link PathDigest} per given path, in any order; a path the worktree does not hold answers with a
     *         {@code null} digest, never with a missing entry
     */
    Result<List<PathDigest>> contentDigests(List<String> paths);

    /**
     * Reads the tree at a revision from the git objects (PM-WF-30, the base side of the change map). Nothing is checked
     * out: the read writes neither the worktree nor the index, so the status of the worktree is the same before and
     * after it.
     *
     * @param revision the revision whose tree is read, for example the merge base
     * @return the tree at the revision, or the failure of a revision git cannot resolve
     */
    Result<RevisionTree> treeAt(String revision);

    /**
     * The tree at one revision, as the git objects hold it: the paths of its regular files and the content of each.
     * The content is read per path, so a reader of a large tree reads only the blobs it needs. The tree leaves two
     * kinds of entry out of {@link #paths()} and names them in {@link #entriesNotRead()}: a submodule, whose files
     * are objects of another repository, and a symbolic link, which is never followed. A reader that compares the
     * tree with a directory on disk, where both are ordinary directories, must not read what stands below such an
     * entry as missing from the tree.
     *
     * @since 0.1
     */
    interface RevisionTree {

        /**
         * @return the repository-relative path of every regular file of the tree, separated by {@code /}, each once
         */
        List<String> paths();

        /**
         * @return the repository-relative path of every submodule (a gitlink entry) and every symbolic link of the
         *         tree, separated by {@code /}, each once; nothing at or below such a path is in {@link #paths()}
         */
        List<String> entriesNotRead();

        /**
         * @param path     a path of {@link #paths()}
         * @param maxBytes the most bytes the caller reads; a longer blob is answered with its first
         *                 {@code maxBytes} bytes, so a reader that refuses a file above a size asks for one byte
         *                 more than that size and never holds the rest
         * @return the content of the blob at the path, at most {@code maxBytes} bytes of it, or the failure of a
         *         path the tree does not hold or a blob git cannot read
         */
        Result<byte[]> content(String path, int maxBytes);
    }

    /**
     * The content digest of one path of the worktree.
     *
     * @param path   the repository-relative path
     * @param digest the SHA-256 digest of the path's content, 64 lower-case hexadecimal characters; {@code null} when
     *               the worktree does not hold the path
     * @since 0.1
     */
    record PathDigest(String path, @Nullable String digest) {

        /**
         * @throws NullPointerException     if the path is {@code null}
         * @throws IllegalArgumentException if the path is empty
         */
        public PathDigest {
            Objects.requireNonNull(path, "path");
            if (path.isEmpty()) {
                throw new IllegalArgumentException("The digest path must not be empty");
            }
        }
    }

    /**
     * One entry of {@code git diff --name-status -M}.
     *
     * @param status       the status letter, for example {@code A}, {@code M}, {@code D}, {@code R} or {@code C}
     * @param path         the path; for a rename or copy the destination path
     * @param originalPath for a rename or copy the source path; {@code null} otherwise
     * @since 0.1
     */
    record DiffEntry(char status, String path, @Nullable String originalPath) {

        /**
         * @throws NullPointerException if the path is {@code null}
         */
        public DiffEntry {
            Objects.requireNonNull(path, "path");
            if (path.isEmpty()) {
                throw new IllegalArgumentException("The diff entry path must not be empty");
            }
            if ("AMDTUXBCR".indexOf(status) < 0) {
                throw new IllegalArgumentException("Not a git diff status: " + status);
            }
            var rename = status == 'R' || status == 'C';
            if (rename && (originalPath == null || originalPath.isEmpty())) {
                throw new IllegalArgumentException("A rename or copy entry carries its source path");
            }
            if (!rename && originalPath != null) {
                throw new IllegalArgumentException("Only a rename or copy carries a source path");
            }
        }

        /** @return whether the entry is a rename or a copy carrying both paths */
        public boolean renamed() {
            return status == 'R' || status == 'C';
        }
    }

    /**
     * The answer of one read: a value or a failure.
     *
     * @param <T> the type of the value
     * @since 0.1
     */
    final class Result<T> {

        private final @Nullable T value;
        private final @Nullable String failure;

        private Result(@Nullable T value, @Nullable String failure) {
            this.value = value;
            this.failure = failure;
        }

        /**
         * @param value the read value
         * @param <T>   the type of the value
         * @return the successful answer
         * @throws NullPointerException if the value is {@code null}
         */
        public static <T> Result<T> of(T value) {
            return new Result<>(Objects.requireNonNull(value, "value"), null);
        }

        /**
         * @param reason why the read failed
         * @param <T>    the type of the value
         * @return the failed answer
         * @throws NullPointerException if the reason is {@code null}
         */
        public static <T> Result<T> failed(String reason) {
            return new Result<>(null, Objects.requireNonNull(reason, "reason"));
        }

        /** @return whether the read failed */
        public boolean failed() {
            return failure != null;
        }

        /**
         * @return the value of a successful read
         * @throws IllegalStateException if the read failed
         */
        public T value() {
            if (failure != null) {
                throw new IllegalStateException("The read failed: " + failure);
            }
            return Objects.requireNonNull(value);
        }

        /**
         * @return why the read failed
         * @throws IllegalStateException if the read succeeded
         */
        public String failure() {
            if (failure == null) {
                throw new IllegalStateException("The read succeeded");
            }
            return failure;
        }
    }
}
