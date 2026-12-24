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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Continuation;
import de.planmarshall.core.queue.QueueTaskRecord.ContinuationForm;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.queue.QueueTaskRecord.TaskClass;
import de.planmarshall.workflow.hypermedia.AnswerFact;
import de.planmarshall.workflow.hypermedia.Answers;
import de.planmarshall.workflow.question.ResumeGate;

/**
 * The answer of a fallen-back task from the offer of the next task to that task's acknowledgement (Model Work § The
 * Answer in the Next Task; ADR {@code workflow-task/010}, amended): the offer binds the delivered-answer record to the
 * task it was handed to and keeps it, the acknowledgement deletes it, and a task that ends without acknowledging
 * leaves the answer to the next one.
 */
@EnableGeneratorController
@DisplayName("Task protocol answer bound to the next task until its acknowledgement")
class TaskProtocolBoundAnswerTest {

    // The ids, the question id, the harness version and the head are contract formats of the queue record.
    private static final String ASKED = "qt-0000000000000001";
    private static final String NEXT = "qt-0000000000000002";
    private static final String LATER = "qt-0000000000000003";
    private static final String QUESTION = "Q-001";
    private static final String HARNESS = "1.5.0";
    private static final String HEAD = "c".repeat(40);
    private static final Instant AT = TaskFixtures.AT;

    private QueueStore queue;
    private TestLocks locks;
    private Answers delivered;

    @BeforeEach
    void anAnswerWaitsForTheNextTask(@TempDir Path base) {
        TaskFixtures.reseed();
        locks = new TestLocks();
        queue = QueueStore.ofProject(base, "project-a", locks);
        var continuation = new Continuation(QUESTION, ContinuationForm.RESUME, null, TaskFixtures.SESSION, AT,
                AT.minusSeconds(1), TaskFixtures.DIGEST, HEAD, null);
        var attempt = Attempt.builder().attempt(1).generationId(TaskFixtures.GENERATION)
                .jobId(TaskFixtures.GENERATION).configurationDigest(TaskFixtures.DIGEST).offeredAt(AT)
                .acknowledgedAt(AT).endedAt(AT).end(AttemptEnd.SUSPENDED).counts(false).build();
        queue.create(TaskFixtures.queued(ASKED, TaskFixtures.ROLE).status(Status.SUSPENDED)
                .continuation(continuation).attempts(List.of(attempt)).build());
        delivered = Answers.empty().plus(new AnswerFact(QUESTION, null, "Which option?",
                "option_" + Generators.letterStrings(1, 8).next().toLowerCase(Locale.ROOT),
                "Option", Generators.letterStrings(3, 20).next(), AnswerFact.Kind.CHOSEN));
        var protocol = protocol();
        protocol.answer(QUESTION, delivered, AT.plusSeconds(1));
        protocol.fallback(ASKED, FallbackReason.RESUME_EXPIRED, AT.plusSeconds(2));
    }

    private TaskProtocol protocol() {
        return TaskProtocol.builder(queue, locks)
                .resumeCurrent(task -> Optional.of(new ResumeGate.Current(TaskFixtures.DIGEST, HARNESS, HEAD)))
                .suspendedHarnessVersions(task -> Optional.of(HARNESS))
                .build();
    }

    /** A task of the asking task's scope, role and kind that may be offered beside another one. */
    private void queueTask(String id) {
        queue.create(TaskFixtures.queued(id, TaskFixtures.ROLE).taskClass(TaskClass.READ_ONLY).build());
    }

    private static WaitAnswer waitAt(TaskProtocol protocol, String generation, int second) {
        return protocol.wait(TaskFixtures.waitFor(generation), AT.plusSeconds(second));
    }

    private static Answers answersOf(WaitAnswer answer) {
        return assertInstanceOf(WaitAnswer.Offered.class, answer, "the wait is answered with an offer").answers();
    }

    private @Nullable String boundTo() {
        return queue.readDeliveredAnswer(ASKED).orElseThrow().boundTo();
    }

    @Test
    @DisplayName("an offer without an acknowledgement, a restart, the repeated offer: it carries the answer")
    void theRepeatedOfferAfterARestartCarriesTheAnswer() {
        queueTask(NEXT);
        var first = waitAt(protocol(), TaskFixtures.SUCCESSOR, 3);
        var boundAfterTheOffer = boundTo();

        var repeated = waitAt(protocol(), TaskFixtures.SUCCESSOR, 4);

        assertAll("The offer repeated by a restarted protocol",
                () -> assertEquals(delivered, answersOf(first), "the first offer carries the answer"),
                () -> assertEquals(NEXT, boundAfterTheOffer, "the offer binds the record to its task"),
                () -> assertEquals(NEXT, TaskFixtures.task(repeated).queueTaskId(), "the same task is offered"),
                () -> assertEquals(delivered, answersOf(repeated), "the repeated offer carries the answer"),
                () -> assertEquals(NEXT, boundTo(), "the record stays bound to the task"));
    }

