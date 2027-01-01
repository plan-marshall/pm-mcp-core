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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.validation.SelfReviewSubmission.RoundOutcome;

/**
 * One line of a plan's {@code self-review-rounds.jsonl} (PM-IMPL-2, PM-WF-29): what one round of the pre-submission
 * self-review covered, what it found, and whether it closes the step.
 * <p>
 * The record keeps the outcomes apart. A round that was {@code not_covered} or {@code not_run} has a reason and no
 * verdict, so it never reads as clean, and only a full round without a blocking finding may close the step. The
 * detectors that examined a file are part of the record, because a clean verdict says nothing about a detector that is
 * not among them.
 *
 * @param round                   the number of the round in the plan, from 1
 * @param at                      when the round ended
 * @param scope                   whether it covered the whole change or a delta
 * @param base                    the plan's base commit, against which the hunks are measured in every round
 * @param headAtCompletion        the reviewed head
 * @param anchor                  the head a delta round starts from; {@code null} for a full round
 * @param outcome                 whether the change was reviewed
 * @param reason                  why it was not; {@code null} when it was
 * @param verdict                 the combined verdict of the review tasks; {@code null} unless the change was reviewed
 * @param mayClose                whether the round closes the step
 * @param domains                 the domains detected over the realized footprint
 * @param detectors               the detectors that examined a file
 * @param unapplicable            the detectors without a matching file
 * @param notScanned              the paths of the footprint no detector examined
 * @param uncoveredContentClasses the content classes no surfacer covers
 * @param unknownTargetClass      the defect class the outline names when no detector knows it; {@code null} otherwise
 * @param cohortSize              the candidates of the round
 * @param cohortSizeTotal         the candidates of all rounds up to this one
 * @param findings                the findings the round raised, with their sites
 * @param observedOutOfSurface    what the review saw outside the surface
 * @param consumersNotDerived     the changed symbols whose consumers could not be derived
 * @since 0.1
 */
