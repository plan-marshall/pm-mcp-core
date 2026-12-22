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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.EpicLandingPort.BranchObservation;
import de.planmarshall.core.spi.EpicLandingPort.Dispatch;
import de.planmarshall.core.spi.EpicLandingPort.DispatchRequest;
import de.planmarshall.core.spi.EpicLandingPort.LandingAttempt;
import de.planmarshall.core.spi.EpicLandingPort.OpenPullRequest;
import de.planmarshall.workflow.epic.EpicLandingPlan.Composed;
import de.planmarshall.workflow.epic.EpicLandingPlan.Mode;
import de.planmarshall.workflow.epic.EpicLandingPlan.NothingToLand;
import de.planmarshall.workflow.epic.EpicLandingPlan.Outcome;
import de.planmarshall.workflow.epic.EpicLandingPlan.Refused;
import de.planmarshall.workflow.epic.EpicLandingPlan.Request;

/**
 * The landing composition: the ledger-path refusal, the empty snapshot, one pull request for every pending epic, the
 * reuse of the open pull request, the required CI checks as the gate, and the dispatch bound to the snapshot's head
 * called through the port.
 */
@EnableGeneratorController
@DisplayName("EpicLandingPlan")
class EpicLandingPlanTest {

    private static final String HEAD = "a".repeat(40);
    private static final String BASE = "b".repeat(40);

    private static EpicLandingSnapshot snapshot(List<String> changedPaths) {
        return EpicLandingSnapshot.from(new BranchObservation(HEAD, "main", BASE, List.of("c1", "c2"), changedPaths,
                List.of("plan-a"), List.of("msg-0001")));
    }

    private static Request request(EpicLandingSnapshot snapshot, String variant, boolean archiving) {
        return Request.builder()
                .snapshot(snapshot)
                .landingVariant(variant)
                .requiredChecks(Set.of("build", "test"))
                .mergeQueueRequired(false)
                .archiving(archiving)
                .build();
    }

    @Nested
    @DisplayName("refusals")
    class Refusals {

        @Test
        @DisplayName("an empty snapshot has nothing to land and calls no port")
        void emptySnapshot() {
            EpicLandingPort port = createMock(EpicLandingPort.class);
            replay(port);

            var outcome = EpicLandingPlan.compose(request(EpicLandingSnapshot.from(new BranchObservation(HEAD, "main",
                    BASE, List.of(), List.of(), List.of(), List.of())), "landing.pull-request", false), port);
            verify(port);

            assertInstanceOf(NothingToLand.class, outcome, "the empty snapshot is nothing to land");
        }

        @Test
        @DisplayName("a snapshot with a stray path is refused naming the path")
        void strayPathRefused() {
            var stray = ".marshall/config/project.json";
            EpicLandingPort port = createMock(EpicLandingPort.class);
            replay(port);

            var outcome = EpicLandingPlan.compose(
                    request(snapshot(List.of(stray, ".marshall/epics/epic-a/epic.json")), "landing.pull-request",
                            false), port);
            verify(port);

            var refusal = assertInstanceOf(Refused.class, outcome, "the stray path refuses the landing");
            assertAll("the stray-path refusal",
                    () -> assertEquals(Refused.NOT_A_LEDGER_PATH, refusal.reason(),
                            "the refusal names the ledger-path rule"),
                    () -> assertEquals(stray, refusal.path(), "the refusal names the stray path"));
        }

        @Test
        @DisplayName("an unknown landing variant is refused")
        void unknownVariantRefused() {
            EpicLandingPort port = createMock(EpicLandingPort.class);
            replay(port);

            var outcome = EpicLandingPlan.compose(
                    request(snapshot(List.of(".marshall/epics/epic-a/epic.json")), "landing.unknown", false), port);
            verify(port);

            var refusal = assertInstanceOf(Refused.class, outcome, "the unknown variant is refused");
            assertEquals(Refused.UNKNOWN_LANDING_VARIANT, refusal.reason(), "the refusal names the variant");
        }

