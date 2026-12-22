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

import static org.easymock.EasyMock.capture;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;


import org.easymock.Capture;
import org.easymock.CaptureType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.PlanOverrides;
import de.planmarshall.core.store.PlanOverridesCodec;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.MergeGateEntry.FindingTransmission;
import de.planmarshall.workflow.finalize.MergeGateEntry.Outcome;
import de.planmarshall.workflow.finalize.MergeGateEntry.SanityOutcome;
import de.planmarshall.workflow.finalize.PhaseExitCompleteness.CurrencyContext;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;

/**
 * The gate entry, the adoption of a pull request and the merged case of {@code finalize.open-pr}: the routes of each
 * observation, the transmission re-attempt through its port, the shared Phase-Exit Completeness evaluator, the
 * closed gate-entry outcomes, the retargeted base written with {@code main_sha} and its decision-log record through
 * the adoption port, and the unchanged-base control over the overrides document.
 */
@EnableGeneratorController
@DisplayName("MergeGateEntry")
class MergeGateEntryTest {

    private static final String HEAD = "a".repeat(40);
    private static final String OTHER = "b".repeat(40);
    private static final String BASE_HEAD = "c".repeat(40);
    private static final String PLAN = "plan-" + Generators.letterStrings(3, 6).next();
    private static final String PLAN_BASE = "base-" + Generators.letterStrings(3, 6).next();
    private static final String OBSERVED_BASE = "observed-" + Generators.letterStrings(3, 6).next();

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
        return MergeGateEntry.Input.builder().planId(PLAN).planBaseBranch(PLAN_BASE).headSha(HEAD)
                .observation(observation).findings(List.of()).hasPushRemote(true).terminusReviewOwed(false)
                .targetOrder(70).steps(List.of(step)).records(Map.of(step.name(), done()))
                .currencyContext(context()).observedBaseMainSha(BASE_HEAD);
    }

    private static TransmissionRetryPort silentRetry() {
        TransmissionRetryPort port = createMock(TransmissionRetryPort.class);
        replay(port);
        return port;
    }

    private static AdoptionWritePort silentAdoption() {
        AdoptionWritePort port = createMock(AdoptionWritePort.class);
        replay(port);
        return port;
    }

    /**
     * The overrides document as the start wrote it, with the plan's base branch: the wire form of
     * {@code overrides.json}.
     */
    private static void writeOverrides(Path file, String baseBranch) throws IOException {
        var start = PlanOverrides.absent();
        Files.write(file, PlanOverridesCodec.write(PlanOverrides.builder().revision(1).roles(start.roles())
                .axes(start.axes()).baseBranch(baseBranch).integrations(start.integrations())
                .providers(start.providers()).updatedAt(instant())
                .updatedBy(new PlanOverrides.UpdatedBy(PlanOverrides.Channel.CLI, null)).build()));
    }

    private static String baseBranchOf(Path file) throws IOException {
        return PlanOverridesCodec.read(file, Files.readAllBytes(file)).baseBranch();
    }

    /**
     * An adoption port that runs the transaction an adapter runs, against the overrides document of the test: it
     * writes the observed base as {@code base_branch}, records the stamped {@code main_sha} and runs the decision-log
     * append.
     */
    private static AdoptionWritePort writingAdoption(Path overrides, AtomicReference<String> mainSha, int adoptions) {
        AdoptionWritePort port = createMock(AdoptionWritePort.class);
        var retarget = Capture.<DecisionLogPort.BaseRetarget>newInstance(CaptureType.ALL);
        var append = Capture.<Runnable>newInstance(CaptureType.ALL);
        port.adopt(capture(retarget), capture(append));
        expectLastCall().andAnswer(() -> {
            writeOverrides(overrides, retarget.getValues().getLast().newBaseBranch());
            mainSha.set(retarget.getValues().getLast().mainSha());
            append.getValues().getLast().run();
            return null;
        }).times(adoptions);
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
        var closed = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.CLOSED, PLAN_BASE)).build(),
                retry, silentAdoption(), log);
        var merged = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.MERGED, PLAN_BASE)).build(),
                retry, silentAdoption(), log);
        var unlanded = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.MERGED, PLAN_BASE))
                .observation(PullRequestObservation.builder().state(PullRequestObservation.State.MERGED).headSha(HEAD)
                        .baseBranch(PLAN_BASE).mergedHeadSha(OTHER).build()).build(), retry, silentAdoption(), log);
        var unavailable = MergeGateEntry.evaluate(
                input(observation(PullRequestObservation.State.UNAVAILABLE, PLAN_BASE)).build(), retry,
                silentAdoption(), log);
        var open = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.OPEN, PLAN_BASE)).build(),
                retry, silentAdoption(), log);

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

        var decision = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.OPEN, PLAN_BASE))
                .findings(List.of(new FindingTransmission("F-1", TransmitOutcome.NOT_SENT),
                        new FindingTransmission("F-2", TransmitOutcome.PARTIAL),
                        new FindingTransmission("F-3", TransmitOutcome.SENT_UNRESOLVED),
                        new FindingTransmission("F-4", TransmitOutcome.SENT)))
                .build(), retry, silentAdoption(), silentLog());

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

        var decision = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.OPEN, PLAN_BASE))
                .steps(List.of(missing)).records(Map.of()).build(), silentRetry(), silentAdoption(), silentLog());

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
        var observation = observation(PullRequestObservation.State.OPEN, PLAN_BASE);
        var localOnly = MergeGateEntry.evaluate(input(observation).hasPushRemote(false).build(), silentRetry(),
                silentAdoption(), silentLog());
        var terminus = MergeGateEntry.evaluate(input(observation).terminusReviewOwed(true).build(), silentRetry(),
                silentAdoption(), silentLog());
        var passed = MergeGateEntry.evaluate(input(observation).sanityOutcome(SanityOutcome.PASSED).build(),
                silentRetry(), silentAdoption(), silentLog());
        var committed = MergeGateEntry.evaluate(input(observation)
                .sanityOutcome(SanityOutcome.PASSED_COMMITTED).build(), silentRetry(), silentAdoption(), silentLog());
        var steppedOut = MergeGateEntry.evaluate(input(observation).sanityOutcome(SanityOutcome.STEPPED_OUT).build(),
                silentRetry(), silentAdoption(), silentLog());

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
    @DisplayName("a retargeted pull request is adopted by writing the observed base and main_sha through the port")
    void adoptRetargetedPullRequest(@TempDir Path directory) throws Exception {
        var overrides = directory.resolve("overrides.json");
        writeOverrides(overrides, PLAN_BASE);
        var mainSha = new AtomicReference<String>();
        var adoptionWrite = writingAdoption(overrides, mainSha, 1);
        DecisionLogPort log = createMock(DecisionLogPort.class);
        log.appendBaseRetarget(eq(new DecisionLogPort.BaseRetarget(PLAN, PLAN_BASE, OBSERVED_BASE, BASE_HEAD)));
        expectLastCall().once();
        replay(log);

        var adoption = MergeGateEntry.adopt(PLAN, baseBranchOf(overrides),
                PullRequestObservation.builder().state(PullRequestObservation.State.OPEN).headSha(HEAD)
                        .baseBranch(OBSERVED_BASE).mergeQueueRequired(false).build(),
                BASE_HEAD, adoptionWrite, log);

        assertAll("retargeted adoption",
                () -> assertEquals(OBSERVED_BASE, baseBranchOf(overrides),
                        "the overrides carry the observed base as base_branch"),
                () -> assertEquals(BASE_HEAD, mainSha.get(), "main_sha is re-stamped from the observed base"),
                () -> assertTrue(adoption.retargeted(), "the adoption reports the retarget"),
                () -> assertEquals(PLAN_BASE, adoption.oldBaseBranch(), "the old base is kept"),
                () -> assertEquals(OBSERVED_BASE, adoption.baseBranch(), "the observed base becomes the plan base"),
                () -> assertEquals(BASE_HEAD, adoption.mainSha(), "the adoption names the stamped main_sha"),
                () -> assertEquals(HEAD, adoption.headSha(), "the head is the pull request's head"));
        verify(adoptionWrite, log);
    }

    @Test
    @DisplayName("an unchanged base leaves overrides.json byte-identical and calls neither port")
    void adoptUnchangedBaseControl(@TempDir Path directory) throws Exception {
        var overrides = directory.resolve("overrides.json");
        writeOverrides(overrides, PLAN_BASE);
        var before = Files.readAllBytes(overrides);
        var adoptionWrite = silentAdoption();
        var log = silentLog();

        var adoption = MergeGateEntry.adopt(PLAN, baseBranchOf(overrides),
                observation(PullRequestObservation.State.OPEN, PLAN_BASE), BASE_HEAD, adoptionWrite, log);
        var decision = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.OPEN, PLAN_BASE))
                .planBaseBranch(baseBranchOf(overrides)).build(), silentRetry(), adoptionWrite, log);

        assertAll("unchanged base",
                () -> assertArrayEquals(before, Files.readAllBytes(overrides),
                        "the overrides are byte-identical after the adoption"),
                () -> assertFalse(adoption.retargeted(), "an unchanged base is not retargeted"),
                () -> assertEquals(PLAN_BASE, adoption.baseBranch(), "the plan keeps its base"),
                () -> assertNull(adoption.mainSha(), "an unchanged base stamps no main_sha"),
                () -> assertNull(decision.retarget(), "the gate entry follows no retarget"));
        verify(adoptionWrite, log);
    }

    @Test
    @DisplayName("the gate entry follows a retargeted base through the adoption port and logs it once")
    void gateEntryRetargetsThroughPort(@TempDir Path directory) throws Exception {
        var overrides = directory.resolve("overrides.json");
        writeOverrides(overrides, PLAN_BASE);
        var mainSha = new AtomicReference<String>();
        var adoptionWrite = writingAdoption(overrides, mainSha, 1);
        DecisionLogPort log = createMock(DecisionLogPort.class);
        log.appendBaseRetarget(eq(new DecisionLogPort.BaseRetarget(PLAN, PLAN_BASE, OBSERVED_BASE, BASE_HEAD)));
        expectLastCall().once();
        replay(log);
        var observed = observation(PullRequestObservation.State.OPEN, OBSERVED_BASE);

        var decision = MergeGateEntry.evaluate(input(observed).planBaseBranch(baseBranchOf(overrides)).build(),
                silentRetry(), adoptionWrite, log);
        var reEntry = MergeGateEntry.evaluate(input(observed).planBaseBranch(baseBranchOf(overrides)).build(),
                silentRetry(), adoptionWrite, log);

        assertAll("gate-entry retarget",
                () -> assertEquals(OBSERVED_BASE, baseBranchOf(overrides),
                        "the overrides carry the observed base as base_branch"),
                () -> assertEquals(BASE_HEAD, mainSha.get(), "main_sha is re-stamped from the observed base"),
                () -> assertNotNull(decision.retarget(), "the decision carries the retarget"),
                () -> assertEquals(OBSERVED_BASE, decision.retarget().newBaseBranch(),
                        "the observed base becomes the plan base"),
                () -> assertEquals(BASE_HEAD, decision.retarget().mainSha(), "the retarget names main_sha"),
                () -> assertNull(reEntry.retarget(), "a re-entry finds the base already written"));
        verify(adoptionWrite, log);
    }

    @Test
    @DisplayName("a retargeted base whose head was not read is refused before any port is called")
    void retargetWithoutBaseHeadIsRefused() {
        var retargeted = observation(PullRequestObservation.State.OPEN, OBSERVED_BASE);
        var retry = silentRetry();
        var adoption = silentAdoption();
        var log = silentLog();
        var withoutBaseHead = input(retargeted).observedBaseMainSha(null).build();
        var unchanged = observation(PullRequestObservation.State.OPEN, PLAN_BASE);

        assertAll("a retarget without its base head",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> MergeGateEntry.adopt(PLAN, PLAN_BASE, retargeted, null, adoption, log),
                        "the adoption refuses an unread base head"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> MergeGateEntry.evaluate(withoutBaseHead, retry, adoption, log),
                        "the gate entry refuses an unread base head"),
                () -> assertFalse(MergeGateEntry.adopt(PLAN, PLAN_BASE, unchanged, null, adoption, log).retargeted(),
                        "an unchanged base needs no base head"));
        verify(retry, adoption, log);
    }

    @Test
    @DisplayName("each hand-back of the gate entry names its own gap cause, never provider_refused")
    void handBackCausesPerFixture() {
        var open = observation(PullRequestObservation.State.OPEN, PLAN_BASE);
        var closed = MergeGateEntry.evaluate(input(observation(PullRequestObservation.State.CLOSED, PLAN_BASE))
                .build(), silentRetry(), silentAdoption(), silentLog());
        var localOnly = MergeGateEntry.evaluate(input(open).hasPushRemote(false).build(), silentRetry(),
                silentAdoption(), silentLog());
        var steppedOut = MergeGateEntry.evaluate(input(open).sanityOutcome(SanityOutcome.STEPPED_OUT).build(),
                silentRetry(), silentAdoption(), silentLog());

        // The gap causes are the contract of Phase Workflows, Merge Path item 1.
        assertAll("the gap cause of each hand-back",
                () -> assertEquals("pr_closed", closed.gapCause(), "a closed pull request is pr_closed"),
                () -> assertEquals("local_only", localOnly.gapCause(), "no push remote is local_only"),
                () -> assertEquals("stepped_out", steppedOut.gapCause(), "a stepped-out sanity is stepped_out"),
                () -> assertEquals(MergeGateEntry.HAND_BACK, closed.targetState(),
                        "the closed fixture hands the plan back"),
                () -> assertEquals(MergeGateEntry.HAND_BACK, localOnly.targetState(),
                        "the local-only fixture hands the plan back"),
                () -> assertEquals(MergeGateEntry.HAND_BACK, steppedOut.targetState(),
                        "the stepped-out fixture hands the plan back"));
    }

    @Test
    @DisplayName("open-pr observing a merged pull request routes to the merge gate")
    void openPrMergedRoutesToGate() {
        assertAll("open-pr route",
                () -> assertEquals(MergeGateEntry.STATE_ID, MergeGateEntry.openPrRoute(
                                observation(PullRequestObservation.State.MERGED, PLAN_BASE)),
                        "a merged pull request enters the merge gate"),
                () -> assertEquals(MergeGateEntry.NEXT_STEP, MergeGateEntry.openPrRoute(
                                observation(PullRequestObservation.State.OPEN, PLAN_BASE)),
                        "an open pull request continues to next-step"));
    }
}