@Builder(toBuilder = true)
public record SelfReviewRoundRecord(int round, Instant at, Scope scope, String base, String headAtCompletion,
@Nullable String anchor, Outcome outcome, @Nullable String reason, @Nullable RoundOutcome verdict, boolean mayClose,
List<String> domains, List<String> detectors, List<String> unapplicable, List<String> notScanned,
List<String> uncoveredContentClasses, @Nullable String unknownTargetClass, int cohortSize, int cohortSizeTotal,
List<Site> findings, List<String> observedOutOfSurface, int consumersNotDerived) {

    /** The format version of a round record that is read and written. */
    public static final int FORMAT_VERSION = 1;

    /** The longest note on something seen outside the surface, in characters. */
    public static final int MAX_NOTE = 1000;

    private static final Pattern REASON_FORM = Pattern.compile("[a-z][a-z0-9_]*");

    /** What a round covers. */
    public enum Scope {
        /** The whole change of the plan. */
        FULL("full"),
        /** What changed since the last reviewed round. */
        DELTA("delta");

        private final String wireName;

        Scope(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the store */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Scope> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** Whether a round reviewed the change; the values of {@code self_review} in the landing facts. */
    public enum Outcome {
        /**
         * A surfacer applied and every review task gave its verdict, or a task submitted findings, blocking or not, or
         * a blocking finding was raised.
         */
        REVIEWED("reviewed"),
        /** No surfacer of a detected domain examines a file of the change. */
        NOT_COVERED("not_covered"),
        /** No surfacer is registered for a detected domain, or a review task did not run. */
        NOT_RUN("not_run");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the store and in the landing facts */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a value in the store
         * @return the value of that name; empty if no value has it
         */
        public static Optional<Outcome> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * A finding with its site.
     *
     * @param findingId   the id of the finding in the ledger of the plan
     * @param path        the file it names; {@code null} for a finding on the change as a whole
     * @param line        the line it names; {@code null} for a finding on the whole file
     * @param selfSeeded  whether it stands on a line the fix of the previous round brought
     * @param repeatCount the earlier rounds with a finding at this path and line
     * @since 0.1
     */
    @Builder
    public record Site(String findingId, @Nullable String path, @Nullable Integer line, boolean selfSeeded,
    int repeatCount) {

        /**
         * @throws NullPointerException     if the id is {@code null}
         * @throws IllegalArgumentException if a text is empty, the line is below 1 or without a file, or the
         *                                  count is negative
         */
        public Site {
            requireNotEmpty(findingId, "finding_id");
            if (path != null) {
                requireNotEmpty(path, "path");
            }
            if (line != null && (path == null || line < 1)) {
                throw new IllegalArgumentException("a line stands in a file and starts at 1: " + line);
            }
            requireNotNegative(repeatCount, "repeat_count");
        }

        /** @return whether an earlier round had a finding here */
        public boolean repeatSite() {
            return repeatCount > 0;
        }
    }

    /**
     * Checks that the parts of the round fit each other.
     *
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a value breaks its form, or a round that was not reviewed or not full claims
     *                                  what only such a round has
     */
    public SelfReviewRoundRecord {
        if (round < 1) {
            throw new IllegalArgumentException("a round starts at 1: " + round);
        }
        Objects.requireNonNull(at, "at");
        Objects.requireNonNull(scope, "scope");
        requireCommit(Objects.requireNonNull(base, "base"), "base");
        requireCommit(Objects.requireNonNull(headAtCompletion, "headAtCompletion"), "head_at_completion");
        if ((scope == Scope.DELTA) != (anchor != null)) {
            throw new IllegalArgumentException("a delta round has an anchor and a full round has none");
        }
        if (anchor != null) {
            requireCommit(anchor, "anchor");
        }
        Objects.requireNonNull(outcome, "outcome");
        requireOutcome(outcome, reason, verdict);
        domains = names(domains, "domains");
        detectors = names(detectors, "detectors");
        unapplicable = names(unapplicable, "unapplicable");
        notScanned = names(notScanned, "not_scanned");
        uncoveredContentClasses = names(uncoveredContentClasses, "uncovered_content_classes");
        if (unknownTargetClass != null) {
            requireNotEmpty(unknownTargetClass, "unknown_target_class");
        }
        findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        observedOutOfSurface = names(observedOutOfSurface, "observed_out_of_surface");
        if (observedOutOfSurface.stream().anyMatch(note -> note.length() > MAX_NOTE)) {
            throw new IllegalArgumentException("a note outside the surface is at most %d characters"
                    .formatted(MAX_NOTE));
        }
        requireNotNegative(cohortSize, "cohort_size");
        requireNotNegative(consumersNotDerived, "consumers_not_derived");
        if (cohortSizeTotal < cohortSize) {
            throw new IllegalArgumentException("cohort_size_total holds the round itself: %d of %d"
                    .formatted(cohortSizeTotal, cohortSize));
        }
        if (verdict == RoundOutcome.FINDINGS && findings.isEmpty()) {
            throw new IllegalArgumentException("a round with the verdict findings names them");
        }
        if (mayClose != (scope == Scope.FULL && verdict != null && verdict.clean())) {
            throw new IllegalArgumentException("only a full round without a blocking finding closes the step");
        }
    }

    private static void requireOutcome(Outcome outcome, @Nullable String reason, @Nullable RoundOutcome verdict) {
        if ((outcome == Outcome.REVIEWED) != (verdict != null) || (outcome == Outcome.REVIEWED) != (reason == null)) {
            throw new IllegalArgumentException("a reviewed round has a verdict, every other round has a reason");
        }
        if (reason != null && !REASON_FORM.matcher(reason).matches()) {
            throw new IllegalArgumentException("not a reason: " + reason);
        }
    }

    private static void requireCommit(String value, String name) {
        if (!CommitIdFormat.isValid(value)) {
            throw new IllegalArgumentException("'%s' is no full commit id: %s".formatted(name, value));
        }
    }

    private static List<String> names(List<String> values, String name) {
        var copy = List.copyOf(Objects.requireNonNull(values, name));
        copy.forEach(value -> requireNotEmpty(value, name));
        return copy;
    }

    private static void requireNotEmpty(String value, String name) {
        if (Objects.requireNonNull(value, name).isEmpty()) {
            throw new IllegalArgumentException("'%s' of a self-review round is empty".formatted(name));
        }
    }

    private static void requireNotNegative(int value, String name) {
        if (value < 0) {
            throw new IllegalArgumentException("'%s' is not negative: %d".formatted(name, value));
        }
    }

    /** @return the findings of the round */
    public int findingsTotal() {
        return findings.size();
    }

    /** @return the findings on a line the fix of the previous round brought */
    public int findingsSelfSeeded() {
        return (int) findings.stream().filter(Site::selfSeeded).count();
    }

    /** @return the findings at a site an earlier round had a finding at */
    public int repeatSites() {
        return (int) findings.stream().filter(Site::repeatSite).count();
    }
}
