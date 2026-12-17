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
 * <li>the plan is active, the tree is dirty: {@link Action#REPLACE} ({@code worktree_dirty});</li>
 * <li>the plan is no longer active and the tree exists: {@link Action#REMOVE}; without a tree, {@link Action#NONE}.</li>
 * </ul>
 * A job that rewrites committed files in the baseline worktree is reported as dirtying the base and never accepted
 * ({@link #classifyRun(boolean, boolean)}): its result is not proof, and the next decision replaces the tree.
 *
 * @since 0.1
 */
@UtilityClass
public class BaselineWorktreePlan {

    /** The root of the baseline scratch worktrees inside the main checkout. */
    public static final String ROOT = ".marshall/local/worktrees";

    /** The baseline tree name prefix. */
    public static final String PREFIX = "baseline-";

    private static final Pattern PLAN_ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,126}[a-z0-9]");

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
     * @param mergeBase    the merge base the worktree was created at, or {@code null} when none exists
     * @param clean        whether {@code git.status} of the worktree is empty
     * @param planActive   whether the plan still holds a phase that uses the baseline worktree (finalize)
     * @since 0.1
     */
    @Builder
    public record Observation(boolean exists, @Nullable String mergeBase, boolean clean, boolean planActive) {

        /**
         * Validates the observation.
         *
         * @throws IllegalArgumentException if a present worktree names no merge base
         */
        public Observation {
            if (exists && (mergeBase == null || mergeBase.isBlank())) {
                throw new IllegalArgumentException("an existing baseline worktree names its merge base");
            }
        }

        /** @return the observation of a plan without a worktree */
        public static Observation absent(boolean planActive) {
            return new Observation(false, null, true, planActive);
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
     * Decides the lifecycle step for the observed state.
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
            var existing = path(planId, Objects.requireNonNull(observation.mergeBase(), MERGE_BASE));
            return new Decision(Action.REMOVE, existing, existing, "plan_ended");
        }
        if (!observation.exists()) {
            return Decision.of(Action.CREATE, path, "absent");
        }
        if (!mergeBase.equals(observation.mergeBase())) {
            var oldPath = path(planId, Objects.requireNonNull(observation.mergeBase(), MERGE_BASE));
            return new Decision(Action.REPLACE, path, oldPath, "merge_base_moved");
        }
        if (!observation.clean()) {
            return new Decision(Action.REPLACE, path, path, "worktree_dirty");
        }
        return Decision.of(Action.REUSE, path, null);
    }

    /**
     * Judges a finished base job: a dirty worktree means the job rewrote committed files in the baseline worktree, so
     * its result is never accepted and the base is reported as dirtied.
     *
     * @param jobSucceeded whether the job itself exited successfully
     * @param worktreeClean whether the worktree's status is empty after the job
     * @return the verdict; {@code dirtyingBase} is true only for a dirty worktree
     */
    public static RunVerdict classifyRun(boolean jobSucceeded, boolean worktreeClean) {
        if (!worktreeClean) {
            return new RunVerdict(false, true,
                    "the job rewrote committed files in the baseline worktree and dirtied the base");
        }
        return new RunVerdict(true, false, jobSucceeded ? "the baseline job left the worktree clean"
                : "the baseline job failed on a clean worktree");
    }
}
