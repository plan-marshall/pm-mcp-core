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

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Continuation;
import de.planmarshall.core.queue.QueueTaskRecord.ContinuationForm;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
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
        return Answers.empty().plus(new AnswerFact(QUESTION, null, "Which option?",
                "option_" + Generators.letterStrings(1, 8).next().toLowerCase(Locale.ROOT),
                "Option", "the operator's note", AnswerFact.Kind.CHOSEN));
    }

    private static TaskProtocol protocol(QueueStore queue, TestLocks locks) {
        return TaskProtocol.builder(queue, locks).build();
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
        var protocol = protocol(queue, locks);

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
        var protocol = protocol(queue, locks);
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
