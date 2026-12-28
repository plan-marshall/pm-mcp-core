/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.isNull;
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
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;


import org.easymock.Capture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EpicToldPort;
import de.planmarshall.core.store.AmendmentAppender;
import de.planmarshall.core.store.ChatTurn.ProposalOutcome.Finding;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanRecord.Change;
import de.planmarshall.core.store.ReplanRecord.DecidedBy;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.ScopeTransaction.StepHook;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.PlanChatApply.AcceptInput;
import de.planmarshall.workflow.chat.PlanChatApply.Applied;
import de.planmarshall.workflow.chat.PlanChatApply.AskedDecision;
import de.planmarshall.workflow.chat.PlanChatApply.BoundaryInput;
import de.planmarshall.workflow.chat.PlanChatApply.BoundaryPorts;
import de.planmarshall.workflow.chat.PlanChatApply.DecisionWaitPort;
import de.planmarshall.workflow.chat.PlanChatApply.Lapsed;
import de.planmarshall.workflow.chat.PlanChatApply.Queued;
import de.planmarshall.workflow.chat.PlanChatApply.Refused;
import de.planmarshall.workflow.engine.ReplanActions.Defer;
import de.planmarshall.workflow.engine.ReplanActions.Reintegrate;
import de.planmarshall.workflow.engine.ReplanActions.RevisedDeliverable;
import de.planmarshall.workflow.engine.ReplanActions.Revision;
import de.planmarshall.workflow.engine.ReplanActions.Submit;
import de.planmarshall.workflow.engine.ReplanApply;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.engine.ReplanPorts;
import de.planmarshall.workflow.engine.RevisionGuards;
import de.planmarshall.workflow.epic.EpicPlanFollow;
import de.planmarshall.workflow.epic.PlanFollow;
import de.planmarshall.workflow.testing.LockDoubles;

/**
 * The apply path of a chat's revision of a plan (PM-WF-24, PM-WF-17): the accept with its guards and the queued
 * revision, the apply at the boundary with the operator's record, the report, the amendment and the epic's
 * {@code revised} record, the refusal and the lapse at the boundary, the chat of a decision of the plan with the
 * wait as its boundary and the withdrawn decision, and the change of the plan's intent. The stores are the real
 * ones in a temporary directory; every port is an EasyMock mock. The message keys, the reason {@code conflict}, the
 * checks and the record values are the contract of the specification.
 */
@EnableGeneratorController
@DisplayName("PlanChatApply")
class PlanChatApplyTest {

    private static final String PLAN = ReplanFixtures.PLAN;

    @TempDir
    Path base;

    private ReplanFixtures plan;

    private OutlineRecord outline;

    private ReplanRecord.Chat chat;

    private String chatId;

