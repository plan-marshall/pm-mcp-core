/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.primitive;

import de.cuioss.git.document.core.GitOutcome;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;

import de.planmarshall.core.spi.EpicWorktreeUncommittedPort;
import de.planmarshall.core.spi.EpicWorktreeUnpushedPort;
import de.planmarshall.core.store.LedgerPaths;
import de.planmarshall.core.store.ProjectResolution;
import de.planmarshall.provider.git.GitOperations;
import de.planmarshall.provider.git.GitOperations.DiffInput;
import de.planmarshall.provider.git.GitOperations.LogRangeInput;
import de.planmarshall.provider.git.GitOperations.MergeBaseInput;
import de.planmarshall.provider.git.GitOperations.StatusInput;
import de.planmarshall.provider.git.GitOperations.WorktreeAddInput;

/**
 * The shared epic worktree of an enrolled project and the stranded-change guard that precedes the first ledger write
 * routed into it (Filesystem Layout § Shared Epic Worktree): one worktree below
 * {@code .marshall/local/worktrees/_epics/} on the fixed branch {@code pm-mcp/epics}, created off
 * {@code origin/<default branch>} on the first ensure, reused on the fixed branch afterwards and recreated from its
 * branch when {@code .marshall/local/} was deleted. A live worktree on another branch or detached is refused without
 * changing it. No ordinary operation removes the worktree: the only administration removed here belongs to a directory
 * that is already gone (a prunable entry), so the branch can be checked out again; the live worktree and its branch
 * are never removed and {@code teardown} is the operator's act alone. The key {@code _epics} lies outside the plan-id
 * grammar, so no plan worktree can collide with it; {@code ProjectResolver} recognises it as
 * {@code ProjectResolution.EPICS_WORKTREE}, and the assembly's enumeration and orphan-sweep exclusion is owed to the
 * assembly.
 * <p>
 * The guard reads the primary checkout through the two ports of {@code pm-core} — the uncommitted changes
 * ({@link EpicWorktreeUncommittedPort}) and the unpushed commits touching {@code .marshall/epics/**}
 * ({@link EpicWorktreeUnpushedPort}) — and refuses with {@value #STRANDED_REFUSAL}, naming every stranded path, while
 * either read finds one. {@code adopt} carries the changes into the worktree as the operator's verb owed outside,
 * after which the next guard read is clean and the write proceeds once; two diverging copies are never left behind
 * silently.
 *
 * @since 0.1
 */
public final class EpicWorktree {

    /** The fixed, long-lived branch of the shared epic worktree. */
    public static final String BRANCH = "pm-mcp/epics";

    /** The next-ledger-write refusal while a stranded change exists in the primary checkout. */
    public static final String STRANDED_REFUSAL = "ledger_changes_stranded";

    /** The contract prefix of the epic ledger paths in the primary checkout. */
    private static final String EPICS_PREFIX = LedgerPaths.ACTIVE_DIRECTORY + "/";

    private static final String WORKTREES_RELATIVE = ".marshall/local/worktrees";

    private static final String ORIGIN_PREFIX = "origin/";

    private static final String REFS_HEADS = "refs/heads/";

    private static final String REFS_REMOTES_ORIGIN = "refs/remotes/origin/";

    private static final List<String> EPIC_PATH_PREFIXES = List.of(EPICS_PREFIX);

    private static final String HEAD = "HEAD";

    private final Path projectRoot;
    private final String defaultBranch;
    private final GitOperations git;
    private final EpicWorktreeUncommittedPort uncommitted;
    private final EpicWorktreeUnpushedPort unpushed;

    /**
     * @param projectRoot   the main checkout root of the enrolled project
     * @param defaultBranch the project's default branch, never a spelling of one here
     * @param git           the git contract
     * @param uncommitted   the port reading the primary checkout's uncommitted epic changes
     * @param unpushed      the port reading the primary checkout's unpushed epic commits
     */
    public EpicWorktree(Path projectRoot, String defaultBranch, GitOperations git,
            EpicWorktreeUncommittedPort uncommitted, EpicWorktreeUnpushedPort unpushed) {
        this.projectRoot = Objects.requireNonNull(projectRoot, "projectRoot").toAbsolutePath().normalize();
        this.defaultBranch = Objects.requireNonNull(defaultBranch, "defaultBranch");
        this.git = Objects.requireNonNull(git, "git");
        this.uncommitted = Objects.requireNonNull(uncommitted, "uncommitted");
        this.unpushed = Objects.requireNonNull(unpushed, "unpushed");
    }

    /**
     * @return the absolute path of the shared epic worktree below the project root
     */
    public Path worktreePath() {
        var base = projectRoot.resolve(WORKTREES_RELATIVE).normalize();
        var path = base.resolve(ProjectResolution.EPICS_WORKTREE).normalize();
        if (!path.startsWith(base)) {
            throw new IllegalStateException("The shared epic worktree leaves .marshall/local/worktrees: " + path);
        }
        return path;
    }

