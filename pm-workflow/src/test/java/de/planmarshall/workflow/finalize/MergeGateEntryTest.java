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

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.MergeGateEntry.FindingTransmission;
import de.planmarshall.workflow.finalize.MergeGateEntry.Outcome;
import de.planmarshall.workflow.finalize.MergeGateEntry.SanityOutcome;
import de.planmarshall.workflow.finalize.PhaseExitCompleteness.CurrencyContext;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;

/**
 * The gate entry, the adoption of a pull request and the merged case of {@code finalize.open-pr}: the routes of each
 * observation, the transmission re-attempt through its port, the shared Phase-Exit Completeness evaluator, the
 * closed gate-entry outcomes, the retargeted base with its decision-log record and {@code main_sha}, and the
 * unchanged-base control.
 */
@EnableGeneratorController
@DisplayName("MergeGateEntry")
class MergeGateEntryTest {

    private static final String HEAD = "a".repeat(40);
    private static final String OTHER = "b".repeat(40);
    private static final String BASE_HEAD = "c".repeat(40);
    private static final String PLAN = "plan-" + Generators.letterStrings(3, 6).next();

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static PullRequestObservation observation(PullRequestObservation.State state, String base) {
        return PullRequestObservation.builder().state(state).headSha(HEAD).baseBranch(base)
                .mergeQueueRequired(false).mergedHeadSha(state == PullRequestObservation.State.MERGED ? HEAD : null)
                .build();
    }

