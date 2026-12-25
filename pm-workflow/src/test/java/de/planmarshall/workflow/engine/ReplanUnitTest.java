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
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;


import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.GapRecord;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanRecord.Action;
import de.planmarshall.core.store.ReplanRecord.DecidedBy;
import de.planmarshall.core.store.ReplanRecord.FallbackReason;
import de.planmarshall.core.store.ReplanTrigger;
import de.planmarshall.core.store.ReplanTrigger.Kind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.engine.DecisionLogPort.Decided;
import de.planmarshall.workflow.engine.DecisionLogPort.Line;
import de.planmarshall.workflow.engine.ReplanPorts.Gap;
import de.planmarshall.workflow.engine.ReplanUnit.CallState;
import de.planmarshall.workflow.engine.ReplanUnit.ConservativeInput;
import de.planmarshall.workflow.engine.ReplanUnit.Exit;
import de.planmarshall.workflow.engine.ReplanUnit.GatherInput;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The engine's reading of the unit {@code replan} (PM-WF-17, PM-WF-7): its closed exits with their routes, what every
 * terminal does, the declarations of the bound unit, the task or the fallback at {@code replan.gather}, the
 * conservative fallback and the budget. The state ids, exits, reasons and decision points are the contract of the
 * state catalogue and the specification.
 */
@EnableGeneratorController
@DisplayName("ReplanUnit")
class ReplanUnitTest {

    @TempDir
    Path base;

    private ReplanFixtures plan;

