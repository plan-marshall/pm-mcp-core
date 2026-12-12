/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.HarnessId;
import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.store.HarnessUsage.UnmeasuredReason;

/**
 * One task row of a {@code metrics.json} (Store Schemas § Metrics &amp; Quality Report, {@code taskRow}; Model Work §
 * Worker Result &amp; Usage Parsing): the usage of one fresh worker's whole run (population {@code model_job}) or of one
 * task a warm worker served (population {@code model_task}), with every column the specification requires.
 * <p>
 * The row keeps each usage figure as it was measured ({@link HarnessUsage}); the total is derived from the five token
 * components and never parsed. Beside the figures it carries what they depend on — role, harness, the harness version
 * probed at the worker's spawn, model, effort, form and phase.
 * <p>
 * A task closed without an attempt yields a row whose every usage column is {@code unmeasured}, whose
 * {@code cause_class} is {@code refused}, and whose {@code attempt}, {@code job_id}, {@code generation_id},
 * {@code harness}, {@code harness_version}, {@code model}, {@code form} and {@code duration_basis} are {@code null};
 * {@link #refused} builds it.
 *
 * @param queueTaskId       the queue task the row measures
 * @param attempt           the attempt, at least {@code 1}; {@code null} only for a task closed without an attempt
 * @param role              the role of the task
 * @param jobId             the worker that served the attempt; {@code null} only for a refused task
 * @param generationId      the generation of the worker; {@code null} only for a refused task
 * @param harness           the worker's harness; {@code null} only for a refused task
 * @param harnessVersion    the harness version probed at the worker's spawn; {@code null} only for a refused task
 * @param model             the model passed to the harness; {@code null} only for a refused task
 * @param effort            the effort passed after narrowing; {@code null} when none was passed
 * @param servedModels      the distinct models the row's turns were answered by, or {@code unmeasured}
 * @param form              the worker's form; {@code null} only for a refused task
 * @param phase             the phase of the creating state; {@code null} for the epic and workspace scopes
 * @param stepId            the step of the creating state, or {@code null}
 * @param envelopeId        the envelope of an envelope task, or {@code null}
 * @param predictedCost     the summed predicted cost of the envelope, or {@code null}
 * @param yieldReason       the early-end exit of an envelope task, or {@code null}
 * @param outcome           the outcome of the task
 * @param continuation      the form of the continuation the row's usage belongs to; {@code null} when the task never
 *                          continued
 * @param causeClass        the cause class of the task
 * @param spendClass        what the tokens were spent on
 * @param population        the population of the figures
 * @param usage             the usage figures of the attempt
 * @param durationMs        the measured duration, or {@code null}
 * @param durationBasis     what the duration measures; {@code null} only for a refused task
 * @param queuedMs          the time the task waited queued, or {@code null} when it never waited
 * @param consultationOf    the asking task of a consultation, or {@code null}
 * @param recordedAt        the instant the row was recorded
 * @since 0.1
 */
