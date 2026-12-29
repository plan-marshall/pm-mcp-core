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

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.EffectiveRecord;
import de.planmarshall.core.findings.Disposition;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.findings.ReviewParticipationRecord.RosterProvenance;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.TransmitOutcome;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.store.WaiverRecord;

/**
 * The two fail-closed predicates of the Pre-Merge Review Barrier (Phase Workflows § Two Fail-Closed Barrier
 * Predicates): Predicate 1, zero unhandled findings, and Predicate 2, required-bot review participation on the current
 * {@code HEAD}.
 * <p>
 * Both decisions are pure: findings, participation records, waivers, the head and the evaluation instant enter as
 * values. A findings store that cannot be evaluated is {@link Verdict#INDETERMINATE}, neither a pass nor a waivable
 * failure. The landing figures count every finding per {@link Resolution} with stated zeros and list the late
 * {@code ACCEPT} findings filed or answered after the last evaluation.
 *
 * @since 0.1
 */
@UtilityClass
public class BarrierPredicates {

    /** The finding sources whose every finding falls under Predicate 1. */
    public static final Set<FindingSourceKind> BARRIER_SOURCES = Set.of(FindingSourceKind.REVIEW,
            FindingSourceKind.ANALYSIS);

    /** The name of Predicate 1 as the barrier facts and the remediation route carry it. */
    public static final String FINDINGS_UNTRIAGED = "findings_untriaged";

    /** The name of Predicate 2 as the barrier facts and the remediation route carry it. */
    public static final String EVIDENCE_MISSING = "evidence_missing";

    private static final Set<FindingStatus> TERMINAL_STATUSES = EnumSet.of(FindingStatus.TRIAGED_FIX,
            FindingStatus.TRIAGED_DISMISS, FindingStatus.TRIAGED_ACCEPT, FindingStatus.RESOLVED);

    private static final Set<Disposition> TERMINAL_DISPOSITIONS = EnumSet.of(Disposition.FIX, Disposition.SUPPRESS,
            Disposition.ACCEPT);

    private static final String FINDING_FIELD = "finding";
    private static final String FINDING_ID_FIELD = "findingId";
    private static final String REASON_FIELD = "reason";

    /** The three-valued verdict of a predicate. */
    public enum Verdict {
        /** The predicate holds. */
        SATISFIED("satisfied"),
        /** The predicate fails on the evaluated values. */
        UNSATISFIED("unsatisfied"),
        /** The store or read could not be evaluated; neither a pass nor a waivable failure. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        Verdict(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the verdict */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The findings store as the predicate reads it: evaluated findings, or the reason it cannot be evaluated.
     */
    public sealed interface FindingsRead permits EvaluatedFindings, IndeterminateFindings {
    }

    /**
     * An evaluated findings store.
     *
     * @param findings the findings of the store
     */
    public record EvaluatedFindings(List<Finding> findings) implements FindingsRead {

        /**
         * @throws NullPointerException if the list or an element is {@code null}
         */
        public EvaluatedFindings {
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
            findings.forEach(finding -> Objects.requireNonNull(finding, FINDING_FIELD));
        }
    }

    /**
     * A findings store that could not be evaluated.
     *
     * @param reason the reason the store could not be read
     */
    public record IndeterminateFindings(String reason) implements FindingsRead {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public IndeterminateFindings {
            Objects.requireNonNull(reason, REASON_FIELD);
            if (reason.isBlank()) {
                throw new IllegalArgumentException("an indeterminate findings read names its reason");
            }
        }
    }

    /**
     * One unhandled finding as the barrier facts list it: its id, its source, its severity, its age and the failing
     * predicate, never a count alone.
     *
     * @param findingId        the id of the finding
     * @param source           the source of the finding
     * @param provider         the provider the finding names: the analysis provider of an {@code analysis} finding, the
     *                         forge of a {@code review} finding; {@code null} for another source
     * @param severity         the severity of the finding
     * @param age              the time between the filing of the finding and the evaluation
     * @param failingPredicate the failing predicate, {@value #FINDINGS_UNTRIAGED}
     * @param reason           why the finding was not handled
     */
    @Builder
    public record UnhandledFinding(String findingId, String source, @Nullable String provider, Severity severity,
    Duration age, String failingPredicate, String reason) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public UnhandledFinding {
            Objects.requireNonNull(findingId, FINDING_ID_FIELD);
            Objects.requireNonNull(source, "source");
            Objects.requireNonNull(severity, "severity");
            Objects.requireNonNull(age, "age");
            Objects.requireNonNull(failingPredicate, "failingPredicate");
            Objects.requireNonNull(reason, REASON_FIELD);
        }
    }

