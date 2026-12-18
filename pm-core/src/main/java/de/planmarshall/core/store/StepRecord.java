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

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * One typed step record of the status document (Phase Workflows § Step Records, Re-Fire &amp; Loop-Back Rules;
 * {@code steps} of the workflow state store): the current outcome, the head it completed at, whether work was
 * performed, the landing delivery of {@code emit-landing}, the skip reason, the waiver reference, the skip basis of the
 * last currency decision, the assurance verdict and the one firing per entry of the step.
 * <p>
 * The member {@code steps} is typed over the existing status schema without a format change ({@code R13}); the compact
 * constructor enforces every closed value, pattern and bound of the schema, preserving the order of the firings.
 *
 * @param outcome          the current outcome; the last firing carries it while open
 * @param headAtCompletion the head at completion; {@code null} when the step completed without an anchor
 * @param workPerformed    whether the step's work performed a change; {@code null} when not recorded
 * @param landingDelivery  the read-back delivery of {@code emit-landing}; {@code null} for every other step
 * @param skipReason       the reason a skipped step carries; {@code null} otherwise
 * @param waiverRef        the waiver id of a waived step, {@code ^W-[0-9]+$}; {@code null} for every other outcome
 * @param skipBasis        the last verdict-currency decision; {@code null} before the first decision
 * @param assuranceVerdict the assurance verdict of a gate step; {@code null} when not recorded
 * @param firings          the firings of the step, at least one, in firing order
 * @since 0.1
 */
@Builder(toBuilder = true)
@With
public record StepRecord(Outcome outcome, @Nullable String headAtCompletion, @Nullable Boolean workPerformed,
@Nullable String landingDelivery, @Nullable String skipReason, @Nullable String waiverRef,
@Nullable SkipBasis skipBasis, @Nullable String assuranceVerdict, List<Firing> firings) {

    private static final Pattern HEAD = Pattern.compile("^[0-9a-f]{40}([0-9a-f]{24})?$");
    private static final Pattern WAIVER_REF = Pattern.compile("^W-[0-9]+$");
    private static final Set<String> LANDING_DELIVERIES = Set.of("verified", "incomplete", "failed", "pending");
    private static final Set<String> ASSURANCE_VERDICTS = Set.of("checked", "degraded", "not_reached", "never_performed",
            "attempted_over_empty_scope");
    private static final Set<String> VERDICT_NAMES = Set.of("CURRENT_SAME_HEAD", "PRESERVED_INPUTS_UNAFFECTED",
            "STALE_MISSING_ANCHOR", "STALE_REBASE_ADVANCED", "STALE_UNSCOPED_HEAD_CHANGE", "STALE_INPUTS_MODIFIED");

    /**
     * @throws NullPointerException     if a required component or element is {@code null}
     * @throws IllegalArgumentException if a closed value, a pattern or a bound lies outside the schema, or the firing
     *                                  list is empty
     */
    public StepRecord {
        Objects.requireNonNull(outcome, "outcome");
        if (headAtCompletion != null) {
            requireMatch(HEAD, headAtCompletion, "head_at_completion");
        }
        if (landingDelivery != null) {
            requireOneOf(LANDING_DELIVERIES, landingDelivery, "landing_delivery");
        }
        if (waiverRef != null) {
            requireMatch(WAIVER_REF, waiverRef, "waiver_ref");
        }
        if (outcome == Outcome.WAIVED && waiverRef == null) {
            throw new IllegalArgumentException("'waiver_ref' is required for a waived step");
        }
        if (outcome != Outcome.WAIVED && waiverRef != null) {
            throw new IllegalArgumentException("'waiver_ref' is kept for waived steps only");
        }
        if (assuranceVerdict != null) {
            requireOneOf(ASSURANCE_VERDICTS, assuranceVerdict, "assurance_verdict");
        }
        firings = List.copyOf(Objects.requireNonNull(firings, "firings"));
        if (firings.isEmpty()) {
            throw new IllegalArgumentException("'firings' must hold at least one firing");
        }
    }

    /** @return the last firing of the step, the current one; empty only for an impossible empty list */
    public Optional<Firing> currentFiring() {
        return firings.isEmpty() ? Optional.empty() : Optional.of(firings.get(firings.size() - 1));
    }

    /** @return whether the current firing is open with outcome {@code running} */
    public boolean openFiring() {
        return currentFiring().map(firing -> firing.outcome() == Firing.Outcome.RUNNING).orElse(false);
    }

    /** The closed outcomes of a step record (schema {@code steps.*.outcome}). */
    public enum Outcome {

        /** The step is unverified (schema {@code unverified}). */
        UNVERIFIED("unverified"),

        /** A firing is open. */
        RUNNING("running"),

        /** The step completed done. */
        DONE("done"),

        /** The step completed failed. */
        FAILED("failed"),

        /** The step completed skipped. */
        SKIPPED("skipped"),

        /** A remediation policy's waived terminal completed the step. */
        WAIVED("waived");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value in the store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the store
         * @return the outcome of that value; empty if none has it
         */
        public static Optional<Outcome> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * The last verdict-currency decision of the step (schema {@code steps.*.skip_basis}): the verdict, the recorded and
     * current heads, the count of changed paths and the changed paths that touched the inputs.
     *
     * @param verdict           the currency verdict name
     * @param hRec              the recorded head; {@code null} when no anchor was recorded
     * @param hCur              the current head
     * @param changedPathsCount the number of changed paths, at least 0
     * @param inputsTouched     the changed paths that touched the step's inputs
     * @since 0.1
     */
    @Builder
    public record SkipBasis(String verdict, @Nullable String hRec, String hCur, int changedPathsCount,
    List<String> inputsTouched) {

        /**
         * @throws NullPointerException     if a required component or element is {@code null}
         * @throws IllegalArgumentException if a closed value, a pattern or a bound lies outside the schema
         */
        public SkipBasis {
            requireOneOf(VERDICT_NAMES, Objects.requireNonNull(verdict, "verdict"), "verdict");
            if (hRec != null) {
                requireMatch(HEAD, hRec, "h_rec");
            }
            requireMatch(HEAD, Objects.requireNonNull(hCur, "h_cur"), "h_cur");
            if (changedPathsCount < 0) {
                throw new IllegalArgumentException(
                        "'changed_paths_count' must be at least 0: " + changedPathsCount);
            }
            inputsTouched = List.copyOf(Objects.requireNonNull(inputsTouched, "inputsTouched"));
        }
    }

    private static void requireOneOf(Set<String> allowed, String value, String name) {
        if (!allowed.contains(value)) {
            throw new IllegalArgumentException("'%s' has the undeclared value '%s'".formatted(name, value));
        }
    }

    private static void requireMatch(Pattern pattern, String value, String name) {
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' does not match %s: %s".formatted(name, pattern, value));
        }
    }
}