    private ReplanPorts ports;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        ports = ReplanFixtures.strictPorts();
    }

    private Capture<List<Line>> expectDecisions() {
        Capture<List<Line>> lines = newCapture();
        ports.decisionLog().append(anyObject(ScopeTransaction.class), capture(lines));
        return lines;
    }

    private Capture<Gap> expectGap() {
        Capture<Gap> gap = newCapture();
        ports.gaps().write(anyObject(ScopeTransaction.class), capture(gap));
        return gap;
    }

    private GatherInput.GatherInputBuilder input(ReplanDeclarations declarations) {
        return GatherInput.builder().declarations(declarations).lane(Lane.DEEP).phase(EXECUTE)
                .tasks(ReplanFixtures.tasks()).outlineLoopBackOffered(true).at(AT);
    }

    private ReplanUnit.Gathered gather(GatherInput input) {
        return plan.committed(transaction -> ReplanUnit.gather(plan.scope(), transaction, input,
                ports.decisionLog()));
    }

    private ReplanUnit.Conserved conservative(ConservativeInput input) {
        return plan.committed(transaction -> ReplanUnit.conservative(plan.scope(), transaction, input, ports));
    }

    private static String unit(String declaration, int value) {
        return ReplanFixtures.unitText().replaceFirst("declare " + declaration + " = \\d+",
                "declare " + declaration + " = " + value);
    }

    /** Appends a record of a decider with the pending trigger and leaves it open, as a submit or a fallback does. */
    private ReplanRecord open(DecidedBy decidedBy) {
        var generated = CoreGenerators.replanRecords().next(decidedBy).toBuilder()
                .replanId("RP-" + (plan.status().replans().size() + 1)).outcome(null).build();
        plan.update(status -> {
            var replans = new ArrayList<>(status.replans());
            replans.add(generated);
            return status.withReplans(replans);
        });
        return generated;
    }

    @Nested
    @DisplayName("exits and their routes")
    class Routes {

        @ParameterizedTest(name = "{0} {1} runnable={2} -> {3}")
        @CsvSource({"EXECUTE, DONE, true, execute.envelope-ready, false",
                "EXECUTE, DONE, false, execute.verify-sweep, false",
                "EXECUTE, REENTERED, false, execute.envelope-ready, false",
                "EXECUTE, REAUTHOR, false, loop_back_outline, true", "EXECUTE, HAND_BACK, false, hand_back, true",
                "EXECUTE, STEPPED_OUT, false, hand_back, true", "FINALIZE, DONE, true, finalize.next-step, false",
                "FINALIZE, DONE, false, finalize.next-step, false",
                "FINALIZE, REENTERED, false, finalize.reenter-execute, false",
                "FINALIZE, REAUTHOR, false, finalize.loop-back-outline, false",
                "FINALIZE, HAND_BACK, false, finalize.hand-back, false",
                "FINALIZE, STEPPED_OUT, false, finalize.hand-back, false"})
        @DisplayName("each exit takes the route of its call state")
        void routePerExit(CallState callState, Exit exit, boolean runnable, String target, boolean phaseExit) {
            assertEquals(new ReplanUnit.Route(target, phaseExit), callState.route(exit, runnable),
                    "the exit takes the catalogued route");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Exit.class)
        @DisplayName("every terminal clears replan_pending and completes the record with its exit")
        void terminalClearsPendingAndCompletesRecord(Exit exit) {
            plan.pending(Kind.MERGE_CONFLICT);
            var replan = open(DecidedBy.FALLBACK);

            var completed = plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction,
                    replan.replanId(), exit));

            assertAll(
                    () -> assertTrue(plan.status().pendingReplan().isEmpty(), "the pending trigger is cleared"),
                    () -> assertEquals(Optional.of(exit.recorded()), completed.exit(),
                            "the record carries the exit"),
                    () -> assertEquals(exit.wireName(), plan.status().replan(replan.replanId()).orElseThrow()
                            .exit().orElseThrow().wireName(), "the stored record carries the exit name"));
        }

        @Test
        @DisplayName("a task that stepped out before a decision clears the pending trigger and judges nothing")
        void steppedOutBeforeADecision() {
            var trigger = plan.pending(Kind.INFEASIBLE);

            plan.committed(transaction -> {
                ReplanUnit.steppedOutUndecided(plan.scope(), transaction);
                return null;
            });

            assertAll(
                    () -> assertTrue(plan.status().pendingReplan().isEmpty(), "the pending trigger is cleared"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is appended for it"),
                    () -> assertFalse(plan.status().replanJudged(trigger.kind(), trigger.evidenceKey()),
                            "the evidence stays unjudged"));
        }

        @Test
        @DisplayName("stepping out without a pending trigger is a fault of the caller")
        void steppedOutNeedsPendingTrigger() {
            var transaction = plan.open(AT);
            var scope = plan.scope();

            assertThrows(IllegalStateException.class, () -> ReplanUnit.steppedOutUndecided(scope, transaction),
                    "no trigger is pending to step out of");
        }

        @Test
        @DisplayName("a record is completed once: a second terminal for it is refused")
        void completedOnce() {
            plan.pending(Kind.CEILING);
            var replan = open(DecidedBy.FALLBACK);
            plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction, replan.replanId(),
                    Exit.HAND_BACK));
            var transaction = plan.open(AT);
            var scope = plan.scope();
            var replanId = replan.replanId();

            assertThrows(IllegalStateException.class,
                    () -> ReplanUnit.terminal(scope, transaction, replanId, Exit.DONE),
                    "a completed record takes no second exit");
        }
    }

    @Nested
    @DisplayName("declarations of the bound unit")
    class Declarations {

        @Test
        @DisplayName("are read from the unit text stored under the digest the instance binds")
        void readFromBoundDigest() {
            var text = unit("replan_budget", 2);
            var reference = ReplanFixtures.bound(text);

            var reading = ReplanDeclarations.read(List.of(reference),
                    digest -> digest.equals(reference.digest()) ? Optional.of(text) : Optional.empty());

            assertEquals(new ReplanDeclarations.Read(new ReplanDeclarations(2, 10, 604800, reference.digest())),
                    reading, "the declarations of the bound text are in force");
        }

        @Test
        @DisplayName("are not read from a text that is not the one the digest names")
        void refusesForeignText() {
            var reference = ReplanFixtures.bound(ReplanFixtures.unitText());

            var refused = assertInstanceOf(ReplanDeclarations.Refused.class, ReplanDeclarations
                            .read(List.of(reference), _ -> Optional.of(unit("replan_budget", 5))),
                    "an edited text under the bound digest is refused");

            assertAll(
                    () -> assertEquals(ReplanDeclarations.UNIT_NOT_BOUND, refused.code(),
                            "the refusal says the unit is not bound"),
                    () -> assertEquals("replan", refused.unit(), "the refusal names the unit"));
        }

        @Test
        @DisplayName("are refused for an instance that binds no unit replan")
        void refusesUnboundInstance() {
            var refused = assertInstanceOf(ReplanDeclarations.Refused.class,
                    ReplanDeclarations.read(List.of(), _ -> Optional.empty()), "an unbound unit is refused");

            assertEquals(ReplanDeclarations.UNIT_NOT_BOUND, refused.code(), "the refusal says so by its code");
        }

        @ParameterizedTest(name = "{0} = {1}")
        @CsvSource({"replan_budget, 6", "conflict_min_files, 51", "prerequisite_wait_seconds, 3599",
                "prerequisite_wait_seconds, 604801"})
        @DisplayName("beyond a compiled bound are refused with the unit and the declaration named")
        void refusedBeyondBound(String declaration, int value) {
            var text = unit(declaration, value);
            var reference = ReplanFixtures.bound(text);

            var refused = assertInstanceOf(ReplanDeclarations.Refused.class,
                    ReplanDeclarations.read(List.of(reference), _ -> Optional.of(text)),
                    "a declaration beyond its bound is refused");

            assertAll(
                    () -> assertEquals(DeclarationBounds.DECLARATION_INVALID, refused.code(),
                            "the refusal carries the declaration code"),
                    () -> assertEquals("replan", refused.unit(), "the refusal names the unit"),
                    () -> assertEquals(reference.digest(), refused.digest(), "the refusal names the bound digest"),
                    () -> assertTrue(refused.detail().getFirst().contains(declaration),
                            "the refusal names the declaration"));
        }
    }

    @Nested
    @DisplayName("replan.gather")
    class Gather {

        @Test
        @DisplayName("offers the task with the trigger, the infeasible tasks and their transitive dependents")
        void offersTaskWithFacts() {
            var trigger = plan.pendingInfeasible("TASK-001");
            var tasks = List.of(
                    ReplanFixtures.task("TASK-001", "D1", List.of()).infeasible(PlanTaskRecord.Disposition.builder()
                            .by(PlanTaskRecord.DispositionBy.WORKER).reason("no such interface")
                            .evidence("pm://plan/plan-replan/evidence/E-1").recordedAt(AT).build()),
                    ReplanFixtures.task("TASK-002", "D2", List.of("TASK-001")),
                    ReplanFixtures.task("TASK-003", "D3", List.of("TASK-002")),
                    ReplanFixtures.task("TASK-004", "D3", List.of()));
            var lines = expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            var review = assertInstanceOf(ReplanUnit.Review.class,
                    gather(input(ReplanFixtures.declarations()).tasks(tasks).build()), "the task is offered here");

            var line = (Decided) lines.getValue().getFirst();
            assertAll(
                    () -> assertEquals(trigger, review.facts().trigger(), "the facts carry the trigger"),
                    () -> assertEquals(List.of(new ReplanUnit.InfeasibleTask("TASK-001", "D1", "no such interface",
                                    "pm://plan/plan-replan/evidence/E-1", List.of("TASK-002", "TASK-003"))),
                            review.facts().infeasible(), "the facts carry the task and its dependents"),
                    () -> assertFalse(review.facts().offeredActions().contains(Action.REBASE_AND_REVERIFY_ONLY),
                            "a rebase is not offered for infeasible"),
                    () -> assertEquals(5, review.facts().offeredActions().size(), "five actions are offered"),
                    () -> assertEquals(2, review.facts().replansLeft(), "two tasks are left of the budget of three"),
                    () -> assertEquals("replan.budget", line.decisionPoint(), "the budget decision is logged"),
                    () -> assertEquals("task", line.choice(), "the budget decision chose the task"),
                    () -> assertEquals(BigDecimal.ZERO, line.measurements().getFirst().value(),
                            "no re-planning was used before"),
                    () -> assertEquals(new BigDecimal(3), line.measurements().getFirst().threshold(),
                            "the declared budget is the threshold"));
            verify(ReplanFixtures.mocks(ports));
        }

        @Test
        @DisplayName("offers all six actions for a merge conflict")
        void offersRebaseForMergeConflict() {
            plan.pending(Kind.MERGE_CONFLICT);
            expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            var review = assertInstanceOf(ReplanUnit.Review.class,
                    gather(input(ReplanFixtures.declarations()).build()), "the task is offered here");

            assertEquals(List.of(Action.REINTEGRATE_IN_PLAN, Action.SPLIT_CHANGE, Action.DEFER_TO_FOLLOW_UP_PLAN,
                            Action.WAIT_FOR_PREREQUISITE, Action.REBASE_AND_REVERIFY_ONLY, Action.HAND_BACK),
                    review.facts().offeredActions(), "every action is offered in the specified order");
        }

        @Test
        @DisplayName("takes the fallback budget_spent once the charged re-plannings reach replan_budget")
        void spentBudgetTakesFallback() {
            var declarations = ReplanFixtures.declarations(unit("replan_budget", 1));
            plan.update(status -> status.withReplans(List.of(CoreGenerators.replanRecords().next(DecidedBy.TASK))));
            var trigger = plan.pending(Kind.MERGE_CONFLICT);
            var lines = expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            var gathered = gather(input(declarations).build());

            var line = (Decided) lines.getValue().getFirst();
            assertAll(
                    () -> assertEquals(new ReplanUnit.Fallback(trigger, FallbackReason.BUDGET_SPENT), gathered,
                            "the spent budget takes the fallback"),
                    () -> assertEquals("fallback", line.choice(), "the budget decision chose the fallback"),
                    () -> assertEquals("budget_spent", line.reason(), "the decision names its reason"),
                    () -> assertEquals(BigDecimal.ONE, line.measurements().getFirst().value(),
                            "one charged re-planning is measured"));
        }

        @Test
        @DisplayName("gather and the fallback chained in one transaction hand their lines to the port in their order")
        void fallbackChainedInOneTransaction() {
            var declarations = ReplanFixtures.declarations(unit("replan_budget", 0));
            plan.pending(Kind.MERGE_CONFLICT);
            Capture<List<Line>> lines = newCapture(CaptureType.ALL);
            ports.decisionLog().append(anyObject(ScopeTransaction.class), capture(lines));
            expectLastCall().times(2);
            replay(ReplanFixtures.mocks(ports));

            plan.committed(transaction -> {
                ReplanUnit.gather(plan.scope(), transaction, input(declarations).build(), ports.decisionLog());
                return ReplanUnit.conservative(plan.scope(), transaction, ConservativeInput.builder()
                        .reason(FallbackReason.BUDGET_SPENT).phase(EXECUTE).committedWork(true).at(AT).build(), ports);
            });

            assertEquals(List.of("replan.budget", "replan.conservative"),
                    lines.getValues().stream().map(call -> ((Decided) call.getFirst()).decisionPoint()).toList(),
                    "the budget line precedes the fallback's");
            verify(ReplanFixtures.mocks(ports));
        }

        @Test
        @DisplayName("an operator's revision and a fallback without a task are not charged to the budget")
        void unchargedRecordsLeaveBudget() {
            var declarations = ReplanFixtures.declarations(unit("replan_budget", 1));
            plan.update(status -> status.withReplans(List.of(
                    CoreGenerators.replanRecords().next(DecidedBy.OPERATOR).toBuilder().replanId("RP-1").build(),
                    CoreGenerators.replanRecords().next(DecidedBy.FALLBACK).toBuilder().replanId("RP-2").build())));
            plan.pending(Kind.MERGE_CONFLICT);
            expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            assertInstanceOf(ReplanUnit.Review.class, gather(input(declarations).build()),
                    "uncharged records leave the budget of one");
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(Kind.class)
        @DisplayName("a budget of 0 sends every trigger to its fallback")
        void zeroBudgetSendsEveryTriggerToFallback(Kind kind) {
            var trigger = plan.pending(kind);
            expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            var gathered = gather(input(ReplanFixtures.declarations(unit("replan_budget", 0))).build());

            assertEquals(new ReplanUnit.Fallback(trigger, FallbackReason.BUDGET_SPENT), gathered,
                    "a budget of 0 offers no task");
        }

        @Test
        @DisplayName("takes the fallback without a reason for a ceiling a record already judged")
        void judgedCeilingTakesFallback() {
            var trigger = plan.pending(Kind.CEILING);
            plan.update(status -> status.withReplans(List.of(CoreGenerators.replanRecords().next(DecidedBy.FALLBACK)
                    .toBuilder().trigger(trigger).queueTaskId(null).build())));
            expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            assertEquals(new ReplanUnit.Fallback(trigger, null), gather(input(ReplanFixtures.declarations()).build()),
                    "the judged ceiling is not judged by a task again");
        }
    }

    @Nested
    @DisplayName("replan.conservative")
    class Conservative {

        @ParameterizedTest(name = "{0} committed={1} -> {2}")
        @CsvSource({"INFEASIBLE, true, handed_back, infeasible", "INFEASIBLE, false, returned, infeasible",
                "CEILING, true, handed_back, exhausted", "CEILING, false, returned, exhausted"})
        @DisplayName("hands the plan back with the trigger's gap, handed_back after committed work, else returned")
        void handsBack(Kind kind, boolean committedWork, String planOutcome, String cause) {
            var trigger = plan.pending(kind);
            var gap = expectGap();
            var lines = expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            var conserved = conservative(ConservativeInput.builder().reason(FallbackReason.BUDGET_SPENT)
                    .phase(EXECUTE).committedWork(committedWork).at(AT).build());

            var stored = plan.status().replan("RP-1").orElseThrow();
            var line = (Decided) lines.getValue().getFirst();
            assertAll(
                    () -> assertEquals(Action.HAND_BACK, conserved.outcome(), "the fallback hands the plan back"),
                    () -> assertEquals(Optional.of(planOutcome), conserved.planEnd(), "the plan ends as specified"),
                    () -> assertEquals(DecidedBy.FALLBACK, stored.decidedBy(), "the record names the fallback"),
                    () -> assertEquals(FallbackReason.BUDGET_SPENT, stored.fallbackReason(),
                            "the record names the reason"),
                    () -> assertEquals(Optional.of(trigger), stored.judgedTrigger(), "the trigger is judged"),
                    () -> assertFalse(stored.charged(), "a fallback without a task is not charged"),
                    () -> assertEquals(cause, gap.getValue().cause(), "the gap carries the trigger's cause"),
                    () -> assertEquals("RP-1", gap.getValue().replanId(), "the gap names the re-planning"),
                    () -> assertEquals("replan.conservative", line.decisionPoint(),
                            "the fallback is logged at its decision point"),
                    () -> assertEquals("hand_back", line.choice(), "the logged choice is the action"),
                    () -> assertEquals("budget_spent", line.reason(), "the logged reason is the fallback's"));
            verify(ReplanFixtures.mocks(ports));
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({"INFEASIBLE, INFEASIBLE", "CEILING, EXHAUSTED"})
        @DisplayName("stores the gap with the re-planning record of the same transaction")
        void storesTheGap(Kind kind, GapRecord.Cause cause) {
            plan.pending(kind);
            ports = ReplanFixtures.portsWritingGaps();

            conservative(ConservativeInput.builder().reason(FallbackReason.BUDGET_SPENT).phase(EXECUTE)
                    .committedWork(true).at(AT).build());

            var gap = plan.status().gaps().getFirst();
            assertAll(
                    () -> assertEquals(1, plan.status().gaps().size(), "one gap is stored for the fallback"),
                    () -> assertEquals(cause, gap.cause(), "the stored gap carries the cause"),
                    () -> assertEquals("RP-1", gap.replanId(), "the stored gap names the re-planning"),
                    () -> assertEquals("replan.conservative", gap.stateId(), "the stored gap names its state"),
                    () -> assertEquals(AT, gap.recordedAt(), "the stored gap carries its instant"),
                    () -> assertTrue(plan.status().replan("RP-1").isPresent(), "the record is stored with the gap"));
        }

        @Test
        @DisplayName("stores the spent policy and why the task ended with the gap")
        void storesPolicyAndTaskReason() {
            plan.update(status -> status.withReplanPending(ReplanTrigger.builder().kind(Kind.CEILING)
                    .evidenceKey("ci-failure:initial").checkpoint("finalize.remediate-ci").phase(FINALIZE)
                    .raisedAt(AT).build()));
            ports = ReplanFixtures.portsWritingGaps();
            var queueTaskId = CoreGenerators.replanRecords().next(DecidedBy.TASK).queueTaskId();

            conservative(ConservativeInput.builder().reason(FallbackReason.ROLE_UNQUALIFIED).queueTaskId(queueTaskId)
                    .phase(FINALIZE).committedWork(true).at(AT).build());

            var gap = plan.status().gaps().getFirst();
            assertAll(
                    () -> assertEquals("ci-failure", gap.policy(), "the stored gap names the spent policy"),
                    () -> assertEquals(queueTaskId, gap.queueTaskId(), "the stored gap names the task"),
                    () -> assertEquals(GapRecord.TaskReason.ROLE_UNQUALIFIED, gap.taskReason(),
                            "the stored gap names why the task ended"));
        }

        @Test
        @DisplayName("refuses a gap whose cause or task reason lies outside its closed set")
        void refusesAnUnknownValue() {
            var known = ReplanPorts.Gap.builder().cause(ReplanPorts.Gap.INFEASIBLE).phase(EXECUTE)
                    .stateId("replan.conservative").replanId("RP-1").recordedAt(AT);
            var reason = known.taskReason("unknown_reason").build();
            var cause = known.taskReason(null).cause("unknown_cause").build();
            var transaction = plan.open(AT);
            var port = new StatusGapPort();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> port.write(transaction, reason),
                            "an unknown task reason is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> port.write(transaction, cause),
                            "an unknown cause is refused"));
        }

        @Test
        @DisplayName("a stop before the commit leaves neither the gap nor the re-planning record")
        void stopLeavesNoGap() {
            plan.pending(Kind.INFEASIBLE);
            var before = plan.status();
            var transaction = plan.open(AT);

            ReplanUnit.conservative(plan.scope(), transaction, ConservativeInput.builder()
                            .reason(FallbackReason.BUDGET_SPENT).phase(EXECUTE).committedWork(true).at(AT).build(),
                    ReplanFixtures.portsWritingGaps());

            assertAll(
                    () -> assertEquals(before, plan.status(), "the stored status is unchanged"),
                    () -> assertTrue(plan.status().gaps().isEmpty(), "no gap is stored without the commit"));
        }

        @Test
        @DisplayName("names the spent policy in the gap of a ceiling")
        void ceilingGapNamesPolicy() {
            plan.update(status -> status.withReplanPending(ReplanTrigger.builder().kind(Kind.CEILING)
                    .evidenceKey("ci-failure:initial").checkpoint("finalize.remediate-ci").phase(FINALIZE)
                    .raisedAt(AT).build()));
            var gap = expectGap();
            expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            conservative(ConservativeInput.builder().reason(FallbackReason.BUDGET_SPENT).phase(FINALIZE)
                    .committedWork(true).at(AT).build());

            assertEquals("ci-failure", gap.getValue().policy(), "the gap names the spent policy");
        }

        @Test
        @DisplayName("lets the plan continue for a merge conflict, with no gap")
        void continuesForMergeConflict() {
            plan.pending(Kind.MERGE_CONFLICT);
            var lines = expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            var conserved = conservative(ConservativeInput.builder().reason(FallbackReason.NO_OUTLINE)
                    .phase(FINALIZE).committedWork(true).at(AT).build());

            assertAll(
                    () -> assertEquals(Action.CONTINUE, conserved.outcome(), "the plan continues its work"),
                    () -> assertTrue(conserved.planEnd().isEmpty(), "the plan does not end"),
                    () -> assertEquals("continue", ((Decided) lines.getValue().getFirst()).choice(),
                            "the logged choice is continue"));
            verify(ReplanFixtures.mocks(ports));
        }

        @Test
        @DisplayName("records an unqualified replan role with its task: the reason, the charge and the gap's reason")
        void unqualifiedRole() {
            plan.pending(Kind.INFEASIBLE);
            var gap = expectGap();
            expectDecisions();
            replay(ReplanFixtures.mocks(ports));
            var queueTaskId = CoreGenerators.replanRecords().next(DecidedBy.TASK).queueTaskId();

            var conserved = conservative(ConservativeInput.builder().reason(FallbackReason.ROLE_UNQUALIFIED)
                    .queueTaskId(queueTaskId).phase(EXECUTE).committedWork(false).at(AT).build());

            assertAll(
                    () -> assertEquals(FallbackReason.ROLE_UNQUALIFIED, conserved.replan().fallbackReason(),
                            "the record names the role reason"),
                    () -> assertTrue(conserved.replan().charged(), "a task that ran is charged to the budget"),
                    () -> assertEquals("role_unqualified", gap.getValue().taskReason(),
                            "the gap names why the task ended"),
                    () -> assertEquals(queueTaskId, gap.getValue().queueTaskId(), "the gap names the task"),
                    () -> assertEquals(Optional.of("returned"), conserved.planEnd(),
                            "without committed work the plan is returned"));
        }

        @Test
        @DisplayName("judges the evidence: the same situation raises no trigger again")
        void judgesEvidence() {
            var trigger = plan.pending(Kind.MERGE_CONFLICT);
            expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            conservative(ConservativeInput.builder().reason(FallbackReason.BUDGET_SPENT).phase(FINALIZE)
                    .committedWork(true).at(AT).build());

            assertTrue(plan.status().replanJudged(trigger.kind(), trigger.evidenceKey()),
                    "the fallback's record judges the key");
        }
    }

    @Nested
    @DisplayName("budget renewal")
    class Renewal {

        private void spend() {
            plan.update(status -> LoopBackBudget.policyFix(LoopBackBudget.policyRetry(status, "ci-failure", 3)
                            instanceof LoopBackBudget.Charge.Granted granted ? granted.status() : status, "build-failure", 2,
                    LoopBackBudget.FixAttempt.FIXED) instanceof LoopBackBudget.Charge.Granted fixed ? fixed.status()
                    : status);
        }

        @Test
        @DisplayName("a reentered re-planning of the task renews every policy once, from its counters now")
        void renewsEveryPolicyOnce() {
            spend();
            plan.pending(Kind.CEILING);
            var replan = open(DecidedBy.TASK);

            plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction, replan.replanId(),
                    Exit.REENTERED));

            var counters = plan.status().policyCounters();
            var renewedAgain = LoopBackBudget.renewAll(plan.status(), replan.replanId());
            assertAll(
                    () -> assertEquals(new WorkflowStatus.Renewal(1, 0, replan.replanId()),
                            counters.get("ci-failure").renewedFrom(), "the retry policy is renewed from its counter"),
                    () -> assertEquals(new WorkflowStatus.Renewal(0, 1, replan.replanId()),
                            counters.get("build-failure").renewedFrom(), "the fix policy is renewed from its counter"),
                    () -> assertEquals(1, counters.get("ci-failure").retryUsed(), "the counter continues on"),
                    () -> assertEquals(plan.status(), renewedAgain, "the same re-planning renews nothing twice"));
        }

        @Test
        @DisplayName("a renewed policy is charged against its ceiling from the renewal on; unrenewed it stays spent")
        void renewalGrantsTheBudgetAgain() {
            spend();
            var spent = plan.status();
            plan.pending(Kind.CEILING);
            var replan = open(DecidedBy.TASK);

            plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction, replan.replanId(),
                    Exit.REENTERED));

            var renewed = plan.status();
            var retried = LoopBackBudget.policyRetry(renewed, "ci-failure", 1);
            var fixed = LoopBackBudget.policyFix(renewed, "build-failure", 1, LoopBackBudget.FixAttempt.FIXED);
            var looped = LoopBackBudget.policyLoopBack(renewed, "build-failure", 1);
            assertAll(
                    () -> assertInstanceOf(LoopBackBudget.Charge.Exhausted.class,
                            LoopBackBudget.policyRetry(spent, "ci-failure", 1), "unrenewed, the retry stays spent"),
                    () -> assertInstanceOf(LoopBackBudget.Charge.Exhausted.class,
                            LoopBackBudget.policyLoopBack(spent, "build-failure", 1),
                            "unrenewed, the fix budget stays spent"),
                    () -> assertInstanceOf(LoopBackBudget.Charge.Exhausted.class,
                            LoopBackBudget.policyRetry(((LoopBackBudget.Charge.Granted) retried).status(),
                                    "ci-failure", 1), "the renewed retry budget is spent again after one"),
                    () -> assertInstanceOf(LoopBackBudget.Charge.Granted.class, fixed,
                            "the renewed fix budget grants a fix"),
                    () -> assertInstanceOf(LoopBackBudget.Charge.Granted.class, looped,
                            "the renewed fix budget grants a loop-back"));
        }

        @ParameterizedTest(name = "{0} by {1}")
        @CsvSource({"DONE, TASK", "HAND_BACK, TASK", "REENTERED, FALLBACK"})
        @DisplayName("no other exit and no other decider renews a budget")
        void renewsOnlyOnTaskReentry(Exit exit, DecidedBy decidedBy) {
            spend();
            plan.pending(Kind.CEILING);
            var replan = open(decidedBy);

            plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction, replan.replanId(), exit));

            assertNull(plan.status().policyCounters().get("ci-failure").renewedFrom(),
                    "the policy keeps its ceiling unrenewed");
        }

        @Test
        @DisplayName("the renewals are bounded by replan_budget: after the last task no trigger reaches a task")
        void boundedByBudget() {
            spend();
            var declarations = ReplanFixtures.declarations(unit("replan_budget", 1));
            plan.pending(Kind.CEILING);
            var replan = open(DecidedBy.TASK);
            plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction, replan.replanId(),
                    Exit.REENTERED));
            plan.pending(Kind.MERGE_CONFLICT);
            expectDecisions();
            replay(ReplanFixtures.mocks(ports));

            var gathered = gather(input(declarations).build());

            assertInstanceOf(ReplanUnit.Fallback.class, gathered, "a spent budget allows no further renewal");
        }
    }
}
