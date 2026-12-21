/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.WaitSlicePort;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.workflow.finalize.CiWaitObservation.MergeQueueWait;
import de.planmarshall.workflow.finalize.CiWaitObservation.WaitKind;

/**
 * The CI-wait observing writer, the wait slices of the CI, analysis and merge-queue waits and the stall deadline of
 * the merge-queue landing wait.
 */
@EnableGeneratorController
@DisplayName("CiWaitObservation")
class CiWaitObservationTest {

    private static final Instant T0 = Instant.ofEpochSecond(1_800_000_000L);
    private static final Duration EXPECTED = Duration.ofSeconds(1_800L);

    @Test
    @DisplayName("the record opens on entry with the expected duration and observes changes and deferrals")
    void opensAndObserves() {
        WaitSlicePort port = createMock(WaitSlicePort.class);
        var deferral = T0.plusSeconds(120);
        port.open(eq("w:" + WaitReason.PROVIDER_RATE_LIMIT.wireName() + "@" + T0.plusSeconds(60).toEpochMilli()),
                eq(WaitReason.PROVIDER_RATE_LIMIT), eq(T0.plusSeconds(60)));
        expectLastCall();
        port.close(eq("w:" + WaitReason.PROVIDER_RATE_LIMIT.wireName() + "@" + T0.plusSeconds(60).toEpochMilli()),
                eq(T0.plusSeconds(90)));
        expectLastCall();
        port.open(eq("w:" + WaitReason.PROVIDER_RATE_LIMIT.wireName() + "@" + T0.plusSeconds(90).toEpochMilli()),
                eq(WaitReason.PROVIDER_RATE_LIMIT), eq(T0.plusSeconds(90)));
        expectLastCall();
        port.close(eq("w:" + WaitReason.PROVIDER_RATE_LIMIT.wireName() + "@" + T0.plusSeconds(90).toEpochMilli()),
                eq(T0.plusSeconds(120)));
        expectLastCall();
        replay(port);

        var opened = CiWaitObservation.open(T0, EXPECTED);
        var changed = CiWaitObservation.observe(opened, T0.plusSeconds(30), true, null, "w", port);
        var unchanged = CiWaitObservation.observe(changed, T0.plusSeconds(45), false, null, "w", port);
        var deferred = CiWaitObservation.observe(unchanged, T0.plusSeconds(60), false, deferral, "w", port);
        var capped = CiWaitObservation.observe(deferred, T0.plusSeconds(90), false,
                T0.plusSeconds(10_000), "w", port);
        CiWaitObservation.closeDeferral("w", capped, T0.plusSeconds(120), port);

        assertAll("CI wait record",
                () -> assertEquals(T0, opened.since(), "the record opens at the wait's beginning"),
                () -> assertEquals(EXPECTED, opened.expectedDuration(), "the expected duration is handed in"),
                () -> assertEquals(T0.plusSeconds(30), changed.lastObservedChange(),
                        "an observed change moves the last observed change"),
                () -> assertEquals(T0.plusSeconds(30), unchanged.lastObservedChange(),
                        "an unchanged observation leaves the last change as it was"),
                () -> assertEquals(deferral, deferred.deferral().orElseThrow(),
                        "a stated Retry-After is recorded as a deferral"),
                () -> assertEquals(T0.plusSeconds(90).plusSeconds(3_600), capped.deferral().orElseThrow(),
                        "a Retry-After above the cap is deferred 3600 seconds"),
                () -> assertEquals(T0.plusSeconds(90), capped.observedAt(),
                        "every observation moves the observation instant"));
        verify(port);
    }

    @Test
    @DisplayName("the ci and merge_queue slices open on entry and close on leaving through the port")
    void slicesOpenAndClose() {
        WaitSlicePort port = createMock(WaitSlicePort.class);
        port.open(eq("ci-wait"), eq(WaitReason.CI), eq(T0));
        expectLastCall();
        port.close(eq("ci-wait"), eq(T0.plusSeconds(60)));
        expectLastCall();
        port.open(eq("queue-wait"), eq(WaitReason.MERGE_QUEUE), eq(T0));
        expectLastCall();
        port.close(eq("queue-wait"), eq(T0.plusSeconds(90)));
        expectLastCall();
        replay(port);

        CiWaitObservation.enter("ci-wait", WaitKind.CI, T0, port);
        CiWaitObservation.leave("ci-wait", T0.plusSeconds(60), port);
        CiWaitObservation.enter("queue-wait", WaitKind.MERGE_QUEUE, T0, port);
        CiWaitObservation.leave("queue-wait", T0.plusSeconds(90), port);

        verify(port);
    }

    @Test
    @DisplayName("the CI and analysis waits keep their route and no deadline")
    void waitsKeepRouteAndNoDeadline() {
        var ci = CiWaitObservation.route(WaitKind.CI);
        var analysis = CiWaitObservation.route(WaitKind.ANALYSIS);
        var queue = CiWaitObservation.route(WaitKind.MERGE_QUEUE);

        assertAll("wait routes",
                () -> assertEquals(CiWaitObservation.CI_WAIT_STATE, ci.state(),
                        "the CI wait keeps its state"),
                () -> assertFalse(ci.hasDeadline(), "the CI wait has no deadline"),
                () -> assertEquals(CiWaitObservation.ANALYSIS_WAIT_STATE, analysis.state(),
                        "the analysis wait keeps its state"),
                () -> assertFalse(analysis.hasDeadline(), "the analysis wait has no deadline"),
                () -> assertEquals(CiWaitObservation.MERGE_QUEUE_WAIT_STATE, queue.state(),
                        "the merge-queue wait rests in its state"),
                () -> assertTrue(queue.hasDeadline(), "the merge-queue wait keeps its stall deadline"));
    }

