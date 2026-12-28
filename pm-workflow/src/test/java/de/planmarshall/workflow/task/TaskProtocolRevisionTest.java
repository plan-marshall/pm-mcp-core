/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Continuation;
import de.planmarshall.core.queue.QueueTaskRecord.ContinuationForm;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.ReplanRecord.Change;
import de.planmarshall.core.store.ReplanRecord.DecidedBy;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.chat.PlanChatApply;
import de.planmarshall.workflow.chat.ProposalBase;
import de.planmarshall.workflow.engine.ReplanActions.Reintegrate;
import de.planmarshall.workflow.engine.ReplanActions.RevisedDeliverable;
import de.planmarshall.workflow.engine.ReplanActions.Revision;
import de.planmarshall.workflow.engine.ReplanApply;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.epic.PlanFollow;
import de.planmarshall.workflow.hypermedia.AnswerFact;
import de.planmarshall.workflow.hypermedia.Answers;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.question.ResumeGate;

/**
 * The withdrawal of a held task for an applied revision of its plan, on real queue records (Phase Workflows § Revision
 * from a Chat; ADR workflow-chat/005). The queue task and question ids and the reason {@code plan_revised} are the
 * wire format of the queue task record.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Task protocol withdrawal for a revision")
class TaskProtocolRevisionTest {

    private static final String TASK = "qt-0000000000000001";

    private static final String OTHER = "qt-0000000000000002";

    private static final String QUESTION = "Q-001";

    /** The harness version and the head of the suspension, in the formats of the queue record. */
    private static final String HARNESS = "1.5.0";

    private static final String HEAD = "c".repeat(40);

    /** The task is offered at {@link TaskFixtures#AT}; the revision is recorded behind that offer. */
    private static final Instant REVISED_AT = TaskFixtures.AT.plusSeconds(60);

    private static final Instant RECOVERED_AT = TaskFixtures.AT.plusSeconds(120);

    @TempDir
    Path base;

    private TestLocks locks;

    private QueueStore queue;

    private TaskProtocol protocol;

    @BeforeEach
    void openTheQueue() {
        TaskFixtures.reseed();
        locks = new TestLocks();
        queue = QueueStore.ofProject(base, "project-a", locks);
        protocol = TaskProtocol.builder(queue, locks).build();
    }

    private QueueTaskRecord held(String queueTaskId) {
        queue.create(TaskFixtures.queued(queueTaskId, TaskFixtures.ROLE).build());
        var offered = TaskFixtures.task(protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION),
                TaskFixtures.AT));
        var executing = ((CallResult.Accepted) protocol.acknowledge(TaskFixtures.call(offered),
                TaskFixtures.AT.plusSeconds(1))).task();
        return ((CallResult.Accepted) protocol.hold(TaskFixtures.call(executing), new Continuation(QUESTION,
                        ContinuationForm.HOLD, TaskFixtures.AT.plusSeconds(600), null, null, null, null, null, null),
                TaskFixtures.AT.plusSeconds(2))).task();
    }

    /** A task that asked, held its envelope and was suspended with its session when the hold passed its limit. */
    private QueueTaskRecord suspended(String queueTaskId) {
        return ((CallResult.Accepted) protocol.suspend(TaskFixtures.call(held(queueTaskId)),
                TaskFixtures.continuation(), TaskFixtures.AT.plusSeconds(3))).task();
    }

    /** A protocol whose resume gate finds the suspension intact, so that only a withdrawal keeps a resume away. */
    private TaskProtocol resuming() {
        return TaskProtocol.builder(queue, locks)
                .resumeCurrent(_ -> Optional.of(new ResumeGate.Current(TaskFixtures.DIGEST, HARNESS, HEAD)))
                .suspendedHarnessVersions(_ -> Optional.of(HARNESS))
                .build();
    }

    private static List<String> ids(List<QueueTaskRecord> tasks) {
        return tasks.stream().map(QueueTaskRecord::queueTaskId).toList();
    }

    // The question and the label are fixture texts no assertion reads; the answer is one of the question's options.
    private static Answers answer() {
        return Answers.empty().plus(new AnswerFact(QUESTION, null, "Which option?",
                "option_" + Generators.letterStrings(1, 8).next().toLowerCase(Locale.ROOT), "Option",
                Generators.letterStrings(3, 20).next(), AnswerFact.Kind.CHOSEN));
    }

    private QueueTaskRecord stored(String queueTaskId) {
        return queue.read(queueTaskId).orElseThrow();
    }

    private Map<Path, String> files() {
        try (var paths = Files.walk(base)) {
            return paths.filter(Files::isRegularFile)
                    .collect(Collectors.toMap(path -> path, TaskProtocolRevisionTest::written));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String written(Path path) {
        try {
            return Files.getLastModifiedTime(path) + " " + Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("the act ends a held task asked with its question, an uncounted attempt and the reason plan_revised")
    void actEndsTheHeldTaskAsked() {
        var held = held(TASK);

        var withdrawn = protocol.withdrawForRevision(TASK, REVISED_AT);

        var closed = stored(TASK);
        assertAll(
                () -> assertEquals(Status.AWAITING_ANSWER, held.status(), "control: the task held its envelope"),
                () -> assertEquals(List.of(TASK), ids(withdrawn.withdrawn()), "the act answers the withdrawn task"),
                () -> assertTrue(withdrawn.complete(), "the act left no task it should withdraw"),
                () -> assertEquals(Status.CLOSED, closed.status(), "the stored record is closed"),
                () -> assertEquals(Outcome.ASKED, closed.outcome(), "the task ends with its question"),
                () -> assertEquals(QUESTION, closed.questionId(), "the question is kept on the record"),
                () -> assertEquals(FallbackReason.PLAN_REVISED, closed.continuation().fallbackReason(),
                        "the reason names the revision"),
                () -> assertNull(closed.lease(), "the lease of the held task is released"),
                () -> assertEquals(AttemptEnd.CLOSED, closed.currentAttempt().orElseThrow().end(),
                        "the attempt ends as closed"),
                () -> assertFalse(closed.currentAttempt().orElseThrow().counts(), "the attempt is not counted"),
                () -> assertEquals(REVISED_AT, closed.closedAt(), "the record closes at the withdrawal"));
    }

    @Test
    @DisplayName("the act ends a suspended task asked with its question and the reason plan_revised")
    void actEndsTheSuspendedTaskAsked() {
        var suspended = suspended(TASK);

        var withdrawn = protocol.withdrawForRevision(TASK, REVISED_AT);

        var closed = stored(TASK);
        assertAll(
                () -> assertEquals(Status.SUSPENDED, suspended.status(), "control: the task was suspended"),
                () -> assertEquals(List.of(TASK), ids(withdrawn.withdrawn()), "the act answers the withdrawn task"),
                () -> assertEquals(Status.CLOSED, closed.status(), "the stored record is closed"),
                () -> assertEquals(Outcome.ASKED, closed.outcome(), "the task ends with its question"),
                () -> assertEquals(QUESTION, closed.questionId(), "the question is kept on the record"),
                () -> assertEquals(FallbackReason.PLAN_REVISED, closed.continuation().fallbackReason(),
                        "the reason names the revision"),
                () -> assertNull(closed.continuation().sessionId(), "the session of the old envelope is dropped"),
                () -> assertEquals(AttemptEnd.SUSPENDED, closed.currentAttempt().orElseThrow().end(),
                        "the attempt keeps the end of its suspension"),
                () -> assertFalse(closed.currentAttempt().orElseThrow().counts(), "the attempt is not counted"));
    }

    // The content is no JSON document: the record of the delivered answer cannot be read (contract of the store).
    @Test
    @DisplayName("the act names a suspended task whose answer record is unreadable, as the recovery does")
    void actNamesWhatItLeft() throws Exception {
        suspended(TASK);
        Files.createDirectories(queue.directory());
        Files.writeString(queue.deliveredAnswerPath(TASK), "{ not a record");

        var left = protocol.withdrawForRevision(TASK, REVISED_AT);

        assertAll(
                () -> assertEquals(List.of(TASK), left.unreadable(), "the act names the task it left"),
                () -> assertTrue(left.withdrawn().isEmpty(), "the act withdraws no such task"),
                () -> assertFalse(left.complete(), "the withdrawal is not complete"),
                () -> assertEquals(Status.SUSPENDED, stored(TASK).status(), "the task stays suspended"));
    }

    @Test
    @DisplayName("the recovery withdraws a suspended task whose answer arrived; it is never resumed, and a second "
            + "recovery writes nothing")
    void recoveryWithdrawsTheSuspendedTaskBeforeItsResume() {
        suspended(TASK);
        var resuming = resuming();
        resuming.answer(TaskFixtures.planScope(), QUESTION, answer(), TaskFixtures.AT.plusSeconds(30));

        var first = resuming.withdrawRevised(TaskFixtures.planScope(), REVISED_AT, RECOVERED_AT);
        var afterTheFirst = files();
        var second = resuming.withdrawRevised(TaskFixtures.planScope(), REVISED_AT, RECOVERED_AT.plusSeconds(60));
        var afterTheSecond = files();
        var waited = resuming.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), RECOVERED_AT.plusSeconds(120));

        var closed = stored(TASK);
        assertAll(
                () -> assertEquals(List.of(TASK), ids(first.withdrawn()), "the recovery withdraws the suspension"),
                () -> assertEquals(Outcome.ASKED, closed.outcome(), "the task ends with its question"),
                () -> assertEquals(FallbackReason.PLAN_REVISED, closed.continuation().fallbackReason(),
                        "the reason names the revision"),
                () -> assertEquals(QUESTION, closed.questionId(), "the question is kept on the record"),
                () -> assertTrue(second.withdrawn().isEmpty(), "the second recovery withdraws nothing"),
                () -> assertEquals(afterTheFirst, afterTheSecond, "the second recovery writes no record"),
                () -> assertInstanceOf(WaitAnswer.WaitAgain.class, waited, "no session of the task is resumed"),
                () -> assertEquals(1, closed.attempts().size(), "the task got no further attempt"));
    }

    @Test
    @DisplayName("control: a suspended task offered behind the revision stays suspended")
    void recoveryLeavesASuspensionOfTheRevisedPlan() {
        suspended(TASK);
        var before = files();

        var offeredBehind = protocol.withdrawRevised(TaskFixtures.planScope(), TaskFixtures.AT, RECOVERED_AT);

        assertAll(
                () -> assertTrue(offeredBehind.withdrawn().isEmpty(), "an envelope of the revised plan stays"),
                () -> assertEquals(Status.SUSPENDED, stored(TASK).status(), "the task is still suspended"),
                () -> assertEquals(before, files(), "no queue record is written"));
    }

    // The task and decision ids of the plan are the wire format of the plan fixture.
    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a queue write that fails once behind the commit of the real boundary: the recovery before the "
            + "answer withdraws the task, the answer reaches no old task, and a task created behind it is offered")
    void recoveryBeforeTheAnswerMakesAFailedWithdrawalGood(@TempDir Path planBase) throws Exception {
        suspended(TASK);
        var plan = new ReplanFixtures(planBase);
        var outline = plan.outlineStore().current().outlineRecord();
        var revised = new ArrayList<RevisedDeliverable>();
        for (var deliverable : outline.deliverables()) {
            revised.add(deliverable.number() == 3 ? ReplanFixtures.changed(outline, 3, Change.AMENDED)
                    : ReplanFixtures.kept(outline, deliverable.number()));
        }
        var submit = new Reintegrate(ReplanFixtures.judgment(),
                new Revision(revised, List.of(ReplanFixtures.newTask("fix", 3, "TASK-003")), null),
                ReplanRecord.Reentry.EXECUTE);
        var guards = plan.guards(submit).toBuilder().operatorRevision(true).build();
        var chatId = CoreGenerators.chatIds().next().value();
        var queued = assertInstanceOf(PlanChatApply.Queued.class, plan.committed(transaction -> PlanChatApply.accept(
                plan.scope(), transaction, PlanChatApply.AcceptInput.builder().chatId(chatId).turnId("turn-one")
                        .subject(new ChatSubject.Plan(ReplanFixtures.PLAN))
                        .base(ProposalBase.of(plan.status(), plan.outlineStore())).guards(guards).taskId("TASK-001")
                        .intentContext(plan.context()).boundaryTaskId("TASK-003").inWindow(true).build(),
                ReplanFixtures.nicePorts())), "the revision is queued").queued();
        var input = PlanChatApply.BoundaryInput.builder().inWindow(true).reason(submit.judgment().rationale())
                .waiting(new PlanChatApply.AskedDecision("D-0007", "TASK-003", true))
                .apply(ReplanApply.ApplyInput.builder().projectId(ReplanFixtures.PROJECT).planId(ReplanFixtures.PLAN)
                        .phase(ReplanFixtures.EXECUTE).guards(guards)
                        .chat(CoreGenerators.replanRecords().next(DecidedBy.OPERATOR).chat()).queued(queued)
                        .taskId("TASK-001").intentContext(plan.context()).build())
                .build();
        PlanChatApply.DecisionWaitPort decisions = createMock(PlanChatApply.DecisionWaitPort.class);
        decisions.withdrawWaitingTask("TASK-003");
        expectLastCall().andAnswer(() -> {
            protocol.withdrawForRevision(TASK, REVISED_AT);
            return null;
        });
        PlanFollow follow = createNiceMock(PlanFollow.class);
        replay(decisions, follow);
        var writable = Files.getPosixFilePermissions(queue.directory());
        Files.setPosixFilePermissions(queue.directory(), PosixFilePermissions.fromString("r-xr-xr-x"));
        var locked = !Files.isWritable(queue.directory());
        PlanChatApply.AtBoundary applied;
        try {
            applied = plan.committed(transaction -> PlanChatApply.boundary(plan.scope(), transaction, input,
                    ReplanFixtures.nicePorts(), new PlanChatApply.BoundaryPorts(follow, decisions)));
        } finally {
            Files.setPosixFilePermissions(queue.directory(), writable);
        }
        assumeTrue(locked, "a privileged user writes the locked directory");
        var behindTheFailure = stored(TASK).status();
        var revisedAt = PlanChatApply.lastRevision(plan.status()).orElseThrow();
        var resuming = resuming();

        var recovery = resuming.withdrawRevised(TaskFixtures.planScope(), revisedAt, revisedAt.plusSeconds(60));
        var taken = resuming.answer(TaskFixtures.planScope(), QUESTION, answer(), revisedAt.plusSeconds(61));
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());
        var offered = resuming.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), revisedAt.plusSeconds(62));
        var again = resuming.withdrawRevised(TaskFixtures.planScope(), revisedAt, revisedAt.plusSeconds(63));

        verify(decisions);
        assertAll(
                () -> assertInstanceOf(PlanChatApply.Applied.class, applied, "the revision is applied"),
                () -> assertEquals(Status.SUSPENDED, behindTheFailure, "control: the failed write withdrew nothing"),
                () -> assertEquals(List.of(TASK), ids(recovery.withdrawn()), "the recovery withdraws the task"),
                () -> assertEquals(FallbackReason.PLAN_REVISED, stored(TASK).continuation().fallbackReason(),
                        "the reason names the revision"),
                () -> assertTrue(taken.isEmpty(), "the answer reaches no task of the old envelope"),
                () -> assertEquals(List.of(OTHER), TaskFixtures.offeredIds(offered), "a new task is offered"),
                () -> assertTrue(again.withdrawn().isEmpty(), "the task offered behind the revision stays"),
                () -> assertEquals(Status.OFFERED, stored(OTHER).status(), "the new task keeps its offer"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                CoreLogMessages.WARN.AFTER_COMMIT_ACTION_FAILED.resolveIdentifierString());
    }

    @Test
    @DisplayName("the act leaves a task that does not hold as it is and writes no record")
    void actLeavesATaskThatDoesNotHold() {
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        var before = files();

        var withdrawn = protocol.withdrawForRevision(TASK, REVISED_AT);

        assertAll(
                () -> assertTrue(withdrawn.withdrawn().isEmpty(), "a queued task is not withdrawn"),
                () -> assertEquals(before, files(), "no queue record is written"));
    }

    @Test
    @DisplayName("the recovery withdraws the held task a stop left behind the commit once; a second one changes nothing")
    void recoveryMakesTheWithdrawalGoodOnce() {
        held(TASK);

        var first = protocol.withdrawRevised(TaskFixtures.planScope(), REVISED_AT, RECOVERED_AT);
        var afterTheFirst = files();
        var second = protocol.withdrawRevised(TaskFixtures.planScope(), REVISED_AT, RECOVERED_AT.plusSeconds(60));

        assertAll(
                () -> assertEquals(List.of(TASK), first.withdrawn().stream().map(QueueTaskRecord::queueTaskId).toList(),
                        "the first recovery withdraws the task"),
                () -> assertEquals(FallbackReason.PLAN_REVISED, stored(TASK).continuation().fallbackReason(),
                        "the stored record names the revision"),
                () -> assertEquals(Outcome.ASKED, stored(TASK).outcome(), "the task ends with its question"),
                () -> assertTrue(first.complete(), "the first recovery is complete"),
                () -> assertTrue(second.withdrawn().isEmpty(), "the second recovery withdraws nothing"),
                () -> assertEquals(afterTheFirst, files(), "the second recovery writes no record"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.INFO,
                WorkflowLogMessages.INFO.WAITING_TASK_WITHDRAWN_FOR_REVISION.resolveIdentifierString());
    }

    @Test
    @DisplayName("the recovery before the restart sweep withdraws the held task, and the sweep leaves it closed")
    void recoveryBeforeTheRestartSweep() {
        held(TASK);

        var recovery = protocol.withdrawRevised(TaskFixtures.planScope(), REVISED_AT, RECOVERED_AT);
        var sweep = protocol.restartSweep(_ -> false, _ -> Optional.empty(), _ -> Optional.empty(),
                RECOVERED_AT.plusSeconds(1));

        var closed = stored(TASK);
        assertAll(
                () -> assertEquals(1, recovery.withdrawn().size(), "the recovery withdraws the held task"),
                () -> assertTrue(sweep.releasedLeases().isEmpty(), "the sweep releases no lease of it"),
                () -> assertEquals(Status.CLOSED, closed.status(), "the task stays closed behind the sweep"),
                () -> assertEquals(FallbackReason.PLAN_REVISED, closed.continuation().fallbackReason(),
                        "the reason names the revision"));
    }

    @Test
    @DisplayName("behind the restart sweep the recovery closes no task: one that took its answer reads like a holder")
    void recoveryBehindTheRestartSweepClosesNothing() {
        held(TASK);
        protocol.restartSweep(_ -> false, _ -> Optional.empty(), _ -> Optional.empty(), REVISED_AT.plusSeconds(30));
        var swept = stored(TASK);
        var before = files();

        var recovery = protocol.withdrawRevised(TaskFixtures.planScope(), REVISED_AT, RECOVERED_AT);

        assertAll(
                () -> assertEquals(Status.QUEUED, swept.status(), "control: the sweep returned the task to the queue"),
                () -> assertEquals(AttemptEnd.RESTART, swept.currentAttempt().orElseThrow().end(),
                        "control: the sweep ended the attempt as restart"),
                () -> assertTrue(recovery.withdrawn().isEmpty(), "the recovery withdraws no swept task"),
                () -> assertTrue(recovery.complete(), "it names no unreadable record either"),
                () -> assertEquals(before, files(), "no queue record is written"));
    }

    // The content is no JSON document: the record of the delivered answer cannot be read (contract of the store).
    @Test
    @DisplayName("the recovery names a held task whose answer record is unreadable, leaves it held and is not complete")
    void recoveryNamesWhatItCouldNotWithdraw() throws Exception {
        held(TASK);
        Files.createDirectories(queue.directory());
        Files.writeString(queue.deliveredAnswerPath(TASK), "{ not a record");

        var recovery = protocol.withdrawRevised(TaskFixtures.planScope(), REVISED_AT, RECOVERED_AT);

        assertAll(
                () -> assertEquals(List.of(TASK), recovery.unreadable(), "the result names the task it left"),
                () -> assertTrue(recovery.withdrawn().isEmpty(), "nothing is withdrawn"),
                () -> assertFalse(recovery.complete(), "the recovery is not complete"),
                () -> assertEquals(Status.AWAITING_ANSWER, stored(TASK).status(), "the task still holds"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.ANSWER_RECORD_UNREADABLE.resolveIdentifierString());
    }

    // The content is no JSON document: the record of the delivered answer cannot be read (contract of the store).
    @Test
    @DisplayName("a recovery that left a task is completed before the sweep: behind it the repaired task stays queued")
    void incompleteRecoveryFollowedByTheSweepAndARepair() throws Exception {
        held(TASK);
        Files.createDirectories(queue.directory());
        Files.writeString(queue.deliveredAnswerPath(TASK), "{ not a record");
        var incomplete = protocol.withdrawRevised(TaskFixtures.planScope(), REVISED_AT, RECOVERED_AT);
        protocol.restartSweep(_ -> false, _ -> Optional.empty(), _ -> Optional.empty(), RECOVERED_AT.plusSeconds(1));
        Files.delete(queue.deliveredAnswerPath(TASK));

        var behindTheSweep = protocol.withdrawRevised(TaskFixtures.planScope(), REVISED_AT,
                RECOVERED_AT.plusSeconds(2));

        assertAll(
                () -> assertFalse(incomplete.complete(), "the first recovery says that it is not complete"),
                () -> assertEquals(List.of(TASK), incomplete.unreadable(), "it names the task it left"),
                () -> assertTrue(behindTheSweep.withdrawn().isEmpty(), "behind the sweep nothing is withdrawn"),
                () -> assertEquals(Status.QUEUED, stored(TASK).status(), "the repaired task stays queued"));
    }

    @Test
    @DisplayName("the recovery leaves a task that was offered behind the revision, and one of another plan")
    void recoveryLeavesWhatTheRevisionDidNotMakeStale() {
        held(TASK);
        var before = files();

        var offeredBehind = protocol.withdrawRevised(TaskFixtures.planScope(), TaskFixtures.AT, RECOVERED_AT);
        var ofAnotherPlan = protocol.withdrawRevised(new Scope(ScopeType.PLAN, "another-plan"), REVISED_AT,
                RECOVERED_AT);

        assertAll(
                () -> assertTrue(offeredBehind.withdrawn().isEmpty(), "an envelope of the revised plan stays held"),
                () -> assertTrue(ofAnotherPlan.withdrawn().isEmpty(), "a task of another plan stays held"),
                () -> assertEquals(Status.AWAITING_ANSWER, stored(TASK).status(), "the task still holds"),
                () -> assertEquals(before, files(), "no queue record is written"));
    }

    @Test
    @DisplayName("control: a plan without a held task writes no queue record")
    void planWithoutAHeldTaskWritesNothing() {
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());
        var before = files();

        var withdrawn = protocol.withdrawRevised(TaskFixtures.planScope(), REVISED_AT, RECOVERED_AT);

        assertAll(
                () -> assertTrue(withdrawn.withdrawn().isEmpty(), "nothing is owed without a held task"),
                () -> assertEquals(before, files(), "no queue record is written"));
    }
}