    /**
     * A finding admitted by a {@code findings:<class>} waiver or, for an {@code analysis} finding, by the
     * {@code findings:<provider>} waiver of its provider.
     *
     * @param findingId the id of the finding
     * @param waiverId  the id of the waiver that admitted it
     * @param gate      the gate of the waiver
     */
    public record CoveredFinding(String findingId, String waiverId, String gate) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public CoveredFinding {
            Objects.requireNonNull(findingId, FINDING_ID_FIELD);
            Objects.requireNonNull(waiverId, "waiverId");
            Objects.requireNonNull(gate, "gate");
        }
    }

    /**
     * One {@code ACCEPT} filed or answered after the last evaluation, surfaced with its resolution and rationale.
     *
     * @param findingId  the id of the finding
     * @param resolution the server-written resolution
     * @param disposition the triage disposition, {@code ACCEPT}
     * @param rationale  the rationale of the disposition; {@code null} when none is recorded
     * @param createdAt  the instant the finding was filed
     * @param updatedAt  the instant of the last change; {@code null} when none is recorded
     */
    @Builder
    public record LateAccept(String findingId, Resolution resolution, Disposition disposition,
    @Nullable String rationale, Instant createdAt, @Nullable Instant updatedAt) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public LateAccept {
            Objects.requireNonNull(findingId, FINDING_ID_FIELD);
            Objects.requireNonNull(resolution, "resolution");
            Objects.requireNonNull(disposition, "disposition");
            Objects.requireNonNull(createdAt, "createdAt");
        }
    }

    /**
     * The result of Predicate 1: the verdict, the unhandled facts, the waiver coverage, the landing figures per
     * resolution and the late {@code ACCEPT} findings.
     *
     * @param verdict              the predicate verdict
     * @param indeterminateReason  the reason the store could not be evaluated; {@code null} unless indeterminate
     * @param unhandled            the unhandled findings, in the order of the store
     * @param coveredByWaiver      the findings admitted by a waiver, in the order of the store
     * @param resolutionCounts     every {@link Resolution} member tallied, with stated zeros
     * @param lateAccepts          the late {@code ACCEPT} findings
     */
    @Builder
    public record Result(Verdict verdict, @Nullable String indeterminateReason, List<UnhandledFinding> unhandled,
    List<CoveredFinding> coveredByWaiver, Map<Resolution, Integer> resolutionCounts, List<LateAccept> lateAccepts) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Result {
            Objects.requireNonNull(verdict, "verdict");
            unhandled = List.copyOf(Objects.requireNonNull(unhandled, "unhandled"));
            coveredByWaiver = List.copyOf(Objects.requireNonNull(coveredByWaiver, "coveredByWaiver"));
            var counts = new EnumMap<Resolution, Integer>(Resolution.class);
            counts.putAll(Objects.requireNonNull(resolutionCounts, "resolutionCounts"));
            resolutionCounts = Collections.unmodifiableMap(counts);
            lateAccepts = List.copyOf(Objects.requireNonNull(lateAccepts, "lateAccepts"));
        }

        /** @return whether Predicate 1 holds */
        public boolean satisfied() {
            return verdict == Verdict.SATISFIED;
        }
    }

    /** The team setting {@code review.currency} of the review currency test. */
    public enum ReviewCurrency {
        /** The covered commit must equal {@code HEAD}. */
        EXACT_SHA("exact_sha"),
        /** The covered commit equals {@code HEAD}, or carrier-less evidence is later than the last push. */
        AFTER_LAST_PUSH("after_last_push");

        private final String wireName;

        ReviewCurrency(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the setting */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a setting value
         * @return the currency of that name; empty if no value has it
         */
        public static Optional<ReviewCurrency> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /** The registry member {@code reviewed_sha_carrier} of a required bot. */
    public enum ReviewedShaCarrier {
        /** The provider's structured commit id. */
        STRUCTURED("structured"),
        /** The registry's {@code reviewed_sha_pattern} in the body. */
        BODY_PATTERN("body_pattern"),
        /** The bot carries no reviewed commit. */
        NONE("none");

        private final String wireName;

        ReviewedShaCarrier(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the carrier */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a carrier value
         * @return the carrier of that name; empty if no value has it
         */
        public static Optional<ReviewedShaCarrier> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
        }
    }

    /**
     * One required bot of the roster with its registered identity.
     *
     * @param botKind            the review-bot registry key
     * @param authorLogin        the registered {@code author_login} the reviewer login must equal
     * @param reviewedShaCarrier the registered {@code reviewed_sha_carrier}
     */
    public record RequiredBot(String botKind, String authorLogin, ReviewedShaCarrier reviewedShaCarrier) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the bot kind or the login is blank
         */
        public RequiredBot {
            Objects.requireNonNull(botKind, "botKind");
            Objects.requireNonNull(authorLogin, "authorLogin");
            Objects.requireNonNull(reviewedShaCarrier, "reviewedShaCarrier");
            if (botKind.isBlank() || authorLogin.isBlank()) {
                throw new IllegalArgumentException("a required bot names its kind and author login");
            }
        }

        /**
         * Reads the required bot from an effective review-bot registry record.
         *
         * @param botKind the review-bot registry key
         * @param botKind         the review-bot registry key
         * @param effectiveRecord the effective record
         * @return the required bot
         * @throws IllegalArgumentException if the record lacks {@code author_login} or a known
         *                                  {@code reviewed_sha_carrier}
         */
        public static RequiredBot fromEffectiveRecord(String botKind, EffectiveRecord effectiveRecord) {
            Objects.requireNonNull(effectiveRecord, "effectiveRecord");
            var authorLogin = Optional.ofNullable(effectiveRecord.members().get("author_login")).flatMap(JsonNode::text)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "the review-bot record " + botKind + " names no author_login"));
            var carrier = Optional.ofNullable(effectiveRecord.members().get("reviewed_sha_carrier"))
                    .flatMap(JsonNode::text)
                    .flatMap(ReviewedShaCarrier::fromWireName)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "the review-bot record " + botKind + " names no reviewed_sha_carrier"));
            return new RequiredBot(botKind, authorLogin, carrier);
        }
    }

    /**
     * The required-bot roster with the team's answer provenance.
     *
     * @param bots       the required bots
     * @param provenance whether the team answered the roster question
     */
    public record RequiredRoster(List<RequiredBot> bots, RosterProvenance provenance) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public RequiredRoster {
            bots = List.copyOf(Objects.requireNonNull(bots, "bots"));
            Objects.requireNonNull(provenance, "provenance");
        }
    }

    /**
     * The {@code review_state} the merge record carries: {@code reviewed}, {@code vacuous} or
     * {@code unreviewed_by_waiver}, the last with the waiver id and the commit no review covered.
     *
     * @param kind               which review state
     * @param waiverId           the review waiver that admitted the merge; {@code null} unless unreviewed by waiver
     * @param uncoveredCommitSha the commit no review covered; {@code null} unless unreviewed by waiver
     */
    public record ReviewState(Kind kind, @Nullable String waiverId, @Nullable String uncoveredCommitSha) {

        /** The closed values of {@code review_state}. */
        public enum Kind {
            /** Every required bot satisfied Predicate 2. */
            REVIEWED("reviewed"),
            /** The answered required-bot roster is empty. */
            VACUOUS("vacuous"),
            /** The merge proceeded under a consumed review waiver. */
            UNREVIEWED_BY_WAIVER("unreviewed_by_waiver");

            private final String wireName;

            Kind(String wireName) {
                this.wireName = wireName;
            }

            /** @return the wire name of the state */
            public String wireName() {
                return wireName;
            }
        }

        /**
         * @throws NullPointerException     if the kind is {@code null}
         * @throws IllegalArgumentException if the waiver id and uncovered commit are not both set exactly for
         *                                  {@link Kind#UNREVIEWED_BY_WAIVER}
         */
        public ReviewState {
            Objects.requireNonNull(kind, "kind");
            var unreviewed = kind == Kind.UNREVIEWED_BY_WAIVER;
            var bothSet = waiverId != null && uncoveredCommitSha != null;
            var neitherSet = waiverId == null && uncoveredCommitSha == null;
            if (unreviewed ? !bothSet : !neitherSet) {
                throw new IllegalArgumentException(
                        "the waiver id and uncovered commit are set exactly for unreviewed_by_waiver");
            }
            if (unreviewed && (waiverId.isBlank() || uncoveredCommitSha.isBlank())) {
                throw new IllegalArgumentException(
                        "the waiver id and uncovered commit of an unreviewed merge are not blank");
            }
        }

        /** @return the reviewed state */
        public static ReviewState reviewed() {
            return new ReviewState(Kind.REVIEWED, null, null);
        }

        /** @return the vacuous state */
        public static ReviewState vacuous() {
            return new ReviewState(Kind.VACUOUS, null, null);
        }

        /**
         * @param waiverId           the review waiver that admitted the merge
         * @param uncoveredCommitSha the commit no review covered
         * @return the unreviewed-by-waiver state
         */
        public static ReviewState unreviewedByWaiver(String waiverId, String uncoveredCommitSha) {
            return new ReviewState(Kind.UNREVIEWED_BY_WAIVER, waiverId, uncoveredCommitSha);
        }
    }

    /**
     * One required bot that failed Predicate 2.
     *
     * @param botKind the review-bot registry key
     * @param reason  why the bot did not satisfy the predicate
     */
    public record MissingBot(String botKind, String reason) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public MissingBot {
            Objects.requireNonNull(botKind, "botKind");
            Objects.requireNonNull(reason, REASON_FIELD);
        }
    }

    /** The outcome of Predicate 2. */
    public sealed interface ParticipationOutcome
            permits ParticipationSatisfied, ParticipationMissing, ParticipationUnestablished {

        /** @return whether Predicate 2 holds */
        boolean satisfied();
    }

    /**
     * Predicate 2 holds for a non-empty required set.
     *
     * @param reviewState the review state, {@code reviewed}
     */
    public record ParticipationSatisfied(ReviewState reviewState) implements ParticipationOutcome {

        /**
         * @throws NullPointerException if the review state is {@code null}
         */
        public ParticipationSatisfied {
            Objects.requireNonNull(reviewState, "reviewState");
        }

        @Override
        public boolean satisfied() {
            return true;
        }
    }

    /**
     * Predicate 2 fails on missing review evidence of a non-empty required set.
     *
     * @param missing the required bots without qualifying participation
     */
    public record ParticipationMissing(List<MissingBot> missing) implements ParticipationOutcome {

        /**
         * @throws NullPointerException if the list or an element is {@code null}
         */
        public ParticipationMissing {
            missing = List.copyOf(Objects.requireNonNull(missing, "missing"));
            missing.forEach(bot -> Objects.requireNonNull(bot, "bot"));
        }

        @Override
        public boolean satisfied() {
            return false;
        }
    }

    /** Predicate 2 fails because the required-bot roster question was never answered. */
    public record ParticipationUnestablished() implements ParticipationOutcome {

        @Override
        public boolean satisfied() {
            return false;
        }
    }

    /**
     * Evaluates Predicate 2: every required bot has a participation record of state {@code participated} or
     * {@code participated_but_empty} whose {@code reviewer_login} equals the registered {@code author_login} and that
     * passes the review currency test for the head. A SHA match without an author match never satisfies. The records
     * are those of the evaluated pull request; records of more than one pull request are refused, and only records of
     * the highest round in the set count, so a later round's refusal supersedes an earlier round's participation.
     *
     * @param required       the required-bot roster with its answer provenance
     * @param records        the participation records of the evaluated pull request
     * @param head           the current {@code HEAD}
     * @param currency       the team's review-currency setting
     * @param branchPushedAt the instant of the branch's last push; {@code null} when none is recorded
     * @return the outcome, satisfied as {@code reviewed} or {@code vacuous}, or the missing bots
     * @throws IllegalArgumentException if the records belong to more than one pull request
     */
    public static ParticipationOutcome botParticipation(RequiredRoster required,
            List<ReviewParticipationRecord> records, String head, ReviewCurrency currency,
            @Nullable Instant branchPushedAt) {
        Objects.requireNonNull(required, "required");
        Objects.requireNonNull(records, "records");
        Objects.requireNonNull(head, "head");
        Objects.requireNonNull(currency, "currency");
        if (required.bots().isEmpty()) {
            if (required.provenance() == RosterProvenance.ANSWERED) {
                return new ParticipationSatisfied(ReviewState.vacuous());
            }
            return new ParticipationUnestablished();
        }
        var current = currentRecords(records);
        var missing = new ArrayList<MissingBot>();
        for (var bot : required.bots()) {
            if (!hasQualifyingRecord(bot, current, head, currency, branchPushedAt)) {
                missing.add(new MissingBot(bot.botKind(), missingReason(bot, current)));
            }
        }
        if (missing.isEmpty()) {
            return new ParticipationSatisfied(ReviewState.reviewed());
        }
        return new ParticipationMissing(missing);
    }

    /**
     * Folds the participation lines to the current record of each {@code (pr_number, round, bot_kind)} key: the last
     * readable line of the key supersedes the earlier lines. Only the records of the highest round in the set remain;
     * records of more than one pull request are refused.
     */
    private static List<ReviewParticipationRecord> currentRecords(List<ReviewParticipationRecord> records) {
        var byKey = new LinkedHashMap<String, ReviewParticipationRecord>();
        var prNumber = -1;
        var currentRound = 0;
        for (var participation : records) {
            Objects.requireNonNull(participation, "participation");
            if (prNumber < 0) {
                prNumber = participation.prNumber();
            } else if (prNumber != participation.prNumber()) {
                throw new IllegalArgumentException(
                        "participation records must belong to one pull request");
            }
            currentRound = Math.max(currentRound, participation.round());
            byKey.put(participation.prNumber() + ":" + participation.round() + ":" + participation.botKind(),
                    participation);
        }
        var current = new ArrayList<ReviewParticipationRecord>();
        for (var participation : byKey.values()) {
            if (participation.round() == currentRound) {
                current.add(participation);
            }
        }
        return List.copyOf(current);
    }

    private static boolean hasQualifyingRecord(RequiredBot bot, List<ReviewParticipationRecord> records, String head,
            ReviewCurrency currency, @Nullable Instant branchPushedAt) {
        for (var participation : records) {
            if (Objects.equals(participation.botKind(), bot.botKind())
                    && Objects.equals(participation.reviewerLogin(), bot.authorLogin())
                    && isParticipating(participation)
                    && currencyPasses(participation, bot.reviewedShaCarrier(), head, currency, branchPushedAt)) {
                return true;
            }
        }
        return false;
    }

    private static String missingReason(RequiredBot bot, List<ReviewParticipationRecord> records) {
        var forBot = records.stream()
                .filter(participation -> Objects.equals(participation.botKind(), bot.botKind())).toList();
        if (forBot.isEmpty()) {
            return "no_record";
        }
        var participating = forBot.stream().filter(BarrierPredicates::isParticipating).toList();
        if (participating.isEmpty()) {
            return "state:" + forBot.getFirst().state().wireName();
        }
        var sameAuthor = participating.stream()
                .filter(participation -> Objects.equals(participation.reviewerLogin(), bot.authorLogin())).toList();
        if (sameAuthor.isEmpty()) {
            return "author_mismatch";
        }
        return "stale_evidence";
    }

    private static boolean isParticipating(ReviewParticipationRecord participation) {
        return participation.state() == ReviewParticipationRecord.State.PARTICIPATED
                || participation.state() == ReviewParticipationRecord.State.PARTICIPATED_BUT_EMPTY;
    }

    private static boolean currencyPasses(ReviewParticipationRecord participation, ReviewedShaCarrier carrier,
            String head, ReviewCurrency currency, @Nullable Instant branchPushedAt) {
        var covered = participation.coveredCommitSha();
        if (covered != null) {
            return covered.equals(head);
        }
        if (currency == ReviewCurrency.EXACT_SHA || carrier != ReviewedShaCarrier.NONE) {
            return false;
        }
        if (branchPushedAt == null || participation.evidence() == null) {
            return false;
        }
        return participation.evidence().createdAt().isAfter(branchPushedAt);
    }

    /**
     * Evaluates Predicate 1 over the findings store without the late-accept boundary.
     *
     * @param findings    the evaluated findings or the indeterminate store
     * @param waivers     the waiver log lines of the plan
     * @param evaluatedAt the instant of the evaluation, for the age of each unhandled finding
     * @return the predicate result
     */
    public static Result unhandledFindings(FindingsRead findings, List<WaiverRecord> waivers, Instant evaluatedAt) {
        return unhandledFindings(findings, waivers, evaluatedAt, null);
    }

    /**
     * Evaluates Predicate 1 over the findings store.
     *
     * @param findings         the evaluated findings or the indeterminate store
     * @param waivers          the waiver log lines of the plan
     * @param evaluatedAt      the instant of the evaluation, for the age of each unhandled finding
     * @param lastEvaluatedAt  the instant of the last evaluation, for the late-accept figures; {@code null} when none
     * @return the predicate result
     */
    public static Result unhandledFindings(FindingsRead findings, List<WaiverRecord> waivers, Instant evaluatedAt,
            @Nullable Instant lastEvaluatedAt) {
        Objects.requireNonNull(findings, "findings");
        Objects.requireNonNull(waivers, "waivers");
        Objects.requireNonNull(evaluatedAt, "evaluatedAt");
        if (findings instanceof IndeterminateFindings(var reason)) {
            return Result.builder().verdict(Verdict.INDETERMINATE)
                    .indeterminateReason(reason).unhandled(List.of()).coveredByWaiver(List.of())
                    .resolutionCounts(statedZeros()).lateAccepts(List.of()).build();
        }
        var evaluated = (EvaluatedFindings) findings;
        var counts = new EnumMap<Resolution, Integer>(Resolution.class);
        for (var resolution : Resolution.values()) {
            counts.put(resolution, 0);
        }
        var lateAccepts = new ArrayList<LateAccept>();
        var unhandled = new ArrayList<UnhandledFinding>();
        var covered = new ArrayList<CoveredFinding>();
        var currentWaivers = currentMetWaivers(waivers);
        for (var finding : evaluated.findings()) {
            counts.merge(finding.resolution(), 1, Integer::sum);
            if (isLateAccept(finding, lastEvaluatedAt)) {
                lateAccepts.add(new LateAccept(finding.findingId(), finding.resolution(), finding.disposition(),
                        finding.dispositionRationale(), finding.createdAt(), finding.updatedAt()));
            }
            classifyFinding(finding, currentWaivers, evaluatedAt, covered, unhandled);
        }
        var verdict = unhandled.isEmpty() ? Verdict.SATISFIED : Verdict.UNSATISFIED;
        return Result.builder().verdict(verdict).indeterminateReason(null).unhandled(unhandled)
                .coveredByWaiver(covered).resolutionCounts(counts).lateAccepts(lateAccepts).build();
    }

    private static void classifyFinding(Finding finding, List<WaiverRecord> currentWaivers, Instant evaluatedAt,
            List<CoveredFinding> covered, List<UnhandledFinding> unhandled) {
        if (!isConsidered(finding)) {
            return;
        }
        var reason = unhandledReason(finding);
        if (reason == null) {
            return;
        }
        var waiver = coveringWaiver(finding, currentWaivers);
        if (waiver.isPresent()) {
            var covering = waiver.get();
            covered.add(new CoveredFinding(finding.findingId(), covering.waiverId(), covering.gate()));
            return;
        }
        unhandled.add(new UnhandledFinding(finding.findingId(), finding.source().wireName(), finding.provider(),
                finding.severity(), ageOf(finding, evaluatedAt), FINDINGS_UNTRIAGED, reason));
    }

    /**
     * Evaluates Predicate 1 over a list of findings.
     *
     * @param findings    the findings of the store
     * @param waivers     the waiver log lines of the plan
     * @param evaluatedAt the instant of the evaluation, for the age of each unhandled finding
     * @return the predicate result
     */
    public static Result unhandledFindings(List<Finding> findings, List<WaiverRecord> waivers, Instant evaluatedAt) {
        return unhandledFindings(new EvaluatedFindings(findings), waivers, evaluatedAt, null);
    }

    /**
     * Returns whether a finding falls under Predicate 1: every finding of a barrier source and every blocking finding
     * of any source.
     *
     * @param finding the finding
     * @return whether Predicate 1 evaluates the finding
     */
    public static boolean isConsidered(Finding finding) {
        Objects.requireNonNull(finding, FINDING_FIELD);
        return BARRIER_SOURCES.contains(finding.source()) || finding.blocking();
    }

    /**
     * Returns whether a finding is a security finding, for which no finding waiver exists.
     *
     * @param finding the finding
     * @return whether the source is {@code security_audit} or the type is {@code security_guard_removed}
     */
    public static boolean isSecurityFinding(Finding finding) {
        Objects.requireNonNull(finding, FINDING_FIELD);
        return finding.source() == FindingSourceKind.SECURITY_AUDIT
                || finding.findingType() == FindingType.SECURITY_GUARD_REMOVED;
    }

    private static @Nullable String unhandledReason(Finding finding) {
        var dispositionTerminal = finding.disposition() != null
                && TERMINAL_DISPOSITIONS.contains(finding.disposition())
                && TERMINAL_STATUSES.contains(finding.status());
        if (!dispositionTerminal) {
            return "no_terminal_disposition";
        }
        if (finding.resolution() == Resolution.PENDING) {
            return "resolution_pending";
        }
        if (finding.providerRef() != null && finding.transmitOutcome() != TransmitOutcome.SENT) {
            return "response_not_transmitted";
        }
        return null;
    }

    private static boolean isLateAccept(Finding finding, @Nullable Instant lastEvaluatedAt) {
        if (lastEvaluatedAt == null || finding.disposition() != Disposition.ACCEPT) {
            return false;
        }
        var filedLate = finding.createdAt().isAfter(lastEvaluatedAt);
        var answeredLate = finding.updatedAt() != null && finding.updatedAt().isAfter(lastEvaluatedAt);
        return filedLate || answeredLate;
    }

    private static Duration ageOf(Finding finding, Instant evaluatedAt) {
        var age = Duration.between(finding.createdAt(), evaluatedAt);
        return age.isNegative() ? Duration.ZERO : age;
    }

    /** Folds the waiver log lines to the current state of each waiver and keeps the current {@code met} ones. */
    private static List<WaiverRecord> currentMetWaivers(List<WaiverRecord> waivers) {
        var current = new LinkedHashMap<String, WaiverRecord>();
        for (var waiver : waivers) {
            Objects.requireNonNull(waiver, "waiver");
            current.put(waiver.waiverId(), waiver);
        }
        var met = new ArrayList<WaiverRecord>();
        for (var waiver : current.values()) {
            if (waiver.event() == WaiverRecord.Event.WAIVED && waiver.mode() == WaiverRecord.Mode.MET) {
                met.add(waiver);
            }
        }
        return met;
    }

    private static Optional<WaiverRecord> coveringWaiver(Finding finding, List<WaiverRecord> currentMet) {
        if (isSecurityFinding(finding)) {
            return Optional.empty();
        }
        var bySource = "findings:" + finding.source().wireName();
        for (var waiver : currentMet) {
            var gate = waiver.gate();
            if (gate == null) {
                continue;
            }
            if (gate.equals(bySource)) {
                return Optional.of(waiver);
            }
            if (finding.source() == FindingSourceKind.ANALYSIS && gate.equals("findings:" + finding.provider())) {
                return Optional.of(waiver);
            }
        }
        return Optional.empty();
    }

    private static Map<Resolution, Integer> statedZeros() {
        var counts = new EnumMap<Resolution, Integer>(Resolution.class);
        for (var resolution : Resolution.values()) {
            counts.put(resolution, 0);
        }
        return counts;
    }
}