    private String turnId;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        outline = plan.outlineStore().current().outlineRecord();
        chat = CoreGenerators.replanRecords().next(DecidedBy.OPERATOR).chat();
        chatId = CoreGenerators.chatIds().next().value();
        turnId = "turn-" + CoreGenerators.lowerCaseWords(1, 8).next();
    }

    private List<RevisedDeliverable> allKeptBut(RevisedDeliverable changed) {
        var revised = new ArrayList<RevisedDeliverable>();
        for (var deliverable : outline.deliverables()) {
            revised.add(changed.number() == deliverable.number() ? changed
                    : ReplanFixtures.kept(outline, deliverable.number()));
        }
        return revised;
    }

    private IntentRecord intentWithout(String criterion) {
        return ReplanFixtures.intent(plan.intentStore().current().intentRecord().criteria().stream()
                .filter(candidate -> !candidate.id().equals(criterion)).toList());
    }

    /** A revision that amends the third deliverable and adds a task to it: valid against the fixture plan. */
    private Submit amending() {
        return new Reintegrate(ReplanFixtures.judgment(),
                new Revision(allKeptBut(ReplanFixtures.changed(outline, 3, Change.AMENDED)),
                        List.of(ReplanFixtures.newTask("fix", 3, "TASK-003")), null),
                ReplanRecord.Reentry.EXECUTE);
    }

    /** A revision that removes the third deliverable with its criterion, and so its task TASK-003. */
    private Submit removingThird() {
        return new Defer(ReplanFixtures.judgment(),
                new Revision(allKeptBut(ReplanFixtures.changed(outline, 3, Change.REMOVED)), List.of(),
                        intentWithout("AC-3")), List.of());
    }

    private RevisionGuards.Input guards(Submit submit) {
        return plan.guards(submit).toBuilder().operatorRevision(true).build();
    }

    private AcceptInput.AcceptInputBuilder acceptInput(Submit submit) {
        return AcceptInput.builder().chatId(chatId).turnId(turnId).subject(new ChatSubject.Plan(PLAN))
                .base(base()).guards(guards(submit)).taskId("TASK-001").intentContext(plan.context())
                .boundaryTaskId("TASK-001").inWindow(true);
    }

    /** What a proposal made now is made against. */
    private ProposalBase base() {
        return ProposalBase.of(plan.status(), plan.outlineStore());
    }

    private PlanChatApply.Accepted accept(AcceptInput input, ReplanPorts ports) {
        return plan.committed(transaction -> PlanChatApply.accept(plan.scope(), transaction, input, ports));
    }

    private QueuedRevision queue(Submit submit) {
        return assertInstanceOf(Queued.class, accept(acceptInput(submit).build(), ReplanFixtures.nicePorts()),
                "the accepted revision is queued").queued();
    }

    private BoundaryInput.BoundaryInputBuilder boundaryInput(Submit submit, QueuedRevision queued) {
        return BoundaryInput.builder().inWindow(true).reason(submit.judgment().rationale())
                .apply(ReplanApply.ApplyInput.builder().projectId(ReplanFixtures.PROJECT).planId(PLAN)
                        .phase(ReplanFixtures.EXECUTE).guards(guards(submit)).chat(chat).queued(queued)
                        .taskId("TASK-001").intentContext(plan.context()).build());
    }

    private PlanChatApply.AtBoundary boundary(BoundaryInput input, ReplanPorts ports, BoundaryPorts boundary) {
        return plan.committed(transaction -> PlanChatApply.boundary(plan.scope(), transaction, input, ports,
                boundary));
    }

    private static BoundaryPorts untouched() {
        PlanFollow follow = createStrictMock(PlanFollow.class);
        DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
        replay(follow, decisions);
        return new BoundaryPorts(follow, decisions);
    }

    private static BoundaryPorts told(PlanFollow follow) {
        DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
        replay(decisions);
        return new BoundaryPorts(follow, decisions);
    }

    private static PlanFollow anyFollow() {
        PlanFollow follow = createMock(PlanFollow.class);
        follow.onRevision(anyString(), anyString(), anyString(), anyObject(), anyObject());
        replay(follow);
        return follow;
    }

    @Nested
    @DisplayName("the accept")
    class Accept {

        @Test
        @DisplayName("queues a valid revision in queued_revision with every member, and changes nothing else")
        void queuesAValidRevision() {
            var queued = queue(amending());

            assertAll(
                    () -> assertEquals(chatId, queued.chatId(), "the member names the chat"),
                    () -> assertEquals(turnId, queued.turnId(), "the member names the turn"),
                    () -> assertEquals(new QueuedRevision.Subject(QueuedRevision.SubjectKind.PLAN, PLAN),
                            queued.subject(), "the subject is the plan's own chat"),
                    // The message key and its argument are the contract of the State Catalogue.
                    () -> assertEquals("chat.applies.after_task", queued.applies().key(),
                            "the revision applies after the task"),
                    () -> assertEquals("TASK-001", queued.applies().taskId(), "the key names the running task"),
                    () -> assertEquals(queued, plan.status().queued().orElseThrow(), "the status carries it"),
                    () -> assertEquals(1, plan.outlineStore().current().revision(), "the outline is unchanged"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written at the accept"));
        }

        @Test
        @DisplayName("of a paused plan queues the revision to apply on its start")
        void pausedPlanAppliesOnStart() {
            plan.update(status -> status.withPause(PlanPauseRecord.builder().point(PlanPauseRecord.AFTER_TASK)
                    .requestedAt(ReplanFixtures.AT).channel(PlanPauseRecord.CLI).build()));

            var queued = assertInstanceOf(Queued.class,
                    accept(acceptInput(amending()).boundaryTaskId(null).build(), ReplanFixtures.nicePorts()),
                    "the accepted revision is queued").queued();

            assertAll(
                    () -> assertEquals("chat.applies.on_start", queued.applies().key(),
                            "the revision applies on the start"),
                    () -> assertNull(queued.applies().taskId(), "the start names no task"));
        }

        @Test
        @DisplayName("of a plan that is pausing while a task runs applies after that task")
        void pausingPlanAppliesAfterTheRunningTask() {
            plan.update(status -> status.withPause(PlanPauseRecord.builder().point(PlanPauseRecord.AFTER_TASK)
                    .requestedAt(ReplanFixtures.AT).channel(PlanPauseRecord.CLI).build()));

            var queued = assertInstanceOf(Queued.class, accept(acceptInput(amending()).build(),
                    ReplanFixtures.nicePorts()), "the accepted revision is queued").queued();

            assertEquals(QueuedRevision.Applies.afterTask("TASK-001"), queued.applies(),
                    "the boundary of the running task comes first");
        }

        @ParameterizedTest(name = "pending trigger names the task: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("refuses a new task that replaces an infeasible task: its re-planning answers it, not a chat")
        void replacementIsTheRePlannings(boolean pendingTrigger) {
            plan.infeasible("TASK-001");
            if (pendingTrigger) {
                plan.pendingInfeasible("TASK-001");
            }
            var replacing = new Reintegrate(ReplanFixtures.judgment(),
                    new Revision(allKeptBut(ReplanFixtures.changed(outline, 1, Change.AMENDED)),
                            List.of(ReplanFixtures.newTask("again", 1).toBuilder().replaces("TASK-001").build()),
                            null), ReplanRecord.Reentry.EXECUTE);

            var refused = assertInstanceOf(Refused.class,
                    accept(acceptInput(replacing).boundaryTaskId("TASK-003").build(), ReplanFixtures.nicePorts()),
                    "the accept is refused");

            // The check is the contract of the refusal.
            assertAll(
                    () -> assertEquals("replaced_task_invalid", refused.check(), "the replacement is refused"),
                    () -> assertTrue(plan.status().queued().isEmpty(), "no revision is queued by it"));
        }

        @Test
        @DisplayName("refuses a revision that fails a guard with its finding, and queues nothing")
        void refusesAGuardFailure() {
            var uncovered = new Defer(ReplanFixtures.judgment(),
                    new Revision(allKeptBut(ReplanFixtures.changed(outline, 3, Change.REMOVED)), List.of(), null),
                    List.of());

            var refused = assertInstanceOf(Refused.class,
                    accept(acceptInput(uncovered).build(), ReplanFixtures.nicePorts()), "the accept is refused");

            assertAll(
                    () -> assertTrue(refused.detail().contains("AC-3"), "the finding names the criterion"),
                    () -> assertTrue(plan.status().queued().isEmpty(), "no revision is queued by it"));
        }

        @Test
        @DisplayName("is refused conflict while another revision of the plan is queued, from any chat")
        void refusedWhileQueued() {
            var first = queue(amending());
            var sameChat = acceptInput(amending()).turnId(turnId + "-next").build();
            var otherChat = acceptInput(amending()).chatId(CoreGenerators.chatIds().next().value()).build();

            var again = assertInstanceOf(Refused.class, accept(sameChat, ReplanFixtures.nicePorts()),
                    "the same chat is refused");
            var other = assertInstanceOf(Refused.class, accept(otherChat, ReplanFixtures.nicePorts()),
                    "another chat is refused");

            assertAll(
                    () -> assertEquals("conflict", again.code(), "the same chat's accept is a conflict"),
                    () -> assertEquals("a revision is already queued", again.detail(),
                            "the finding names the queued revision"),
                    () -> assertEquals("conflict", other.code(), "the other chat's accept is a conflict"),
                    () -> assertEquals(first, plan.status().queued().orElseThrow(),
                            "the queued revision is unchanged"));
        }

        private static WorkflowStatus mergeStep(WorkflowStatus status, StepRecord.Outcome outcome,
                Firing.Outcome fired) {
            return status.toBuilder().phase(ReplanFixtures.FINALIZE).state("finalize.next-step")
                    .steps(Map.of("default:branch-cleanup", StepRecord.builder().outcome(outcome)
                            .firings(List.of(Firing.builder().firedAt(ReplanFixtures.AT).cause(Firing.Cause.FIRST)
                                    .queueTaskIds(List.of()).proposals(List.of()).outcome(fired).build())).build()))
                    .build();
        }

        // The phases, the states and the step are the contract of the State Catalogue.
        @Test
        @DisplayName("is refused lapsed where the caller saw the merge before the step record tells it")
        void refusedAfterAnObservedMerge() {
            var refused = assertInstanceOf(Refused.class,
                    accept(acceptInput(amending()).inWindow(false).build(),
                            ReplanFixtures.nicePorts()), "the accept after the merge is refused");

            assertAll(
                    () -> assertEquals("lapsed", refused.code(), "the accept names the lapse"),
                    () -> assertTrue(plan.status().queued().isEmpty(), "no revision is queued after the merge"));
        }

        static Stream<Arguments> outsideTheWindow() {
            UnaryOperator<WorkflowStatus> merged = status -> mergeStep(status, StepRecord.Outcome.DONE,
                    Firing.Outcome.DONE);
            UnaryOperator<WorkflowStatus> handedBack = status -> status.toBuilder().phase(ReplanFixtures.FINALIZE)
                    .state("finalize.hand-back").build();
            UnaryOperator<WorkflowStatus> outline = status -> status.toBuilder().phase("phase-3-outline")
                    .state("outline.deep").build();
            UnaryOperator<WorkflowStatus> ended = status -> status.toBuilder().phase("completed")
                    .state("completed").build();
            UnaryOperator<WorkflowStatus> behindTheHandBack = status -> status.toBuilder()
                    .phase(ReplanFixtures.FINALIZE).state("finalize.record-metrics").postRunOnly(true).build();
            UnaryOperator<WorkflowStatus> returned = status -> status.toBuilder().phase(ReplanFixtures.FINALIZE)
                    .state("finalize.next-step").postRunOnly(true).build();
            return Stream.of(arguments("the merge", merged), arguments("the hand-back", handedBack),
                    arguments("the hand-back, in the post-run band", behindTheHandBack),
                    arguments("its return, in the post-run band", returned),
                    arguments("the return to the outline", outline), arguments("the end", ended));
        }

        @ParameterizedTest(name = "after {0}")
        @MethodSource("outsideTheWindow")
        @DisplayName("is refused lapsed outside the window of a revision, and queues nothing")
        void refusedOutsideTheWindow(String left, UnaryOperator<WorkflowStatus> outside) {
            var input = acceptInput(amending()).build();
            plan.update(outside);

            var refused = assertInstanceOf(Refused.class, accept(input, ReplanFixtures.nicePorts()),
                    "the accept outside the window is refused");

            assertAll(left,
                    () -> assertEquals("lapsed", refused.code(), "the accept names the lapse"),
                    () -> assertTrue(plan.status().queued().isEmpty(), "no revision is queued by it"));
        }

        @Test
        @DisplayName("matched control: in finalize before the merge, with the merge step running, it is queued")
        void queuedInFinalizeBeforeTheMerge() {
            var input = acceptInput(amending()).build();
            plan.update(status -> mergeStep(status, StepRecord.Outcome.RUNNING, Firing.Outcome.RUNNING));

            assertInstanceOf(Queued.class, accept(input, ReplanFixtures.nicePorts()),
                    "the accept before the merge is queued");
        }

        @Test
        @DisplayName("of a plan that is not paused names the task its boundary follows")
        void runningPlanNamesItsBoundaryTask() {
            var input = acceptInput(amending()).boundaryTaskId(null).build();
            var ports = ReplanFixtures.nicePorts();

            assertThrows(IllegalArgumentException.class, () -> accept(input, ports),
                    "a running plan without a boundary task is a fault");
        }

        @Test
        @DisplayName("takes only an operator's revision")
        void operatorRevisionOnly() {
            var builder = acceptInput(amending()).guards(plan.guards(amending()));

            assertThrows(IllegalArgumentException.class, builder::build, "a task's guards are refused");
        }
    }

    @Nested
    @DisplayName("the boundary")
    class Boundary {

        private EpicQueueStore rows() throws IOException {
            var directory = base.resolve("epics").resolve("epic-chat");
            Files.createDirectories(directory);
            LockManager locks = createMock(LockManager.class);
            expect(locks.openTransaction()).andReturn(LockDoubles.holdingEverything()).anyTimes();
            replay(locks);
            return new EpicQueueStore(directory, LockKey.epic(base, ReplanFixtures.PROJECT, "epic-chat"), locks);
        }

        @Test
        @DisplayName("applies the queued revision: the operator's record, the report, the amendment, the epic told")
        void appliesWithEveryWrite() throws Exception {
            var submit = amending();
            var queued = queue(submit);
            var ports = ReplanFixtures.strictPorts();
            expect(ports.declaredFootprint().check(anyObject())).andReturn(Optional.empty());
            expect(ports.declaredFootprint().rederive(anyObject(ScopeTransaction.class), anyObject()))
                    .andReturn(Optional.empty());
            expect(ports.instanceVersions().compose(anyObject(ScopeTransaction.class), eq("RP-1"))).andReturn(2);
            Capture<AmendmentAppender.Draft> draft = newCapture();
            expect(ports.amendments().append(anyObject(ScopeTransaction.class), capture(draft))).andReturn(null);
            expect(ports.reports().report(eq(ReportKind.PLAN_REVISED),
                    eq(ReportFrom.plan(ReplanFixtures.PROJECT, PLAN)), anyObject(), anyObject(), anyObject()))
                    .andReturn(null);
            replay(ReplanFixtures.mocks(ports));
            EpicToldPort epic = createStrictMock(EpicToldPort.class);
            expect(epic.linkage(PLAN)).andReturn(EpicLinkage.State.ORCHESTRATED);
            expect(epic.appendMessage(eq(ReplanFixtures.AT),
                    eq(new MessageEvent.Sender(MessageEvent.Scope.PLAN, PLAN)), eq(MessageEvent.Kind.REVISED),
                    eq(submit.judgment().rationale()), anyString(), isNull())).andReturn(null);
            replay(epic);

            var applied = assertInstanceOf(Applied.class, boundary(boundaryInput(submit, queued).build(), ports,
                    told(new EpicPlanFollow(rows(), epic))), "the revision is applied");

            var stored = plan.status().replan("RP-1").orElseThrow();
            assertAll(
                    () -> assertEquals(DecidedBy.OPERATOR, stored.decidedBy(), "the operator decided"),
                    () -> assertTrue(stored.judgedTrigger().isEmpty(), "the record carries no trigger"),
                    () -> assertEquals(chat, stored.chat(), "the record names the chat that produced it"),
                    () -> assertFalse(stored.charged(), "the re-plan budget is untouched"),
                    () -> assertEquals(stored, applied.revised().replan(), "the stored record is returned"),
                    () -> assertEquals(DeciderKind.OPERATOR, draft.getValue().source(),
                            "the amendment is the operator's"),
                    () -> assertEquals(2, plan.outlineStore().current().revision(), "the outline is revised"),
                    () -> assertEquals(4, plan.storedTasks().size(), "the new task is stored"),
                    () -> assertTrue(plan.status().queued().isEmpty(), "the apply clears queued_revision"),
                    () -> assertNull(applied.withdrawnDecision(), "no decision is withdrawn"));
            verify(ReplanFixtures.mocks(ports));
            verify(epic);
        }

        @Test
        @DisplayName("tells the epic after the commit: a boundary that is rolled back tells nothing")
        void rolledBackBoundaryTellsNothing() {
            var submit = amending();
            var queued = queue(submit);
            PlanFollow follow = createStrictMock(PlanFollow.class);
            replay(follow);

            assertThrows(IllegalStateException.class, () -> plan.committed(transaction -> {
                PlanChatApply.boundary(plan.scope(), transaction, boundaryInput(submit, queued).build(),
                        ReplanFixtures.nicePorts(), told(follow));
                throw new IllegalStateException("the call ends before its commit");
            }), "the call ends without a commit");

            verify(follow);
        }

        @Test
        @DisplayName("a commit that fails tells the epic nothing, and the retried boundary tells it exactly once")
        void retriedBoundaryTellsOnce() {
            var submit = amending();
            var queued = queue(submit);
            var input = boundaryInput(submit, queued).build();
            PlanFollow follow = createStrictMock(PlanFollow.class);
            replay(follow);
            StepHook hook = createMock(StepHook.class);
            hook.after(eq(ScopeTransaction.Step.STAGE), anyInt());
            expectLastCall().andThrow(new IllegalStateException("the commit fails"));
            replay(hook);
            var failing = ScopeTransaction.open(LockDoubles.holdingEverything(), plan.scope(), event -> {
                // no audit record is owed by the apply
            }, Clock.fixed(ReplanFixtures.AT, ZoneOffset.UTC), hook);
            assertInstanceOf(Applied.class, PlanChatApply.boundary(plan.scope(), failing, input,
                    ReplanFixtures.nicePorts(), told(follow)), "the boundary staged the revision");
            assertThrows(IllegalStateException.class, failing::commit, "the commit of the boundary fails");
            verify(follow);
            var afterTheFailure = plan.status();
            PlanFollow retried = createStrictMock(PlanFollow.class);
            retried.onRevision(eq(PLAN), eq(submit.judgment().rationale()), anyString(), anyObject(), anyObject());
            replay(retried);

            assertInstanceOf(Applied.class, boundary(input, ReplanFixtures.nicePorts(), told(retried)),
                    "the retried boundary applies the revision");

            assertAll(
                    () -> assertEquals(queued, afterTheFailure.queued().orElseThrow(),
                            "the failed commit leaves the revision queued"),
                    () -> assertInstanceOf(Refused.class, boundary(input, ReplanFixtures.nicePorts(), told(retried)),
                            "a third boundary applies nothing"),
                    () -> assertEquals(1, plan.status().replans().size(), "one record is written"));
            verify(retried);
        }

        @Test
        @DisplayName("reads the merge from the plan's status too: a caller that missed it applies nothing")
        void lapsesWhereTheStatusSaysMerged() {
            var submit = amending();
            var queued = queue(submit);
            var input = boundaryInput(submit, queued).build();
            plan.update(status -> status.toBuilder().phase(ReplanFixtures.FINALIZE).state("finalize.hand-back")
                    .build());
            var boundary = untouched();

            assertInstanceOf(Lapsed.class, boundary(input, ReplanFixtures.strictPortsReplayed(), boundary),
                    "the revision lapses with the plan's own status");

            assertTrue(plan.status().queued().isEmpty(), "the lapse clears queued_revision");
            verify(boundary.follow(), boundary.decisions());
        }

        // The states are those of the post-run band in the State Catalogue.
        @ParameterizedTest(name = "at {0}")
        @ValueSource(strings = {"finalize.next-step", "finalize.record-metrics"})
        @DisplayName("lapses for a plan that was handed back or returned and stands in the post-run band: the "
                + "apply is not reached and nothing re-enters execute")
        void lapsesInThePostRunBand(String state) {
            var submit = amending();
            var queued = queue(submit);
            var input = boundaryInput(submit, queued).build();
            plan.update(status -> status.toBuilder().phase(ReplanFixtures.FINALIZE).state(state).postRunOnly(true)
                    .build());
            var boundary = untouched();

            assertInstanceOf(Lapsed.class, boundary(input, ReplanFixtures.strictPortsReplayed(), boundary),
                    "the revision lapses behind the hand-back");

            assertAll(
                    () -> assertTrue(plan.status().queued().isEmpty(), "the lapse clears queued_revision"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no re-planning record is written"),
                    () -> assertEquals(state, plan.status().state(), "the plan stays in the post-run band"));
            verify(boundary.follow(), boundary.decisions());
        }

        @Test
        @DisplayName("lapsed wins where the revision would be refused as well")
        void lapsedWinsOverRefused() {
            var submit = amending();
            var queued = queue(submit);
            plan.infeasible("TASK-003");

            assertInstanceOf(Lapsed.class, boundary(boundaryInput(submit, queued).inWindow(false).build(),
                    ReplanFixtures.nicePorts(), untouched()), "the closed window comes before the guards");
        }

        @Test
        @DisplayName("matched control: a plan no live epic started appends nothing to an epic")
        void detachedPlanAppendsNothing() throws Exception {
            var submit = amending();
            var queued = queue(submit);
            EpicToldPort epic = createStrictMock(EpicToldPort.class);
            expect(epic.linkage(PLAN)).andReturn(EpicLinkage.State.DETACHED);
            replay(epic);

            assertInstanceOf(Applied.class, boundary(boundaryInput(submit, queued).build(),
                    ReplanFixtures.nicePorts(), told(new EpicPlanFollow(rows(), epic))), "the revision is applied");

            verify(epic);
            assertEquals(1, plan.status().replans().size(), "the plan's own record is written");
        }

        @Test
        @DisplayName("checks the same revision again against the plan as it is then: refused, the queue cleared")
        void refusedAtTheBoundaryClearsTheQueue() {
            var submit = amending();
            var queued = queue(submit);
            plan.infeasible("TASK-003");
            var boundary = untouched();

            var refused = assertInstanceOf(Refused.class,
                    boundary(boundaryInput(submit, queued).build(), ReplanFixtures.nicePorts(), boundary),
                    "the revision is refused at its boundary");

            assertAll(
                    () -> assertTrue(refused.detail().contains("TASK-003"),
                            "the finding names the task that changed"),
                    () -> assertTrue(plan.status().queued().isEmpty(), "the refusal clears queued_revision"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written"),
                    () -> assertEquals(1, plan.outlineStore().current().revision(), "the outline is unchanged"));
            verify(boundary.follow(), boundary.decisions());
        }

        @Test
        @DisplayName("matched control: the same revision against the unchanged plan is applied")
        void appliedWhereThePlanDidNotChange() {
            var submit = amending();
            var queued = queue(submit);

            var applied = boundary(boundaryInput(submit, queued).build(), ReplanFixtures.nicePorts(),
                    told(anyFollow()));

            assertInstanceOf(Applied.class, applied, "the unchanged plan takes the revision");
        }

        @Test
        @DisplayName("lets the revision lapse where the plan left the window, changing nothing else")
        void lapsesOutsideTheWindow() {
            var submit = amending();
            var queued = queue(submit);
            var boundary = untouched();

            var lapsed = assertInstanceOf(Lapsed.class, boundary(boundaryInput(submit, queued).inWindow(false).build(),
                    ReplanFixtures.strictPortsReplayed(), boundary), "the queued revision lapses");

            assertAll(
                    () -> assertEquals(queued, lapsed.queued(), "the lapsed revision is the queued one"),
                    () -> assertTrue(plan.status().queued().isEmpty(), "the lapse clears queued_revision"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written"));
            verify(boundary.follow(), boundary.decisions());
        }

        @Test
        @DisplayName("applies a revision once: a second boundary finds nothing queued and changes nothing")
        void appliedOnce() {
            var submit = amending();
            var queued = queue(submit);
            var input = boundaryInput(submit, queued).build();
            assertInstanceOf(Applied.class, boundary(input, ReplanFixtures.nicePorts(), told(anyFollow())),
                    "the revision is applied");
            var after = plan.status();
            var boundary = untouched();

            var second = assertInstanceOf(Refused.class, boundary(input, ReplanFixtures.nicePorts(), boundary),
                    "the second boundary is refused");

            assertAll(
                    () -> assertEquals("revision_not_queued", second.check(), "nothing is queued any more"),
                    () -> assertEquals(after.replans(), plan.status().replans(), "no second record is written"),
                    () -> assertEquals(2, plan.outlineStore().current().revision(), "the outline is revised once"));
            verify(boundary.follow(), boundary.decisions());
        }

        @Test
        @DisplayName("takes only the queued revision of a chat")
        void chatApplyOnly() {
            var builder = BoundaryInput.builder().inWindow(true).reason("a reason")
                    .apply(ReplanApply.ApplyInput.builder().projectId(ReplanFixtures.PROJECT).planId(PLAN)
                            .phase(ReplanFixtures.EXECUTE).guards(plan.guards(amending())).replanId("RP-1")
                            .taskId("TASK-001").build());

            assertThrows(IllegalArgumentException.class, builder::build, "a task's apply is no chat apply");
        }
    }

    @Nested
    @DisplayName("the chat of a decision of the plan")
    class DecisionChat {

        private ChatSubject.Decision decision() {
            return ChatSubject.Decision.builder().decisionId("D-0007").subject(new ChatSubject.Plan(PLAN))
                    .raiser(ChatSubject.Raiser.SERVER_RULE).build();
        }

        @Test
        @DisplayName("queues its revision with the subject kind decision, and applies nothing at the accept")
        void queuesWithTheDecisionAsSubject() {
            var queued = assertInstanceOf(Queued.class,
                    accept(acceptInput(amending()).subject(decision()).build(), ReplanFixtures.nicePorts()),
                    "the revision is queued").queued();

            assertAll(
                    () -> assertEquals(QueuedRevision.SubjectKind.DECISION, queued.subject().kind(),
                            "the subject is the decision"),
                    () -> assertEquals("D-0007", queued.subject().id(), "the subject names the decision"),
                    () -> assertEquals(PLAN, PlanChatApply.planId(decision()), "the revision is the plan's"),
                    () -> assertEquals(1, plan.outlineStore().current().revision(),
                            "the chat applies nothing itself"),
                    () -> assertEquals(3, plan.storedTasks().size(), "the plan's tasks are not touched"));
        }

        @Test
        @DisplayName("is refused conflict while another revision of the plan is queued")
        void refusedWhileAnotherIsQueued() {
            queue(amending());

            var refused = assertInstanceOf(Refused.class,
                    accept(acceptInput(amending()).subject(decision())
                            .chatId(CoreGenerators.chatIds().next().value()).build(), ReplanFixtures.nicePorts()),
                    "the decision chat's accept is refused");

            assertAll(
                    () -> assertEquals(PlanChatApply.CONFLICT, refused.code(), "the accept is a conflict"),
                    () -> assertEquals(ProposalWindow.ALREADY_QUEUED, refused.detail(),
                            "the finding names the queued revision"));
        }

        @Test
        @DisplayName("a plan waiting on the decision with no task running applies at that wait; a revision that "
                + "removes the asking task closes the decision withdrawn")
        void waitIsTheBoundaryAndTheDecisionIsWithdrawn() {
            var submit = removingThird();
            var queued = assertInstanceOf(Queued.class, accept(acceptInput(submit).subject(decision())
                    .boundaryTaskId("TASK-003").build(), ReplanFixtures.nicePorts()), "the revision is queued")
                    .queued();
            DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
            decisions.closeWithdrawn(anyObject(ScopeTransaction.class), eq("D-0007"), eq("removed_by_revision"),
                    eq("TASK-003"));
            decisions.withdrawWaitingTask("TASK-003");
            replay(decisions);

            var applied = assertInstanceOf(Applied.class, boundary(boundaryInput(submit, queued)
                            .waiting(new AskedDecision("D-0007", "TASK-003", true)).build(), ReplanFixtures.nicePorts(),
                    new BoundaryPorts(anyFollow(), decisions)), "the revision is applied at the wait");

            verify(decisions);
            assertAll(
                    () -> assertEquals("D-0007", applied.withdrawnDecision(), "the decision is withdrawn"),
                    () -> assertEquals(List.of("TASK-003"), applied.revised().removedTaskIds(),
                            "the asking task is removed"),
                    () -> assertTrue(plan.status().queued().isEmpty(), "the wait was the boundary"));
        }

        @Test
        @DisplayName("matched control: a revision that keeps the asking task leaves the decision open")
        void decisionStaysOpen() {
            var submit = amending();
            var queued = assertInstanceOf(Queued.class, accept(acceptInput(submit).subject(decision())
                    .boundaryTaskId("TASK-003").build(), ReplanFixtures.nicePorts()), "the revision is queued")
                    .queued();
            DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
            replay(decisions);

            var applied = assertInstanceOf(Applied.class, boundary(boundaryInput(submit, queued)
                            .waiting(new AskedDecision("D-0007", "TASK-003", false)).build(), ReplanFixtures.nicePorts(),
                    new BoundaryPorts(anyFollow(), decisions)), "the revision is applied at the wait");

            verify(decisions);
            assertNull(applied.withdrawnDecision(), "the decision stays open");
        }

        @Test
        @DisplayName("a held task the revision keeps is withdrawn at the wait, and its decision stays open")
        void heldTaskIsWithdrawnWhereItIsKept() {
            var submit = amending();
            var queued = assertInstanceOf(Queued.class, accept(acceptInput(submit).subject(decision())
                    .boundaryTaskId("TASK-003").build(), ReplanFixtures.nicePorts()), "the revision is queued")
                    .queued();
            DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
            decisions.withdrawWaitingTask("TASK-003");
            replay(decisions);

            var applied = assertInstanceOf(Applied.class, boundary(boundaryInput(submit, queued)
                            .waiting(new AskedDecision("D-0007", "TASK-003", true)).build(), ReplanFixtures.nicePorts(),
                    new BoundaryPorts(anyFollow(), decisions)), "the revision is applied at the wait");

            verify(decisions);
            assertAll(
                    () -> assertNull(applied.withdrawnDecision(), "the decision stays open"),
                    () -> assertTrue(applied.revised().removedTaskIds().isEmpty(), "the asking task is kept"));
        }

        @Test
        @DisplayName("a removed task that ended with its question holds nothing: only its decision is closed")
        void endedAskingTaskIsNotWithdrawn() {
            var submit = removingThird();
            var queued = queue(submit);
            DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
            decisions.closeWithdrawn(anyObject(ScopeTransaction.class), eq("D-0007"), eq("removed_by_revision"),
                    eq("TASK-003"));
            replay(decisions);

            var applied = assertInstanceOf(Applied.class, boundary(boundaryInput(submit, queued)
                            .waiting(new AskedDecision("D-0007", "TASK-003", false)).build(), ReplanFixtures.nicePorts(),
                    new BoundaryPorts(anyFollow(), decisions)), "the revision is applied at the wait");

            verify(decisions);
            assertEquals("D-0007", applied.withdrawnDecision(), "the decision is withdrawn");
        }

        @Test
        @DisplayName("a revision refused at the wait withdraws no held task")
        void refusedRevisionTouchesNoHeldTask() {
            var submit = amending();
            var queued = queue(submit);
            plan.infeasible("TASK-003");
            var untouched = untouched();

            assertInstanceOf(Refused.class, boundary(boundaryInput(submit, queued)
                            .waiting(new AskedDecision("D-0007", "TASK-003", true)).build(), ReplanFixtures.nicePorts(),
                    untouched), "the revision is refused at the wait");

            verify(untouched.follow(), untouched.decisions());
        }

        @Test
        @DisplayName("a decision a state asked is never withdrawn by a removed task")
        void stateAskedDecisionStaysOpen() {
            var submit = removingThird();
            var queued = queue(submit);
            DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
            replay(decisions);

            var applied = assertInstanceOf(Applied.class, boundary(boundaryInput(submit, queued)
                            .waiting(new AskedDecision("D-0007", null, false)).build(), ReplanFixtures.nicePorts(),
                    new BoundaryPorts(anyFollow(), decisions)), "the revision is applied");

            verify(decisions);
            assertNull(applied.withdrawnDecision(), "no task asked, none is withdrawn");
        }

        @ParameterizedTest(name = "the chat of a decision: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("the queued revision survives a restart: a new store reads it, and the boundary applies it")
        void survivesARestart(boolean ofADecision) {
            var submit = amending();
            var subject = ofADecision ? decision() : new ChatSubject.Plan(PLAN);
            var queued = assertInstanceOf(Queued.class,
                    accept(acceptInput(submit).subject(subject).build(), ReplanFixtures.nicePorts()),
                    "the revision is queued").queued();

            var restarted = JournalScope.plan(base, ReplanFixtures.PROJECT, PLAN);
            var read = new WorkflowStatusStore(restarted).read().orElseThrow();

            assertEquals(queued, read.queued().orElseThrow(), "the restarted runtime reads the revision");
            assertInstanceOf(Applied.class, boundary(boundaryInput(submit, read.queued().orElseThrow()).build(),
                    ReplanFixtures.nicePorts(), told(anyFollow())), "the boundary after the restart applies it");
        }

        @Test
        @DisplayName("a chat of another subject proposes no revision of a plan")
        void otherSubjectsAreRefused() {
            var epic = new ChatSubject.Epic("epic-chat");
            var workspaceDecision = ChatSubject.Decision.builder().decisionId("D-0001")
                    .raiser(ChatSubject.Raiser.SETUP_WORKFLOW).build();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> PlanChatApply.subject(epic),
                            "an epic's chat revises no plan"),
                    () -> assertThrows(IllegalArgumentException.class, () -> PlanChatApply.planId(workspaceDecision),
                            "a workspace decision has no plan"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new AskedDecision("D-0001", null, true),
                            "a held task is named"));
        }
    }

    // The task and decision ids are the wire format of the plan fixture.
    @Nested
    @DisplayName("the withdrawal of a held task")
    class HeldTaskWithdrawal {

        private BoundaryInput waitingHeld(Submit submit, QueuedRevision queued) {
            return boundaryInput(submit, queued).waiting(new AskedDecision("D-0007", "TASK-003", true)).build();
        }

        @Test
        @DisplayName("a boundary that is rolled back withdraws no held task")
        void rolledBackBoundaryWithdrawsNothing() {
            var submit = amending();
            var input = waitingHeld(submit, queue(submit));
            DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
            replay(decisions);

            assertThrows(IllegalStateException.class, () -> plan.committed(transaction -> {
                PlanChatApply.boundary(plan.scope(), transaction, input, ReplanFixtures.nicePorts(),
                        new BoundaryPorts(anyFollow(), decisions));
                throw new IllegalStateException("the call ends before its commit");
            }), "the call ends without a commit");

            verify(decisions);
        }

        @Test
        @DisplayName("a commit that fails leaves the held task held, and the retried boundary withdraws it once")
        void failedCommitLeavesTheTaskHeld() {
            var submit = amending();
            var input = waitingHeld(submit, queue(submit));
            DecisionWaitPort untouched = createStrictMock(DecisionWaitPort.class);
            replay(untouched);
            StepHook hook = createMock(StepHook.class);
            hook.after(eq(ScopeTransaction.Step.STAGE), anyInt());
            expectLastCall().andThrow(new IllegalStateException("the commit fails"));
            replay(hook);
            var failing = ScopeTransaction.open(LockDoubles.holdingEverything(), plan.scope(), event -> {
                // no audit record is owed by the apply
            }, Clock.fixed(ReplanFixtures.AT, ZoneOffset.UTC), hook);
            assertInstanceOf(Applied.class, PlanChatApply.boundary(plan.scope(), failing, input,
                            ReplanFixtures.nicePorts(), new BoundaryPorts(anyFollow(), untouched)),
                    "the boundary staged the revision");
            assertThrows(IllegalStateException.class, failing::commit, "the commit of the boundary fails");
            verify(untouched);
            DecisionWaitPort retried = createStrictMock(DecisionWaitPort.class);
            retried.withdrawWaitingTask("TASK-003");
            replay(retried);

            assertInstanceOf(Applied.class, boundary(input, ReplanFixtures.nicePorts(),
                    new BoundaryPorts(anyFollow(), retried)), "the retried boundary applies the revision");

            verify(retried);
        }

        @Test
        @DisplayName("the decision of a removed task is closed inside the transaction, its task withdrawn behind it")
        void decisionClosedInsideAndTaskWithdrawnBehind() {
            var submit = removingThird();
            var input = waitingHeld(submit, queue(submit));
            var order = new ArrayList<String>();
            DecisionWaitPort decisions = createMock(DecisionWaitPort.class);
            decisions.closeWithdrawn(anyObject(ScopeTransaction.class), eq("D-0007"), eq("removed_by_revision"),
                    eq("TASK-003"));
            expectLastCall().andAnswer(() -> {
                order.add("closed");
                return null;
            });
            decisions.withdrawWaitingTask("TASK-003");
            expectLastCall().andAnswer(() -> {
                order.add("withdrawn");
                return null;
            });
            replay(decisions);

            plan.committed(transaction -> {
                PlanChatApply.boundary(plan.scope(), transaction, input, ReplanFixtures.nicePorts(),
                        new BoundaryPorts(anyFollow(), decisions));
                order.add("staged");
                return null;
            });

            verify(decisions);
            assertEquals(List.of("closed", "staged", "withdrawn"), order, "the queue is written after the commit");
        }

        @Test
        @DisplayName("a report that throws behind the commit does not skip the withdrawal")
        void aThrowingReportDoesNotSkipTheWithdrawal() {
            var submit = amending();
            var input = waitingHeld(submit, queue(submit));
            ReportSink reports = createMock(ReportSink.class);
            expect(reports.report(eq(ReportKind.PLAN_REVISED), anyObject(), anyObject(), anyObject(), anyString()))
                    .andThrow(new IllegalStateException("the report fails"));
            replay(reports);
            var nice = ReplanFixtures.nicePorts();
            var ports = new ReplanPorts(nice.decisionLog(), nice.amendments(), nice.declaredFootprint(), nice.gaps(),
                    nice.instanceVersions(), nice.waitRows(), reports);
            DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
            decisions.withdrawWaitingTask("TASK-003");
            replay(decisions);
            var boundaryPorts = new BoundaryPorts(anyFollow(), decisions);

            assertThrows(IllegalStateException.class, () -> boundary(input, ports, boundaryPorts),
                    "the failure of the report reaches the caller");

            verify(decisions, reports);
            assertEquals(1, plan.status().replans().size(), "the revision is applied all the same");
        }

        @Test
        @DisplayName("a notice to the epic that throws behind the commit does not skip the withdrawal")
        void aThrowingNoticeDoesNotSkipTheWithdrawal() {
            var submit = amending();
            var input = waitingHeld(submit, queue(submit));
            PlanFollow follow = createMock(PlanFollow.class);
            follow.onRevision(anyString(), anyString(), anyString(), anyObject(), anyObject());
            expectLastCall().andThrow(new IllegalStateException("the notice fails"));
            replay(follow);
            DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
            decisions.withdrawWaitingTask("TASK-003");
            replay(decisions);
            var boundaryPorts = new BoundaryPorts(follow, decisions);
            var ports = ReplanFixtures.nicePorts();

            assertThrows(IllegalStateException.class, () -> boundary(input, ports, boundaryPorts),
                    "the failure of the notice reaches the caller");

            verify(decisions, follow);
        }

        @Test
        @DisplayName("control: a revision refused at the boundary withdraws no waiting task")
        void aRefusedRevisionWithdrawsNothing() {
            var uncovered = new Defer(ReplanFixtures.judgment(),
                    new Revision(allKeptBut(ReplanFixtures.changed(outline, 3, Change.REMOVED)), List.of(), null),
                    List.of());
            var queued = queue(amending());
            DecisionWaitPort decisions = createStrictMock(DecisionWaitPort.class);
            replay(decisions);

            var refused = boundary(waitingHeld(uncovered, queued), ReplanFixtures.nicePorts(),
                    new BoundaryPorts(anyFollow(), decisions));

            verify(decisions);
            assertInstanceOf(Refused.class, refused, "the boundary refuses the revision");
        }

        @Test
        @DisplayName("the recovery reads the revision from the plan's own record: the last one the operator decided")
        void lastRevisionIsThePlansOwnRecord() {
            var before = PlanChatApply.lastRevision(plan.status());
            var submit = amending();
            var queued = queue(submit);
            assertInstanceOf(Applied.class, boundary(boundaryInput(submit, queued).build(),
                    ReplanFixtures.nicePorts(), told(anyFollow())), "the revision is applied");
            var applied = plan.status();
            var ofATask = CoreGenerators.replanRecords().next(DecidedBy.TASK);
            var followed = applied.toBuilder().replans(List.of(applied.replans().getFirst(), ofATask)).build();

            assertAll(
                    () -> assertTrue(before.isEmpty(), "a plan no chat revised owes no withdrawal"),
                    () -> assertEquals(Optional.of(applied.replans().getFirst().recordedAt()),
                            PlanChatApply.lastRevision(applied), "the applied revision names its instant"),
                    () -> assertEquals(Optional.of(applied.replans().getFirst().recordedAt()),
                            PlanChatApply.lastRevision(followed), "a later record of a task is not a revision"),
                    () -> assertTrue(PlanChatApply.lastRevision(applied.toBuilder().replans(List.of(ofATask))
                            .build()).isEmpty(), "a re-planning of a task owes no withdrawal"));
        }
    }

    @Nested
    @DisplayName("the change of the plan's intent")
    class IntentChange {

        private IntentRevision.Change narrowed() {
            return IntentRevision.Change.builder().judgment(ReplanFixtures.judgment())
                    .deliverables(allKeptBut(ReplanFixtures.changed(outline, 3, Change.REMOVED)))
                    .newTasks(List.of()).revisedIntent(intentWithout("AC-3")).followUpTitle("The third criterion")
                    .followUpScope("What the narrowed intent leaves out").build();
        }

        @Test
        @DisplayName("accepted and applied, yields the next revision of the intent record, without a trigger or charge")
        void appliedAsTheNextIntentRevision() {
            var proposed = assertInstanceOf(IntentRevision.Revised.class, IntentRevision.propose(narrowed()),
                    "a revision is proposed");
            var submit = proposed.submit();
            var queued = queue(submit);

            assertInstanceOf(Applied.class, boundary(boundaryInput(submit, queued).build(),
                    ReplanFixtures.nicePorts(), told(anyFollow())), "the revision is applied");

            var stored = plan.status().replans().getFirst();
            assertAll(
                    () -> assertEquals(2, plan.intentStore().current().revision(),
                            "the intent record has its next revision"),
                    () -> assertEquals(submit.revised().orElseThrow().revisedIntent(),
                            plan.intentStore().current().intentRecord(), "the stored intent is the revised one"),
                    () -> assertTrue(stored.judgedTrigger().isEmpty(), "the record carries no trigger"),
                    () -> assertEquals(DecidedBy.OPERATOR, stored.decidedBy(), "the operator decided"),
                    () -> assertFalse(stored.charged(), "the plan's budget is unchanged"));
        }

        @Test
        @DisplayName("a revised intent whose Satisfies coverage the revised outline misses is refused at the accept")
        void coverageIsChecked() {
            var keepsCriterion = narrowed().toBuilder()
                    .revisedIntent(plan.intentStore().current().intentRecord()).build();
            var proposed = assertInstanceOf(IntentRevision.Revised.class, IntentRevision.propose(keepsCriterion),
                    "a revision is proposed");

            var refused = assertInstanceOf(Refused.class,
                    accept(acceptInput(proposed.submit()).build(), ReplanFixtures.nicePorts()),
                    "the accept is refused");

            assertAll(
                    () -> assertTrue(refused.detail().contains("AC-3"), "the uncovered criterion is named"),
                    () -> assertEquals(1, plan.intentStore().current().revision(), "the intent is unchanged"));
        }

        @Test
        @DisplayName("a change outside the surface is a follow-up proposal and changes neither plan nor budget")
        void outsideTheSurfaceChangesNothing() {
            var proposed = IntentRevision.propose(narrowed().toBuilder()
                    .deliverables(allKeptBut(ReplanFixtures.changed(outline, 3, Change.AMENDED)))
                    .surface(path -> !path.endsWith("Fixture3.java")).build());

            assertAll(
                    () -> assertInstanceOf(IntentRevision.FollowUp.class, proposed, "a follow-up is proposed"),
                    () -> assertTrue(plan.status().replans().isEmpty(), "no record is written or charged"),
                    () -> assertEquals(1, plan.intentStore().current().revision(), "the intent is unchanged"));
        }
    }

    @Nested
    @DisplayName("an accept of a proposal made against an older plan")
    class OlderPlan {

        @BeforeEach
        void composeThreeVersions() {
            plan.committed(transaction -> {
                new WorkflowStatusStore(plan.scope()).update(transaction,
                        status -> status.toBuilder().instanceVersion(3).build());
                return null;
            });
        }

        private Refused refused(ProposalBase made) {
            return assertInstanceOf(Refused.class, accept(acceptInput(amending()).base(made).build(),
                    ReplanFixtures.nicePorts()), "the accept is refused");
        }

        @Test
        @DisplayName("is refused conflict with the version in force, and queues nothing")
        void olderInstanceVersion() {
            var now = base();
            var version = Objects.requireNonNull(now.instanceVersion());

            var refused = refused(new ProposalBase(version - 1, now.outlineRevision()));

            assertAll(
                    () -> assertEquals("conflict", refused.code(), "the refusal is a conflict"),
                    () -> assertEquals("plan_changed", refused.check(), "the check names the changed plan"),
                    () -> assertEquals(new Finding(Finding.Key.CHANGED_SINCE, version.toString()), refused.finding(),
                            "the finding names the version in force"),
                    () -> assertEquals(Optional.empty(), plan.status().queued(), "the plan queues no revision"));
        }

        @Test
        @DisplayName("is refused conflict also when only the outline was revised, without a new composition")
        void olderOutlineRevision() {
            var now = base();

            var refused = refused(new ProposalBase(now.instanceVersion(), now.outlineRevision() - 1));

            assertAll(
                    () -> assertEquals("conflict", refused.code(), "the refusal is a conflict"),
                    () -> assertEquals(Finding.Key.CHANGED_SINCE, refused.finding().key(),
                            "the finding says the plan changed"));
        }

        @Test
        @DisplayName("matched control: made against the plan as it is, the same revision is queued")
        void currentPlanIsQueued() {
            assertInstanceOf(Queued.class, accept(acceptInput(amending()).build(), ReplanFixtures.nicePorts()),
                    "the revision is queued");
        }
    }
}
