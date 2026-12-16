/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.consult;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;


import org.junit.jupiter.api.BeforeEach;

import org.easymock.EasyMock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskId;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.ConsultationStatus;
import de.planmarshall.core.queue.QueueTaskRecord.DeliveredTo;
import de.planmarshall.core.queue.QueueTaskRecord.LostReason;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.task.CallResult;
import de.planmarshall.workflow.task.ScopeIntegrityHold;
import de.planmarshall.workflow.task.TaskCall;
import de.planmarshall.workflow.task.TaskProtocol;
import de.planmarshall.workflow.task.TaskRefusal;
import de.planmarshall.workflow.task.WaitAnswer;
import de.planmarshall.workflow.task.WaitRequest;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The consultation of one role by another (Model Work § Consultation; Timeouts &amp; Budgets § Consultation Bound): the
 * link rules, the serving by the task protocol, the answer through the next wait, the delivery to a successor after a
 * fence, and the {@code unavailable} delivery of a lost consultation.
 */
@EnableGeneratorController
@DisplayName("Consultation through the server")
class ConsultationServiceTest {

    @TempDir
    Path base;

    private QueueStore queue;
    private ConsultationService service;
    private TaskProtocol protocol;

    @BeforeEach
    void setUp() {
        ConsultationFixtures.reseed();
        var locks = new ConsultTestLocks();
        queue = QueueStore.ofProject(base, "project-a", locks);
        service = new ConsultationService(queue, QueueTaskId::random, ScopeIntegrityHold.NEVER);
        protocol = TaskProtocol.builder(queue, locks).build();
        queue.create(ConsultationFixtures.executing(ConsultationFixtures.ASKER, ConsultationFixtures.ASKER_ROLE,
                ConsultationFixtures.ASKING_GENERATION));
    }

