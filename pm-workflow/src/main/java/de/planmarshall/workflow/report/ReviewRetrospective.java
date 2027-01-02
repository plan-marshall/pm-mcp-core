/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.Share;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportReviews;
import de.planmarshall.core.store.ReportReviews.Bypass;
import de.planmarshall.core.store.ReportReviews.BypassKind;
import de.planmarshall.core.store.ReportReviews.Deficit;
import de.planmarshall.core.store.ReportReviews.GateVerdict;
import de.planmarshall.core.store.ReportReviews.Participation;
import de.planmarshall.core.store.ReportReviews.PlanRow;
import de.planmarshall.core.store.ReportReviews.PullRequestRow;
import de.planmarshall.core.store.ReportReviews.Reviewed;
import de.planmarshall.core.store.ReportReviews.ReviewedTree;
import de.planmarshall.core.store.ReportReviews.ReviewerRow;
import de.planmarshall.core.store.WaiverConsumptionRecord;

/**
 * The review section of the quality report (PM-WF-30, Phase Workflows § Review Retrospective): how the reviewers of the
 * enabled roster did over every pull request of a plan, whether the gates saw the reviewed tree, and how a pull request
 * was merged that a required reviewer had not reviewed.
 */
@UtilityClass
class ReviewRetrospective {

    /** Why a plan has no review section. */
    static final String NO_PULL_REQUEST = "no_pull_request";

    /** The reason of a rate whose records contradict each other. */
    static final String CONTRADICTING = "contradicting_records";

    private static final String WAIVED_GATE = "review_evidence";
    private static final Set<State> REVIEWED = Set.of(State.PARTICIPATED, State.PARTICIPATED_BUT_EMPTY,
            State.PARTICIPATED_STALE);
    private static final Set<State> COUNTED = Set.of(State.PARTICIPATED, State.PARTICIPATED_BUT_EMPTY);
    private static final Set<State> TURNED_AWAY = Set.of(State.REFUSED, State.DECLINED);

    /**
     * The reviews of one plan.
     *
     * @param isLedgerRead whether the findings ledger could be read
     * @param plan         its verdict
     * @param pullRequests a row per pull request
     * @param reviewers    a row per reviewer of the roster
     * @param escapes      per reviewer and version, its findings an earlier gate could see
     * @param notEscapes   per reviewer and version, its findings that were released
     * @param versions     the reviewers of the roster, each in every version it had
     */
    @Builder
    record Part(boolean isLedgerRead, PlanRow plan, List<PullRequestRow> pullRequests, List<ReviewerRow> reviewers,
    List<Share> escapes, List<Share> notEscapes, List<String> versions) {
    }

    /** @return why the plan has no review section; empty when it has one */
    static Optional<String> missing(QualityInputs inputs) {
        var reading = inputs.reviews().pullRequests();
        if (reading.content() == null) {
            return Optional.of(Objects.requireNonNullElse(reading.missing(), NO_PULL_REQUEST));
        }
        if (reading.partial()) {
            return Optional.of(Objects.requireNonNullElse(reading.partialReason(), NO_PULL_REQUEST));
        }
        if (reading.content().isEmpty()) {
            return Optional.of(NO_PULL_REQUEST);
        }
        return Optional.empty();
    }

    /** @return the reviews of the plan; empty for a plan without a pull request */
    static Optional<Part> examine(ReportWindow window, QualityInputs inputs) {
        var reading = inputs.reviews().pullRequests();
        var requests = reading.orElse(List.of());
        if (reading.partial() || requests.isEmpty()) {
            return Optional.empty();
        }
        var enabled = enabled(inputs);
        var reviewers = enabled.stream().map(bot -> reviewer(bot, inputs)).toList();
        var plan = plan(window, inputs, enabled);
        var hasRoster = knownRoster(inputs).isPresent();
        return Optional.of(Part.builder().isLedgerRead(inputs.findings().complete()).plan(plan)
                .pullRequests(requests.stream().map(request -> pullRequest(request, inputs)).toList())
                .reviewers(reviewers).escapes(hasRoster ? escapes(enabled, inputs, plan.gateVerdict())
                : withoutRoster(inputs))
                .notEscapes(hasRoster ? shares(enabled, inputs, QualityChain::isReleased)
                        : withoutRoster(inputs))
                .versions(enabled.stream().flatMap(bot -> versions(bot, reviews(bot, inputs), findings(bot, inputs),
                        inputs).stream().map(version -> bot + "@" + version)).toList()).build());
    }

