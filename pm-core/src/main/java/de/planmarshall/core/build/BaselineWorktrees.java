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

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BaselineVerdictEngine.BaselineInput;
import de.planmarshall.core.build.BaselineVerdictEngine.CoverageFailure;
import de.planmarshall.core.build.BaselineWorktreePlan.Decision;
import de.planmarshall.core.build.BaselineWorktreePlan.Observation;
import de.planmarshall.core.build.BaselineWorktreePlan.RunVerdict;
import de.planmarshall.core.store.JobRecord.Fate;

/**
 * The baseline scratch worktree lifecycle over a port of the git worktree operations and a status check (Job Runtime
 * § Gate Honesty Verification, item 4, Baseline Separation; Filesystem Layout § Worktree Lifecycle).
 * <p>
 * {@link BaselineWorktreePlan} holds the pure decision; this class reads the observed state through the {@link Port},
 * applies the decision and judges a finished base job. The port is implemented by the providers epic or the assembly
 * (PLAN-PV-01's {@code git.worktree-add}, worktree removal and {@code git.status}); this package composes no {@code git}
 * command and starts no process.
 * <p>
 * The proof is fail-closed: {@link #evaluate} takes the provider's CI result from {@link BaseResultSource} as the
 * primary proof and the diagnostics of a local build of the merge base in the baseline worktree as the fallback. A
 * primary result that does not exist falls back to the supplied fallback diagnostics; when neither is available the
 * engine receives no base diagnostics and attributes every diagnostic and coverage failure to the plan with
 * {@link BaselineVerdict#failClosed()} true, never a silent pass.
 *
 * @since 0.1
 */
@UtilityClass
public class BaselineWorktrees {

    /**
     * The port of the baseline worktree operations and the status check; implemented by the providers epic or the
     * assembly.
     *
     * @since 0.1
     */
    public interface Port {

        /**
         * @param path the repository-relative path of the baseline worktree
         * @return whether the worktree directory exists
         */
        boolean exists(String path);

        /**
         * Returns the existing baseline tree of the plan under any path, or empty when the plan has none. The scan
         * matches only a tree name that {@link BaselineWorktreePlan#isTreeOf(String, String)} accepts for this plan id
         * — the plan id is matched whole, never as a prefix of another plan id ({@code ab} must not match a tree of
         * {@code ab-cd}). The returned tree carries its path separately from its merge base, which is {@code null}
         * when the tree is half-created or its merge base is unreadable.
         *
         * @param planId the plan id
         * @return the existing tree and its merge base, or empty when the plan has none
         */
        Optional<ExistingTree> existingTree(String planId);

        /**
         * An existing baseline tree of a plan.
         *
         * @param path      the repository-relative path of the tree
         * @param mergeBase the merge base the tree was created at, or {@code null} when it is unreadable
         * @since 0.1
         */
        record ExistingTree(String path, @Nullable String mergeBase) {

            /** @throws NullPointerException if the path is {@code null} */
            public ExistingTree {
                Objects.requireNonNull(path, "path");
            }
        }

        /**
         * @param path the repository-relative path of the baseline worktree
         * @return the merge base commit the worktree was created at, or {@code null} when it is absent or unreadable
         */
        @Nullable
        String mergeBaseAt(String path);

        /**
         * @param path the repository-relative path of the baseline worktree
         * @return whether {@code git.status} of the worktree is empty
         */
        boolean isClean(String path);

        /**
         * Creates the detached worktree at the commit.
         *
         * @param path   the repository-relative path of the baseline worktree
         * @param commit the 40-hex commit the worktree is detached at
         */
        void worktreeAdd(String path, String commit);

        /**
         * Removes the worktree.
         *
         * @param path the repository-relative path of the baseline worktree
         */
        void worktreeRemove(String path);
    }

    /**
     * Observes the plan's baseline worktree through the port.
     *
     * @param planId      the plan id
     * @param mergeBase   the 40-hex merge base the plan's proof is taken at
     * @param planActive  whether the plan still holds a baseline-using phase
     * @param port        the worktree port
     * @return the observed state
     */
    public static Observation observe(String planId, String mergeBase, boolean planActive, Port port) {
        Objects.requireNonNull(port, "port");
        var path = BaselineWorktreePlan.path(planId, mergeBase);
        if (!port.exists(path)) {
            return Observation.absent(planActive);
        }
        return new Observation(true, port.mergeBaseAt(path), port.isClean(path), planActive);
    }