    private static StepRecord done() {
        return PhaseExitCompleteness.completeFiring(
                PhaseExitCompleteness.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of()),
                Firing.Outcome.DONE, null);
    }

    private static CurrencyContext context() {
        return CurrencyContext.builder().currentHeadSha(HEAD).rebaseReplayedCommits(false)
                .changedRepoRelativePathsByHead(Map.of(HEAD, Set.of()))
                .realizedFootprint(RealizedFootprint.unresolvable())
                .evaluator(new VerdictCurrencyEvaluator(path -> false)).build();
    }

    private static MergeGateEntry.Input.InputBuilder input(PullRequestObservation observation) {
        var step = FinalizeFixtures.step("default:push", 11).build();
        return MergeGateEntry.Input.builder().planId(PLAN).planBaseBranch("main").headSha(HEAD)
                .observation(observation).findings(List.of()).hasPushRemote(true).terminusReviewOwed(false)
                .targetOrder(70).steps(List.of(step)).records(Map.of(step.name(), done()))
                .currencyContext(context()).observedBaseMainSha(BASE_HEAD);
    }

    private static TransmissionRetryPort silentRetry() {
        TransmissionRetryPort port = createMock(TransmissionRetryPort.class);
        replay(port);
        return port;
    }

    private static DecisionLogPort silentLog() {
        DecisionLogPort port = createMock(DecisionLogPort.class);
        replay(port);
        return port;
    }

    @Test
    @DisplayName("each pull-request observation routes to its gate-entry outcome")
    void observationRoutes() {
        var retry = silentRetry();
        var log = silentLog();
        var closed = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.CLOSED, "main")).build(),
                retry, log);
        var merged = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.MERGED, "main")).build(),
                retry, log);
        var unlanded = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.MERGED, "main"))
                .observation(PullRequestObservation.builder().state(PullRequestObservation.State.MERGED).headSha(HEAD)
                        .baseBranch("main").mergedHeadSha(OTHER).build()).build(), retry, log);
        var unavailable = MergeGateEntry.evaluate(
                input(observation(PullRequestObservation.State.UNAVAILABLE, "main")).build(), retry, log);
        var open = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.OPEN, "main")).build(),
                retry, log);

        assertAll("observation routes",
                () -> assertEquals(Outcome.PR_CLOSED, closed.outcome(), "closed routes to pr_closed"),
                () -> assertEquals("pr_closed", closed.gapCause(), "closed names pr_closed"),
                () -> assertEquals(Outcome.PR_MERGED, merged.outcome(), "merged with HEAD is pr_merged"),
                () -> assertEquals(MergeGateEntry.NEXT_STEP, merged.targetState(), "pr_merged enters next-step"),
                () -> assertEquals(Outcome.PR_MERGED_UNLANDED, unlanded.outcome(),
                        "merged without HEAD is pr_merged_unlanded"),
                () -> assertEquals("pr_merged", unlanded.gapCause(), "unlanded names pr_merged"),
                () -> assertEquals(Outcome.SANITY_REQUIRED, unavailable.outcome(),
                        "an unavailable observation decides neither and proceeds"),
                () -> assertEquals(Outcome.SANITY_REQUIRED, open.outcome(),
                        "an open pull request proceeds to the sanity check"));
    }

    @Test
    @DisplayName("every retryable finding is re-attempted and a sent finding is not")
    void transmissionRetry() {
        TransmissionRetryPort retry = createMock(TransmissionRetryPort.class);
        retry.retry(eq("F-1"), eq(TransmitOutcome.NOT_SENT));
        expectLastCall();
        retry.retry(eq("F-2"), eq(TransmitOutcome.PARTIAL));
        expectLastCall();
        retry.retry(eq("F-3"), eq(TransmitOutcome.SENT_UNRESOLVED));
        expectLastCall();
        replay(retry);

        var decision = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.OPEN, "main"))
                .findings(List.of(new FindingTransmission("F-1", TransmitOutcome.NOT_SENT),
                        new FindingTransmission("F-2", TransmitOutcome.PARTIAL),
                        new FindingTransmission("F-3", TransmitOutcome.SENT_UNRESOLVED),
                        new FindingTransmission("F-4", TransmitOutcome.SENT)))
                .build(), retry, silentLog());

        assertAll("transmission re-attempt",
                () -> assertEquals(List.of("F-1", "F-2", "F-3"), decision.retransmittedFindings(),
                        "the three retryable findings are re-attempted"),
                () -> assertFalse(decision.retransmittedFindings().contains("F-4"),
                        "a sent finding is not re-attempted"));
        verify(retry);
    }

    @Test
    @DisplayName("Phase-Exit Completeness through the shared evaluator reports missing steps")
    void incompleteThroughSharedEvaluator() {
        var missing = FinalizeFixtures.step("default:pre-push-quality-gate", 10).build();

        var decision = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.OPEN, "main"))
                .steps(List.of(missing)).records(Map.of()).build(), silentRetry(), silentLog());

        assertAll("incomplete gate entry",
                () -> assertEquals(Outcome.INCOMPLETE, decision.outcome(), "a missing step is incomplete"),
                () -> assertEquals(missing.name(), decision.missingSteps().getFirst(),
                        "the missing step is named"),
                () -> assertEquals(MergeGateEntry.NEXT_STEP, decision.targetState(),
                        "incomplete enters next-step"));
    }

    @Test
    @DisplayName("local_only, terminus_review_owed and each sanity re-check outcome route as stated")
    void closedOutcomeList() {
        var observation = observation(PullRequestObservation.State.OPEN, "main");
        var localOnly = MergeGateEntry.evaluate(input(observation).hasPushRemote(false).build(), silentRetry(),
                silentLog());
        var terminus = MergeGateEntry.evaluate(input(observation).terminusReviewOwed(true).build(), silentRetry(),
                silentLog());
        var passed = MergeGateEntry.evaluate(input(observation).sanityOutcome(SanityOutcome.PASSED).build(),
                silentRetry(), silentLog());
        var committed = MergeGateEntry.evaluate(input(observation)
                .sanityOutcome(SanityOutcome.PASSED_COMMITTED).build(), silentRetry(), silentLog());
        var steppedOut = MergeGateEntry.evaluate(input(observation).sanityOutcome(SanityOutcome.STEPPED_OUT).build(),
                silentRetry(), silentLog());

        assertAll("closed gate-entry outcomes",
                () -> assertEquals(Outcome.LOCAL_ONLY, localOnly.outcome(), "no push remote is local_only"),
                () -> assertEquals("local_only", localOnly.gapCause(), "local_only names its gap cause"),
                () -> assertEquals(MergeGateEntry.HAND_BACK, localOnly.targetState(),
                        "local_only enters the local hand-back"),
                () -> assertEquals(Outcome.TERMINUS_REVIEW_OWED, terminus.outcome(),
                        "the waiver consumption is terminus_review_owed"),
                () -> assertEquals(MergeGateEntry.SELF_REVIEW, terminus.targetState(),
                        "terminus_review_owed runs the review chain terminus"),
                () -> assertEquals(Outcome.SANITY_PASSED, passed.outcome(), "passed routes to the lease"),
                () -> assertEquals(MergeGateEntry.MERGE_LEASE, passed.targetState(),
                        "sanity passed requests the lease"),
                () -> assertEquals(Outcome.SANITY_PASSED_COMMITTED, committed.outcome(),
                        "passed_committed routes to next-step"),
                () -> assertEquals(MergeGateEntry.NEXT_STEP, committed.targetState(),
                        "passed_committed re-enters next-step"),
                () -> assertEquals(Outcome.SANITY_STEPPED_OUT, steppedOut.outcome(),
                        "stepped_out hands back"),
                () -> assertEquals(MergeGateEntry.HAND_BACK, steppedOut.targetState(),
                        "stepped_out enters hand-back"));
    }

    @Test
    @DisplayName("a retargeted pull request gives the plan the observed base and a stamped main_sha")
    void adoptRetargetedPullRequest() {
        DecisionLogPort log = createMock(DecisionLogPort.class);
        log.appendBaseRetarget(eq(new DecisionLogPort.BaseRetarget(PLAN, "main", "release", BASE_HEAD)));
        expectLastCall();
        replay(log);

        var adoption = MergeGateEntry.adopt(PLAN, "main",
                PullRequestObservation.builder().state(PullRequestObservation.State.OPEN).headSha(HEAD)
                        .baseBranch("release").mergeQueueRequired(false).build(),
                BASE_HEAD, log);

        assertAll("retargeted adoption",
                () -> assertTrue(adoption.retargeted(), "the adoption reports the retarget"),
                () -> assertEquals("main", adoption.oldBaseBranch(), "the old base is kept"),
                () -> assertEquals("release", adoption.baseBranch(), "the observed base becomes the plan base"),
                () -> assertEquals(BASE_HEAD, adoption.mainSha(), "main_sha is stamped from the observed base"),
                () -> assertEquals(HEAD, adoption.headSha(), "the head is the pull request's head"));
        verify(log);
    }

    @Test
    @DisplayName("an unchanged base leaves the overrides as the start wrote them and writes no record")
    void adoptUnchangedBaseControl() {
        var log = silentLog();

        var adoption = MergeGateEntry.adopt(PLAN, "main", observation(PullRequestObservation.State.OPEN, "main"),
                BASE_HEAD, log);

        assertAll("unchanged base",
                () -> assertFalse(adoption.retargeted(), "an unchanged base is not retargeted"),
                () -> assertEquals("main", adoption.baseBranch(), "the plan keeps its base"));
        verify(log);
    }

    @Test
    @DisplayName("the gate entry follows a retargeted base and writes its decision-log record through the port")
    void gateEntryRetargetsThroughPort() {
        DecisionLogPort log = createMock(DecisionLogPort.class);
        log.appendBaseRetarget(eq(new DecisionLogPort.BaseRetarget(PLAN, "main", "release", BASE_HEAD)));
        expectLastCall();
        replay(log);

        var decision = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.OPEN, "release"))
                .build(), silentRetry(), log);

        assertAll("gate-entry retarget",
                () -> assertNotNull(decision.retarget(), "the decision carries the retarget"),
                () -> assertEquals("release", decision.retarget().newBaseBranch(),
                        "the observed base becomes the plan base"),
                () -> assertEquals(BASE_HEAD, decision.retarget().mainSha(), "main_sha is re-stamped"));
        verify(log);
    }

    @Test
    @DisplayName("open-pr observing a merged pull request routes to the merge gate")
    void openPrMergedRoutesToGate() {
        assertAll("open-pr route",
                () -> assertEquals(MergeGateEntry.STATE_ID, MergeGateEntry.openPrRoute(
                                observation(PullRequestObservation.State.MERGED, "main")),
                        "a merged pull request enters the merge gate"),
                () -> assertEquals(MergeGateEntry.NEXT_STEP, MergeGateEntry.openPrRoute(
                                observation(PullRequestObservation.State.OPEN, "main")),
                        "an open pull request continues to next-step"));
    }
}
