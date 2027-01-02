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

import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The engine port for the git worktrees of a plan (PM-ARCH-5): the plan's own worktree at
 * {@code .marshall/local/worktrees/<plan_id>/}, which {@code execute.worktree-init} creates or adopts, and the
 * job-private detached worktree the localising bisection of {@code execute.localise-sweep} builds in.
 * <p>
 * The port is declared by its consumer, the execute phase of {@code pm-workflow}; no class of {@code pm-core}
 * implements it. Its adapter over the worktree operations of the git provider ({@code worktreeAdd},
 * {@code worktreeList}, {@code worktreeRemove}) belongs to the assembly. Every operation answers a value: a git
 * failure is an {@link Outcome.Failed} with its reason, never an exception, so the caller routes it like every other
 * result. No operation removes a worktree by force, and none writes below the plan's own worktree except
 * {@link #create} and {@link #restore}, which make it. The detached worktrees are the product's own; the planning tree
 * of a plan is one of them ({@code core.build.PlanningWorktrees}).
 *
 * @since 0.1
 */
public interface PlanWorktrees {

    /**
     * Reads the plan's worktree.
     *
     * @param planId the plan id
     * @return the worktree at the plan's worktree directory with the branch it has checked out; empty when git
     *         lists no worktree there, and also when git lists one as prunable because its directory is gone: git
     *         keeps such an entry until it is pruned, and a caller that is told of it would keep a worktree that is
     *         not there
     */
    Outcome<Optional<PlanWorktree>> find(String planId);

    /**
     * @param branch a local branch name
     * @return whether the repository holds the branch
     */
    Outcome<Boolean> branchExists(String branch);

    /**
     * @param ref the full name of a ref, such as the one a split preserved its commits under
     * @return the commit the ref names; empty when the repository has no such ref
     */
    Outcome<Optional<String>> commitOf(String ref);

    /**
     * Creates the plan's branch off its base and the plan's worktree on that branch. The caller has read that
     * neither exists; an adapter that finds the branch refuses and creates no second one.
     *
     * @param planId the plan id
     * @param branch the plan's feature branch, created by this call
     * @param base   the revision the branch starts at
     * @return the created worktree
     */
    Outcome<PlanWorktree> create(String planId, String branch, String base);

    /**
     * Creates the plan's worktree again on the plan's existing branch; no branch is created. An entry git still
     * lists as prunable for the plan's worktree directory, which {@link #find} answers as empty, is cleared first:
     * git refuses to add a worktree at a path, or on a branch, that such an entry holds.
     *
     * @param planId the plan id
     * @param branch the plan's existing feature branch
     * @return the created worktree
     */
    Outcome<PlanWorktree> restore(String planId, String branch);

    /**
     * Puts a job-private detached worktree at a revision: it is created when it does not exist and moved to the
     * revision when it does. It has no branch and is never a plan's worktree.
     *
     * @param name     the name of the job-private worktree below the worktree directory
     * @param revision the commit the worktree is detached at
     * @return the canonical absolute path of the worktree root
     */
    Outcome<String> detachedAt(String name, String revision);

    /**
     * Removes a job-private detached worktree, never by force.
     *
     * @param name the name of the job-private worktree
     * @return {@code true} when a worktree was removed, {@code false} when none existed
     */
    Outcome<Boolean> removeDetached(String name);

    /**
     * Reads a detached worktree of the product, such as the planning tree of a plan.
     *
     * @param name the name of the worktree below the worktree directory
     * @return the worktree; empty when git lists none there, or lists one whose directory is gone; a failure for one
     *         that has a branch, which is the worktree of a plan with that name, and for one in which git is in the
     *         middle of a rebase, a merge or another operation, because such a worktree has no branch either
     */
    Outcome<Optional<DetachedWorktree>> detached(String name);

    /**
     * Removes a detached worktree with everything in it. What a job left there is nobody's work, so a change does not
     * stop the removal, as it stops {@link #removeDetached}; still no removal of git is forced: an adapter deletes the
     * directory, never through a symbolic link, and clears the entry afterwards. A worktree that has a branch, is
     * locked, is in the middle of an operation of git such as a rebase, in which a job runs, or in which a process the
     * runtime could not end still lives is refused.
     *
     * @param name the name of the worktree below the worktree directory
     * @return {@code true} when a worktree was removed, {@code false} when none existed
     */
    Outcome<Boolean> discardDetached(String name);

    /**
     * A worktree without a branch.
     *
     * @param path   the canonical absolute path of the worktree root
     * @param commit the commit it stands at; {@code null} when that cannot be read
     * @param clean  whether git reports no difference from the commit
     * @since 0.1
     */
    record DetachedWorktree(String path, @Nullable String commit, boolean clean) {

        /**
         * @throws NullPointerException     if the path is {@code null}
         * @throws IllegalArgumentException if the path is blank
         */
        public DetachedWorktree {
            requireNonBlank(path, "path");
        }
    }

    /**
     * A plan's worktree as git lists it.
     *
     * @param path   the canonical absolute path of the worktree root ({@code Path.toRealPath()}), as the status
     *               member {@code worktree_path} records it
     * @param branch the branch the worktree has checked out
     * @since 0.1
     */
    record PlanWorktree(String path, String branch) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a component is blank
         */
        public PlanWorktree {
            requireNonBlank(path, "path");
            requireNonBlank(branch, "branch");
        }
    }

    /**
     * The answer of a worktree operation.
     *
     * @param <T> the type of the value of an operation that was carried out
     * @since 0.1
     */
    sealed interface Outcome<T> permits Outcome.Done, Outcome.Failed {

        /** @return the value of an operation that was carried out; empty for a failed one */
        default Optional<T> done() {
            return this instanceof Done<T>(var value) ? Optional.of(value) : Optional.empty();
        }

        /**
         * The operation was carried out.
         *
         * @param value what it answers
         * @param <T>   the type of the value
         */
        record Done<T>(T value) implements Outcome<T> {

            /** @throws NullPointerException if the value is {@code null} */
            public Done {
                Objects.requireNonNull(value, "value");
            }
        }

        /**
         * The operation failed and changed nothing the caller may rely on.
         *
         * @param reason why, for the operator
         * @param <T>    the type of the value the operation would have answered
         */
        record Failed<T>(String reason) implements Outcome<T> {

            /**
             * @throws NullPointerException     if the reason is {@code null}
             * @throws IllegalArgumentException if the reason is blank
             */
            public Failed {
                requireNonBlank(reason, "reason");
            }
        }
    }

    private static void requireNonBlank(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
    }
}
