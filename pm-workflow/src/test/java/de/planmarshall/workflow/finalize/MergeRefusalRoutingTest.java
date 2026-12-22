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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.RetryCounters.RetryRule;
import de.planmarshall.workflow.finalize.MergeRefusalRouting.Dispatch;
import de.planmarshall.workflow.finalize.MergeRefusalRouting.Outcome;

/**
 * The merge refusal routing and the merge dispatch: every refusal class routed, the server-rule retry budget charged
 * and spent, the first checks-pending refusal free, the non-blocking finding made blocking through the port and the
 * dispatch choice.
 */
@EnableGeneratorController
@DisplayName("MergeRefusalRouting")
class MergeRefusalRoutingTest {

    private static final String HEAD = "a".repeat(40);
    private static final String OTHER_HEAD = "b".repeat(40);

    private static FindingsWritePort silentPort() {
        FindingsWritePort port = createMock(FindingsWritePort.class);
        replay(port);
        return port;
    }

    private static MergeRefusalRouting.Input.InputBuilder input(MergeRefusalClass refusalClass) {
        return MergeRefusalRouting.Input.builder().refusalClass(refusalClass).headSha(HEAD)
                .firstChecksPendingAtHead(true).allGreenSincePending(false).reEnterAttempts(0)
                .mergedHeadSha(HEAD).pendingCheckNames(List.of());
    }

    @Test
    @DisplayName("every refusal class is routed to a state")
    void everyClassRouted() {
        var port = silentPort();
        for (var refusalClass : MergeRefusalClass.values()) {
            var decision = MergeRefusalRouting.route(input(refusalClass).build(), port);
            assertAll("class " + refusalClass.wireName(),
                    () -> assertEquals(refusalClass.wireName(), MergeRefusalClass.fromWireName(refusalClass.wireName())
                            .orElseThrow().wireName(), "the wire name round-trips"),
                    () -> assertFalse(decision.targetState().isBlank(), "the class routes to a state"),
                    () -> assertNotNull(decision.outcome(), "the class yields an outcome"));
        }
    }

    @Test
    @DisplayName("the close, merged and provider-refused classes route to their states")
    void terminalRoutes() {
        var port = silentPort();
        var closed = MergeRefusalRouting.route(input(MergeRefusalClass.CLOSED).build(), port);
        var merged = MergeRefusalRouting.route(input(MergeRefusalClass.MERGED).build(), port);
        var unlanded = MergeRefusalRouting.route(input(MergeRefusalClass.MERGED).mergedHeadSha(OTHER_HEAD).build(),
                port);
        var review = MergeRefusalRouting.route(input(MergeRefusalClass.REVIEW_REQUIRED).build(), port);
        var blocked = MergeRefusalRouting.route(input(MergeRefusalClass.BLOCKED).build(), port);
        var draft = MergeRefusalRouting.route(input(MergeRefusalClass.DRAFT).build(), port);
        var method = MergeRefusalRouting.route(input(MergeRefusalClass.METHOD_NOT_ALLOWED).build(), port);
        var unknown = MergeRefusalRouting.route(input(MergeRefusalClass.UNKNOWN).build(), port);

        assertAll("terminal routes",
                () -> assertEquals(MergeRefusalRouting.HAND_BACK, closed.targetState(),
                        "closed hands the plan back"),
                () -> assertEquals("pr_closed", closed.gap().orElseThrow(), "closed names pr_closed"),
                () -> assertEquals(MergeRefusalRouting.NEXT_STEP, merged.targetState(),
                        "merged with HEAD enters next-step"),
                () -> assertEquals(Outcome.PR_MERGED, merged.outcome(), "merged with HEAD is pr_merged"),
                () -> assertEquals("pr_merged", unlanded.gap().orElseThrow(),
                        "merged without HEAD names pr_merged"),
                () -> assertEquals(Outcome.PR_MERGED_UNLANDED, unlanded.outcome(),
                        "merged without HEAD is pr_merged_unlanded"),
                () -> assertEquals("provider_refused", review.gap().orElseThrow(),
                        "review_required is provider_refused"),
                () -> assertEquals("provider_refused", blocked.gap().orElseThrow(),
                        "blocked is provider_refused"),
                () -> assertEquals("provider_refused", draft.gap().orElseThrow(),
                        "draft is provider_refused"),
                () -> assertEquals("provider_refused", method.gap().orElseThrow(),
                        "method_not_allowed is provider_refused"),
                () -> assertEquals("provider_refused", unknown.gap().orElseThrow(),
                        "unknown is provider_refused"));
    }

