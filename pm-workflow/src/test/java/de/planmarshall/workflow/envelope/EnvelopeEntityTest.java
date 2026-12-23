/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.PlanTaskCodec;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Disposition;
import de.planmarshall.core.store.PlanTaskRecord.DispositionBy;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.ServedModels;
import de.planmarshall.core.store.TaskSnapshot;
import de.planmarshall.core.store.TaskSubmit;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.envelope.EnvelopeEntity.Result;
import de.planmarshall.workflow.envelope.EnvelopeEntity.State;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Completed;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Indeterminate;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.NotAccepted;
import de.planmarshall.workflow.envelope.TaskSubmitVerification.Rejected;
import de.planmarshall.workflow.task.TaskRefusal;
import de.planmarshall.workflow.task.TestLocks;

/**
 * The envelope entity unit: the states {@code envelope.task.active}, {@code envelope.task.awaiting_answer} and
 * {@code envelope.completed}, their offered links, {@code facts.task_id}, the early ends with the closed
 * {@code yield_reason} and the single-transaction allocation of the moved tasks.
 */
@EnableGeneratorController
@DisplayName("Envelope entity state machine")
@SuppressWarnings("java:S5778") // the lambdas stage the refused commit; hoisting the crash setup hides the case
class EnvelopeEntityTest {

    private static final Instant AT = Instant.parse("2026-12-20T10:15:30Z");
    private static final String PROJECT = "project-a";
    private static final String PLAN = "plan-a";
    private static final String ACTIVITY = "activity.jsonl";
    // The local-API path of the plan's activity journal.
    private static final String DETAIL_PATH = "pm://plans/plan-a/activity";

    private static String title() {
        return Generators.letterStrings(5, 18).next();
    }

    private static PlanTaskRecord task(String taskId, String deliverable, Status status) {
        return task(taskId, deliverable, status, List.of());
    }

    private static PlanTaskRecord task(String taskId, String deliverable, Status status, List<String> dependsOn) {
        var builder = PlanTaskRecord.builder()
                .taskId(taskId)
                .deliverableId(deliverable)
                .title(title())
                .profile(Profile.IMPLEMENTATION)
                .status(status)
                .dependsOn(dependsOn)
                .derivationDependsOn(dependsOn)
                .skills(List.of())
                .targetFiles(List.of())
                .steps(List.of(Step.builder().stepNumber(1).description(title()).status(StepStatus.PENDING).build()));
        if (status == Status.INFEASIBLE) {
            builder.disposition(Disposition.builder().by(DispositionBy.WORKER).reason(title()).recordedAt(AT).build());
        } else if (status == Status.REMOVED) {
            builder.disposition(Disposition.builder().by(DispositionBy.MODEL).reason(title()).recordedAt(AT).build());
        }
        return builder.build();
    }

    private static PlanTaskRecord pending(String taskId, String deliverable) {
        return task(taskId, deliverable, Status.PENDING);
    }

    private static PlanTaskRecord completed(String taskId, String deliverable) {
        return task(taskId, deliverable, Status.COMPLETED);
    }

    /** The accepted settlement of the entity's current task, as the accepting transaction answers it. */
    private static Result accept(EnvelopeEntity entity) {
        return entity.settled(Completed.builder()
                .task(completed(entity.factsTaskId(), entity.currentTask().deliverableId())).build());
    }

    private static EnvelopeEntity twoDeliverables() {
        return EnvelopeEntity.start("envelope-1",
                List.of(pending("TASK-001", "D1"), pending("TASK-002", "D2")));
    }

    private static EnvelopeEntity fourTasksAt(String envelopeId, List<PlanTaskRecord> tasks, int index) {
        return EnvelopeEntity.builder().envelopeId(envelopeId).state(State.TASK_ACTIVE).planTasks(tasks)
                .currentIndex(index).build();
    }

    private static MetricsRow metricsRow() {
        return MetricsRow.builder()
                .queueTaskId("qt-0000000000000001")
                .attempt(1)
                .role("writer")
                .jobId("l-0123456789abcdef")
                .generationId("l-0123456789abcdef")
                .harness("opencode")
                .harnessVersion("1.0.0")
                .model("model-a")
                .servedModels(ServedModels.unmeasured())
                .form(MetricsRow.Form.FRESH)
                .phase(MetricsRow.Phase.PHASE_5_EXECUTE)
                .envelopeId("envelope-1")
                .outcome(MetricsRow.Outcome.SUBMITTED)
                .causeClass(MetricsRow.CauseClass.BENIGN)
                .spendClass(MetricsRow.SpendClass.SUBMITTED)
                .population(MetricsRow.Population.MODEL_JOB)
                .usage(new HarnessUsage(Measurement.measured(1), Measurement.measured(1),
                        Measurement.measured(0), Measurement.measured(0), Measurement.measured(0),
                        Measurement.measured(0), null, null))
                .durationMs(1L)
                .durationBasis(MetricsRow.DurationBasis.PROCESS)
                .recordedAt(AT)
                .build();
    }

