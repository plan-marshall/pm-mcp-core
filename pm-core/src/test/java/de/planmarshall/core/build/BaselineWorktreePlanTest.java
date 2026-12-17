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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.build.BaselineVerdictEngine.CoverageFailure;
import de.planmarshall.core.build.BaselineWorktreePlan.Action;
import de.planmarshall.core.build.BaselineWorktreePlan.Observation;
import de.planmarshall.core.build.BaselineWorktrees.Port;

/**
 * The pure baseline worktree decision table, its port application, the dirtying-base report and the fail-closed proof
 * evaluation (Job Runtime § Gate Honesty Verification, item 4).
 */
@EnableGeneratorController
@DisplayName("Baseline worktree plan")
class BaselineWorktreePlanTest {

    /** Contract: a commit id is 40 lower-case hex digits; the value behind the shape is drawn. */
    private static String commit() {
        var builder = new StringBuilder(40);
        for (int index = 0; index < 40; index++) {
            builder.append(Integer.toHexString(Generators.integers(0, 15).next()));
        }
        return builder.toString();
    }

    private static String planId() {
        return "ar-" + Generators.integers(1, 999).next();
    }

    private static String path(String planId, String mergeBase) {
        return ".marshall/local/worktrees/baseline-" + planId + "-" + mergeBase.substring(0, 12);
    }

    private static Diagnostic diagnostic(String file, String message) {
        return new Diagnostic(file, null, null, message, Category.COMPILATION_ERROR, Severity.ERROR, null);
    }

    @Nested
    @DisplayName("decision table")
    class DecisionTable {

        @Test
        @DisplayName("reuse for an unchanged merge base and a clean worktree")
        void reuse() {
            var plan = planId();
            var mergeBase = commit();
            var decision = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, mergeBase, true, true));

