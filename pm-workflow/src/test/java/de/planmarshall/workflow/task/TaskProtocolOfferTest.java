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
import java.util.HashSet;
import java.util.List;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Consultation;
import de.planmarshall.core.queue.QueueTaskRecord.ConsultationStatus;
import de.planmarshall.core.queue.QueueTaskRecord.DeliveredTo;
import de.planmarshall.core.queue.QueueTaskRecord.Lease;
import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The offer rule of the task protocol (Model Work § Offer): the role, the role's current configuration digest, the one
 * writer of a plan, the pause of a plan, the undelivered consultation, the machine's own queue and the order of the
 * queue.
 */
// Contract: the queue-task id grammar ({@code ^qt-[0-9a-f]{16}$}) and the store layout. The project name, the concrete
// queue ids, the digests, the plan id and the instants are fixture data, fixed or generated as each case needs.
@SuppressWarnings("java:S5778")
// the refusal cases call one throwing method per case, by design
@EnableGeneratorController
@DisplayName("Task protocol offers")
class TaskProtocolOfferTest {

    @BeforeEach
    void reseedFixtures() {
        TaskFixtures.reseed();
    }

    private static TaskProtocol protocol(QueueStore queue, TestLocks locks) {
        return TaskProtocol.builder(queue, locks).build();
    }

    @Test
    @DisplayName("the queued task of the role is offered and leased to the caller's generation")
    void offersAndLeases(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        var task = TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build();
        queue.create(task);

        var answer = protocol(queue, locks).wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);

