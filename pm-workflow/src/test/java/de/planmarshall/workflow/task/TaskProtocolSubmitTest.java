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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.Consultation;
import de.planmarshall.core.queue.QueueTaskRecord.ConsultationStatus;
import de.planmarshall.core.queue.QueueTaskRecord.DeliveredTo;
import de.planmarshall.core.queue.QueueTaskRecord.LostReason;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * A task is done exactly once (Model Work § Execute &amp; Submit): the first valid submit closes it, every later call
 * of that generation is {@code stale_entity}, a late call of a replaced generation is {@code generation_fenced}, and a
 * lease survives a restart. The closed record keeps the consultations the server delivered to the task, and the
 * submit names none of them (Model Work § The Result Refers to the Consultation).
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the refusal cases call one throwing method per case, by design
@DisplayName("Task protocol submits")
class TaskProtocolSubmitTest {

    @BeforeEach
    void reseedFixtures() {
        TaskFixtures.reseed();
    }

    // static: only a positive budget matters, and the assertions read the closed outcome not the budget
    private static final int RE_OFFER_BUDGET = Generators.integers(1, 10).next();

    private static TaskProtocol protocol(QueueStore queue, TestLocks locks) {
        return TaskProtocol.builder(queue, locks).build();
    }

    @Test
    @DisplayName("the fixture hub refuses a read before its reseed")
    void unseededHubRefused() {
        TaskFixtures.clearFixtures();

        var refusal = assertThrows(IllegalStateException.class,
                () -> TaskFixtures.queued("qt-0000000000000001", "writer"),
                "an unseeded hub refuses a queue task");

        assertTrue(refusal.getMessage().contains("call TaskFixtures.reseed()"),
                "the refusal names the missing reseed");
    }

    @Test
    @DisplayName("the first submit closes the task and the second is stale")
    void exactlyOnce(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(TaskFixtures.task(
                protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT)));