    /** Without a roster nobody knows whose findings to look at. */
    private static List<Share> unestablished(String reason) {
        return QualityChain.withheld(0, reason);
    }

    /** The reason a figure over no readable roster states. */
    private static List<Share> withoutRoster(QualityInputs inputs) {
        var reading = inputs.reviews().roster();
        var reason = reading.content() == null ? reading.missing() : reading.partialReason();
        return unestablished(Objects.requireNonNullElse(reason, Deficit.UNESTABLISHED.wireName()));
    }

    /**
     * The findings of the reviewers that were not released. Whether an earlier gate could see the defect is recorded
     * nowhere, so this is an upper bound; where no gate saw the reviewed tree it says nothing and is withheld.
     */
    private static List<Share> escapes(List<String> enabled, QualityInputs inputs, GateVerdict gates) {
        var escapes = shares(enabled, inputs, finding -> !QualityChain.isReleased(finding));
        if (gates == GateVerdict.SUBSTANTIATED) {
            return escapes;
        }
        return escapes.isEmpty() ? QualityChain.withheld(0, gates.wireName())
                : escapes.stream().map(share -> new Share(share.producer(), share.version(),
                ReportCount.withheld(share.count().population(), gates.wireName()))).toList();
    }

    private static List<String> enabled(QualityInputs inputs) {
        return knownRoster(inputs).map(QualityInputs.Roster::enabled).orElse(List.of());
    }

    private static Optional<QualityInputs.Roster> knownRoster(QualityInputs inputs) {
        var reading = inputs.reviews().roster();
        var roster = reading.content();
        return roster == null || reading.partial() || !roster.asked() ? Optional.empty() : Optional.of(roster);
    }

    private static List<ReviewParticipationRecord> participation(QualityInputs inputs) {
        return inputs.reviews().participation().orElse(List.of());
    }

    private static List<ReviewParticipationRecord> freshReviews(String bot, QualityInputs inputs) {
        return reviews(bot, inputs).stream().filter(each -> COUNTED.contains(each.state())).toList();
    }

    /** The participations in which a reviewer reviewed. */
    static List<ReviewParticipationRecord> reviews(QualityInputs inputs) {
        return participation(inputs).stream().filter(each -> REVIEWED.contains(each.state())).toList();
    }

    /** When a review was made: a stale one was made before the push after which it was seen, so its evidence says. */
    static Instant reviewedAt(ReviewParticipationRecord review) {
        var evidence = review.evidence();
        return review.state() == State.PARTICIPATED_STALE && evidence != null ? evidence.createdAt()
                : review.observedAt();
    }

    private static List<ReviewParticipationRecord> reviews(String bot, QualityInputs inputs) {
        return reviews(inputs).stream().filter(each -> each.botKind().equals(bot)).toList();
    }

    private static List<Finding> findings(String bot, QualityInputs inputs) {
        return inputs.findings().orElse(List.of()).stream()
                .filter(each -> each.source() == FindingSourceKind.REVIEW && bot.equals(each.botKind())).toList();
    }

    private static PlanRow plan(ReportWindow window, QualityInputs inputs, List<String> enabled) {
        var merged = inputs.reviews().pullRequests().orElse(List.of()).stream()
                .filter(request -> request.mergedHead() != null).map(QualityInputs.PullRequest::number).toList();
        var reviewed = enabled.stream().filter(bot -> !freshReviews(bot, inputs).isEmpty()).toList();
        var reviewedForDeficit = merged.isEmpty() ? reviewed : reviewed.stream()
                .filter(bot -> freshReviews(bot, inputs).stream().anyMatch(review -> merged.contains(review.prNumber())))
                .toList();
        return PlanRow.builder().planId(inputs.planId()).deficit(deficit(inputs, reviewedForDeficit))
                .actionable(actionable(inputs, enabled)).coverage(coverage(inputs, enabled, reviewed))
                .gateVerdict(gates(window, inputs)).build();
    }

