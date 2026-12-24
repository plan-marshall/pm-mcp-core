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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.DeliveredAnswerRecord;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Continuation;
import de.planmarshall.core.queue.QueueTaskRecord.ContinuationForm;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.workflow.hypermedia.AnswerFact;
import de.planmarshall.workflow.hypermedia.Answers;
import de.planmarshall.workflow.question.ResumeGate;

/**
 * The resume gate recorded on the task (Model Work § Continuing after a Question, Resume refused; fence and restart):
 * each refusal closes the suspension {@code asked} carrying its {@code fallback_reason}, an intact suspension stays
 * suspended and is offered to the successor, the unacknowledged offer falls back, the restart sweep releases dead
 * leases and the answer of a fallen-back task travels to the next task in {@code facts.answers}.
 */
@EnableGeneratorController
@DisplayName("Task protocol resume gate and restart sweep")
class TaskProtocolResumeGateTest {

    private static final String TASK = "qt-0000000000000001";
    private static final String OTHER = "qt-0000000000000002";
    private static final String QUESTION = "Q-001";
    private static final Instant AT = TaskFixtures.AT;

    @BeforeEach
    void reseedFixtures() {
        TaskFixtures.reseed();
    }

    private static Continuation resumeContinuation(Instant resumeUntil, String digest, String session, String head) {
        return new Continuation(QUESTION, ContinuationForm.RESUME, null, session, AT, resumeUntil, digest, head, null);
    }

    private static QueueTaskRecord suspendedTask(String id, Continuation continuation) {
        var attempt = Attempt.builder().attempt(1).generationId(TaskFixtures.GENERATION)
                .jobId(TaskFixtures.GENERATION).configurationDigest(TaskFixtures.DIGEST).offeredAt(AT)
                .acknowledgedAt(AT).endedAt(AT).end(AttemptEnd.SUSPENDED).counts(false).build();
        return TaskFixtures.queued(id, TaskFixtures.ROLE).status(Status.SUSPENDED).continuation(continuation)
                .attempts(List.of(attempt)).build();
    }

    private static ResumeGate.Current current(String digest, String harness, String head) {
        return new ResumeGate.Current(digest, harness, head);
    }

    private static ResumeGate.Current intactCurrent() {
        return current(TaskFixtures.DIGEST, "1.5.0", "c".repeat(40));
    }

    private static Answers answer() {
        return answerFor(null);
    }

    private static Answers answerFor(String planTaskId) {
        return Answers.empty().plus(new AnswerFact(QUESTION, planTaskId, "Which option?",
                "option_" + Generators.letterStrings(1, 8).next().toLowerCase(Locale.ROOT),
                "Option", "the operator's note", AnswerFact.Kind.CHOSEN));
    }

    private static TaskProtocol protocol(QueueStore queue, TestLocks locks) {
        return TaskProtocol.builder(queue, locks).build();
    }

    private static TaskProtocol protocolWithResumeFacts(QueueStore queue, TestLocks locks) {
        return TaskProtocol.builder(queue, locks)
                .resumeCurrent(task -> Optional.of(intactCurrent()))
                .suspendedHarnessVersions(task -> Optional.of("1.5.0"))
                .build();
    }