        @Test
        @DisplayName("a head whose last landing attempt failed is refused until a new head or a retry")
        void failedHeadRefused() {
            EpicLandingPort port = createMock(EpicLandingPort.class);
            replay(port);
            var request = Request.builder()
                    .snapshot(snapshot(List.of(".marshall/epics/epic-a/epic.json")))
                    .landingVariant("landing.pull-request")
                    .requiredChecks(Set.of("build"))
                    .mergeQueueRequired(false)
                    .archiving(false)
                    .lastAttempt(new LandingAttempt(HEAD, true))
                    .build();

            var outcome = EpicLandingPlan.compose(request, port);
            verify(port);

            assertAll("the failed head refusal",
                    () -> assertInstanceOf(Refused.class, outcome, "the failed head is refused"),
                    () -> assertEquals(Refused.FAILED_HEAD, ((Refused) outcome).reason(),
                            "the refusal names the failed head"),
                    () -> assertEquals(HEAD, ((Refused) outcome).path(), "the refusal names the head"));
        }
    }

    @Nested
    @DisplayName("pull request")
    class PullRequestComposition {

        @Test
        @DisplayName("two epics share one pull request, gated by the required checks and dispatched through the port")
        void twoEpicsOnePullRequest() {
            var paths = List.of(".marshall/epics/epic-a/queue/plan-a.json",
                    ".marshall/epics/epic-b/epic.json");
            EpicLandingPort port = createMock(EpicLandingPort.class);
            expect(port.openPullRequest(EpicLandingPlan.EPIC_BRANCH)).andReturn(Optional.empty());
            expect(port.dispatch(new DispatchRequest(HEAD, "main", false))).andReturn(Dispatch.CI_MERGE);
            replay(port);

            var outcome = EpicLandingPlan.compose(request(snapshot(paths), "landing.pull-request", false), port);
            verify(port);

            var composed = assertInstanceOf(Composed.class, outcome, "the landing is composed");
            assertAll("the one pull request",
                    () -> assertEquals(Mode.PULL_REQUEST, composed.mode(), "the landing opens a pull request"),
                    () -> assertEquals(List.of("epic-a", "epic-b"), composed.epicsTouched(),
                            "both epics are covered by the one landing"),
                    () -> assertEquals(Set.of("build", "test"), composed.requiredChecks(),
                            "the gate is the required CI checks"),
                    () -> assertEquals(List.of("c1", "c2"), composed.commits(), "the commits are carried"),
                    () -> assertEquals(HEAD, composed.head(), "the composition names the head"),
                    () -> assertEquals("main", composed.baseBranch(), "the composition names the base branch"),
                    () -> assertEquals(Dispatch.CI_MERGE, composed.dispatch(),
                            "the dispatch comes from the port bound to the head"),
                    () -> assertNull(composed.reusedPullRequest(), "no open pull request was reused"),
                    () -> assertTrue(composed.title().contains("epic-a") && composed.title().contains("epic-b"),
                            "the title names both epics"),
                    () -> assertTrue(composed.body().contains("epic-a") && composed.body().contains("epic-b"),
                            "the body names both epics"),
                    () -> assertTrue(composed.body().contains(".marshall/epics/epic-a/queue/plan-a.json"),
                            "the body names the queue row changed"),
                    () -> assertTrue(composed.body().contains("plan-a"), "the body names the landing added"),
                    () -> assertTrue(composed.body().contains("msg-0001"), "the body names the inbox record added"),
                    () -> assertFalse(composed.body().contains(".plan/"), "the body reads no plan artifact"));
        }