    @Test
    @DisplayName("queue_required is dispatched again as ci.enqueue")
    void queueRequiredDispatchesEnqueue() {
        var observation = PullRequestObservation.builder().state(PullRequestObservation.State.OPEN).headSha(HEAD)
                .baseBranch("main").mergeQueueRequired(false).build();
        var required = PullRequestObservation.builder().state(PullRequestObservation.State.OPEN).headSha(HEAD)
                .baseBranch("main").mergeQueueRequired(true).build();

        assertAll("dispatch choice",
                () -> assertEquals(Dispatch.ENQUEUE,
                        MergeRefusalRouting.dispatch(observation, MergeRefusalClass.QUEUE_REQUIRED),
                        "a last queue_required refusal enqueues again"),
                () -> assertEquals(Dispatch.ENQUEUE,
                        MergeRefusalRouting.dispatch(required, null),
                        "merge_queue_required true enqueues"),
                () -> assertEquals(Dispatch.MERGE,
                        MergeRefusalRouting.dispatch(observation, null),
                        "no requirement dispatches a direct merge"),
                () -> assertEquals(Dispatch.MERGE,
                        MergeRefusalRouting.dispatch(observation, MergeRefusalClass.CHECKS_FAILED),
                        "another refusal dispatches a direct merge"));
    }

    @Test
    @DisplayName("the server-rule retry budget is charged and spent as stated")
    void budgetChargedAndSpent() {
        var port = silentPort();
        var reRegistered = RetryCounters.empty().attempt(RetryRule.MERGE_REFUSED_RE_ENTER,
                MergeRefusalRouting.STATE_ID);
        var attempts = reRegistered.attemptsOf(RetryRule.MERGE_REFUSED_RE_ENTER, MergeRefusalRouting.STATE_ID);

        var firstBehind = MergeRefusalRouting.route(input(MergeRefusalClass.BEHIND).build(), port);
        var spent = MergeRefusalRouting.route(
                input(MergeRefusalClass.BEHIND).reEnterAttempts(MergeRefusalRouting.SERVER_RULE_RETRY_BUDGET).build(),
                port);
        var firstPending = MergeRefusalRouting.route(input(MergeRefusalClass.CHECKS_PENDING).build(), port);
        var repeatAfterGreen = MergeRefusalRouting.route(input(MergeRefusalClass.CHECKS_PENDING)
                .firstChecksPendingAtHead(false).allGreenSincePending(true).reEnterAttempts(attempts).build(), port);
        var spentPending = MergeRefusalRouting.route(input(MergeRefusalClass.CHECKS_PENDING)
                .firstChecksPendingAtHead(false).allGreenSincePending(true)
                .reEnterAttempts(MergeRefusalRouting.SERVER_RULE_RETRY_BUDGET).pendingCheckNames(List.of("build"))
                .build(), port);

        assertAll("retry budget",
                () -> assertEquals(1, attempts, "the attempt step counts one retry"),
                () -> assertEquals(Outcome.RE_ENTER, firstBehind.outcome(), "behind re-enters the gate"),
                () -> assertEquals(RetryRule.MERGE_REFUSED_RE_ENTER, firstBehind.chargedRule(),
                        "behind charges merge_refused_re_enter"),
                () -> assertEquals(Outcome.RETRY_SPENT, spent.outcome(), "a spent budget is retry_spent"),
                () -> assertEquals(MergeRefusalRouting.HAND_BACK, spent.targetState(),
                        "a spent budget hands the plan back"),
                () -> assertEquals(Outcome.EVIDENCE_WAIT, firstPending.outcome(),
                        "the first checks_pending is free"),
                () -> assertFalse(firstPending.charged().isPresent(),
                        "the first checks_pending charges no budget"),
                () -> assertEquals(Outcome.RE_ENTER, repeatAfterGreen.outcome(),
                        "a repeat after all_green re-enters the gate"),
                () -> assertEquals(RetryRule.MERGE_REFUSED_RE_ENTER, repeatAfterGreen.chargedRule(),
                        "a repeat after all_green charges merge_refused_re_enter"),
                () -> assertEquals(Outcome.RETRY_SPENT, spentPending.outcome(),
                        "a repeat with a spent budget hands back"),
                () -> assertTrue(spentPending.gapDetail().contains("build"),
                        "the gap names the pending check"),
                () -> assertTrue(spentPending.gapDetail().contains("every observed check was complete"),
                        "the gap states every observed check was complete"));
    }