    @Test
    @DisplayName("the merge-queue landing wait times out past its stall deadline and stays on progress")
    void mergeQueueStallDeadline() {
        var timeout = Duration.ofMinutes(30);
        var lastProgress = T0;
        var pastDeadline = T0.plus(Duration.ofMinutes(61));
        var withinDeadline = T0.plus(Duration.ofMinutes(20));
        var progressed = T0.plus(Duration.ofMinutes(20));

        var timedOut = CiWaitObservation.mergeQueueWait(lastProgress, false, pastDeadline, timeout);
        var stillWaiting = CiWaitObservation.mergeQueueWait(lastProgress, false, withinDeadline, timeout);
        var advanced = CiWaitObservation.mergeQueueWait(lastProgress, true, progressed, timeout);
        var fallback = CiWaitObservation.mergeQueueWait(lastProgress, false, T0.plusSeconds(3_600), null);

        assertAll("merge-queue stall deadline",
                () -> assertTrue(timedOut.timedOut(), "no progress for twice the timeout times out"),
                () -> assertEquals(CiWaitObservation.MERGE_QUEUE_EXIT_STATE, timedOut.targetState(),
                        "timed_out enters finalize.merge-queue-exit"),
                () -> assertFalse(stillWaiting.timedOut(), "a wait within the deadline stays"),
                () -> assertEquals(CiWaitObservation.MERGE_QUEUE_WAIT_STATE, stillWaiting.targetState(),
                        "the wait stays in finalize.merge-queue-wait"),
                () -> assertEquals(progressed, advanced.lastProgressAt(),
                        "observed progress restarts the stall clock"),
                () -> assertFalse(advanced.timedOut(), "a wait that changes within the deadline stays"),
                () -> assertTrue(fallback.timedOut(), "the compiled fallback 3600 s applies without a timeout"),
                () -> assertEquals(T0.plus(Duration.ofMinutes(60)), timedOut.stallDeadline(),
                        "the deadline is twice the check-response timeout"));
    }

    @Test
    @DisplayName("a merge-queue wait without progress reaches its deadline on the boundary")
    void mergeQueueBoundary() {
        var timeout = Duration.ofSeconds(60);
        var result = CiWaitObservation.mergeQueueWait(T0, false, T0.plusSeconds(120), timeout);
        assertAll("boundary",
                () -> assertTrue(result.timedOut(), "the deadline boundary is timed_out"),
                () -> assertEquals(CiWaitObservation.MERGE_QUEUE_EXIT_STATE, result.targetState(),
                        "the boundary enters the exit state"));
    }

    @Test
    @DisplayName("a wait without a deferral hands no provider_rate_limit slice")
    void noDeferralNoSlice() {
        WaitSlicePort port = createMock(WaitSlicePort.class);
        replay(port);
        var opened = CiWaitObservation.open(T0, EXPECTED);

        var observed = CiWaitObservation.observe(opened, T0.plusSeconds(30), true, null, "w", port);

        assertAll("no deferral",
                () -> assertEquals(T0.plusSeconds(30), observed.observedAt(), "the observation is recorded"),
                () -> assertTrue(observed.deferral().isEmpty(), "no deferral is in force"));
        verify(port);
    }

    @Test
    @DisplayName("a Retry-After at or before the observation opens no slice and closes none")
    void expiredDeferralOpensNoSlice() {
        WaitSlicePort port = createMock(WaitSlicePort.class);
        replay(port);
        var opened = CiWaitObservation.open(T0, EXPECTED);

        var expired = CiWaitObservation.observe(opened, T0.plusSeconds(60), false, T0.plusSeconds(30), "w", port);
        var equal = CiWaitObservation.observe(expired, T0.plusSeconds(90), false, T0.plusSeconds(60), "w", port);
        CiWaitObservation.closeDeferral("w", equal, T0.plusSeconds(120), port);

        assertAll("expired deferral",
                () -> assertTrue(expired.deferral().isPresent(), "the past deferral instant is kept"),
                () -> assertTrue(equal.deferral().isPresent(), "the equal deferral instant is kept"));
        verify(port);
    }

    @Test
    @DisplayName("a running merge-queue wait stays in its wait state and is not timed out")
    void mergeQueueWaitRunning() {
        var wait = new MergeQueueWait(false, CiWaitObservation.MERGE_QUEUE_WAIT_STATE, T0, T0.plusSeconds(60));
        assertAll("running wait",
                () -> assertFalse(wait.timedOut(), "a running wait is not timed out"),
                () -> assertEquals(CiWaitObservation.MERGE_QUEUE_WAIT_STATE, wait.targetState(),
                        "a running wait stays in the wait state"));
    }
}