    @Nested
    @DisplayName("states, links and facts")
    class StatesAndLinks {

        @Test
        @DisplayName("starts active offering submit, ask, infeasible and yield of the current task")
        void startsActiveWithOfferedLinks() {
            var entity = twoDeliverables();

            assertAll("The initial active state",
                    () -> assertEquals(State.TASK_ACTIVE, entity.state(), "The entity starts active"),
                    () -> assertEquals("envelope.task.active", entity.state().wireName(),
                            "The state carries its catalogue name"),
                    () -> assertEquals("TASK-001", entity.factsTaskId(), "facts.task_id names the first task"),
                    () -> assertEquals(List.of("submit:TASK-001", "ask:TASK-001", "infeasible:TASK-001",
                            "yield:envelope-1"), entity.links(), "The active state offers its four links"));
        }

        @Test
        @DisplayName("an accepted settlement advances facts.task_id to the next task and completes at the last")
        void acceptedSettlementAdvancesTheTask() {
            var started = EnvelopeEntity.start("envelope-1",
                    List.of(pending("TASK-001", "D1"), pending("TASK-002", "D1"), pending("TASK-003", "D1")));

            var first = accept(started);
            var second = accept(first.entity());
            var third = accept(second.entity());

            assertAll("The sequential advancement",
                    () -> assertTrue(first.accepted(), "The first settlement is accepted"),
                    () -> assertEquals(Status.COMPLETED, first.entity().planTasks().getFirst().status(),
                            "The entity holds the completed task"),
                    () -> assertEquals("TASK-002", first.entity().factsTaskId(),
                            "facts.task_id follows the entity"),
                    () -> assertEquals(List.of("submit:TASK-002", "ask:TASK-002", "infeasible:TASK-002",
                            "yield:envelope-1"), first.entity().links(), "The links name the new current task"),
                    () -> assertEquals("TASK-003", second.entity().factsTaskId(),
                            "facts.task_id advances again"),
                    () -> assertEquals(State.COMPLETED, third.entity().state(), "The last task completes the entity"),
                    () -> assertTrue(third.entity().links().isEmpty(), "The completed state offers no link"),
                    () -> assertNull(third.entity().yieldReason(), "The last task records no early yield reason"));
        }

        @Test
        @DisplayName("ask where the task continues rests in awaiting_answer with only ack once answered")
        void askContinuingRestsAwaitingAnswer() {
            var entity = twoDeliverables();

            var awaiting = entity.ask("TASK-001", "Q-001", null, true);
            var openLinks = awaiting.entity().links();
            var delivered = awaiting.entity().deliverAnswer("the answer");
            var acknowledged = delivered.entity().ack();

            assertAll("The continuing question",
                    () -> assertEquals(State.TASK_AWAITING_ANSWER, awaiting.entity().state(),
                            "The task rests in awaiting_answer"),
                    () -> assertTrue(openLinks.isEmpty(), "An open question offers no link"),
                    () -> assertEquals(List.of("ack"), delivered.entity().links(),
                            "The delivered answer offers only ack"),
                    () -> assertEquals(State.TASK_ACTIVE, acknowledged.entity().state(),
                            "ack returns to the active state"),
                    () -> assertEquals("TASK-001", acknowledged.entity().factsTaskId(),
                            "ack returns for the same plan task"));
        }

        @Test
        @DisplayName("a chain tail completes the entity with yield_reason chain_tail")
        void chainTailCompletesWithChainTail() {
            var entity = twoDeliverables();

            var result = accept(entity);

            assertAll("The chain-tail end",
                    () -> assertEquals(State.COMPLETED, result.entity().state(), "The chain tail completes the entity"),
                    () -> assertEquals(MetricsRow.YieldReason.CHAIN_TAIL, result.yieldReason(),
                            "The chain-tail exit records chain_tail"),
                    () -> assertEquals(List.of("TASK-002"),
                            result.movedTasks().stream().map(moved -> moved.task().taskId()).toList(),
                            "The remaining task moves to the next envelope"),
                    () -> assertEquals("envelope-2", result.movedTasks().getFirst().task().envelopeId(),
                            "The moved task carries the next envelope id"));
        }

