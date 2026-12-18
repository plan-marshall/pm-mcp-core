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

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The deterministic evaluation and immediate short-circuit matrix of the composite wait {@code finalize.concurrent-wait}
 * and the closed per-bot state table (Hypermedia Format § Per-Bot State to {@code bot_status} Mapping and §
 * Deterministic Evaluation &amp; Immediate Short-Circuit Matrix).
 * <p>
 * Rows are evaluated top to bottom and the first match wins; every combination of the closed statuses and the
 * constituents' fates reaches a declared composite outcome or keep-waiting. A failing class is remediated one class at
 * a time in the fixed order {@link #REMEDIATION_ORDER}: CI, analysis, review findings. A constituent that ended with a
 * fate other than success ends the wait {@code watch_interrupted}; a deliberate engine cancellation ends it
 * {@code cancelled}; both restart the watch within the compiled budget of {@value #WATCH_RESTART_BUDGET} explicit
 * restarts ({@code watch_restarts}), and a spent budget enters {@code finalize.hand-back}.
 *
 * @since 0.1
 */
@UtilityClass
public class CompositeWaitEvaluator {

    /** The compiled watch-restart budget per wait-region firing (Timeouts &amp; Budgets, Watch Restart Budget). */
    public static final long WATCH_RESTART_BUDGET = 2;

    /** The fixed remediation order when several classes fail: CI, analysis, review findings. */
    public static final List<RemediationClass> REMEDIATION_ORDER = List.of(RemediationClass.CI,
            RemediationClass.ANALYSIS, RemediationClass.REVIEW_FINDINGS);

    /** The state the composite wait rests in while it keeps waiting. */
    public static final String CONCURRENT_WAIT = "finalize.concurrent-wait";

    /** The state a restarted watch enters within the restart budget. */
    public static final String RESTART_WATCH = "finalize.restart-watch";

    /** The state the merge path enters when every concurrent gate succeeds. */
    public static final String MERGE_GATE = "finalize.merge-gate";

    /** The state CI remediation is called from. */
    public static final String REMEDIATE_CI = "finalize.remediate-ci";

    /** The state analysis remediation is called from. */
    public static final String REMEDIATE_ANALYSIS = "finalize.remediate-analysis";

    /** The state review-findings remediation is called from. */
    public static final String REMEDIATE_REVIEW = "finalize.remediate-review";

    /** The state that waits for an open review-bot rate window. */
    public static final String REVIEW_WINDOW_WAIT = "finalize.review-window-wait";

    /** The state that posts the registry's full-review trigger verb once. */
    public static final String REVIEW_FULL_TRIGGER = "finalize.review-full-trigger";

    /** The fallback state entered when the watch-restart budget is spent. */
    public static final String HAND_BACK = "finalize.hand-back";

    private static final Map<BotState, BotStateMapping> BOT_STATE_TABLE = botStateTable();

    private static final List<BotStatus> BOT_STATUS_PRECEDENCE = List.of(BotStatus.REFUSED_STRUCTURAL,
            BotStatus.REFUSED_HARD, BotStatus.RUNNING, BotStatus.PENDING, BotStatus.UNPROVEN,
            BotStatus.NO_UNREVIEWED_COMMIT, BotStatus.REFUSED_AWAITABLE, BotStatus.COMPLETED);

    /** The closed values of {@code ci_status}. */
    public enum CiStatus {

        /** A CI run is observed and has not finished. */
        RUNNING("running"),

        /** Every required check passed. */
        PASSED("passed"),

        /** At least one required check failed. */
        FAILED("failed"),

        /** No CI run was triggered for the pushed head. */
        NOT_TRIGGERED("not_triggered"),

        /** The CI run was cancelled externally. */
        CANCELLED("cancelled");

        private final String wireName;

        CiStatus(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the status */
        public String wireName() {
            return wireName;
        }
    }

    /** The closed values of {@code analysis_status}. */
    public enum AnalysisStatus {

        /** A provider analysis has not settled. */
        RUNNING("running"),

        /** Every provider passed. */
        PASSED("passed"),

        /** A provider's quality gate failed. */
        GATE_FAILED("gate_failed"),

        /** A provider opened new findings. */
        FINDINGS("findings"),

        /** A provider's result cannot be established. */
        UNDECIDABLE("undecidable"),

        /** No provider analyses this change. */
        NOT_RUN("not_run");

        private final String wireName;

        AnalysisStatus(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the status */
        public String wireName() {
            return wireName;
        }
    }

    /** The closed values of {@code bot_status}. */
    public enum BotStatus {

        /** No run of a required bot has been observed yet. */
        PENDING("pending"),

        /** A run of a required bot is observed and not finished. */
        RUNNING("running"),

        /** Every required bot participated at the head. */
        COMPLETED("completed"),

        /** The required set is empty and the team answered it so. */
        NOT_CONFIGURED("not_configured"),

        /** The required set is empty because the roster question was never put. */
        UNESTABLISHED("unestablished"),

        /** A required bot refused with mode {@code rate} under an awaitable window. */
        REFUSED_AWAITABLE("refused_awaitable"),

        /** A required bot refused with a hard quota or an unknown class. */
        REFUSED_HARD("refused_hard"),

        /** A required bot refused because the change exceeds its size limit. */
        REFUSED_STRUCTURAL("refused_structural"),

        /** A required bot refused with mode {@code no_unreviewed_commit}. */
        NO_UNREVIEWED_COMMIT("no_unreviewed_commit"),

        /** A required bot's evidence is missing and cannot arrive. */
        UNPROVEN("unproven");

        private final String wireName;

        BotStatus(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the status */
        public String wireName() {
            return wireName;
        }
    }

    /** The closed per-bot state enumeration. */
    public enum BotState {

        /** The bot participated at the head. */
        PARTICIPATED("participated"),

        /** The bot participated at the head with an empty review. */
        PARTICIPATED_BUT_EMPTY("participated_but_empty"),

        /** The bot's participation is for an older head. */
        PARTICIPATED_STALE("participated_stale"),

        /** The bot refused. */
        REFUSED("refused"),

        /** The bot declined the change. */
        DECLINED("declined"),

        /** The bot published nothing. */
        ABSENT("absent"),

        /** The bot was not triggered. */
        NOT_TRIGGERED("not_triggered"),

        /** The bot's trigger workflow or app is not installed. */
        NOT_WIRED("not_wired"),

        /** A re-review failed silently. */
        REREVIEW_SILENT_FAILURE("rereview_silent_failure"),

        /** The bot's run is stuck. */
        RUN_STUCK("run_stuck"),

        /** A bot run is in progress. */
        IN_PROGRESS("in_progress"),

        /** The bot's poll budget is exhausted with no evidence. */
        UNPROVEN("unproven"),

        /** The read failed. */
        UNREADABLE("unreadable"),

        /** The read succeeded and the bot published nothing. */
        SILENT("silent"),

        /** No trigger can satisfy the bot. */
        UNSATISFIABLE("unsatisfiable"),

        /** The bot's kind is not registered. */
        UNREGISTERED_KIND("unregistered_kind");

        private final String wireName;

        BotState(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the state */
        public String wireName() {
            return wireName;
        }
    }

    /** The closed refusal modes of a per-bot state. */
    public enum RefusalMode {

        /** No refusal (only for a state other than {@code refused}). */
        NONE("none"),

        /** A rate window or quota refusal. */
        RATE("rate"),

        /** An account-level weekly quota refusal. */
        WEEKLY_QUOTA("weekly_quota"),

        /** An unrecognised refusal notice. */
        UNKNOWN("unknown"),

        /** A change-size refusal. */
        SIZE("size"),

        /** A refusal of no-unreviewed-commit ({@code no_unreviewed_commit}). */
        NO_UNREVIEWED_COMMIT("no_unreviewed_commit");

        private final String wireName;

        RefusalMode(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the mode */
        public String wireName() {
            return wireName;
        }
    }

    /** The registered rate-limit class of a bot. */
    public enum RateLimitClass {

        /** An awaitable rate window. */
        AWAITABLE_WINDOW("awaitable_window"),

        /** A hard quota. */
        HARD_QUOTA("hard_quota"),

        /** An unknown rate-limit class. */
        UNKNOWN("unknown");

        private final String wireName;

        RateLimitClass(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the class */
        public String wireName() {
            return wireName;
        }
    }

    /** The constituents of the composite wait. */
    public enum Constituent {

        /** The CI run. */
        CI("ci"),

        /** The configured analysis providers. */
        ANALYSIS("analysis"),

        /** The review-bot wait. */
        REVIEW_BOTS("review_bots");

        private final String wireName;

        Constituent(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the constituent */
        public String wireName() {
            return wireName;
        }
    }

    /** The declarative composite outcomes of the matrix; keep-waiting is the absence of an outcome. */
    public enum CompositeOutcome {

        /** A constituent ended with a fate other than success. */
        WATCH_INTERRUPTED("watch_interrupted"),

        /** The composite job was cancelled by the engine. */
        CANCELLED("cancelled"),

        /** CI failed, was never triggered or was cancelled externally. */
        CI_FAILED("ci_failed"),

        /** Analysis failed, was undecidable or left findings. */
        ANALYSIS_FAILED("analysis_failed"),

        /** Every concurrent gate succeeded. */
        ALL_GREEN("all_green"),

        /** Review findings are open for triage. */
        FINDINGS_OPEN("findings_open"),

        /** The review bot's rate window is closed. */
        BOT_REFUSED_AWAITABLE("bot_refused_awaitable"),

        /** The bot refused the change for its size. */
        BOT_REFUSED_STRUCTURAL("bot_refused_structural"),

        /** Review evidence is missing and waiting cannot produce it. */
        REVIEW_EVIDENCE_MISSING("review_evidence_missing"),

        /** The bot reports no unreviewed commit. */
        BOT_NO_UNREVIEWED_COMMIT("bot_no_unreviewed_commit");

        private final String wireName;

        CompositeOutcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the outcome */
        public String wireName() {
            return wireName;
        }
    }

    /** The fixed order of the remediation classes. */
    public enum RemediationClass {

        /** CI failure remediation. */
        CI("ci"),

        /** Analysis remediation. */
        ANALYSIS("analysis"),

        /** Review-findings remediation. */
        REVIEW_FINDINGS("review_findings");

        private final String wireName;

        RemediationClass(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the class */
        public String wireName() {
            return wireName;
        }
    }

    /** Which per-bot state contributes to the aggregate, before a refusal is classified. */
    private enum BotStateMapping {
        SATISFIED, RUNNING, PENDING, UNPROVEN, FAIL_FAST_UNPROVEN, REFUSED
    }

    /**
     * A constituent that ended with a fate other than success.
     *
     * @param constituent the constituent that ended
     * @param fate        the job fate, for example {@code killed}, {@code timed_out}, {@code indeterminate}
     * @since 0.1
     */
    public record Interruption(Constituent constituent, String fate) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the fate is blank
         */
        public Interruption {
            Objects.requireNonNull(constituent, "constituent");
            Objects.requireNonNull(fate, "fate");
            if (fate.isBlank()) {
                throw new IllegalArgumentException("fate must not be blank");
            }
        }
    }

    /**
     * The observation of one review bot used to aggregate {@code bot_status}.
     *
     * @param state               the closed per-bot state
     * @param refusalMode         the refusal mode; {@link RefusalMode#NONE} for a state other than {@code refused}
     * @param rateLimitClass      the registered rate-limit class of the bot
     * @param pollBudgetExhausted whether the bot's poll budget is spent
     * @since 0.1
     */
    @Builder
    public record BotObservation(BotState state, RefusalMode refusalMode, RateLimitClass rateLimitClass,
    boolean pollBudgetExhausted) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public BotObservation {
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(refusalMode, "refusalMode");
            Objects.requireNonNull(rateLimitClass, "rateLimitClass");
        }
    }

    /**
     * The inputs of the matrix evaluation.
     *
     * @param ciStatus        the CI constituent's status
     * @param analysisStatus  the analysis constituent's aggregated status
     * @param botStatus       the review-bot aggregate status
     * @param openFindings    the open findings of the bot review, at least 0
     * @param noChecks        whether the provider reported no checks for the pushed head (the failure class of an
     *                        untriggered CI run: {@code no_checks} when true, {@code not_triggered} otherwise)
     * @param interruption    a constituent that ended with a fate other than success; {@code null} when none
     * @param cancelled       whether the composite job was cancelled deliberately
     * @param watchRestarts   the explicit restarts of the wait-region firing so far, at least 0
     * @since 0.1
     */
    @Builder
    public record Input(CiStatus ciStatus, AnalysisStatus analysisStatus, BotStatus botStatus, long openFindings,
    boolean noChecks, @Nullable Interruption interruption, boolean cancelled, long watchRestarts) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a count is negative
         */
        public Input {
            Objects.requireNonNull(ciStatus, "ciStatus");
            Objects.requireNonNull(analysisStatus, "analysisStatus");
            Objects.requireNonNull(botStatus, "botStatus");
            if (openFindings < 0) {
                throw new IllegalArgumentException("openFindings must be at least 0: " + openFindings);
            }
            if (watchRestarts < 0) {
                throw new IllegalArgumentException("watchRestarts must be at least 0: " + watchRestarts);
            }
        }
    }

    /**
     * The settled decision of the composite wait.
     *
     * @param outcome            the composite outcome; {@code null} while the wait keeps waiting
     * @param targetState        the state the engine routes to
     * @param cancelled          the constituents cancelled by this outcome
     * @param failureClass       the CI failure class of a {@code ci_failed} outcome; {@code null} otherwise
     * @param restartBudgetSpent whether the watch-restart budget was spent when a restart was needed
     * @param interruption       the interrupted constituent and its fate of a {@code watch_interrupted} outcome; {@code null}
     *                           otherwise
     * @since 0.1
     */
    @Builder
    public record Decision(@Nullable CompositeOutcome outcome, String targetState, Set<Constituent> cancelled,
    @Nullable String failureClass, boolean restartBudgetSpent, @Nullable Interruption interruption) {

        /**
         * @throws NullPointerException if the target state or cancelled set is {@code null}
         */
        public Decision {
            Objects.requireNonNull(targetState, "targetState");
            cancelled = Set.copyOf(Objects.requireNonNull(cancelled, "cancelled"));
        }

        /** @return whether the composite wait keeps waiting */
        public boolean keepWaiting() {
            return outcome == null;
        }
    }

    /**
     * Evaluates the matrix top to bottom; the first matching row wins.
     *
     * @param input the matrix inputs
     * @return the decision with its outcome, target state and cancellations
     */
    public static Decision evaluate(Input input) {
        Objects.requireNonNull(input, "input");
        if (input.cancelled()) {
            return restartOutcome(CompositeOutcome.CANCELLED, null, input.watchRestarts());
        }
        if (input.interruption() != null) {
            return restartOutcome(CompositeOutcome.WATCH_INTERRUPTED, input.interruption(), input.watchRestarts());
        }
        return switch (input.ciStatus()) {
            case FAILED -> ciFailed(input, "failed");
            case NOT_TRIGGERED -> ciFailed(input, input.noChecks() ? "no_checks" : "not_triggered");
            case CANCELLED -> ciFailed(input, "cancelled");
            case PASSED -> passedCi(input);
            case RUNNING -> keepWaiting();
        };
    }

    private static Decision passedCi(Input input) {
        if (input.analysisStatus() == AnalysisStatus.RUNNING) {
            return keepWaiting();
        }
        if (input.analysisStatus() == AnalysisStatus.GATE_FAILED
                || input.analysisStatus() == AnalysisStatus.UNDECIDABLE
                || input.analysisStatus() == AnalysisStatus.FINDINGS) {
            return Decision.builder().outcome(CompositeOutcome.ANALYSIS_FAILED).targetState(REMEDIATE_ANALYSIS)
                    .cancelled(Set.of(Constituent.REVIEW_BOTS)).build();
        }
        return switch (input.botStatus()) {
            case COMPLETED -> input.openFindings() == 0
                    ? allGreen()
                    : Decision.builder().outcome(CompositeOutcome.FINDINGS_OPEN).targetState(REMEDIATE_REVIEW)
                            .cancelled(Set.of()).build();
            case NOT_CONFIGURED -> allGreen();
            case REFUSED_AWAITABLE -> Decision.builder().outcome(CompositeOutcome.BOT_REFUSED_AWAITABLE)
                    .targetState(REVIEW_WINDOW_WAIT).cancelled(Set.of()).build();
            case REFUSED_STRUCTURAL -> Decision.builder().outcome(CompositeOutcome.BOT_REFUSED_STRUCTURAL)
                    .targetState(REMEDIATE_REVIEW).cancelled(Set.of()).build();
            case REFUSED_HARD, UNPROVEN, UNESTABLISHED -> Decision.builder()
                    .outcome(CompositeOutcome.REVIEW_EVIDENCE_MISSING).targetState(REMEDIATE_REVIEW)
                    .cancelled(Set.of()).build();
            case NO_UNREVIEWED_COMMIT -> Decision.builder().outcome(CompositeOutcome.BOT_NO_UNREVIEWED_COMMIT)
                    .targetState(REVIEW_FULL_TRIGGER).cancelled(Set.of()).build();
            case PENDING, RUNNING -> keepWaiting();
        };
    }

    private static Decision ciFailed(Input input, String failureClass) {
        return Decision.builder().outcome(CompositeOutcome.CI_FAILED).targetState(REMEDIATE_CI)
                .cancelled(Set.of(Constituent.ANALYSIS, Constituent.REVIEW_BOTS)).failureClass(failureClass).build();
    }

    private static Decision allGreen() {
        return Decision.builder().outcome(CompositeOutcome.ALL_GREEN).targetState(MERGE_GATE)
                .cancelled(Set.of()).build();
    }

    private static Decision keepWaiting() {
        return Decision.builder().targetState(CONCURRENT_WAIT).cancelled(Set.of()).interruption(null).build();
    }

    private static Decision restartOutcome(CompositeOutcome outcome, @Nullable Interruption interruption,
            long watchRestarts) {
        var spent = watchRestarts >= WATCH_RESTART_BUDGET;
        return Decision.builder().outcome(outcome).targetState(spent ? HAND_BACK : RESTART_WATCH)
                .cancelled(Set.of(Constituent.CI, Constituent.ANALYSIS, Constituent.REVIEW_BOTS))
                .restartBudgetSpent(spent).interruption(interruption).build();
    }

    /**
     * Maps one per-bot state to its single aggregate {@code bot_status} value through the closed table.
     *
     * @param observation the per-bot observation
     * @return the bot status the state contributes
     * @throws IllegalStateException if the state is absent from the closed table
     */
    public static BotStatus singleBotStatus(BotObservation observation) {
        Objects.requireNonNull(observation, "observation");
        var mapping = BOT_STATE_TABLE.get(observation.state());
        if (mapping == null) {
            throw new IllegalStateException("per-bot state without a mapping: " + observation.state());
        }
        return switch (mapping) {
            case SATISFIED -> BotStatus.COMPLETED;
            case RUNNING -> BotStatus.RUNNING;
            case PENDING -> observation.pollBudgetExhausted() ? BotStatus.UNPROVEN : BotStatus.PENDING;
            case UNPROVEN, FAIL_FAST_UNPROVEN -> BotStatus.UNPROVEN;
            case REFUSED -> refusalStatus(observation);
        };
    }

    private static BotStatus refusalStatus(BotObservation observation) {
        return switch (observation.refusalMode()) {
            case RATE -> observation.rateLimitClass() == RateLimitClass.AWAITABLE_WINDOW
                    ? BotStatus.REFUSED_AWAITABLE
                    : BotStatus.REFUSED_HARD;
            case SIZE -> BotStatus.REFUSED_STRUCTURAL;
            case NO_UNREVIEWED_COMMIT -> BotStatus.NO_UNREVIEWED_COMMIT;
            case WEEKLY_QUOTA, UNKNOWN, NONE -> BotStatus.REFUSED_HARD;
        };
    }

    /**
     * Aggregates {@code bot_status} over the required bots: the first value in the closed precedence
     * {@code refused_structural, refused_hard, running, pending, unproven, no_unreviewed_commit, refused_awaitable,
     * completed} is the aggregate; an empty required set answers {@code not_configured} when the roster question was
     * answered and {@code unestablished} when it never was.
     *
     * @param requiredBots  the observations of the required bots
     * @param rosterAnswered whether the roster question was answered (an empty required set is vacuous when true)
     * @return the aggregate bot status
     */
    public static BotStatus aggregateBotStatus(Collection<BotObservation> requiredBots, boolean rosterAnswered) {
        Objects.requireNonNull(requiredBots, "requiredBots");
        if (requiredBots.isEmpty()) {
            return rosterAnswered ? BotStatus.NOT_CONFIGURED : BotStatus.UNESTABLISHED;
        }
        var statuses = requiredBots.stream().map(CompositeWaitEvaluator::singleBotStatus).toList();
        for (var candidate : BOT_STATUS_PRECEDENCE) {
            if (statuses.contains(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("no bot status precedence matched the observations");
    }

    /**
     * @return the closed per-bot state table, keyed by every state of {@link BotState}
     */
    static Map<BotState, String> botStateTableEntries() {
        var entries = new EnumMap<BotState, String>(BotState.class);
        BOT_STATE_TABLE.forEach((state, mapping) -> entries.put(state, mapping.name()));
        return Map.copyOf(entries);
    }

    private static Map<BotState, BotStateMapping> botStateTable() {
        var table = new EnumMap<BotState, BotStateMapping>(BotState.class);
        table.put(BotState.PARTICIPATED, BotStateMapping.SATISFIED);
        table.put(BotState.PARTICIPATED_BUT_EMPTY, BotStateMapping.SATISFIED);
        table.put(BotState.IN_PROGRESS, BotStateMapping.RUNNING);
        table.put(BotState.ABSENT, BotStateMapping.PENDING);
        table.put(BotState.NOT_TRIGGERED, BotStateMapping.PENDING);
        table.put(BotState.PARTICIPATED_STALE, BotStateMapping.PENDING);
        table.put(BotState.REREVIEW_SILENT_FAILURE, BotStateMapping.PENDING);
        table.put(BotState.RUN_STUCK, BotStateMapping.PENDING);
        table.put(BotState.SILENT, BotStateMapping.PENDING);
        table.put(BotState.UNREADABLE, BotStateMapping.PENDING);
        table.put(BotState.DECLINED, BotStateMapping.FAIL_FAST_UNPROVEN);
        table.put(BotState.NOT_WIRED, BotStateMapping.FAIL_FAST_UNPROVEN);
        table.put(BotState.UNSATISFIABLE, BotStateMapping.FAIL_FAST_UNPROVEN);
        table.put(BotState.UNREGISTERED_KIND, BotStateMapping.FAIL_FAST_UNPROVEN);
        table.put(BotState.REFUSED, BotStateMapping.REFUSED);
        table.put(BotState.UNPROVEN, BotStateMapping.UNPROVEN);
        return table;
    }
}