            assertAll("reuse row",
                    () -> assertEquals(Action.REUSE, decision.action(), "clean unchanged tree is reused"),
                    () -> assertEquals(path(plan, mergeBase), decision.path(), "the path names the merge base"),
                    () -> assertNull(decision.reason(), "reuse carries no reason"));
        }

        @Test
        @DisplayName("replace when the merge base moved, and create when none exists")
        void replaceWhenBaseMoved() {
            var plan = planId();
            var oldBase = commit();
            var newBase = commit();
            var moved = BaselineWorktreePlan.decide(plan, newBase,
                    new Observation(true, oldBase, true, true));
            var create = BaselineWorktreePlan.decide(plan, newBase, Observation.absent(true));

            assertAll("replace and create rows",
                    () -> assertEquals(Action.REPLACE, moved.action(), "moved merge base is replaced"),
                    () -> assertEquals("merge_base_moved", moved.reason(), "the reason names the move"),
                    () -> assertEquals(Action.CREATE, create.action(), "absent tree is created"),
                    () -> assertEquals(path(plan, newBase), create.path(), "the created path names the plan id"));
        }

        @Test
        @DisplayName("replace when the worktree is dirty, and matched control clean at the same base")
        void replaceWhenDirty() {
            var plan = planId();
            var mergeBase = commit();
            var dirty = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, mergeBase, false, true));
            var clean = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, mergeBase, true, true));

            assertAll("dirty worktree row",
                    () -> assertEquals(Action.REPLACE, dirty.action(), "dirty worktree is replaced"),
                    () -> assertEquals("worktree_dirty", dirty.reason(), "the reason names the dirty tree"),
                    () -> assertEquals(Action.REUSE, clean.action(), "clean control at same base is reused"));
        }

        @Test
        @DisplayName("remove when the plan ended, and none when no tree exists")
        void removeWhenPlanEnded() {
            var plan = planId();
            var mergeBase = commit();
            var oldTreeBase = commit();
            var remove = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, mergeBase, true, false));
            var removeMovedTree = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, oldTreeBase, true, false));
            var none = BaselineWorktreePlan.decide(plan, mergeBase, Observation.absent(false));

            assertAll("remove row",
                    () -> assertEquals(Action.REMOVE, remove.action(), "ended plan removes the tree"),
                    () -> assertEquals("plan_ended", remove.reason(), "the reason names the ended plan"),
                    () -> assertEquals(path(plan, oldTreeBase), removeMovedTree.path(),
                            "the existing tree path is removed, not the new base path"),
                    () -> assertEquals(path(plan, oldTreeBase), removeMovedTree.removePath(),
                            "the removal path names the existing tree"),
                    () -> assertEquals(Action.NONE, none.action(), "no tree and ended plan does nothing"));
        }

        @Test
        @DisplayName("a job that rewrites committed files in the baseline worktree dirties the base and is never accepted")
        void dirtyingBaseIsReported() {
            var dirty = BaselineWorktreePlan.classifyRun(true, false);
            var clean = BaselineWorktreePlan.classifyRun(true, true);
            var failedClean = BaselineWorktreePlan.classifyRun(false, true);

            assertAll("dirtying base",
                    () -> assertTrue(dirty.dirtyingBase(), "a dirty worktree is reported as dirtying the base"),
                    () -> assertFalse(dirty.accepted(), "a dirty job is never accepted"),
                    () -> assertTrue(clean.accepted(), "clean succeeded control is accepted"),
                    () -> assertTrue(failedClean.accepted(), "a failed clean baseline build is proof"),
                    () -> assertFalse(clean.dirtyingBase(), "clean control does not dirty the base"));
        }
    }

    @Nested
    @DisplayName("port application")
    class PortApplication {

        @Test
        @DisplayName("create adds the detached worktree at the merge base")
        void createAdds() {
            var plan = planId();
            var mergeBase = commit();
            var path = path(plan, mergeBase);
            Port port = createMock(Port.class);
            expect(port.exists(path)).andReturn(false);
            expect(port.existingMergeBase(plan)).andReturn(null);
            port.worktreeAdd(path, mergeBase);
            replay(port);

            var decision = BaselineWorktrees.decide(plan, mergeBase, true, port);
            BaselineWorktrees.apply(decision, mergeBase, port);

            assertAll("create",
                    () -> assertEquals(Action.CREATE, decision.action(), "absent worktree is created"),
                    () -> verify(port));
        }

        @Test
        @DisplayName("replace removes then adds; remove removes; reuse touches nothing")
        void applyOperations() {
            var plan = planId();
            var oldBase = commit();
            var newBase = commit();
            var newPath = path(plan, newBase);
            var oldPath = path(plan, oldBase);
            Port port = createMock(Port.class);
            expect(port.exists(oldPath)).andReturn(true);
            port.worktreeRemove(oldPath);
            port.worktreeAdd(newPath, newBase);
            replay(port);

            var decision = BaselineWorktreePlan.decide(plan, newBase,
                    new Observation(true, oldBase, true, true));
            BaselineWorktrees.apply(decision, newBase, port);

            verify(port);
        }

        @Test
        @DisplayName("reuse issues no worktree operation")
        void reuseTouchesNothing() {
            var plan = planId();
            var mergeBase = commit();
            Port port = createMock(Port.class);
            replay(port);

            BaselineWorktrees.apply(BaselineWorktreePlan.Decision.of(Action.REUSE, path(plan, mergeBase), null),
                    mergeBase, port);

            verify(port);
        }
    }

    @Nested
    @DisplayName("proof evaluation")
    class ProofEvaluation {

        @Test
        @DisplayName("an unobtainable proof is the fail-closed verdict")
        void unobtainableProofIsFailClosed() {
            var failed = diagnostic("src/App.java", "cannot find symbol");
            var verdict = BaselineWorktrees.evaluate((check, commit) -> Optional.empty(), "quality-gate", commit(),
                    null, List.of(failed), List.of());

            assertAll("fail-closed",
                    () -> assertTrue(verdict.failClosed(), "no proof leaves the verdict fail-closed"),
                    () -> assertEquals(List.of(failed), verdict.planCaused(), "every diagnostic is plan-caused"),
                    () -> assertTrue(verdict.baseline().isEmpty(), "nothing is accepted as baseline"),
                    () -> assertFalse(verdict.facts().isEmpty(), "the facts say the base could not be read"));
        }

        @Test
        @DisplayName("a matching primary base failure is baseline and its control is plan-caused")
        void primaryProofAttributesBaseline() {
            var same = diagnostic("src/App.java", "cannot find symbol");
            var other = diagnostic("src/Other.java", "different failure");
            var source = (BaseResultSource) (check, commit) -> Optional.of(
                    new BaseResultSource.Result(check, commit, false, List.of(same)));
            var verdict = BaselineWorktrees.evaluate(source, "verify", commit(), null, List.of(same, other),
                    List.of(new CoverageFailure("untouched", false)));

            assertAll("primary attribution",
                    () -> assertFalse(verdict.failClosed(), "a readable base is used"),
                    () -> assertEquals(List.of(same), verdict.baseline(), "the matching failure is baseline"),
                    () -> assertEquals(List.of(other), verdict.planCaused(), "the unmatched one is plan-caused"),
                    () -> assertEquals(1, verdict.baselineDebt().size(), "untouched coverage failure is debt"));
        }

        @Test
        @DisplayName("a fallback local build serves when the provider has no result")
        void fallbackProofServes() {
            var failed = diagnostic("src/App.java", "cannot find symbol");
            var verdict = BaselineWorktrees.evaluate((check, commit) -> Optional.empty(), "verify", commit(),
                    List.of(failed), List.of(failed), List.of());

            assertAll("fallback",
                    () -> assertFalse(verdict.failClosed(), "the fallback proof is usable"),
                    () -> assertEquals(List.of(failed), verdict.baseline(), "fallback failure matches"));
        }
    }
}