    /** The findings to act on, over the reviewers that reviewed; apart for each version of a reviewer. */
    private static ReportCount actionable(QualityInputs inputs, List<String> enabled) {
        Predicate<Finding> isActionable = finding -> !QualityChain.isReleased(finding);
        return total(enabled.stream().flatMap(bot -> {
            var reviews = reviews(bot, inputs);
            var findings = findings(bot, inputs).stream().filter(isActionable).toList();
            return versions(bot, reviews, findings, inputs).stream().map(version -> {
                var found = found(bot, version, reviews, findings, inputs);
                var value = Objects.requireNonNullElse(found.value(), 0L);
                return new Share(bot, version, found.state() == ReportCount.State.MEASURED
                        ? ReportCount.measured(value, 1, ZeroReason.FIRED)
                        : ReportCount.floor(value, Math.min(found.population(), 1)));
            });
        }).toList(), inputs);
    }

    /** The sum over reviewers and their versions; without any, a lower bound while a store is unread. */
    private static ReportCount total(List<Share> shares, QualityInputs inputs) {
        var participation = inputs.reviews().participation();
        var isRead = inputs.findings().complete() && participation.complete();
        return shares.isEmpty() && !isRead ? ReportCount.floor(0, 0) : ReportCount.sumByProducer(shares);
    }

    private static Deficit deficit(QualityInputs inputs, List<String> reviewed) {
        var participation = inputs.reviews().participation();
        var rosterReading = inputs.reviews().roster();
        if (!participation.complete() || !rosterReading.complete()
                || !inputs.reviews().pullRequests().complete()) {
            return Deficit.UNASSESSABLE;
        }
        var roster = rosterReading.content();
        if (!roster.asked()) {
            return Deficit.UNESTABLISHED;
        }
        if (roster.required().isEmpty()) {
            return Deficit.VACUOUS;
        }
        return roster.required().stream().anyMatch(reviewed::contains) ? Deficit.CLEAN : Deficit.REQUIRED_ABSENT;
    }

    private static ReportCount coverage(QualityInputs inputs, List<String> enabled, List<String> reviewed) {
        var participation = inputs.reviews().participation();
        var read = participation.complete() ? 1 : 0;
        var rosterReading = inputs.reviews().roster();
        var roster = rosterReading.content();
        if (roster == null || rosterReading.partial()) {
            var reason = roster == null ? rosterReading.missing() : rosterReading.partialReason();
            return ReportCount.withheld(0, Objects.requireNonNull(reason)).over(read, 1);
        }
        if (!roster.asked()) {
            return ReportCount.withheld(0, Deficit.UNESTABLISHED.wireName()).over(read, 1);
        }
        if (enabled.isEmpty()) {
            return ReportCount.withheld(0, Deficit.VACUOUS.wireName()).over(read, 1);
        }
        if (participation.partial()) {
            return ReportCount.withheld(0, Objects.requireNonNull(participation.partialReason())).over(read, 1);
        }
        return ReportCount.measured(reviewed.size(), enabled.size(), ZeroReason.STARVED).over(read, 1);
    }

    /**
     * Whether the gates before the review ran on one commit, and after the last loop-back: a gate that ran in the
     * newest iteration did. Steps after the gates fire in that iteration too, so no instant is compared. A gate that
     * does not say on which commit it ran leaves the verdict open, as long as another one does.
     */
    private static GateVerdict gates(ReportWindow window, QualityInputs inputs) {
        var records = inputs.steps().content();
        if (records == null || inputs.steps().partial()) {
            return GateVerdict.TREE_UNSUBSTANTIATED;
        }
        var gates = window.filing().stream().filter(step -> step.headDependent() && window.isBeforeReview(step))
                .map(step -> QualityChain.lastRun(step.name(), inputs)).flatMap(Optional::stream).toList();
        var heads = gates.stream().map(Firing::headAtCompletion).filter(Objects::nonNull).toList();
        if (heads.isEmpty()) {
            return GateVerdict.NO_GATE;
        }
        var iteration = records.values().stream().flatMap(step -> step.firings().stream())
                .mapToLong(Firing::loopBackIteration).max().orElse(0);
        if (gates.stream().allMatch(gate -> gate.loopBackIteration() < iteration)) {
            return GateVerdict.REVIEWED_TREE_NOT_COVERED;
        }
        return heads.size() == gates.size() && Set.copyOf(heads).size() == 1 ? GateVerdict.SUBSTANTIATED
                : GateVerdict.TREE_UNSUBSTANTIATED;
    }