    /**
     * Ensures the shared epic worktree exists on the fixed branch: the stranded-change guard of the primary checkout
     * runs first and refuses with {@value #STRANDED_REFUSAL} while any uncommitted or unpushed epic-ledger change
     * exists; an existing worktree is reused as it is, a missing one is checked out at the existing branch and one
     * without a branch is created off {@code origin/<default branch>}. A prunable administration entry of a deleted
     * directory is cleared first, so the branch is recreated from its commits rather than from the default branch.
     *
     * @return whether the worktree was created or reused, with its path
     * @throws IllegalStateException if a stranded ledger change blocks the first write, the worktree list is
     *                               unreadable, a live worktree is on another branch, a stale entry cannot be cleared
     *                               or the worktree cannot be added
     */
    public EnsureOutcome ensure() {
        var verdict = guardStrandedChanges();
        if (verdict instanceof GuardVerdict.Stranded(var strandedPaths)) {
            throw new IllegalStateException(STRANDED_REFUSAL + ": " + strandedPaths);
        }
        var path = worktreePath();
        var listed = git.worktreeList(projectRoot);
        if (!listed.isOk()) {
            throw new IllegalStateException("The worktrees cannot be listed: " + listed.outcome());
        }
        var existing = listed.value().stream().filter(worktree -> samePath(worktree.path(), path)).findFirst();
        if (existing.isPresent() && !existing.get().prunable() && Files.exists(path)) {
            return reuse(existing.get(), path);
        }
        if (existing.isPresent()) {
            clearStale(path);
        }
        var branchRef = REFS_HEADS + BRANCH;
        var branch = git.log(projectRoot, branchRef, 1);
        if (!branch.isOk() && branch.outcome() != GitOutcome.NOT_FOUND) {
            throw new IllegalStateException("The epic branch cannot be read: " + branch.outcome());
        }
        var exists = branch.isOk();
        var added = git.worktreeAdd(WorktreeAddInput.builder()
                .root(projectRoot)
                .path(path)
                .branch(BRANCH)
                .createBranch(!exists)
                .startPoint(exists ? branchRef : ORIGIN_PREFIX + defaultBranch)
                .build());
        if (!added.isOk()) {
            throw new IllegalStateException("The epic worktree cannot be created: " + added.outcome());
        }
        return new EnsureOutcome(EnsureState.CREATED, path);
    }

    private EnsureOutcome reuse(GitOperations.Worktree worktree, Path path) {
        if (!BRANCH.equals(worktree.branch())) {
            throw new IllegalStateException("The shared epic worktree is not on " + BRANCH + ": "
                    + worktree.branch());
        }
        return new EnsureOutcome(EnsureState.REUSED, path);
    }

    private void clearStale(Path path) {
        var refreshed = git.worktreeList(projectRoot);
        if (!refreshed.isOk()) {
            throw new IllegalStateException("The worktrees cannot be listed: " + refreshed.outcome());
        }
        var current = refreshed.value().stream().filter(worktree -> samePath(worktree.path(), path)).findFirst();
        if (current.isPresent() && !current.get().prunable() && Files.exists(path)) {
            throw new IllegalStateException("The epic worktree was restored while clearing a stale entry: " + path);
        }
        if (current.isEmpty()) {
            return;
        }
        var removed = git.worktreeRemove(projectRoot, path);
        if (!removed.isOk()) {
            throw new IllegalStateException("The stale epic worktree cannot be cleared: " + removed.outcome());
        }
    }

    /**
     * Reads the primary checkout for uncommitted or unpushed changes under {@code .marshall/epics/**} and refuses with
     * {@value #STRANDED_REFUSAL} naming every path while any exists. Meanwhile the first ledger write stays on the
     * primary checkout and is not routed into the worktree; after {@code adopt} carried the changes into the worktree
     * the read is clean and the write is permitted once.
     *
     * @return the closed verdict: {@link GuardVerdict.Clear} or {@link GuardVerdict.Stranded} with its paths
     */
    public GuardVerdict guardStrandedChanges() {
        var paths = new TreeSet<String>();
        paths.addAll(uncommitted.uncommittedPaths(projectRoot));
        paths.addAll(unpushed.unpushedPaths(projectRoot));
        paths.removeIf(path -> !path.startsWith(EPICS_PREFIX));
        if (paths.isEmpty()) {
            return new GuardVerdict.Clear();
        }
        return new GuardVerdict.Stranded(paths);
    }

    /**
     * The adapter of the uncommitted read over the git contract: the changed, deleted, untracked and conflicting paths
     * of {@code git.status} restricted to the epic ledger prefix.
     *
     * @param git the git contract
     * @return the port
     */
    public static EpicWorktreeUncommittedPort uncommittedPort(GitOperations git) {
        Objects.requireNonNull(git, "git");
        return primaryCheckout -> {
            var status = git.status(new StatusInput(primaryCheckout, false));
            if (!status.isOk()) {
                throw new IllegalStateException(
                        "The primary checkout status is unreadable: " + status.outcome());
            }
            var paths = new TreeSet<String>();
            paths.addAll(status.value().changed());
            paths.addAll(status.value().deleted());
            paths.addAll(status.value().untracked());
            paths.addAll(status.value().conflicting());
            paths.removeIf(path -> !path.startsWith(EPICS_PREFIX));
            return Collections.unmodifiableSortedSet(paths);
        };
    }

