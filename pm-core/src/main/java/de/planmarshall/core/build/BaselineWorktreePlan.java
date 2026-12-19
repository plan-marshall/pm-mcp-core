/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JobRecord.Fate;

/**
 * The pure decision table of the baseline scratch worktree lifecycle (Job Runtime § Gate Honesty Verification, item 4,
 * Baseline Separation; Filesystem Layout § Worktree Lifecycle).
 * <p>
 * One detached scratch worktree per plan and merge base lives at
 * {@code .marshall/local/worktrees/baseline-<plan_id>-<sha12>}, where {@code <sha12>} is the first 12 hex digits of the
 * merge-base commit. The decision is a pure function over the observed state — whether the tree exists, the merge base
 * it was created at and whether it is clean — and whether the plan still holds a finalize phase:
 * <ul>
 * <li>the plan is active, no tree exists: {@link Action#CREATE};</li>
 * <li>the plan is active, the tree is clean and at the unchanged merge base: {@link Action#REUSE};</li>
 * <li>the plan is active, the tree is at another merge base: {@link Action#REPLACE} ({@code merge_base_moved});</li>
 * <li>the plan is active, the tree's merge base is unreadable: {@link Action#REPLACE} ({@code merge_base_unreadable});</li>
 * <li>the plan is active, the tree is dirty: {@link Action#REPLACE} ({@code worktree_dirty});</li>
 * <li>the plan is no longer active and the tree exists: {@link Action#REMOVE}; without a tree, {@link Action#NONE}.</li>
 * </ul>
 * A tree belongs to exactly one plan id: the tree name embeds the plan id between the prefix and the 12-hex merge-base
 * prefix, so a scan over tree names must never match a plan id as a prefix of another ({@code ab} against {@code ab-cd});
 * {@link #isTreeOf(String, String)} is that exact test.
 * <p>
 * A finished base job is judged by {@link #classifyRun(Fate, boolean)} and its verdict is handed to
 * {@link BaselineWorktrees#evaluate}: a job that rewrites committed files in the baseline worktree dirties the base and
 * is never accepted; a timed-out, killed or otherwise uncompleted run on a clean worktree is refused too, because only a
 * completed (succeeded or failed) clean run is baseline proof. A refused run's fallback diagnostics are withheld.
 *
 * @since 0.1
 */
@UtilityClass
public class BaselineWorktreePlan {

    /** The root of the baseline scratch worktrees inside the main checkout. */
    public static final String ROOT = ".marshall/local/worktrees";

    /** The baseline tree name prefix. */
    public static final String PREFIX = "baseline-";