    @Test
    @DisplayName("session_missing is produced from a fixture state and recorded on the task")
    void sessionMissing(@TempDir Path base) {
        assertRefusal(base, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST, null, "c".repeat(40)),
                "1.5.0", intactCurrent(), FallbackReason.SESSION_MISSING);
    }

    @Test
    @DisplayName("resume_expired is produced from a fixture state and recorded on the task")
    void resumeExpired(@TempDir Path base) {
        assertRefusal(base, resumeContinuation(AT.minusSeconds(1), TaskFixtures.DIGEST, TaskFixtures.SESSION,
                "c".repeat(40)), "1.5.0", intactCurrent(), FallbackReason.RESUME_EXPIRED);
    }

    @Test
    @DisplayName("configuration_changed is produced from a fixture state and recorded on the task")
    void configurationChanged(@TempDir Path base) {
        assertRefusal(base, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST, TaskFixtures.SESSION,
                "c".repeat(40)), "1.5.0", current(TaskFixtures.OTHER_DIGEST, "1.5.0", "c".repeat(40)),
                FallbackReason.CONFIGURATION_CHANGED);
    }

    @Test
    @DisplayName("harness_changed is produced from a fixture state and recorded on the task")
    void harnessChanged(@TempDir Path base) {
        assertRefusal(base, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST, TaskFixtures.SESSION,
                "c".repeat(40)), "1.5.0", current(TaskFixtures.DIGEST, "2.0.0", "c".repeat(40)),
                FallbackReason.HARNESS_CHANGED);
    }

    @Test
    @DisplayName("worktree_moved is produced from a fixture state and recorded on the task")
    void worktreeMoved(@TempDir Path base) {
        assertRefusal(base, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST, TaskFixtures.SESSION,
                "c".repeat(40)), "1.5.0", current(TaskFixtures.DIGEST, "1.5.0", "d".repeat(40)),
                FallbackReason.WORKTREE_MOVED);
    }

    @Test
    @DisplayName("an intact suspension stays suspended and the successor receives it with its answer")
    void intactSuspensionResumesInANewGeneration(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        var continuation = resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST, TaskFixtures.SESSION,
                "c".repeat(40));
        queue.create(suspendedTask(TASK, continuation));
        var protocol = protocolWithResumeFacts(queue, locks);

        var refusal = protocol.checkResume(TASK, "1.5.0", intactCurrent(), AT.plusSeconds(5));
        var statusBeforeAnswer = queue.read(TASK).orElseThrow().status();
        var delivered = protocol.answer(QUESTION, answer(), AT.plusSeconds(6));
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(7));

        assertAll(
                () -> assertTrue(refusal.isEmpty(), "an intact suspension is not refused"),
                () -> assertEquals(Status.SUSPENDED, statusBeforeAnswer,
                        "the intact task stays suspended before the answer"),
                () -> assertEquals(TASK, delivered.orElseThrow().queueTaskId(), "the answer waits on the suspension"),
                () -> assertInstanceOf(WaitAnswer.Answered.class, offered,
                        "the new generation is offered with the answer"),
                () -> assertEquals(Status.OFFERED, queue.read(TASK).orElseThrow().status(),
                        "the successor is offered the resumed task"),
                () -> assertEquals(TaskFixtures.SUCCESSOR, queue.read(TASK).orElseThrow().lease().generationId(),
                        "the successor leases the resumed task"));
    }

    @Test
    @DisplayName("resume_unacknowledged closes the offered suspension asked and releases its lease")
    void resumeUnacknowledgedClosesTheTask(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(TASK, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST,
                TaskFixtures.SESSION, "c".repeat(40))));
        var protocol = protocolWithResumeFacts(queue, locks);
        protocol.answer(QUESTION, answer(), AT.plusSeconds(4));
        protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));
        var attempt = queue.read(TASK).orElseThrow().currentAttempt().orElseThrow().attempt();
        var closed = protocol.resumeUnacknowledged(TASK, TaskFixtures.SUCCESSOR, attempt, AT.plusSeconds(10))
                .orElseThrow();

        assertAll(
                () -> assertEquals(Status.CLOSED, closed.status(), "the unacknowledged task closes"),
                () -> assertEquals(Outcome.ASKED, closed.outcome(), "the closed task is asked"),
                () -> assertEquals(FallbackReason.RESUME_UNACKNOWLEDGED, closed.continuation().fallbackReason(),
                        "the fallback names the missing acknowledgement"),
                () -> assertNull(closed.lease(), "the fallback releases the lease"));
    }

    @Test
    @DisplayName("the restart sweep releases dead leases, keeps an intact suspension and falls an expired one back")
    void restartSweep(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        var expired = resumeContinuation(AT.minusSeconds(1), TaskFixtures.DIGEST, TaskFixtures.SESSION,
                "c".repeat(40));
        var intact = resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST, TaskFixtures.SESSION,
                "c".repeat(40));
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        queue.create(suspendedTask(OTHER, expired));
        var protocol = protocol(queue, locks);
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1));
        protocol.hold(TaskFixtures.call(TaskFixtures.task(offered)), TaskFixtures.holdContinuation(), AT.plusSeconds(2));
        queue.create(suspendedTask("qt-0000000000000003", intact));

        var sweep = protocol.restartSweep(generation -> false,
                task -> Optional.of(intactCurrent()), task -> Optional.of("1.5.0"), AT.plusSeconds(5));

        var heldAfter = queue.read(TASK).orElseThrow();
        var expiredAfter = queue.read(OTHER).orElseThrow();
        var intactAfter = queue.read("qt-0000000000000003").orElseThrow();
        assertAll(
                () -> assertEquals(List.of(TASK), sweep.releasedLeases(), "the dead lease is released"),
                () -> assertNull(heldAfter.lease(), "the held task carries no dead lease"),
                () -> assertEquals(Status.QUEUED, heldAfter.status(), "the held task is queued again"),
                () -> assertEquals(AttemptEnd.RESTART, heldAfter.currentAttempt().orElseThrow().end(),
                        "the released attempt ends as restart"),
                () -> assertEquals(List.of(OTHER), sweep.fellBack(), "the expired suspension falls back"),
                () -> assertEquals(FallbackReason.RESUME_EXPIRED, expiredAfter.continuation().fallbackReason(),
                        "the sweep records the gate's reason on the task"),
                () -> assertEquals(Status.CLOSED, expiredAfter.status(), "the expired task closes asked"),
                () -> assertEquals(Status.SUSPENDED, intactAfter.status(),
                        "an intact suspension stays suspended across the restart"));
    }

    @Test
    @DisplayName("the restart sweep leaves a suspended task alone when the current facts are unknown")
    void restartSweepWithoutCurrentFacts(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        var suspended = resumeContinuation(AT.minusSeconds(1), TaskFixtures.DIGEST, TaskFixtures.SESSION,
                "c".repeat(40));
        queue.create(suspendedTask(TASK, suspended));
        var protocol = protocol(queue, locks);

        var sweep = protocol.restartSweep(generation -> true, task -> Optional.empty(),
                task -> Optional.empty(), AT.plusSeconds(5));

        assertAll(
                () -> assertTrue(sweep.fellBack().isEmpty(), "unknown facts refuse nothing"),
                () -> assertEquals(Status.SUSPENDED, queue.read(TASK).orElseThrow().status(),
                        "the suspension stays suspended without compare values"));
    }

    @Test
    @DisplayName("a repeated wait before acknowledgement keeps the carried answer")
    void repeatedWaitKeepsTheCarriedAnswer(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var executing = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1)),
                "the offered task is acknowledged").task();
        var held = assertInstanceOf(CallResult.Accepted.class,
                protocol.hold(TaskFixtures.call(executing), TaskFixtures.holdContinuation(), AT.plusSeconds(2)),
                "the acknowledged task holds").task();
        var delivered = answer();
        protocol.answer(QUESTION, delivered, AT.plusSeconds(3));
        protocol.fallback(TaskFixtures.call(held), FallbackReason.HOLD_EXPIRED, AT.plusSeconds(4));
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());

        var first = assertInstanceOf(WaitAnswer.Offered.class,
                protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5)),
                "the next task is offered with its answer");
        var repeated = assertInstanceOf(WaitAnswer.Offered.class,
                protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(6)),
                "the repeated wait returns the same offer");

        assertAll(
                () -> assertEquals(delivered, first.answers(), "the first offer carries the answer"),
                () -> assertEquals(delivered, repeated.answers(),
                        "the repeated offer keeps the carried answer"),
                () -> assertEquals(OTHER, repeated.task().queueTaskId(), "the same task stays offered"));
    }

    @Test
    @DisplayName("a fallen-back task's answer reaches the next task of its role in facts.answers")
    void nextTaskCarriesTheAnswer(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var executing = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1)),
                "the offered task is acknowledged").task();
        var held = assertInstanceOf(CallResult.Accepted.class,
                protocol.hold(TaskFixtures.call(executing), TaskFixtures.holdContinuation(), AT.plusSeconds(2)),
                "the acknowledged task holds").task();
        var delivered = answer();
        protocol.answer(QUESTION, delivered, AT.plusSeconds(3));
        protocol.fallback(TaskFixtures.call(held), FallbackReason.HOLD_EXPIRED, AT.plusSeconds(4));
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());

        var next = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));

        assertAll(
                () -> assertInstanceOf(WaitAnswer.Offered.class, next, "the next task is offered normally"),
                () -> assertEquals(delivered, ((WaitAnswer.Offered) next).answers(),
                        "the next task carries the closed question's answer"));
    }

    @Test
    @DisplayName("a delivered answer survives a restart and the suspension resumes with the answer")
    void deliveredAnswerSurvivesRestart(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        var continuation = resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST, TaskFixtures.SESSION,
                "c".repeat(40));
        queue.create(suspendedTask(TASK, continuation));
        var first = protocol(queue, locks);
        var delivered = answer();
        first.answer(QUESTION, delivered, AT.plusSeconds(6));
        var storedAnswer = queue.readDeliveredAnswer(TASK).orElseThrow();
        var restarted = protocolWithResumeFacts(queue, locks);

        var resumed = restarted.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(7));

        assertAll("The durable delivered answer",
                () -> assertEquals(QUESTION, storedAnswer.questionId(), "The record names the answered question"),
                () -> assertEquals(TaskFixtures.GENERATION, storedAnswer.generationId(),
                        "The record names the generation that received the answer"),
                () -> assertEquals(AT.plusSeconds(6), storedAnswer.deliveredAt(),
                        "The record carries the delivery instant"),
                () -> assertInstanceOf(WaitAnswer.Answered.class, resumed,
                        "The restarted protocol offers the suspension with its answer"),
                () -> assertEquals(delivered, ((WaitAnswer.Answered) resumed).answers(),
                        "The resumed offer carries the delivered answer"),
                () -> assertEquals(Status.OFFERED, queue.read(TASK).orElseThrow().status(),
                        "The suspension is offered after the restart"),
                () -> assertTrue(queue.readDeliveredAnswer(TASK).isPresent(),
                        "The answer record stays until the offer acknowledges it"));
    }

    @Test
    @DisplayName("a held task's delivered answer survives a restart over the same store")
    void heldTaskAnswerSurvivesRestart(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        var first = protocol(queue, locks);
        var offered = first.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var executing = assertInstanceOf(CallResult.Accepted.class,
                first.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1)),
                "the offered task is acknowledged").task();
        first.hold(TaskFixtures.call(executing), TaskFixtures.holdContinuation(), AT.plusSeconds(2));
        var delivered = answer();
        first.answer(QUESTION, delivered, AT.plusSeconds(3));
        var restarted = protocol(queue, locks);

        var wait = restarted.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT.plusSeconds(4));

        assertAll("The held task after restart",
                () -> assertInstanceOf(WaitAnswer.Answered.class, wait,
                        "The restarted protocol answers the held wait"),
                () -> assertEquals(delivered, ((WaitAnswer.Answered) wait).answers(),
                        "The held wait carries the durable answer"));
    }

    @Test
    @DisplayName("a restart before the delivery leaves the suspension as it was")
    void restartBeforeDeliveryLeavesSuspension(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(TASK, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST,
                TaskFixtures.SESSION, "c".repeat(40))));
        var restarted = protocolWithResumeFacts(queue, locks);

        var wait = restarted.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(7));

        assertAll("The restart before delivery",
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), wait,
                        "No task is offered before the answer is delivered"),
                () -> assertEquals(Status.SUSPENDED, queue.read(TASK).orElseThrow().status(),
                        "The suspension stays suspended"),
                () -> assertTrue(queue.readDeliveredAnswer(TASK).isEmpty(),
                        "No delivered answer record exists yet"));
    }

    @Test
    @DisplayName("a delivered-answer record of a vanished task is refused and swept")
    void vanishedTaskAnswerRecordSwept(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        var orphan = DeliveredAnswerRecord.builder()
                .queueTaskId(OTHER)
                .questionId(QUESTION)
                .generationId(TaskFixtures.GENERATION)
                .deliveredAt(AT)
                .answers(List.of())
                .build();
        try (var lock = locks.openTransaction()) {
            lock.acquire(queue.lockKey());
            queue.writeDeliveredAnswer(lock, orphan);
        }
        var protocol = protocol(queue, locks);

        var sweep = protocol.restartSweep(generation -> true, task -> Optional.empty(),
                task -> Optional.empty(), AT.plusSeconds(1));

        assertAll("The orphan answer record",
                () -> assertEquals(List.of(OTHER), sweep.sweptAnswers(),
                        "The sweep reports the vanished task's answer record"),
                () -> assertTrue(queue.readDeliveredAnswer(OTHER).isEmpty(),
                        "The vanished task's answer record is swept"));
    }

    @Test
    @DisplayName("a consultation task selected first never takes another task's carried answer")
    void consultationDoesNotTakeTheCarriedAnswer(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var executing = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1)),
                "the offered task is acknowledged").task();
        var held = assertInstanceOf(CallResult.Accepted.class,
                protocol.hold(TaskFixtures.call(executing), TaskFixtures.holdContinuation(), AT.plusSeconds(2)),
                "the acknowledged task holds").task();
        var delivered = answer();
        protocol.answer(QUESTION, delivered, AT.plusSeconds(3));
        protocol.fallback(TaskFixtures.call(held), FallbackReason.HOLD_EXPIRED, AT.plusSeconds(4));
        var consultation = TaskFixtures.consultation(OTHER, TASK).toBuilder().role(TaskFixtures.ROLE).build();
        queue.create(consultation);

        var consultationWait = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));
        queue.create(TaskFixtures.queued("qt-0000000000000003", TaskFixtures.ROLE).build());
        var workWait = protocol.wait(TaskFixtures.waitFor(TaskFixtures.THIRD), AT.plusSeconds(6));

        assertAll("The task-keyed carried answer",
                () -> assertInstanceOf(WaitAnswer.Offered.class, consultationWait,
                        "The consultation task is offered first"),
                () -> assertTrue(((WaitAnswer.Offered) consultationWait).answers().isEmpty(),
                        "The consultation task takes no other task's answer"),
                () -> assertEquals(OTHER, ((WaitAnswer.Offered) consultationWait).task().queueTaskId(),
                        "The offered task is the consultation task"),
                () -> assertInstanceOf(WaitAnswer.Offered.class, workWait, "The work task is offered too"),
                () -> assertEquals(delivered, ((WaitAnswer.Offered) workWait).answers(),
                        "The matching work task carries the answer"));
    }

    @Test
    @DisplayName("the carried answer is keyed by its plan task and not by scope and role alone")
    void carriedAnswerKeyedByPlanTask(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).entity("TASK-001").build());
        var protocol = protocol(queue, locks);
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var executing = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1)),
                "the offered task is acknowledged").task();
        var held = assertInstanceOf(CallResult.Accepted.class,
                protocol.hold(TaskFixtures.call(executing), TaskFixtures.holdContinuation(), AT.plusSeconds(2)),
                "the acknowledged task holds").task();
        var delivered = answerFor("TASK-001");
        protocol.answer(QUESTION, delivered, AT.plusSeconds(3));
        protocol.fallback(TaskFixtures.call(held), FallbackReason.HOLD_EXPIRED, AT.plusSeconds(4));
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).entity("TASK-002").build());

        var otherWait = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));
        var otherOffered = assertInstanceOf(WaitAnswer.Offered.class, otherWait, "The other task is offered");
        protocol.acknowledge(TaskFixtures.call(otherOffered.task(), TaskFixtures.SUCCESSOR), AT.plusSeconds(5));
        protocol.submit(TaskFixtures.call(otherOffered.task(), TaskFixtures.SUCCESSOR), AT.plusSeconds(5));
        queue.create(TaskFixtures.queued("qt-0000000000000003", TaskFixtures.ROLE).entity("TASK-001").build());
        var matchingWait = protocol.wait(TaskFixtures.waitFor(TaskFixtures.THIRD), AT.plusSeconds(6));

        assertAll("The plan-task key",
                () -> assertInstanceOf(WaitAnswer.Offered.class, otherWait, "The other task is offered"),
                () -> assertTrue(((WaitAnswer.Offered) otherWait).answers().isEmpty(),
                        "The other plan task takes no carried answer"),
                () -> assertInstanceOf(WaitAnswer.Offered.class, matchingWait, "The matching task is offered"),
                () -> assertEquals(delivered, ((WaitAnswer.Offered) matchingWait).answers(),
                        "The matching plan task carries the answer"));
    }

    @Test
    @DisplayName("restartSweep refuses an answered suspension when the current facts are unknown")
    void restartSweepRefusesUnknownFactsForDeliveredAnswer(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(TASK, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST,
                TaskFixtures.SESSION, "c".repeat(40))));
        var protocol = protocol(queue, locks);
        protocol.answer(QUESTION, answer(), AT.plusSeconds(4));

        var sweep = protocol.restartSweep(generation -> true, task -> Optional.empty(),
                task -> Optional.empty(), AT.plusSeconds(5));

        assertAll("The fail-closed sweep",
                () -> assertEquals(List.of(TASK), sweep.fellBack(), "The suspension falls back"),
                () -> assertEquals(Status.CLOSED, queue.read(TASK).orElseThrow().status(),
                        "The suspension closes asked"),
                () -> assertEquals(FallbackReason.CONFIGURATION_CHANGED,
                        queue.read(TASK).orElseThrow().continuation().fallbackReason(),
                        "Unknown facts are refused by the sweep too"));
    }

    @Test
    @DisplayName("a carried plan-task answer reaches the next envelope task")
    void carriedPlanTaskAnswerReachesNextEnvelopeTask(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).entity("envelope-1").build());
        var protocol = protocol(queue, locks);
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var executing = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1)),
                "the offered task is acknowledged").task();
        var held = assertInstanceOf(CallResult.Accepted.class,
                protocol.hold(TaskFixtures.call(executing), TaskFixtures.holdContinuation(), AT.plusSeconds(2)),
                "the acknowledged task holds").task();
        var delivered = answerFor("TASK-001");
        protocol.answer(QUESTION, delivered, AT.plusSeconds(3));
        protocol.fallback(TaskFixtures.call(held), FallbackReason.HOLD_EXPIRED, AT.plusSeconds(4));
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).entity("envelope-2").build());

        var next = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));

        assertAll("The next envelope task",
                () -> assertInstanceOf(WaitAnswer.Offered.class, next, "The next envelope task is offered"),
                () -> assertEquals(delivered, ((WaitAnswer.Offered) next).answers(),
                        "The next envelope task carries the plan-task answer"));
    }

    @Test
    @DisplayName("the delivered-answer kinds match the answer fact vocabulary")
    void answerKindsMatchTheAnswerFactVocabulary() {
        var factKinds = Arrays.stream(AnswerFact.Kind.values())
                .map(AnswerFact.Kind::wireName).collect(Collectors.toSet());
        var questionKinds = Arrays.stream(QuestionRecord.AnswerKind.values())
                .map(QuestionRecord.AnswerKind::wireName)
                .collect(Collectors.toSet());

        assertEquals(factKinds, questionKinds, "The two answer-kind vocabularies agree");
    }

    @Test
    @DisplayName("endScope prunes the carried answers of the ended scope")
    void endScopePrunesCarriedAnswers(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var executing = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1)),
                "the offered task is acknowledged").task();
        var held = assertInstanceOf(CallResult.Accepted.class,
                protocol.hold(TaskFixtures.call(executing), TaskFixtures.holdContinuation(), AT.plusSeconds(2)),
                "the acknowledged task holds").task();
        protocol.answer(QUESTION, answer(), AT.plusSeconds(3));
        protocol.fallback(TaskFixtures.call(held), FallbackReason.HOLD_EXPIRED, AT.plusSeconds(4));
        protocol.endPlan(TaskFixtures.PLAN, AT.plusSeconds(5));
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());

        var next = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(6));

        assertAll("The ended scope's carried answers",
                () -> assertInstanceOf(WaitAnswer.Offered.class, next, "The next task is offered normally"),
                () -> assertTrue(((WaitAnswer.Offered) next).answers().isEmpty(),
                        "The ended scope pruned its carried answers"));
    }

    @Test
    @DisplayName("wait does not offer a resume without the gate and refuses unknown facts")
    void waitRefusesResumeWithoutTheGate(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(TASK, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST,
                TaskFixtures.SESSION, "c".repeat(40))));
        var protocol = protocol(queue, locks);
        protocol.answer(QUESTION, answer(), AT.plusSeconds(4));
        var withoutFacts = protocol(queue, locks);

        var wait = withoutFacts.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));

        assertAll("The gated wait",
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), wait,
                        "The suspension is not offered without the gate's facts"),
                () -> assertEquals(Status.CLOSED, queue.read(TASK).orElseThrow().status(),
                        "The refused suspension closes asked"),
                () -> assertEquals(FallbackReason.CONFIGURATION_CHANGED,
                        queue.read(TASK).orElseThrow().continuation().fallbackReason(),
                        "An unknown fact is refused, not accepted"));
    }

    @Test
    @DisplayName("a queued successor receives the fallback answer in the same wait")
    void queuedSuccessorReceivesFallbackAnswerInSameWait(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(TASK, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST,
                TaskFixtures.SESSION, "c".repeat(40))));
        var protocol = protocol(queue, locks);
        var delivered = answer();
        protocol.answer(QUESTION, delivered, AT.plusSeconds(4));
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());

        var next = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));

        assertAll("The same-wait fallback answer",
                () -> assertInstanceOf(WaitAnswer.Offered.class, next, "The queued successor is offered"),
                () -> assertEquals(OTHER, ((WaitAnswer.Offered) next).task().queueTaskId(),
                        "The successor task is offered"),
                () -> assertEquals(delivered, ((WaitAnswer.Offered) next).answers(),
                        "The same wait carries the fallback answer"));
    }

    @Test
    @DisplayName("a requeued resume continuation is gated before it is offered again")
    void requeuedResumeContinuationIsGated(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(TASK, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST,
                TaskFixtures.SESSION, "c".repeat(40))));
        var protocol = protocolWithResumeFacts(queue, locks);
        var delivered = answer();
        protocol.answer(QUESTION, delivered, AT.plusSeconds(4));
        protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));
        var sweep = protocol.restartSweep(generation -> false, task -> Optional.of(intactCurrent()),
                task -> Optional.of("1.5.0"), AT.plusSeconds(6));
        var requeued = queue.read(TASK).orElseThrow();

        var refusedWait = protocol.wait(TaskFixtures.waitFor(TaskFixtures.THIRD), AT.plusSeconds(4000));
        var closed = queue.read(TASK).orElseThrow();
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());
        var nextWait = protocol.wait(TaskFixtures.waitFor(TaskFixtures.THIRD), AT.plusSeconds(4001));

        assertAll("The requeued resume continuation",
                () -> assertEquals(Status.QUEUED, requeued.status(),
                        "The dead resumed lease requeues the task"),
                () -> assertEquals(ContinuationForm.RESUME, requeued.continuation().form(),
                        "The requeued task keeps its resume continuation"),
                () -> assertTrue(sweep.fellBack().isEmpty(),
                        "The sweep leaves the requeued offer to the wait gate"),
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), refusedWait,
                        "The expired requeued resume is not offered"),
                () -> assertEquals(Status.CLOSED, closed.status(),
                        "The expired requeued resume falls back"),
                () -> assertEquals(FallbackReason.RESUME_EXPIRED, closed.continuation().fallbackReason(),
                        "The fallback records resume_expired"),
                () -> assertInstanceOf(WaitAnswer.Offered.class, nextWait, "The successor task is offered"),
                () -> assertEquals(delivered, ((WaitAnswer.Offered) nextWait).answers(),
                        "The successor carries the answer"));
    }

    @Test
    @DisplayName("a leftover answer of a closed asked task is carried to the next task")
    void leftoverAnswerOfClosedAskedTaskIsCarried(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(TASK, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST,
                TaskFixtures.SESSION, "c".repeat(40))));
        var protocol = protocol(queue, locks);
        var delivered = answer();
        protocol.answer(QUESTION, delivered, AT.plusSeconds(4));
        var sidecar = queue.readDeliveredAnswer(TASK).orElseThrow();
        protocol.fallback(TASK, FallbackReason.RESUME_EXPIRED, AT.plusSeconds(5));
        try (var lock = locks.openTransaction()) {
            lock.acquire(queue.lockKey());
            queue.writeDeliveredAnswer(lock, sidecar);
        }
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());
        var restarted = protocol(queue, locks);
        restarted.restartSweep(generation -> true, task -> Optional.empty(), task -> Optional.empty(),
                AT.plusSeconds(5));

        var next = restarted.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(6));
        var boundTo = queue.readDeliveredAnswer(TASK).map(DeliveredAnswerRecord::boundTo);
        restarted.acknowledge(TaskFixtures.call(TaskFixtures.task(next), TaskFixtures.SUCCESSOR),
                AT.plusSeconds(7));

        assertAll("The recovered leftover answer",
                () -> assertInstanceOf(WaitAnswer.Offered.class, next, "The successor task is offered"),
                () -> assertEquals(delivered, ((WaitAnswer.Offered) next).answers(),
                        "The successor carries the recovered answer"),
                () -> assertEquals(Optional.of(OTHER), boundTo, "The offer binds the record to the successor"),
                () -> assertTrue(queue.readDeliveredAnswer(TASK).isEmpty(),
                        "The acknowledgement removes the record"));
    }

    @Test
    @DisplayName("a paused holding task is offered without its discarded answer")
    void pausedHoldingTaskIsOfferedWithoutDiscardedAnswer(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var executing = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1)),
                "the offered task is acknowledged").task();
        protocol.hold(TaskFixtures.call(executing), TaskFixtures.holdContinuation(), AT.plusSeconds(2));
        protocol.answer(QUESTION, answer(), AT.plusSeconds(3));
        protocol.pausePlan(TaskFixtures.PLAN, AT.plusSeconds(4));

        var wait = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));

        var paused = assertInstanceOf(WaitAnswer.Offered.class, wait, "The paused task is offered normally");
        assertAll("The discarded answer",
                () -> assertTrue(paused.answers().isEmpty(), "The discarded answer is not delivered"),
                () -> assertTrue(queue.readDeliveredAnswer(TASK).isEmpty(),
                        "The discarded answer record is removed"));
    }

    @Test
    @DisplayName("an unreadable sidecar does not block other workers' offers")
    void unreadableSidecarDoesNotBlockOtherWork(@TempDir Path base) throws Exception {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(TASK, resumeContinuation(AT.plusSeconds(3600), TaskFixtures.DIGEST,
                TaskFixtures.SESSION, "c".repeat(40))));
        Files.createDirectories(queue.directory());
        Files.writeString(queue.deliveredAnswerPath(TASK), "{not-json");
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());
        var protocol = protocolWithResumeFacts(queue, locks);

        var wait = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));

        assertAll("The unreadable sidecar isolation",
                () -> assertInstanceOf(WaitAnswer.Offered.class, wait, "The valid task is offered"),
                () -> assertEquals(OTHER, ((WaitAnswer.Offered) wait).task().queueTaskId(),
                        "The valid task is the one offered"),
                () -> assertEquals(Status.SUSPENDED, queue.read(TASK).orElseThrow().status(),
                        "The damaged suspension stays ineligible"));
    }

    @Test
    @DisplayName("endPlan deletes malformed answer sidecars without decoding them")
    void endPlanDeletesMalformedSidecar(@TempDir Path base) throws Exception {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        Files.createDirectories(queue.directory());
        Files.writeString(queue.deliveredAnswerPath(TASK), "{not-json");
        var protocol = protocol(queue, locks);

        var closed = protocol.endPlan(TaskFixtures.PLAN, AT.plusSeconds(5));

        assertAll("The malformed sidecar cleanup",
                () -> assertEquals(1, closed, "The plan end closes its open task"),
                () -> assertEquals(Status.CLOSED, queue.read(TASK).orElseThrow().status(),
                        "The open task is closed"),
                () -> assertTrue(queue.readDeliveredAnswer(TASK).isEmpty(),
                        "The malformed sidecar is deleted without decoding"));
    }

    private static void assertRefusal(Path base, Continuation continuation, String suspendedHarness,
            ResumeGate.Current current, FallbackReason expected) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(TASK, continuation));
        var protocol = protocol(queue, locks);

        var closed = protocol.checkResume(TASK, suspendedHarness, current, AT.plusSeconds(5));

        assertAll(
                () -> assertTrue(closed.isPresent(), "the gate closes a refused suspension"),
                () -> assertEquals(expected, closed.orElseThrow().continuation().fallbackReason(),
                        "the task records the expected fallback reason"),
                () -> assertEquals(Status.CLOSED, closed.orElseThrow().status(), "the refused task closes"),
                () -> assertEquals(Outcome.ASKED, closed.orElseThrow().outcome(), "the refused task ends asked"),
                () -> assertNull(closed.orElseThrow().continuation().sessionId(),
                        "the fallback drops the stored session"));
    }
}