    @Test
    @DisplayName("a consultation is answered once and a second answer is refused")
    void answersOnceAndRefusesSecond() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);

        var answered = assertInstanceOf(ConsultationOutcome.Answered.class,
                service.answer(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION,
                        ConsultationFixtures.ANSWER, ConsultationFixtures.AT),
                "the first answer is accepted");
        var second = assertInstanceOf(ConsultationOutcome.Refused.class,
                service.answer(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION,
                        WorkflowGenerators.identifiers(3, 20).next(), ConsultationFixtures.AT.plusSeconds(1)),
                "a second answer is refused");

        var fact = answered.facts().getFirst();
        var consultation = queue.read(opened.consultationId()).orElseThrow();
        var links = service.links(answered.askingTask(), List.of(ConsultationFixtures.REVIEWER));
        var reconciled = service.reconcile(ConsultationFixtures.AT.plusSeconds(1), Duration.ofSeconds(60));
        assertAll(
                () -> assertEquals(ConsultationStatus.ANSWERED, fact.status(),
                        "the fact reports the answered status"),
                () -> assertEquals(ConsultationFixtures.ANSWER, fact.answer(), "the fact carries the answer"),
                () -> assertEquals(Status.EXECUTING, answered.askingTask().status(), "the asker keeps executing"),
                () -> assertEquals(DeliveredTo.WAIT, answered.askingTask().consultations().getFirst().deliveredTo(),
                        "the consultation is delivered to the wait"),
                () -> assertNotNull(answered.askingTask().consultations().getFirst().deliveredAt(),
                        "the delivery carries its timestamp"),
                () -> assertEquals(List.of(ConsultationFixtures.REVIEWER),
                        links.stream().map(ConsultationLink::role).toList(),
                        "the consulted role is the only link"),
                () -> assertEquals(0, reconciled, "nothing is reconciled while executing"),
                () -> assertEquals(DeliveredTo.WAIT, queue.read(ConsultationFixtures.ASKER).orElseThrow()
                                .consultations().getFirst().deliveredTo(),
                        "the stored asker keeps the wait delivery"),
                () -> assertEquals(ConsultationRefusal.STALE_ENTITY, second.refusal(),
                        "the second answer reports a stale entity"),
                () -> assertEquals(Status.CLOSED, consultation.status(), "the consultation is closed"),
                () -> assertEquals(Outcome.SUBMITTED, consultation.outcome(),
                        "the consultation records the submit"));
    }

    @Test
    @DisplayName("a seam that keeps handing out a taken id is refused instead of looping")
    void seamOfTakenIdsIsRefused() {
        var stuck = new ConsultationService(queue,
                () -> new QueueTaskId(ConsultationFixtures.ASKER), ScopeIntegrityHold.NEVER);

        var outcome = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> stuck.open(ConsultationFixtures.request(ConsultationFixtures.REVIEWER, RoleClass.READ_ONLY)),
                "the bounded draw returns instead of looping");

        var refused = assertInstanceOf(ConsultationOutcome.Refused.class, outcome, "the stuck seam is refused");
        assertEquals(ConsultationRefusal.CONSULTATION_IDS_EXHAUSTED, refused.refusal(),
                "the refusal names the exhausted seam");
    }

    @Test
    @DisplayName("an id recorded on another task is drawn past, never handed out twice")
    void recordedConsultationIdIsNotReused() {
        // the three ids are queue-task ids in the wire format; the orphan has no task behind it
        var orphanId = "qt-00000000000000cc";
        var orphanAskerId = "qt-0000000000000002";
        var freeId = "qt-00000000000000dd";
        var orphan = new QueueTaskRecord.Consultation(orphanId, ConsultationFixtures.REVIEWER,
                ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.AT, ConsultationStatus.OPEN,
                null, null, null, null);
        queue.create(ConsultationFixtures.executing(orphanAskerId, ConsultationFixtures.ASKER_ROLE,
                ConsultationFixtures.ASKING_GENERATION).withStatus(Status.CONSULTING)
                .withConsultations(List.of(orphan)));
        // the seam hands out the recorded id twice before it offers a free one
        var draws = new AtomicInteger();
        var seam = new ConsultationService(queue,
                () -> new QueueTaskId(draws.incrementAndGet() <= 2 ? orphanId : freeId), ScopeIntegrityHold.NEVER);

        var outcome = seam.open(ConsultationFixtures.request(ConsultationFixtures.REVIEWER, RoleClass.READ_ONLY));

        var opened = assertInstanceOf(ConsultationOutcome.Opened.class, outcome,
                "the free id opens the consultation");
        assertAll(
                () -> assertEquals(freeId, opened.consultationId(), "the recorded id is drawn past"),
                () -> assertTrue(queue.read(orphanId).isEmpty(), "no task is created under the recorded id"));
    }

    @Test
    @DisplayName("the consultation id is drawn under the queue lock")
    void consultationIdIsDrawnUnderTheQueueLock() {
        var ownLocks = new ConsultTestLocks();
        var ownQueue = QueueStore.ofProject(base, "project-b", ownLocks);
        ownQueue.create(ConsultationFixtures.executing(ConsultationFixtures.ASKER, ConsultationFixtures.ASKER_ROLE,
                ConsultationFixtures.ASKING_GENERATION));
        // the queue-task id is a literal of the wire format; the seam answers the lock state it observes
        var drawnUnderLock = new AtomicBoolean();
        var seam = new ConsultationService(ownQueue, () -> {
            drawnUnderLock.set(ownLocks.holdsAnywhere(ownQueue.lockKey()));
            return new QueueTaskId("qt-00000000000000ee");
        }, ScopeIntegrityHold.NEVER);

        var outcome = seam.open(ConsultationFixtures.request(ConsultationFixtures.REVIEWER, RoleClass.READ_ONLY));

        assertAll(
                () -> assertInstanceOf(ConsultationOutcome.Opened.class, outcome,
                        "the consultation opens"),
                () -> assertTrue(drawnUnderLock.get(), "the id is drawn under the queue lock"));
    }

    @Test
    @DisplayName("the asker's next wait re-offers its task with the lease it holds")
    void askerWaitReoffersTheTaskWithItsLease() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        assertInstanceOf(ConsultationOutcome.Answered.class,
                service.answer(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION,
                        ConsultationFixtures.ANSWER, ConsultationFixtures.AT),
                "the answer is accepted");

        var answer = protocol.wait(new WaitRequest(ConsultationFixtures.ASKING_GENERATION,
                        ConsultationFixtures.ASKER_ROLE, ConsultationFixtures.DIGEST, ConsultationFixtures.DIGEST, 3),
                ConsultationFixtures.AT.plusSeconds(1));
        var offered = assertInstanceOf(WaitAnswer.Offered.class, answer,
                "the asker's next wait is offered its own task");
        var asker = queue.read(ConsultationFixtures.ASKER).orElseThrow();

        assertAll(
                () -> assertEquals(ConsultationFixtures.ASKER, offered.task().queueTaskId(),
                        "the wait re-offers the asking task"),
                () -> assertEquals(Status.OFFERED, asker.status(),
                        "the re-offered task is offered to its generation"),
                () -> assertEquals(ConsultationFixtures.ASKING_GENERATION,
                        asker.lease() == null ? null : asker.lease().generationId(),
                        "the task stays leased to the asking generation"));
    }

    @Test
    @DisplayName("a fenced asker delivers the answer to the successor's offer once and is offered no consult for it")
    void fencedAskerDeliversToTheSuccessorOfferOnce() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        protocol.fence(ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.AT);

        var answered = assertInstanceOf(ConsultationOutcome.Answered.class,
                service.answer(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION,
                        ConsultationFixtures.ANSWER, ConsultationFixtures.AT.plusSeconds(1)),
                "the answer to the fenced asker is accepted");
        var successor = assertInstanceOf(WaitAnswer.Offered.class, protocol.wait(
                        new WaitRequest(ConsultationFixtures.SUCCESSOR_GENERATION, ConsultationFixtures.ASKER_ROLE,
                                ConsultationFixtures.DIGEST, ConsultationFixtures.DIGEST, 3),
                        ConsultationFixtures.AT.plusSeconds(2)),
                "the successor is offered the answer");
        var acknowledged = assertInstanceOf(CallResult.Accepted.class, protocol.acknowledge(
                        new TaskCall(ConsultationFixtures.ASKER, ConsultationFixtures.SUCCESSOR_GENERATION),
                        ConsultationFixtures.AT.plusSeconds(3)),
                "the successor acknowledges the answer");
        var links = service.links(acknowledged.task(),
                List.of(ConsultationFixtures.REVIEWER, ConsultationFixtures.SECOND_REVIEWER));

        var delivered = answered.askingTask().consultations().getFirst();
        var offered = successor.task();
        assertAll(
                () -> assertEquals(DeliveredTo.FACTS, delivered.deliveredTo(), "the answer is delivered as facts"),
                () -> assertEquals(ConsultationStatus.ANSWERED, delivered.status(),
                        "the delivered consultation is answered"),
                () -> assertEquals(Status.QUEUED, answered.askingTask().status(),
                        "the fenced asker is queued again"),
                () -> assertEquals(1, offered.consultations().size(), "the successor holds one consultation"),
                () -> assertEquals(ConsultationStatus.ANSWERED, offered.consultations().getFirst().status(),
                        "the successor's consultation is answered"),
                () -> assertEquals(ConsultationFixtures.ANSWER, offered.consultations().getFirst().answer(),
                        "the successor sees the answer"),
                () -> assertEquals(1, service.facts(ConsultationFixtures.ASKER).size(),
                        "the fenced asker has one fact"),
                () -> assertEquals(List.of(ConsultationFixtures.SECOND_REVIEWER),
                        links.stream().map(ConsultationLink::role).toList(),
                        "only the second reviewer is linked"));
    }

    @Test
    @DisplayName("a fourth consult link of a task is not offered and a fourth consultation is refused")
    void fourthConsultLinkNotOffered() {
        for (var role : List.of(ConsultationFixtures.REVIEWER, ConsultationFixtures.SECOND_REVIEWER,
                ConsultationFixtures.THIRD_REVIEWER)) {
            var opened = opened(role);
            serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, role);
            assertInstanceOf(ConsultationOutcome.Answered.class,
                    service.answer(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION,
                            ConsultationFixtures.ANSWER, ConsultationFixtures.AT),
                    "each of the three answers is accepted");
        }

        var fourthRole = "fourth-" + CoreGenerators.lowerCaseWords(3, 10).next();
        var asker = queue.read(ConsultationFixtures.ASKER).orElseThrow();
        var links = service.links(asker, List.of(ConsultationFixtures.REVIEWER, ConsultationFixtures.SECOND_REVIEWER,
                ConsultationFixtures.THIRD_REVIEWER, fourthRole));
        var fourth = assertInstanceOf(ConsultationOutcome.Refused.class,
                service.open(ConsultationFixtures.request(fourthRole, RoleClass.READ_ONLY)),
                "a fourth consultation is refused");

        assertAll(
                () -> assertEquals(3, asker.consultations().size(), "the asker keeps three consultations"),
                () -> assertTrue(links.isEmpty(), "a fourth link is not offered"),
                () -> assertEquals(ConsultationRefusal.CONSULTATION_BOUND_SPENT, fourth.refusal(),
                        "the bound is reported spent"));
    }

    @Test
    @DisplayName("a lost consultation is delivered with the status unavailable and no answer")
    void lostConsultationDeliveredUnavailable() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);

        var lost = assertInstanceOf(ConsultationOutcome.Answered.class,
                service.lost(opened.consultationId(), LostReason.ROLE_UNAVAILABLE, ConsultationFixtures.AT),
                "a lost consultation is delivered");
        var second = assertInstanceOf(ConsultationOutcome.Refused.class,
                service.lost(opened.consultationId(), LostReason.ROLE_UNAVAILABLE,
                        ConsultationFixtures.AT.plusSeconds(1)),
                "a second lost report is refused");

        var fact = lost.facts().getFirst();
        var consultation = queue.read(opened.consultationId()).orElseThrow();
        assertAll(
                () -> assertEquals(ConsultationStatus.UNAVAILABLE, fact.status(),
                        "the fact reports the unavailable status"),
                () -> assertEquals("unavailable", fact.wireStatus(), "the wire status is unavailable"),
                () -> assertNull(fact.answer(), "an unavailable fact carries no answer"),
                () -> assertEquals(DeliveredTo.WAIT, lost.askingTask().consultations().getFirst().deliveredTo(),
                        "the lost consultation is delivered to the wait"),
                () -> assertEquals(Status.EXECUTING, lost.askingTask().status(), "the asker keeps executing"),
                () -> assertEquals(Outcome.LOST, consultation.outcome(), "the consultation records the loss"),
                () -> assertEquals(LostReason.ROLE_UNAVAILABLE, consultation.reason(), "the loss keeps its reason"),
                () -> assertEquals(ConsultationRefusal.STALE_ENTITY, second.refusal(),
                        "the second loss reports a stale entity"));
    }

    @Test
    @DisplayName("while a consultation is open, no consult link is offered and a second one is refused")
    void oneOpenConsultationAtATime() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        var asker = queue.read(ConsultationFixtures.ASKER).orElseThrow();

        var links = service.links(asker,
                List.of(ConsultationFixtures.REVIEWER, ConsultationFixtures.SECOND_REVIEWER));
        var second = assertInstanceOf(ConsultationOutcome.Refused.class,
                service.open(ConsultationFixtures.request(ConsultationFixtures.ASKER,
                        ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.SECOND_REVIEWER)),
                "a second consultation while one is open is refused");

        assertAll(
                () -> assertTrue(links.isEmpty(), "no link is offered while consulting"),
                () -> assertEquals(Status.CONSULTING, asker.status(), "the asker is consulting"),
                () -> assertEquals(ConsultationRefusal.CONSULTATION_OPEN, second.refusal(),
                        "the refusal names the open consultation"),
                () -> assertEquals(opened.consultationId(), asker.consultations().getFirst().consultationId(),
                        "the asker carries the opened consultation"));
    }

    @Test
    @DisplayName("a consultation task offers no consult link: depth one")
    void depthOne() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        var consultation = queue.read(opened.consultationId()).orElseThrow();

        var links = service.links(consultation, List.of(ConsultationFixtures.SECOND_REVIEWER));
        var nested = assertInstanceOf(ConsultationOutcome.Refused.class,
                service.open(new ConsultationRequest(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION,
                        ConsultationFixtures.SECOND_REVIEWER, RoleClass.READ_ONLY, false,
                        List.of(ConsultationFixtures.SECOND_REVIEWER), ConsultationFixtures.QUESTION,
                        ConsultationFixtures.AT)),
                "a nested consultation is refused");

        assertAll(
                () -> assertEquals(Status.EXECUTING, consultation.status(),
                        "the consultation task keeps executing"),
                () -> assertTrue(links.isEmpty(), "a consultation task offers no link"),
                () -> assertEquals(ConsultationRefusal.CONSULTATION_DEPTH, nested.refusal(),
                        "the refusal names the depth bound"));
    }

    @Test
    @DisplayName("a question and an answer have 1 to 4000 characters, and a zero_tool role is refused")
    void textBoundsAndRoleClass() {
        var emptyQuestion = new ConsultationRequest(ConsultationFixtures.ASKER, ConsultationFixtures.ASKING_GENERATION,
                ConsultationFixtures.REVIEWER, RoleClass.READ_ONLY, false, List.of(ConsultationFixtures.REVIEWER), "",
                ConsultationFixtures.AT);
        var longQuestion = new ConsultationRequest(ConsultationFixtures.ASKER,
                ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.REVIEWER, RoleClass.READ_ONLY, false,
                List.of(ConsultationFixtures.REVIEWER), "x".repeat(4_001), ConsultationFixtures.AT);
        var zeroTool = ConsultationFixtures.request(ConsultationFixtures.REVIEWER, RoleClass.ZERO_TOOL);

        var empty = assertInstanceOf(ConsultationOutcome.Refused.class, service.open(emptyQuestion),
                "an empty question is refused");
        var tooLong = assertInstanceOf(ConsultationOutcome.Refused.class, service.open(longQuestion),
                "a question over 4000 characters is refused");
        var noProtocol = assertInstanceOf(ConsultationOutcome.Refused.class, service.open(zeroTool),
                "a zero tool role is refused");

        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        var emptyAnswer = assertInstanceOf(ConsultationOutcome.Refused.class,
                service.answer(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, "",
                        ConsultationFixtures.AT),
                "an empty answer is refused");

        assertAll(
                () -> assertEquals(ConsultationRefusal.INVALID_LINK_ARGS, empty.refusal(),
                        "the empty question reports invalid arguments"),
                () -> assertEquals(ConsultationRefusal.INVALID_LINK_ARGS, tooLong.refusal(),
                        "the long question reports invalid arguments"),
                () -> assertEquals(ConsultationRefusal.CLASS_MISMATCH, noProtocol.refusal(),
                        "the zero tool role reports a class mismatch"),
                () -> assertEquals(ConsultationRefusal.INVALID_LINK_ARGS, emptyAnswer.refusal(),
                        "the empty answer reports invalid arguments"),
                () -> assertEquals(2, queue.records().size(), "the queue holds the asker and the opened task"));
    }

    @Test
    @DisplayName("an answer is refused while the asking task does not carry the consultation")
    void answerRefusedWhenAskerDoesNotCarryTheConsultation() {
        queue.create(ConsultationFixtures.consultationTask("qt-00000000000000aa", ConsultationFixtures.ASKER,
                ConsultationFixtures.REVIEWER));
        serve("qt-00000000000000aa", ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);

        var refused = assertInstanceOf(ConsultationOutcome.Refused.class,
                service.answer("qt-00000000000000aa", ConsultationFixtures.CONSULTED_GENERATION,
                        ConsultationFixtures.ANSWER, ConsultationFixtures.AT),
                "an answer for a task without the consultation is refused");

        assertAll(
                () -> assertEquals(ConsultationRefusal.JOB_SCOPE_MISMATCH, refused.refusal(),
                        "the refusal names the job scope mismatch"),
                () -> assertEquals(Status.EXECUTING,
                        queue.read("qt-00000000000000aa").orElseThrow().status(),
                        "the consultation task keeps executing"),
                () -> assertTrue(service.facts(ConsultationFixtures.ASKER).isEmpty(),
                        "the asker receives no fact"));
    }

    @Test
    @DisplayName("an answer recorded for a wait the asking generation lost reaches the successor once")
    void answerThenFenceDeliversToTheSuccessorOnce() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        assertInstanceOf(ConsultationOutcome.Answered.class,
                service.answer(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION,
                        ConsultationFixtures.ANSWER, ConsultationFixtures.AT),
                "the answer is recorded before the fence");
        protocol.fence(ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.AT.plusSeconds(1));
        var repaired = service.reconcile(ConsultationFixtures.AT.plusSeconds(2), Duration.ofSeconds(60));

        var successor = assertInstanceOf(WaitAnswer.Offered.class, protocol.wait(
                        new WaitRequest(ConsultationFixtures.SUCCESSOR_GENERATION, ConsultationFixtures.ASKER_ROLE,
                                ConsultationFixtures.DIGEST, ConsultationFixtures.DIGEST, 3),
                        ConsultationFixtures.AT.plusSeconds(2)),
                "the successor is offered the recorded answer");
        var acknowledged = assertInstanceOf(CallResult.Accepted.class, protocol.acknowledge(
                        new TaskCall(ConsultationFixtures.ASKER, ConsultationFixtures.SUCCESSOR_GENERATION),
                        ConsultationFixtures.AT.plusSeconds(3)),
                "the successor acknowledges the recorded answer");
        var links = service.links(acknowledged.task(),
                List.of(ConsultationFixtures.REVIEWER, ConsultationFixtures.SECOND_REVIEWER));
        var recorded = queue.read(ConsultationFixtures.ASKER).orElseThrow().consultations().getFirst();

        assertAll(
                () -> assertEquals(1, repaired, "one delivery is repaired"),
                () -> assertEquals(DeliveredTo.FACTS, recorded.deliveredTo(), "the answer is delivered as facts"),
                () -> assertEquals(1, successor.task().consultations().size(),
                        "the successor holds one consultation"),
                () -> assertEquals(ConsultationFixtures.ANSWER,
                        successor.task().consultations().getFirst().answer(),
                        "the successor sees the recorded answer"),
                () -> assertEquals(List.of(ConsultationFixtures.SECOND_REVIEWER),
                        links.stream().map(ConsultationLink::role).toList(),
                        "only the second reviewer is linked"));
    }

    @Test
    @DisplayName("an unavailable delivery to a successor leaves the role open to a fresh consultation")
    void unavailableDeliveredToSuccessorAllowsReconsult() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        protocol.fence(ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.AT);
        assertInstanceOf(ConsultationOutcome.Answered.class,
                service.lost(opened.consultationId(), LostReason.ROLE_UNAVAILABLE, ConsultationFixtures.AT),
                "A lost consultation is delivered as answered");

        var successor = assertInstanceOf(WaitAnswer.Offered.class, protocol.wait(
                        new WaitRequest(ConsultationFixtures.SUCCESSOR_GENERATION, ConsultationFixtures.ASKER_ROLE,
                                ConsultationFixtures.DIGEST, ConsultationFixtures.DIGEST, 3),
                        ConsultationFixtures.AT.plusSeconds(1)),
                "the successor is offered the unavailable consultation");
        var acknowledged = assertInstanceOf(CallResult.Accepted.class, protocol.acknowledge(
                        new TaskCall(ConsultationFixtures.ASKER, ConsultationFixtures.SUCCESSOR_GENERATION),
                        ConsultationFixtures.AT.plusSeconds(2)),
                "the successor acknowledges the consultation");
        var links = service.links(acknowledged.task(), List.of(ConsultationFixtures.REVIEWER));

        assertAll(
                () -> assertEquals(ConsultationStatus.UNAVAILABLE,
                        successor.task().consultations().getFirst().status(),
                        "the successor sees the unavailable consultation"),
                () -> assertEquals(List.of(ConsultationFixtures.REVIEWER),
                        links.stream().map(ConsultationLink::role).toList(),
                        "the role stays open for a fresh consultation"));
    }

    @Test
    @DisplayName("a consultation task refuses submit and infeasible: it offers only submit:answer")
    void consultationOffersOnlyItsAnswer() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        var call = new TaskCall(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION);

        var submit = assertInstanceOf(CallResult.Refused.class, protocol.submit(call, ConsultationFixtures.AT),
                "a consultation task refuses submit");
        var infeasible = assertInstanceOf(CallResult.Refused.class, protocol.infeasible(call, ConsultationFixtures.AT),
                "a consultation task refuses infeasible");

        assertAll(
                () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, submit.refusal(),
                        "the submit names the missing link"),
                () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, infeasible.refusal(),
                        "the infeasible names the missing link"));
    }

    @Test
    @DisplayName("a role the state does not declare is refused")
    void undeclaredRoleRefused() {
        var refused = assertInstanceOf(ConsultationOutcome.Refused.class,
                service.open(ConsultationFixtures.request(ConsultationFixtures.REVIEWER,
                        List.of(ConsultationFixtures.SECOND_REVIEWER))),
                "a role the state does not declare is refused");

        assertAll(
                () -> assertEquals(ConsultationRefusal.LINK_NOT_AVAILABLE, refused.refusal(),
                        "the refusal names the missing link"),
                () -> assertEquals(1, queue.records().size(), "only the asker is recorded"));
    }

    @Test
    @DisplayName("a consultation closed without the service is repaired to unavailable")
    void reconcileSettlesAConsultationClosedWithoutTheService() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        assertInstanceOf(CallResult.Accepted.class, protocol.report(
                        new TaskCall(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION),
                        AttemptEnd.WITHDRAWN, 3, ConsultationFixtures.AT),
                "the consultation is withdrawn outside the service");

        var repaired = service.reconcile(ConsultationFixtures.AT.plusSeconds(1), Duration.ofSeconds(60));
        var fact = service.facts(ConsultationFixtures.ASKER).getFirst();

        assertAll(
                () -> assertEquals(1, repaired, "one consultation is repaired"),
                () -> assertEquals(ConsultationStatus.UNAVAILABLE, fact.status(),
                        "the repaired consultation is unavailable"),
                () -> assertEquals(0, service.reconcile(ConsultationFixtures.AT.plusSeconds(2),
                        Duration.ofSeconds(60)), "a second reconcile repairs nothing"));
    }

    @Test
    @DisplayName("an open consultation whose task was never created is repaired after the grace")
    void reconcileRepairsAnOpenEntryWithoutAConsultationTask() {
        queue.updateAll(records -> records.stream()
                .map(task -> ConsultationFixtures.ASKER.equals(task.queueTaskId())
                        ? ConsultationFixtures.askingWithOrphan("qt-00000000000000bb") : task)
                .toList());

        var early = service.reconcile(ConsultationFixtures.AT.plusSeconds(30), Duration.ofSeconds(60));
        var repaired = service.reconcile(ConsultationFixtures.AT.plusSeconds(61), Duration.ofSeconds(60));
        var asker = queue.read(ConsultationFixtures.ASKER).orElseThrow();

        assertAll(
                () -> assertEquals(0, early, "the grace period repairs nothing"),
                () -> assertEquals(1, repaired, "the consultation is repaired after the grace"),
                () -> assertEquals(ConsultationStatus.UNAVAILABLE, asker.consultations().getFirst().status(),
                        "the orphaned consultation is unavailable"),
                () -> assertEquals(DeliveredTo.WAIT, asker.consultations().getFirst().deliveredTo(),
                        "the orphaned consultation stays at the wait"),
                () -> assertEquals(Status.EXECUTING, asker.status(), "the asker keeps executing"),
                () -> assertEquals(0, service.reconcile(ConsultationFixtures.AT.plusSeconds(62),
                        Duration.ofSeconds(60)), "a second reconcile repairs nothing"));
    }

    @Test
    @DisplayName("a lost consultation recorded for a wait is repaired to the successor's facts")
    void lostThenFenceRepairsTheDurableDeliveryToFacts() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        assertInstanceOf(ConsultationOutcome.Answered.class,
                service.lost(opened.consultationId(), LostReason.ROLE_UNAVAILABLE, ConsultationFixtures.AT),
                "the lost consultation is recorded for the wait");
        protocol.fence(ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.AT.plusSeconds(1));

        var repaired = service.reconcile(ConsultationFixtures.AT.plusSeconds(2), Duration.ofSeconds(60));
        var entry = queue.read(ConsultationFixtures.ASKER).orElseThrow().consultations().getFirst();

        assertAll(
                () -> assertEquals(1, repaired, "one delivery is repaired"),
                () -> assertEquals(ConsultationStatus.UNAVAILABLE, entry.status(),
                        "the repaired entry is unavailable"),
                () -> assertEquals(DeliveredTo.FACTS, entry.deliveredTo(), "the entry is delivered as facts"),
                () -> assertNull(entry.answer(), "the lost entry carries no answer"));
    }

    @Test
    @DisplayName("the consultation task carries the caller's form downgrade")
    void consultationTaskCarriesTheCallersFormDowngrade() {
        var opened = assertInstanceOf(ConsultationOutcome.Opened.class,
                service.open(ConsultationFixtures.requestWithDowngrade(ConsultationFixtures.REVIEWER)),
                "the consultation opens with the downgrade");

        assertTrue(queue.read(opened.consultationId()).orElseThrow().formDowngraded(),
                "the consultation task carries the downgrade");
    }

    @Test
    @DisplayName("a creation failure propagates and leaves the entry for the reconciliation")
    void createFailurePropagatesAndLeavesTheEntryForReconcile() {
        var delegate = new ConsultTestLocks();
        LockManager locks = createMock(LockManager.class);
        expect(locks.openTransaction()).andAnswer(delegate::openTransaction).once();
        expect(locks.openTransaction())
                .andThrow(new UncheckedIOException(new IOException(WorkflowGenerators.identifiers(10, 40).next()))).once();
        expect(locks.openTransaction()).andAnswer(delegate::openTransaction).anyTimes();
        replay(locks);
        var failing = new ConsultationService(QueueStore.ofProject(base, "project-a", locks), QueueTaskId::random,
                ScopeIntegrityHold.NEVER);
        var request = ConsultationFixtures.request(ConsultationFixtures.ASKER,
                ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.REVIEWER);

        assertThrows(UncheckedIOException.class, () -> failing.open(request),
                "the creation failure propagates");
        var asker = queue.read(ConsultationFixtures.ASKER).orElseThrow();
        var repaired = failing.reconcile(ConsultationFixtures.AT.plusSeconds(61), Duration.ofSeconds(60));

        assertAll(
                () -> assertEquals(Status.CONSULTING, asker.status(), "the asker keeps consulting"),
                () -> assertEquals(ConsultationStatus.OPEN, asker.consultations().getFirst().status(),
                        "the consultation entry stays open"),
                () -> assertEquals(1, repaired, "the reconciliation repairs the entry"),
                () -> assertEquals(ConsultationStatus.UNAVAILABLE,
                        queue.read(ConsultationFixtures.ASKER).orElseThrow().consultations().getFirst().status(),
                        "the repaired entry is unavailable"));
    }

    private ConsultationOutcome.Opened opened(String role) {
        var request = ConsultationFixtures.request(ConsultationFixtures.ASKER,
                ConsultationFixtures.ASKING_GENERATION, role);
        return assertInstanceOf(ConsultationOutcome.Opened.class, service.open(request),
                "a refusal-free task opens a consultation");
    }

    private void serve(String consultationId, String generation, String role) {
        var answer = protocol.wait(new WaitRequest(generation, role, ConsultationFixtures.DIGEST,
                ConsultationFixtures.DIGEST, 3), ConsultationFixtures.AT);
        var offered = assertInstanceOf(WaitAnswer.Offered.class, answer,
                "the consulted generation is offered the answer");
        assertEquals(consultationId, offered.task().queueTaskId(),
                "the offered task carries the consultation id");
        assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(new TaskCall(consultationId, generation), ConsultationFixtures.AT),
                "the consulted generation acknowledges the task");
    }

    // --- D7: a held scope's consultation link refuses and offers nothing --------------------

    /** @return a service whose integrity port holds exactly the given scopes */
    private ConsultationService heldService(Scope... heldScopes) {
        ScopeIntegrityHold hold = createMock(ScopeIntegrityHold.class);
        var held = Set.of(heldScopes);
        expect(hold.isHeld(EasyMock.anyObject(Scope.class)))
                .andAnswer(() -> held.contains(getCurrentArguments()[0])).anyTimes();
        replay(hold);
        return new ConsultationService(queue, QueueTaskId::random, hold);
    }

    @Test
    @DisplayName("open of a held scope is refused integrity_held and creates nothing")
    void openHeldScopeRefused() {
        var held = heldService(ConsultationFixtures.planScope());
        var request = ConsultationFixtures.request(ConsultationFixtures.ASKER,
                ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.REVIEWER);

        var outcome = assertInstanceOf(ConsultationOutcome.Refused.class, held.open(request),
                "the held scope's open is refused");

        var asker = queue.read(ConsultationFixtures.ASKER).orElseThrow();
        assertAll(
                () -> assertEquals(ConsultationRefusal.INTEGRITY_HELD, outcome.refusal(),
                        "the refusal is the integrity hold"),
                () -> assertEquals(Status.EXECUTING, asker.status(), "the asking task is unchanged"),
                () -> assertTrue(asker.consultations().isEmpty(), "no consultation was recorded on the asker"));
    }

    @Test
    @DisplayName("answer of a held scope is refused integrity_held and closes nothing")
    void answerHeldScopeRefused() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        serve(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION, ConsultationFixtures.REVIEWER);
        var held = heldService(ConsultationFixtures.planScope());

        var outcome = assertInstanceOf(ConsultationOutcome.Refused.class,
                held.answer(opened.consultationId(), ConsultationFixtures.CONSULTED_GENERATION,
                        ConsultationFixtures.ANSWER, ConsultationFixtures.AT),
                "the held scope's answer is refused");

        var consultation = queue.read(opened.consultationId()).orElseThrow();
        var asker = queue.read(ConsultationFixtures.ASKER).orElseThrow();
        assertAll(
                () -> assertEquals(ConsultationRefusal.INTEGRITY_HELD, outcome.refusal(),
                        "the refusal is the integrity hold"),
                () -> assertEquals(Status.EXECUTING, consultation.status(),
                        "the consultation task is not closed"),
                () -> assertEquals(Status.CONSULTING, asker.status(), "the asking task still consults"));
    }

    @Test
    @DisplayName("links of a held scope offer nothing")
    void linksHeldScopeEmpty() {
        var held = heldService(ConsultationFixtures.planScope());
        var asker = queue.read(ConsultationFixtures.ASKER).orElseThrow();

        assertTrue(held.links(asker, List.of(ConsultationFixtures.REVIEWER)).isEmpty(),
                "a held scope is offered no consultation link");
    }

    @Test
    @DisplayName("server-side lost, reconcile and facts keep their course under a hold")
    void serverSideCallsContinueUnderHold() {
        var opened = opened(ConsultationFixtures.REVIEWER);
        var held = heldService(ConsultationFixtures.planScope());

        var facts = held.facts(ConsultationFixtures.ASKER);
        var lost = held.lost(opened.consultationId(), LostReason.WITHDRAWN, ConsultationFixtures.AT);
        var reconciled = held.reconcile(ConsultationFixtures.AT.plusSeconds(121), Duration.ofSeconds(60));

        assertAll(
                () -> assertEquals(1, facts.size(), "the facts read still answers under a hold"),
                () -> assertInstanceOf(ConsultationOutcome.Answered.class, lost,
                        "the server-side lost settles a consultation under a hold"),
                () -> assertEquals(0, reconciled, "reconcile runs without a refusal under a hold"));
    }

    @Test
    @DisplayName("matched control: a scope that is not held opens as before")
    void unheldScopeOpensAsBefore() {
        var unheld = heldService(new Scope(ScopeType.PLAN, "plan-b"));
        var request = ConsultationFixtures.request(ConsultationFixtures.ASKER,
                ConsultationFixtures.ASKING_GENERATION, ConsultationFixtures.REVIEWER);

        assertInstanceOf(ConsultationOutcome.Opened.class, unheld.open(request),
                "an unheld scope opens its consultation");
    }
}
