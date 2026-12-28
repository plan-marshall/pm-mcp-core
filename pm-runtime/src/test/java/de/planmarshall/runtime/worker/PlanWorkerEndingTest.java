/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.spi.WorkerEndPort.EndRequest;
import de.planmarshall.core.spi.WorkerEndPort.EndResult;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;
import de.planmarshall.runtime.worker.PlanWorkerEnding.EndedScope;

/**
 * The runtime's implementation of {@link WorkerEndPort}: the request kind maps onto its {@link EndCause} and its job
 * cancel cause, and a kind the port maps onto no end cause is refused with the named reason without touching a worker
 * or a job.
 * <p>
 * The plan id is the fixture's contract; the instant is generated.
 */
@EnableGeneratorController
@DisplayName("Plan worker end port")
class PlanWorkerEndingTest {

    private static final String PLAN = "plan-a";
    private static final String EPIC = "epic-a";
    private static final EndedScope PLAN_SCOPE = new EndedScope(EndRequest.Scope.PLAN, PLAN);
    private static final EndedScope EPIC_SCOPE = new EndedScope(EndRequest.Scope.EPIC, EPIC);

    private static Instant at() {
        return Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
    }

    @Test
    @DisplayName("pause_at_once maps onto the pause cause and its job cancel cause")
    void pauseAtOnceMaps() {
        PlanWorkerEnding.WorkerEnds workers = createMock(PlanWorkerEnding.WorkerEnds.class);
        PlanWorkerEnding.JobCancels jobs = createMock(PlanWorkerEnding.JobCancels.class);
        expect(workers.end(PLAN_SCOPE, EndCause.PAUSE_AT_ONCE)).andReturn(0);
        expect(jobs.cancel(PLAN_SCOPE, JobRunner.CancelCause.PLAN_PAUSED_NOW)).andReturn(2);
        replay(workers, jobs);

        var result = new PlanWorkerEnding(workers, jobs)
                .end(new EndRequest(PLAN, WorkerEndPort.PAUSE_AT_ONCE, at()));

        assertEquals(new EndResult.Ended(2), result, "the mapped request ends and cancels");
        verify(workers);
        verify(jobs);
    }

    @Test
    @DisplayName("plan_ended maps onto the plan-end cause and the supervisor's job cancel cause")
    void planEndedMaps() {
        PlanWorkerEnding.WorkerEnds workers = createMock(PlanWorkerEnding.WorkerEnds.class);
        PlanWorkerEnding.JobCancels jobs = createMock(PlanWorkerEnding.JobCancels.class);
        expect(workers.end(PLAN_SCOPE, EndCause.PLAN_ENDED)).andReturn(0);
        expect(jobs.cancel(PLAN_SCOPE, JobRunner.CancelCause.SUPERVISOR_END)).andReturn(2);
        replay(workers, jobs);

        var result = new PlanWorkerEnding(workers, jobs)
                .end(new EndRequest(PLAN, WorkerEndPort.PLAN_ENDED, at()));

        assertEquals(new EndResult.Ended(2), result, "the plan end maps and cancels the plan's jobs");
        verify(workers);
        verify(jobs);
    }

    @ParameterizedTest(name = "the request kind {0} ends with the cause {1}")
    @CsvSource({"cancel,CANCELLED", "released,RELEASED"})
    @DisplayName("a cancel and a release have an end cause of their own, both withdrawn, for a plan and for an epic")
    void cancelAndReleaseMap(String kind, EndCause cause) {
        PlanWorkerEnding.WorkerEnds workers = createMock(PlanWorkerEnding.WorkerEnds.class);
        PlanWorkerEnding.JobCancels jobs = createMock(PlanWorkerEnding.JobCancels.class);
        expect(workers.end(PLAN_SCOPE, cause)).andReturn(1);
        expect(jobs.cancel(PLAN_SCOPE, JobRunner.CancelCause.SUPERVISOR_END)).andReturn(2);
        expect(workers.end(EPIC_SCOPE, cause)).andReturn(3);
        expect(jobs.cancel(EPIC_SCOPE, JobRunner.CancelCause.SUPERVISOR_END)).andReturn(4);
        replay(workers, jobs);
        var ending = new PlanWorkerEnding(workers, jobs);

        var plan = ending.end(new EndRequest(PLAN, kind, at()));
        var epic = ending.end(EndRequest.epic(EPIC, kind, at()));

        assertAll(
                () -> assertEquals(new EndResult.Ended(3), plan, "the plan's workers and jobs are counted"),
                () -> assertEquals(new EndResult.Ended(7), epic, "the epic's workers and jobs are counted"),
                () -> assertEquals(WorkerState.EndReason.WITHDRAWN, cause.endReason(),
                        "the record of the worker says withdrawn"),
                () -> assertEquals(QueueTaskRecord.AttemptEnd.WITHDRAWN, SupervisionPass.attemptEnd(cause, null, null),
                        "the attempt of the held task says withdrawn"));
        verify(workers, jobs);
    }