@With
@Builder(toBuilder = true)
public record MetricsRow(@Nullable String queueTaskId, @Nullable Integer attempt, @Nullable String role,
@Nullable String jobId, @Nullable String generationId, @Nullable String harness,
@Nullable String harnessVersion, @Nullable String model, @Nullable String effort, ServedModels servedModels,
@Nullable Form form,
@Nullable Phase phase, @Nullable String stepId, @Nullable String envelopeId,
@Nullable PredictedCost predictedCost, @Nullable YieldReason yieldReason, Outcome outcome,
@Nullable ContinuationMark continuation, CauseClass causeClass,
SpendClass spendClass, Population population, HarnessUsage usage,
@Nullable Long durationMs, @Nullable DurationBasis durationBasis, @Nullable Long queuedMs,
@Nullable String consultationOf, Instant recordedAt) {

    /** The kind of every row this record writes. */
    public static final String KIND = "task";

    private static final Pattern QUEUE_TASK_ID_PATTERN = Pattern.compile("qt-[0-9a-f]{16}");
    private static final Pattern JOB_ID_PATTERN = Pattern.compile("l-[0-9a-f]{16}");
    private static final Pattern ENVELOPE_ID_PATTERN = Pattern.compile("envelope-\\d+");
    private static final int MAX_HARNESS_VERSION = 64;

    /** The longest model identifier a row and a pointer reading admit. */
    static final int MAX_MODEL = 128;

    /** The form of the worker that produced the row. */
    public enum Form {
        /** A supervised worker that takes task after task. */
        WARM("warm"),
        /** One worker per task. */
        FRESH("fresh");

        private final String wireName;

        Form(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Form> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The phase of a plan the rows of a metrics store are grouped by. */
    public enum Phase {
        /** The init phase. */
        PHASE_1_INIT("phase-1-init"),
        /** The refine phase. */
        PHASE_2_REFINE("phase-2-refine"),
        /** The outline phase. */
        PHASE_3_OUTLINE("phase-3-outline"),
        /** The plan phase. */
        PHASE_4_PLAN("phase-4-plan"),
        /** The execute phase. */
        PHASE_5_EXECUTE("phase-5-execute"),
        /** The sanity-check phase, between execute and finalize. */
        PHASE_SANITY_CHECK("phase-sanity-check"),
        /** The finalize phase. */
        PHASE_6_FINALIZE("phase-6-finalize");

        private final String wireName;

        Phase(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Phase> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** What the task's entity recorded. */
    public enum Outcome {
        /** The required submission was recorded. */
        SUBMITTED("submitted"),
        /** The task asked a question. */
        ASKED("asked"),
        /** The task reported itself infeasible with evidence. */
        INFEASIBLE("infeasible"),
        /** The attempt was offered again. */
        LOST("lost");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Outcome> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The cause class of the task, a total function over its outcome and its worker's fate. */
    public enum CauseClass {
        /** The required submission, a question or an infeasibility without a finding. */
        BENIGN("benign"),
        /** The task filed at least one finding. */
        RETURNED_WITH_FINDINGS("returned_with_findings"),
        /** The task ended lost and was offered again. */
        RETRYABLE("retryable"),
        /** The worker ended timed out without the submission. */
        STALL("stall"),
        /** The task failed, was killed, cancelled or indeterminate without the submission. */
        TERMINAL_ERROR("terminal_error"),
        /** The task was closed without an attempt, or its launch was refused. */
        REFUSED("refused");

        private final String wireName;

        CauseClass(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<CauseClass> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** What the tokens of the task were spent on. */
    public enum SpendClass {
        /** The entity recorded its required submission. */
        SUBMITTED("submitted"),
        /** The task produced findings only. */
        FINDINGS_ONLY("findings_only"),
        /** The task produced nothing. */
        NO_PRODUCT("no_product"),
        /** What the task produced cannot be read. */
        UNMEASURED("unmeasured");

        private final String wireName;

        SpendClass(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<SpendClass> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The population the figures count. */
    public enum Population {
        /** A fresh worker's whole run. */
        MODEL_JOB("model_job"),
        /** One task a warm worker served. */
        MODEL_TASK("model_task");

        private final String wireName;

        Population(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Population> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The form of the continuation the row's usage belongs to (Model Work § Continuing after a Question, Accounting).
     * The vocabulary is declared here because {@code core.queue} depends on {@code core.store} and not the other way
     * round; {@code ContinuationMarkParityTest} keeps the two equal.
     *
     * @since 0.1
     */
    public enum ContinuationMark {
        /** The usage of a holding generation's wake-ups. */
        HOLD("hold"),
        /** The usage of a generation started from a stored session. */
        RESUME("resume");

        private final String wireName;

        ContinuationMark(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<ContinuationMark> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** What the measured duration covers. */
    public enum DurationBasis {
        /** Spawn to exit of a fresh worker's job. */
        PROCESS("process"),
        /** Offer to the attempt's end for a warm worker. */
        TASK("task");

        private final String wireName;

        DurationBasis(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<DurationBasis> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The early-end exit of an envelope task. */
    public enum YieldReason {
        /** The envelope's chain ran to its tail. */
        CHAIN_TAIL("chain_tail"),
        /** The task asked a question. */
        QUESTION("question"),
        /** The context was exhausted. */
        CONTEXT("context"),
        /** The server took the yield on an off-track signal. */
        OFF_TRACK("off_track");

        private final String wireName;

        YieldReason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in a store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in a store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<YieldReason> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The summed predicted cost of an envelope task's envelope.
     *
     * @param tokens the summed {@code predicted_cost_tokens}
     * @param basis  whether the figure was calibrated
     * @since 0.1
     */
    public record PredictedCost(long tokens, Basis basis) {

        /** The basis of a predicted cost. */
        public enum Basis {
            /** A figure before any calibration. */
            UNCALIBRATED("uncalibrated"),
            /** A calibrated figure. */
            CALIBRATED("calibrated");

            private final String wireName;

            Basis(String wireName) {
                this.wireName = wireName;
            }

            /** @return the name of the value in a store */
            public String wireName() {
                return wireName;
            }

            /**
             * @param wireName the name of a value in a store
             * @return the value of that name; empty if no value has it
             */
            public static Optional<Basis> fromWireName(String wireName) {
                return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
            }
        }

        /**
         * @throws NullPointerException     if the basis is {@code null}
         * @throws IllegalArgumentException if the tokens are negative
         */
        public PredictedCost {
            Objects.requireNonNull(basis, "basis");
            if (tokens < 0) {
                throw new IllegalArgumentException("'predicted_cost.tokens' must not be negative: " + tokens);
            }
        }
    }

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a value breaks its form or the combination breaks a rule of the schema
     */
    public MetricsRow {
        requirePattern(queueTaskId, QUEUE_TASK_ID_PATTERN, "queue_task_id");
        requirePattern(role, RoleName.PATTERN, "role");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(causeClass, "cause_class");
        Objects.requireNonNull(spendClass, "spend_class");
        Objects.requireNonNull(population, "population");
        Objects.requireNonNull(usage, "usage");
        Objects.requireNonNull(recordedAt, "recorded_at");
        requireAttempt(attempt, causeClass);
        requireRefusedColumns(causeClass, jobId, generationId, harness, harnessVersion, model, form, durationBasis);
        Objects.requireNonNull(servedModels, "served_models");
        if (causeClass == CauseClass.REFUSED && !servedModels.isUnmeasured()) {
            throw new IllegalArgumentException("A task closed without an attempt records no served models");
        }
        requireOptionalPattern(jobId, JOB_ID_PATTERN, "job_id");
        requireOptionalPattern(generationId, JOB_ID_PATTERN, "generation_id");
        requireOptionalPattern(harness, HarnessId.PATTERN, "harness");
        requireOptionalPattern(stepId, null, "step_id");
        requireOptionalPattern(envelopeId, ENVELOPE_ID_PATTERN, "envelope_id");
        requireOptionalPattern(consultationOf, QUEUE_TASK_ID_PATTERN, "consultation_of");
        requireLength(harnessVersion, MAX_HARNESS_VERSION, "harness_version");
        requireLength(model, MAX_MODEL, "model");
        requireNonNegative(durationMs, "duration_ms");
        requireNonNegative(queuedMs, "queued_ms");
    }

    /** @return the total tokens of the row, empty where the store records {@code unmeasured} */
    public OptionalLong totalTokens() {
        return usage.totalTokens();
    }

    /** @return why a figure of the row is unmeasured, empty when every applicable figure is measured */
    public Optional<UnmeasuredReason> unmeasuredReason() {
        return Optional.ofNullable(usage.unmeasuredReason());
    }

    /**
     * @param queueTaskId    the queue task
     * @param role           the role
     * @param phase          the phase, or {@code null} outside a plan
     * @param outcome        the outcome of the task
     * @param spendClass     what it spent its tokens on
     * @param population     the population
     * @param recordedAt     the instant of the record
     * @return the row of a task closed without an attempt: every usage column unmeasured, no attempt and no worker
     */
    public static MetricsRow refused(String queueTaskId, String role, Phase phase, Outcome outcome,
            SpendClass spendClass, Population population, Instant recordedAt) {
        return MetricsRow.builder().queueTaskId(queueTaskId).role(role).phase(phase).outcome(outcome)
                .causeClass(CauseClass.REFUSED).spendClass(spendClass).population(population).usage(HarnessUsage.none())
                .servedModels(ServedModels.unmeasured())
                .recordedAt(recordedAt).build();
    }

    private static void requireAttempt(@Nullable Integer attempt, CauseClass causeClass) {
        if ((causeClass == CauseClass.REFUSED) != (attempt == null)) {
            throw new IllegalArgumentException("'attempt' is null exactly for a task closed without an attempt");
        }
        if (attempt != null && attempt < 1) {
            throw new IllegalArgumentException("'attempt' must be at least 1: " + attempt);
        }
    }

    private static void requireRefusedColumns(CauseClass causeClass, @Nullable String jobId,
            @Nullable String generationId, @Nullable String harness, @Nullable String harnessVersion,
            @Nullable String model, @Nullable Form form, @Nullable DurationBasis durationBasis) {
        if (causeClass != CauseClass.REFUSED) {
            if (jobId == null || generationId == null || harness == null || harnessVersion == null || model == null
                    || form == null || durationBasis == null) {
                throw new IllegalArgumentException(
                        "A row of an attempt carries its worker, harness, harness version, model, form and duration "
                                + "basis");
            }
        } else if (jobId != null || generationId != null || harness != null || harnessVersion != null || model != null
                || form != null || durationBasis != null) {
            throw new IllegalArgumentException(
                    "A task closed without an attempt carries no worker, harness, harness version, model, form or "
                            + "duration basis");
        }
    }

    private static void requirePattern(String value, Pattern pattern, String name) {
        Objects.requireNonNull(value, name);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' is not an identifier: %s".formatted(name, value));
        }
    }

    private static void requireOptionalPattern(@Nullable String value, @Nullable Pattern pattern, String name) {
        if (value == null) {
            return;
        }
        if (pattern == null) {
            if (value.isBlank()) {
                throw new IllegalArgumentException("'%s' must not be blank".formatted(name));
            }
            return;
        }
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' is not an identifier: %s".formatted(name, value));
        }
    }

    private static void requireLength(@Nullable String value, int max, String name) {
        if (value != null && value.length() > max) {
            throw new IllegalArgumentException("'%s' is longer than %d characters".formatted(name, max));
        }
    }

    private static void requireNonNegative(@Nullable Long value, String name) {
        if (value != null && value < 0) {
            throw new IllegalArgumentException("'%s' must not be negative: %d".formatted(name, value));
        }
    }
}