    private static PullRequestRow pullRequest(QualityInputs.PullRequest request, QualityInputs inputs) {
        var records = participation(inputs).stream().filter(each -> each.prNumber() == request.number()).toList();
        var reviews = records.stream().filter(each -> REVIEWED.contains(each.state()))
                .sorted(Comparator.comparingInt(ReviewParticipationRecord::round)
                        .thenComparing(ReviewParticipationRecord::botKind)).toList();
        return PullRequestRow.builder().planId(inputs.planId()).prNumber(request.number())
                .reviewedTree(reviewedTree(request.mergedHead(), reviews, inputs.reviews().participation()))
                .reviews(reviews.stream().map(each -> new Reviewed(each.round(), each.botKind(),
                        each.coveredCommitSha())).toList())
                .mergedHead(request.mergedHead()).bypasses(bypasses(request, records, inputs)).build();
    }

    private static ReviewedTree reviewedTree(@Nullable String merged, List<ReviewParticipationRecord> reviews,
            StoreReading<List<ReviewParticipationRecord>> participation) {
        if (merged == null) {
            return ReviewedTree.NOT_MERGED;
        }
        if (reviews.stream().anyMatch(review -> covers(review, merged))) {
            return ReviewedTree.CURRENT;
        }
        if (participation.partial()) {
            return ReviewedTree.UNESTABLISHED;
        }
        var isOpen = reviews.stream().anyMatch(review -> mayCover(review, merged))
                || reviews.stream().allMatch(review -> review.coveredCommitSha() == null);
        return isOpen ? ReviewedTree.UNESTABLISHED : ReviewedTree.STALE;
    }

    /** The required reviewers without a review of the merged head; none can be told while a record is unread. */
    private static List<Bypass> bypasses(QualityInputs.PullRequest request, List<ReviewParticipationRecord> records,
            QualityInputs inputs) {
        var merged = request.mergedHead();
        var roster = knownRoster(inputs).orElse(null);
        var participation = inputs.reviews().participation();
        var waivers = inputs.reviews().waivers();
        if (merged == null || roster == null || !participation.complete() || !waivers.complete()
                || !inputs.reviews().pullRequests().complete()) {
            return List.of();
        }
        return roster.required().stream().sorted()
                .filter(bot -> records.stream().filter(each -> each.botKind().equals(bot)).noneMatch(each ->
                        covers(each, merged) || request.byFinalize() && mayCover(each, merged)))
                .map(bot -> bypass(bot, request, records, waiver(bot, merged, inputs))).toList();
    }

    private static boolean covers(ReviewParticipationRecord review, String merged) {
        return REVIEWED.contains(review.state()) && merged.equals(review.coveredCommitSha());
    }

    /**
     * Whether a review that names no commit was seen at the merged head. That does not show what it covers. The barrier
     * of the finalize phase judged it by the time of the last push, which is not recorded, so its merge is no bypass.
     */
    private static boolean mayCover(ReviewParticipationRecord review, String merged) {
        return review.coveredCommitSha() == null && REVIEWED.contains(review.state())
                && review.state() != State.PARTICIPATED_STALE && review.headAtObservation().equals(merged);
    }

    private static Optional<WaiverConsumptionRecord> waiver(String bot, String merged, QualityInputs inputs) {
        return inputs.reviews().waivers().orElse(List.of()).stream().filter(waiver -> waiver.headSha().equals(merged))
                .filter(waiver -> WAIVED_GATE.equals(waiver.gate()) || waiver.gate().equals(WAIVED_GATE + ":" + bot))
                .findFirst();
    }