        @Test
        @DisplayName("ask without continuation completes with question and moves the asking task")
        void askWithoutContinuationMovesTheAskingTask() {
            var entity = twoDeliverables();

            var result = entity.ask("TASK-001", "Q-001", "answer-42", false);

            assertAll("The non-continuing question",
                    () -> assertEquals(State.COMPLETED, result.entity().state(), "The question ends the entity"),
                    () -> assertEquals(MetricsRow.YieldReason.QUESTION, result.yieldReason(),
                            "The question exit records question"),
                    () -> assertEquals(List.of("TASK-001", "TASK-002"),
                            result.movedTasks().stream().map(moved -> moved.task().taskId()).toList(),
                            "The asking task moves with the remaining tasks"),
                    () -> assertEquals("answer-42",
                            result.movedTasks().getFirst().facts().get("answers"),
                            "The asking task carries its answer in facts"));
        }

        @Test
        @DisplayName("the continuation falling back completes with question and carries the answer")
        void fallbackCompletesWithQuestion() {
            var entity = twoDeliverables().ask("TASK-001", "Q-001", null, true).entity()
                    .deliverAnswer("fallback-answer").entity();

            var result = entity.fallback();

            assertAll("The fallback",
                    () -> assertEquals(State.COMPLETED, result.entity().state(), "The fallback completes the entity"),
                    () -> assertEquals(MetricsRow.YieldReason.QUESTION, result.yieldReason(),
                            "The fallback records question"),
                    () -> assertEquals("fallback-answer", result.movedTasks().getFirst().facts().get("answers"),
                            "The moved asking task carries the answer"));
        }

