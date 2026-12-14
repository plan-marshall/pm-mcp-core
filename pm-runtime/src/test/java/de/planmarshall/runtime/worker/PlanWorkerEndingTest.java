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
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.spi.WorkerEndPort;
import de.planmarshall.core.spi.WorkerEndPort.EndRequest;
import de.planmarshall.core.spi.WorkerEndPort.EndResult;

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
}