    private static Bypass bypass(String bot, QualityInputs.PullRequest request,
            List<ReviewParticipationRecord> records, Optional<WaiverConsumptionRecord> waiver) {
        if (waiver.isPresent()) {
            return new Bypass(bot, BypassKind.UNREVIEWED_BY_WAIVER, waiver.get().waiverId());
        }
        if (!request.byFinalize()) {
            return new Bypass(bot, BypassKind.MERGED_OUTSIDE_FINALIZE, null);
        }
        var isTurnedAway = records.stream().filter(each -> each.botKind().equals(bot))
                .max(Comparator.comparing(ReviewParticipationRecord::observedAt))
                .filter(last -> TURNED_AWAY.contains(last.state())).isPresent();
        return new Bypass(bot, isTurnedAway ? BypassKind.REFUSAL_MISREAD : BypassKind.BARRIER_SKIPPED, null);
    }

    private static ReviewerRow reviewer(String bot, QualityInputs inputs) {
        var reviews = reviews(bot, inputs);
        var findings = findings(bot, inputs);
        var versions = versions(bot, reviews, findings, inputs);
        var findingsReading = inputs.findings();
        var isRead = findingsReading.complete() && inputs.reviews().participation().complete();
        Map<String, Set<String>> ofFindings = isRead ? contradictions(bot, reviews, findings, inputs) : Map.of();
        var isUnfounded = isRead && findings.isEmpty()
                && reviews.stream().anyMatch(review -> review.state() == State.PARTICIPATED);
        var participated = findings.isEmpty() ? Participation.REVIEWED_SILENT : Participation.MEASURED;
        var cannotTellSilence = findingsReading.content() == null
                || findingsReading.partial() && findings.isEmpty();
        return ReviewerRow.builder().planId(inputs.planId()).botKind(bot)
                .required(knownRoster(inputs).map(roster -> roster.required().contains(bot)).orElse(false))
                .participation(reviews.isEmpty() || cannotTellSilence ? Participation.UNMEASURABLE : participated)
                .pullRequests(reviews.stream().map(ReviewParticipationRecord::prNumber).distinct().sorted().toList())
                .findings(total(versions.stream()
                        .map(version -> new Share(bot, version, found(bot, version, reviews, findings, inputs)))
                        .toList(), inputs))
                .falsePositives(isUnfounded ? ReportCount.withheld(0, CONTRADICTING).over(1, 1)
                        : falsePositives(bot, ofFindings.keySet(), inputs))
                .contradictions(isUnfounded ? List.of("review_without_findings")
                        : ofFindings.values().stream().flatMap(Set::stream).distinct().sorted().toList())
                .build();
    }

    private static Set<String> versions(String bot, List<ReviewParticipationRecord> reviews, List<Finding> findings,
            QualityInputs inputs) {
        return new TreeSet<>(Stream.concat(reviews.stream().map(ReviewRetrospective::reviewedAt),
                findings.stream().map(Finding::createdAt)).map(at -> inputs.versionAt(bot, at)).toList());
    }

    private static ReportCount found(String bot, String version, List<ReviewParticipationRecord> reviews,
            List<Finding> findings, QualityInputs inputs) {
        Predicate<Instant> isOfVersion = at -> inputs.versionAt(bot, at).equals(version);
        var population = reviews.stream().map(ReviewRetrospective::reviewedAt).filter(isOfVersion).count();
        var value = findings.stream().map(Finding::createdAt).filter(isOfVersion).count();
        var count = !inputs.findings().complete() || population == 0 ? ReportCount.floor(value, population)
                : ReportCount.measured(value, population, ZeroReason.FIRED);
        return lowerBound(count, inputs);
    }

    /** A figure over a store read in part is a lower bound. */
    private static ReportCount lowerBound(ReportCount count, QualityInputs inputs) {
        var partial = inputs.reviews().participation().partial() || inputs.findings().partial();
        if (!partial || count.state() != ReportCount.State.MEASURED) {
            return count;
        }
        return ReportCount.floor(Objects.requireNonNullElse(count.value(), 0L), count.population()).toBuilder()
                .storesReached(count.storesReached()).storesExpected(count.storesExpected()).build();
    }