    /**
     * The plan id grammar the baseline tree name embeds: lower-case letters, digits and hyphens, never beginning or ending
     * with a hyphen. The full tree name is {@code baseline-<plan_id>-<sha12>} and is matched whole by {@link #isTreeOf}.
     */
    private static final Pattern PLAN_ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,126}[a-z0-9]");

    private static final Pattern SHA12 = Pattern.compile("[0-9a-f]{12}");

    private static final Pattern SHA1 = Pattern.compile("[0-9a-f]{40}");

    private static final String MERGE_BASE = "mergeBase";

    /**
     * What the lifecycle does next.
     *
     * @since 0.1
     */
    public enum Action {
        /** Create the detached worktree at the merge base. */
        CREATE("create"),
        /** Reuse the clean worktree at the unchanged merge base. */
        REUSE("reuse"),
        /** Remove the worktree and create a new one. */
        REPLACE("replace"),
        /** Remove the worktree because the plan ended. */
        REMOVE("remove"),
        /** Nothing to do. */
        NONE("none");

        private final String wireName;

        Action(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the action */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The observed state of the plan's baseline worktree.
     *
     * @param exists       whether the worktree directory exists
     * @param mergeBase    the merge base the worktree was created at, or {@code null} when none exists or is unreadable
     * @param clean        whether {@code git.status} of the worktree is empty
     * @param planActive   whether the plan still holds a phase that uses the baseline worktree (finalize)
     * @param existingPath the path of an existing tree that was found under another path, or {@code null} when the
     *                     observed tree is the requested path or no tree exists
     * @since 0.1
     */
    @Builder
    public record Observation(boolean exists, @Nullable String mergeBase, boolean clean, boolean planActive,
    @Nullable String existingPath) {

        /**
         * An observation of the requested path (or of an absent tree), carrying no separate existing path.
         *
         * @param exists     whether the worktree directory exists
         * @param mergeBase  the merge base, or {@code null}
         * @param clean      whether the worktree is clean
         * @param planActive whether the plan still holds a baseline-using phase
         */
        public Observation(boolean exists, @Nullable String mergeBase, boolean clean, boolean planActive) {
            this(exists, mergeBase, clean, planActive, null);
        }

        /**
         * Normalises an unreadable merge base. A present tree may carry a {@code null} or blank merge base when the port
         * could not read it; that state is kept as an unreadable merge base ({@code null}), never rejected, so the
         * decision table can replace or remove a half-created or corrupt tree.
         */
        public Observation {
            if (exists && (mergeBase == null || mergeBase.isBlank())) {
                mergeBase = null;
            }
        }

        /** @return the observation of a plan without a worktree */
        public static Observation absent(boolean planActive) {
            return new Observation(false, null, true, planActive, null);
        }
    }

    /**
     * The decision of one lifecycle step.
     *
     * @param action     the action to take
     * @param path       the repository-relative path of the baseline worktree to create or reuse
     * @param removePath the repository-relative path of an existing worktree to remove first, or {@code null} for no
     *                   removal
     * @param reason     why the action was chosen; empty for {@link Action#REUSE} and {@link Action#NONE}
     * @since 0.1
     */
    @Builder
    public record Decision(Action action, String path, @Nullable String removePath, @Nullable String reason) {

        /** @throws NullPointerException if the action or path is {@code null} */
        public Decision {
            Objects.requireNonNull(action, "action");
            Objects.requireNonNull(path, "path");
        }

        /**
         * @param action the action to take
         * @param path   the path of the baseline worktree
         * @param reason why the action was chosen
         * @return a decision carrying no removal
         */
        public static Decision of(Action action, String path, @Nullable String reason) {
            return new Decision(action, path, null, reason);
        }
    }

    /**
     * How a finished base job is judged.
     *
     * @param accepted     whether the job's result may serve as baseline proof
     * @param dirtyingBase whether the job rewrote committed files in the baseline worktree
     * @param reason       why the result was accepted or rejected
     * @since 0.1
     */
    public record RunVerdict(boolean accepted, boolean dirtyingBase, String reason) {

        /** @throws NullPointerException if the reason is {@code null} */
        public RunVerdict {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Computes the baseline worktree path of a plan and merge base.
     *
     * @param planId    the plan id
     * @param mergeBase the 40-hex merge-base commit
     * @return the repository-relative path {@code .marshall/local/worktrees/baseline-<plan_id>-<sha12>}
     * @throws IllegalArgumentException if the plan id or merge base breaks its grammar
     */
    public static String path(String planId, String mergeBase) {
        Objects.requireNonNull(planId, "planId");
        Objects.requireNonNull(mergeBase, MERGE_BASE);
        if (!PLAN_ID.matcher(planId).matches()) {
            throw new IllegalArgumentException("not a plan id: " + planId);
        }
        if (!SHA1.matcher(mergeBase).matches()) {
            throw new IllegalArgumentException("not a 40-hex merge base: " + mergeBase);
        }
        return ROOT + "/" + PREFIX + planId + "-" + mergeBase.substring(0, 12);
    }

    /**
     * Whether a baseline worktree path belongs to exactly the given plan.
     * <p>
     * The tree name is {@code baseline-<plan_id>-<sha12>}; the plan id is matched whole, never as a prefix of another
     * plan id ({@code ab} against {@code ab-cd}).
     *
     * @param treePath the repository-relative path of a baseline worktree
     * @param planId   the plan id
     * @return whether the path names a baseline worktree of exactly that plan id
     */
    public static boolean isTreeOf(String treePath, String planId) {
        Objects.requireNonNull(treePath, "treePath");
        Objects.requireNonNull(planId, "planId");
        if (!PLAN_ID.matcher(planId).matches() || !treePath.startsWith(ROOT + "/" + PREFIX)) {
            return false;
        }
        String treeName = treePath.substring((ROOT + "/" + PREFIX).length());
        String planPrefix = planId + "-";
        if (!treeName.startsWith(planPrefix)) {
            return false;
        }
        String suffix = treeName.substring(planPrefix.length());
        return SHA12.matcher(suffix).matches();
    }

    /**
     * Decides the lifecycle step for the observed state. An existing tree whose merge base is unreadable is replaced
     * while the plan is active and removed when the plan has ended.
     *
     * @param planId      the plan id
     * @param mergeBase   the merge base the plan's base proof is taken at
     * @param observation the observed worktree state
     * @return the decision
     */
    public static Decision decide(String planId, String mergeBase, Observation observation) {
        Objects.requireNonNull(observation, "observation");
        var path = path(planId, mergeBase);
        if (!observation.planActive()) {
            if (!observation.exists()) {
                return Decision.of(Action.NONE, path, null);
            }
            var existing = existingPath(planId, observation, path);
            return new Decision(Action.REMOVE, existing, existing, "plan_ended");
        }
        if (!observation.exists()) {
            return Decision.of(Action.CREATE, path, "absent");
        }
        if (observation.mergeBase() == null) {
            var removePath = observation.existingPath() == null ? path : observation.existingPath();
            return new Decision(Action.REPLACE, path, removePath, "merge_base_unreadable");
        }
        if (!mergeBase.equals(observation.mergeBase())) {
            var oldPath = observation.existingPath() == null ? path(planId, observation.mergeBase())
                    : observation.existingPath();
            return new Decision(Action.REPLACE, path, oldPath, "merge_base_moved");
        }
        if (!observation.clean()) {
            return new Decision(Action.REPLACE, path, path, "worktree_dirty");
        }
        return Decision.of(Action.REUSE, path, null);
    }

    private static String existingPath(String planId, Observation observation, String requestedPath) {
        if (observation.existingPath() != null) {
            return Objects.requireNonNull(observation.existingPath());
        }
        return observation.mergeBase() == null ? requestedPath : path(planId, observation.mergeBase());
    }

    /**
     * Judges a finished base job. A dirty worktree means the job rewrote committed files in the baseline worktree, so
     * its result is never accepted and the base is reported as dirtied. On a clean worktree only a completed run — a
     * succeeded or failed job — is accepted as baseline proof; a timed-out, killed or otherwise uncompleted run is
     * refused, because it produced no completed baseline result.
     *
     * @param fate          the fate of the finished base job
     * @param worktreeClean whether the worktree's status is empty after the job
     * @return the verdict; {@code dirtyingBase} is true only for a dirty worktree
     */
    public static RunVerdict classifyRun(Fate fate, boolean worktreeClean) {
        Objects.requireNonNull(fate, "fate");
        if (!worktreeClean) {
            return new RunVerdict(false, true,
                    "the job rewrote committed files in the baseline worktree and dirtied the base");
        }
        if (fate == Fate.SUCCEEDED || fate == Fate.FAILED) {
            return new RunVerdict(true, false, fate == Fate.SUCCEEDED
                    ? "the baseline job left the worktree clean"
                    : "the baseline job failed on a clean worktree");
        }
        return new RunVerdict(false, false, "the baseline job ended " + fate.wireName()
                + " on a clean worktree, so it produced no completed baseline result");
    }
}
