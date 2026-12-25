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
import static de.planmarshall.workflow.engine.ReplanFixtures.PLAN;
import static de.planmarshall.workflow.engine.ReplanFixtures.PROJECT;
import static de.planmarshall.workflow.engine.ReplanFixtures.changed;
import static de.planmarshall.workflow.engine.ReplanFixtures.judgment;
import static de.planmarshall.workflow.engine.ReplanFixtures.kept;
import static de.planmarshall.workflow.engine.ReplanFixtures.mocks;
import static de.planmarshall.workflow.engine.ReplanFixtures.newTask;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;


import org.easymock.Capture;
import org.easymock.CaptureType;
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
import de.planmarshall.core.spi.validation.OutlineValidator;
import de.planmarshall.core.store.AmendmentAppender;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.FollowUpRecord;
import de.planmarshall.core.store.GapRecord;
import de.planmarshall.core.store.IntentAcceptance;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineStore.DeliveryStatus;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanRecord.Action;
import de.planmarshall.core.store.ReplanRecord.Change;
import de.planmarshall.core.store.ReplanRecord.DecidedBy;
import de.planmarshall.core.store.ReplanRecord.DeliverableChange;
import de.planmarshall.core.store.ReplanRecord.Prerequisite.WaitOutcome;
import de.planmarshall.core.store.ReplanRecord.Reentry;
import de.planmarshall.core.store.ReplanTrigger.Kind;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.engine.DecisionLogPort.Corrected;
import de.planmarshall.workflow.engine.DecisionLogPort.Decided;
import de.planmarshall.workflow.engine.DecisionLogPort.Line;
import de.planmarshall.workflow.engine.DeclaredFootprintPort.Refusal;
import de.planmarshall.workflow.engine.PrerequisiteCycle.RunningPlan;
import de.planmarshall.workflow.engine.ReplanActions.Defer;
import de.planmarshall.workflow.engine.ReplanActions.FollowUpPlan;
import de.planmarshall.workflow.engine.ReplanActions.HandBack;
import de.planmarshall.workflow.engine.ReplanActions.Judgment;
import de.planmarshall.workflow.engine.ReplanActions.Rebase;
import de.planmarshall.workflow.engine.ReplanActions.Reintegrate;
import de.planmarshall.workflow.engine.ReplanActions.RevisedDeliverable;
import de.planmarshall.workflow.engine.ReplanActions.Revision;
import de.planmarshall.workflow.engine.ReplanActions.Split;
import de.planmarshall.workflow.engine.ReplanActions.Submit;
import de.planmarshall.workflow.engine.ReplanActions.Wait;
import de.planmarshall.workflow.engine.ReplanApply.Accepted;
import de.planmarshall.workflow.engine.ReplanApply.ApplyInput;
import de.planmarshall.workflow.engine.ReplanApply.Refused;
import de.planmarshall.workflow.engine.ReplanApply.Revised;
import de.planmarshall.workflow.engine.ReplanApply.SubmitInput;
import de.planmarshall.workflow.engine.ReplanPorts.Gap;
import de.planmarshall.workflow.envelope.EnvelopeReturn;
import de.planmarshall.workflow.envelope.EnvelopeReturn.EnvelopeEnd;

/**
 * Taking an action of a re-planning and applying its revision (PM-WF-17, PM-WF-7): the submit with its guards and the
 * prerequisite cycle, the apply as one transaction with every write it owes and none for a refusal, the revision the
 * operator accepted in a chat, and the wait for a prerequisite with its persisted deadline. The state ids, outcomes,
 * causes, reasons and the report kind are the contract of the specification.
 */
@EnableGeneratorController
@DisplayName("ReplanApply")
class ReplanApplyTest {

    @TempDir
    Path base;

    private ReplanFixtures plan;

    private ReplanPorts ports;

    private final Capture<OutlineRecord> footprintOutline = newCapture();

    private OutlineRecord outline;

