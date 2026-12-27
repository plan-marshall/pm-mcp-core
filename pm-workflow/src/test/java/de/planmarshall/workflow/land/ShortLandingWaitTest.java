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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.LandingFailureCause;
import de.planmarshall.core.spi.ShortLandingKind;
import de.planmarshall.workflow.land.LandingOutcome.Observed;
import de.planmarshall.workflow.land.ShortLandingWait.Exit;
import de.planmarshall.workflow.land.ShortLandingWait.Failed;
import de.planmarshall.workflow.land.ShortLandingWait.GiveUpRefused;
import de.planmarshall.workflow.land.ShortLandingWait.GivenUp;
import de.planmarshall.workflow.land.ShortLandingWait.Landed;
import de.planmarshall.workflow.land.ShortLandingWait.Pending;
import de.planmarshall.workflow.land.ShortLandingWait.Refused;
import de.planmarshall.workflow.land.ShortLandingWait.RetryAllowed;
import de.planmarshall.workflow.land.ShortLandingWait.RetryBlocked;
import de.planmarshall.workflow.land.ShortLandingWait.WaitInput;

/**
 * The wait for the merge, the outcomes and the hold of a short landing (PM-WF-16): the observation outranks a
 * command, the causes are the one set of the hold, a stalled wait times out, and a retry of the failed head needs the
 * operator's act.
 */
@EnableGeneratorController
@DisplayName("ShortLandingWait")
class ShortLandingWaitTest {

    private static final String HEAD = "a".repeat(40);
    private static final String MERGE = "b".repeat(40);
    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");
    // any bound serves: each test places the last progress relative to it
    private static final Duration BOUND = Duration.ofMinutes(30);

    private static WaitInput.WaitInputBuilder input(ShortLandingKind kind, Observed observed, String sha) {
        return WaitInput.builder().kind(kind).head(HEAD)
                .observation(new LandingOutcome.Observation(observed, sha))
                .lastProgress(NOW).now(NOW).stallBound(BOUND);
    }

    private static LandingFailureCause causeOf(ShortLandingWait.Result result) {
        return assertInstanceOf(Failed.class, result, "the landing shows the hold").cause();
    }

    @Nested
    @DisplayName("the observation decides")
    class Observation {

        @Test
        @DisplayName("a merged observation with its merge commit lands from the observation alone")
        void landedFromObservation() {
            var result = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.MERGED, MERGE).build());

