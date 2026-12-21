/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.land;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.InFlightLandingStatePort;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.workflow.land.ShortLandingWait.Failed;
import de.planmarshall.workflow.land.ShortLandingWait.GiveUpRefused;
import de.planmarshall.workflow.land.ShortLandingWait.GivenUp;
import de.planmarshall.workflow.land.ShortLandingWait.Landed;
import de.planmarshall.workflow.land.ShortLandingWait.Pending;
import de.planmarshall.workflow.land.ShortLandingWait.RetryAllowed;
import de.planmarshall.workflow.land.ShortLandingWait.RetryBlocked;
import de.planmarshall.workflow.land.ShortLandingWait.WaitInput;

/**
 * The wait for the merge, the outcomes and the hold of a short landing: the stamped exits, the hold
 * {@code landing_failed} with its acts, the retry of a failed head, the in-flight state, and the crash resume.
 */
@EnableGeneratorController
@DisplayName("ShortLandingWait")
class ShortLandingWaitTest {

    private static final String HEAD = "a".repeat(40);
    private static final String MERGE = "b".repeat(40);

    private static WaitInput input(ShortLandingKind kind, LandingOutcome.Observed observed, String sha,
            boolean mergeCommandSucceeded) {
        return WaitInput.builder().kind(kind).head(HEAD)
                .observation(new LandingOutcome.Observation(observed, sha))
                .mergeCommandSucceeded(mergeCommandSucceeded).build();
    }

    @Test
    @DisplayName("a merged observation with its merge commit lands from the observation alone")
    void landedFromObservation() {
        var result = ShortLandingWait.settle(input(ShortLandingKind.SETUP, LandingOutcome.Observed.MERGED, MERGE,
                false));

        var landed = assertInstanceOf(Landed.class, result, "the landing is landed");
        assertEquals(MERGE, landed.mergeCommitSha(), "the observed merge commit is reported");
    }

    @Test
    @DisplayName("a merge command that succeeded while the pull request is open is not landed")
    void openWithSuccessfulMergeCommandIsPending() {
        var result = ShortLandingWait.settle(input(ShortLandingKind.SETUP, LandingOutcome.Observed.OPEN, null, true));

        assertInstanceOf(Pending.class, result, "an open pull request has no landing verdict yet");
    }

    @Test
    @DisplayName("ejected, closed, timed-out, cancelled and refused merges or pushes show the landing_failed hold")
    void failuresShowTheHold() {
        var ejected = assertInstanceOf(Failed.class,
                ShortLandingWait.settle(input(ShortLandingKind.REMOVAL, LandingOutcome.Observed.EJECTED, null, true)),
                "ejected shows the hold");
        var closed = assertInstanceOf(Failed.class,
                ShortLandingWait.settle(input(ShortLandingKind.REMOVAL, LandingOutcome.Observed.CLOSED, null, true)),
                "closed shows the hold");
        var timedOut = assertInstanceOf(Failed.class,
                ShortLandingWait.settle(input(ShortLandingKind.REMOVAL, LandingOutcome.Observed.TIMED_OUT, null,
                        true)), "timed out shows the hold");
        var cancelled = assertInstanceOf(Failed.class,
                ShortLandingWait.settle(input(ShortLandingKind.REMOVAL, LandingOutcome.Observed.CANCELLED, null,
                        true)), "cancelled shows the hold");
        var mergeRefused = assertInstanceOf(Failed.class,
                ShortLandingWait.settle(WaitInput.builder().kind(ShortLandingKind.SETUP).head(HEAD)
                        .observation(new LandingOutcome.Observation(LandingOutcome.Observed.OPEN, null))
                        .mergeRefused(true).build()), "a refused merge shows the hold");
        var pushRefused = assertInstanceOf(Failed.class,
                ShortLandingWait.settle(WaitInput.builder().kind(ShortLandingKind.UNIT).head(HEAD)
                        .observation(new LandingOutcome.Observation(LandingOutcome.Observed.OPEN, null))
                        .pushRefused(true).build()), "a refused push shows the hold");

        assertAll("the landing_failed hold",
                () -> assertEquals("landing_failed", ejected.hold(), "the hold is landing_failed"),
                () -> assertEquals("ejected", ejected.cause(), "the cause is ejected"),
                () -> assertEquals("closed", closed.cause(), "the failure cause is closed"),
                () -> assertEquals("timed_out", timedOut.cause(), "the cause is timed_out"),
                () -> assertEquals("closed", cancelled.cause(), "the cancelled landing maps to closed"),
                () -> assertEquals("merge_refused", mergeRefused.cause(), "the cause is merge_refused"),
                () -> assertEquals("push_refused", pushRefused.cause(), "the cause is push_refused"),
                () -> assertEquals(List.of("retry", "give_up"), ejected.acts(),
                        "removal offers retry and give_up"),
                () -> assertEquals(List.of("retry"), pushRefused.acts(), "unit offers retry only"));
    }

