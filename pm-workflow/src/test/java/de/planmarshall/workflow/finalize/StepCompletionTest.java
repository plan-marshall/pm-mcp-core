/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.InputScope;
import de.planmarshall.workflow.finalize.StepCompletion.Completed;
import de.planmarshall.workflow.finalize.StepCompletion.CompletionRefused;
import de.planmarshall.workflow.finalize.StepCompletion.CurrencyContext;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;

/**
 * The rules over the step records (Phase Workflows § Step Records, Re-Fire &amp; Loop-Back Rules): the one firing
 * completion, the unsettled outcome, the re-fire outcome, the anchor obligation and the positional Phase-Exit
 * Completeness check with the waived completion that satisfies the position but no barrier predicate.
 */
@EnableGeneratorController
@DisplayName("Step completion")
class StepCompletionTest {

    private static String head() {
        return Generators.strings("0123456789abcdef", 40, 40).next();
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
    }

    private static String path() {
        return Generators.letterStrings(4, 12).next().toLowerCase(Locale.ROOT);
    }

    private static CurrencyContext context(String currentHead, Set<String> changed) {
        return context(currentHead, currentHead, changed);
    }

    private static CurrencyContext context(String currentHead, String recordedHead, Set<String> changed) {
        return CurrencyContext.builder().currentHeadSha(currentHead).rebaseReplayedCommits(false)
                .changedRepoRelativePathsByHead(Map.of(recordedHead, changed))
                .realizedFootprint(RealizedFootprint.unresolvable())
                .evaluator(new VerdictCurrencyEvaluator(path -> false)).build();
    }

    private static FinalizeStepDescriptor declared(String glob) {
        return FinalizeFixtures.step("default:declared", 20).headDependent(InputScope.DECLARED, glob).build();
    }

    private static FinalizeStepDescriptor remoteState(String name, int order) {
        return FinalizeFixtures.step(name, order).headDependent(InputScope.REMOTE_STATE).build();
    }

