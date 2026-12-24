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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.queue.DeliveredAnswerRecord;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Continuation;
import de.planmarshall.core.queue.QueueTaskRecord.ContinuationForm;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.workflow.hypermedia.AnswerFact;
import de.planmarshall.workflow.hypermedia.Answers;
import de.planmarshall.workflow.log.WorkflowLogMessages;
import de.planmarshall.workflow.question.ResumeGate;

/**
 * The answer of a fallen-back task on its way to the next task (Model Work § Continuing after a Question, fallback;
 * ADR {@code workflow-task/010}): the delivered-answer record stays with the closed task until the transaction that
 * acknowledges the successor's offer deletes it, so a restart between the fallback and the successor's start still
 * delivers the answer, and an unreadable record refuses the close instead of being thrown after the queue commit.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Task protocol fallback answer across a restart")
class TaskProtocolFallbackAnswerTest {

    // The ids, the question id, the harness version and the head are contract formats of the queue record.
    private static final String TASK = "qt-0000000000000001";
    private static final String OTHER = "qt-0000000000000002";
    private static final String QUESTION = "Q-001";
    private static final String HARNESS = "1.5.0";
    private static final String HEAD = "c".repeat(40);
    // No JSON document: the content the delivered-answer codec refuses as unreadable.
    private static final String CORRUPT = "{not-json";
    private static final Instant AT = TaskFixtures.AT;

    /** The server's ways to close a suspension whose resume the gate refuses. */
    enum GateClose {

        WAIT_GATE {
        @Override
        boolean close(TaskProtocol protocol, Instant at) {
            protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), at);
            return false;
        }
    },
        CHECK_RESUME {
            @Override
            boolean close(TaskProtocol protocol, Instant at) {
                return protocol.checkResume(TASK, HARNESS, intactCurrent(), at).isPresent();
            }
        },
        RESTART_SWEEP {
            @Override
            boolean close(TaskProtocol protocol, Instant at) {
                return !protocol.restartSweep(generation -> true, task -> Optional.of(intactCurrent()),
                        task -> Optional.of(HARNESS), at).fellBack().isEmpty();
            }
        },
        SERVER_FALLBACK {
            @Override
            boolean close(TaskProtocol protocol, Instant at) {
                return protocol.fallback(TASK, FallbackReason.RESUME_EXPIRED, at).isPresent();
            }
        };

        /**
         * @param protocol the protocol that closes the suspension
         * @param at       the instant of the close
         * @return whether the method's own result reports a closed task; the wait reports none
         */
        abstract boolean close(TaskProtocol protocol, Instant at);
    }

    @BeforeEach
    void reseedFixtures() {
        TaskFixtures.reseed();
    }

    private static ResumeGate.Current intactCurrent() {
        return new ResumeGate.Current(TaskFixtures.DIGEST, HARNESS, HEAD);
    }

    private static Continuation resumeContinuation(Instant resumeUntil) {
        return new Continuation(QUESTION, ContinuationForm.RESUME, null, TaskFixtures.SESSION, AT, resumeUntil,
                TaskFixtures.DIGEST, HEAD, null);
    }

    private static QueueTaskRecord suspendedTask(Continuation continuation) {
        var attempt = Attempt.builder().attempt(1).generationId(TaskFixtures.GENERATION)
                .jobId(TaskFixtures.GENERATION).configurationDigest(TaskFixtures.DIGEST).offeredAt(AT)
                .acknowledgedAt(AT).endedAt(AT).end(AttemptEnd.SUSPENDED).counts(false).build();
        return TaskFixtures.queued(TASK, TaskFixtures.ROLE).status(Status.SUSPENDED).continuation(continuation)
                .attempts(List.of(attempt)).build();
    }

    private static QueueTaskRecord expiredSuspension() {
        return suspendedTask(resumeContinuation(AT.minusSeconds(1)));
    }

    private static Answers answer() {
        return Answers.empty().plus(new AnswerFact(QUESTION, null, "Which option?",
                "option_" + Generators.letterStrings(1, 8).next().toLowerCase(Locale.ROOT),
                "Option", Generators.letterStrings(3, 20).next(), AnswerFact.Kind.CHOSEN));
    }

    private static TaskProtocol protocol(QueueStore queue, TestLocks locks) {
        return TaskProtocol.builder(queue, locks)
                .resumeCurrent(task -> Optional.of(intactCurrent()))
                .suspendedHarnessVersions(task -> Optional.of(HARNESS))
                .build();
    }

    private static void corruptAnswer(QueueStore queue) throws IOException {
        Files.createDirectories(queue.directory());
        Files.writeString(queue.deliveredAnswerPath(TASK), CORRUPT);
    }

    private static QueueTaskRecord heldTask(QueueStore queue, TaskProtocol protocol) {
        queue.create(TaskFixtures.queued(TASK, TaskFixtures.ROLE).build());
        var offered = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT);
        var executing = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered)), AT.plusSeconds(1)),
                "the offered task is acknowledged").task();
        return assertInstanceOf(CallResult.Accepted.class,
                protocol.hold(TaskFixtures.call(executing), TaskFixtures.holdContinuation(), AT.plusSeconds(2)),
                "the acknowledged task holds").task();
    }

    @ParameterizedTest(name = "closed by {0}")
    @EnumSource(GateClose.class)
    @DisplayName("a refused resume, a restart, then the next task: its facts.answers carries the answer")
    void fallbackAnswerSurvivesARestart(GateClose close, @TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(expiredSuspension());
        var first = protocol(queue, locks);
        var delivered = answer();
        first.answer(QUESTION, delivered, AT.plusSeconds(4));
        close.close(first, AT.plusSeconds(5));
        var closed = queue.read(TASK).orElseThrow();
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());
        var restarted = protocol(queue, locks);

        var next = restarted.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(6));

        assertAll("The fallback answer after a restart",
                () -> assertEquals(FallbackReason.RESUME_EXPIRED, closed.continuation().fallbackReason(),
                        "The gate refused the resume as expired"),
                () -> assertInstanceOf(WaitAnswer.Offered.class, next, "The successor task is offered"),
                () -> assertEquals(OTHER, TaskFixtures.task(next).queueTaskId(),
                        "The next task of the slot is the one offered"),
                () -> assertEquals(delivered, ((WaitAnswer.Offered) next).answers(),
                        "The restarted protocol still carries the answer"));
    }

    @ParameterizedTest(name = "closed by {0}")
    @EnumSource(GateClose.class)
    @DisplayName("matched control: the same sequence without a restart delivers the answer")
    void fallbackAnswerReachesTheNextTaskWithoutARestart(GateClose close, @TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(expiredSuspension());
        var protocol = protocol(queue, locks);
        var delivered = answer();
        protocol.answer(QUESTION, delivered, AT.plusSeconds(4));
        close.close(protocol, AT.plusSeconds(5));
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());

        var next = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(6));

        assertAll("The fallback answer without a restart",
                () -> assertInstanceOf(WaitAnswer.Offered.class, next, "The successor task is offered"),
                () -> assertEquals(delivered, ((WaitAnswer.Offered) next).answers(),
                        "The same protocol carries the answer"));
    }

    @Test
    @DisplayName("the answer record is kept through the successor's offer and deleted by its acknowledgement")
    void answerIsDeletedOnlyByTheSuccessorsAcknowledgement(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(expiredSuspension());
        var first = protocol(queue, locks);
        first.answer(QUESTION, answer(), AT.plusSeconds(4));
        GateClose.WAIT_GATE.close(first, AT.plusSeconds(5));
        var keptAfterFallback = queue.readDeliveredAnswer(TASK).isPresent();
        var restarted = protocol(queue, locks);
        var sweep = restarted.restartSweep(generation -> true, task -> Optional.of(intactCurrent()),
                task -> Optional.of(HARNESS), AT.plusSeconds(6));
        var emptyWait = restarted.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(7));
        var keptWithoutSuccessor = queue.readDeliveredAnswer(TASK).isPresent();
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());

        var offered = restarted.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(8));
        var boundByTheOffer = queue.readDeliveredAnswer(TASK).map(DeliveredAnswerRecord::boundTo);
        restarted.acknowledge(TaskFixtures.call(TaskFixtures.task(offered), TaskFixtures.SUCCESSOR),
                AT.plusSeconds(9));

        assertAll("The life of the fallback answer record",
                () -> assertTrue(keptAfterFallback, "The fallback keeps the answer record"),
                () -> assertTrue(sweep.sweptAnswers().isEmpty(), "The restart sweep keeps the record"),
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), emptyWait,
                        "No successor is queued yet"),
                () -> assertTrue(keptWithoutSuccessor, "A wait without a successor keeps the record"),
                () -> assertEquals(Optional.of(OTHER), boundByTheOffer,
                        "The successor's offer binds the record to it"),
                () -> assertEquals(Status.EXECUTING, queue.read(OTHER).orElseThrow().status(),
                        "The successor acknowledged its offer"),
                () -> assertFalse(queue.readDeliveredAnswer(TASK).isPresent(),
                        "The acknowledgement deletes the record"));
    }

    @ParameterizedTest(name = "closed by {0}")
    @EnumSource(value = GateClose.class, mode = EnumSource.Mode.EXCLUDE, names = "WAIT_GATE")
    @DisplayName("a corrupt answer record refuses the server's close: no closed task, no exception, one warning")
    void corruptAnswerRefusesTheServersClose(GateClose close, @TempDir Path base) throws Exception {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(expiredSuspension());
        corruptAnswer(queue);
        var protocol = protocol(queue, locks);

        var reportedClosed = close.close(protocol, AT.plusSeconds(5));

        assertAll("The refused close",
                () -> assertFalse(reportedClosed, "The result reports no closed task"),
                () -> assertEquals(Status.SUSPENDED, queue.read(TASK).orElseThrow().status(),
                        "The damaged suspension stays suspended"),
                () -> assertTrue(Files.exists(queue.deliveredAnswerPath(TASK)),
                        "The unreadable record is kept as evidence"));
        LogAsserts.assertLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.ANSWER_RECORD_UNREADABLE.resolveIdentifierString());
    }

    @Test
    @DisplayName("the restart sweep keeps its result beside a corrupt answer record")
    void restartSweepKeepsItsResultBesideACorruptAnswer(@TempDir Path base) throws Exception {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(expiredSuspension());
        corruptAnswer(queue);
        queue.create(TaskFixtures.queued(OTHER, TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), AT.plusSeconds(1));

        var sweep = protocol.restartSweep(generation -> false, task -> Optional.of(intactCurrent()),
                task -> Optional.of(HARNESS), AT.plusSeconds(5));

        assertAll("The sweep beside a corrupt record",
                () -> assertEquals(List.of(OTHER), sweep.releasedLeases(), "The dead lease is still reported"),
                () -> assertTrue(sweep.fellBack().isEmpty(), "The damaged suspension is not closed"),
                () -> assertEquals(Status.QUEUED, queue.read(OTHER).orElseThrow().status(),
                        "The released task is queued again"));
    }

    @Test
    @DisplayName("a corrupt answer record refuses the worker's fallback link_not_available")
    void corruptAnswerRefusesTheWorkersFallback(@TempDir Path base) throws Exception {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        var protocol = protocol(queue, locks);
        var held = heldTask(queue, protocol);
        corruptAnswer(queue);

        var result = protocol.fallback(TaskFixtures.call(held), FallbackReason.HOLD_EXPIRED, AT.plusSeconds(4));

        var refused = assertInstanceOf(CallResult.Refused.class, result, "The fallback is refused, not thrown");
        assertAll("The refused fallback",
                () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, refused.refusal(),
                        "The refusal is link_not_available"),
                () -> assertEquals(Status.AWAITING_ANSWER, queue.read(TASK).orElseThrow().status(),
                        "The holding task stays as it was"));
    }

    @Test
    @DisplayName("a corrupt answer record refuses the answer acknowledgement link_not_available")
    void corruptAnswerRefusesTheAnswerAcknowledgement(@TempDir Path base) throws Exception {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        var protocol = protocol(queue, locks);
        var held = heldTask(queue, protocol);
        corruptAnswer(queue);

        var result = protocol.acknowledgeAnswer(TaskFixtures.call(held), AT.plusSeconds(4));

        var refused = assertInstanceOf(CallResult.Refused.class, result, "The acknowledgement is refused");
        assertAll("The refused acknowledgement",
                () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, refused.refusal(),
                        "The refusal is link_not_available"),
                () -> assertEquals(Status.AWAITING_ANSWER, queue.read(TASK).orElseThrow().status(),
                        "The holding task stays as it was"));
    }

    @Test
    @DisplayName("a corrupt answer record refuses the unacknowledged-resume close")
    void corruptAnswerRefusesTheUnacknowledgedResume(@TempDir Path base) throws Exception {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(suspendedTask(resumeContinuation(AT.plusSeconds(3600))));
        var protocol = protocol(queue, locks);
        protocol.answer(QUESTION, answer(), AT.plusSeconds(4));
        protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), AT.plusSeconds(5));
        var attempt = queue.read(TASK).orElseThrow().currentAttempt().orElseThrow().attempt();
        corruptAnswer(queue);

        var closed = protocol.resumeUnacknowledged(TASK, TaskFixtures.SUCCESSOR, attempt, AT.plusSeconds(10));

        assertAll("The refused unacknowledged close",
                () -> assertTrue(closed.isEmpty(), "The result reports no closed task"),
                () -> assertEquals(Status.OFFERED, queue.read(TASK).orElseThrow().status(),
                        "The offered resume stays as it was"));
    }
}