        @Test
        @DisplayName("a second landing reuses the open pull request and opens no duplicate")
        void secondLandingReusesOpenPullRequest() {
            var open = new OpenPullRequest(77, HEAD, EpicLandingPlan.EPIC_BRANCH);
            EpicLandingPort port = createMock(EpicLandingPort.class);
            expect(port.openPullRequest(EpicLandingPlan.EPIC_BRANCH)).andReturn(Optional.of(open));
            expect(port.dispatch(new DispatchRequest(HEAD, "main", true))).andReturn(Dispatch.CI_ENQUEUE);
            replay(port);

            var outcome = EpicLandingPlan.compose(Request.builder()
                    .snapshot(snapshot(List.of(".marshall/epics/epic-a/epic.json")))
                    .landingVariant("landing.pull-request")
                    .requiredChecks(Set.of("build"))
                    .mergeQueueRequired(true)
                    .archiving(false)
                    .build(), port);
            verify(port);

            var composed = assertInstanceOf(Composed.class, outcome, "the repeated landing is composed");
            assertAll("the reused pull request",
                    () -> assertEquals(open, composed.reusedPullRequest(), "the open pull request is reused"),
                    () -> assertTrue(composed.reusesOpenPullRequest(), "the composition says reuse"),
                    () -> assertEquals(Dispatch.CI_ENQUEUE, composed.dispatch(),
                            "the merge-queue dispatch comes from the port"));
        }

        @Test
        @DisplayName("landing.files lands the ledger as one pull request since a ledger is never left uncommitted")
        void landingFilesIsOnePullRequest() {
            EpicLandingPort port = createMock(EpicLandingPort.class);
            expect(port.openPullRequest(EpicLandingPlan.EPIC_BRANCH)).andReturn(Optional.empty());
            expect(port.dispatch(new DispatchRequest(HEAD, "main", false))).andReturn(Dispatch.CI_MERGE);
            replay(port);

            var outcome = EpicLandingPlan.compose(
                    request(snapshot(List.of(".marshall/epics/epic-a/epic.json")), "landing.files", false), port);
            verify(port);

            var composed = assertInstanceOf(Composed.class, outcome, "the landing.files landing is composed");
            assertEquals(Mode.PULL_REQUEST, composed.mode(), "landing.files composes one pull request");
        }
    }

    @Nested
    @DisplayName("main push")
    class MainPush {

        @Test
        @DisplayName("landing.main pushes the branch commits onto the base branch with no pull request or dispatch")
        void landingMainPushesCommits() {
            EpicLandingPort port = createMock(EpicLandingPort.class);
            replay(port);

            var outcome = EpicLandingPlan.compose(
                    request(snapshot(List.of(".marshall/epics/epic-a/epic.json")), "landing.main", false), port);
            verify(port);

            var composed = assertInstanceOf(Composed.class, outcome, "the landing.main landing is composed");
            assertAll("the main push",
                    () -> assertEquals(Mode.MAIN_PUSH, composed.mode(), "landing.main pushes to the base branch"),
                    () -> assertEquals(List.of("c1", "c2"), composed.commits(),
                            "the branch commits are pushed onto the base branch"),
                    () -> assertEquals("main", composed.baseBranch(), "the push targets the base branch"),
                    () -> assertNull(composed.dispatch(), "no pull-request dispatch is called"),
                    () -> assertNull(composed.reusedPullRequest(), "no pull request is reused"));
        }

        @Test
        @DisplayName("an archived ledger is a ledger path while archiving")
        void archivedLedgerAllowedWhileArchiving() {
            EpicLandingPort port = createMock(EpicLandingPort.class);
            expect(port.openPullRequest(EpicLandingPlan.EPIC_BRANCH)).andReturn(Optional.empty());
            expect(port.dispatch(new DispatchRequest(HEAD, "main", false))).andReturn(Dispatch.CI_MERGE);
            replay(port);

            Outcome outcome = EpicLandingPlan.compose(
                    request(snapshot(List.of(".marshall/archived-epics/epic-a-2026-12-18/epic.json")),
                            "landing.pull-request", true), port);
            verify(port);

            assertInstanceOf(Composed.class, outcome, "the archived ledger is composed while archiving");
        }
    }
}
