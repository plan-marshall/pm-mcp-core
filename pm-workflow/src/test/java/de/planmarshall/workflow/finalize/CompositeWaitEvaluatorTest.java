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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.analysis.AnalysisStatus;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.BotObservation;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.BotState;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.BotStatus;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.CiStatus;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.CompositeOutcome;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.Constituent;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.Input;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.Interruption;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.RateLimitClass;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.RefusalMode;
import de.planmarshall.workflow.finalize.CompositeWaitEvaluator.RemediationClass;

/**
 * The composite wait's short-circuit matrix and the closed per-bot state table (Hypermedia Format § Per-Bot State to
 * {@code bot_status} Mapping, § Deterministic Evaluation &amp; Immediate Short-Circuit Matrix): every row, the interrupted
 * constituent, the spent restart budget, the closed table's enumeration and the totality of the cross product.
 */
@EnableGeneratorController
@DisplayName("Composite wait evaluator")
class CompositeWaitEvaluatorTest {

    private static Input input(CiStatus ci, AnalysisStatus analysis, BotStatus bot) {
        return Input.builder().ciStatus(ci).analysisStatus(analysis).botStatus(bot).build();
    }

    @Nested
    @DisplayName("the short-circuit matrix rows")
    class MatrixRows {

        @Test
        @DisplayName("an interrupted constituent settles watch_interrupted and restarts the watch")
        void interruptedConstituent() {
            var input = Input.builder().ciStatus(CiStatus.PASSED).analysisStatus(AnalysisStatus.PASSED)
                    .botStatus(BotStatus.COMPLETED).interruption(new Interruption(Constituent.ANALYSIS, "killed"))
                    .build();

            var decision = CompositeWaitEvaluator.evaluate(input);

            assertAll("Interrupted constituent",
                    () -> assertEquals(CompositeOutcome.WATCH_INTERRUPTED, decision.outcome(),
                            "an interrupted constituent settles watch_interrupted"),
                    () -> assertEquals(CompositeWaitEvaluator.RESTART_WATCH, decision.targetState(),
                            "the wait restarts within its budget"),
                    () -> assertFalse(decision.keepWaiting(), "an interrupted wait does not keep waiting"),
                    () -> assertEquals(Set.of(Constituent.CI, Constituent.ANALYSIS, Constituent.REVIEW_BOTS),
                            decision.cancelled(), "every other constituent is cancelled"),
                    () -> assertEquals(new Interruption(Constituent.ANALYSIS, "killed"),
                            decision.interruption(), "the decision carries constituent and fate"),
                    () -> assertFalse(decision.restartBudgetSpent(), "the first restart has budget left"));
        }

        @Test
        @DisplayName("a deliberate cancel settles cancelled")
        void cancelledComposite() {
            var input = Input.builder().ciStatus(CiStatus.RUNNING).analysisStatus(AnalysisStatus.RUNNING)
                    .botStatus(BotStatus.PENDING).cancelled(true).build();

            var decision = CompositeWaitEvaluator.evaluate(input);

            assertAll("Cancelled composite",
                    () -> assertEquals(CompositeOutcome.CANCELLED, decision.outcome(),
                            "a deliberate cancel settles cancelled"),
                    () -> assertEquals(CompositeWaitEvaluator.RESTART_WATCH, decision.targetState(),
                            "the declared cancel route is restart-watch"),
                    () -> assertEquals(3, decision.cancelled().size(), "all three constituents are cancelled"));
        }

        @Test
        @DisplayName("a failed CI settles ci_failed with the failed class and cancels the other waits")
        void ciFailed() {
            var decision = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.FAILED, AnalysisStatus.GATE_FAILED, BotStatus.COMPLETED));