    /**
     * The adapter of the unpushed read over the git contract: the path-limited log of the commits reachable from
     * {@code HEAD} and not from {@code refs/remotes/origin/<default branch>}, supplemented by the path-limited diff of
     * {@code HEAD} against the merge base of {@code HEAD} and that ref so local ledger changes that history
     * simplification omits (including a local merge retaining divergent content) are reported while remote-only
     * advances are not; both restricted to {@code .marshall/epics/**}.
     *
     * @param git           the git contract
     * @param defaultBranch the project's default branch
     * @return the port
     */
    public static EpicWorktreeUnpushedPort unpushedPort(GitOperations git, String defaultBranch) {
        Objects.requireNonNull(git, "git");
        Objects.requireNonNull(defaultBranch, "defaultBranch");
        return primaryCheckout -> {
            var base = REFS_REMOTES_ORIGIN + defaultBranch;
            var result = git.logRange(LogRangeInput.builder()
                    .root(primaryCheckout)
                    .head(HEAD)
                    .base(base)
                    .prefixes(EPIC_PATH_PREFIXES)
                    .maxCount(Integer.MAX_VALUE)
                    .build());
            if (!result.isOk()) {
                throw new IllegalStateException("The unpushed commits cannot be read: " + result.outcome());
            }
            var paths = new TreeSet<String>();
            for (var commit : result.value()) {
                paths.addAll(commit.changedPaths());
            }
            var mergeBase = git.mergeBase(new MergeBaseInput(primaryCheckout, HEAD, base));
            if (!mergeBase.isOk()) {
                throw new IllegalStateException("The ledger merge base cannot be read: " + mergeBase.outcome());
            }
            var diff = git.diff(DiffInput.builder()
                    .root(primaryCheckout)
                    .oldRevision(mergeBase.value())
                    .newRevision(HEAD)
                    .paths(List.of(LedgerPaths.ACTIVE_DIRECTORY))
                    .build());
            if (!diff.isOk()) {
                throw new IllegalStateException("The ledger divergence cannot be read: " + diff.outcome());
            }
            for (var changed : diff.value()) {
                paths.add(changed.path());
            }
            paths.removeIf(path -> !path.startsWith(EPICS_PREFIX));
            return Collections.unmodifiableSortedSet(paths);
        };
    }

    private static boolean samePath(Path listed, Path expected) {
        try {
            return listed.toRealPath().equals(expected.toRealPath());
        } catch (IOException _) {
            return listed.toAbsolutePath().normalize().equals(expected.toAbsolutePath().normalize());
        }
    }

    /** Whether {@link #ensure()} created the worktree or reused it. */
    public enum EnsureState {
        /** The worktree did not exist and was created. */
        CREATED,
        /** The worktree already existed and is reused as it is. */
        REUSED
    }

    /**
     * The outcome of {@link #ensure()}.
     *
     * @param state whether the worktree was created or reused
     * @param path  the worktree root
     */
    public record EnsureOutcome(EnsureState state, Path path) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public EnsureOutcome {
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(path, "path");
        }
    }

    /**
     * The verdict of {@link #guardStrandedChanges()}: the closed choice between a clean primary checkout and a refusal
     * naming the stranded paths.
     *
     * @since 0.1
     */
    public sealed interface GuardVerdict permits GuardVerdict.Clear, GuardVerdict.Stranded {

        /** @return whether the ledger write may be routed into the worktree */
        boolean permitsWrite();

        /** The primary checkout holds no uncommitted or unpushed epic-ledger change. */
        record Clear() implements GuardVerdict {

            @Override
            public boolean permitsWrite() {
                return true;
            }
        }

        /**
         * The primary checkout holds a stranded epic-ledger change.
         *
         * @param paths the stranded repository-relative paths, sorted and never empty
         */
        record Stranded(SortedSet<String> paths) implements GuardVerdict {

            /**
             * @throws NullPointerException     if the set is {@code null}
             * @throws IllegalArgumentException if the set is empty
             */
            public Stranded {
                paths = Collections.unmodifiableSortedSet(new TreeSet<>(Objects.requireNonNull(paths, "paths")));
                if (paths.isEmpty()) {
                    throw new IllegalArgumentException("A stranded refusal names at least one path");
                }
            }

            /** @return the refusal code {@value EpicWorktree#STRANDED_REFUSAL} */
            public String refusal() {
                return STRANDED_REFUSAL;
            }

            @Override
            public boolean permitsWrite() {
                return false;
            }
        }
    }
}
