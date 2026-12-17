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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;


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
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;
import de.planmarshall.core.queue.QueueTaskRecord.Lease;
import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.queue.QueueTaskRecord.SignalName;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatus.Integrity;
import de.planmarshall.core.store.WorkflowStatus.PendingCondition;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.consult.ConsultationService;
import de.planmarshall.workflow.consult.HeldScopePolicy;

/**
 * The integrity hold in the task protocol (State Catalogue § Conditions, {@code integrity_breach}): a scope under the
 * condition is offered no task and refuses every call of its tasks {@code integrity_held}, changing nothing; the fence
 * is answered first; and another scope's task is offered as before.
 * <p>
 * The queue task ids and the condition are the fixture's contract; the role, the entity and the state come from
 * {@link TaskFixtures}.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the refusal cases call one throwing method per case, by design
@DisplayName("Task protocol under an integrity hold")
class TaskProtocolIntegrityHoldTest {

    // The queue task ids are the fixture's contract, as is the second plan the matched control works in.
    private static final String HELD_TASK = "qt-0000000000000001";
    private static final String OTHER_TASK = "qt-0000000000000002";
    private static final Scope OTHER_SCOPE = new Scope(ScopeType.PLAN, "plan-b");
    private static final String PROJECT = "project-a";

    // The condition kinds and the digests are the contract the status store persists, not fixture values.
    private static final String INTEGRITY_BREACH = "integrity_breach";
    private static final String CONFIG_DRIFT = "config_drift";
    private static final String FACTS = "{\"causes\":[]}";
    private static final String RECORDED_DIGEST = "a".repeat(64);
    private static final String CURRENT_DIGEST = "b".repeat(64);

    private static final OffTrackSignal SIGNAL = new OffTrackSignal(SignalName.EDIT_CHURN, SignalAction.RESTART, 8, 7);

    @BeforeEach
    void reseedFixtures() {
        TaskFixtures.reseed();
    }

    /** The links of a task entity, each a call of the protocol that a held scope refuses. */
    private enum Link {

        ACKNOWLEDGE("acknowledge"),
        SUBMIT("submit"),
        INFEASIBLE("infeasible"),
        REPORT("report"),
        HOLD("hold"),
        SUSPEND("suspend"),
        FALLBACK("fallback"),
        OFF_TRACK("offTrack"),
        ACKNOWLEDGE_ANSWER("acknowledgeAnswer"),
        AGENT_STARTED("agentStarted");

        /** The protocol's method this case calls; the inventory test holds it against the protocol's surface. */
        private final String method;

        Link(String method) {
            this.method = method;
        }

        private CallResult call(TaskProtocol protocol, TaskCall call) {
            var at = TaskFixtures.AT.plusSeconds(1);
            return switch (this) {
                case ACKNOWLEDGE -> protocol.acknowledge(call, at);
                case SUBMIT -> protocol.submit(call, at);
                case INFEASIBLE -> protocol.infeasible(call, at);
                case REPORT -> protocol.report(call, AttemptEnd.RESTART, 3, at);
                case HOLD -> protocol.hold(call, TaskFixtures.holdContinuation(), at);
                case SUSPEND -> protocol.suspend(call, TaskFixtures.holdContinuation(), at);
                case FALLBACK -> protocol.fallback(call, FallbackReason.RESUME_EXPIRED, at);
                case OFF_TRACK -> protocol.offTrack(call, SIGNAL, 3, at);
                case ACKNOWLEDGE_ANSWER -> protocol.acknowledgeAnswer(call, at);
                case AGENT_STARTED -> protocol.agentStarted(call,
                        new SecurityAudit.Event("/usr/local/bin/acme-cli", call.generationId(), call.queueTaskId(), 1,
                                at),
                        3);
            };
        }
    }

    @Test
    @DisplayName("every public call of a task is a case of the inventory")
    void everyCallOfATaskIsInventoried() {
        var inventoried = Arrays.stream(Link.values()).map(link -> link.method).collect(Collectors.toSet());
        var calls = Arrays.stream(TaskProtocol.class.getMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> method.getParameterCount() > 0 && method.getParameterTypes()[0] == TaskCall.class)
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertEquals(calls, inventoried, "the inventory names every public call of a task");
    }

    /**
     * The consultation service's public calls, each carrying its held-scope classification on the authoritative
     * method (PLAN-CL-17 D7): a new public call without {@link de.planmarshall.workflow.consult.HeldScopePolicy}
     * fails this inventory until its held behaviour is decided; {@code ConsultationServiceTest} covers the behaviour.
     */
    @Test
    @DisplayName("every public call of the consultation service is classified for a held scope")
    void everyConsultationCallIsClassified() {
        var calls = Arrays.stream(ConsultationService.class.getMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()))
                .filter(method -> method.getDeclaringClass() == ConsultationService.class)
                .toList();
        var unclassified = calls.stream()
                .filter(method -> !method.isAnnotationPresent(
                        HeldScopePolicy.class))
                .map(Method::getName)
                .toList();

        assertAll(
                () -> assertFalse(calls.isEmpty(), "the consultation service publishes public calls"),
                () -> assertEquals(List.of(), unclassified,
                        "every public consultation call carries its held-scope policy"));
    }

    private record Harness(QueueStore queue, TaskProtocol protocol, Set<Scope> held) {
    }

    private static Harness harness(Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        var held = new HashSet<Scope>();
        held.add(TaskFixtures.planScope());
        var protocol = TaskProtocol.builder(queue, locks)
                .integrityHold(TaskFixtures.integrityHold(held))
                .build();
        return new Harness(queue, protocol, held);
    }

    /**
     * @param id    the task
     * @param scope the scope of the task
     * @return the task as a generation's acknowledged attempt leaves it: executing, leased and with one attempt
     */
    private static QueueTaskRecord executing(String id, Scope scope) {
        return TaskFixtures.queued(id, TaskFixtures.ROLE)
                .scope(scope)
                .status(Status.EXECUTING)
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
                .build();
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(Link.class)
    @DisplayName("every link of a held scope is refused integrity_held and changes nothing")
    void everyLinkIsRefused(Link link, @TempDir Path base) {
        var harness = harness(base);
        harness.queue().create(executing(HELD_TASK, TaskFixtures.planScope()));
        var call = new TaskCall(HELD_TASK, TaskFixtures.GENERATION);
        var recordPath = harness.queue().recordPath(HELD_TASK);
        var before = bytesOf(recordPath);

        var refused = assertInstanceOf(CallResult.Refused.class, link.call(harness.protocol(), call),
                "a call of a held scope is refused");

        assertAll(
                () -> assertEquals(TaskRefusal.INTEGRITY_HELD, refused.refusal(),
                        "the refusal names the scope's integrity hold"),
                () -> assertEquals(HELD_TASK, refused.task().queueTaskId(),
                        "the refusal carries the entity's representation"),
                () -> assertArrayEquals(before, bytesOf(recordPath),
                        "the refused call writes nothing to the record"),
                () -> assertEquals(Status.EXECUTING, harness.queue().read(HELD_TASK).orElseThrow().status(),
                        "the refused call leaves the task executing"));
    }

    private static byte[] bytesOf(Path path) {
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    @DisplayName("a held scope's queued task is offered to no worker")
    void heldScopeOffersNoTask(@TempDir Path base) {
        var harness = harness(base);
        harness.queue().create(TaskFixtures.queued(HELD_TASK, TaskFixtures.ROLE).build());

        var whileHeld = harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);
        var queuedWhileHeld = harness.queue().read(HELD_TASK).orElseThrow();
        harness.held().remove(TaskFixtures.planScope());
        var afterRelease = harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.GENERATION),
                TaskFixtures.AT.plusSeconds(1));

        assertAll(
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), whileHeld,
                        "a held scope is answered no task"),
                () -> assertEquals(Status.QUEUED, queuedWhileHeld.status(), "a held scope leaves the task queued"),
                () -> assertNull(queuedWhileHeld.lease(), "a held scope leases no task"),
                () -> assertInstanceOf(WaitAnswer.Offered.class, afterRelease,
                        "the released scope offers its queued task"));
    }

    @Test
    @DisplayName("a generation that holds a task of a held scope is answered no task")
    void heldTaskIsNotReoffered(@TempDir Path base) {
        var harness = harness(base);
        harness.queue().create(executing(HELD_TASK, TaskFixtures.planScope()));

        var answer = harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.GENERATION),
                TaskFixtures.AT.plusSeconds(1));
        var held = harness.queue().read(HELD_TASK).orElseThrow();

        assertAll(
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), answer,
                        "the held task is not re-offered to its holder"),
                () -> assertEquals(Status.EXECUTING, held.status(), "the held task keeps executing"),
                () -> assertEquals(1, held.attempts().size(), "the held task keeps its one attempt"));
    }

    @Test
    @DisplayName("the fence is answered before the integrity hold")
    void fenceIsAnsweredFirst(@TempDir Path base) {
        var harness = harness(base);
        harness.queue().create(executing(HELD_TASK, TaskFixtures.planScope()));
        harness.protocol().fence(TaskFixtures.GENERATION, TaskFixtures.AT);

        var refused = assertInstanceOf(CallResult.Refused.class,
                harness.protocol().acknowledge(new TaskCall(HELD_TASK, TaskFixtures.GENERATION),
                        TaskFixtures.AT.plusSeconds(1)),
                "a fenced generation's call is refused");

        assertEquals(TaskRefusal.GENERATION_FENCED, refused.refusal(), "the fence is answered first");
    }

    @Test
    @DisplayName("the job's end is answered before the integrity hold")
    void jobEndIsAnsweredFirst(@TempDir Path base) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(executing(HELD_TASK, TaskFixtures.planScope()));
        var held = new HashSet<Scope>();
        held.add(TaskFixtures.planScope());
        var protocol = TaskProtocol.builder(queue, locks)
                .integrityHold(TaskFixtures.integrityHold(held))
                .jobState(TaskFixtures.GENERATION::equals)
                .build();

        var refused = assertInstanceOf(CallResult.Refused.class,
                protocol.acknowledge(new TaskCall(HELD_TASK, TaskFixtures.GENERATION), TaskFixtures.AT.plusSeconds(1)),
                "an ended job's call is refused");

        assertEquals(TaskRefusal.JOB_ENDED, refused.refusal(), "the job's end is answered first");
    }

    @Test
    @DisplayName("the hold of one scope leaves another scope's task offerable")
    void holdOfOneScopeLeavesAnotherOfferable(@TempDir Path base) {
        var harness = harness(base);
        harness.queue().create(TaskFixtures.queued(HELD_TASK, TaskFixtures.ROLE).build());
        harness.queue().create(TaskFixtures.queued(OTHER_TASK, TaskFixtures.ROLE).scope(OTHER_SCOPE).build());

        var answer = harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);
        var heldTask = harness.queue().read(HELD_TASK).orElseThrow();

        assertAll(
                () -> assertEquals(OTHER_TASK, TaskFixtures.task(answer).queueTaskId(),
                        "the unheld scope's task is the one offered"),
                () -> assertEquals(Status.QUEUED, heldTask.status(), "the held task stays queued"));
    }

    @Test
    @DisplayName("a stored integrity breach withholds the scope's offer through the port")
    void storedBreachWithholdsTheOffer(@TempDir Path base) {
        var harness = storedPortHarness(base, INTEGRITY_BREACH);
        harness.queue().create(TaskFixtures.queued(HELD_TASK, TaskFixtures.ROLE).build());

        var answer = harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);
        var heldTask = harness.queue().read(HELD_TASK).orElseThrow();

        assertAll(
                () -> assertEquals(new WaitAnswer.WaitAgain(WaitAnswer.WaitAgainReason.NO_TASK), answer,
                        "the stored breach is answered no task"),
                () -> assertEquals(Status.QUEUED, heldTask.status(), "the stored breach leaves it queued"));
    }

    @Test
    @DisplayName("Matched control: another stored condition offers the scope's task")
    void storedOtherConditionOffersTheTask(@TempDir Path base) {
        var harness = storedPortHarness(base, CONFIG_DRIFT);
        harness.queue().create(TaskFixtures.queued(HELD_TASK, TaskFixtures.ROLE).build());

        var answer = harness.protocol().wait(TaskFixtures.waitFor(TaskFixtures.GENERATION), TaskFixtures.AT);

        assertAll(
                () -> assertInstanceOf(WaitAnswer.Offered.class, answer,
                        "another condition leaves the task offerable"),
                () -> assertEquals(HELD_TASK, TaskFixtures.task(answer).queueTaskId(),
                        "the offered task is the scope's queued one"));
    }

    /**
     * @param base the runtime base
     * @param kind the condition the plan's status store carries
     * @return a harness over the real {@link StoredScopeIntegrityHold} of the project
     */
    private static Harness storedPortHarness(Path base, String kind) {
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, PROJECT, locks);
        writeCondition(base, kind);
        var protocol = TaskProtocol.builder(queue, locks)
                .integrityHold(new StoredScopeIntegrityHold(base, PROJECT))
                .build();
        return new Harness(queue, protocol, Set.of());
    }

    private static void writeCondition(Path base, String kind) {
        var store = new WorkflowStatusStore(JournalScope.plan(base, PROJECT, TaskFixtures.PLAN));
        var condition = PendingCondition.builder()
                .kind(kind)
                .remedyAttempts(0)
                .integrities(INTEGRITY_BREACH.equals(kind)
                        ? List.of(new Integrity("store_tampered", "mcp/status.json", RECORDED_DIGEST, CURRENT_DIGEST))
                        : List.of())
                .facts(FACTS)
                .raisedAt(TaskFixtures.AT)
                .build();
        var status = WorkflowStatus.builder()
                .scopeType(JournalScopeType.PLAN)
                .scopeId(TaskFixtures.PLAN)
                .phase("phase-5-execute")
                .state(TaskFixtures.STATE)
                .callStack(List.of())
                .policyCounters(Map.of())
                .waiverRequests(List.of())
                .retryCounters(RetryCounters.empty())
                .activeJobs(Map.of())
                .activeTasks(Map.of())
                .pendingCondition(condition)
                .createdAt(TaskFixtures.AT)
                .phaseEnteredAt(TaskFixtures.AT)
                .updatedAt(TaskFixtures.AT)
                .retained(Map.of())
                .build();
        try {
            Files.createDirectories(store.store().getParent());
            Files.write(store.store(), WorkflowStatusCodec.write(status));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