        var acknowledged = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(call, TaskFixtures.AT.plusSeconds(1)),
                "the acknowledgement of the offer is accepted");
        var first = assertInstanceOf(CallResult.Accepted.class,
                protocol.submit(call, TaskFixtures.AT.plusSeconds(2)),
                "the first submit of the generation is accepted");
        var second = assertInstanceOf(CallResult.Refused.class,
                protocol.submit(call, TaskFixtures.AT.plusSeconds(3)),
                "the second submit of the generation is refused");

        assertAll(
                () -> assertEquals(Status.EXECUTING, acknowledged.task().status(), "the acknowledged task executes"),
                () -> assertEquals(Status.CLOSED, first.task().status(), "the first submit closes the task"),
                () -> assertEquals(Outcome.SUBMITTED, first.task().outcome(),
                        "the submitted outcome is recorded"),
                () -> assertEquals(AttemptEnd.CLOSED,
                        first.task().currentAttempt().orElseThrow().end(), "the attempt ends closed"),
                () -> assertEquals(TaskRefusal.STALE_ENTITY, second.refusal(),
                        "the second submit is refused stale"));
    }

    @Test
    @DisplayName("a call on an entity the generation never held is a scope mismatch")
    void otherGeneration(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var task = TaskFixtures.task(protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT));

        var refused = assertInstanceOf(CallResult.Refused.class,
                protocol.acknowledge(TaskFixtures.call(task, TaskFixtures.SUCCESSOR), TaskFixtures.AT.plusSeconds(1)),
                "a call of another generation is refused");

        assertEquals(TaskRefusal.JOB_SCOPE_MISMATCH, refused.refusal(),
                "an unheld entity is a job scope mismatch");
    }

    @Test
    @DisplayName("a late call of a replaced generation is refused generation_fenced")
    void lateCallOfReplacedGeneration(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var offered = TaskFixtures.task(protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION),
                TaskFixtures.AT));
        protocol.acknowledge(TaskFixtures.call(offered), TaskFixtures.AT.plusSeconds(1));

        protocol.fence(TaskFixtures.GENERATION, TaskFixtures.AT.plusSeconds(2));
        var successorOffer = TaskFixtures.task(protocol.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR),
                TaskFixtures.AT.plusSeconds(3)));
        protocol.acknowledge(TaskFixtures.call(successorOffer, TaskFixtures.SUCCESSOR),
                TaskFixtures.AT.plusSeconds(4));
        var successorSubmit = assertInstanceOf(CallResult.Accepted.class,
                protocol.submit(TaskFixtures.call(successorOffer, TaskFixtures.SUCCESSOR),
                        TaskFixtures.AT.plusSeconds(5)),
                "the successor generation submits the task");
        var late = assertInstanceOf(CallResult.Refused.class,
                protocol.submit(TaskFixtures.call(offered), TaskFixtures.AT.plusSeconds(6)),
                "the late call of the old generation is refused");

        assertAll(
                () -> assertEquals(Outcome.SUBMITTED, successorSubmit.task().outcome(),
                        "the successor run closes submitted"),
                () -> assertEquals(TaskRefusal.GENERATION_FENCED, late.refusal(),
                        "the late call is refused fenced"));
    }

    @Test
    @DisplayName("a lease survives a restart")
    void leaseSurvivesRestart(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        protocol(queue, locks).wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);

        var restarted = protocol(queue, locks);
        var other = restarted.wait(TaskFixtures.waitFor(TaskFixtures.SUCCESSOR), TaskFixtures.AT.plusSeconds(1));
        var same = restarted.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(2));

        assertAll(
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), other,
                        "another generation is answered no task"),
                () -> assertInstanceOf(WaitAnswer.Offered.class, same, "the same generation is offered again"),
                () -> assertEquals(1, queue.records().getFirst().attempts().size(),
                        "the lease keeps one attempt"));
    }

    /**
     * The interleavings of the specification: each step sequence ends with exactly one closed task, and every call
     * after the close is refused.
     */
    static Stream<Arguments> interleavings() {
        return Stream.of(
                Arguments.of("acknowledge then submit", List.of(Step.ACK, Step.SUBMIT), null),
                Arguments.of("submit then submit", List.of(Step.ACK, Step.SUBMIT, Step.SUBMIT),
                        TaskRefusal.STALE_ENTITY),
                Arguments.of("submit then acknowledge", List.of(Step.ACK, Step.SUBMIT, Step.ACK),
                        TaskRefusal.STALE_ENTITY),
                Arguments.of("submit then report", List.of(Step.ACK, Step.SUBMIT, Step.REPORT),
                        TaskRefusal.STALE_ENTITY));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("interleavings")
    @DisplayName("exactly one submit closes the task")
    void exactlyOnceUnderInterleavings(String name, List<Step> steps, TaskRefusal lastRefusal, @TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(TaskFixtures.task(
                protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT)));

        var time = 1;
        CallResult last = null;
        for (var step : steps) {
            time++;
            last = switch (step) {
                case ACK -> protocol.acknowledge(call, TaskFixtures.AT.plusSeconds(time));
                case SUBMIT -> protocol.submit(call, TaskFixtures.AT.plusSeconds(time));
                case REPORT -> protocol.report(call, AttemptEnd.WORKER_LOST, RE_OFFER_BUDGET,
                        TaskFixtures.AT.plusSeconds(time));
            };
        }

        var records = queue.records().stream().filter(QueueTaskRecord::isClosed).toList();
        var lastResult = last;
        assertAll(
                () -> assertEquals(1, records.size(), "exactly one record of the task is closed"),
                () -> assertEquals(Outcome.SUBMITTED, records.getFirst().outcome(),
                        "the closed record's outcome is SUBMITTED"),
                () -> assertEquals(1, records.getFirst().attempts().stream()
                                .filter(attempt -> attempt.end() == AttemptEnd.CLOSED).count(),
                        "exactly one attempt ends CLOSED"),
                () -> assertEquals(lastRefusal == null, lastResult instanceof CallResult.Accepted,
                        "the last call is accepted unless one is refused"));
        if (lastRefusal != null) {
            assertEquals(lastRefusal, ((CallResult.Refused) lastResult).refusal(),
                    "the last call is refused with the case's refusal");
        }
    }

    /** One step of an interleaving. */
    enum Step {
        ACK, SUBMIT, REPORT
    }

    @Test
    @DisplayName("a submit before the acknowledgement is refused")
    void submitWithoutAcknowledge(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(TaskFixtures.task(
                protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT)));

        var refused = assertInstanceOf(CallResult.Refused.class,
                protocol.submit(call, TaskFixtures.AT.plusSeconds(1)),
                "the acknowledged link is required before submit");

        assertAll(
                () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, refused.refusal(),
                        "the refusal names the missing link"),
                () -> assertEquals(Status.OFFERED, queue.records().getFirst().status(), "the task is still offered"));
    }

    @Test
    @DisplayName("a generation that never held a closed task is refused job_scope_mismatch")
    void otherGenerationAfterClose(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(TaskFixtures.task(protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION),
                TaskFixtures.AT)));
        protocol.acknowledge(call, TaskFixtures.AT.plusSeconds(1));
        protocol.submit(call, TaskFixtures.AT.plusSeconds(2));

        var refused = assertInstanceOf(CallResult.Refused.class,
                protocol.submit(new TaskCall(call.queueTaskId(), TaskFixtures.SUCCESSOR),
                        TaskFixtures.AT.plusSeconds(3)),
                "a submit for an unheld generation is refused");

        assertEquals(TaskRefusal.JOB_SCOPE_MISMATCH, refused.refusal(),
                "the refusal is a job scope mismatch");
    }

    @Test
    @DisplayName("a task whose budget is spent closes lost attempts_spent")
    void lostAttemptsSpent(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(TaskFixtures.task(
                protocol.wait(new WaitRequest(TaskFixtures.GENERATION, TaskFixtures.ROLE, TaskFixtures.DIGEST,
                        TaskFixtures.DIGEST, 0), TaskFixtures.AT)));
        protocol.acknowledge(call, TaskFixtures.AT.plusSeconds(1));

        var reported = assertInstanceOf(CallResult.Accepted.class,
                protocol.report(call, AttemptEnd.WORKER_LOST, 0, TaskFixtures.AT.plusSeconds(2)),
                "the spent-budget report is accepted");

        assertAll(
                () -> assertEquals(Status.CLOSED, reported.task().status(), "the spent budget closes the task"),
                () -> assertEquals(Outcome.LOST, reported.task().outcome(),
                        "the task closes with the lost outcome"),
                () -> assertEquals(LostReason.ATTEMPTS_SPENT, reported.task().reason(),
                        "the loss is a spent budget"));
    }

    @Test
    @DisplayName("an attempt that ended at the usage limit waits again and spends no re-offer, a budget of none included")
    void usageLimitSpendsNothing(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(TaskFixtures.task(
                protocol.wait(new WaitRequest(TaskFixtures.GENERATION, TaskFixtures.ROLE, TaskFixtures.DIGEST,
                        TaskFixtures.DIGEST, 0), TaskFixtures.AT)));

        var held = protocol.expire(call.queueTaskId(), TaskFixtures.AT.plusSeconds(1));
        var reported = assertInstanceOf(CallResult.Accepted.class,
                protocol.report(call, AttemptEnd.USAGE_LIMIT, 0, TaskFixtures.AT.plusSeconds(2)),
                "the end at the usage limit is accepted").task();
        var expired = protocol.expire(call.queueTaskId(), TaskFixtures.AT.plusSeconds(900)).orElseThrow();

        assertAll(
                () -> assertEquals(Optional.empty(), held, "a task a worker holds ends with its worker"),
                () -> assertEquals(Status.QUEUED, reported.status(), "the task waits for the next worker"),
                () -> assertEquals(0, reported.spentReOffers(), "the attempt spends no re-offer"),
                () -> assertEquals(AttemptEnd.USAGE_LIMIT, reported.attempts().getFirst().end(),
                        "the attempt names the usage limit"),
                () -> assertEquals(Outcome.LOST, expired.outcome(), "the deadline ends the waiting vote"),
                () -> assertEquals(LostReason.DEADLINE_EXPIRED, expired.reason(), "the deadline is the reason"),
                () -> assertEquals(AttemptEnd.USAGE_LIMIT, expired.attempts().getFirst().end(),
                        "the ended attempt keeps its end"),
                () -> assertEquals(Status.CLOSED, queue.records().getFirst().status(), "the queue holds it closed"),
                () -> assertEquals(Optional.empty(), protocol.expire(call.queueTaskId(),
                        TaskFixtures.AT.plusSeconds(901)), "a closed task is not closed again"));
    }

    // The consultation id is the wire format; the answer, role and instants are the fixture's contract.
    private static final String CONSULTATION_ID = "qt-c000000000000001";

    private static Consultation delivered(String role) {
        return Consultation.builder()
                .consultationId(CONSULTATION_ID)
                .role(role)
                .askedBy(TaskFixtures.GENERATION)
                .askedAt(TaskFixtures.AT)
                .status(ConsultationStatus.ANSWERED)
                .answer(WorkflowGenerators.identifiers(10, 20).next())
                .closedAt(TaskFixtures.AT.plusSeconds(1))
                .deliveredAt(TaskFixtures.AT.plusSeconds(1))
                .deliveredTo(DeliveredTo.WAIT)
                .build();
    }

    @Test
    @DisplayName("a submit keeps the consultation the server delivered")
    void submitKeepsTheDeliveredConsultation(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE)
                .consultations(List.of(delivered(TaskFixtures.REVIEWER))).build());
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(TaskFixtures.task(
                protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT)));
        protocol.acknowledge(call, TaskFixtures.AT.plusSeconds(1));

        var submitted = assertInstanceOf(CallResult.Accepted.class,
                protocol.submit(call, TaskFixtures.AT.plusSeconds(2)),
                "a submit that names no consultation is accepted");

        assertAll(
                () -> assertEquals(Outcome.SUBMITTED, submitted.task().outcome(),
                        "the submit closes the task submitted"),
                () -> assertEquals(1, submitted.task().consultations().size(),
                        "the closed record keeps the consultation"),
                () -> assertEquals(CONSULTATION_ID, submitted.task().consultations().getFirst().consultationId(),
                        "the record keeps the consultation id"),
                () -> assertEquals(TaskFixtures.REVIEWER, submitted.task().consultations().getFirst().role(),
                        "the record keeps the consultation role"));
    }

    @Test
    @DisplayName("a submit of a task that consulted nobody records no consultation")
    void submitRecordsNoConsultation(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(TaskFixtures.task(
                protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT)));
        protocol.acknowledge(call, TaskFixtures.AT.plusSeconds(1));

        var submitted = assertInstanceOf(CallResult.Accepted.class,
                protocol.submit(call, TaskFixtures.AT.plusSeconds(2)),
                "the submit of a task with no consultation is accepted");

        assertAll(
                () -> assertEquals(Outcome.SUBMITTED, submitted.task().outcome(),
                        "the submit closes the task submitted"),
                () -> assertTrue(submitted.task().consultations().isEmpty(),
                        "the closed record carries no consultation"));
    }

    @Test
    @DisplayName("an answer that arrives before the submit is part of the record")
    void submitKeepsTheConsultationAnsweredAfterTheWorkerRead(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = protocol(queue, locks);
        var call = TaskFixtures.call(TaskFixtures.task(
                protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT)));
        protocol.acknowledge(call, TaskFixtures.AT.plusSeconds(1));
        queue.updateAll(records -> records.stream()
                .map(task -> task.queueTaskId().equals(call.queueTaskId())
                        ? task.withConsultations(List.of(delivered(TaskFixtures.REVIEWER)))
                        : task)
                .toList());

        var submitted = assertInstanceOf(CallResult.Accepted.class,
                protocol.submit(call, TaskFixtures.AT.plusSeconds(2)),
                "the submit names no consultation and is accepted");

        assertAll(
                () -> assertEquals(Outcome.SUBMITTED, submitted.task().outcome(),
                        "the submit closes the task submitted"),
                () -> assertEquals(1, submitted.task().consultations().size(),
                        "the record carries the consultation answered meanwhile"),
                () -> assertEquals(CONSULTATION_ID, submitted.task().consultations().getFirst().consultationId(),
                        "the record keeps the consultation id"));
    }
}
