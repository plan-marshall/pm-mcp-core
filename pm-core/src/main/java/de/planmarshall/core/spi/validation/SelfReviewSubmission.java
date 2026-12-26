/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi.validation;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.store.IntentRecord;

/**
 * The submission of the {@code review-requirement} task of {@code finalize.self-review} (Phase Workflows § Self-Review
 * Submission): one item per criterion {@code AC-<n>} of the intent record, the behaviours the change adds that no
 * criterion and no deliverable claims, and the conflicts the review found against the record. A submission that does
 * not fit the record is refused as its {@code invalid_link_args}, the detail naming the item.
 * <p>
 * The round outcome is derived from the submission: an {@code unmet} criterion, an unclaimed behaviour whose effect
 * blocks ({@link UnclaimedKind#blocking()}) or a conflict makes it {@code findings}; without one, a {@code not_verified} criterion makes it {@code clean_unverified}; otherwise
 * it is {@code clean}. The self-review round is clean only when both halves ({@code review-requirement} and
 * {@code review-code}) are, so the combination takes the weaker of the two outcomes and a {@code clean_unverified}
 * half never yields {@code clean}.
 *
 * @param criteria  one item per criterion {@code AC-<n>} of the record; required
 * @param unclaimed the behaviours no criterion claims; required, may be empty
 * @param conflicts the records the change works against; optional, {@code null} or empty states that none was found
 * @since 0.1
 */