    @Test
    @DisplayName("a kind no end cause is mapped to is refused kind_unmapped")
    void unmappedKindRefused() {
        PlanWorkerEnding.WorkerEnds workers = createMock(PlanWorkerEnding.WorkerEnds.class);
        PlanWorkerEnding.JobCancels jobs = createMock(PlanWorkerEnding.JobCancels.class);
        replay(workers, jobs);

        var result = new PlanWorkerEnding(workers, jobs).end(new EndRequest(PLAN, "pause_later", at()));

        assertEquals(new EndResult.Refused(PlanWorkerEnding.UNMAPPED_KIND), result,
                "an unmapped kind is refused by name");
        verify(workers);
        verify(jobs);
    }

    @TempDir
    Path base;

    @Test
    @DisplayName("ending selects only the named plan's generation and leaves another plan's untouched")
    void endingSelectsOnlyNamedPlan() throws Exception {
        var fixture = new SupervisorTestFixture(base);
        var environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                SupervisorEnvironment.EligibilityGate.open());
        var supervisor = new WorkerSupervisor(environment);
        var ending = new WorkerEnding(environment, () -> false, () -> {
        });
        var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 2);
        var mine = startedGeneration(supervisor.start(List.of(fixture.warmRequest(role, fixture.workdir))));
        var otherPlan = "other-" + RuntimeGenerators.planIds().next();
        var otherRequest = new WorkerStartRequest(role, LaunchRequest.WorkdirKind.PLAN_WORKTREE, otherPlan,
                fixture.workdir, null, false, List.of(), List.of(), "", null, null, null);
        var other = startedGeneration(supervisor.start(List.of(otherRequest)));

        var ended = PlanWorkerEnding.ending(supervisor, ending, tasks())
                .end(new EndedScope(EndRequest.Scope.PLAN, fixture.plan), EndCause.PLAN_ENDED);

        assertAll("the selection of the worker end",
                () -> assertEquals(1, ended, "the ended worker is counted"),
                () -> assertTrue(ending.endRequested(mine.generationId()),
                        "the named plan's generation is ended"),
                () -> assertFalse(ending.endRequested(other.generationId()),
                        "the other plan's generation is untouched"));
    }

    @Test
    @DisplayName("cancelling selects only the named plan's open job and leaves another plan's untouched")
    void cancellingSelectsOnlyNamedPlan() {
        var sink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        var locks = new FileLockManager(sink);
        var records = JobRecordStore.ofProject(base, "project-a");
        var mine = new JobId(RuntimeGenerators.jobIds(JobId.Kind.GIT).next());
        var other = new JobId(RuntimeGenerators.jobIds(JobId.Kind.GIT).next());
        writeJob(locks, records, mine, JobRecord.Scope.Type.PLAN, PLAN);
        writeJob(locks, records, other, JobRecord.Scope.Type.PLAN, "plan-b");
        JobRunner<?, ?> runner = createMock(JobRunner.class);
        expect(runner.cancel(eq(mine), eq(JobRunner.CancelCause.SUPERVISOR_END))).andReturn(true).once();
        replay(runner);

        var cancelled = PlanWorkerEnding.cancelling(records, runner)
                .cancel(PLAN_SCOPE, JobRunner.CancelCause.SUPERVISOR_END);

        assertEquals(1, cancelled, "only the named plan's job was cancelled");
        verify(runner);
    }

    @Test
    @DisplayName("cancelling for an epic selects the epic's open job and no plan's, also one of the same id")
    void cancellingSelectsTheEpicsJobs() {
        var locks = new FileLockManager(AuditSinkDoubles.capturing());
        var records = JobRecordStore.ofProject(base, "project-a");
        var mine = new JobId(RuntimeGenerators.jobIds(JobId.Kind.GIT).next());
        var plans = new JobId(RuntimeGenerators.jobIds(JobId.Kind.GIT).next());
        writeJob(locks, records, mine, JobRecord.Scope.Type.EPIC, EPIC);
        writeJob(locks, records, plans, JobRecord.Scope.Type.PLAN, EPIC);
        JobRunner<?, ?> runner = createMock(JobRunner.class);
        expect(runner.cancel(mine, JobRunner.CancelCause.SUPERVISOR_END)).andReturn(true).once();
        replay(runner);
        var cancelling = PlanWorkerEnding.cancelling(records, runner);

        var cancelled = cancelling.cancel(EPIC_SCOPE, JobRunner.CancelCause.SUPERVISOR_END);
        var ofAnother = cancelling.cancel(new EndedScope(EndRequest.Scope.EPIC, "epic-b"),
                JobRunner.CancelCause.SUPERVISOR_END);

        assertAll(
                () -> assertEquals(1, cancelled, "the epic's job alone is cancelled"),
                () -> assertEquals(0, ofAnother, "an epic without a job cancels none"));
        verify(runner);
    }

    @Test
    @DisplayName("a job record that cannot be read fails the cancel only after the scope's other jobs were cancelled")
    void cancelsTheOthersBesideAnUnreadableRecord() throws Exception {
        var locks = new FileLockManager(AuditSinkDoubles.capturing());
        var records = JobRecordStore.ofProject(base, "project-a");
        var ids = RuntimeGenerators.jobIds(JobId.Kind.GIT);
        var sorted = new TreeSet<>(List.of(ids.next(), ids.next()));
        var damaged = new JobId(sorted.getFirst());
        var mine = new JobId(sorted.getLast());
        writeJob(locks, records, damaged, JobRecord.Scope.Type.PLAN, PLAN);
        writeJob(locks, records, mine, JobRecord.Scope.Type.PLAN, PLAN);
        Files.writeString(records.recordPath(damaged), "{");
        JobRunner<?, ?> runner = createMock(JobRunner.class);
        expect(runner.cancel(mine, JobRunner.CancelCause.SUPERVISOR_END)).andReturn(true).once();
        replay(runner);
        var cancelling = PlanWorkerEnding.cancelling(records, runner);

        assertThrows(StoreRefusal.class, () -> cancelling.cancel(PLAN_SCOPE, JobRunner.CancelCause.SUPERVISOR_END),
                "the unreadable record is not passed over in silence");

        verify(runner);
    }

    /** The workers of an epic, found by the scope of the queue task each holds or, bound to a chat, last served. */
    @Nested
    @EnableTestLogger
    @DisplayName("the workers of an epic")
    class EpicWorkers {

        private SupervisorTestFixture fixture;
        private WorkerSupervisor supervisor;
        private WorkerEnding ending;
        private QueueStore queue;

        @BeforeEach
        void start() throws Exception {
            fixture = new SupervisorTestFixture(base);
            var environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                    SupervisorEnvironment.EligibilityGate.open());
            supervisor = new WorkerSupervisor(environment);
            ending = new WorkerEnding(environment, () -> false, () -> {
            });
            queue = tasks();
            Files.createDirectories(queue.directory());
        }

        private WorkerGeneration worker(UnaryOperator<WorkerGeneration> change) {
            var role = fixture.role(RoleClass.WRITER, RoleForm.WARM, 8);
            // a plan of its own for each worker, since one plan holds one warm worker of a role
            var request = new WorkerStartRequest(role, LaunchRequest.WorkdirKind.PLAN_WORKTREE,
                    RuntimeGenerators.planIds().next(), fixture.workdir, null, false, List.of(), List.of(), "", null,
                    null, null);
            var started = startedGeneration(supervisor.start(List.of(request)));
            var changed = change.apply(started);
            supervisor.replaced(changed);
            return changed;
        }

        private String task(QueueTaskRecord.ScopeType type, String scopeId) {
            var taskId = RuntimeGenerators.queueTaskIds().next();
            queue.create(QueueTaskRecord.builder().queueTaskId(taskId).kind(QueueTaskRecord.Kind.WORK)
                    .role("implementer").taskClass(QueueTaskRecord.TaskClass.WRITER)
                    .scope(new QueueTaskRecord.Scope(type, scopeId)).entity("a-task").stateId("epic.decompose")
                    .formDowngraded(false).status(QueueTaskRecord.Status.QUEUED).attempts(List.of())
                    .signals(List.of()).consultations(List.of()).createdAt(at()).build());
            return taskId;
        }

        @Test
        @DisplayName("an epic's end reaches the worker of its task and no plan's, another epic's or idle one")
        void endsTheWorkerOfTheEpicsTask() {
            var ofTheEpic = task(QueueTaskRecord.ScopeType.EPIC, EPIC);
            var ofAnother = task(QueueTaskRecord.ScopeType.EPIC, "epic-b");
            var ofAPlan = task(QueueTaskRecord.ScopeType.PLAN, EPIC);
            var mine = worker(generation -> generation.withLeasedTask(ofTheEpic));
            var another = worker(generation -> generation.withLeasedTask(ofAnother));
            var plans = worker(generation -> generation.withLeasedTask(ofAPlan));
            var idle = worker(generation -> generation.withServedTasks(List.of(ofTheEpic)));

            var ended = PlanWorkerEnding.ending(supervisor, ending, queue).end(EPIC_SCOPE, EndCause.RELEASED);

            assertAll(
                    () -> assertEquals(1, ended, "the epic has one worker to end"),
                    () -> assertEquals(Optional.of(EndCause.RELEASED), ending.requestedCause(mine.generationId()),
                            "the epic's worker ends with the release"),
                    () -> assertFalse(ending.endRequested(another.generationId()),
                            "the other epic's worker goes on"),
                    () -> assertFalse(ending.endRequested(plans.generationId()), "the plan's worker goes on"),
                    () -> assertFalse(ending.endRequested(idle.generationId()),
                            "a worker between two tasks serves no scope"));
        }

        @Test
        @DisplayName("a worker that took another epic's task while its old one was read goes on")
        void sparesAWorkerWhoseTaskChanged() {
            var ofTheEpic = task(QueueTaskRecord.ScopeType.EPIC, EPIC);
            var ofAnother = task(QueueTaskRecord.ScopeType.EPIC, "epic-b");
            var moved = worker(generation -> generation.withLeasedTask(ofTheEpic));

            var ended = PlanWorkerEnding.ending(supervisor, ending, taskId -> {
                supervisor.replaced(moved.withLeasedTask(ofAnother));
                return queue.read(taskId);
            }).end(EPIC_SCOPE, EndCause.RELEASED);

            assertAll(
                    () -> assertEquals(0, ended, "the epic has no worker any more"),
                    () -> assertFalse(ending.endRequested(moved.generationId()), "the other epic keeps its worker"));
        }

        @Test
        @DisplayName("a worker whose exit ended it already is not counted")
        void countsAcceptedEndsAlone() {
            var ofTheEpic = task(QueueTaskRecord.ScopeType.EPIC, EPIC);
            var gone = worker(generation -> generation.withLeasedTask(ofTheEpic));
            ending.end(gone, EndCause.TASK_DONE);
            ending.exited(gone);

            var ended = PlanWorkerEnding.ending(supervisor, ending, queue).end(EPIC_SCOPE, EndCause.RELEASED);

            assertEquals(0, ended, "the call ended no worker of the epic");
        }

        @Test
        @DisplayName("a chat's worker that waits for its next turn is found by the last task it served")
        void endsTheWaitingWorkerOfAChat() {
            var ofTheEpic = task(QueueTaskRecord.ScopeType.EPIC, EPIC);
            var chat = CoreGenerators.chatIds().next();
            var waiting = worker(generation -> generation.withChat(chat).withServedTasks(List.of(ofTheEpic)));
            var unused = worker(generation -> generation.withChat(chat));

            var ended = PlanWorkerEnding.ending(supervisor, ending, queue).end(EPIC_SCOPE, EndCause.CANCELLED);

            assertAll(
                    () -> assertEquals(1, ended, "the chat's worker is the one that ends"),
                    () -> assertTrue(ending.endRequested(waiting.generationId()), "the waiting worker is ended"),
                    () -> assertFalse(ending.endRequested(unused.generationId()),
                            "a worker that served nothing goes on"));
        }

        @Test
        @DisplayName("a task record that cannot be read is logged and does not keep the epic's other worker")
        void passesAnUnreadableTask() throws Exception {
            var damaged = task(QueueTaskRecord.ScopeType.EPIC, EPIC);
            var ofTheEpic = task(QueueTaskRecord.ScopeType.EPIC, EPIC);
            Files.writeString(queue.directory().resolve(damaged + ".json"), "{");
            var unknown = worker(generation -> generation.withLeasedTask(damaged));
            var mine = worker(generation -> generation.withLeasedTask(ofTheEpic));

            var ended = PlanWorkerEnding.ending(supervisor, ending, queue).end(EPIC_SCOPE, EndCause.RELEASED);

            assertAll(
                    () -> assertEquals(1, ended, "the readable task's worker ends"),
                    () -> assertTrue(ending.endRequested(mine.generationId()), "the epic's worker is ended"),
                    () -> assertFalse(ending.endRequested(unknown.generationId()),
                            "a worker of unknown scope goes on"),
                    () -> LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                            WARN.WORKER_SCOPE_UNREADABLE.resolveIdentifierString()));
        }
    }

    /**
     * The workers of a plan that has no worktree yet: in refine and outline, and for the plan's chat, a worker runs in
     * the project checkout and names no plan, so it is found by the scope of its task.
     */
    @Nested
    @DisplayName("the workers of a plan in the project checkout")
    class CheckoutWorkers {

        private int roles;
        private SupervisorTestFixture fixture;
        private WorkerSupervisor supervisor;
        private WorkerEnding ending;
        private QueueStore queue;

        @BeforeEach
        void start() throws Exception {
            fixture = new SupervisorTestFixture(base);
            var environment = fixture.environment(SupervisorEnvironment.StartGuard.open(),
                    SupervisorEnvironment.EligibilityGate.open());
            supervisor = new WorkerSupervisor(environment);
            ending = new WorkerEnding(environment, () -> false, () -> {
            });
            queue = tasks();
            Files.createDirectories(queue.directory());
        }

        private WorkerGeneration inTheCheckout(UnaryOperator<WorkerGeneration> change) {
            // a role of its own for each worker, since the checkout holds one warm worker of a role
            var role = fixture.role("role-" + (char) ('a' + roles++), RoleClass.WRITER, RoleForm.WARM, 1);
            var request = new WorkerStartRequest(role, LaunchRequest.WorkdirKind.PROJECT_CHECKOUT, null,
                    fixture.workdir, null, false, List.of(), List.of(), "", null, null, null);
            var changed = change.apply(startedGeneration(supervisor.start(List.of(request))));
            supervisor.replaced(changed);
            return changed;
        }

        private String task(QueueTaskRecord.ScopeType type, String scopeId) {
            var taskId = RuntimeGenerators.queueTaskIds().next();
            queue.create(QueueTaskRecord.builder().queueTaskId(taskId).kind(QueueTaskRecord.Kind.WORK)
                    .role("implementer").taskClass(QueueTaskRecord.TaskClass.WRITER)
                    .scope(new QueueTaskRecord.Scope(type, scopeId)).entity("a-task").stateId("refine.clarify")
                    .formDowngraded(false).status(QueueTaskRecord.Status.QUEUED).attempts(List.of())
                    .signals(List.of()).consultations(List.of()).createdAt(at()).build());
            return taskId;
        }

        @ParameterizedTest(name = "the end cause {0}")
        @EnumSource(value = EndCause.class, names = {"CANCELLED", "RELEASED"})
        @DisplayName("a cancel and a release end the plan's worker in the checkout and the worker of its chat")
        void endsTheWorkersOfThePlansTasks(EndCause cause) {
            var ofThePlan = task(QueueTaskRecord.ScopeType.PLAN, PLAN);
            var working = inTheCheckout(generation -> generation.withLeasedTask(ofThePlan));
            var chatting = inTheCheckout(generation -> generation.withChat(CoreGenerators.chatIds().next())
                    .withServedTasks(List.of(ofThePlan)));
            var ofAnotherPlan = inTheCheckout(generation -> generation
                    .withLeasedTask(task(QueueTaskRecord.ScopeType.PLAN, "plan-b")));
            var ofAnEpic = inTheCheckout(generation -> generation
                    .withLeasedTask(task(QueueTaskRecord.ScopeType.EPIC, PLAN)));

            var ended = PlanWorkerEnding.ending(supervisor, ending, queue).end(PLAN_SCOPE, cause);

            assertAll(
                    () -> assertEquals(2, ended, "the plan has two workers to end"),
                    () -> assertEquals(Optional.of(cause), ending.requestedCause(working.generationId()),
                            "the worker in the checkout ends"),
                    () -> assertEquals(Optional.of(cause), ending.requestedCause(chatting.generationId()),
                            "the worker of the plan's chat ends"),
                    () -> assertFalse(ending.endRequested(ofAnotherPlan.generationId()),
                            "the other plan's worker goes on"),
                    () -> assertFalse(ending.endRequested(ofAnEpic.generationId()),
                            "the epic's worker goes on"));
        }

        @Test
        @DisplayName("a pause at once ends the plan's worker in the checkout and spares the worker of its chat")
        void aPauseAtOnceSparesTheChat() {
            var ofThePlan = task(QueueTaskRecord.ScopeType.PLAN, PLAN);
            var working = inTheCheckout(generation -> generation.withLeasedTask(ofThePlan));
            var chatting = inTheCheckout(generation -> generation.withChat(CoreGenerators.chatIds().next())
                    .withServedTasks(List.of(ofThePlan)));

            var ended = PlanWorkerEnding.ending(supervisor, ending, queue).end(PLAN_SCOPE, EndCause.PAUSE_AT_ONCE);

            assertAll(
                    () -> assertEquals(1, ended, "the pause ends one worker"),
                    () -> assertTrue(ending.endRequested(working.generationId()),
                            "the worker in the checkout ends"),
                    () -> assertFalse(ending.endRequested(chatting.generationId()),
                            "the paused plan's chat is still served"));
        }
    }

    private QueueStore tasks() {
        return QueueStore.ofProject(base, "project-a", new FileLockManager(AuditSinkDoubles.capturing()));
    }

    private static WorkerGeneration startedGeneration(List<WorkerSupervisor.StartOutcome> outcomes) {
        return assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, outcomes.getFirst(),
                "the generation starts").generation();
    }

    private static void writeJob(FileLockManager locks, JobRecordStore records, JobId jobId,
            JobRecord.Scope.Type type, String scopeId) {
        var job = JobRecord.builder()
                .jobId(jobId)
                .execution(JobRecord.Execution.PROCESS)
                .scope(new JobRecord.Scope(type, scopeId))
                .budgetKey("git:status")
                .budgetSeconds(60)
                .budgetDerivation(new JobRecord.BudgetDerivation(JobRecord.BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .status(JobRecord.Status.RUNNING)
                .confinement(JobRecord.Confinement.UNAVAILABLE)
                .createdAt(Instant.parse("2026-12-15T10:00:00Z"))
                .clampedValues(List.of())
                .build();
        try (var transaction = locks.openTransaction()) {
            records.writeAhead(transaction, job);
        }
    }
}