    @Test
    @DisplayName("a lease lost in a restart: the next generation offered the task receives the answer")
    void theNextGenerationOfTheTaskReceivesTheAnswer() {
        queueTask(NEXT);
        waitAt(protocol(), TaskFixtures.SUCCESSOR, 3);
        var restarted = protocol();
        var sweep = restarted.restartSweep(generation -> false, task -> Optional.empty(), task -> Optional.empty(),
                AT.plusSeconds(4));

        var offered = waitAt(restarted, TaskFixtures.THIRD, 5);

        assertAll("The task offered again after its lease was released",
                () -> assertEquals(List.of(NEXT), sweep.releasedLeases(), "the restart releases the lease"),
                () -> assertTrue(sweep.sweptAnswers().isEmpty(), "the sweep keeps the bound record"),
                () -> assertEquals(NEXT, TaskFixtures.task(offered).queueTaskId(), "the task is offered again"),
                () -> assertEquals(delivered, answersOf(offered), "the new generation receives the answer"));
    }

    @Test
    @DisplayName("the acknowledgement of the offer deletes the record, and no later offer carries the answer")
    void theAcknowledgementDeletesTheRecord() {
        queueTask(NEXT);
        var protocol = protocol();
        var offered = waitAt(protocol, TaskFixtures.SUCCESSOR, 3);
        var keptUntilTheAcknowledgement = queue.readDeliveredAnswer(ASKED).isPresent();

        var acknowledged = protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered),
                TaskFixtures.SUCCESSOR), AT.plusSeconds(4));
        var goneAfterTheAcknowledgement = queue.readDeliveredAnswer(ASKED).isEmpty();
        var offeredAgain = waitAt(protocol, TaskFixtures.SUCCESSOR, 5);

        assertAll("The record around the acknowledgement",
                () -> assertTrue(keptUntilTheAcknowledgement, "the offer keeps the record"),
                () -> assertInstanceOf(CallResult.Accepted.class, acknowledged, "the offer is acknowledged"),
                () -> assertTrue(goneAfterTheAcknowledgement, "the acknowledgement deletes the record"),
                () -> assertEquals(Answers.empty(), answersOf(offeredAgain), "a later offer carries no answer"));
    }

    @Test
    @DisplayName("a record left bound to a task that acknowledged is dropped by the next wait, not delivered again")
    void aRecordOfAnAcknowledgedTaskIsDropped() throws Exception {
        queueTask(NEXT);
        var protocol = protocol();
        var offered = waitAt(protocol, TaskFixtures.SUCCESSOR, 3);
        var bound = Files.readAllBytes(queue.deliveredAnswerPath(ASKED));
        protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered), TaskFixtures.SUCCESSOR),
                AT.plusSeconds(4));
        Files.write(queue.deliveredAnswerPath(ASKED), bound);
        queueTask(LATER);

        var other = waitAt(protocol(), TaskFixtures.THIRD, 5);

        assertAll("The record whose deletion did not happen",
                () -> assertEquals(LATER, TaskFixtures.task(other).queueTaskId(), "the other task is offered"),
                () -> assertEquals(Answers.empty(), answersOf(other), "the answer reaches no second task"),
                () -> assertTrue(queue.readDeliveredAnswer(ASKED).isEmpty(), "the received answer is dropped"));
    }

    @Test
    @DisplayName("a record left bound to a task that acknowledged and then closed reaches no next task")
    void aRecordOfAnAcknowledgedAndClosedTaskIsDropped() throws Exception {
        queueTask(NEXT);
        var protocol = protocol();
        var offered = waitAt(protocol, TaskFixtures.SUCCESSOR, 3);
        var bound = Files.readAllBytes(queue.deliveredAnswerPath(ASKED));
        var call = TaskFixtures.call(TaskFixtures.task(offered), TaskFixtures.SUCCESSOR);
        protocol.acknowledge(call, AT.plusSeconds(4));
        var closed = protocol.report(call, AttemptEnd.WITHDRAWN, 3, AT.plusSeconds(5));
        Files.write(queue.deliveredAnswerPath(ASKED), bound);
        queueTask(LATER);

        var next = waitAt(protocol(), TaskFixtures.THIRD, 6);

        assertAll("The record of a receiver that acknowledged and ended",
                () -> assertInstanceOf(CallResult.Accepted.class, closed, "the acknowledged task is closed"),
                () -> assertEquals(LATER, TaskFixtures.task(next).queueTaskId(), "the next task is offered"),
                () -> assertEquals(Answers.empty(), answersOf(next), "the received answer is not handed on"),
                () -> assertTrue(queue.readDeliveredAnswer(ASKED).isEmpty(), "the received answer is dropped"));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    @DisplayName("a write of the offer that fails changes nothing: the next wait and a restart still deliver it")
    void aFailedWriteOfTheOfferChangesNothing() throws Exception {
        queueTask(NEXT);
        var protocol = protocol();
        var writable = Files.getPosixFilePermissions(queue.directory());
        var request = TaskFixtures.waitFor(TaskFixtures.SUCCESSOR);
        var failedAt = AT.plusSeconds(3);
        Files.setPosixFilePermissions(queue.directory(), PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assertThrows(UncheckedIOException.class, () -> protocol.wait(request, failedAt),
                    "the offer cannot be written");
        } finally {
            Files.setPosixFilePermissions(queue.directory(), writable);
        }
        var statusAfterTheFailure = queue.read(NEXT).orElseThrow().status();
        var boundAfterTheFailure = boundTo();

        var next = waitAt(protocol, TaskFixtures.SUCCESSOR, 4);
        var afterARestart = waitAt(protocol(), TaskFixtures.SUCCESSOR, 5);

        assertAll("The answer after the failed write",
                () -> assertEquals(Status.QUEUED, statusAfterTheFailure, "the task was not offered"),
                () -> assertNull(boundAfterTheFailure, "the answer is still handed to no task"),
                () -> assertEquals(delivered, answersOf(next), "the next wait delivers the answer"),
                () -> assertEquals(delivered, answersOf(afterARestart), "a restart still delivers it"));
    }

    @Test
    @DisplayName("an offered task that ends without acknowledging: the next task of the slot receives the answer")
    void aTaskEndingUnacknowledgedLeavesTheAnswerToTheNext() {
        queueTask(NEXT);
        var protocol = protocol();
        var offered = waitAt(protocol, TaskFixtures.SUCCESSOR, 3);
        var withdrawn = protocol.report(TaskFixtures.call(TaskFixtures.task(offered), TaskFixtures.SUCCESSOR),
                AttemptEnd.WITHDRAWN, 3, AT.plusSeconds(4));
        var withoutANextTask = waitAt(protocol, TaskFixtures.THIRD, 5);
        var keptWhileNoTaskWaits = queue.readDeliveredAnswer(ASKED).isPresent();
        queueTask(LATER);

        var next = waitAt(protocol(), TaskFixtures.THIRD, 6);

        assertAll("The answer of a task that ended unacknowledged",
                () -> assertInstanceOf(CallResult.Accepted.class, withdrawn, "the offered task is withdrawn"),
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), withoutANextTask,
                        "no task waits for the answer yet"),
                () -> assertTrue(keptWhileNoTaskWaits, "the answer waits for the next task"),
                () -> assertEquals(LATER, TaskFixtures.task(next).queueTaskId(), "the next task is offered"),
                () -> assertEquals(delivered, answersOf(next), "the next task receives the answer"),
                () -> assertEquals(LATER, boundTo(), "the record is bound to the next task"));
    }

    @Test
    @DisplayName("an answer that arrives while an offer is held is not added to it: the next new offer carries it")
    void anAnswerArrivingBehindAnOfferWaitsForTheNextOffer() throws Exception {
        var waiting = Files.readAllBytes(queue.deliveredAnswerPath(ASKED));
        Files.delete(queue.deliveredAnswerPath(ASKED));
        queueTask(NEXT);
        var protocol = protocol();
        var first = waitAt(protocol, TaskFixtures.SUCCESSOR, 3);
        Files.write(queue.deliveredAnswerPath(ASKED), waiting);

        var repeated = waitAt(protocol, TaskFixtures.SUCCESSOR, 4);
        var boundAfterTheRepeat = boundTo();
        protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(first), TaskFixtures.SUCCESSOR), AT.plusSeconds(5));
        var keptByTheAcknowledgement = queue.readDeliveredAnswer(ASKED).isPresent();
        queueTask(LATER);
        var next = waitAt(protocol, TaskFixtures.THIRD, 6);

        assertAll("The answer that arrived behind the offer",
                () -> assertEquals(Answers.empty(), answersOf(first), "the first offer carries no answer"),
                () -> assertEquals(Answers.empty(), answersOf(repeated), "its repeat is not given the answer"),
                () -> assertNull(boundAfterTheRepeat, "the repeat binds the record to no task"),
                () -> assertTrue(keptByTheAcknowledgement, "the acknowledgement deletes no unseen answer"),
                () -> assertEquals(LATER, TaskFixtures.task(next).queueTaskId(), "the next task is offered"),
                () -> assertEquals(delivered, answersOf(next), "the next new offer carries the answer"),
                () -> assertEquals(LATER, boundTo(), "the record is bound to the task it was handed to"));
    }

    @Test
    @DisplayName("a received answer whose record stayed: the task waits again once, then is offered without it")
    void aReceivedAnswerIsNotDeliveredWithALaterAttempt() throws Exception {
        queueTask(NEXT);
        var protocol = protocol();
        var offered = waitAt(protocol, TaskFixtures.SUCCESSOR, 3);
        var bound = Files.readAllBytes(queue.deliveredAnswerPath(ASKED));
        protocol.acknowledge(TaskFixtures.call(TaskFixtures.task(offered), TaskFixtures.SUCCESSOR),
                AT.plusSeconds(4));
        Files.write(queue.deliveredAnswerPath(ASKED), bound);

        var held = waitAt(protocol, TaskFixtures.SUCCESSOR, 5);
        var attemptsWhileTheRecordStayed = queue.read(NEXT).orElseThrow().attempts().size();
        var droppedByThatWait = queue.readDeliveredAnswer(ASKED).isEmpty();
        var again = waitAt(protocol, TaskFixtures.SUCCESSOR, 6);

        assertAll("The task that received the answer and waits again",
                () -> assertInstanceOf(WaitAnswer.WaitAgain.class, held, "no new attempt beside the record"),
                () -> assertEquals(1, attemptsWhileTheRecordStayed, "the acknowledged attempt is the last one"),
                () -> assertTrue(droppedByThatWait, "that wait drops the received answer's record"),
                () -> assertEquals(NEXT, TaskFixtures.task(again).queueTaskId(), "the task is offered again"),
                () -> assertEquals(Answers.empty(), answersOf(again), "the later attempt carries no answer"));
    }

    @Test
    @DisplayName("a received answer whose record stayed is not delivered when another worker takes the task")
    void aReceivedAnswerIsNotDeliveredToAnotherGeneration() throws Exception {
        queueTask(NEXT);
        var protocol = protocol();
        var offered = waitAt(protocol, TaskFixtures.SUCCESSOR, 3);
        var bound = Files.readAllBytes(queue.deliveredAnswerPath(ASKED));
        var call = TaskFixtures.call(TaskFixtures.task(offered), TaskFixtures.SUCCESSOR);
        protocol.acknowledge(call, AT.plusSeconds(4));
        protocol.report(call, AttemptEnd.WORKER_LOST, 3, AT.plusSeconds(5));
        Files.write(queue.deliveredAnswerPath(ASKED), bound);

        var first = waitAt(protocol, TaskFixtures.THIRD, 6);
        var droppedByThatWait = queue.readDeliveredAnswer(ASKED).isEmpty();
        var second = waitAt(protocol, TaskFixtures.THIRD, 7);

        assertAll("The task another worker takes after the answer was received",
                () -> assertFalse(queue.read(NEXT).orElseThrow().isClosed(), "the task is still open"),
                () -> assertInstanceOf(WaitAnswer.WaitAgain.class, first, "no offer beside the record"),
                () -> assertTrue(droppedByThatWait, "that wait drops the received answer's record"),
                () -> assertEquals(NEXT, TaskFixtures.task(second).queueTaskId(), "the task is offered then"),
                () -> assertEquals(Answers.empty(), answersOf(second), "the other worker gets no answer"));
    }

    @Test
    @DisplayName("two open tasks of the slot: only the task the answer was handed to ever holds it")
    void noTwoOpenTasksHoldTheAnswer() {
        queueTask(NEXT);
        queueTask(LATER);
        var first = waitAt(protocol(), TaskFixtures.SUCCESSOR, 3);
        var second = waitAt(protocol(), TaskFixtures.THIRD, 4);

        var secondRepeated = waitAt(protocol(), TaskFixtures.THIRD, 5);
        var firstRepeated = waitAt(protocol(), TaskFixtures.SUCCESSOR, 6);

        assertAll("The answer beside a second open task",
                () -> assertEquals(NEXT, TaskFixtures.task(first).queueTaskId(), "the first task is offered"),
                () -> assertEquals(delivered, answersOf(first), "the first task holds the answer"),
                () -> assertEquals(LATER, TaskFixtures.task(second).queueTaskId(), "the second task is offered"),
                () -> assertEquals(Answers.empty(), answersOf(second), "the second task holds no answer"),
                () -> assertEquals(Answers.empty(), answersOf(secondRepeated), "its repeat holds none either"),
                () -> assertEquals(delivered, answersOf(firstRepeated), "the first task still holds it"),
                () -> assertFalse(queue.read(LATER).orElseThrow().isClosed(), "both tasks of the slot are open"));
    }
}
