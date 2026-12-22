/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static de.planmarshall.workflow.engine.ReplanFixtures.AT;
import static de.planmarshall.workflow.engine.ReplanFixtures.EXECUTE;
import static de.planmarshall.workflow.engine.ReplanFixtures.FINALIZE;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.easymock.Capture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanRecord.FallbackReason;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.ReplanTrigger.Kind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.engine.DecisionLogPort.Decided;
import de.planmarshall.workflow.engine.DecisionLogPort.Line;
import de.planmarshall.workflow.engine.ReplanTriggers.Ceiling;
import de.planmarshall.workflow.engine.ReplanTriggers.Checkpoint;
import de.planmarshall.workflow.engine.ReplanTriggers.Infeasible;
import de.planmarshall.workflow.engine.ReplanTriggers.Observed;
import de.planmarshall.workflow.engine.ReplanTriggers.TrialMerge;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The detection of the re-planning triggers at the server's checkpoints (PM-WF-17): each trigger from the facts its
 * checkpoint hands in, written to {@code replan_pending}, raised once per evidence and at most one per checkpoint.
 * The checkpoint ids, outcome names, decision point and choices are the contract of the specification.
 */
@EnableGeneratorController
@DisplayName("ReplanTriggers")
class ReplanTriggersTest {

    private static final Checkpoint ENVELOPE_RETURN = new Checkpoint("execute.evaluate-envelope-return", EXECUTE, AT);

    private static final Checkpoint EXIT_BARRIER = new Checkpoint("execute.exit-barrier", EXECUTE, AT);

    private static final Checkpoint REMEDIATE_BUILD = new Checkpoint("execute.remediate-build", EXECUTE, AT);

    private static final Checkpoint MERGE_SYNC = new Checkpoint("finalize.merge-sync", FINALIZE, AT);

    @TempDir
    Path base;

    private ReplanFixtures plan;