        var offered = assertInstanceOf(WaitAnswer.Offered.class, answer, "the queued task is offered to the caller");
        assertAll(
                () -> assertEquals(task.queueTaskId(), offered.task().queueTaskId(), "the offer keeps the queue id"),
                () -> assertEquals(Status.OFFERED, offered.task().status(), "the offered task is marked offered"),
                () -> assertEquals(TaskFixtures.GENERATION,
                        offered.task().lease().generationId(), "the lease names the offered generation"),
                () -> assertEquals(TaskFixtures.DIGEST,
                        offered.task().currentAttempt().orElseThrow().configurationDigest(),
                        "the attempt names the configuration digest"),
                () -> assertEquals(1, offered.task().attempts().size(), "the offer opens exactly one attempt"));
    }

    @Test
    @DisplayName("a generation that holds an unacknowledged offer receives the same offer again")
    void sameOffer(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);

        var answer = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(1));

        assertAll(
                () -> assertEquals(1, queue.records().size(), "the queue keeps a single record"),
                () -> assertEquals(1, TaskFixtures.task(answer).attempts().size(), "the same offer adds no attempt"),
                () -> assertEquals(Status.OFFERED, TaskFixtures.task(answer).status(), "the offer stays offered"));
    }

    @Test
    @DisplayName("a generation with an outdated configuration digest is offered no task and ends")
    void outdatedDigest(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);

        var answer = protocol.wait(new WaitRequest(TaskFixtures.GENERATION, TaskFixtures.ROLE,
                TaskFixtures.OTHER_DIGEST, TaskFixtures.DIGEST, 3), TaskFixtures.AT);

        assertAll(
                () -> assertEquals(new WaitAnswer.End(WaitAnswer.EndReason.RECYCLED), answer,
                        "an outdated digest is answered recycled"),
                () -> assertEquals(Status.QUEUED, queue.records().getFirst().status(), "the task stays queued"));
    }

    @Test
    @DisplayName("a task of a paused plan is offered to no worker until the plan is started")
    void pausedPlan(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var paused = new HashSet<String>();
        paused.add(TaskFixtures.PLAN);
        var protocol = TaskProtocol.builder(queue, locks).pause(TaskFixtures.pause(paused)).build();

        var whilePaused = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);
        var queuedWhilePaused = queue.records().getFirst().status();
        paused.remove(TaskFixtures.PLAN);
        var afterStart = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(1));

        assertAll(
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), whilePaused,
                        "a paused plan is answered no task"),
                () -> assertEquals(Status.QUEUED, queuedWhilePaused, "a paused plan leaves the task queued"),
                () -> assertInstanceOf(WaitAnswer.Offered.class, afterStart, "the started plan offers the task"));
    }

    @Test
    @DisplayName("a writer task of a plan is not offered while another writer task of the plan is leased")
    void oneWriterPerPlan(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        queue.create(TaskFixtures.queued("qt-0000000000000002", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);

        var first = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);
        var second = protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), TaskFixtures.AT.plusSeconds(1));

        assertAll(
                () -> assertEquals("qt-0000000000000001",
                        TaskFixtures.task(first).queueTaskId(), "the first writer is leased"),
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), second,
                        "a second writer is answered no task"));
    }

    @Test
    @DisplayName("consultation tasks are offered before work tasks")
    void consultationFirst(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.REVIEWER).build());
        queue.create(TaskFixtures.consultation("qt-0000000000000002", "qt-0000000000000001"));
        var protocol = protocol(queue, locks);

        var answer = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION, TaskFixtures.REVIEWER),
                TaskFixtures.AT);

        assertAll(
                () -> assertEquals(QueueTaskRecord.Kind.CONSULTATION,
                        TaskFixtures.task(answer).kind(), "the consultation is offered first"),
                () -> assertEquals("qt-0000000000000002",
                        TaskFixtures.task(answer).queueTaskId(), "the consultation id is kept"));
    }

    @Test
    @DisplayName("a machine-scope task is queued and leased in the machine's own queue")
    void machineQueue(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofMachine(base, locks);
        var task = TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE)
                .scope(new Scope(ScopeType.MACHINE, null))
                .build();
        queue.create(task);
        var protocol = protocol(queue, locks);

        var answer = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);

        assertAll(
                () -> assertInstanceOf(WaitAnswer.Offered.class, answer, "the machine queue offers the task"),
                () -> assertTrue(base.resolve("machine/queue/qt-0000000000000001.json").toFile().exists(),
                        "the task lives in the machine queue"),
                () -> assertEquals(base.resolve("machine/queue").toAbsolutePath().normalize(),
                        queue.directory(), "the store is the machine queue"));
    }

    @Test
    @DisplayName("a fenced generation is answered end and is offered no task")
    void fenced(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        protocol.fence(TaskFixtures.GENERATION, TaskFixtures.AT);

        var answer = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(1));

        assertAll(
                () -> assertEquals(new WaitAnswer.End(WaitAnswer.EndReason.FENCED), answer,
                        "a fenced generation is answered end"),
                () -> assertNull(queue.records().getFirst().lease(), "the fenced task keeps no lease"));
    }

    // The consultation id and the instants are the fixture's contract; the answer and the role are generated.
    private static final String CONSULTATION_ID = "qt-c000000000000001";
    private static final String ASKER_ID = "qt-0000000000000001";

    private static Consultation openConsultation() {
        return Consultation.builder()
                .consultationId(CONSULTATION_ID)
                .role(TaskFixtures.REVIEWER)
                .askedBy(TaskFixtures.GENERATION)
                .askedAt(TaskFixtures.AT)
                .status(ConsultationStatus.OPEN)
                .answer(null)
                .closedAt(null)
                .deliveredAt(null)
                .deliveredTo(null)
                .build();
    }

    private static Consultation deliveredConsultation() {
        return Consultation.builder()
                .consultationId(CONSULTATION_ID)
                .role(TaskFixtures.REVIEWER)
                .askedBy(TaskFixtures.GENERATION)
                .askedAt(TaskFixtures.AT)
                .status(ConsultationStatus.ANSWERED)
                .answer(WorkflowGenerators.identifiers(10, 20).next())
                .closedAt(TaskFixtures.AT.plusSeconds(1))
                .deliveredAt(TaskFixtures.AT.plusSeconds(1))
                .deliveredTo(DeliveredTo.WAIT)
                .build();
    }

    /**
     * @param consultation the consultation the asker carries
     * @return the asking task, leased to its generation, in the status the consultation left it
     */
    private static QueueTaskRecord asking(Consultation consultation) {
        return TaskFixtures.queued(ASKER_ID, TaskFixtures.ROLE)
                .status(consultation.deliveredTo() == DeliveredTo.WAIT ? Status.EXECUTING : Status.CONSULTING)
                .lease(Lease.builder()
                        .generationId(TaskFixtures.GENERATION)
                        .jobId(TaskFixtures.GENERATION)
                        .leasedAt(TaskFixtures.AT)
                        .acknowledgedAt(TaskFixtures.AT)
                        .build())
                .attempts(List.of(Attempt.builder()
                        .attempt(1)
                        .generationId(TaskFixtures.GENERATION)
                        .jobId(TaskFixtures.GENERATION)
                        .configurationDigest(TaskFixtures.DIGEST)
                        .offeredAt(TaskFixtures.AT)
                        .acknowledgedAt(TaskFixtures.AT)
                        .endedAt(null)
                        .end(null)
                        .counts(false)
                        .build()))
                .consultations(List.of(consultation))
                .build();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = AttemptEnd.class, names = {"RESTART", "DRAIN", "START_FAILURE", "WORKER_LOST",
            "WAITED_AGAIN", "BUDGET", "EXITED_WITHOUT_SUBMIT"})
    @DisplayName("a requeued task is not offered while its consultation is not yet delivered")
    void openConsultationHoldsTheTaskBack(AttemptEnd reason, @TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(asking(openConsultation()));
        var protocol = protocol(queue, locks);

        var reported = assertInstanceOf(CallResult.Accepted.class,
                protocol.report(new TaskCall(ASKER_ID, TaskFixtures.GENERATION), reason, 3,
                        TaskFixtures.AT.plusSeconds(2)),
                "the report requeues the asking task");
        var answer = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(3));

        assertAll(
                () -> assertEquals(Status.QUEUED, reported.task().status(), "the report requeues the asker"),
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), answer,
                        "the open consultation holds the task back"));
    }

    @Test
    @DisplayName("a plan paused while its task consults re-offers nothing until the answer is delivered")
    void pausePlanHoldsTheTaskBack(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(asking(openConsultation()));
        var protocol = protocol(queue, locks);

        var paused = protocol.pausePlan(TaskFixtures.PLAN, TaskFixtures.AT.plusSeconds(2));
        var answer = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(3));

        assertAll(
                () -> assertEquals(1, paused, "the pause ended the consulting attempt"),
                () -> assertEquals(Status.QUEUED, queue.records().getFirst().status(), "the pause queues the asker"),
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), answer,
                        "the undelivered consultation holds the task back"));
    }

    @Test
    @DisplayName("an off-track restart of a consulting task re-offers nothing until the answer is delivered")
    void offTrackHoldsTheTaskBack(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(asking(openConsultation()));
        var protocol = protocol(queue, locks);
        var signal = OffTrackSignal.builder()
                .signal(QueueTaskRecord.SignalName.EDIT_CHURN)
                .action(QueueTaskRecord.SignalAction.RESTART)
                .measurement(8)
                .threshold(7)
                .build();

        var recorded = assertInstanceOf(CallResult.Accepted.class,
                protocol.offTrack(new TaskCall(ASKER_ID, TaskFixtures.GENERATION), signal, 3,
                        TaskFixtures.AT.plusSeconds(2)),
                "the off-track restart ends the attempt");
        var answer = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(3));

        assertAll(
                () -> assertEquals(Status.QUEUED, recorded.task().status(), "the restart requeues the asker"),
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), answer,
                        "the undelivered consultation holds the task back"));
    }

    @Test
    @DisplayName("a requeued task whose consultation was delivered is offered again")
    void deliveredConsultationKeepsTheTaskOfferable(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(asking(deliveredConsultation()));
        var protocol = protocol(queue, locks);

        protocol.report(new TaskCall(ASKER_ID, TaskFixtures.GENERATION), AttemptEnd.RESTART, 3,
                TaskFixtures.AT.plusSeconds(2));
        var answer = protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(3));

        assertAll(
                () -> assertInstanceOf(WaitAnswer.Offered.class, answer,
                        "a delivered consultation keeps the task offerable"),
                () -> assertEquals(ASKER_ID, TaskFixtures.task(answer).queueTaskId(),
                        "the requeued asker is the task offered"));
    }
}