public record SelfReviewSubmission(
@Nullable List<CriterionItem> criteria,
@Nullable List<UnclaimedItem> unclaimed,
@Nullable List<ConflictItem> conflicts) {

    /** The refusal code of a submission that does not fit the record. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /**
     * The reason of a criterion the review can read in two ways that the change treats differently; its text names both
     * readings and the one the change implements. It belongs to {@link CriterionResult#NOT_VERIFIED} alone: a
     * {@code met} or {@code unmet} item that gives it is refused.
     */
    public static final String TWO_READINGS = "two_readings";

    /** The reason at the start of a text, whatever its case, its quoting and the character between its two words. */
    private static final Pattern LEADING_TWO_READINGS =
            Pattern.compile("^[^\\p{Alnum}]*two[^\\p{Alnum}]readings(?![\\p{Alnum}_])", Pattern.CASE_INSENSITIVE);

    /** The verdict of one criterion. */
    public enum CriterionResult {
        /** The criterion holds; its item names the evidence. */
        MET("met"),
        /** The change misses the criterion; a finding. */
        UNMET("unmet"),
        /** The review could not judge the criterion; a non-blocking finding. */
        NOT_VERIFIED("not_verified");

        private final String wireName;

        CriterionResult(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the verdict in a submission */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One criterion's result.
     *
     * @param id       the criterion identifier {@code AC-<n>}
     * @param result   the verdict
     * @param evidence for {@code met}, what shows the criterion holds; ignored otherwise
     * @param reason   for {@code not_verified}, what the review could not check the criterion from, or
     *                 {@link #TWO_READINGS} naming both readings and the one the change implements; for {@code met}
     *                 and {@code unmet} it is ignored, except that {@link #TWO_READINGS} is refused there
     * @since 0.1
     */
    public record CriterionItem(String id, CriterionResult result, @Nullable String evidence,
    @Nullable String reason) {

        /**
         * @throws NullPointerException if {@code id} or {@code result} is {@code null}
         */
        @Builder
        public CriterionItem {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(result, "result");
        }
    }

    /**
     * The kind of the effect of an unclaimed behaviour, a closed set (Phase Workflows § Self-Review Submission,
     * {@code unclaimed}): the first three are findings, every other effect is listed in the pull-request body.
     *
     * @since 0.1
     */
    public enum UnclaimedKind {
        /** The behaviour deletes or rewrites existing data. */
        REWRITES_DATA("rewrites_data", true),
        /** The behaviour changes a default. */
        CHANGES_DEFAULT("changes_default", true),
        /** The behaviour changes what existing callers observe. */
        CHANGES_CALLERS("changes_callers", true),
        /** Every other effect: no finding, listed in the pull-request body. */
        OTHER("other", false);

        private final String wireName;
        private final boolean blocking;

        UnclaimedKind(String wireName, boolean blocking) {
            this.wireName = wireName;
            this.blocking = blocking;
        }

        /** @return the name of the kind in a submission */
        public String wireName() {
            return wireName;
        }

        /** @return whether a behaviour of this kind is a finding at its severity */
        public boolean blocking() {
            return blocking;
        }
    }

    /**
     * A behaviour the change adds that no criterion and no deliverable claims (Phase Workflows § Self-Review
     * Submission, {@code unclaimed}; Implementation watch {@code PM-WATCH-PHASE-112}).
     *
     * @param file     the file the behaviour lives in
     * @param effect   what the behaviour does
     * @param kind     the kind of that effect, which decides whether the behaviour is a finding
     * @param severity the severity of its effect, a value of the findings' enumeration
     * @since 0.1
     */
    public record UnclaimedItem(String file, String effect, @Nullable UnclaimedKind kind,
    @Nullable Severity severity) {

        /**
         * @throws NullPointerException if {@code file} or {@code effect} is {@code null}
         */
        @Builder
        public UnclaimedItem {
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(effect, "effect");
        }
    }

    /**
     * A record the change works against (Phase Workflows § Self-Review Submission, {@code conflicts}).
     *
     * @param item     the record: a constraint {@code CN-<n>}, a non-goal {@code NG-<n>}, a choice {@code DC-<n>} or an
     *                 own call by its decision-log record id {@code D-<n>}
     * @param against  what in the change works against it, with its file and line
     * @param severity the severity of the conflict, a value of the findings' enumeration
     * @since 0.1
     */
    public record ConflictItem(String item, String against, @Nullable Severity severity) {

        /**
         * @throws NullPointerException if {@code item} or {@code against} is {@code null}
         */
        public ConflictItem {
            Objects.requireNonNull(item, "item");
            Objects.requireNonNull(against, "against");
        }
    }

    /** The outcome of a self-review round, derived from its submission. */
    public enum RoundOutcome {
        /** Every criterion is {@code met}, no conflict was submitted and no unclaimed behaviour blocks. */
        CLEAN("clean"),
        /** No finding, at least one {@code not_verified} criterion: a non-blocking finding. */
        CLEAN_UNVERIFIED("clean_unverified"),
        /** At least one finding: the round is not clean and blocks. */
        FINDINGS("findings");

        private final String wireName;

        RoundOutcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the outcome in a submission */
        public String wireName() {
            return wireName;
        }

        /** @return whether the round continues like a clean round; only {@link #CLEAN} is reported as clean */
        public boolean clean() {
            return this != FINDINGS;
        }

        /**
         * @param other the outcome of the other half of the round
         * @return the weaker of this outcome and the other
         */
        public RoundOutcome combine(RoundOutcome other) {
            return compareTo(other) >= 0 ? this : other;
        }
    }

    /** The outcome of a submission. */
    public sealed interface Outcome permits Accepted, Refused {
    }

    /**
     * The submission fits the record, with the round outcome it derives.
     *
     * @param outcome the round outcome
     * @since 0.1
     */
    public record Accepted(RoundOutcome outcome) implements Outcome {

        /**
         * @throws NullPointerException if the outcome is {@code null}
         */
        public Accepted {
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /**
     * The submission cannot be read against the record; its {@link #INVALID_LINK_ARGS} detail names the item.
     *
     * @param detail the reason, naming the item
     * @since 0.1
     */
    public record Refused(String detail) implements Outcome {

        /**
         * @throws NullPointerException if the detail is {@code null}
         */
        public Refused {
            Objects.requireNonNull(detail, "detail");
        }

        /** @return the refusal code of the submission */
        public String code() {
            return INVALID_LINK_ARGS;
        }
    }

    /**
     * @throws NullPointerException if a list holds a {@code null} element
     */
    public SelfReviewSubmission {
        criteria = criteria == null ? null : List.copyOf(criteria);
        unclaimed = unclaimed == null ? null : List.copyOf(unclaimed);
        conflicts = conflicts == null ? null : List.copyOf(conflicts);
    }

    /**
     * @return the round outcome derived from this submission; meaningful only for a submission {@link #validate}
     *         accepts, because an absent list is refused there
     */
    private RoundOutcome outcome() {
        if (hasFinding()) {
            return RoundOutcome.FINDINGS;
        }
        return hasNotVerified() ? RoundOutcome.CLEAN_UNVERIFIED : RoundOutcome.CLEAN;
    }

    /**
     * Checks a submission against the record and derives the round's outcome.
     *
     * @param submission  the submitted criteria, unclaimed behaviours and conflicts
     * @param intentRecord the record the plan carries
     * @param ownCallIds  the decision-log record ids ({@code D-<n>}) of the plan's own calls; empty until the plan
     *                    records own calls
     * @return the accepted round outcome, or the refusal naming the item
     */
    public static Outcome validate(SelfReviewSubmission submission, IntentRecord intentRecord,
            Set<String> ownCallIds) {
        Objects.requireNonNull(submission, "submission");
        Objects.requireNonNull(intentRecord, "intentRecord");
        Objects.requireNonNull(ownCallIds, "ownCallIds");
        var criteriaRefusal = criteriaRefusal(submission.criteria(), intentRecord);
        if (criteriaRefusal.isPresent()) {
            return new Refused(criteriaRefusal.get());
        }
        if (submission.unclaimed() == null) {
            return new Refused(
                    "the self-review has no unclaimed list: an empty list states that none was found");
        }
        var unclaimedRefusal = unclaimedRefusal(submission.unclaimed());
        if (unclaimedRefusal.isPresent()) {
            return new Refused(unclaimedRefusal.get());
        }
        var conflictsRefusal = conflictsRefusal(submission.conflicts(), intentRecord, ownCallIds);
        if (conflictsRefusal.isPresent()) {
            return new Refused(conflictsRefusal.get());
        }
        return new Accepted(submission.outcome());
    }

    /**
     * @return the unclaimed behaviours that are no finding, in the order of the submission: the pull-request body lists
     *         them, so that none disappears
     */
    public List<UnclaimedItem> listedUnclaimed() {
        return unclaimed == null ? List.of()
                : unclaimed.stream().filter(item -> item.kind() == UnclaimedKind.OTHER).toList();
    }

    private boolean hasFinding() {
        if (unclaimed != null && unclaimed.stream().map(UnclaimedItem::kind)
                .anyMatch(kind -> kind == null || kind.blocking())) {
            return true;
        }
        if (conflicts != null && !conflicts.isEmpty()) {
            return true;
        }
        return criteria != null
                && criteria.stream().anyMatch(item -> item.result() == CriterionResult.UNMET);
    }

    private boolean hasNotVerified() {
        return criteria != null
                && criteria.stream().anyMatch(item -> item.result() == CriterionResult.NOT_VERIFIED);
    }

    private static Optional<String> criteriaRefusal(@Nullable List<CriterionItem> items,
            IntentRecord intentRecord) {
        if (items == null) {
            return Optional.of("the self-review has no criteria: one item per criterion is required");
        }
        var expected = intentRecord.criteria().stream().map(IntentRecord.Criterion::id).toList();
        var seen = new LinkedHashSet<String>();
        for (var item : items) {
            if (!seen.add(item.id())) {
                return Optional.of("the criterion '%s' is judged more than once".formatted(item.id()));
            }
            if (!expected.contains(item.id())) {
                return Optional.of("the criterion result names '%s', which is no criterion of the record"
                        .formatted(item.id()));
            }
            var resultRefusal = criterionResultRefusal(item);
            if (resultRefusal.isPresent()) {
                return resultRefusal;
            }
        }
        for (var id : expected) {
            if (!seen.contains(id)) {
                return Optional.of("the self-review omits the criterion '%s'".formatted(id));
            }
        }
        return Optional.empty();
    }

    private static Optional<String> criterionResultRefusal(CriterionItem item) {
        if (item.result() != CriterionResult.NOT_VERIFIED && namesTwoReadings(item.reason())) {
            return Optional.of("the criterion '%s' is '%s' with the reason '%s', which is 'not_verified' alone"
                    .formatted(item.id(), item.result().wireName(), TWO_READINGS));
        }
        return switch (item.result()) {
            case MET -> blank(item.evidence())
                    ? Optional.of("the criterion '%s' is 'met' and names its evidence".formatted(item.id()))
                    : Optional.empty();
            case NOT_VERIFIED -> blank(item.reason())
                    ? Optional.of("the criterion '%s' is 'not_verified' and names its reason"
                    .formatted(item.id()))
                    : Optional.empty();
            case UNMET -> Optional.empty();
        };
    }

    /** Whether a reason starts with {@link #TWO_READINGS}, in any case, quoted or not, alone or followed by its text. */
    private static boolean namesTwoReadings(@Nullable String reason) {
        return reason != null && LEADING_TWO_READINGS.matcher(reason).find();
    }

    private static Optional<String> unclaimedRefusal(List<UnclaimedItem> items) {
        for (var item : items) {
            if (blank(item.file())) {
                return Optional.of("an unclaimed behaviour names no file");
            }
            if (blank(item.effect())) {
                return Optional.of("the unclaimed behaviour '%s' names no effect".formatted(item.file()));
            }
            if (item.kind() == null) {
                return Optional.of("the unclaimed behaviour '%s' names no kind of its effect".formatted(item.file()));
            }
            if (item.severity() == null) {
                return Optional.of("the unclaimed behaviour '%s' names no severity".formatted(item.file()));
            }
        }
        return Optional.empty();
    }

    private static Optional<String> conflictsRefusal(@Nullable List<ConflictItem> items,
            IntentRecord intentRecord, Set<String> ownCallIds) {
        if (items == null) {
            return Optional.empty();
        }
        for (var item : items) {
            if (blank(item.item())) {
                return Optional.of("a conflict names no record");
            }
            if (!held(item.item(), intentRecord, ownCallIds)) {
                return Optional.of("the conflict names '%s', which the records do not hold"
                        .formatted(item.item()));
            }
            if (blank(item.against())) {
                return Optional.of("the conflict against '%s' names no change".formatted(item.item()));
            }
            if (item.severity() == null) {
                return Optional.of("the conflict against '%s' names no severity".formatted(item.item()));
            }
        }
        return Optional.empty();
    }

    private static boolean held(String item, IntentRecord intentRecord, Set<String> ownCallIds) {
        if (ownCallIds.contains(item)) {
            return true;
        }
        return isConflictRecord(item) && intentRecord.holds(item);
    }

    private static boolean isConflictRecord(String item) {
        return item.startsWith("CN-") || item.startsWith("NG-") || item.startsWith("DC-");
    }

    private static boolean blank(@Nullable String value) {
        return value == null || value.isBlank();
    }
}
