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
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.easymock.CaptureType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.spi.WorkerEndPort.EndRequest;
import de.planmarshall.core.spi.WorkerEndPort.EndResult;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.launch.LaunchRequest;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.test.AuditSinkDoubles;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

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

    private static Instant at() {
        return Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
    }

    @Test
    @DisplayName("pause_at_once maps onto the pause cause and its job cancel cause")
    void pauseAtOnceMaps() {
        PlanWorkerEnding.WorkerEnds workers = createMock(PlanWorkerEnding.WorkerEnds.class);
        PlanWorkerEnding.JobCancels jobs = createMock(PlanWorkerEnding.JobCancels.class);
        workers.end(PLAN, EndCause.PAUSE_AT_ONCE);
        expectLastCall();
        expect(jobs.cancel(PLAN, JobRunner.CancelCause.PLAN_PAUSED_NOW)).andReturn(2);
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
        workers.end(PLAN, EndCause.PLAN_ENDED);
        expectLastCall();
        expect(jobs.cancel(PLAN, JobRunner.CancelCause.SUPERVISOR_END)).andReturn(2);
        replay(workers, jobs);

        var result = new PlanWorkerEnding(workers, jobs)
                .end(new EndRequest(PLAN, WorkerEndPort.PLAN_ENDED, at()));

        assertEquals(new EndResult.Ended(2), result, "the plan end maps and cancels the plan's jobs");
        verify(workers);
        verify(jobs);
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
                fixture.workdir, null, false, List.of(), List.of(), "", null, null);
        var other = startedGeneration(supervisor.start(List.of(otherRequest)));

        PlanWorkerEnding.ending(supervisor, ending).end(fixture.plan, EndCause.PLAN_ENDED);

        assertAll("the selection of the worker end",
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
        writeJob(locks, records, mine, PLAN);
        writeJob(locks, records, other, "plan-b");
        JobRunner<?, ?> runner = createMock(JobRunner.class);
        expect(runner.cancel(eq(mine), eq(JobRunner.CancelCause.SUPERVISOR_END))).andReturn(true).once();
        replay(runner);

        var cancelled = PlanWorkerEnding.cancelling(records, runner)
                .cancel(PLAN, JobRunner.CancelCause.SUPERVISOR_END);

        assertEquals(1, cancelled, "only the named plan's job was cancelled");
        verify(runner);
    }

    private static WorkerGeneration startedGeneration(List<WorkerSupervisor.StartOutcome> outcomes) {
        return assertInstanceOf(WorkerSupervisor.StartOutcome.Started.class, outcomes.getFirst(),
                "the generation starts").generation();
    }

    private static void writeJob(FileLockManager locks, JobRecordStore records, JobId jobId, String planId) {
        var job = JobRecord.builder()
                .jobId(jobId)
                .execution(JobRecord.Execution.PROCESS)
                .scope(new JobRecord.Scope(JobRecord.Scope.Type.PLAN, planId))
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