    private DecisionLogPort decisionLog;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        decisionLog = createMock(DecisionLogPort.class);
    }

    private ReplanTriggers.Evaluation check(Checkpoint checkpoint, Observed observed) {
        return plan.committed(transaction -> ReplanTriggers.check(plan.scope(), transaction, checkpoint, observed,
                ReplanFixtures.declarations(), decisionLog));
    }

    private static String sha() {
        return CoreGenerators.replanTriggers().next(Kind.MERGE_CONFLICT).headSha();
    }

    private static TrialMerge trialMerge(int conflicted) {
        var files = new ArrayList<String>();
        for (var index = 0; index < conflicted; index++) {
            files.add("src/conflicted-%d.java".formatted(index));
        }
        return new TrialMerge(sha(), sha(), files);
    }

    /** Records a fallback that judged the trigger, as the unit leaves it, and clears the pending trigger. */
    private void judge(ReplanTrigger trigger) {
        var number = plan.status().replans().size() + 1;
        plan.update(status -> {
            var replans = new ArrayList<>(status.replans());
            replans.add(ReplanRecord.builder().replanId("RP-" + number).trigger(trigger)
                    .decidedBy(ReplanRecord.DecidedBy.FALLBACK).fallbackReason(FallbackReason.BUDGET_SPENT)
                    .action(ReplanRecord.Action.HAND_BACK).recordedAt(AT).build());
            return status.withReplanPending(null).withReplans(replans);
        });
    }

    private Capture<List<Line>> expectOneAppend() {
        Capture<List<Line>> lines = newCapture();
        decisionLog.append(anyObject(ScopeTransaction.class), capture(lines));
        expectLastCall().once();
        replay(decisionLog);
        return lines;
    }

    @Nested
    @DisplayName("infeasible")
    class InfeasibleTrigger {

        @ParameterizedTest(name = "{1} at {0}")
        @CsvSource({ "execute.evaluate-envelope-return, infeasible_pending", "execute.exit-barrier, none_runnable" })
        @DisplayName("is raised from the handed-in outcome with the sorted task ids as its evidence key")
        void raisedFromHandedInOutcome(String stateId, String outcome) {
            replay(decisionLog);

            var evaluation = check(new Checkpoint(stateId, EXECUTE, AT),
                    Observed.builder().infeasible(new Infeasible(outcome, List.of("TASK-003", "TASK-001"))).build());

            var pending = plan.status().pendingReplan().orElseThrow();
            assertAll(
                    () -> assertEquals(Optional.of(pending), evaluation.trigger(), "the raised trigger is returned"),
                    () -> assertEquals(Kind.INFEASIBLE, pending.kind(), "the pending trigger is infeasible"),
                    () -> assertEquals("TASK-001,TASK-003", pending.evidenceKey(),
                            "the key is the sorted set of task ids"),
                    () -> assertEquals(stateId, pending.checkpoint(), "the trigger names its checkpoint"),
                    () -> assertEquals(AT, pending.raisedAt(), "the trigger carries the checkpoint's instant"));
            verify(decisionLog);
        }

        @ParameterizedTest(name = "outcome {0}")
        @ValueSource(strings = { "continue", "yielded", "completed" })
        @DisplayName("is not raised without the infeasible outcome, whatever task ids are handed in")
        void notRaisedWithoutOutcome(String outcome) {
            replay(decisionLog);

            var evaluation = check(ENVELOPE_RETURN,
                    Observed.builder().infeasible(new Infeasible(outcome, List.of("TASK-001"))).build());

            assertAll(
                    () -> assertTrue(evaluation.trigger().isEmpty(), "no trigger should be raised"),
                    () -> assertTrue(plan.status().pendingReplan().isEmpty(), "nothing should be pending"));
        }

        @Test
        @DisplayName("is raised once per evidence: a judged set of tasks raises nothing, a new set raises anew")
        void oncePerEvidence() {
            replay(decisionLog);
            var observed = Observed.builder()
                    .infeasible(new Infeasible(ReplanTriggers.INFEASIBLE_PENDING, List.of("TASK-002"))).build();
            judge(check(ENVELOPE_RETURN, observed).trigger().orElseThrow());

            var again = check(EXIT_BARRIER, Observed.builder()
                    .infeasible(new Infeasible(ReplanTriggers.NONE_RUNNABLE, List.of("TASK-002"))).build());
            var afterAgain = plan.status().pendingReplan();
            var anew = check(EXIT_BARRIER, Observed.builder().infeasible(
                    new Infeasible(ReplanTriggers.NONE_RUNNABLE, List.of("TASK-002", "TASK-003"))).build());

            assertAll(
                    () -> assertTrue(again.trigger().isEmpty(), "the judged evidence raises no trigger"),
                    () -> assertTrue(afterAgain.isEmpty(), "the judged evidence leaves nothing pending"),
                    () -> assertEquals("TASK-002,TASK-003", anew.trigger().orElseThrow().evidenceKey(),
                            "new evidence raises the trigger anew"));
        }

        @Test
        @DisplayName("a checkpoint is refused while the unit has not judged the pending trigger")
        void refusedWhilePending() {
            replay(decisionLog);
            var observed = Observed.builder()
                    .infeasible(new Infeasible(ReplanTriggers.INFEASIBLE_PENDING, List.of("TASK-002"))).build();
            check(ENVELOPE_RETURN, observed);
            var transaction = plan.open(AT);
            var scope = plan.scope();
            var declarations = ReplanFixtures.declarations();

            assertThrows(IllegalStateException.class, () -> ReplanTriggers.check(scope, transaction, EXIT_BARRIER,
                    observed, declarations, decisionLog), "a second trigger is refused while one is pending");
        }
    }

    @Nested
    @DisplayName("ceiling")
    class CeilingTrigger {

        @Test
        @DisplayName("is raised from the exhausted charge of a policy, keyed by the policy and its renewal")
        void raisedFromExhaustedCharge() {
            replay(decisionLog);
            var used = Generators.integers(1, 9).next().longValue();

            var evaluation = check(REMEDIATE_BUILD, Observed.builder()
                    .ceiling(Ceiling.of("build-failure", new LoopBackBudget.Charge.Exhausted(used, used))).build());

            var pending = plan.status().pendingReplan().orElseThrow();
            assertAll(
                    () -> assertEquals(Optional.of(pending), evaluation.trigger(), "the raised trigger is returned"),
                    () -> assertEquals(Kind.CEILING, pending.kind(), "the pending trigger is a ceiling"),
                    () -> assertEquals("build-failure:initial", pending.evidenceKey(),
                            "the key names the policy and no renewal"),
                    () -> assertEquals("{\"used\":%d,\"budget\":%d}".formatted(used, used), pending.measurement(),
                            "the measurement is the spent budget"));
        }

        @Test
        @DisplayName("is keyed by the re-planning that renewed the policy, so a renewed budget spent raises anew")
        void keyedByRenewal() {
            replay(decisionLog);
            plan.update(status -> LoopBackBudget.renew(status, "build-failure", "RP-1"));

            var evaluation = check(REMEDIATE_BUILD,
                    Observed.builder().ceiling(Ceiling.named("build-failure", "exhausted")).build());

            assertEquals("build-failure:RP-1", evaluation.trigger().orElseThrow().evidenceKey(),
                    "the key names the renewal it was spent in");
        }

        @ParameterizedTest(name = "outcome {0}")
        @ValueSource(strings = { "resolved", "stepped_out", "returned" })
        @DisplayName("is not raised by another outcome of the remediation call")
        void notRaisedByOtherOutcome(String outcome) {
            replay(decisionLog);

            var evaluation = check(REMEDIATE_BUILD,
                    Observed.builder().ceiling(Ceiling.named("build-failure", outcome)).build());

            assertTrue(evaluation.trigger().isEmpty(), "only exhausted raises the ceiling");
        }

        @Test
        @DisplayName("always enters the call state: an exhausted call raises it also for a judged key")
        void raisedAlsoForJudgedKey() {
            replay(decisionLog);
            var observed = Observed.builder().ceiling(Ceiling.named("ci-failure", "exhausted")).build();
            judge(check(REMEDIATE_BUILD, observed).trigger().orElseThrow());

            var again = check(REMEDIATE_BUILD, observed);

            assertEquals("ci-failure:initial", again.trigger().orElseThrow().evidenceKey(),
                    "the judged ceiling is raised for the unit");
        }
    }

    @Nested
    @DisplayName("merge_conflict")
    class MergeConflictTrigger {

        @Test
        @DisplayName("is raised at the threshold with the base and the head, and its measurement is logged as raise")
        void raisedAtThreshold() {
            var lines = expectOneAppend();
            var merge = trialMerge(10);

            var evaluation = check(MERGE_SYNC, Observed.builder().trialMerge(merge).build());

            var pending = plan.status().pendingReplan().orElseThrow();
            var line = assertInstanceOf(Decided.class, lines.getValue().getFirst(), "the line is a decided line");
            var measurement = line.measurements().getFirst();
            assertAll(
                    () -> assertEquals(Optional.of(pending), evaluation.trigger(), "the raised trigger is returned"),
                    () -> assertEquals(merge.baseSha() + ".." + merge.headSha(), pending.evidenceKey(),
                            "the key is the base commit and the head"),
                    () -> assertEquals(merge.headSha(), pending.headSha(), "the trigger carries the head"),
                    () -> assertEquals(1, lines.getValue().size(), "one line is appended for the evaluation"),
                    () -> assertEquals("replan.trigger", line.decisionPoint(), "the line is of the trigger point"),
                    () -> assertEquals("raise", line.choice(), "the evaluation that raised is logged as raise"),
                    () -> assertEquals(BigDecimal.TEN, measurement.value(), "the measured files are logged"),
                    () -> assertEquals(BigDecimal.TEN, measurement.threshold(), "the threshold in force is logged"),
                    () -> assertEquals(Measurement.Source.UNIT, measurement.source(), "the source is the unit"),
                    () -> assertEquals(ReplanFixtures.digest(ReplanFixtures.unitText()), measurement.unitDigest(),
                            "the unit digest names the bound unit"),
                    () -> assertEquals("D-0001", line.toRecord("D-0001").decisionId(),
                            "the line is a valid record of the log"));
            verify(decisionLog);
        }

        @Test
        @DisplayName("below the threshold raises nothing and logs its measurement as hold")
        void heldBelowThreshold() {
            var lines = expectOneAppend();

            var evaluation = check(MERGE_SYNC, Observed.builder().trialMerge(trialMerge(9)).build());

            var line = assertInstanceOf(Decided.class, lines.getValue().getFirst(), "the line is a decided line");
            assertAll(
                    () -> assertTrue(evaluation.trigger().isEmpty(), "nine files raise no trigger"),
                    () -> assertTrue(plan.status().pendingReplan().isEmpty(), "nothing should be pending"),
                    () -> assertEquals("hold", line.choice(), "the evaluation is logged as hold"),
                    () -> assertEquals(new BigDecimal(9), line.measurements().getFirst().value(),
                            "the measured files are logged"));
            verify(decisionLog);
        }

        @Test
        @DisplayName("counts distinct conflicted paths")
        void countsDistinctPaths() {
            expectOneAppend();
            var twice = new ArrayList<>(trialMerge(9).conflictedFiles());
            twice.addAll(List.copyOf(twice));

            var evaluation = check(MERGE_SYNC,
                    Observed.builder().trialMerge(new TrialMerge(sha(), sha(), twice)).build());

            assertTrue(evaluation.trigger().isEmpty(), "nine distinct paths stay below ten");
        }

        @Test
        @DisplayName("an evaluation that measured nothing appends no line and raises nothing")
        void skippedEvaluationRecordsNothing() {
            replay(decisionLog);

            var evaluation = check(MERGE_SYNC, Observed.builder().build());

            assertTrue(evaluation.trigger().isEmpty(), "a failed fetch raises no trigger");
            verify(decisionLog);
        }

        @Test
        @DisplayName("a judged base and head raises nothing again and is logged as hold")
        void oncePerBaseAndHead() {
            var merge = trialMerge(12);
            Capture<List<Line>> second = newCapture();
            decisionLog.append(anyObject(ScopeTransaction.class),
                    anyObject());
            decisionLog.append(anyObject(ScopeTransaction.class), capture(second));
            replay(decisionLog);
            judge(check(MERGE_SYNC, Observed.builder().trialMerge(merge).build()).trigger().orElseThrow());

            var again = check(MERGE_SYNC, Observed.builder().trialMerge(merge).build());

            assertAll(
                    () -> assertTrue(again.trigger().isEmpty(), "the judged merge raises no trigger"),
                    () -> assertEquals("hold", ((Decided) second.getValue().getFirst()).choice(),
                            "the judged merge is logged as hold"));
            verify(decisionLog);
        }
    }

    @Nested
    @DisplayName("order at one checkpoint")
    class Order {

        @Test
        @DisplayName("raises infeasible before ceiling and merge_conflict, and measures no merge then")
        void infeasibleFirst() {
            replay(decisionLog);

            var evaluation = check(EXIT_BARRIER, Observed.builder()
                    .infeasible(new Infeasible(ReplanTriggers.NONE_RUNNABLE, List.of("TASK-001")))
                    .ceiling(Ceiling.named("analysis", "exhausted")).trialMerge(trialMerge(20)).build());

            assertEquals(Kind.INFEASIBLE, evaluation.trigger().orElseThrow().kind(), "infeasible is raised first");
            verify(decisionLog);
        }

        @Test
        @DisplayName("raises ceiling before merge_conflict")
        void ceilingBeforeMerge() {
            replay(decisionLog);

            var evaluation = check(MERGE_SYNC, Observed.builder().ceiling(Ceiling.named("analysis", "exhausted"))
                    .trialMerge(trialMerge(20)).build());

            assertEquals(Kind.CEILING, evaluation.trigger().orElseThrow().kind(), "ceiling comes before the merge");
            verify(decisionLog);
        }
    }

    @Nested
    @DisplayName("a lane without an outline")
    class LaneWithoutOutline {

        @ParameterizedTest(name = "lane {0}")
        @CsvSource({ "LAND", "ADOPT" })
        @DisplayName("takes the fallback without a task, with the reason no_outline")
        void takesFallback(Lane lane) {
            var trigger = plan.pending(Kind.MERGE_CONFLICT);
            expectOneAppend();

            var gathered = plan.committed(transaction -> ReplanUnit.gather(plan.scope(), transaction,
                    ReplanUnit.GatherInput.builder().declarations(ReplanFixtures.declarations()).lane(lane)
                            .phase(FINALIZE).tasks(ReplanFixtures.tasks()).outlineLoopBackOffered(true).at(AT)
                            .build(),
                    decisionLog));

            assertEquals(new ReplanUnit.Fallback(trigger, FallbackReason.NO_OUTLINE), gathered,
                    "the lane takes the fallback no_outline");
        }
    }

    @Nested
    @DisplayName("the threshold conflict_min_files")
    class Threshold {

        private static String unit(int conflictMinFiles) {
            return ReplanFixtures.unitText().replace("declare conflict_min_files = 10",
                    "declare conflict_min_files = " + conflictMinFiles);
        }

        @ParameterizedTest(name = "{0} files")
        @ValueSource(ints = { 1, 50 })
        @DisplayName("is read at its compiled bounds 1 and 50")
        void readAtBounds(int bound) {
            assertEquals(bound, ReplanFixtures.declarations(unit(bound)).conflictMinFiles(),
                    "the bound value is the threshold in force");
        }

        @ParameterizedTest(name = "{0} files")
        @ValueSource(ints = { 0, 51 })
        @DisplayName("is refused beyond its bounds as declaration_invalid, with the unit named")
        void refusedBeyondBounds(int beyond) {
            var text = unit(beyond);

            var refused = assertInstanceOf(ReplanDeclarations.Refused.class,
                    ReplanDeclarations.of(ReplanFixtures.parse(text), ReplanFixtures.digest(text)),
                    "the unit beyond its bound is refused");

            assertAll(
                    () -> assertEquals(DeclarationBounds.DECLARATION_INVALID, refused.code(),
                            "the refusal carries the declaration code"),
                    () -> assertEquals("replan", refused.unit(), "the refusal names the unit"),
                    () -> assertTrue(refused.detail().getFirst().contains("conflict_min_files"),
                            "the refusal names the declaration"));
        }

        @Test
        @DisplayName("decides the trigger: one conflicted file raises it under a unit that declares 1")
        void decidesTheTrigger() {
            expectOneAppend();
            var declarations = ReplanFixtures.declarations(unit(1));

            var evaluation = plan.committed(transaction -> ReplanTriggers.check(plan.scope(), transaction,
                    MERGE_SYNC, Observed.builder().trialMerge(trialMerge(1)).build(), declarations, decisionLog));

            assertEquals(Kind.MERGE_CONFLICT, evaluation.trigger().orElseThrow().kind(),
                    "the declared threshold decides the trigger");
        }
    }
}