            assertAll("CI failed",
                    () -> assertEquals(CompositeOutcome.CI_FAILED, decision.outcome(), "a failed CI settles ci_failed"),
                    () -> assertEquals(CompositeWaitEvaluator.REMEDIATE_CI, decision.targetState(),
                            "CI failure routes to ci remediation"),
                    () -> assertEquals("failed", decision.failureClass(), "the failure class is failed"),
                    () -> assertEquals(Set.of(Constituent.ANALYSIS, Constituent.REVIEW_BOTS), decision.cancelled(),
                            "analysis and the review-bot wait are cancelled"));
        }

        @Test
        @DisplayName("an untriggered CI names not_triggered or no_checks and a cancelled CI names cancelled")
        void ciNotTriggeredAndCancelled() {
            var notTriggered = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.NOT_TRIGGERED, AnalysisStatus.PASSED, BotStatus.COMPLETED));
            var noChecks = CompositeWaitEvaluator.evaluate(Input.builder().ciStatus(CiStatus.NOT_TRIGGERED)
                    .analysisStatus(AnalysisStatus.PASSED).botStatus(BotStatus.COMPLETED).noChecks(true).build());
            var cancelled = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.CANCELLED, AnalysisStatus.PASSED, BotStatus.COMPLETED));

            assertAll("CI failure classes",
                    () -> assertEquals(CompositeOutcome.CI_FAILED, notTriggered.outcome(),
                            "an untriggered CI is a CI failure"),
                    () -> assertEquals("not_triggered", notTriggered.failureClass(),
                            "the untriggered class is not_triggered"),
                    () -> assertEquals("no_checks", noChecks.failureClass(),
                            "a provider without checks names no_checks"),
                    () -> assertEquals("cancelled", cancelled.failureClass(),
                            "an externally cancelled CI names cancelled"));
        }

        @Test
        @DisplayName("a green CI with analysis running keeps waiting regardless of the bot")
        void ciPassedAnalysisRunningKeepsWaiting() {
            var decision = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.RUNNING, BotStatus.REFUSED_AWAITABLE));

            assertAll("Analysis running",
                    () -> assertTrue(decision.keepWaiting(), "the wait keeps waiting"),
                    () -> assertNull(decision.outcome(), "keep-waiting names no outcome"),
                    () -> assertEquals(CompositeWaitEvaluator.CONCURRENT_WAIT, decision.targetState(),
                            "the wait stays in finalize.concurrent-wait"));
        }

        @ParameterizedTest
        @EnumSource(value = AnalysisStatus.class, names = {"GATE_FAILED", "UNDECIDABLE", "FINDINGS"})
        @DisplayName("a failed analysis settles analysis_failed and cancels the review-bot wait")
        void analysisFailed(AnalysisStatus analysis) {
            var decision = CompositeWaitEvaluator.evaluate(input(CiStatus.PASSED, analysis, BotStatus.COMPLETED));

            assertAll("Analysis failed",
                    () -> assertEquals(CompositeOutcome.ANALYSIS_FAILED, decision.outcome(),
                            "the analysis failure settles analysis_failed"),
                    () -> assertEquals(CompositeWaitEvaluator.REMEDIATE_ANALYSIS, decision.targetState(),
                            "analysis failure routes to analysis remediation"),
                    () -> assertEquals(Set.of(Constituent.REVIEW_BOTS), decision.cancelled(),
                            "the review-bot wait is cancelled"));
        }

        @Test
        @DisplayName("all green settles all_green for completed zero findings or not_configured")
        void allGreen() {
            var completed = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.PASSED, BotStatus.COMPLETED));
            var notRun = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.NOT_RUN, BotStatus.NOT_CONFIGURED));

            assertAll("All green",
                    () -> assertEquals(CompositeOutcome.ALL_GREEN, completed.outcome(), "a clean wait is all_green"),
                    () -> assertEquals(CompositeWaitEvaluator.MERGE_GATE, completed.targetState(),
                            "all_green advances to the merge gate"),
                    () -> assertEquals(CompositeOutcome.ALL_GREEN, notRun.outcome(),
                            "not_configured with no analysis is all_green"));
        }

        @Test
        @DisplayName("open findings settle findings_open, also when no bot is required")
        void findingsOpen() {
            var input = Input.builder().ciStatus(CiStatus.PASSED).analysisStatus(AnalysisStatus.PASSED)
                    .botStatus(BotStatus.COMPLETED).openFindings(2).build();
            var optionalBot = CompositeWaitEvaluator.evaluate(Input.builder().ciStatus(CiStatus.PASSED)
                    .analysisStatus(AnalysisStatus.PASSED).botStatus(BotStatus.NOT_CONFIGURED).openFindings(1).build());

            var decision = CompositeWaitEvaluator.evaluate(input);

            assertAll("Findings open",
                    () -> assertEquals(CompositeOutcome.FINDINGS_OPEN, decision.outcome(),
                            "open findings settle findings_open"),
                    () -> assertEquals(CompositeWaitEvaluator.REMEDIATE_REVIEW, decision.targetState(),
                            "findings route to review remediation"),
                    () -> assertEquals(CompositeOutcome.FINDINGS_OPEN, optionalBot.outcome(),
                            "a finding of an optional bot is open too"),
                    () -> assertEquals(CompositeWaitEvaluator.REMEDIATE_REVIEW, optionalBot.targetState(),
                            "it routes to review remediation as well"));
        }

        @Test
        @DisplayName("the bot statuses after green CI and analysis each route to their row")
        void botStatusRows() {
            var awaitable = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.PASSED, BotStatus.REFUSED_AWAITABLE));
            var structural = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.PASSED, BotStatus.REFUSED_STRUCTURAL));
            var hard = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.PASSED, BotStatus.REFUSED_HARD));
            var unproven = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.PASSED, BotStatus.UNPROVEN));
            var unestablished = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.PASSED, BotStatus.UNESTABLISHED));
            var noUnreviewed = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.PASSED, BotStatus.NO_UNREVIEWED_COMMIT));
            var pending = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.PASSED, BotStatus.PENDING));
            var running = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.PASSED, AnalysisStatus.PASSED, BotStatus.RUNNING));

            assertAll("Bot status rows",
                    () -> assertEquals(CompositeOutcome.BOT_REFUSED_AWAITABLE, awaitable.outcome(),
                            "an awaitable refusal routes to the window wait"),
                    () -> assertEquals(CompositeWaitEvaluator.REVIEW_WINDOW_WAIT, awaitable.targetState(),
                            "the awaitable refusal waits for its window"),
                    () -> assertEquals(CompositeOutcome.BOT_REFUSED_STRUCTURAL, structural.outcome(),
                            "a structural refusal is structural"),
                    () -> assertEquals(CompositeWaitEvaluator.REMEDIATE_REVIEW, structural.targetState(),
                            "a structural refusal is filed as a finding"),
                    () -> assertEquals(CompositeOutcome.REVIEW_EVIDENCE_MISSING, hard.outcome(),
                            "a hard refusal is missing evidence"),
                    () -> assertEquals(CompositeOutcome.REVIEW_EVIDENCE_MISSING, unproven.outcome(),
                            "unproven is missing evidence"),
                    () -> assertEquals(CompositeOutcome.REVIEW_EVIDENCE_MISSING, unestablished.outcome(),
                            "an unestablished roster is missing evidence"),
                    () -> assertEquals(CompositeWaitEvaluator.REMEDIATE_REVIEW, hard.targetState(),
                            "missing evidence routes to review remediation"),
                    () -> assertEquals(CompositeOutcome.BOT_NO_UNREVIEWED_COMMIT, noUnreviewed.outcome(),
                            "a no-unreviewed-commit notice settles that outcome"),
                    () -> assertEquals(CompositeWaitEvaluator.REVIEW_FULL_TRIGGER, noUnreviewed.targetState(),
                            "the full trigger state is posted once"),
                    () -> assertTrue(pending.keepWaiting(), "a pending bot keeps the wait"),
                    () -> assertTrue(running.keepWaiting(), "a running bot keeps the wait"));
        }

        @Test
        @DisplayName("a running CI keeps waiting for the awaitable bot and for any other bot")
        void ciRunningRows() {
            var awaitable = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.RUNNING, AnalysisStatus.PASSED, BotStatus.REFUSED_AWAITABLE));
            var other = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.RUNNING, AnalysisStatus.PASSED, BotStatus.REFUSED_HARD));

            assertAll("CI running",
                    () -> assertTrue(awaitable.keepWaiting(), "a running CI keeps waiting with an awaitable bot"),
                    () -> assertEquals(CompositeWaitEvaluator.CONCURRENT_WAIT, awaitable.targetState(),
                            "the awaitable row stays in concurrent-wait"),
                    () -> assertTrue(other.keepWaiting(), "a running CI keeps waiting with another bot"));
        }
    }

    /**
     * The CI start window (Timeouts and Budgets, CI start window): 900 seconds after the push of the head, in which a
     * read without any run is a run that has not started yet.
     */
    @Nested
    @DisplayName("the CI start window of 900 seconds after the push of the head")
    class CiStartWindow {

        private final Instant pushedAt = Instant.ofEpochSecond(
                Generators.longs(1_700_000_000L, 1_900_000_000L).next());

        /** The last instant inside the window; the length is the contract. */
        private final Instant lastSecond = pushedAt.plusSeconds(899);

        /** The end of the window; the length is the contract. */
        private final Instant end = pushedAt.plusSeconds(900);

        private static CompositeWaitEvaluator.Decision read(CiStatus ci, boolean noChecks, @Nullable Instant push,
                Instant readAt) {
            return CompositeWaitEvaluator.evaluate(Input.builder().ciStatus(ci).noChecks(noChecks)
                    .analysisStatus(AnalysisStatus.RUNNING).botStatus(BotStatus.PENDING).headPushedAt(push)
                    .readAt(readAt).build());
        }

        @ParameterizedTest(name = "no_checks: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("an empty read one second before the end settles nothing, and at the end it is the CI failure")
        void emptyReadAtTheEdge(boolean noChecks) {
            var inside = read(CiStatus.NOT_TRIGGERED, noChecks, pushedAt, lastSecond);
            var atTheEnd = read(CiStatus.NOT_TRIGGERED, noChecks, pushedAt, end);

            assertAll("The edge of the window",
                    () -> assertTrue(inside.keepWaiting(), "an empty read inside the window keeps waiting"),
                    () -> assertEquals(CompositeWaitEvaluator.CONCURRENT_WAIT, inside.targetState(),
                            "the wait stays where it is"),
                    () -> assertNull(inside.failureClass(), "no failure class is named inside it"),
                    () -> assertEquals(CompositeOutcome.CI_FAILED, atTheEnd.outcome(),
                            "the same read at the end is a CI failure"),
                    () -> assertEquals(noChecks ? "no_checks" : "not_triggered", atTheEnd.failureClass(),
                            "the failure at the end names its class"));
        }

        @Test
        @DisplayName("a run that appears inside the window ends it")
        void aRunEndsTheWindow() {
            var running = read(CiStatus.RUNNING, false, pushedAt, lastSecond);
            var failed = read(CiStatus.FAILED, false, pushedAt, lastSecond);
            var cancelled = read(CiStatus.CANCELLED, false, pushedAt, lastSecond);
            var late = read(CiStatus.RUNNING, false, pushedAt, end);

            assertAll("A run inside the window",
                    () -> assertTrue(running.keepWaiting(), "a run in progress is waited for"),
                    () -> assertEquals("failed", failed.failureClass(), "a failed run fails at once"),
                    () -> assertEquals("cancelled", cancelled.failureClass(), "a cancelled run fails at once"),
                    () -> assertTrue(late.keepWaiting(), "the end of the window ends no run"));
        }

        @Test
        @DisplayName("a second push starts a new window")
        void aSecondPushStartsANewWindow() {
            var secondPush = end.plusSeconds(Generators.integers(1, 10_000).next());

            assertAll("The window of the second push",
                    () -> assertFalse(read(CiStatus.NOT_TRIGGERED, false, pushedAt, secondPush).keepWaiting(),
                            "the window of the first push is over"),
                    () -> assertTrue(read(CiStatus.NOT_TRIGGERED, false, secondPush, secondPush.plusSeconds(899))
                            .keepWaiting(), "the second push has a window of its own"),
                    () -> assertFalse(read(CiStatus.NOT_TRIGGERED, false, secondPush, secondPush.plusSeconds(900))
                            .keepWaiting(), "the second window ends like the first"));
        }

        @Test
        @DisplayName("the window counts from the push, whatever restarts of the watch lie between")
        void countsFromThePushAfterARestart() {
            var restarted = Input.builder().ciStatus(CiStatus.NOT_TRIGGERED).analysisStatus(AnalysisStatus.RUNNING)
                    .botStatus(BotStatus.PENDING).watchRestarts(1).headPushedAt(pushedAt);

            var inside = CompositeWaitEvaluator.evaluate(restarted.readAt(lastSecond).build());
            var atTheEnd = CompositeWaitEvaluator.evaluate(restarted.readAt(end).build());

            assertAll("The window after a restart",
                    () -> assertTrue(inside.keepWaiting(), "a restarted watch is still inside the window"),
                    () -> assertEquals(CompositeOutcome.CI_FAILED, atTheEnd.outcome(),
                            "a restart gives the window no second start"));
        }

        @Test
        @DisplayName("without a recorded push of the head the window is closed")
        void noPushNoWindow() {
            var decision = read(CiStatus.NOT_TRIGGERED, false, null, lastSecond);

            assertEquals(CompositeOutcome.CI_FAILED, decision.outcome(), "no recorded push means no window");
        }

        @Test
        @DisplayName("a push without the instant of the read is refused, naming it")
        void pushWithoutAReadIsRefused() {
            var withoutRead = Input.builder().ciStatus(CiStatus.NOT_TRIGGERED).analysisStatus(AnalysisStatus.RUNNING)
                    .botStatus(BotStatus.PENDING).headPushedAt(pushedAt);

            var refusal = assertThrows(IllegalArgumentException.class, withoutRead::build,
                    "a push needs the instant of the read");

            assertTrue(refusal.getMessage().contains("readAt"), "the refusal names the missing instant");
        }
    }

    @Nested
    @DisplayName("the fixed remediation order and the restart budget")
    class OrderAndBudget {

        @Test
        @DisplayName("remediation runs CI, then analysis, then review findings")
        void remediationOrder() {
            assertEquals(CompositeWaitEvaluator.REMEDIATION_ORDER,
                    List.of(RemediationClass.CI, RemediationClass.ANALYSIS, RemediationClass.REVIEW_FINDINGS),
                    "the remediation order is CI, analysis, review findings");

            var ciFirst = CompositeWaitEvaluator.evaluate(
                    input(CiStatus.FAILED, AnalysisStatus.FINDINGS, BotStatus.COMPLETED));
            var analysisSecond = CompositeWaitEvaluator.evaluate(Input.builder().ciStatus(CiStatus.PASSED)
                    .analysisStatus(AnalysisStatus.FINDINGS).botStatus(BotStatus.COMPLETED).openFindings(1).build());

            assertAll("Order of failing classes",
                    () -> assertEquals(CompositeOutcome.CI_FAILED, ciFirst.outcome(),
                            "CI failure is remediated before analysis and review"),
                    () -> assertEquals(CompositeOutcome.ANALYSIS_FAILED, analysisSecond.outcome(),
                            "analysis failure is remediated before review findings"));
        }

        @Test
        @DisplayName("the watch restart budget is spent at the compiled bound")
        void spentRestartBudget() {
            var remaining = CompositeWaitEvaluator.evaluate(Input.builder().ciStatus(CiStatus.PASSED)
                    .analysisStatus(AnalysisStatus.PASSED).botStatus(BotStatus.COMPLETED)
                    .interruption(new Interruption(Constituent.CI, "timed_out"))
                    .watchRestarts(CompositeWaitEvaluator.WATCH_RESTART_BUDGET - 1).build());
            var spent = CompositeWaitEvaluator.evaluate(Input.builder().ciStatus(CiStatus.PASSED)
                    .analysisStatus(AnalysisStatus.PASSED).botStatus(BotStatus.COMPLETED)
                    .interruption(new Interruption(Constituent.CI, "timed_out"))
                    .watchRestarts(CompositeWaitEvaluator.WATCH_RESTART_BUDGET).build());
            var cancelledSpent = CompositeWaitEvaluator.evaluate(Input.builder().ciStatus(CiStatus.RUNNING)
                    .analysisStatus(AnalysisStatus.RUNNING).botStatus(BotStatus.PENDING).cancelled(true)
                    .watchRestarts(CompositeWaitEvaluator.WATCH_RESTART_BUDGET).build());

            assertAll("Restart budget",
                    () -> assertEquals(CompositeWaitEvaluator.RESTART_WATCH, remaining.targetState(),
                            "a remaining budget restarts the watch"),
                    () -> assertFalse(remaining.restartBudgetSpent(), "the budget is not yet spent"),
                    () -> assertEquals(CompositeWaitEvaluator.HAND_BACK, spent.targetState(),
                            "a spent budget enters hand-back"),
                    () -> assertTrue(spent.restartBudgetSpent(), "the spent flag is set"),
                    () -> assertEquals(CompositeWaitEvaluator.HAND_BACK, cancelledSpent.targetState(),
                            "a cancelled wait with a spent budget also hands back"));
        }
    }

    @Nested
    @DisplayName("the closed per-bot state table")
    class BotTable {

        @Test
        @DisplayName("every per-bot state resolves its declared bot status through the public mapping")
        void everyBotStateIsMapped() {
            var expected = Map.ofEntries(
                    Map.entry(BotState.PARTICIPATED, BotStatus.COMPLETED),
                    Map.entry(BotState.PARTICIPATED_BUT_EMPTY, BotStatus.COMPLETED),
                    Map.entry(BotState.PARTICIPATED_STALE, BotStatus.PENDING),
                    Map.entry(BotState.REFUSED, BotStatus.REFUSED_HARD),
                    Map.entry(BotState.DECLINED, BotStatus.UNPROVEN),
                    Map.entry(BotState.ABSENT, BotStatus.PENDING),
                    Map.entry(BotState.NOT_TRIGGERED, BotStatus.PENDING),
                    Map.entry(BotState.NOT_WIRED, BotStatus.UNPROVEN),
                    Map.entry(BotState.REREVIEW_SILENT_FAILURE, BotStatus.PENDING),
                    Map.entry(BotState.RUN_STUCK, BotStatus.PENDING),
                    Map.entry(BotState.IN_PROGRESS, BotStatus.RUNNING),
                    Map.entry(BotState.UNPROVEN, BotStatus.UNPROVEN),
                    Map.entry(BotState.UNREADABLE, BotStatus.PENDING),
                    Map.entry(BotState.SILENT, BotStatus.PENDING),
                    Map.entry(BotState.UNSATISFIABLE, BotStatus.UNPROVEN),
                    Map.entry(BotState.UNREGISTERED_KIND, BotStatus.UNPROVEN));

            assertAll("Bot state mapping",
                    () -> assertEquals(EnumSet.allOf(BotState.class), expected.keySet(),
                            "the expected table covers every per-bot state"));
            for (var state : BotState.values()) {
                var observation = BotObservation.builder().state(state)
                        .refusalMode(state == BotState.REFUSED ? RefusalMode.UNKNOWN : RefusalMode.NONE)
                        .rateLimitClass(RateLimitClass.UNKNOWN).build();
                assertEquals(expected.get(state), CompositeWaitEvaluator.singleBotStatus(observation),
                        "each per-bot state resolves its declared bot status");
            }
        }

        @Test
        @DisplayName("satisfied, running, pending, unproven and fail-fast states map as the table states")
        void stateMappings() {
            assertAll("State mappings",
                    () -> assertEquals(BotStatus.COMPLETED, status(BotState.PARTICIPATED, RefusalMode.NONE,
                            RateLimitClass.UNKNOWN, false), "participated is completed"),
                    () -> assertEquals(BotStatus.COMPLETED, status(BotState.PARTICIPATED_BUT_EMPTY, RefusalMode.NONE,
                            RateLimitClass.UNKNOWN, false), "participated but empty is completed"),
                    () -> assertEquals(BotStatus.RUNNING, status(BotState.IN_PROGRESS, RefusalMode.NONE,
                            RateLimitClass.UNKNOWN, false), "in progress is running"),
                    () -> assertEquals(BotStatus.PENDING, status(BotState.ABSENT, RefusalMode.NONE,
                            RateLimitClass.UNKNOWN, false), "absent with budget is pending"),
                    () -> assertEquals(BotStatus.UNPROVEN, status(BotState.ABSENT, RefusalMode.NONE,
                            RateLimitClass.UNKNOWN, true), "absent without budget is unproven"),
                    () -> assertEquals(BotStatus.UNPROVEN, status(BotState.DECLINED, RefusalMode.NONE,
                            RateLimitClass.UNKNOWN, false), "declined fails fast to unproven"),
                    () -> assertEquals(BotStatus.UNPROVEN, status(BotState.NOT_WIRED, RefusalMode.NONE,
                            RateLimitClass.UNKNOWN, false), "not wired fails fast to unproven"),
                    () -> assertEquals(BotStatus.UNPROVEN, status(BotState.UNPROVEN, RefusalMode.NONE,
                            RateLimitClass.UNKNOWN, false), "unproven is already exhausted"));
        }

        @Test
        @DisplayName("a refused state maps by its refusal mode and registered rate class")
        void refusalMappings() {
            assertAll("Refusal mappings",
                    () -> assertEquals(BotStatus.REFUSED_AWAITABLE, status(BotState.REFUSED, RefusalMode.RATE,
                            RateLimitClass.AWAITABLE_WINDOW, false), "rate with awaitable window waits"),
                    () -> assertEquals(BotStatus.REFUSED_HARD, status(BotState.REFUSED, RefusalMode.RATE,
                            RateLimitClass.HARD_QUOTA, false), "rate with hard quota is hard"),
                    () -> assertEquals(BotStatus.REFUSED_HARD, status(BotState.REFUSED, RefusalMode.WEEKLY_QUOTA,
                            RateLimitClass.UNKNOWN, false), "weekly quota is hard"),
                    () -> assertEquals(BotStatus.REFUSED_HARD, status(BotState.REFUSED, RefusalMode.UNKNOWN,
                            RateLimitClass.UNKNOWN, false), "unknown refusal is hard"),
                    () -> assertEquals(BotStatus.REFUSED_STRUCTURAL, status(BotState.REFUSED, RefusalMode.SIZE,
                            RateLimitClass.UNKNOWN, false), "size refusal is structural"),
                    () -> assertEquals(BotStatus.NO_UNREVIEWED_COMMIT, status(BotState.REFUSED,
                            RefusalMode.NO_UNREVIEWED_COMMIT, RateLimitClass.UNKNOWN, false),
                            "no-unreviewed-commit keeps its mode"));
        }

        @Test
        @DisplayName("the aggregate follows the closed precedence and the empty roster answers")
        void aggregatePrecedence() {
            var observations = List.of(
                    observation(BotState.PARTICIPATED, RefusalMode.NONE, RateLimitClass.UNKNOWN, false),
                    observation(BotState.REFUSED, RefusalMode.SIZE, RateLimitClass.UNKNOWN, false),
                    observation(BotState.REFUSED, RefusalMode.WEEKLY_QUOTA, RateLimitClass.UNKNOWN, false),
                    observation(BotState.IN_PROGRESS, RefusalMode.NONE, RateLimitClass.UNKNOWN, false));

            assertAll("Aggregate precedence",
                    () -> assertEquals(BotStatus.REFUSED_STRUCTURAL,
                            CompositeWaitEvaluator.aggregateBotStatus(observations, true),
                            "refused_structural has the highest precedence"),
                    () -> assertEquals(BotStatus.COMPLETED, CompositeWaitEvaluator.aggregateBotStatus(
                            List.of(observation(BotState.PARTICIPATED, RefusalMode.NONE, RateLimitClass.UNKNOWN,
                                    false)), true), "all satisfied is completed"),
                    () -> assertEquals(BotStatus.NOT_CONFIGURED,
                            CompositeWaitEvaluator.aggregateBotStatus(List.of(), true),
                            "an answered empty roster is not_configured"),
                    () -> assertEquals(BotStatus.UNESTABLISHED,
                            CompositeWaitEvaluator.aggregateBotStatus(List.of(), false),
                            "an unanswered empty roster is unestablished"));
        }

        private static BotStatus status(BotState state, RefusalMode mode, RateLimitClass rateClass,
                boolean exhausted) {
            return CompositeWaitEvaluator.singleBotStatus(observation(state, mode, rateClass, exhausted));
        }

        private static BotObservation observation(BotState state, RefusalMode mode, RateLimitClass rateClass,
                boolean exhausted) {
            return BotObservation.builder().state(state).refusalMode(mode).rateLimitClass(rateClass)
                    .pollBudgetExhausted(exhausted).build();
        }
    }

    /**
     * The Composite Outcome Matrix as the specification states it (Hypermedia Format, Composite Wait): one row per
     * line, the first row that matches wins, {@code *} matches every value and {@code -} is the absent outcome of a
     * row that keeps waiting. The columns are the fate of the wait, {@code ci_status}, {@code analysis_status},
     * {@code bot_status}, the open findings and the composite outcome. Every literal is the
     * contract; the table shares no code with the evaluator.
     */
    private static final String MATRIX = """
            cancelled   *             *           *                    * cancelled
            interrupted *             *           *                    * watch_interrupted
            none        failed        *           *                    * ci_failed
            none        not_triggered *           *                    * ci_failed
            none        cancelled     *           *                    * ci_failed
            none        running       *           *                    * -
            none        passed        running     *                    * -
            none        passed        gate_failed *                    * analysis_failed
            none        passed        undecidable *                    * analysis_failed
            none        passed        findings    *                    * analysis_failed
            none        passed        *           refused_structural   * bot_refused_structural
            none        passed        *           refused_hard         * review_evidence_missing
            none        passed        *           unproven             * review_evidence_missing
            none        passed        *           unestablished        * review_evidence_missing
            none        passed        *           running              * -
            none        passed        *           pending              * -
            none        passed        *           no_unreviewed_commit * bot_no_unreviewed_commit
            none        passed        *           refused_awaitable    * bot_refused_awaitable
            none        passed        *           not_configured       0 all_green
            none        passed        *           not_configured       1 findings_open
            none        passed        *           completed            0 all_green
            none        passed        *           completed            1 findings_open
            """;

    /** The target state of each composite outcome, as the same matrix states it; {@code -} keeps waiting. */
    private static final String TARGETS = """
            cancelled                finalize.restart-watch
            watch_interrupted        finalize.restart-watch
            ci_failed                finalize.remediate-ci
            -                        finalize.concurrent-wait
            analysis_failed          finalize.remediate-analysis
            bot_refused_structural   finalize.remediate-review
            review_evidence_missing  finalize.remediate-review
            bot_no_unreviewed_commit finalize.review-full-trigger
            bot_refused_awaitable    finalize.review-window-wait
            all_green                finalize.merge-gate
            findings_open            finalize.remediate-review
            """;

    private record MatrixRow(List<String> cells) {

        static MatrixRow parse(String line) {
            return new MatrixRow(List.of(line.trim().split("\\s+")));
        }

        String outcome() {
            return cells.get(5);
        }

        boolean matches(String fate, CiStatus ci, AnalysisStatus analysis, BotStatus bot, long open) {
            var actual = List.of(fate, ci.wireName(), analysis.wireName(), bot.wireName(), Long.toString(open));
            for (var index = 0; index < actual.size(); index++) {
                if (!"*".equals(cells.get(index)) && !cells.get(index).equals(actual.get(index))) {
                    return false;
                }
            }
            return true;
        }
    }

    @Test
    @DisplayName("the matrix is total over the closed statuses and the constituents' fates")
    void matrixIsTotal() {
        var rows = MATRIX.lines().map(MatrixRow::parse).toList();
        var targets = TARGETS.lines().map(line -> line.trim().split("\\s+"))
                .collect(Collectors.toMap(cells -> cells[0], cells -> cells[1]));
        var used = new LinkedHashSet<MatrixRow>();
        var declared = new HashSet<>(targets.keySet());
        declared.remove("-");
        assertEquals(Arrays.stream(CompositeOutcome.values()).map(CompositeOutcome::wireName)
                .collect(Collectors.toSet()), declared, "every composite outcome declares its target state");
        for (var ci : CiStatus.values()) {
            for (var analysis : AnalysisStatus.values()) {
                for (var bot : BotStatus.values()) {
                    for (var open : List.of(0L, 1L)) {
                        for (var fate : List.of("none", "cancelled", "interrupted", "cancelled+interrupted")) {
                            var cancelled = fate.startsWith("cancelled");
                            var interrupted = fate.endsWith("interrupted");
                            var builder = Input.builder().ciStatus(ci).analysisStatus(analysis).botStatus(bot)
                                    .openFindings(open).cancelled(cancelled);
                            if (interrupted) {
                                builder.interruption(new Interruption(Constituent.CI, "killed"));
                            }
                            var rowFate = cancelled ? "cancelled" : fate;
                            var row = rows.stream().filter(candidate -> candidate.matches(rowFate, ci, analysis, bot,
                                    open)).findFirst();
                            var combination = fate + "/" + ci + "/" + analysis + "/" + bot + "/" + open;
                            assertTrue(row.isPresent(), "the matrix has a row for the combination");
                            used.add(row.get());
                            var decision = CompositeWaitEvaluator.evaluate(builder.build());
                            var outcome = decision.outcome() == null ? "-" : decision.outcome().wireName();
                            assertAll("Matrix row of " + combination,
                                    () -> assertEquals(row.get().outcome(), outcome,
                                            "every combination reaches its matrix-row outcome"),
                                    () -> assertEquals(targets.get(row.get().outcome()), decision.targetState(),
                                            "every row routes to its declared target state"),
                                    () -> assertEquals("-".equals(row.get().outcome()), decision.keepWaiting(),
                                            "only keep-waiting rows have no composite outcome"),
                                    () -> assertEquals(!cancelled && interrupted, decision.interruption() != null,
                                            "only a non-cancelled interruption carries its fate"));
                        }
                    }
                }
            }
        }
        assertEquals(Set.copyOf(rows), used, "every row of the matrix is reached by a combination");
    }

    @Test
    @DisplayName("negative open findings and watch restarts are refused")
    void negativeCountsRefused() {
        assertAll("Negative counts",
                () -> assertThrows(IllegalArgumentException.class,
                        CompositeWaitEvaluatorTest::negativeOpenFindings,
                        "negative open findings are refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        CompositeWaitEvaluatorTest::negativeWatchRestarts,
                        "negative watch restarts are refused"));
    }

    private static Input negativeOpenFindings() {
        return Input.builder().ciStatus(CiStatus.PASSED).analysisStatus(AnalysisStatus.PASSED)
                .botStatus(BotStatus.COMPLETED).openFindings(-1).build();
    }

    private static Input negativeWatchRestarts() {
        return Input.builder().ciStatus(CiStatus.PASSED).analysisStatus(AnalysisStatus.PASSED)
                .botStatus(BotStatus.COMPLETED).watchRestarts(-1).build();
    }
}