    @Test
    @DisplayName("give_up is offered for removal and setup and refused for unit")
    void giveUpOfferedWhereSpecified() {
        var removalGivenUp = ShortLandingWait.giveUp(ShortLandingKind.REMOVAL);
        var setupGivenUp = ShortLandingWait.giveUp(ShortLandingKind.SETUP);
        var unitRefused = ShortLandingWait.giveUp(ShortLandingKind.UNIT);

        assertAll("give_up",
                () -> assertInstanceOf(GivenUp.class, removalGivenUp, "removal can be given up"),
                () -> assertInstanceOf(GivenUp.class, setupGivenUp, "setup can be given up"),
                () -> assertInstanceOf(GiveUpRefused.class, unitRefused, "unit cannot be given up"));
    }

    @Test
    @DisplayName("the wait dispatches the merge through EpicLandingPort for the head and base branch")
    void dispatchThroughEpicLandingPort() {
        EpicLandingPort port = createMock(EpicLandingPort.class);
        expect(port.dispatch(new EpicLandingPort.DispatchRequest(HEAD, "main", true)))
                .andReturn(EpicLandingPort.Dispatch.CI_ENQUEUE);
        replay(port);

        var dispatch = ShortLandingWait.dispatch(HEAD, "main", true, port);
        verify(port);

        assertEquals(EpicLandingPort.Dispatch.CI_ENQUEUE, dispatch, "the merge dispatch comes from the port");
    }

    @Test
    @DisplayName("a retry of the head that failed is blocked until the head changes")
    void retryBlockedOnFailedHead() {
        var blocked = ShortLandingWait.retry(HEAD, HEAD);
        var changed = ShortLandingWait.retry(HEAD, MERGE);

        assertAll("retry decision",
                () -> assertInstanceOf(RetryBlocked.class, blocked, "the failed head is blocked"),
                () -> assertInstanceOf(RetryAllowed.class, changed, "a new head is allowed"));
    }

    @Test
    @DisplayName("the in-flight state lists a landing from prepare until it is terminal, not after")
    void inFlightStateListsAndEnds() {
        var states = new ShortLandingStates();
        var landing = InFlightLandingStatePort.InFlightLanding.builder().projectId("project-a")
                .kind("git.land-setup").state("preparing").startedAt(Instant.parse("2026-12-21T10:00:00Z")).build();

        states.started(landing);
        var whileRunning = states.inFlight();
        states.pullRequest("project-a", "git.land-setup", 12, "await-merge");
        var withPullRequest = states.inFlight();
        states.ended("project-a", "git.land-setup");
        var afterEnd = states.inFlight();

        assertAll("the in-flight landing",
                () -> assertEquals(1, whileRunning.size(), "one landing is listed while preparing"),
                () -> assertEquals(Integer.valueOf(12), withPullRequest.getFirst().pullRequest(),
                        "the pull request is shown while running"),
                () -> assertTrue(afterEnd.isEmpty(), "the landing is not listed once terminal"));
    }
}