    /**
     * Decides the lifecycle step from the port's observed state.
     *
     * @param planId     the plan id
     * @param mergeBase  the 40-hex merge base
     * @param planActive whether the plan still holds a baseline-using phase
     * @param port       the worktree port
     * @return the decision
     */
    public static Decision decide(String planId, String mergeBase, boolean planActive, Port port) {
        var path = BaselineWorktreePlan.path(planId, mergeBase);
        if (!port.exists(path)) {
            var existing = port.existingTree(planId);
            if (existing.isPresent() && BaselineWorktreePlan.isTreeOf(existing.get().path(), planId)) {
                return BaselineWorktreePlan.decide(planId, mergeBase,
                        new Observation(true, existing.get().mergeBase(), port.isClean(existing.get().path()),
                                planActive, existing.get().path()));
            }
            return BaselineWorktreePlan.decide(planId, mergeBase, Observation.absent(planActive));
        }
        return BaselineWorktreePlan.decide(planId, mergeBase,
                observe(planId, mergeBase, planActive, port));
    }

    /**
     * Applies a decision through the port: {@code CREATE} adds the worktree at the merge base, {@code REPLACE} removes
     * the old worktree and adds a new one, {@code REMOVE} removes it, and {@code REUSE} and {@code NONE} touch nothing.
     * The removal of a {@code REPLACE} is issued only when the tree exists.
     *
     * @param decision  the decision to apply
     * @param mergeBase the 40-hex merge base the worktree is created at
     * @param port      the worktree port
     */
    public static void apply(Decision decision, String mergeBase, Port port) {
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(port, "port");
        switch (decision.action()) {
            case CREATE -> port.worktreeAdd(decision.path(), mergeBase);
            case REPLACE -> {
                if (decision.removePath() != null && port.exists(decision.removePath())) {
                    port.worktreeRemove(decision.removePath());
                }
                port.worktreeAdd(decision.path(), mergeBase);
            }
            case REMOVE -> port.worktreeRemove(decision.path());
            case REUSE, NONE -> {
                // REUSE and NONE touch neither the worktree nor its path.
            }
        }
    }

    /**
     * Evaluates the baseline verdict with the provider's CI result as the primary proof and the local build of the
     * merge base as the fallback. A primary result counts only when it names the requested check and commit. When no
     * primary result counts, the fallback diagnostics serve only for an accepted {@link RunVerdict}: a dirtying or
     * uncompleted base run withholds its diagnostics and leaves the verdict fail-closed, as does the absence of both
     * proofs, so every diagnostic and coverage failure is attributed to the plan.
     *
     * @param source               the primary proof seam
     * @param check                the check the gate evaluates
     * @param commit               the commit the primary result is read at
     * @param runVerdict           the verdict on the finished local base job
     * @param fallbackDiagnostics  the diagnostics of a local build of the merge base in the baseline worktree, or
     *                             {@code null} when no such build result was obtained
     * @param planDiagnostics      the plan run's located diagnostics
     * @param coverageFailures     the plan run's coverage threshold failures
     * @return the verdict
     */
    public static BaselineVerdict evaluate(BaseResultSource source, String check, String commit,
            RunVerdict runVerdict, @Nullable List<Diagnostic> fallbackDiagnostics, List<Diagnostic> planDiagnostics,
            List<CoverageFailure> coverageFailures) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(check, "check");
        Objects.requireNonNull(commit, "commit");
        Objects.requireNonNull(runVerdict, "runVerdict");
        var primary = source.read(check, commit)
                .filter(result -> check.equals(result.check()) && commit.equals(result.commit()));
        @Nullable List<Diagnostic> baseDiagnostics;
        if (primary.isPresent()) {
            baseDiagnostics = primary.get().green() ? List.of() : primary.get().diagnostics();
        } else if (!runVerdict.accepted()) {
            baseDiagnostics = null;
        } else {
            baseDiagnostics = fallbackDiagnostics;
        }
        return BaselineVerdictEngine.evaluate(BaselineInput.builder()
                .planDiagnostics(planDiagnostics)
                .baseDiagnostics(baseDiagnostics)
                .coverageFailures(coverageFailures)
                .build());
    }

    /**
     * Evaluates the baseline verdict from a finished base job's fate and worktree cleanliness, judging it through
     * {@link BaselineWorktreePlan#classifyRun(Fate, boolean)} first.
     *
     * @param source              the primary proof seam
     * @param check               the check the gate evaluates
     * @param commit              the commit the primary result is read at
     * @param fate                the fate of the finished base job
     * @param worktreeClean       whether the baseline worktree is clean after the job
     * @param fallbackDiagnostics the diagnostics of a local build of the merge base, or {@code null}
     * @param planDiagnostics     the plan run's located diagnostics
     * @param coverageFailures    the plan run's coverage threshold failures
     * @return the verdict
     */
    @SuppressWarnings("java:S107") // the overload mirrors the primary proof signature with the job's fate and cleanliness
    public static BaselineVerdict evaluate(BaseResultSource source, String check, String commit,
            Fate fate, boolean worktreeClean,
            @Nullable List<Diagnostic> fallbackDiagnostics, List<Diagnostic> planDiagnostics,
            List<CoverageFailure> coverageFailures) {
        return evaluate(source, check, commit, BaselineWorktreePlan.classifyRun(fate, worktreeClean),
                fallbackDiagnostics, planDiagnostics, coverageFailures);
    }
}
