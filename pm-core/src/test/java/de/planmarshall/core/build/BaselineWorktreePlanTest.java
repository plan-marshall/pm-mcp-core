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
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import de.planmarshall.core.build.BaselineWorktreePlan.RunVerdict;
import de.planmarshall.core.build.BaselineWorktrees.Port;
import de.planmarshall.core.store.JobRecord.Fate;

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

    /** Contract: the baseline worktree path layout is the literal under test. */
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
                    () -> assertEquals(path(plan, mergeBase), removeMovedTree.path(),
                            "the observed tree at the requested path is removed"),
                    () -> assertEquals(path(plan, mergeBase), removeMovedTree.removePath(),
                            "the removal path is the observed requested path"),
                    () -> assertEquals(Action.NONE, none.action(), "no tree and ended plan does nothing"));
        }

        @Test
        @DisplayName("a tree at the requested path reporting another or a malformed merge base is removed at that path")
        void movedBaseAtRequestedPathRemovesObservedPath() {
            var plan = planId();
            var newBase = commit();
            var oldBase = commit();
            var requested = path(plan, newBase);
            var moved = BaselineWorktreePlan.decide(plan, newBase,
                    new Observation(true, oldBase, true, true));
            var malformed = BaselineWorktreePlan.decide(plan, newBase,
                    new Observation(true, "not-a-40-hex-sha", true, true));

            assertAll("observed path removal",
                    () -> assertEquals(Action.REPLACE, moved.action(), "moved base is replaced"),
                    () -> assertEquals(requested, moved.removePath(),
                            "the tree at the requested path is the one removed"),
                    () -> assertEquals(Action.REPLACE, malformed.action(), "malformed base is replaced"),
                    () -> assertEquals(requested, malformed.removePath(),
                            "a malformed merge base never throws on removal"));
        }

        @Test
        @DisplayName("a dirty or clean tree under another path is replaced or reused at the observed path")
        void treeUnderAnotherPathUsesObservedPath() {
            var plan = planId();
            var mergeBase = commit();
            var requested = path(plan, mergeBase);
            var observed = path(plan, commit());
            var dirty = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, mergeBase, false, true, observed));
            var clean = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, mergeBase, true, true, observed));

            assertAll("observed path for another path",
                    () -> assertEquals(Action.REPLACE, dirty.action(), "dirty old tree is replaced"),
                    () -> assertEquals(requested, dirty.path(), "the replacement is created at the requested path"),
                    () -> assertEquals(observed, dirty.removePath(), "the dirty old tree at its observed path is removed"),
                    () -> assertEquals(Action.REUSE, clean.action(), "clean old tree at the same base is reused"),
                    () -> assertEquals(observed, clean.path(), "the reuse points at the observed path, not the absent one"));
        }

        @Test
        @DisplayName("a run verdict cannot be both accepted and dirtying the base")
        void runVerdictRejectsAcceptedAndDirtying() {
            var exception = assertThrows(IllegalArgumentException.class,
                    () -> new RunVerdict(true, true, "contradictory"),
                    "a contradictory verdict is refused");

            assertTrue(exception.getMessage().contains("accepted"), "the refusal names the contradictory state");
        }

        @Test
        @DisplayName("a job that rewrites committed files in the baseline worktree dirties the base and is never accepted")
        void dirtyingBaseIsReported() {
            var dirty = BaselineWorktreePlan.classifyRun(Fate.SUCCEEDED, false);
            var clean = BaselineWorktreePlan.classifyRun(Fate.SUCCEEDED, true);
            var failedClean = BaselineWorktreePlan.classifyRun(Fate.FAILED, true);
            var timedOut = BaselineWorktreePlan.classifyRun(Fate.TIMED_OUT, true);
            var killed = BaselineWorktreePlan.classifyRun(Fate.KILLED, true);

            assertAll("dirtying base",
                    () -> assertTrue(dirty.dirtyingBase(), "a dirty worktree is reported as dirtying the base"),
                    () -> assertFalse(dirty.accepted(), "a dirty job is never accepted"),
                    () -> assertTrue(clean.accepted(), "clean succeeded control is accepted"),
                    () -> assertTrue(failedClean.accepted(), "a failed clean baseline build is proof"),
                    () -> assertFalse(clean.dirtyingBase(), "clean control does not dirty the base"),
                    () -> assertFalse(timedOut.accepted(), "a timed-out clean run is refused"),
                    () -> assertFalse(killed.accepted(), "a killed clean run is refused"),
                    () -> assertFalse(timedOut.dirtyingBase(), "a timed-out run does not dirty the base"));
        }

        @Test
        @DisplayName("replace when the merge base is unreadable, and remove when the plan ended")
        void unreadableMergeBaseIsDecided() {
            var plan = planId();
            var mergeBase = commit();
            var expected = path(plan, mergeBase);
            var replace = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, null, true, true));
            var replaceBlank = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, "   ", true, true));
            var remove = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, null, true, false));

            assertAll("unreadable merge base",
                    () -> assertEquals(Action.REPLACE, replace.action(), "unreadable tree is replaced"),
                    () -> assertEquals(expected, replace.path(), "the replacement keeps the path"),
                    () -> assertEquals(expected, replace.removePath(), "the unreadable tree is removed"),
                    () -> assertEquals("merge_base_unreadable", replace.reason(), "the reason names the unreadability"),
                    () -> assertEquals(Action.REPLACE, replaceBlank.action(), "blank merge base reads as unreadable"),
                    () -> assertEquals(Action.REMOVE, remove.action(), "ended plan removes unreadable tree"),
                    () -> assertEquals(expected, remove.removePath(), "the removed path is the existing tree"));
        }

        @Test
        @DisplayName("contract plan ids: a tree belongs to its exact plan id and never to a prefix plan id")
        void treeBelongsToExactPlanId() {
            var mergeBase = commit();
            // Contract: "ab" is a prefix of "ab-cd"; the plan ids are the literal under test.
            var ownPath = path("ab", mergeBase);
            var longerPath = path("ab-cd", mergeBase);

            assertAll("plan id ownership",
                    () -> assertTrue(BaselineWorktreePlan.isTreeOf(ownPath, "ab"), "own tree belongs to the plan"),
                    () -> assertFalse(BaselineWorktreePlan.isTreeOf(longerPath, "ab"), "prefix plan id never matches"),
                    () -> assertTrue(BaselineWorktreePlan.isTreeOf(longerPath, "ab-cd"), "longer tree belongs to its plan"),
                    () -> assertFalse(BaselineWorktreePlan.isTreeOf(ownPath, "ab-cd"), "shorter tree is another plan's"));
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
            expect(port.existingTree(plan)).andReturn(Optional.empty());
            port.worktreeAdd(path, mergeBase);
            replay(port);

            var decision = BaselineWorktrees.decide(plan, mergeBase, true, port);
            BaselineWorktrees.apply(decision, mergeBase, port);

            assertAll("create",
                    () -> assertEquals(Action.CREATE, decision.action(), "absent worktree is created"),
                    () -> verify(port));
        }

        @Test
        @DisplayName("a tree of another plan answered by the port is refused and the exact plan's tree is used")
        void anotherPlansTreeFromPortIsRefused() {
            // Contract: plan id "ab" is a prefix of "ab-cd", so the two tree names differ only in the plan id.
            var plan = "ab";
            var otherPlan = "ab-cd";
            var mergeBase = commit();
            var requested = path(plan, mergeBase);
            var otherTree = path(otherPlan, mergeBase);
            var ownOldBase = commit();
            var ownOldTree = path(plan, ownOldBase);
            Port foreign = createMock(Port.class);
            expect(foreign.exists(requested)).andReturn(false);
            expect(foreign.existingTree(plan)).andReturn(Optional.of(new Port.ExistingTree(otherTree, mergeBase)));
            replay(foreign);
            Port exact = createMock(Port.class);
            expect(exact.exists(requested)).andReturn(false);
            expect(exact.existingTree(plan)).andReturn(Optional.of(new Port.ExistingTree(ownOldTree, ownOldBase)));
            expect(exact.isClean(ownOldTree)).andReturn(true);
            replay(exact);

            var refused = BaselineWorktrees.decide(plan, mergeBase, true, foreign);
            var used = BaselineWorktrees.decide(plan, mergeBase, true, exact);

            assertAll("plan id ownership through the port",
                    () -> assertEquals(Action.CREATE, refused.action(), "another plan's tree is never used or removed"),
                    () -> assertEquals(requested, refused.path(), "the new tree is created at the requested path"),
                    () -> assertEquals(Action.REPLACE, used.action(), "the exact plan's tree is used"),
                    () -> assertEquals(ownOldTree, used.removePath(), "the exact plan's observed tree is removed"),
                    () -> verify(foreign),
                    () -> verify(exact));
        }

        @Test
        @DisplayName("replace removes the observed tree then adds the new one")
        void replaceRemovesObservedTreeThenAdds() {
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
                    new Observation(true, oldBase, true, true, oldPath));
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

        @Test
        @DisplayName("remove removes the existing tree through the port")
        void removeRemoves() {
            var plan = planId();
            var mergeBase = commit();
            var baselinePath = path(plan, mergeBase);
            Port port = createMock(Port.class);
            port.worktreeRemove(baselinePath);
            replay(port);

            var decision = BaselineWorktreePlan.decide(plan, mergeBase,
                    new Observation(true, mergeBase, true, false));
            BaselineWorktrees.apply(decision, mergeBase, port);

            assertAll("remove",
                    () -> assertEquals(Action.REMOVE, decision.action(), "ended plan decides remove"),
                    () -> verify(port));
        }

        @Test
        @DisplayName("observe of an absent tree returns the absent observation")
        void observeAbsent() {
            var plan = planId();
            var mergeBase = commit();
            Port port = createMock(Port.class);
            expect(port.exists(path(plan, mergeBase))).andReturn(false);
            replay(port);

            var observation = BaselineWorktrees.observe(plan, mergeBase, true, port);

            assertAll("absent observation",
                    () -> assertFalse(observation.exists(), "absent tree reads as not existing"),
                    () -> assertNull(observation.mergeBase(), "absent tree names no merge base"),
                    () -> assertTrue(observation.clean(), "absent tree reads clean"),
                    () -> assertTrue(observation.planActive(), "active flag is carried through"),
                    () -> verify(port));
        }

        @Test
        @DisplayName("an unreadable merge base is replaced through the port, and removed when ended")
        void unreadableMergeBaseThroughPort() {
            var plan = planId();
            var mergeBase = commit();
            var baselinePath = path(plan, mergeBase);
            Port replacePort = createMock(Port.class);
            expect(replacePort.exists(baselinePath)).andReturn(true).times(2);
            expect(replacePort.mergeBaseAt(baselinePath)).andReturn(null);
            expect(replacePort.isClean(baselinePath)).andReturn(true);
            replay(replacePort);
            var replace = BaselineWorktrees.decide(plan, mergeBase, true, replacePort);

            Port removePort = createMock(Port.class);
            expect(removePort.exists(baselinePath)).andReturn(true).times(2);
            expect(removePort.mergeBaseAt(baselinePath)).andReturn(null);
            expect(removePort.isClean(baselinePath)).andReturn(true);
            replay(removePort);
            var remove = BaselineWorktrees.decide(plan, mergeBase, false, removePort);

            assertAll("unreadable through port",
                    () -> assertEquals(Action.REPLACE, replace.action(), "active plan replaces unreadable tree"),
                    () -> assertEquals(baselinePath, replace.path(), "replacement keeps the observed path"),
                    () -> assertEquals(Action.REMOVE, remove.action(), "ended plan removes unreadable tree"),
                    () -> assertEquals(baselinePath, remove.removePath(), "removal names the observed path"),
                    () -> verify(replacePort),
                    () -> verify(removePort));
        }

        @Test
        @DisplayName("a readable clean tree is kept as it is through the port")
        void readableTreeControl() {
            var plan = planId();
            var mergeBase = commit();
            var baselinePath = path(plan, mergeBase);
            Port port = createMock(Port.class);
            expect(port.exists(baselinePath)).andReturn(true).times(2);
            expect(port.mergeBaseAt(baselinePath)).andReturn(mergeBase);
            expect(port.isClean(baselinePath)).andReturn(true);
            replay(port);

            var decision = BaselineWorktrees.decide(plan, mergeBase, true, port);

            assertAll("readable control",
                    () -> assertEquals(Action.REUSE, decision.action(), "readable clean tree is reused"),
                    () -> assertEquals(baselinePath, decision.path(), "reuse keeps the observed path"),
                    () -> verify(port));
        }

        @Test
        @DisplayName("an old tree under another path is replaced at the new merge base")
        void oldTreeUnderAnotherPath() {
            var plan = planId();
            var oldBase = commit();
            var newBase = commit();
            var newPath = path(plan, newBase);
            var oldPath = path(plan, oldBase);
            Port port = createMock(Port.class);
            expect(port.exists(newPath)).andReturn(false);
            expect(port.existingTree(plan)).andReturn(Optional.of(new Port.ExistingTree(oldPath, oldBase)));
            expect(port.isClean(oldPath)).andReturn(true);
            replay(port);

            var decision = BaselineWorktrees.decide(plan, newBase, true, port);

            assertAll("old tree under another path",
                    () -> assertEquals(Action.REPLACE, decision.action(), "old tree under other path is replaced"),
                    () -> assertEquals(newPath, decision.path(), "the new tree takes the new base path"),
                    () -> assertEquals(oldPath, decision.removePath(), "the old tree path is removed"),
                    () -> assertEquals("merge_base_moved", decision.reason(), "the reason names the move"),
                    () -> verify(port));
        }

        @Test
        @DisplayName("an unreadable old tree under another path is replaced or removed")
        void unreadableOldTreeUnderAnotherPath() {
            var plan = planId();
            var newBase = commit();
            var oldPath = path(plan, commit());
            var newPath = path(plan, newBase);
            Port activePort = createMock(Port.class);
            expect(activePort.exists(newPath)).andReturn(false);
            expect(activePort.existingTree(plan)).andReturn(Optional.of(new Port.ExistingTree(oldPath, null)));
            expect(activePort.isClean(oldPath)).andReturn(true);
            replay(activePort);

            var replace = BaselineWorktrees.decide(plan, newBase, true, activePort);

            Port inactivePort = createMock(Port.class);
            expect(inactivePort.exists(newPath)).andReturn(false);
            expect(inactivePort.existingTree(plan)).andReturn(Optional.of(new Port.ExistingTree(oldPath, null)));
            expect(inactivePort.isClean(oldPath)).andReturn(true);
            replay(inactivePort);

            var remove = BaselineWorktrees.decide(plan, newBase, false, inactivePort);

            assertAll("unreadable old tree under another path",
                    () -> assertEquals(Action.REPLACE, replace.action(), "active plan replaces unreadable old tree"),
                    () -> assertEquals(newPath, replace.path(), "the replacement takes the new base path"),
                    () -> assertEquals(oldPath, replace.removePath(), "the old tree path is removed"),
                    () -> assertEquals("merge_base_unreadable", replace.reason(), "the reason names unreadability"),
                    () -> assertEquals(Action.REMOVE, remove.action(), "ended plan removes unreadable old tree"),
                    () -> assertEquals(oldPath, remove.removePath(), "removal names the old tree path"),
                    () -> verify(activePort),
                    () -> verify(inactivePort));
        }
    }

    @Nested
    @DisplayName("proof evaluation")
    class ProofEvaluation {

        private RunVerdict acceptedClean() {
            return new RunVerdict(true, false, "the baseline job left the worktree clean");
        }

        private BaseResultSource emptySource(String check, String commit) {
            BaseResultSource source = createMock(BaseResultSource.class);
            expect(source.read(check, commit)).andReturn(Optional.empty());
            replay(source);
            return source;
        }

        @Test
        @DisplayName("an unobtainable proof is the fail-closed verdict")
        void unobtainableProofIsFailClosed() {
            var failed = diagnostic("src/App.java", "cannot find symbol");
            var commit = commit();
            var verdict = BaselineWorktrees.evaluate(emptySource("quality-gate", commit), "quality-gate", commit,
                    acceptedClean(), null, List.of(failed), List.of());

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
            var commit = commit();
            BaseResultSource source = createMock(BaseResultSource.class);
            expect(source.read("verify", commit)).andReturn(Optional.of(
                    new BaseResultSource.Result("verify", commit, false, List.of(same))));
            replay(source);
            var verdict = BaselineWorktrees.evaluate(source, "verify", commit, acceptedClean(), null,
                    List.of(same, other), List.of(new CoverageFailure("untouched", false)));

            assertAll("primary attribution",
                    () -> assertFalse(verdict.failClosed(), "a readable base is used"),
                    () -> assertEquals(List.of(same), verdict.baseline(), "the matching failure is baseline"),
                    () -> assertEquals(List.of(other), verdict.planCaused(), "the unmatched one is plan-caused"),
                    () -> assertEquals(1, verdict.baselineDebt().size(), "untouched coverage failure is debt"),
                    () -> verify(source));
        }

        @Test
        @DisplayName("a fallback local build serves when the provider has no result")
        void fallbackProofServes() {
            var failed = diagnostic("src/App.java", "cannot find symbol");
            var commit = commit();
            var verdict = BaselineWorktrees.evaluate(emptySource("verify", commit), "verify", commit,
                    acceptedClean(), List.of(failed), List.of(failed), List.of());

            assertAll("fallback",
                    () -> assertFalse(verdict.failClosed(), "the fallback proof is usable"),
                    () -> assertEquals(List.of(failed), verdict.baseline(), "fallback failure matches"));
        }

        @Test
        @DisplayName("a dirtying base run withholds its fallback diagnostics and stays fail-closed")
        void dirtyingRunWithholdsFallback() {
            var failed = diagnostic("src/App.java", "cannot find symbol");
            var commit = commit();
            var dirtying = BaselineWorktreePlan.classifyRun(Fate.SUCCEEDED, false);
            var verdict = BaselineWorktrees.evaluate(emptySource("verify", commit), "verify", commit,
                    dirtying, List.of(failed), List.of(failed), List.of());

            assertAll("dirtying fallback",
                    () -> assertTrue(verdict.failClosed(), "dirtying run leaves verdict fail-closed"),
                    () -> assertTrue(verdict.baseline().isEmpty(), "dirtying run proves no baseline"),
                    () -> assertEquals(List.of(failed), verdict.planCaused(), "the failure stays plan-caused"));
        }

        @Test
        @DisplayName("a refused fate fails closed through evaluate with its fallback withheld")
        void refusedFatesFailClosedThroughEvaluate() {
            var failed = diagnostic("src/App.java", "cannot find symbol");
            var refusedFates = List.of(Fate.CANCELLED, Fate.INDETERMINATE, Fate.REFUSED, Fate.FAILED_UNPARSED);
            var commit = commit();
            var verdicts = refusedFates.stream()
                    .map(fate -> BaselineWorktrees.evaluate(emptySource("verify", commit), "verify", commit,
                            fate, true, List.of(failed), List.of(failed), List.of()))
                    .toList();

            assertAll("refused fates fail closed",
                    () -> assertTrue(verdicts.stream().allMatch(BaselineVerdict::failClosed),
                            "every refused fate leaves the verdict fail-closed"),
                    () -> assertTrue(verdicts.stream().allMatch(verdict -> verdict.planCaused().equals(List.of(failed))),
                            "every refused fate attributes the diagnostic to the plan"));
        }

        @Test
        @DisplayName("a primary result for another commit or check is not proof")
        void foreignResultIsNotProof() {
            var failed = diagnostic("src/App.java", "cannot find symbol");
            var requestedCommit = commit();
            var otherCommit = commit();
            BaseResultSource wrongCommit = createMock(BaseResultSource.class);
            expect(wrongCommit.read("verify", requestedCommit)).andReturn(Optional.of(
                    new BaseResultSource.Result("verify", otherCommit, false, List.of(failed))));
            replay(wrongCommit);
            BaseResultSource wrongCheck = createMock(BaseResultSource.class);
            expect(wrongCheck.read("verify", requestedCommit)).andReturn(Optional.of(
                    new BaseResultSource.Result("another-gate", requestedCommit, false, List.of(failed))));
            replay(wrongCheck);

            var commitVerdict = BaselineWorktrees.evaluate(wrongCommit, "verify", requestedCommit, acceptedClean(),
                    null, List.of(failed), List.of());
            var checkVerdict = BaselineWorktrees.evaluate(wrongCheck, "verify", requestedCommit, acceptedClean(),
                    null, List.of(failed), List.of());

            assertAll("foreign primary result",
                    () -> assertTrue(commitVerdict.failClosed(), "a result for another commit is ignored"),
                    () -> assertTrue(commitVerdict.baseline().isEmpty(), "no baseline from another commit"),
                    () -> assertTrue(checkVerdict.failClosed(), "a result for another check is ignored"),
                    () -> assertTrue(checkVerdict.baseline().isEmpty(), "no baseline from another check"),
                    () -> verify(wrongCommit),
                    () -> verify(wrongCheck));
        }
    }
}