    private static StepRecord open() {
        return StepCompletion.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of());
    }

    @Nested
    @DisplayName("the firing lifecycle")
    class Firings {

        @Test
        @DisplayName("a firing opens once, re-entry continues it and completion happens once")
        void singleCompletionPerFiring() {
            var opened = StepCompletion.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of());
            var reentered = StepCompletion.openFiring(opened, instant(), Firing.Cause.FIRST, 0, null, List.of());

            assertAll("Opening and re-entry",
                    () -> assertEquals(StepRecord.Outcome.RUNNING, opened.outcome(),
                            "the opened firing sets the step running"),
                    () -> assertEquals(1, opened.firings().size(), "one firing opens on entry"),
                    () -> assertTrue(opened.openFiring(), "the firing is the open one"),
                    () -> assertEquals(opened, reentered, "re-entry continues the open firing"));

            var completed = StepCompletion.completeFiring(opened, Firing.Outcome.DONE, null);

            assertAll("Single completion",
                    () -> assertEquals(StepRecord.Outcome.DONE, completed.outcome(),
                            "the completion sets the step done"),
                    () -> assertEquals(Firing.Outcome.DONE, completed.currentFiring().orElseThrow().outcome(),
                            "the firing carries the settled outcome"),
                    () -> assertFalse(completed.openFiring(), "the firing is closed"),
                    () -> assertThrows(IllegalStateException.class,
                            () -> StepCompletion.completeFiring(completed, Firing.Outcome.FAILED, null),
                            "a second completion is refused"));
        }

        @Test
        @DisplayName("an unsettled outcome emits no completion")
        void unsettledOutcomeEmitsNoCompletion() {
            var opened = StepCompletion.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of());

            for (var outcome : StepCompletion.UNSETTLED_OUTCOMES) {
                var unchanged = StepCompletion.completeFiring(opened, outcome);
                assertAll("Unsettled " + outcome,
                        () -> assertEquals(opened, unchanged, "the unsettled outcome leaves the record unchanged"),
                        () -> assertTrue(unchanged.openFiring(), "the firing stays open"));
            }
        }

        @Test
        @DisplayName("a re-fire sets unverified before the step runs and opens a new firing")
        void refireSetsUnverified() {
            var done = StepCompletion.completeFiring(
                    StepCompletion.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of()),
                    Firing.Outcome.DONE, null);

            var reFired = StepCompletion.refire(done);

            assertAll("Re-fire",
                    () -> assertEquals(StepRecord.Outcome.UNVERIFIED, reFired.outcome(),
                            "a re-fire sets the outcome unverified"),
                    () -> assertNotSame(StepRecord.Outcome.DONE, reFired.outcome(),
                            "a prior done never survives a re-fire"));
            var second = StepCompletion.openFiring(reFired, instant(), Firing.Cause.INPUT_CHANGED, 1, null,
                    List.of());
            assertAll("Second firing",
                    () -> assertEquals(2, second.firings().size(), "the re-fire opens one more firing"),
                    () -> assertEquals(Firing.Cause.INPUT_CHANGED, second.currentFiring().orElseThrow().cause(),
                            "the new firing keeps its cause"));
        }

        @Test
        @DisplayName("a re-fire clears the step head and a completion records the last firing head")
        void headFollowsLastFiring() {
            var step = remoteState("default:ci-verify", 22);
            var firstHead = head();
            var done = assertInstanceOf(Completed.class,
                    StepCompletion.complete(open(), step, Firing.Outcome.DONE, () -> firstHead),
                    "a valid server head admits the done completion").stepRecord();
            var reFired = StepCompletion.refire(done);
            var opened = StepCompletion.openFiring(reFired, instant(), Firing.Cause.INPUT_CHANGED, 1, null, List.of());
            var failed = assertInstanceOf(Completed.class,
                    StepCompletion.complete(opened, step, Firing.Outcome.FAILED, () -> null),
                    "a failed completion is admitted without a head").stepRecord();
            var reopened = StepCompletion.openFiring(failed, instant(), Firing.Cause.FAILURE, 1, null, List.of());
            var newHead = head();
            var redone = assertInstanceOf(Completed.class,
                    StepCompletion.complete(reopened, step, Firing.Outcome.DONE, () -> newHead),
                    "a new done with a server head is admitted").stepRecord();

            assertAll("Head follows the last firing",
                    () -> assertNull(reFired.headAtCompletion(), "a re-fire clears the step-level head"),
                    () -> assertNull(opened.headAtCompletion(), "the new open firing carries no head"),
                    () -> assertEquals(StepRecord.Outcome.FAILED, failed.outcome(),
                            "the current outcome is the failed firing"),
                    () -> assertNull(failed.headAtCompletion(), "a failed completion clears the step head"),
                    () -> assertNull(failed.currentFiring().orElseThrow().headAtCompletion(),
                            "the failed firing has no head"),
                    () -> assertEquals(newHead, redone.headAtCompletion(), "a new done records the new head"),
                    () -> assertEquals(newHead, redone.currentFiring().orElseThrow().headAtCompletion(),
                            "the last firing carries the same head"));
        }

        @Test
        @DisplayName("a skipped head-dependent completion records the server-derived head")
        void skippedHeadDependentRecordsHead() {
            var step = remoteState("default:automatic-review", 30);
            var recorded = head();

            var skipped = assertInstanceOf(Completed.class,
                    StepCompletion.complete(open(), step, Firing.Outcome.SKIPPED, () -> recorded),
                    "a skipped completion with a server head is admitted").stepRecord();

            assertAll("Skipped head-dependent step",
                    () -> assertEquals(recorded, skipped.headAtCompletion(),
                            "the skipped step records the server-derived head"),
                    () -> assertEquals(recorded, skipped.currentFiring().orElseThrow().headAtCompletion(),
                            "the skipped firing records the same head"));
        }

        @Test
        @DisplayName("a waived completion through complete keeps its waiver id or is refused")
        void waivedCompletionThroughComplete() {
            var step = remoteState("default:automatic-review", 30);
            var waived = StepCompletion.complete(open(), step, Firing.Outcome.WAIVED, "W-12", () -> null);
            var missing = StepCompletion.complete(open(), step, Firing.Outcome.WAIVED, null, () -> null);
            var unexpected = StepCompletion.complete(open(), step, Firing.Outcome.DONE, "W-12", () -> head());

            var accepted = assertInstanceOf(Completed.class, waived, "a waived completion with its id is admitted");
            var refused = assertInstanceOf(CompletionRefused.class, missing,
                    "a waived completion without its id is refused");
            var forbidden = assertInstanceOf(CompletionRefused.class, unexpected,
                    "a waiver id on a done completion is refused");
            assertAll("Waived completion through complete",
                    () -> assertEquals(StepRecord.Outcome.WAIVED, accepted.stepRecord().outcome(),
                            "the accepted completion is waived"),
                    () -> assertEquals("W-12", accepted.stepRecord().waiverRef(), "the waiver id is kept on the record"),
                    () -> assertEquals("waiver_ref_required", refused.code(),
                            "the missing waiver id names waiver_ref_required"),
                    () -> assertEquals("waiver_ref_unexpected", forbidden.code(),
                            "an unexpected waiver id names waiver_ref_unexpected"));
        }

        @Test
        @DisplayName("a waived completion restores the historical stale anchor")
        void waivedCompletionRestoresHistoricalAnchor() {
            var step = remoteState("default:ci-verify", 22);
            var firstHead = head();
            var done = assertInstanceOf(Completed.class,
                    StepCompletion.complete(open(), step, Firing.Outcome.DONE, () -> firstHead),
                    "a valid server head admits the done").stepRecord();
            var reFired = StepCompletion.refire(done);
            var opened = StepCompletion.openFiring(reFired, instant(), Firing.Cause.INPUT_CHANGED, 1, null,
                    List.of());
            var waived = assertInstanceOf(Completed.class,
                    StepCompletion.complete(opened, step, Firing.Outcome.WAIVED, "W-12", () -> null),
                    "a waived completion with its id is admitted").stepRecord();

            assertAll("Waived historical anchor",
                    () -> assertNull(opened.headAtCompletion(), "the running re-fired step has no head"),
                    () -> assertEquals(firstHead, waived.headAtCompletion(),
                            "the waived record restores the stale anchor"),
                    () -> assertEquals(firstHead, waived.currentFiring().orElseThrow().headAtCompletion(),
                            "the waived firing carries the same anchor"));
        }

        @Test
        @DisplayName("a waived completion restores a legacy step-only anchor after reopening")
        void waivedCompletionRestoresLegacyStepOnlyAnchor() {
            var step = remoteState("default:ci-verify", 22);
            var firstHead = head();
            var legacy = StepRecord.builder().outcome(StepRecord.Outcome.DONE).headAtCompletion(firstHead)
                    .firings(List.of(Firing.builder().firedAt(instant()).cause(Firing.Cause.FIRST)
                            .loopBackIteration(0).queueTaskIds(List.of()).outcome(Firing.Outcome.DONE)
                            .proposals(List.of()).build()))
                    .build();
            var reFired = StepCompletion.refire(legacy);
            var opened = StepCompletion.openFiring(reFired, instant(), Firing.Cause.INPUT_CHANGED, 1, null,
                    List.of());
            var waived = assertInstanceOf(Completed.class,
                    StepCompletion.complete(opened, step, Firing.Outcome.WAIVED, "W-12", () -> null),
                    "a waived completion with its id is admitted").stepRecord();

            assertAll("Legacy step-only anchor",
                    () -> assertNull(reFired.headAtCompletion(), "the re-fired record clears the step anchor"),
                    () -> assertNull(opened.headAtCompletion(), "the new firing runs without a head"),
                    () -> assertEquals(firstHead, waived.headAtCompletion(),
                            "the waived record restores the legacy step anchor"),
                    () -> assertEquals(firstHead, waived.currentFiring().orElseThrow().headAtCompletion(),
                            "the waived firing carries the legacy anchor"));
        }

        @Test
        @DisplayName("a waived completion keeps its waiver id")
        void waivedCompletionKeepsWaiver() {
            var opened = StepCompletion.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of());

            var waived = StepCompletion.completeFiring(opened, Firing.Outcome.WAIVED, "W-12");

            assertAll("Waived completion",
                    () -> assertEquals(StepRecord.Outcome.WAIVED, waived.outcome(),
                            "the waived outcome is the step outcome"),
                    () -> assertEquals("W-12", waived.waiverRef(), "the waiver id is kept on the record"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StepCompletion.completeFiring(opened, Firing.Outcome.WAIVED, null),
                            "a waived completion without a waiver id is refused"));
        }

        @Test
        @DisplayName("a done completion receives the server-derived head or is refused")
        void doneCompletionReceivesAnchor() {
            var step = remoteState("default:ci-verify", 22);
            var opened = open();
            var derived = head();

            var completed = StepCompletion.complete(opened, step, Firing.Outcome.DONE, () -> derived);
            var refused = StepCompletion.complete(opened, step, Firing.Outcome.DONE, () -> null);

            var accepted = assertInstanceOf(Completed.class, completed, "a derived head admits the completion");
            var denial = assertInstanceOf(CompletionRefused.class, refused, "an absent head refuses the completion");
            assertAll("Anchor obligation",
                    () -> assertEquals(derived, accepted.stepRecord().headAtCompletion(),
                            "the step records the derived head"),
                    () -> assertEquals(derived, accepted.stepRecord().currentFiring().orElseThrow().headAtCompletion(),
                            "the firing records the derived head"),
                    () -> assertEquals(VerdictCurrencyEvaluator.MISSING_HEAD_AT_COMPLETION, denial.code(),
                            "the refusal is missing_head_at_completion"));
        }
    }

    @Nested
    @DisplayName("the positional Phase-Exit Completeness check")
    class Position {

        @Test
        @DisplayName("a stale lower-order done blocks the entry")
        void staleLowerOrderDoneBlocks() {
            var input = path() + ".java";
            var step = declared(input);
            var recorded = head();
            var done = StepCompletion.completeFiring(
                    StepCompletion.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of()),
                    Firing.Outcome.DONE, null);
            done = done.withHeadAtCompletion(recorded);
            var changed = Set.of(input);

            var stale = StepCompletion.shared().evaluatePosition(70, List.of(step), Map.of(step.name(), done),
                    context(head(), recorded, changed));
            var current = StepCompletion.shared().evaluatePosition(70, List.of(step), Map.of(step.name(), done),
                    context(recorded, recorded, Set.of()));

            assertAll("Stale lower-order step",
                    () -> assertFalse(stale.complete(), "the stale lower-order step blocks the entry"),
                    () -> assertTrue(stale.missingSteps().contains(step.name()),
                            "the result names the missing step"),
                    () -> assertTrue(current.complete(), "the same head satisfies the position"));
        }

        @Test
        @DisplayName("each lower-order step is evaluated with the diff from its own anchor")
        void perAnchorDiffsResolveSeparately() {
            var first = FinalizeFixtures.step("default:first", 5).headDependent(InputScope.DECLARED, "x.java")
                    .build();
            var second = FinalizeFixtures.step("default:second", 6).headDependent(InputScope.DECLARED, "x.java")
                    .build();
            var firstHead = head();
            var secondHead = head();
            var currentHead = head();
            var firstDone = assertInstanceOf(Completed.class,
                    StepCompletion.complete(open(), first, Firing.Outcome.DONE, () -> firstHead),
                    "the first step is anchored at its head").stepRecord();
            var secondDone = assertInstanceOf(Completed.class,
                    StepCompletion.complete(open(), second, Firing.Outcome.DONE, () -> secondHead),
                    "the second step is anchored at its head").stepRecord();
            var context = CurrencyContext.builder().currentHeadSha(currentHead).rebaseReplayedCommits(false)
                    .changedRepoRelativePathsByHead(Map.of(
                            firstHead, Set.of("x.java", "y.java"),
                            secondHead, Set.of("y.java")))
                    .realizedFootprint(RealizedFootprint.unresolvable())
                    .evaluator(new VerdictCurrencyEvaluator(path -> false)).build();

            var result = StepCompletion.shared().evaluatePosition(70, List.of(first, second),
                    Map.of(first.name(), firstDone, second.name(), secondDone), context);

            assertAll("Per-anchor diffs",
                    () -> assertFalse(result.complete(), "the earlier anchored step is stale at its head"),
                    () -> assertEquals(List.of(first.name()), result.missingSteps(),
                            "only the stale earlier step is missing"));
        }

        @Test
        @DisplayName("a waived step satisfies the position but not a barrier predicate")
        void waivedSatisfiesPositionNotBarrier() {
            var step = remoteState("default:automatic-review", 30);
            var waived = StepCompletion.completeFiring(
                    StepCompletion.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of()),
                    Firing.Outcome.WAIVED, "W-3");

            var result = StepCompletion.shared().evaluatePosition(70, List.of(step),
                    Map.of(step.name(), waived), context(head(), Set.of()));

            assertAll("Waived step",
                    () -> assertTrue(result.complete(), "a waived step satisfies the position"),
                    () -> assertTrue(result.waivedSteps().contains(step.name()),
                            "the result names the waived step"),
                    () -> assertTrue(result.missingSteps().isEmpty(), "no step is missing from the position check"),
                    () -> assertFalse(StepCompletion.satisfiesBarrierPredicate(waived),
                            "a waived step never satisfies a barrier predicate by itself"));
        }

        @Test
        @DisplayName("an open firing of a lower-order step counts as missing")
        void openFiringCountsMissing() {
            var step = remoteState("default:automatic-review", 30);
            var running = open();

            var result = StepCompletion.shared().evaluatePosition(70, List.of(step),
                    Map.of(step.name(), running), context(head(), Set.of()));

            assertAll("Open firing",
                    () -> assertFalse(result.complete(), "an open firing does not satisfy the position"),
                    () -> assertEquals(List.of(step.name()), result.missingSteps(),
                            "the open firing step is named missing"));
        }

        @Test
        @DisplayName("a re-fired failed step blocks and a new done at the new head passes")
        void refiredFailedBlocksAndNewDonePasses() {
            var step = remoteState("default:ci-verify", 22);
            var recorded = head();
            var done = assertInstanceOf(Completed.class,
                    StepCompletion.complete(open(), step, Firing.Outcome.DONE, () -> recorded),
                    "a valid server head admits the recorded done").stepRecord();
            var reFired = StepCompletion.refire(done);
            var failed = assertInstanceOf(Completed.class, StepCompletion.complete(
                            StepCompletion.openFiring(reFired, instant(), Firing.Cause.INPUT_CHANGED, 1, null, List.of()),
                            step, Firing.Outcome.FAILED, () -> null),
                    "a failed completion of a re-fired step is admitted").stepRecord();
            var failedPosition = StepCompletion.shared().evaluatePosition(70, List.of(step),
                    Map.of(step.name(), failed), context(recorded, Set.of()));
            var newHead = head();
            var redone = assertInstanceOf(Completed.class, StepCompletion.complete(
                    StepCompletion.openFiring(failed, instant(), Firing.Cause.FAILURE, 1, null, List.of()),
                    step, Firing.Outcome.DONE, () -> newHead), "a done at the new head is admitted").stepRecord();
            var currentPosition = StepCompletion.shared().evaluatePosition(70, List.of(step),
                    Map.of(step.name(), redone), context(newHead, Set.of()));

            assertAll("Re-fired red step",
                    () -> assertFalse(failedPosition.complete(), "a re-fired failed step blocks the next order"),
                    () -> assertTrue(failedPosition.missingSteps().contains(step.name()),
                            "the failed step is named missing"),
                    () -> assertTrue(currentPosition.complete(), "a re-fire ending done at the new head passes"));
        }

        @Test
        @DisplayName("a current skipped completion satisfies the position and a missing anchor blocks")
        void skippedHeadDependentPosition() {
            var step = remoteState("default:automatic-review", 30);
            var recorded = head();
            var skipped = assertInstanceOf(Completed.class,
                    StepCompletion.complete(open(), step, Firing.Outcome.SKIPPED, () -> recorded),
                    "a skipped completion with a server head is admitted").stepRecord();
            var current = StepCompletion.shared().evaluatePosition(70, List.of(step),
                    Map.of(step.name(), skipped), context(recorded, Set.of()));
            var withoutHead = assertInstanceOf(Completed.class,
                    StepCompletion.complete(open(), step, Firing.Outcome.SKIPPED, () -> null),
                    "a skipped completion without a head is admitted").stepRecord();
            var blocked = StepCompletion.shared().evaluatePosition(70, List.of(step),
                    Map.of(step.name(), withoutHead), context(head(), Set.of()));

            assertAll("Skipped head-dependent position",
                    () -> assertTrue(current.complete(), "a current skipped completion satisfies the position"),
                    () -> assertNull(withoutHead.headAtCompletion(), "a skipped step without a head keeps none"),
                    () -> assertFalse(blocked.complete(), "a skipped step without an anchor blocks the entry"));
        }

        @Test
        @DisplayName("a settled outcome needs a matching last firing for the barrier predicate")
        void barrierPredicateRequiresMatchingSettledFiring() {
            var running = Firing.builder().firedAt(instant()).cause(Firing.Cause.FIRST).loopBackIteration(0)
                    .queueTaskIds(List.of()).outcome(Firing.Outcome.RUNNING).proposals(List.of()).build();
            var mismatched = StepRecord.builder().outcome(StepRecord.Outcome.DONE)
                    .firings(List.of(running)).build();
            var skipped = StepRecord.builder().outcome(StepRecord.Outcome.SKIPPED).firings(List.of(running)).build();

            assertAll("Barrier predicate",
                    () -> assertFalse(StepCompletion.satisfiesBarrierPredicate(mismatched),
                            "a done with a running last firing satisfies no barrier"),
                    () -> assertFalse(StepCompletion.satisfiesBarrierPredicate(skipped),
                            "a skipped with a running last firing satisfies no barrier"));
        }

        @Test
        @DisplayName("a non-head-dependent done satisfies the position without a currency check")
        void nonHeadDependentDoneSatisfies() {
            var step = FinalizeFixtures.step("default:push", 11).build();
            var done = StepCompletion.completeFiring(
                    StepCompletion.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of()),
                    Firing.Outcome.DONE, null);

            var result = StepCompletion.shared().evaluatePosition(70, List.of(step), Map.of(step.name(), done),
                    context(head(), Set.of(path())));

            assertTrue(result.complete(), "a non-head-dependent done satisfies the position");
        }

        @Test
        @DisplayName("the shared evaluator is one instance")
        void sharedInstanceIsOne() {
            assertSame(StepCompletion.shared(), StepCompletion.shared(), "the evaluator is the one shared instance");
        }
    }
}