            assertEquals(new Landed(MERGE), result, "the observed merge commit is the landing");
        }

        @Test
        @DisplayName("a merge command that succeeded while the pull request is open is not landed")
        void openWithSuccessfulMergeCommandIsPending() {
            var result = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.OPEN, null)
                    .mergeCommandSucceeded(true).build());

            assertInstanceOf(Pending.class, result, "an open pull request has no landing verdict yet");
        }

        @Test
        @DisplayName("a refused merge or push beside an observed merge is landed")
        void observationOutranksARefusedCommand() {
            var mergeRefused = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.MERGED, MERGE)
                    .mergeRefused(true).build());
            var pushRefused = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.MERGED, MERGE)
                    .pushRefused(true).build());

            assertAll("the observed merge",
                    () -> assertEquals(new Landed(MERGE), mergeRefused, "a refused merge command does not undo it"),
                    () -> assertEquals(new Landed(MERGE), pushRefused, "a refused push does not undo it"));
        }

        @Test
        @DisplayName("an observed closing names the failure, also beside a refused merge command")
        void observedFailureOutranksARefusedCommand() {
            var result = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.CLOSED, null)
                    .mergeRefused(true).build());

            assertEquals(LandingFailureCause.CLOSED, causeOf(result), "the observed cause is the hold's cause");
        }
    }

    @Nested
    @DisplayName("a merge refused for another head")
    class RefusedForAnotherHead {

        private static WaitInput.WaitInputBuilder mismatch(ShortLandingKind kind, Observed observed, String sha) {
            return input(kind, observed, sha).mergeRefused(true).mergeRefusedForOtherHead(true);
        }

        @ParameterizedTest
        @EnumSource(ShortLandingKind.class)
        // the cause name is the contract of State Catalogue, Short Landings (await-merge to refused)
        @DisplayName("ends the landing as refused with pull_request_head_mismatch, without a hold or an act")
        void endsRefusedWithoutAHold(ShortLandingKind kind) {
            var result = ShortLandingWait.settle(mismatch(kind, Observed.OPEN, null).build());

            assertAll("the refused landing",
                    () -> assertEquals(new Refused("pull_request_head_mismatch", HEAD), result,
                            "the landing is refused with its cause"),
                    () -> assertFalse(result instanceof Failed, "a refused landing shows no hold"),
                    () -> assertEquals(Optional.of(Exit.REFUSED), ShortLandingWait.exitOf(result),
                            "the landing leaves the view as refused"));
        }

        @Test
        @DisplayName("the observation still decides first: merged is landed, an observed failure holds")
        void observationDecidesFirst() {
            var merged = ShortLandingWait.settle(mismatch(ShortLandingKind.SETUP, Observed.MERGED, MERGE).build());
            var closed = ShortLandingWait.settle(mismatch(ShortLandingKind.SETUP, Observed.CLOSED, null).build());

            assertAll(
                    () -> assertEquals(new Landed(MERGE), merged, "an observed merge is landed all the same"),
                    () -> assertEquals(LandingFailureCause.CLOSED, causeOf(closed),
                            "an observed closing keeps its own cause"));
        }

        @Test
        @DisplayName("control: every other refused merge and every refused push hold as before")
        void otherRefusalsHold() {
            var otherMerge = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.OPEN, null)
                    .mergeRefused(true).build());
            var pushBeside = ShortLandingWait.settle(mismatch(ShortLandingKind.SETUP, Observed.OPEN, null)
                    .pushRefused(true).build());

            assertAll(
                    () -> assertEquals(LandingFailureCause.REFUSED_MERGE, causeOf(otherMerge),
                            "another refused merge is the hold"),
                    () -> assertEquals(Optional.of(Exit.FAILED), ShortLandingWait.exitOf(otherMerge),
                            "a held landing leaves the view as failed"),
                    () -> assertEquals(LandingFailureCause.REFUSED_PUSH, causeOf(pushBeside),
                            "a refused push holds beside a mismatch"));
        }

        @Test
        @DisplayName("a merge named refused for another head without being refused is no input of the wait")
        void mismatchWithoutARefusedMergeIsRefused() {
            var builder = input(ShortLandingKind.UNIT, Observed.OPEN, null).mergeRefusedForOtherHead(true);

            assertThrows(IllegalArgumentException.class, builder::build,
                    "a mismatch needs the refused merge beside it");
        }
    }

    @Nested
    @DisplayName("the exit a result records")
    class Exits {

        @Test
        @DisplayName("each end has its own exit, and a pending wait and a refused give_up have none")
        void everyResultHasItsExit() {
            assertAll(
                    () -> assertEquals(Optional.of(Exit.LANDED), ShortLandingWait.exitOf(new Landed(MERGE)),
                            "a landed landing ends as landed"),
                    () -> assertEquals(Optional.of(Exit.LEFT), ShortLandingWait.exitOf(new ShortLandingWait.Left()),
                            "a left change ends as left"),
                    () -> assertEquals(Optional.of(Exit.GIVEN_UP), ShortLandingWait.exitOf(new GivenUp()),
                            "a given-up landing ends as given up"),
                    () -> assertEquals(Optional.empty(), ShortLandingWait.exitOf(new Pending()),
                            "a pending wait has no end yet"),
                    () -> assertEquals(Optional.empty(),
                            ShortLandingWait.exitOf(new GiveUpRefused(ShortLandingWait.GIVE_UP_REFUSED)),
                            "a refused give_up keeps the hold"));
        }

        @Test
        // the cause names are the contract of State Catalogue, Short Landings: lifecycle_closed since PLAN-CL-13
        @DisplayName("a refusal of the prepare ends as refused, and only a refused push as failed")
        void refusalOfThePrepareEndsRefused() {
            assertAll(
                    () -> assertEquals(Exit.REFUSED,
                            ShortLandingWait.exitOf(new ShortLanding.Refused("lifecycle_closed", null)),
                            "a closed lifecycle ends as refused"),
                    () -> assertEquals(Exit.REFUSED,
                            ShortLandingWait.exitOf(new ShortLanding.Refused("pull_request_head_mismatch", HEAD)),
                            "a head mismatch ends as refused"),
                    () -> assertEquals(Exit.FAILED,
                            ShortLandingWait.exitOf(new ShortLanding.Refused("refused_push", HEAD)),
                            "a refused push ends as failed, the hold"));
        }
    }

    @Nested
    @DisplayName("the hold landing_failed")
    class Hold {

        @Test
        @DisplayName("each observed failure and each refused command shows the hold with its own cause")
        void failuresShowTheHold() {
            var ejected = assertInstanceOf(Failed.class,
                    ShortLandingWait.settle(input(ShortLandingKind.REMOVAL, Observed.EJECTED, null).build()),
                    "ejected shows the hold");
            var closed = ShortLandingWait.settle(input(ShortLandingKind.REMOVAL, Observed.CLOSED, null).build());
            var timedOut = ShortLandingWait.settle(input(ShortLandingKind.REMOVAL, Observed.TIMED_OUT, null).build());
            var cancelled = ShortLandingWait.settle(input(ShortLandingKind.REMOVAL, Observed.CANCELLED, null)
                    .build());
            var mergeRefused = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.OPEN, null)
                    .mergeRefused(true).build());
            var pushRefused = assertInstanceOf(Failed.class,
                    ShortLandingWait.settle(input(ShortLandingKind.UNIT, Observed.OPEN, null).pushRefused(true)
                            .build()), "a refused push shows the hold");

            // the hold and the cause names are the contract of State Catalogue, Holds and Their Acts
            assertAll("the landing_failed hold",
                    () -> assertEquals("landing_failed", ejected.hold(), "the hold is landing_failed"),
                    () -> assertEquals("ejected", ejected.cause().wireName(), "the cause is ejected"),
                    () -> assertEquals("closed", causeOf(closed).wireName(), "the cause is closed, as observed"),
                    () -> assertEquals("timed_out", causeOf(timedOut).wireName(), "the cause is timed_out"),
                    () -> assertEquals("cancelled", causeOf(cancelled).wireName(),
                            "a cancelled landing keeps its own cause"),
                    () -> assertEquals("refused_merge", causeOf(mergeRefused).wireName(),
                            "the cause is refused_merge"),
                    () -> assertEquals("refused_push", pushRefused.cause().wireName(),
                            "the cause is refused_push"),
                    () -> assertEquals(List.of("retry", "give_up"), ejected.acts(),
                            "removal offers retry and give_up"),
                    () -> assertEquals(List.of("retry"), pushRefused.acts(), "unit offers retry only"));
        }

        @Test
        @DisplayName("the causes the wait produces are exactly the closed set of the hold")
        void causesAreTheOneSet() {
            var produced = EnumSet.noneOf(LandingFailureCause.class);
            for (var observed : Observed.values()) {
                if (ShortLandingWait.settle(input(ShortLandingKind.SETUP, observed,
                        observed == Observed.MERGED ? MERGE : null).build()) instanceof Failed failed) {
                    produced.add(failed.cause());
                }
            }
            produced.add(causeOf(ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.OPEN, null)
                    .mergeRefused(true).build())));
            produced.add(causeOf(ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.OPEN, null)
                    .pushRefused(true).build())));

            assertEquals(EnumSet.allOf(LandingFailureCause.class), produced,
                    "the wait produces every cause of the set and no other");
        }

        @ParameterizedTest
        @EnumSource(ShortLandingKind.class)
        @DisplayName("a refused push of the prepare becomes the hold with the kind's acts")
        void refusedPushBecomesTheHold(ShortLandingKind kind) {
            var refused = ShortLanding.Refused.builder().cause(ShortLanding.REFUSED_PUSH).head(HEAD).build();

            var hold = ShortLandingWait.holdOf(kind, refused);

            assertEquals(Optional.of(new Failed("landing_failed", LandingFailureCause.REFUSED_PUSH, HEAD,
                    ShortLandingWait.acts(kind))), hold, "the refused push is the hold landing_failed");
        }

        @Test
        @DisplayName("a refusal of the prepare that is no refused push is no hold")
        void otherRefusalIsNoHold() {
            var refused = new ShortLanding.Refused(ShortLanding.NOTHING_TO_LAND, null);

            assertEquals(Optional.empty(), ShortLandingWait.holdOf(ShortLandingKind.UNIT, refused),
                    "nothing to land holds nothing");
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
    }

    @Nested
    @DisplayName("the stall bound")
    class StallBound {

        @Test
        @DisplayName("a wait without progress past its bound is timed_out")
        void stalledWaitTimesOut() {
            var result = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.OPEN, null)
                    .lastProgress(NOW.minus(BOUND).minusSeconds(1)).build());

            assertEquals(LandingFailureCause.TIMED_OUT, causeOf(result), "the stalled wait ends as timed_out");
        }

        @Test
        @DisplayName("a wait whose last progress lies within the bound is still pending")
        void progressKeepsTheWait() {
            var atTheBound = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.OPEN, null)
                    .lastProgress(NOW.minus(BOUND)).build());
            var fresh = ShortLandingWait.settle(input(ShortLandingKind.SETUP, Observed.OPEN, null)
                    .lastProgress(NOW.minusSeconds(1)).build());

            assertAll("the wait with progress",
                    () -> assertInstanceOf(Pending.class, atTheBound, "exactly the bound is not past it"),
                    () -> assertInstanceOf(Pending.class, fresh, "recent progress keeps the wait open"));
        }

        @Test
        @DisplayName("the stall decision reads the last progress and the bound as values")
        void stalledIsAPureDecision() {
            assertAll("the stall decision",
                    () -> assertTrue(ShortLandingWait.stalled(NOW.minus(BOUND).minusMillis(1), NOW, BOUND),
                            "past the bound is stalled"),
                    () -> assertFalse(ShortLandingWait.stalled(NOW.minus(BOUND), NOW, BOUND),
                            "at the bound is not stalled"));
        }

        @Test
        @DisplayName("a negative stall bound is no input of the wait")
        void negativeBoundIsRefused() {
            var builder = input(ShortLandingKind.SETUP, Observed.OPEN, null).stallBound(Duration.ofSeconds(-1));

            assertThrows(IllegalArgumentException.class, builder::build, "a negative bound is refused");
        }
    }

    @Nested
    @DisplayName("the retry")
    class Retry {

        @Test
        @DisplayName("a retry of the failed head is blocked without the operator's act and allowed with it")
        void retryOfTheFailedHeadNeedsTheAct() {
            var automatic = ShortLandingWait.retry(HEAD, HEAD, false);
            var byOperator = ShortLandingWait.retry(HEAD, HEAD, true);

            assertAll("the retry on the failed head",
                    () -> assertEquals(new RetryBlocked(HEAD), automatic, "no retry starts on its own"),
                    () -> assertInstanceOf(RetryAllowed.class, byOperator, "the operator's act allows it"));
        }

        @Test
        @DisplayName("a retry on another head, or with no failed head, is allowed without the act")
        void retryOnANewHeadIsAllowed() {
            assertAll("the retry on a new head",
                    () -> assertInstanceOf(RetryAllowed.class, ShortLandingWait.retry(HEAD, MERGE, false),
                            "a changed head is allowed"),
                    () -> assertInstanceOf(RetryAllowed.class, ShortLandingWait.retry(null, HEAD, false),
                            "a landing that never failed is allowed"));
        }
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
}