        @Test
        @DisplayName("refuses a link its state does not offer and a submit of another task")
        void refusesUnavailableLinks() {
            var active = twoDeliverables();
            var completed = accept(active).entity();
            var awaiting = active.ask("TASK-001", "Q-001", null, true).entity();

            assertAll("The link omissions",
                    () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, active.ack().refusal(),
                            "ack is not offered in the active state"),
                    () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, active.deliverAnswer("x").refusal(),
                            "deliverAnswer is not offered in the active state"),
                    () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, awaiting.submit("TASK-001", List.of()).refusal(),
                            "submit is not offered while awaiting the answer"),
                    () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, completed.submit("TASK-001", List.of()).refusal(),
                            "submit is not offered in the completed state"),
                    () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, active.submit("TASK-002", List.of()).refusal(),
                            "A submit of a task that is not current is refused"));
        }

        @Test
        @DisplayName("a submit is admitted with its own calls and moves nothing: the entity waits for the settlement")
        void submitAdmitsAndDoesNotAdvance() {
            var entity = twoDeliverables();
            var call = Map.of("call", title() + title(), "options", List.of(title()), "reason", title() + title(),
                    "touches", List.of(), "kind", "design");

            var empty = entity.submit("TASK-001", List.of());
            var one = entity.submit("TASK-001", List.of(call));

            assertAll("The admitted submit",
                    () -> assertTrue(empty.accepted(), "An empty list is accepted"),
                    () -> assertEquals(Optional.of(List.of()), empty.admittedOwnCalls(),
                            "The empty list states no own call"),
                    () -> assertEquals(entity, empty.entity(), "The submit does not move the entity"),
                    () -> assertEquals("TASK-001", one.entity().factsTaskId(), "The task stays the current one"),
                    () -> assertEquals(call.get("call"), one.admittedOwnCalls().orElseThrow().getFirst().call(),
                            "The own call is read from the parameter"),
                    () -> assertTrue(entity.heldJob().isEmpty(), "A task without a bound re-run holds no job"));
        }

        @Test
        @DisplayName("a submit without own_calls, and one with an item beyond its schema, is refused naming it")
        void refusesAMissingOrInvalidOwnCallsParameter() {
            var entity = twoDeliverables();
            var unknownKind = Map.of("call", title() + title(), "options", List.of(title()), "reason",
                    title() + title(), "touches", List.of(), "kind", "refactor");

            var missing = entity.submit("TASK-001", null);
            var invalid = entity.submit("TASK-001", List.of(unknownKind));

            assertAll("The refused parameter",
                    () -> assertEquals(TaskRefusal.INVALID_LINK_ARGS, missing.refusal(),
                            "A missing parameter is invalid_link_args"),
                    // The details are the contract of the refusal: the parameter and the item are named.
                    () -> assertEquals("the required parameter 'own_calls' is missing", missing.detail(),
                            "The refusal names the parameter"),
                    () -> assertEquals(TaskRefusal.INVALID_LINK_ARGS, invalid.refusal(),
                            "An unknown kind is invalid_link_args"),
                    () -> assertTrue(invalid.detail().startsWith("own_calls[0]: 'kind'"),
                            "The refusal names the item and its member"),
                    () -> assertTrue(invalid.admittedOwnCalls().isEmpty(), "A refused submit admits no call"));
        }

        @Test
        @DisplayName("a pending, rejected or indeterminate verification does not advance the entity")
        void onlyAnAcceptedSettlementAdvances() {
            var entity = twoDeliverables();
            // The job id follows the grammar of a build job id.
            var jobId = "b-0123456789abcdef";
            var rejected = new NotAccepted(new Rejected(jobId, Outcome.FAILED));
            var indeterminate = new NotAccepted(new Indeterminate(jobId, Outcome.TIMED_OUT.wireName()));
            var ofAnotherTask = Completed.builder().task(completed("TASK-002", "D2")).build();
            var notCompleted = Completed.builder().task(pending("TASK-001", "D1")).build();

            assertAll("The entity that waits",
                    () -> assertEquals(entity, entity.submit("TASK-001", List.of()).entity(),
                            "A pending verification leaves the entity"),
                    () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, entity.settled(rejected).refusal(),
                            "A rejected verification does not advance"),
                    () -> assertEquals(entity, entity.settled(rejected).entity(),
                            "The rejected task stays the current one"),
                    () -> assertEquals(entity, entity.settled(indeterminate).entity(),
                            "An indeterminate verification does not advance"),
                    () -> assertFalse(entity.settled(ofAnotherTask).accepted(),
                            "A settlement of another task does not advance"),
                    () -> assertFalse(entity.settled(notCompleted).accepted(),
                            "A task that is not completed does not advance"),
                    () -> assertFalse(accept(entity).entity().settled(rejected).accepted(),
                            "A completed entity takes no settlement"),
                    () -> assertEquals(State.COMPLETED, accept(entity).entity().state(),
                            "The accepted settlement advances"));
        }

        @Test
        @DisplayName("a held submit is read from the task's record, so a new entity finds the running job")
        void heldJobIsReadFromTheTaskRecord() {
            // The job id follows the grammar of a build job id, the digest that of a SHA-256.
            var jobId = "b-0123456789abcdef";
            var held = task("TASK-001", "D1", Status.IN_PROGRESS).withSubmit(TaskSubmit.builder().jobId(jobId)
                    .end(TaskSnapshot.measured(List.of(), AT)).worktreeSha("a".repeat(64)).ownCalls(List.of())
                    .submittedAt(AT).build());

            var entity = EnvelopeEntity.start("envelope-1", List.of(held, pending("TASK-002", "D2")));

            assertAll("The held job",
                    // The state id is the contract of the binding.
                    () -> assertEquals(Optional.of(new WorkflowStatus.ActiveJob("envelope.task.active", jobId)),
                            entity.heldJob(), "The entity names the running job"),
                    () -> assertTrue(accept(entity).entity().heldJob().isEmpty(),
                            "A completed entity holds no job"));
        }

        @Test
        @DisplayName("an authoritative chain-tail set prevents a premature chain_tail end")
        void authoritativeChainTailsPreventPrematureEnd() {
            var entity = EnvelopeEntity.start("envelope-1",
                    List.of(pending("TASK-001", "D1"), pending("TASK-002", "D2")),
                    Set.of("TASK-002", "TASK-003"));

            var result = accept(entity);

            assertAll("The full-graph chain tail",
                    () -> assertTrue(result.accepted(), "The settlement is accepted"),
                    () -> assertEquals(State.TASK_ACTIVE, result.entity().state(), "The entity stays active"),
                    () -> assertEquals("TASK-002", result.entity().factsTaskId(), "The next task becomes current"),
                    () -> assertNull(result.yieldReason(), "A non-tail D1 task records no chain_tail"));
        }

        @Test
        @DisplayName("keeps the next envelope id beyond the signed integer range")
        void nextEnvelopeIdHasNoSignedOverflow() {
            var maxInt = EnvelopeEntity.start("envelope-2147483647", List.of(pending("TASK-001", "D1")));
            var beyondInt = EnvelopeEntity.start("envelope-2147483648", List.of(pending("TASK-001", "D1")));

            assertAll("The unbounded envelope numbering",
                    () -> assertEquals("envelope-2147483648", maxInt.nextEnvelopeId(),
                            "The largest int id advances to the next integer"),
                    () -> assertEquals("envelope-2147483649", beyondInt.nextEnvelopeId(),
                            "An id beyond the int range advances without overflow"));
        }

        @Test
        @DisplayName("parse returns empty for blank link components")
        void parseRefusesBlankLinkComponents() {
            assertAll("The blank link components",
                    () -> assertTrue(EnvelopeLinks.parse("ack: ").isEmpty(),
                            "A blank qualifier yields no parsed link"),
                    () -> assertTrue(EnvelopeLinks.parse(" :TASK-001").isEmpty(),
                            "A blank action yields no parsed link"),
                    () -> assertEquals(new EnvelopeLinks.Link("ack", null),
                            EnvelopeLinks.parse("ack").orElseThrow(), "A bare action stays valid"),
                    () -> assertEquals(new EnvelopeLinks.Link("submit", "TASK-001"),
                            EnvelopeLinks.parse("submit:TASK-001").orElseThrow(),
                            "An action and qualifier stay valid"));
        }
    }

    @Nested
    @DisplayName("early ends and the closed yield_reason")
    class EarlyEnds {

        private static List<String> movedIds(Result result) {
            return result.movedTasks().stream().map(moved -> moved.task().taskId()).toList();
        }

        private EnvelopeEntity fourTasks() {
            return fourTasksAt("envelope-1",
                    List.of(completed("TASK-001", "D1"), pending("TASK-002", "D1"),
                            completed("TASK-003", "D2"), pending("TASK-004", "D2")),
                    1);
        }

        @Test
        @DisplayName("chain_tail moves exactly the unfinished tasks after the chain tail")
        void chainTailMovesTheUnfinishedTasks() {
            var result = accept(fourTasks());

            assertAll("The chain_tail exit",
                    () -> assertEquals(MetricsRow.YieldReason.CHAIN_TAIL, result.yieldReason(),
                            "The exit records chain_tail"),
                    () -> assertEquals(List.of("TASK-004"), movedIds(result),
                            "Only the unfinished remaining task moves"),
                    () -> assertEquals("envelope-2", result.movedTasks().getFirst().task().envelopeId(),
                            "The moved task carries envelope-2"));
        }

        @Test
        @DisplayName("question moves exactly the unfinished tasks from the asking task on")
        void questionMovesTheUnfinishedTasks() {
            var result = fourTasks().ask("TASK-002", "Q-001", "the answer", false);

            assertAll("The question exit",
                    () -> assertEquals(MetricsRow.YieldReason.QUESTION, result.yieldReason(),
                            "The exit records question"),
                    () -> assertEquals(List.of("TASK-002", "TASK-004"), movedIds(result),
                            "The unfinished tasks move, the asking task included"),
                    () -> assertEquals("the answer", result.movedTasks().getFirst().facts().get("answers"),
                            "The asking task moves with its answer"));
        }

        @Test
        @DisplayName("context moves exactly the unfinished tasks from the current one")
        void contextMovesTheUnfinishedTasks() {
            var result = fourTasks().yieldEnvelope();

            assertAll("The context exit",
                    () -> assertEquals(MetricsRow.YieldReason.CONTEXT, result.yieldReason(),
                            "The exit records context"),
                    () -> assertEquals(List.of("TASK-002", "TASK-004"), movedIds(result),
                            "The unfinished tasks move, the current one included"));
        }

        @Test
        @DisplayName("off_track moves exactly the unfinished tasks and owes its report as a value")
        void offTrackMovesAndOwesTheReport() {
            var result = fourTasks().offTrack(ACTIVITY, SignalAction.YIELD, PROJECT, PLAN, DETAIL_PATH);

            assertAll("The off_track exit",
                    () -> assertEquals(MetricsRow.YieldReason.OFF_TRACK, result.yieldReason(),
                            "The exit records off_track"),
                    () -> assertEquals(List.of("TASK-002", "TASK-004"), movedIds(result),
                            "The unfinished tasks move, the current one included"),
                    () -> assertEquals(Optional.of(OffTrackReport.builder().projectId(PROJECT).planId(PLAN)
                                    .taskId("TASK-002").activity(ACTIVITY).detailPath(DETAIL_PATH)
                                    .action(SignalAction.YIELD).build()), result.owed(),
                            "The result carries the report it owes"),
                    () -> assertEquals(ReportKind.TASK_OFF_TRACK, result.owed().orElseThrow().kind(),
                            "The owed report is task.off_track"));
        }

        @Test
        @DisplayName("a restart changes no state and owes one report per accepted call; show owes none")
        void restartOwesOneReportAndShowNone() {
            var entity = fourTasks();

            var restart = entity.offTrack(ACTIVITY, SignalAction.RESTART, PROJECT, PLAN, DETAIL_PATH);
            var show = entity.offTrack(ACTIVITY, SignalAction.SHOW, PROJECT, PLAN, DETAIL_PATH);

            var forShow = OffTrackReport.builder().projectId(PROJECT).planId(PLAN).taskId("TASK-002")
                    .activity(ACTIVITY).detailPath(DETAIL_PATH).action(SignalAction.SHOW);
            assertAll("The actions that end nothing",
                    () -> assertTrue(restart.accepted(), "The restart is accepted"),
                    () -> assertEquals(entity, restart.entity(), "The restart leaves the entity"),
                    () -> assertEquals(SignalAction.RESTART, restart.owed().orElseThrow().action(),
                            "The restart owes its report"),
                    () -> assertTrue(show.accepted(), "The show is accepted"),
                    () -> assertTrue(show.owed().isEmpty(), "A show owes no report"),
                    () -> assertThrows(IllegalArgumentException.class,
                            forShow::build,
                            "No report exists for the action show"));
        }

        @Test
        @DisplayName("an off-track end outside task_active is refused link_not_available and owes no report")
        void offTrackOutsideTheActiveStateOwesNone() {
            var left = fourTasks().offTrack(ACTIVITY, SignalAction.YIELD, PROJECT, PLAN, DETAIL_PATH).entity();
            var awaiting = twoDeliverables().ask("TASK-001", "Q-001", null, true).entity();

            var repeatedYield = left.offTrack(ACTIVITY, SignalAction.YIELD, PROJECT, PLAN, DETAIL_PATH);
            var repeatedRestart = left.offTrack(ACTIVITY, SignalAction.RESTART, PROJECT, PLAN, DETAIL_PATH);
            var whileAwaiting = awaiting.offTrack(ACTIVITY, SignalAction.RESTART, PROJECT, PLAN, DETAIL_PATH);

            assertAll("The off-track end outside the active state",
                    () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, repeatedYield.refusal(),
                            "A repeated yield is refused"),
                    () -> assertTrue(repeatedYield.owed().isEmpty(), "A repeated yield owes no report"),
                    () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, repeatedRestart.refusal(),
                            "A restart after the end is refused"),
                    () -> assertTrue(repeatedRestart.owed().isEmpty(), "A repeat after the end owes none"),
                    () -> assertEquals(TaskRefusal.LINK_NOT_AVAILABLE, whileAwaiting.refusal(),
                            "An end while awaiting is refused"),
                    () -> assertTrue(whileAwaiting.owed().isEmpty(), "A refused end owes no report"));
        }

        @Test
        @DisplayName("the owed report reaches the sink after the commit, once, and never when the commit is refused")
        void theReportIsHandedOverAfterTheCommitOnly(@TempDir Path base) throws Exception {
            var scope = JournalScope.plan(base, PROJECT, PLAN);
            Files.createDirectories(scope.journalFile().getParent());
            Files.createDirectories(scope.pathBase().resolve("tasks"));
            var locks = new TestLocks();
            AuditSink audit = createNiceMock(AuditSink.class);
            var metrics = new MetricsStore(scope);
            var clock = Clock.fixed(AT, ZoneOffset.UTC);
            var result = fourTasks().offTrack(ACTIVITY, SignalAction.YIELD, PROJECT, PLAN, DETAIL_PATH);
            ScopeTransaction.StepHook refusing = createMock(ScopeTransaction.StepHook.class);
            refusing.after(ScopeTransaction.Step.STAGE, 0);
            expectLastCall().andThrow(new IllegalStateException("commit refused"));
            ReportSink untouched = createMock(ReportSink.class);
            ReportSink sink = createMock(ReportSink.class);
            // The argument names are the contract of the report's subject and body.
            expect(sink.report(ReportKind.TASK_OFF_TRACK, ReportFrom.plan(PROJECT, PLAN),
                    Map.of("plan_id", PLAN, "task_id", "TASK-002"),
                    Map.of("plan_id", PLAN, "task_id", "TASK-002", "activity", ACTIVITY), DETAIL_PATH))
                    .andReturn(null).once();
            replay(refusing, untouched, sink);

            Executable refusedCommit = () -> {
                try (var lock = locks.openTransaction()) {
                    lock.acquire(scope.lockKey());
                    var transaction = ScopeTransaction.open(lock, scope, audit, clock, refusing);
                    EnvelopeEntity.stageEarlyEnd(result, transaction, metrics, metricsRow());
                    transaction.commit();
                    result.owed().orElseThrow().handTo(untouched);
                }
            };
            assertThrows(IllegalStateException.class, refusedCommit, "The refused commit stops before the report");
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                var transaction = ScopeTransaction.open(lock, scope, audit, clock);
                EnvelopeEntity.stageEarlyEnd(result, transaction, metrics, metricsRow());
                transaction.commit();
                result.owed().orElseThrow().handTo(sink);
            }

            assertEquals(1, metrics.snapshot().taskRows().size(), "The committed end wrote its metrics row");
            verify(refusing, untouched, sink);
        }

        @Test
        @DisplayName("infeasible marks the task, stops its transitive dependents and moves the rest")
        void infeasibleMarksTheTaskAndStopsItsDependents() {
            var disposition = Disposition.builder()
                    .by(DispositionBy.WORKER)
                    .reason(title())
                    .evidence(title())
                    .recordedAt(AT)
                    .build();
            var entity = EnvelopeEntity.start("envelope-1", List.of(
                    pending("TASK-001", "D1"),
                    task("TASK-002", "D1", Status.PENDING, List.of("TASK-001")),
                    task("TASK-003", "D1", Status.PENDING, List.of("TASK-002")),
                    pending("TASK-004", "D1")));

            var end = TaskSnapshot.measured(List.of(), AT);

            var result = entity.infeasible("TASK-001", disposition, end);

            assertAll("The infeasible transition",
                    () -> assertTrue(result.accepted(), "The infeasible transition is accepted"),
                    () -> assertEquals(State.COMPLETED, result.entity().state(), "The entity completes"),
                    () -> assertNull(result.yieldReason(), "An infeasible task records no yield reason"),
                    () -> assertEquals(Status.INFEASIBLE, result.entity().currentTask().status(),
                            "The current task becomes infeasible"),
                    () -> assertEquals(Optional.of(end), result.entity().currentTask().endSnapshot(),
                            "The infeasible task records its end snapshot"),
                    () -> assertEquals(1, result.entity().currentTask().endOrder(),
                            "The infeasible end takes its place in the order"),
                    () -> assertEquals(disposition.evidence(),
                            result.entity().currentTask().disposition().evidence(),
                            "The infeasible task keeps the worker's evidence"),
                    () -> assertEquals(List.of("TASK-004"),
                            movedIds(result),
                            "Only the independent task moves to the next envelope"));
        }

        @Test
        @DisplayName("infeasible refuses an empty evidence")
        void infeasibleRefusesEmptyEvidence() {
            var disposition = Disposition.builder()
                    .by(DispositionBy.WORKER)
                    .reason(title())
                    .evidence("")
                    .recordedAt(AT)
                    .build();

            var result = pendingEntity().infeasible("TASK-001", disposition, TaskSnapshot.measured(List.of(), AT));

            assertAll("The evidence check",
                    () -> assertFalse(result.accepted(), "The empty evidence is refused"),
                    () -> assertEquals(TaskRefusal.INVALID_LINK_ARGS, result.refusal(),
                            "The refusal is invalid_link_args"));
        }

        private static EnvelopeEntity pendingEntity() {
            return EnvelopeEntity.start("envelope-1", List.of(pending("TASK-001", "D1")));
        }

        @Test
        @DisplayName("an unknown yield_reason is refused and the four wire names resolve")
        void resolvesTheClosedYieldReasons() {
            assertAll("The closed yield_reason list",
                    () -> assertEquals(MetricsRow.YieldReason.CHAIN_TAIL,
                            EnvelopeEntity.requireYieldReason("chain_tail"), "The chain_tail reason resolves"),
                    () -> assertEquals(MetricsRow.YieldReason.QUESTION,
                            EnvelopeEntity.requireYieldReason("question"), "The question reason resolves"),
                    () -> assertEquals(MetricsRow.YieldReason.CONTEXT,
                            EnvelopeEntity.requireYieldReason("context"), "The context reason resolves"),
                    () -> assertEquals(MetricsRow.YieldReason.OFF_TRACK,
                            EnvelopeEntity.requireYieldReason("off_track"), "The off_track reason resolves"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> EnvelopeEntity.requireYieldReason("unknown_reason"),
                            "An unknown yield_reason is refused"));
        }

        @Test
        @DisplayName("the yield reason is recorded on the task's MetricsRow")
        void recordsTheYieldReasonOnTheMetricsRow() {
            var row = metricsRow();

            var updated = EnvelopeEntity.withYieldReason(row, MetricsRow.YieldReason.CONTEXT);

            assertAll("The metrics row carries the reason",
                    () -> assertEquals(MetricsRow.YieldReason.CONTEXT, updated.yieldReason(),
                            "The row's yield_reason is the recorded reason"),
                    () -> assertNull(row.yieldReason(), "The original row is unchanged"));
        }

        @Test
        @DisplayName("the moved tasks survive a crash between the end and the allocation in one transaction")
        void movedTasksSurviveACrashInOneTransaction(@TempDir Path base) throws Exception {
            var scope = JournalScope.plan(base, PROJECT, PLAN);
            Files.createDirectories(scope.journalFile().getParent());
            Files.createDirectories(scope.pathBase().resolve("tasks"));
            var locks = new TestLocks();
            AuditSink audit = createNiceMock(AuditSink.class);
            var metrics = new MetricsStore(scope);
            var result = fourTasks().yieldEnvelope();
            ScopeTransaction.StepHook hook = createMock(ScopeTransaction.StepHook.class);
            hook.after(eq(ScopeTransaction.Step.STAGE), anyInt());
            expectLastCall().anyTimes();
            hook.after(ScopeTransaction.Step.JOURNAL, 0);
            expectLastCall().andThrow(new IllegalStateException("crash after journal"));
            replay(hook);

            var stop = assertThrows(IllegalStateException.class, () -> {
                try (var lock = locks.openTransaction()) {
                    lock.acquire(scope.lockKey());
                    var transaction = ScopeTransaction.open(lock, scope, audit,
                            Clock.fixed(AT, ZoneOffset.UTC), hook);
                    EnvelopeEntity.stageEarlyEnd(result, transaction, metrics, metricsRow());
                    transaction.commit();
                }
            }, "The crash stops the commit after the journal");

            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                JournalRecovery.recover(lock, scope, audit);
            }
            var taskFile = scope.resolve("tasks/TASK-002.json");
            var recovered = PlanTaskCodec.read(taskFile, Files.readAllBytes(taskFile));
            var rows = metrics.snapshot().taskRows();

            assertAll("The single transaction",
                    () -> assertEquals("crash after journal", stop.getMessage(), "The commit hit the stop"),
                    () -> assertEquals("envelope-2", recovered.envelopeId(),
                            "The moved task's record was rolled forward"),
                    () -> assertEquals(1, rows.size(), "The metrics row was written in the same transaction"),
                    () -> assertEquals(MetricsRow.YieldReason.CONTEXT, rows.getFirst().yieldReason(),
                            "The metrics row carries the recorded yield reason"));
            verify(hook);
        }

        @Test
        @DisplayName("the metrics row replacement keeps the stored row's fields")
        void metricsRowReplacementKeepsStoredFields(@TempDir Path base) throws Exception {
            var scope = JournalScope.plan(base, PROJECT, PLAN);
            Files.createDirectories(scope.journalFile().getParent());
            var locks = new TestLocks();
            AuditSink audit = createNiceMock(AuditSink.class);
            var metrics = new MetricsStore(scope);
            var clock = Clock.fixed(AT, ZoneOffset.UTC);
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                var transaction = ScopeTransaction.open(lock, scope, audit, clock);
                metrics.append(transaction, metricsRow());
                transaction.commit();
            }
            var changed = metricsRow().withEffort("changed-effort");
            try (var lock = locks.openTransaction()) {
                lock.acquire(scope.lockKey());
                var transaction = ScopeTransaction.open(lock, scope, audit, clock);
                metrics.recordYieldReason(transaction, changed, MetricsRow.YieldReason.QUESTION);
                transaction.commit();
            }

            var rows = metrics.snapshot().taskRows();

            assertAll("The metrics row update",
                    () -> assertEquals(1, rows.size(), "The store keeps one row per task attempt"),
                    () -> assertEquals(MetricsRow.YieldReason.QUESTION, rows.getFirst().yieldReason(),
                            "The existing row receives the yield reason"),
                    () -> assertNull(rows.getFirst().effort(),
                            "The stored row's own fields are kept, not the caller's"));
        }
    }
}