    private String queueTaskId;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        ports = ReplanFixtures.strictPorts();
        outline = plan.outlineStore().current().outlineRecord();
        queueTaskId = CoreGenerators.replanRecords().next(DecidedBy.TASK).queueTaskId();
    }

    private List<RevisedDeliverable> allKeptBut(RevisedDeliverable... changed) {
        var revised = new ArrayList<RevisedDeliverable>();
        for (var deliverable : outline.deliverables()) {
            revised.add(Arrays.stream(changed)
                    .filter(candidate -> candidate.number() == deliverable.number()).findFirst()
                    .orElseGet(() -> kept(outline, deliverable.number())));
        }
        return revised;
    }

    private IntentRecord intentWithout(String criterion) {
        return ReplanFixtures.intent(plan.intentStore().current().intentRecord().criteria().stream()
                .filter(candidate -> !candidate.id().equals(criterion)).toList());
    }

    private Submit amendWithTask(String... corrects) {
        return new Reintegrate(judgment(corrects), new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)),
                List.of(newTask("fix", 3, "TASK-003")), null), Reentry.EXECUTE);
    }

    private Submit deferThird() {
        return new Defer(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.DEFERRED)), List.of(),
                intentWithout("AC-3")), List.of(new FollowUpPlan("The third deliverable", "What the plan defers")));
    }

    private SubmitInput.SubmitInputBuilder submitInput(Submit submit) {
        return SubmitInput.builder().planId(PLAN).phase(EXECUTE).queueTaskId(queueTaskId)
                .guards(submit.revised().isPresent() ? plan.guards(submit) : null).submit(submit)
                .knownDecisions(Set.of("D-0001", "D-0002")).runningPlans(List.of())
                .declarations(ReplanFixtures.declarations()).committedWork(true).at(AT)
                .intentContext(plan.context());
    }

    private ReplanApply.Taken submit(SubmitInput input, ReplanPorts submitPorts) {
        return plan.committed(transaction -> ReplanApply.submit(plan.scope(), transaction, input, submitPorts));
    }

    /** Raises a trigger and lets the task's submit be accepted, as the unit does before {@code replan.apply}. */
    private ReplanRecord submitted(Submit submit) {
        plan.pending(Kind.MERGE_CONFLICT);
        return assertInstanceOf(Accepted.class, submit(submitInput(submit).build(), ReplanFixtures.nicePorts()),
                "the submit is accepted").replan();
    }

    private ApplyInput.ApplyInputBuilder applyInput(Submit submit, String replanId) {
        return ApplyInput.builder().projectId(PROJECT).planId(PLAN).phase(EXECUTE).guards(plan.guards(submit))
                .replanId(replanId).taskId("TASK-001").intentContext(plan.context());
    }

    private ReplanApply.Applied apply(ApplyInput input) {
        return plan.committed(transaction -> ReplanApply.apply(plan.scope(), transaction, input, ports));
    }

    private Capture<List<Line>> expectDecisions() {
        Capture<List<Line>> lines = newCapture();
        ports.decisionLog().append(anyObject(ScopeTransaction.class), capture(lines));
        return lines;
    }

    private Capture<Gap> expectGaps() {
        Capture<Gap> gaps = newCapture(CaptureType.ALL);
        ports.gaps().write(anyObject(ScopeTransaction.class), capture(gaps));
        expectLastCall().atLeastOnce();
        return gaps;
    }

    /** What every applied revision owes its ports besides the decision log and the gaps. */
    private Capture<AmendmentAppender.Draft> expectApplied(String replanId) {
        expect(ports.declaredFootprint().check(anyObject())).andReturn(Optional.empty());
        expect(ports.declaredFootprint().rederive(anyObject(ScopeTransaction.class), capture(footprintOutline)))
                .andReturn(Optional.empty());
        expect(ports.instanceVersions().compose(anyObject(ScopeTransaction.class), eq(replanId))).andReturn(2);
        Capture<AmendmentAppender.Draft> draft = newCapture();
        expect(ports.amendments().append(anyObject(ScopeTransaction.class), capture(draft))).andReturn(null);
        expect(ports.reports().report(eq(ReportKind.PLAN_REVISED), eq(ReportFrom.plan(PROJECT, PLAN)),
                eq(Map.of("plan_id", PLAN)), anyObject(), anyObject())).andReturn(null);
        return draft;
    }

    @Nested
    @DisplayName("submit")
    class SubmitLink {

        @Test
        @DisplayName("an accepted revision appends the task's record and the replan.review decision")
        void acceptsRevision() {
            var trigger = plan.pending(Kind.MERGE_CONFLICT);
            expect(ports.declaredFootprint().check(anyObject())).andReturn(Optional.empty());
            var lines = expectDecisions();
            replay(mocks(ports));
            var submit = amendWithTask();

            var accepted = assertInstanceOf(Accepted.class, submit(submitInput(submit).build(), ports),
                    "the submit is accepted");

            var stored = plan.status().replan("RP-1").orElseThrow();
            var line = (Decided) lines.getValue().getFirst();
            assertAll(
                    () -> assertEquals("replan.apply", accepted.next(), "a revision continues at replan.apply"),
                    () -> assertEquals(stored, accepted.replan(), "the returned record is the stored one"),
                    () -> assertEquals(DecidedBy.TASK, stored.decidedBy(), "the task decided the action"),
                    () -> assertEquals(queueTaskId, stored.queueTaskId(), "the record names the task"),
                    () -> assertEquals(Action.REINTEGRATE_IN_PLAN, stored.action(), "the record names the action"),
                    () -> assertEquals(Reentry.EXECUTE, stored.reentry(), "the record names the re-entry"),
                    () -> assertEquals(Optional.of(trigger), stored.judgedTrigger(), "the trigger is judged"),
                    () -> assertEquals(submit.judgment().rationale(), stored.rationale(),
                            "the record carries the rationale"),
                    () -> assertEquals(1, lines.getValue().size(), "a revision appends its corrections at apply"),
                    () -> assertEquals("replan.review", line.decisionPoint(), "the decision is the review's"),
                    () -> assertEquals("reintegrate_in_plan", line.choice(), "the choice is the action"),
                    () -> assertEquals(submit.judgment().confidence(), line.confidence(),
                            "the decision carries the confidence"),
                    () -> assertEquals(DeciderKind.ROLE, line.decider().kind(), "the role decided the review"),
                    () -> assertEquals("D-0001", line.toRecord("D-0001").decisionId(),
                            "the line is a valid record of the log"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a refused revision writes nothing and the task continues")
        void refusedRevisionWritesNothing() {
            plan.pending(Kind.MERGE_CONFLICT);
            replay(mocks(ports));
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)),
                    List.of(newTask("fix", 2)), null), Reentry.EXECUTE);

            var refused = assertInstanceOf(Refused.class, submit(submitInput(submit).build(), ports),
                    "the submit is refused");

            assertAll(
                    () -> assertEquals(RevisionGuards.INVALID_LINK_ARGS, refused.code(),
                            "the refusal is invalid_link_args"),
                    () -> assertEquals(RevisionGuards.NEW_TASK_DELIVERABLE, refused.check(),
                            "the refusal names the check"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is appended"),
                    () -> assertTrue(plan.status().pendingReplan().isPresent(), "the trigger stays pending"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("an action without a revision appends its replanned corrections with the review decision")
        void correctionsOfActionWithoutRevision() {
            plan.pending(Kind.MERGE_CONFLICT);
            var lines = expectDecisions();
            replay(mocks(ports));

            var accepted = assertInstanceOf(Accepted.class,
                    submit(submitInput(new Rebase(judgment("D-0001", "D-0002"))).build(), ports),
                    "the submit is accepted");

            assertAll(
                    () -> assertEquals("replan.integrate-base", accepted.next(), "a rebase integrates the base"),
                    () -> assertEquals(3, lines.getValue().size(), "one call carries the decision and corrections"),
                    () -> assertEquals(new Corrected("D-0001", "RP-1",
                                    ((Corrected) lines.getValue().get(1)).decider(), AT), lines.getValue().get(1),
                            "the first correction names its decision"),
                    () -> assertEquals("replanned", ((Corrected) lines.getValue().get(2)).toRecord().cause()
                            .wireName(), "the correction's cause is replanned"),
                    () -> assertEquals("RP-1", ((Corrected) lines.getValue().get(2)).toRecord().ref(),
                            "the correction refers to the re-planning"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a correction of a decision the log does not hold is refused as invalid_link_args")
        void unknownCorrectionRefused() {
            plan.pending(Kind.MERGE_CONFLICT);
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class,
                    submit(submitInput(new Rebase(judgment("D-0077"))).build(), ports), "the submit is refused");

            assertAll(
                    () -> assertEquals(RevisionGuards.INVALID_LINK_ARGS, refused.code(),
                            "the refusal is invalid_link_args"),
                    () -> assertEquals(RevisionGuards.CORRECTS_UNKNOWN, refused.check(),
                            "the refusal names the check"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("rebase_and_reverify_only is refused for the trigger infeasible")
        void rebaseRefusedForInfeasible() {
            plan.pending(Kind.INFEASIBLE);
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class,
                    submit(submitInput(new Rebase(judgment())).build(), ports), "the submit is refused");

            assertEquals(RevisionGuards.ACTION_SHAPE, refused.check(), "the action is not offered");
        }

        @ParameterizedTest(name = "committed={0} -> {1}")
        @CsvSource({"true, handed_back", "false, returned"})
        @DisplayName("hand_back records the gap decided and ends the plan by its committed work")
        void handBack(boolean committedWork, String planOutcome) {
            plan.pending(Kind.INFEASIBLE);
            expectDecisions();
            var gaps = expectGaps();
            replay(mocks(ports));

            var accepted = assertInstanceOf(Accepted.class,
                    submit(submitInput(new HandBack(judgment())).committedWork(committedWork).build(), ports),
                    "the submit is accepted");

            assertAll(
                    () -> assertEquals("replan.hand-back", accepted.next(), "the unit hands the plan back"),
                    () -> assertEquals(planOutcome, accepted.planOutcome(), "the plan ends as specified"),
                    () -> assertEquals("decided", gaps.getValue().cause(), "the gap's cause is decided"),
                    () -> assertEquals(queueTaskId, gaps.getValue().queueTaskId(), "the gap names the task"),
                    () -> assertEquals("RP-1", gaps.getValue().replanId(), "the gap names the re-planning"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("hand_back stores the gap decided beside the re-planning record")
        void handBackStoresTheGap() {
            plan.pending(Kind.INFEASIBLE);

            submit(submitInput(new HandBack(judgment())).build(), ReplanFixtures.portsWritingGaps());

            var gap = plan.status().gaps().getFirst();
            assertAll(
                    () -> assertEquals(1, plan.status().gaps().size(), "one gap is stored for the hand-back"),
                    () -> assertEquals(GapRecord.Cause.DECIDED, gap.cause(), "the stored cause is decided"),
                    () -> assertEquals(queueTaskId, gap.queueTaskId(), "the stored gap names the task"),
                    () -> assertTrue(plan.status().replan("RP-1").isPresent(), "the record is stored with the gap"));
        }

        @Test
        @DisplayName("the replan.review decision offers what the trigger offers: no rebase for infeasible")
        void reviewOptionsFollowTheTrigger() {
            plan.pending(Kind.INFEASIBLE);
            var lines = expectDecisions();
            expectGaps();
            replay(mocks(ports));

            submit(submitInput(new HandBack(judgment())).build(), ports);

            var options = ((Decided) lines.getValue().getFirst()).options();
            assertAll(
                    () -> assertEquals(5, options.size(), "five actions are offered for infeasible"),
                    () -> assertFalse(options.contains("rebase_and_reverify_only"),
                            "a rebase is not among the options"));
        }

        @Test
        @DisplayName("a submit without a pending trigger is a fault of the caller")
        void needsPendingTrigger() {
            var transaction = plan.open(AT);
            var scope = plan.scope();
            var input = submitInput(new HandBack(judgment())).build();

            assertThrows(IllegalStateException.class, () -> ReplanApply.submit(scope, transaction, input, ports),
                    "a submit needs the trigger it judges");
        }
    }

    @Nested
    @DisplayName("wait_for_prerequisite")
    class PrerequisiteWait {

        private final int pullRequest = Generators.integers(1, 9999).next();

        private Accepted waiting() {
            plan.pending(Kind.MERGE_CONFLICT);
            return assertInstanceOf(Accepted.class,
                    submit(submitInput(new Wait(judgment(), "pull_request:" + pullRequest, List.of()))
                            .openPullRequests(Set.of(pullRequest)).build(), ReplanFixtures.nicePorts()),
                    "the wait is accepted");
        }

        @Test
        @DisplayName("persists the start and the deadline of the wait and begins the wait row")
        void beginsWait() {
            plan.pending(Kind.MERGE_CONFLICT);
            expectDecisions();
            ports.waitRows().begin(anyObject(ScopeTransaction.class), eq("RP-1"), eq(AT));
            replay(mocks(ports));

            var accepted = assertInstanceOf(Accepted.class,
                    submit(submitInput(new Wait(judgment(), "pull_request:" + pullRequest, List.of()))
                            .openPullRequests(Set.of(pullRequest)).build(), ports),
                    "the wait is accepted");

            var prerequisite = plan.status().replan("RP-1").orElseThrow().prerequisite();
            assertAll(
                    () -> assertEquals("replan.await-prerequisite", accepted.next(), "the unit waits for it"),
                    () -> assertEquals(ReplanRecord.Prerequisite.Kind.PULL_REQUEST, prerequisite.kind(),
                            "the prerequisite is a pull request"),
                    () -> assertEquals(String.valueOf(pullRequest), prerequisite.ref(), "the reference is kept"),
                    () -> assertEquals(AT, prerequisite.waitStartedAt(), "the start is persisted"),
                    () -> assertEquals(AT.plusSeconds(604800), prerequisite.deadlineAt(),
                            "the deadline is the start plus the declared wait"),
                    () -> assertNull(prerequisite.outcome(), "the wait is still open"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("records the follow-up plans of a wait with the kind prerequisite and waits for the named one")
        void recordsPrerequisiteFollowUps() {
            plan.pending(Kind.MERGE_CONFLICT);
            var wait = new Wait(judgment(), "follow_up:2", List.of(
                    new FollowUpPlan("The first prerequisite", "What has to land first"),
                    new FollowUpPlan("The second prerequisite", "What this plan waits for")));

            var accepted = assertInstanceOf(Accepted.class,
                    submit(submitInput(wait).epicPlan(true).build(), ReplanFixtures.nicePorts()),
                    "the wait is accepted");

            var followUps = plan.status().followUps();
            assertAll(
                    () -> assertEquals(List.of("FU-1", "FU-2"), accepted.replan().followUpIds(),
                            "the record names both follow-ups"),
                    () -> assertEquals(List.of(FollowUpRecord.Kind.PREREQUISITE, FollowUpRecord.Kind.PREREQUISITE),
                            followUps.stream().map(FollowUpRecord::kind).toList(),
                            "both follow-ups are prerequisites"),
                    () -> assertEquals("The second prerequisite", followUps.get(1).title(),
                            "the follow-up keeps its title"),
                    () -> assertTrue(followUps.getFirst().deliverables().isEmpty(),
                            "a prerequisite moves no deliverable"),
                    () -> assertNull(followUps.getFirst().epicRow(),
                            "the epic row is staged by the epic, not here"),
                    () -> assertEquals(ReplanRecord.Prerequisite.Kind.FOLLOW_UP,
                            accepted.replan().prerequisite().kind(), "the plan waits for a follow-up"),
                    () -> assertEquals("FU-2", accepted.replan().prerequisite().ref(),
                            "the wait names the follow-up it waits for"));
        }

        @Test
        @DisplayName("the plan's own pull request is a cycle also when no list names it as open or running")
        void ownPullRequestIsACycleBeforeObservability() {
            plan.pending(Kind.MERGE_CONFLICT);
            replay(mocks(ports));
            // The prerequisite is the wire form pull_request:<number>.
            var wait = new Wait(judgment(), "pull_request:42", List.of());

            var refused = assertInstanceOf(Refused.class,
                    submit(submitInput(wait).pullRequest(42).build(), ports), "the wait on itself is refused");

            assertAll(
                    () -> assertEquals("rejected", refused.code(), "the refusal is rejected"),
                    () -> assertEquals("prerequisite_cycle", refused.check(), "the refusal names the cycle"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record and no wait is written"));
            verify(mocks(ports));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"plan:plan-unknown", "pull_request:4711", "pull_request:2147483648", "follow_up:1"})
        @DisplayName("a prerequisite the server cannot observe is refused: no running plan, no open pull request, "
                + "a follow-up of a plan without an epic")
        void unobservablePrerequisiteRefused(String prerequisite) {
            plan.pending(Kind.MERGE_CONFLICT);
            replay(mocks(ports));
            var followUps = List.of(new FollowUpPlan(Generators.letterStrings(5, 30).next(),
                    Generators.letterStrings(5, 60).next()));

            var refused = assertInstanceOf(Refused.class,
                    submit(submitInput(new Wait(judgment(), prerequisite, followUps)).build(), ports),
                    "the unobservable wait is refused");

            assertAll(
                    () -> assertEquals(RevisionGuards.INVALID_LINK_ARGS, refused.code(),
                            "the refusal is invalid_link_args"),
                    () -> assertEquals("prerequisite_unobservable", refused.check(),
                            "the refusal names the check"),
                    () -> assertTrue(refused.detail().contains(prerequisite), "the refusal names the prerequisite"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record and no wait is written"),
                    () -> assertTrue(plan.status().followUps().isEmpty(), "no follow-up is recorded"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a cycle of two plans is rejected with prerequisite_cycle and its plans, and writes nothing")
        void twoPlanCycleRejected() {
            plan.pending(Kind.MERGE_CONFLICT);
            replay(mocks(ports));
            var other = "plan-" + Generators.letterStrings(4, 8).next().toLowerCase(Locale.ROOT);

            var refused = assertInstanceOf(Refused.class,
                    submit(submitInput(new Wait(judgment(), "plan:" + other, List.of()))
                                    .runningPlans(List.of(new RunningPlan(other, null, List.of("plan:" + PLAN)))).build(),
                            ports),
                    "the wait is rejected");

            assertAll(
                    () -> assertEquals("rejected", refused.code(), "the link is rejected"),
                    () -> assertEquals("prerequisite_cycle", refused.check(), "the reason is the cycle"),
                    () -> assertEquals("%s -> %s -> %s".formatted(PLAN, other, PLAN), refused.detail(),
                            "the detail names the plans of the cycle"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record and no wait is written"),
                    () -> assertTrue(plan.status().pendingReplan().isPresent(), "the task continues its work"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a cycle through a third plan and through a running plan's pull request is rejected")
        void longerCyclesRejected() {
            plan.pending(Kind.MERGE_CONFLICT);
            replay(mocks(ports));
            // The plan ids are the fixture's; the detail asserted below is built from them.
            var running = List.of(new RunningPlan("plan-second", pullRequest, List.of("plan:plan-third")),
                    new RunningPlan("plan-third", null, List.of("plan:" + PLAN)));

            var byPlan = assertInstanceOf(Refused.class, submit(submitInput(
                    new Wait(judgment(), "plan:plan-second", List.of())).runningPlans(running).build(), ports),
                    "the three-plan cycle is rejected");
            var byPullRequest = assertInstanceOf(Refused.class, submit(submitInput(
                            new Wait(judgment(), "pull_request:" + pullRequest, List.of())).runningPlans(running).build(),
                    ports), "the pull-request cycle is rejected");

            assertAll(
                    () -> assertEquals("%s -> plan-second -> plan-third -> %s".formatted(PLAN, PLAN),
                            byPlan.detail(), "the three plans are named"),
                    () -> assertEquals(byPlan, byPullRequest, "the pull request counts as its plan"));
        }

        @Test
        @DisplayName("a chain without a cycle is accepted")
        void chainAccepted() {
            plan.pending(Kind.MERGE_CONFLICT);
            var running = List.of(new RunningPlan("plan-second", null, List.of("plan:plan-third")),
                    new RunningPlan("plan-third", null, List.of()));

            assertInstanceOf(Accepted.class, submit(submitInput(
                            new Wait(judgment(), "plan:plan-second", List.of())).runningPlans(running).build(),
                    ReplanFixtures.nicePorts()), "a chain that ends is accepted");
        }

        @Test
        @DisplayName("resumes on landed: the outcome is recorded, the wait row ended, the base integrated next")
        void resumesOnLanded() {
            waiting();
            var landedAt = AT.plusSeconds(Generators.integers(1, 3600).next());
            var lines = expectDecisions();
            ports.waitRows().end(anyObject(ScopeTransaction.class), eq("RP-1"), eq(AT), eq(landedAt),
                    eq(WaitOutcome.LANDED));
            replay(mocks(ports));

            var ended = plan.committed(landedAt, transaction -> ReplanApply.endWait(plan.scope(), transaction,
                    "RP-1", WaitOutcome.LANDED, EXECUTE, ReplanFixtures.declarations(), landedAt, ports));

            var line = (Decided) lines.getValue().getFirst();
            assertAll(
                    () -> assertEquals("replan.integrate-base", ended.next(), "the plan resumes at the base"),
                    () -> assertEquals(WaitOutcome.LANDED, plan.status().replan("RP-1").orElseThrow()
                            .prerequisite().outcome(), "the outcome is recorded"),
                    () -> assertEquals("replan.prerequisite", line.decisionPoint(),
                            "the decision is the prerequisite's"),
                    () -> assertEquals("landed", line.choice(), "the choice is the outcome"),
                    () -> assertEquals(new BigDecimal(604800), line.measurements().getFirst().threshold(),
                            "the declared wait is the threshold"),
                    () -> assertEquals("D-0001", line.toRecord("D-0001").decisionId(),
                            "the line is a valid record of the log"));
            verify(mocks(ports));
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"CLOSED, 60", "EXPIRED, 604800"})
        @DisplayName("hands back with the gap exhausted / prerequisite_wait when the wait does not end landed")
        void handsBackOtherwise(WaitOutcome outcome, long seconds) {
            waiting();
            var endedAt = AT.plusSeconds(seconds);
            expectDecisions();
            ports.waitRows().end(anyObject(ScopeTransaction.class), eq("RP-1"), eq(AT), eq(endedAt), eq(outcome));
            var gaps = expectGaps();
            replay(mocks(ports));

            var ended = plan.committed(endedAt, transaction -> ReplanApply.endWait(plan.scope(), transaction,
                    "RP-1", outcome, EXECUTE, ReplanFixtures.declarations(), endedAt, ports));

            assertAll(
                    () -> assertEquals("replan.hand-back", ended.next(), "the unit hands the plan back"),
                    () -> assertEquals("exhausted", gaps.getValue().cause(), "the gap's cause is exhausted"),
                    () -> assertEquals("prerequisite_wait", gaps.getValue().budget(),
                            "the gap names the spent wait"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("an expired wait stores the gap exhausted / prerequisite_wait beside its outcome")
        void expiredWaitStoresTheGap() {
            waiting();
            var endedAt = AT.plusSeconds(604800);

            plan.committed(endedAt, transaction -> ReplanApply.endWait(plan.scope(), transaction, "RP-1",
                    WaitOutcome.EXPIRED, EXECUTE, ReplanFixtures.declarations(), endedAt,
                    ReplanFixtures.portsWritingGaps()));

            var gap = plan.status().gaps().getFirst();
            assertAll(
                    () -> assertEquals(GapRecord.Cause.EXHAUSTED, gap.cause(), "the stored cause is exhausted"),
                    () -> assertEquals("prerequisite_wait", gap.budget(), "the stored gap names the budget"),
                    () -> assertEquals(WaitOutcome.EXPIRED, plan.status().replan("RP-1").orElseThrow()
                            .prerequisite().outcome(), "the outcome is stored with the gap"));
        }

        @Test
        @DisplayName("expires by the persisted deadline: a status read anew after a restart gives the same instant")
        void expiresFromPersistedStart() {
            waiting();
            var afterRestart = new WorkflowStatusStore(plan.scope()).read().orElseThrow()
                    .replan("RP-1").orElseThrow().prerequisite();
            var deadline = AT.plusSeconds(604800);

            assertAll(
                    () -> assertFalse(ReplanApply.expired(afterRestart, deadline.minusSeconds(1)),
                            "one second before the deadline the wait holds"),
                    () -> assertTrue(ReplanApply.expired(afterRestart, deadline),
                            "at the persisted deadline the wait is expired"));
        }

        @Test
        @DisplayName("expired is refused before the persisted deadline, however long the process believes it waited")
        void expiredRefusedBeforeDeadline() {
            waiting();
            var early = AT.plusSeconds(604799);
            var transaction = plan.open(early);
            var scope = plan.scope();
            var declarations = ReplanFixtures.declarations();
            replay(mocks(ports));

            assertThrows(IllegalStateException.class, () -> ReplanApply.endWait(scope, transaction, "RP-1",
                            WaitOutcome.EXPIRED, EXECUTE, declarations, early, ports),
                    "the wait has not reached its deadline");
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a wait ends once")
        void endsOnce() {
            waiting();
            var nice = ReplanFixtures.nicePorts();
            plan.committed(transaction -> ReplanApply.endWait(plan.scope(), transaction, "RP-1",
                    WaitOutcome.CLOSED, EXECUTE, ReplanFixtures.declarations(), AT, nice));
            var transaction = plan.open(AT);
            var scope = plan.scope();
            var declarations = ReplanFixtures.declarations();

            assertThrows(IllegalStateException.class, () -> ReplanApply.endWait(scope, transaction, "RP-1",
                    WaitOutcome.LANDED, EXECUTE, declarations, AT, nice), "an ended wait takes no second end");
        }
    }

    @Nested
    @DisplayName("replan.apply")
    class Apply {

        @Test
        @DisplayName("applies an amended deliverable with its new task and every write it owes")
        void appliesRevision() {
            var submit = amendWithTask("D-0002");
            var replan = submitted(submit);
            var draft = expectApplied(replan.replanId());
            var lines = expectDecisions();
            replay(mocks(ports));

            var revised = assertInstanceOf(Revised.class, apply(applyInput(submit, replan.replanId()).build()),
                    "the revision is applied");

            var stored = plan.status().replan(replan.replanId()).orElseThrow();
            assertAll(
                    () -> assertEquals("tasks_added", revised.outcome(), "new tasks give tasks_added"),
                    () -> assertEquals(ReplanUnit.Exit.REENTERED, revised.exit(), "the unit re-enters execute"),
                    () -> assertEquals(2, plan.outlineStore().current().revision(), "the outline is revised"),
                    () -> assertTrue(plan.file("outline.md").orElseThrow().contains(
                            outline.deliverable(3).orElseThrow().title()), "outline.md is rendered anew"),
                    () -> assertEquals("D3", plan.storedTask("TASK-004").deliverableId(),
                            "the new task is stored"),
                    () -> assertEquals(List.of("TASK-004"), stored.newTaskIds(), "the record names the new task"),
                    () -> assertEquals(List.of(new DeliverableChange("D1", Change.KEPT),
                                    new DeliverableChange("D2", Change.KEPT), new DeliverableChange("D3", Change.AMENDED)),
                            stored.deliverables(), "the record names every deliverable's change"),
                    () -> assertEquals(2, stored.instanceVersion(), "the record names the instance version"),
                    () -> assertEquals(stored, revised.replan(), "the returned record is the stored one"),
                    () -> assertEquals(DeciderKind.ROLE, draft.getValue().source(), "the role amended the plan"),
                    () -> assertTrue(draft.getValue().text().startsWith(replan.replanId() + ": "),
                            "the amendment names the re-planning"),
                    () -> assertEquals(List.of(new Corrected("D-0002", replan.replanId(),
                                    ((Corrected) lines.getValue().getFirst()).decider(), AT)), lines.getValue(),
                            "the correction is appended once"),
                    () -> assertEquals(1, plan.intentStore().current().revision(), "the intent record is kept"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a revision is applied once: a second apply of the same record is a fault of the caller")
        void appliedOnce() {
            var submit = amendWithTask();
            var replan = submitted(submit);
            expectApplied(replan.replanId());
            replay(mocks(ports));
            apply(applyInput(submit, replan.replanId()).build());
            var transaction = plan.open(AT);
            var scope = plan.scope();
            var again = applyInput(submit, replan.replanId()).build();

            assertThrows(IllegalStateException.class, () -> ReplanApply.apply(scope, transaction, again, ports),
                    "an applied revision takes no second apply");
            assertEquals(4, plan.storedTasks().size(), "the new task is stored once");
        }

        @Test
        @DisplayName("an apply carries the submit its record accepted: another rationale is a fault of the caller")
        void appliesOnlyTheAcceptedSubmit() {
            var replan = submitted(amendWithTask());
            replay(mocks(ports));
            var other = new Reintegrate(new Judgment(Generators.letterStrings(20, 40).next(), 50, List.of()),
                    new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)), List.of(), null), Reentry.EXECUTE);
            var transaction = plan.open(AT);
            var scope = plan.scope();
            var input = applyInput(other, replan.replanId()).build();

            assertThrows(IllegalStateException.class, () -> ReplanApply.apply(scope, transaction, input, ports),
                    "a revision the record did not accept is refused");
            verify(mocks(ports));
        }

        @Test
        @DisplayName("is atomic: nothing is on disk and no report is written before the commit")
        void atomic() {
            var submit = amendWithTask();
            var replan = submitted(submit);
            var reported = new AtomicBoolean();
            expect(ports.declaredFootprint().check(anyObject())).andReturn(Optional.empty());
            expect(ports.declaredFootprint().rederive(anyObject(ScopeTransaction.class), anyObject()))
                    .andReturn(Optional.empty());
            expect(ports.instanceVersions().compose(anyObject(ScopeTransaction.class), eq(replan.replanId())))
                    .andReturn(2);
            expect(ports.amendments().append(anyObject(ScopeTransaction.class), anyObject())).andReturn(null);
            expect(ports.reports().report(anyObject(), anyObject(), anyObject(), anyObject(), anyObject()))
                    .andAnswer(() -> {
                        reported.set(true);
                        return null;
                    });
            replay(mocks(ports));
            var transaction = plan.open(AT);

            ReplanApply.apply(plan.scope(), transaction, applyInput(submit, replan.replanId()).build(), ports);
            var revisionBefore = plan.outlineStore().current().revision();
            var tasksBefore = plan.storedTasks().size();
            var recordBefore = plan.status().replan(replan.replanId()).orElseThrow().newTaskIds();
            var reportedBefore = reported.get();
            transaction.commit();

            assertAll(
                    () -> assertEquals(1, revisionBefore, "the outline is unchanged before the commit"),
                    () -> assertEquals(3, tasksBefore, "no task is stored before the commit"),
                    () -> assertTrue(recordBefore.isEmpty(), "the record is unchanged before the commit"),
                    () -> assertFalse(reportedBefore, "no report is written before the commit"),
                    () -> assertEquals(2, plan.outlineStore().current().revision(), "the commit writes the outline"),
                    () -> assertEquals(4, plan.storedTasks().size(), "the commit writes the task"),
                    () -> assertTrue(reported.get(), "plan.revised follows the commit"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a deferred deliverable stores its gap with the follow-up, after the gaps already there")
        void deferralStoresTheGap() {
            var submit = deferThird();
            var replan = submitted(submit);
            var earlier = CoreGenerators.gapRecords().next();
            plan.update(status -> status.withGaps(List.of(earlier)));
            ports = ReplanFixtures.portsWritingGaps();

            apply(applyInput(submit, replan.replanId()).build());

            var gaps = plan.status().gaps();
            assertAll(
                    () -> assertEquals(2, gaps.size(), "one gap is appended for the deliverable"),
                    () -> assertEquals(earlier, gaps.getFirst(), "the earlier gap stays the first"),
                    () -> assertEquals(GapRecord.Cause.DELIVERABLE_REMOVED, gaps.getLast().cause(),
                            "the stored cause is deliverable_removed"),
                    () -> assertEquals("D3", gaps.getLast().deliverableId(), "the gap names the deliverable"),
                    () -> assertEquals(plan.status().followUps().getFirst().followUpId(),
                            gaps.getLast().followUpId(), "the gap names the stored follow-up"));
        }

        @Test
        @DisplayName("defers a deliverable: its task removed, the follow-up, the gap, the revised intent")
        void defersDeliverable() {
            var submit = deferThird();
            var replan = submitted(submit);
            expectApplied(replan.replanId());
            var gaps = expectGaps();
            replay(mocks(ports));

            var revised = assertInstanceOf(Revised.class, apply(applyInput(submit, replan.replanId()).build()),
                    "the revision is applied");

            var followUp = plan.status().followUps().getFirst();
            assertAll(
                    () -> assertEquals("settled", revised.outcome(), "no new task gives settled"),
                    () -> assertEquals(ReplanUnit.Exit.DONE, revised.exit(), "the unit exits with done"),
                    () -> assertEquals(PlanTaskRecord.Status.REMOVED, plan.storedTask("TASK-003").status(),
                            "the moved deliverable's task is removed"),
                    () -> assertEquals(PlanTaskRecord.Status.PENDING, plan.storedTask("TASK-002").status(),
                            "another deliverable's task stays"),
                    () -> assertEquals(Optional.of(DeliveryStatus.DEFERRED), plan.outlineStore().status(3),
                            "the deliverable is deferred in the outline"),
                    () -> assertEquals(3, plan.outlineStore().current().outlineRecord().deliverables().size(),
                            "the outline keeps the deferred deliverable"),
                    () -> assertEquals("FU-1", followUp.followUpId(), "the follow-up takes the next id"),
                    () -> assertEquals(FollowUpRecord.Kind.DEFERRED, followUp.kind(), "the follow-up is deferred"),
                    () -> assertEquals(replan.replanId(), followUp.replanId(), "it names its re-planning"),
                    () -> assertEquals("D3", followUp.deliverables().getFirst().deliverableId(),
                            "it names the moved deliverable"),
                    () -> assertEquals(List.of("FU-1"), revised.replan().followUpIds(),
                            "the record names the follow-up"),
                    () -> assertEquals(List.of(1, 2), footprintOutline.getValue().deliverables().stream()
                                    .map(OutlineRecord.Deliverable::number).toList(),
                            "the footprint is derived from the deliverables that stay"),
                    () -> assertEquals(1, gaps.getValues().size(), "one gap per moved deliverable"),
                    () -> assertEquals("deliverable_removed", gaps.getValue().cause(),
                            "the gap's cause is deliverable_removed"),
                    () -> assertEquals("D3", gaps.getValue().deliverableId(), "the gap names the deliverable"),
                    () -> assertEquals("FU-1", gaps.getValue().followUpId(), "the gap names the follow-up"),
                    () -> assertEquals(2, plan.intentStore().current().revision(),
                            "the revised intent is the next revision of the intent record"),
                    () -> assertTrue(plan.intentStore().current().intentRecord().criterion("AC-3").isEmpty(),
                            "the intent in force is the revised one"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a split records the ref of the preserved head in its follow-up and its record")
        void splitKeepsRef() {
            var submit = new Split(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.DEFERRED)),
                    List.of(), intentWithout("AC-3")), List.of(new FollowUpPlan("Second half", "The split part")));
            var replan = submitted(submit);
            expectApplied(replan.replanId());
            expectGaps();
            replay(mocks(ports));
            // The ref form refs/pm-mcp/splits/<plan_id>/<n> is the contract of the split's preserved branch head.
            var splitRef = "refs/pm-mcp/splits/%s/1".formatted(PLAN);

            var revised = assertInstanceOf(Revised.class,
                    apply(applyInput(submit, replan.replanId()).splitRef(splitRef).build()),
                    "the split is applied");

            assertAll(
                    () -> assertEquals(FollowUpRecord.Kind.SPLIT, plan.status().followUps().getFirst().kind(),
                            "the follow-up is a split"),
                    () -> assertEquals(splitRef, plan.status().followUps().getFirst().splitRef(),
                            "the follow-up names the ref"),
                    () -> assertEquals(splitRef, revised.replan().splitRef(), "the record names the ref"));
        }

        @Test
        @DisplayName("a revision the footprint refuses applies nothing, writes no report and names the refusal")
        void footprintRefusalAppliesNothing() {
            var submit = amendWithTask("D-0001");
            var replan = submitted(submit);
            // The refusal code is the reference store's contract for a protected path.
            expect(ports.declaredFootprint().check(anyObject()))
                    .andReturn(Optional.of(new Refusal("rederive_changes_other_members", "another member changed")));
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, apply(applyInput(submit, replan.replanId()).build()),
                    "the revision is refused");

            assertAll(
                    () -> assertEquals("rederive_changes_other_members", refused.check(),
                            "the refusal is the footprint's"),
                    () -> assertEquals(1, plan.outlineStore().current().revision(), "the outline is unchanged"),
                    () -> assertTrue(plan.file("outline.md").isEmpty(), "no outline.md is written"),
                    () -> assertEquals(3, plan.storedTasks().size(), "no task is added to the plan"),
                    () -> assertTrue(plan.status().replan(replan.replanId()).orElseThrow().newTaskIds().isEmpty(),
                            "the record is unchanged"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a revision the guards refuse against the plan as it is calls no port and applies nothing")
        void guardRefusalCallsNoPort() {
            var submit = amendWithTask();
            var replan = submitted(submit);
            var stale = applyInput(submit, replan.replanId()).build();
            plan.committed(transaction -> PlanTaskWriter.writeBatch(transaction,
                    plan.storedTasks(), List.of(ReplanFixtures.task("TASK-004", "D1", List.of()))));
            var current = stale.toBuilder().guards(plan.guards(new Reintegrate(submit.judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)),
                            List.of(newTask("fix", 3, "TASK-099")), null),
                    Reentry.EXECUTE))).build();
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, apply(current), "the revision is refused");

            assertAll(
                    () -> assertEquals("task_dependency_unresolved", refused.check(), "the guard refuses it"),
                    () -> assertEquals(1, plan.outlineStore().current().revision(), "the outline is unchanged"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a revised intent the intent record refuses applies nothing")
        void intentRefusalAppliesNothing() {
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)),
                    List.of(), plan.intentStore().current().intentRecord()), Reentry.EXECUTE);
            var replan = submitted(submit);
            replay(mocks(ports));
            var question = new IntentAcceptance.Context(PLAN,
                    questionId -> Optional.empty(),
                    new IntentAcceptance.EpicSeed(
                            new EpicIntent("The epic states its goal for the plans",
                                    List.of("A first claim the plan's record never states",
                                            "A second claim the record never states",
                                            "A third claim the record never states"),
                                    List.of("No change of the client contract"), List.of(), List.of()),
                            "The plan lands with its records"),
                    base);

            var refused = assertInstanceOf(Refused.class,
                    apply(applyInput(submit, replan.replanId()).intentContext(question).build()),
                    "the revision is refused");

            assertAll(
                    () -> assertEquals(ReplanApply.REVISED_INTENT_REFUSED, refused.check(),
                            "the refusal is the intent record's"),
                    () -> assertEquals(1, plan.outlineStore().current().revision(), "the outline is unchanged"),
                    () -> assertEquals(1, plan.intentStore().current().revision(), "the intent is unchanged"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a task's re-entry at the outline leaves a queued chat revision in the queue")
        void outlineReentryOfATaskKeepsTheQueue() {
            var submit = new Reintegrate(judgment("D-0001"),
                    new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)), List.of(), null),
                    Reentry.OUTLINE);
            var replan = submitted(submit);
            var queued = ReplanFixtures.queued();
            plan.update(status -> status.withQueuedRevision(queued));
            ports = ReplanFixtures.nicePorts();

            assertInstanceOf(Revised.class, apply(applyInput(submit, replan.replanId()).build()),
                    "the re-entry is taken");

            assertEquals(queued, plan.status().queued().orElseThrow(), "the chat's revision stays queued");
        }

        @Test
        @DisplayName("a re-entry at the outline charges the outline loop-back and writes no outline")
        void outlineReentry() {
            var submit = new Reintegrate(judgment("D-0001"),
                    new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)), List.of(), null),
                    Reentry.OUTLINE);
            var replan = submitted(submit);
            expectDecisions();
            replay(mocks(ports));

            var revised = assertInstanceOf(Revised.class, apply(applyInput(submit, replan.replanId()).build()),
                    "the re-entry is taken");

            assertAll(
                    () -> assertEquals("outline_reentry", revised.outcome(), "the outcome is the re-entry"),
                    () -> assertEquals(ReplanUnit.Exit.REAUTHOR, revised.exit(), "the unit exits reauthor"),
                    () -> assertEquals(1, plan.status().outlineLoopBacks(), "the loop-back is charged"),
                    () -> assertEquals(1, plan.outlineStore().current().revision(),
                            "the outline phase writes the outline"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a submit of a re-entry at the outline is refused while the loop-back is spent, writing nothing")
        void outlineReentryRefusedAtSubmitWhenSpent() {
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)),
                    List.of(), null), Reentry.OUTLINE);
            plan.pending(Kind.MERGE_CONFLICT);
            plan.update(status -> ((LoopBackBudget.Charge.Granted) LoopBackBudget.outlineLoopBack(status))
                    .status());
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, submit(submitInput(submit).build(), ports),
                    "the spent loop-back refuses the submit");

            assertAll(
                    () -> assertEquals(ReplanApply.OUTLINE_LOOP_BACK_SPENT, refused.check(),
                            "the refusal names the spent budget"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is appended for it"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a re-entry at the outline is refused once the outline loop-back is spent")
        void outlineReentryRefusedWhenSpent() {
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)),
                    List.of(), null), Reentry.OUTLINE);
            var replan = submitted(submit);
            plan.update(status -> ((LoopBackBudget.Charge.Granted) LoopBackBudget.outlineLoopBack(status))
                    .status());
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, apply(applyInput(submit, replan.replanId()).build()),
                    "the spent loop-back refuses the re-entry");

            assertEquals(ReplanApply.OUTLINE_LOOP_BACK_SPENT, refused.check(), "the refusal names the budget");
            verify(mocks(ports));
        }
    }

    @Nested
    @DisplayName("a submit refuses what the apply would refuse")
    class SubmitPrecheck {

        private IntentAcceptance.Context refusingContext() {
            return new IntentAcceptance.Context(PLAN, questionId -> Optional.empty(),
                    new IntentAcceptance.EpicSeed(
                            new EpicIntent("The epic states its goal for the plans",
                                    List.of("A first claim the plan's record never states",
                                            "A second claim the record never states",
                                            "A third claim the record never states"),
                                    List.of("No change of the client contract"), List.of(), List.of()),
                            "The plan lands with its records"),
                    base);
        }

        @Test
        @DisplayName("a revised intent the intent record refuses is refused at submit: no record, nothing charged")
        void intentRefusedAtSubmit() {
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)),
                    List.of(), plan.intentStore().current().intentRecord()), Reentry.EXECUTE);
            plan.pending(Kind.MERGE_CONFLICT);
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class,
                    submit(submitInput(submit).intentContext(refusingContext()).build(), ports),
                    "the submit is refused");

            assertAll(
                    () -> assertEquals(ReplanApply.REVISED_INTENT_REFUSED, refused.check(),
                            "the refusal is the intent record's"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written or charged"),
                    () -> assertNotNull(plan.status().replanPending(), "the trigger stays pending"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("declared files the re-derive entry would refuse are refused at submit, without a write")
        void footprintRefusedAtSubmit() {
            var submit = amendWithTask();
            plan.pending(Kind.MERGE_CONFLICT);
            // The refusal code is the reference store's contract for a protected path.
            expect(ports.declaredFootprint().check(anyObject()))
                    .andReturn(Optional.of(new Refusal("rederive_changes_other_members", "another member changed")));
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, submit(submitInput(submit).build(), ports),
                    "the submit is refused");

            assertAll(
                    () -> assertEquals("rederive_changes_other_members", refused.check(),
                            "the refusal is the footprint's"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written or charged"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("matched control: the same submit with files the entry takes is accepted and charged")
        void acceptedWhenTheFootprintPasses() {
            var submit = amendWithTask();
            plan.pending(Kind.MERGE_CONFLICT);
            expect(ports.declaredFootprint().check(anyObject())).andReturn(Optional.empty());
            expectDecisions();
            replay(mocks(ports));

            var accepted = assertInstanceOf(Accepted.class, submit(submitInput(submit).build(), ports),
                    "the submit is accepted");

            assertAll(
                    () -> assertEquals(1, plan.status().replans().size(), "the record is written"),
                    () -> assertTrue(accepted.replan().charged(), "the task's re-planning is charged"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a validator without the derivation dry-run refuses the revision instead of skipping the check")
        void unwiredValidatorRefuses() {
            var submit = amendWithTask();
            plan.pending(Kind.MERGE_CONFLICT);
            var unwired = submitInput(submit)
                    .guards(plan.guards(submit).toBuilder().validator(new OutlineValidator()).build()).build();
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, submit(unwired, ports), "the submit is refused");

            assertAll(
                    // The check is the contract of the refusal.
                    () -> assertEquals("derivation_dry_run_unwired", refused.check(),
                            "the refusal names the unwired dry-run"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written for it"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a re-entry at the outline stores its revised intent as the next revision of the intent record")
        void outlineReentryKeepsTheRevisedIntent() {
            var revisedIntent = ReplanFixtures.intent(List.of(ReplanFixtures.criterion("AC-1"),
                    ReplanFixtures.criterion("AC-2"), ReplanFixtures.criterion("AC-3")));
            var submit = new Reintegrate(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)), List.of(), revisedIntent),
                    Reentry.OUTLINE);
            var replan = submitted(submit);
            replay(mocks(ports));

            var revised = assertInstanceOf(Revised.class, apply(applyInput(submit, replan.replanId()).build()),
                    "the re-entry is taken");

            assertAll(
                    () -> assertEquals(ReplanUnit.Exit.REAUTHOR, revised.exit(), "the unit exits reauthor"),
                    () -> assertEquals(2, plan.intentStore().current().revision(),
                            "the revised intent is the next revision"),
                    () -> assertEquals(revisedIntent, plan.intentStore().current().intentRecord(),
                            "the stored intent is the revised one"),
                    () -> assertEquals(1, plan.outlineStore().current().revision(),
                            "the outline phase writes the outline"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("matched control: a re-entry at the outline without a revised intent leaves the intent record")
        void outlineReentryWithoutIntentLeavesTheRecord() {
            var submit = new Reintegrate(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.AMENDED)), List.of(), null), Reentry.OUTLINE);
            var replan = submitted(submit);
            replay(mocks(ports));

            assertInstanceOf(Revised.class, apply(applyInput(submit, replan.replanId()).build()),
                    "the re-entry is taken");

            assertEquals(1, plan.intentStore().current().revision(), "the intent record is unchanged");
            verify(mocks(ports));
        }
    }

    @Nested
    @DisplayName("a plan with an infeasible task is re-integrated")
    class InfeasibleReintegration {

        private Submit replacing(String replaced) {
            return new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 1, Change.AMENDED)),
                    List.of(newTask("again", 1).toBuilder().replaces(replaced).build()), null), Reentry.EXECUTE);
        }

        /** Applies the revision and lets the unit record its exit, which clears the trigger and answers the tasks. */
        private Revised appliedAndExited(Submit submit, ReplanRecord replan) {
            ports = ReplanFixtures.nicePorts();
            var revised = assertInstanceOf(Revised.class, apply(applyInput(submit, replan.replanId()).build()),
                    "the revision is applied");
            plan.committed(transaction -> ReplanUnit.terminal(plan.scope(), transaction, replan.replanId(),
                    revised.exit()));
            return revised;
        }

        private ReplanRecord submittedInfeasible(Submit submit, String... evidence) {
            plan.pendingInfeasible(evidence);
            return assertInstanceOf(Accepted.class, submit(submitInput(submit).build(), ReplanFixtures.nicePorts()),
                    "the submit is accepted").replan();
        }

        @Test
        @DisplayName("the new task replaces the infeasible one: its pending dependent is repointed in the same apply")
        void repointsDependents() {
            plan.infeasible("TASK-001");
            var before = plan.storedTask("TASK-001");
            var submit = replacing("TASK-001");
            var replan = submittedInfeasible(submit, "TASK-001");

            var revised = appliedAndExited(submit, replan);

            var newTaskId = revised.replan().newTaskIds().getFirst();
            assertAll(
                    () -> assertEquals(List.of(newTaskId), plan.storedTask("TASK-002").dependsOn(),
                            "the dependent waits for the new task"),
                    () -> assertEquals(List.of(newTaskId), plan.storedTask("TASK-002").derivationDependsOn(),
                            "the derivation edge is repointed too"),
                    () -> assertEquals(before, plan.storedTask("TASK-001"),
                            "the infeasible task keeps status and evidence"),
                    () -> assertEquals(ReplanUnit.Exit.REENTERED, revised.exit(), "the plan re-enters execute"),
                    () -> assertEquals(Set.of("TASK-001"), plan.settledInfeasible(),
                            "the infeasible task is answered"));
        }

        @Test
        @DisplayName("the re-integrated plan runs on and finishes: no trigger again, and all_complete at the end")
        void planFinishes() {
            plan.infeasible("TASK-001");
            var submit = replacing("TASK-001");
            var replan = submittedInfeasible(submit, "TASK-001");
            appliedAndExited(submit, replan);
            var status = plan.status();
            var runnable = PlanTaskRecord.runnableTasks(plan.storedTasks()).stream().map(PlanTaskRecord::taskId)
                    .toList();
            var end = EnvelopeEnd.builder().submitted(true).countedAttempts(0).reOfferBudget(2).build();
            var finished = plan.storedTasks().stream()
                    .map(task -> task.status() == PlanTaskRecord.Status.PENDING ? task.start().complete() : task).toList();

            var raised = ReplanTriggers.evaluate(status,
                    new ReplanTriggers.Checkpoint("execute.exit-barrier", EXECUTE, AT),
                    new ReplanTriggers.Observed(
                            new ReplanTriggers.Infeasible("infeasible_pending", List.of("TASK-001"), plan.settledInfeasible()), null, null),
                    ReplanFixtures.declarations());
            var atEnd = EnvelopeReturn.evaluate(end, finished, List.of(), plan.settledInfeasible());
            var control = EnvelopeReturn.evaluate(end, finished, List.of(), Set.of());

            assertAll(
                    () -> assertTrue(runnable.contains("TASK-004") && runnable.contains("TASK-003"),
                            "the new task and the free task can run"),
                    () -> assertTrue(raised.trigger().isEmpty(), "the answered task raises no trigger again"),
                    () -> assertEquals(EnvelopeReturn.Outcome.ALL_COMPLETE, atEnd.outcome(),
                            "the plan ends all_complete"),
                    () -> assertEquals(EnvelopeReturn.Outcome.INFEASIBLE_PENDING, control.outcome(),
                            "matched control: unanswered it holds"));
        }

        @Test
        @DisplayName("a task that becomes infeasible after the answer raises the trigger with a key of its own")
        void laterInfeasibleRaisesAgain() {
            plan.infeasible("TASK-001");
            var submit = replacing("TASK-001");
            var replan = submittedInfeasible(submit, "TASK-001");
            appliedAndExited(submit, replan);

            var raised = ReplanTriggers.evaluate(plan.status(),
                    new ReplanTriggers.Checkpoint("execute.exit-barrier", EXECUTE, AT),
                    new ReplanTriggers.Observed(
                            new ReplanTriggers.Infeasible("infeasible_pending", List.of("TASK-001", "TASK-003"), plan.settledInfeasible()), null, null),
                    ReplanFixtures.declarations());

            assertEquals("TASK-003", raised.trigger().orElseThrow().evidenceKey(),
                    "the later task alone is the evidence");
        }

        @Test
        @DisplayName("a dependent of the infeasible task the revision does not replace is refused, naming both tasks")
        void unreplacedDependentRefused() {
            plan.infeasible("TASK-001");
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 1, Change.AMENDED)),
                    List.of(newTask("again", 1)), null), Reentry.EXECUTE);
            plan.pendingInfeasible("TASK-001");
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, submit(submitInput(submit).build(), ports),
                    "the submit is refused");

            assertAll(
                    () -> assertTrue(refused.detail().contains("TASK-002") && refused.detail().contains("TASK-001"),
                            "the refusal names the dependent and its task"),
                    () -> assertEquals(List.of("TASK-001"), plan.storedTask("TASK-002").dependsOn(),
                            "the dependent is unchanged"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written for it"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a new task that depends on the replaced task is pointed at its replacement too")
        void newDependentIsRepointed() {
            plan.infeasible("TASK-001");
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 1, Change.AMENDED)),
                    List.of(newTask("again", 1).toBuilder().replaces("TASK-001").build(),
                            newTask("verify", 1, "TASK-001")), null), Reentry.EXECUTE);
            var replan = submittedInfeasible(submit, "TASK-001");

            var revised = appliedAndExited(submit, replan);

            var again = revised.replan().newTaskIds().getFirst();
            var verify = revised.replan().newTaskIds().getLast();
            assertEquals(List.of(again), plan.storedTask(verify).dependsOn(),
                    "the new dependent waits for the new task");
        }

        @Test
        @DisplayName("a replacement outside the re-planning of the task's own trigger is refused")
        void replacementOutsideItsTriggerRefused() {
            plan.infeasible("TASK-001");
            var submit = replacing("TASK-001");
            plan.pending(Kind.MERGE_CONFLICT);
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, submit(submitInput(submit).build(), ports),
                    "the submit is refused");

            // The check is the contract of the refusal.
            assertAll(
                    () -> assertEquals("replaced_task_invalid", refused.check(), "the replacement is refused"),
                    () -> assertTrue(refused.detail().contains("TASK-001"), "the refusal names the task"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written for it"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("an infeasible task replaced by two new tasks of one submit is refused")
        void replacedTwiceRefused() {
            plan.infeasible("TASK-001");
            var submit = new Reintegrate(judgment(), new Revision(allKeptBut(changed(outline, 1, Change.AMENDED)),
                            List.of(newTask("again", 1).toBuilder().replaces("TASK-001").build(),
                                    newTask("oncemore", 1).toBuilder().replaces("TASK-001").build()), null),
                    Reentry.EXECUTE);
            plan.pendingInfeasible("TASK-001");
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, submit(submitInput(submit).build(), ports),
                    "the submit is refused");

            // The check is the contract of the refusal.
            assertAll(
                    () -> assertEquals("replaced_task_invalid", refused.check(), "the replacement is refused"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written for it"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a replacement of a task that is not infeasible is refused before the first write")
        void replacedTaskMustBeInfeasible() {
            var submit = replacing("TASK-001");
            plan.pending(Kind.MERGE_CONFLICT);
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, submit(submitInput(submit).build(), ports),
                    "the submit is refused");

            // The check is the contract of the refusal.
            assertEquals("replaced_task_invalid", refused.check(), "the refusal names the replaced task");
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a plan whose infeasible deliverable is deferred ends: the task is removed with its deliverable")
        void deferredInfeasibleDeliverableEnds() {
            plan.infeasible("TASK-003");
            var submit = deferThird();
            var replan = submittedInfeasible(submit, "TASK-003");
            appliedAndExited(submit, replan);
            var end = EnvelopeEnd.builder().submitted(true).countedAttempts(0).reOfferBudget(2).build();
            var finished = plan.storedTasks().stream()
                    .map(task -> task.status() == PlanTaskRecord.Status.PENDING ? task.start().complete() : task).toList();

            var atEnd = EnvelopeReturn.evaluate(end, finished, List.of(), plan.settledInfeasible());

            assertEquals(EnvelopeReturn.Outcome.ALL_COMPLETE, atEnd.outcome(), "the deferred plan ends complete");
        }
    }

    @Nested
    @DisplayName("a revision the operator accepted in a chat")
    class OperatorRevision {

        private ApplyInput operatorInput(Submit submit) {
            var chat = CoreGenerators.replanRecords().next(DecidedBy.OPERATOR).chat();
            var queued = ReplanFixtures.queued();
            plan.update(status -> status.withQueuedRevision(queued));
            return ApplyInput.builder().projectId(PROJECT).planId(PLAN).phase(EXECUTE)
                    .guards(plan.guards(submit).toBuilder().operatorRevision(true)
                            .reviewedCriteria(plan.intentStore().current().intentRecord().criteria()).build())
                    .chat(chat).queued(queued).taskId("TASK-001").intentContext(plan.context()).build();
        }

        @Test
        @DisplayName("is applied once: the apply clears the queue, and a second apply changes nothing")
        void appliedOnceFromTheQueue() {
            var submit = new Defer(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)), List.of(), intentWithout("AC-3")),
                    List.of());
            var input = operatorInput(submit);
            expectApplied("RP-1");
            expectGaps();
            replay(mocks(ports));
            assertInstanceOf(Revised.class, apply(input), "the queued revision is applied");
            var afterFirst = plan.status();
            var outlineAfterFirst = plan.outlineStore().current().revision();

            var second = assertInstanceOf(Refused.class, apply(input), "the second apply is refused");

            assertAll(
                    () -> assertTrue(afterFirst.queued().isEmpty(), "the apply clears the queued revision"),
                    // The code and the check are the contract of the refusal.
                    () -> assertEquals("conflict", second.code(), "the second apply answers conflict"),
                    () -> assertEquals("revision_not_queued", second.check(), "the refusal names the queue"),
                    () -> assertEquals(1, plan.status().replans().size(), "one record is written, not two"),
                    () -> assertEquals(outlineAfterFirst, plan.outlineStore().current().revision(),
                            "the outline is revised once"),
                    () -> assertEquals(afterFirst.replans(), plan.status().replans(),
                            "the second apply changes no record"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("a revision the plan does not queue is refused, writing nothing")
        void notQueuedIsRefused() {
            var submit = new Defer(judgment(),
                    new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)), List.of(), intentWithout("AC-3")),
                    List.of());
            var input = operatorInput(submit).toBuilder().queued(ReplanFixtures.queued()).build();
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, apply(input), "another chat's revision is refused");

            assertAll(
                    () -> assertEquals(ReplanApply.REVISION_NOT_QUEUED, refused.check(), "the queue refuses it"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written for it"),
                    () -> assertTrue(plan.status().queued().isPresent(), "the queued revision stays queued"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("takes the same apply: a record decided by the operator, without a trigger and uncharged")
        void appliesWithoutTrigger() {
            var submit = new Defer(judgment("D-0001"),
                    new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)), List.of(), intentWithout("AC-3")),
                    List.of());
            var draft = expectApplied("RP-1");
            var gaps = expectGaps();
            var lines = expectDecisions();
            replay(mocks(ports));

            var revised = assertInstanceOf(Revised.class, apply(operatorInput(submit)),
                    "the operator's revision is applied");

            var stored = plan.status().replan("RP-1").orElseThrow();
            assertAll(
                    () -> assertEquals(DecidedBy.OPERATOR, stored.decidedBy(), "the operator decided"),
                    () -> assertTrue(stored.judgedTrigger().isEmpty(), "no trigger is judged"),
                    () -> assertFalse(stored.charged(), "the revision is not charged to the budget"),
                    () -> assertEquals(stored, revised.replan(), "the returned record is the stored one"),
                    () -> assertEquals(DeciderKind.OPERATOR, draft.getValue().source(),
                            "the operator amended the plan"),
                    () -> assertEquals(PlanTaskRecord.DispositionBy.OPERATOR,
                            plan.storedTask("TASK-003").disposition().by(), "the operator removed the task"),
                    () -> assertNull(gaps.getValue().followUpId(), "a removed deliverable has no follow-up"),
                    () -> assertEquals(DeciderKind.OPERATOR, ((Corrected) lines.getValue().getFirst()).decider()
                            .kind(), "the operator corrected the decision"),
                    () -> assertEquals("D-0001", ((Corrected) lines.getValue().getFirst()).toRecord()
                            .decisionId(), "the correction is a valid record"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("takes the same guards: a revision that leaves a criterion unsatisfied is refused")
        void sameGuards() {
            var submit = new Defer(judgment(), new Revision(allKeptBut(changed(outline, 3, Change.REMOVED)),
                    List.of(), null), List.of());
            replay(mocks(ports));

            var refused = assertInstanceOf(Refused.class, apply(operatorInput(submit)),
                    "the operator's revision is refused");

            assertAll(
                    () -> assertTrue(refused.detail().contains("AC-3"), "the refusal names the criterion"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written"));
            verify(mocks(ports));
        }

        @Test
        @DisplayName("an apply names the task's record or the operator's chat, never both and never neither")
        void oneOrigin() {
            var submit = amendWithTask();
            var chat = CoreGenerators.replanRecords().next(DecidedBy.OPERATOR).chat();
            var both = applyInput(submit, "RP-1").chat(chat);
            var neither = applyInput(submit, null);
            var chatWithoutQueue = applyInput(submit, null).chat(chat);
            var queueWithoutChat = applyInput(submit, "RP-1").queued(ReplanFixtures.queued());

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, both::build, "both origins are refused"),
                    () -> assertThrows(IllegalArgumentException.class, neither::build,
                            "an apply without an origin is refused"),
                    () -> assertThrows(IllegalArgumentException.class, chatWithoutQueue::build,
                            "a chat's apply names its queued revision"),
                    () -> assertThrows(IllegalArgumentException.class, queueWithoutChat::build,
                            "a task's apply names no queued revision"));
        }
    }
}