    /** The rejected findings of a reviewer; a version without one says nothing while its records contradict. */
    private static ReportCount falsePositives(String bot, Set<String> contradicting, QualityInputs inputs) {
        var shares = shares(List.of(bot), inputs, finding -> finding.resolution() == Resolution.REJECTED).stream()
                .map(share -> !contradicting.contains(share.version())
                        || !Objects.equals(share.count().value(), 0L) ? share
                        : new Share(bot, share.version(), ReportCount.withheld(share.count().population(),
                        CONTRADICTING))).toList();
        return ReportCount.sumByProducer(shares).over(inputs.findings().complete() ? 1 : 0, 1);
    }

    /** What does not fit between the findings of a reviewer and its reviews, per version that made the finding. */
    private static Map<String, Set<String>> contradictions(String bot, List<ReviewParticipationRecord> reviews,
            List<Finding> findings, QualityInputs inputs) {
        var found = new TreeMap<String, Set<String>>();
        findings.forEach(finding -> contradiction(finding, reviews).ifPresent(code -> found.computeIfAbsent(
                inputs.versionAt(bot, finding.createdAt()), _ -> new TreeSet<>()).add(code)));
        return found;
    }

    /**
     * What does not fit between a finding and the reviews that can have made it: those of the pull request it names,
     * else all of its reviewer, without those that name another commit than the finding. A review that was not empty
     * can have made it, also when an empty one followed.
     */
    private static Optional<String> contradiction(Finding finding, List<ReviewParticipationRecord> reviews) {
        var ref = finding.providerRef();
        var request = ref == null ? null : ref.prNumber();
        var ofRequest = request == null ? reviews
                : reviews.stream().filter(review -> Objects.equals(review.prNumber(), request)).toList();
        if (ofRequest.isEmpty()) {
            return Optional.of("findings_without_review");
        }
        var commit = finding.reviewedCommitSha();
        var states = ofRequest.stream().filter(review -> commit == null || review.coveredCommitSha() == null
                || commit.equals(review.coveredCommitSha())).map(ReviewParticipationRecord::state).toList();
        return !states.isEmpty() && states.stream().allMatch(state -> state == State.PARTICIPATED_BUT_EMPTY)
                ? Optional.of("empty_review_with_findings") : Optional.empty();
    }

    /** The findings of each reviewer a condition holds for over all its findings, per version of the reviewer. */
    private static List<Share> shares(List<String> bots, QualityInputs inputs, Predicate<Finding> matching) {
        var shares = new ArrayList<Share>();
        for (var bot : bots) {
            var findings = findings(bot, inputs);
            for (var version : versions(bot, List.of(), findings, inputs)) {
                var own = findings.stream().filter(each -> inputs.versionAt(bot, each.createdAt()).equals(version))
                        .toList();
                shares.add(new Share(bot, version, lowerBound(ReportCount.measured(
                        own.stream().filter(matching).count(), own.size(), ZeroReason.FIRED), inputs)));
            }
        }
        return shares;
    }

    /**
     * The section over the reviews of all plans that have any.
     *
     * @param parts  the reviews of those plans
     * @param unread how many plans may have reviews that could not be read; every figure is a lower bound then
     */
    static Optional<ReportReviews> derive(List<Part> parts, int unread) {
        if (parts.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(ReportReviews.builder().plans(parts.stream().map(Part::plan).toList())
                .pullRequests(parts.stream().flatMap(part -> part.pullRequests().stream()).toList())
                .reviewers(parts.stream().flatMap(part -> part.reviewers().stream()).toList())
                .coverage(withUnread(ReportCount.sum(parts.stream().map(part -> part.plan().coverage()).toList()),
                        unread)).gateEscapes(withUnread(figure(parts, Part::escapes), unread))
                .notEscapes(withUnread(figure(parts, Part::notEscapes), unread)).build());
    }

    private static ReportCount withUnread(ReportCount figure, int unread) {
        return unread == 0 ? figure : figure.over(Objects.requireNonNullElse(figure.storesReached(), 0),
                Objects.requireNonNullElse(figure.storesExpected(), 0) + unread);
    }

    /** A figure over the findings of all plans, each plan with its one ledger. */
    private static ReportCount figure(List<Part> parts, Function<Part, List<Share>> shares) {
        return ReportCount.sumByProducer(parts.stream().flatMap(part -> shares.apply(part).stream()).toList())
                .over((int) parts.stream().filter(Part::isLedgerRead).count(), parts.size());
    }
}
