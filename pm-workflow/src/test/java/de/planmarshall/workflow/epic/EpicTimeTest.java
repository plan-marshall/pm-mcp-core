/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.plan.PlanTime;
import de.planmarshall.workflow.plan.StateWaits.StateWait;
import de.planmarshall.workflow.plan.TimeGroup;

/**
 * Where the time of an epic went (Store Schemas § Where the Time Went). The instants and ids are the contract of the
 * figure and stay literals.
 */
@DisplayName("Epic time")
class EpicTimeTest {

    private static final Instant T0 = Instant.parse("2026-12-01T08:00:00Z");
    private static final String FIRST = "plan-a";
    private static final String SECOND = "plan-b";
    private static final String GONE = "plan-c";

    private static Instant at(long seconds) {
        return T0.plusSeconds(seconds);
    }

    private static EpicHeader.EpicHeaderBuilder epic() {
        return EpicHeader.builder().formatVersion(EpicHeader.FORMAT_VERSION).epicId("epic-one").title("An epic")
                .createdAt(T0).sources(List.of()).workstreams(List.of()).parallelizationScope(2)
                .lifecycle(EpicHeader.Lifecycle.ACTIVE);
    }

    /** @return the time of a plan that ran for the first 100 seconds and waited for the operator in the interval */
    private static PlanTime plan(String planId, long from, long to) {
        var status = WorkflowStatus.builder().scopeType(JournalScopeType.PLAN).scopeId(planId).phase("completed")
                .state("plan.completed").callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of()).createdAt(T0)
                .phaseEnteredAt(at(100)).updatedAt(at(100)).retained(Map.of()).build();
        var wait = WaitRow.builder().phase(MetricsRow.Phase.PHASE_5_EXECUTE).waitReason(WaitReason.OPERATOR_WAIT)
                .deliberate(true).durationMs(Duration.ofSeconds(to - from).toMillis()).startedAt(at(from)).build();
        return PlanTime.of(PlanTime.Inputs.builder().status(status).history(List.of()).waitRows(List.of(wait))
                .queueTasks(List.of()).sleepSpans(List.of()).holds(List.of()).stateWaits(_ -> StateWait.NONE)
                .awaitedReviewers(List.of()).asOf(at(200)).build());
    }

    private static WorkflowStatus epicStatus(String phase, Instant phaseEnteredAt) {
        return WorkflowStatus.builder().scopeType(JournalScopeType.EPIC).scopeId("epic-one").phase(phase)
                .state("epic.next-work").callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of()).createdAt(T0)
                .phaseEnteredAt(phaseEnteredAt).updatedAt(phaseEnteredAt).retained(Map.of()).build();
    }

    @Test
    @DisplayName("two plans waiting at overlapping times cost the epic their union, not their sum")
    void overlappingWaitsAreAUnion() {
        var first = plan(FIRST, 10, 40);
        var second = plan(SECOND, 30, 60);

        var time = EpicTime.of(epic().build(), null, Map.of(SECOND, second, FIRST, first), Set.of(), at(200));

        assertAll("the epic's time",
                () -> assertEquals(Duration.ofSeconds(50), time.operator(), "the overlapping waits count once"),
                () -> assertFalse(time.atLeast(), "with every plan's records the figure is exact"),
                () -> assertEquals(Duration.ofSeconds(200), time.span().total(), "an open epic runs to the answer"),
                () -> assertTrue(time.span().end().isEmpty(), "an open epic has no end"),
                () -> assertEquals(List.of(FIRST, SECOND), time.plans().stream().map(EpicTime.PlanShare::planId)
                        .toList(), "the plans are listed by their id"),
                () -> assertEquals(Duration.ofSeconds(30),
                        time.plans().getFirst().split().time(TimeGroup.OPERATOR), "each plan keeps its own split"),
                () -> assertEquals(Duration.ofSeconds(100), time.plans().getFirst().total(),
                        "each plan keeps its own span"));
    }

    @Test
    @DisplayName("a deleted plan makes the operator's time a floor")
    void aDeletedPlanMakesAFloor() {
        var time = EpicTime.of(epic().build(), null, Map.of(FIRST, plan(FIRST, 10, 40)), Set.of(GONE), at(200));

        assertAll("the epic's time",
                () -> assertTrue(time.atLeast(), "a plan without records makes a floor"),
                () -> assertEquals(Duration.ofSeconds(30), time.operator(), "the known wait is still counted"),
                () -> assertEquals(1, time.plans().size(), "the deleted plan has no split"));
    }

    @Test
    @DisplayName("an archived epic ends with its archiving")
    void anArchivedEpicEndsWithItsArchiving() {
        var archived = epic().archivedAt(at(35)).build();

        var time = EpicTime.of(archived, null, Map.of(FIRST, plan(FIRST, 10, 40)), Set.of(), at(200));

        assertAll("the epic's time",
                () -> assertEquals(Duration.ofSeconds(35), time.span().total(), "the span ends at the archiving"),
                () -> assertEquals(at(35), time.span().endedAt(), "the end is the archiving"),
                () -> assertEquals(Duration.ofSeconds(25), time.operator(), "a wait counts within the epic's span"));
    }

    @Test
    @DisplayName("an epic that ended without an archive ends with its terminal status, and one that runs does not")
    void anEpicEndedWithoutAnArchiveEndsWithItsStatus() {
        var header = epic().build();
        var plans = Map.of(FIRST, plan(FIRST, 10, 40));

        var released = EpicTime.of(header, epicStatus("aborted", at(35)), plans, Set.of(), at(200));
        var running = EpicTime.of(header, epicStatus("epic", at(35)), plans, Set.of(), at(200));

        assertAll("the end of the epic",
                () -> assertEquals(at(35), released.span().endedAt(), "a released epic ends with its status"),
                () -> assertEquals(Duration.ofSeconds(25), released.operator(), "a wait counts up to that end"),
                () -> assertEquals(Duration.ofSeconds(200), running.span().total(), "a running epic has no end"));
    }

    @Test
    @DisplayName("a clock that stepped back behind the creation gives an empty span, not a failure")
    void aClockBehindTheCreationGivesAnEmptySpan() {
        var header = epic().build();

        var time = EpicTime.of(header, null, Map.of(), Set.of(), header.createdAt().minusSeconds(5));

        assertAll("the epic's time",
                () -> assertEquals(Duration.ZERO, time.span().total(), "the span is never negative"),
                () -> assertEquals(Duration.ZERO, time.operator(), "nothing was waited for yet"));
    }
}