    @Test
    @DisplayName("a checks_failed red check with only a non-blocking finding makes it blocking")
    void nonBlockingFindingMadeBlocking() {
        FindingsWritePort port = createMock(FindingsWritePort.class);
        port.markBlocking(eq("F-1"));
        expectLastCall();
        replay(port);

        var decision = MergeRefusalRouting.route(
                input(MergeRefusalClass.CHECKS_FAILED).nonBlockingFindingId("F-1").build(), port);

        assertAll("non-blocking finding",
                () -> assertEquals(Outcome.CI_FAILED, decision.outcome(),
                        "the red check with a non-blocking finding is ci_failed"),
                () -> assertEquals(MergeRefusalRouting.REMEDIATE_BARRIER_CI, decision.targetState(),
                        "ci_failed enters the CI remediation"),
                () -> assertEquals("F-1", decision.blockingFindingId(), "the finding id is reported"));
        verify(port);
    }

    @Test
    @DisplayName("a checks_failed without a non-blocking finding re-enters the gate without a port call")
    void checksFailedWithoutFindingReenters() {
        var port = silentPort();

        var decision = MergeRefusalRouting.route(input(MergeRefusalClass.CHECKS_FAILED).build(), port);

        assertAll("checks_failed re-entry",
                () -> assertEquals(Outcome.RE_ENTER, decision.outcome(),
                        "a plain checks_failed re-enters the gate"),
                () -> assertEquals(MergeRefusalRouting.MERGE_GATE, decision.targetState(),
                        "the re-entry targets the merge gate"));
    }

    @Test
    @DisplayName("a moved head charges merge_head_moved and a returned plan ends returned")
    void headMovedAndReturned() {
        var moved = MergeRefusalRouting.headMoved(0);
        var spent = MergeRefusalRouting.headMoved(MergeRefusalRouting.SERVER_RULE_RETRY_BUDGET);
        var returned = MergeRefusalRouting.returned();

        assertAll("head moved and returned",
                () -> assertEquals(RetryRule.MERGE_HEAD_MOVED, moved.chargedRule(),
                        "a moved head charges merge_head_moved"),
                () -> assertEquals(MergeRefusalRouting.MERGE_GATE, moved.targetState(),
                        "a moved head re-enters the gate"),
                () -> assertEquals(Outcome.RETRY_SPENT, spent.outcome(),
                        "a spent head-moved budget is retry_spent"),
                () -> assertEquals("exhausted", spent.gap().orElseThrow(),
                        "the spent budget gap cause is exhausted"),
                () -> assertEquals(Outcome.RETURNED, returned.outcome(), "the returned end is returned"),
                () -> assertEquals("returned", returned.targetState(), "the returned end targets returned"));
    }
}
