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

import static de.planmarshall.workflow.report.QualityFixtures.AUTOMATIC_REVIEW;
import static de.planmarshall.workflow.report.QualityFixtures.BOT;
import static de.planmarshall.workflow.report.QualityFixtures.GATE;
import static de.planmarshall.workflow.report.QualityFixtures.OTHER_BOT;
import static de.planmarshall.workflow.report.QualityFixtures.SELF_REVIEW;
import static de.planmarshall.workflow.report.QualityFixtures.START;
import static de.planmarshall.workflow.report.QualityFixtures.engine;
import static de.planmarshall.workflow.report.QualityFixtures.finding;
import static de.planmarshall.workflow.report.QualityFixtures.firing;
import static de.planmarshall.workflow.report.QualityFixtures.plan;
import static de.planmarshall.workflow.report.QualityFixtures.resolved;
import static de.planmarshall.workflow.report.QualityFixtures.review;
import static de.planmarshall.workflow.report.QualityFixtures.reviewed;
import static de.planmarshall.workflow.report.QualityFixtures.sha;
import static de.planmarshall.workflow.report.QualityFixtures.withFindings;
import static de.planmarshall.workflow.report.QualityFixtures.withStep;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.QualityReportRecord.Missing;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportReviews;
import de.planmarshall.core.store.ReportReviews.Bypass;
import de.planmarshall.core.store.ReportReviews.BypassKind;
import de.planmarshall.core.store.ReportReviews.Deficit;
import de.planmarshall.core.store.ReportReviews.GateVerdict;
import de.planmarshall.core.store.ReportReviews.Participation;
import de.planmarshall.core.store.ReportReviews.Reviewed;
import de.planmarshall.core.store.ReportReviews.ReviewedTree;
import de.planmarshall.core.store.WaiverConsumptionRecord;
import de.planmarshall.workflow.report.QualityInputs.ProducerVersion;
import de.planmarshall.workflow.report.QualityInputs.PullRequest;
import de.planmarshall.workflow.report.QualityInputs.Roster;

/**
 * The review section of the report (PM-WF-30, Phase Workflows § Review Retrospective). The verdicts and the classes of
 * a bypass are contract words of the report.
 */
@EnableGeneratorController
@DisplayName("The review section")
class ReviewRetrospectiveTest {

    private static final Roster ROSTER = new Roster(true, Set.of(BOT), Set.of(OTHER_BOT));

    private QualityInputs plan;
    private String merged;

    @BeforeEach
    void createPlan() {
        plan = plan();
        merged = sha();
    }

    private static ReportReviews section(QualityInputs inputs) {
        return engine().report(inputs).reviewRetrospective();
    }

    private ReportReviews section(@Nullable Roster roster, ReviewParticipationRecord... records) {
        return section(reviewed(plan, roster, List.of(new PullRequest(1, merged, true)), records));
    }

    private static Deficit deficit(ReportReviews section) {
        return section.plans().getFirst().deficit();
    }

    @Test
    @DisplayName("tells an empty roster from one nobody asked for, and a missing required review from a missing record")
    void deficits() {
        var unread = plan.toBuilder().reviews(new QualityInputs.Reviews(StoreReading.read(ROSTER),
                StoreReading.missing("unreadable"), StoreReading.read(List.of(new PullRequest(1, merged, true))),
                StoreReading.read(List.of()))).build();
        var absentLog = QualityFixtures.withReviews(plan, StoreReading.read(ROSTER), StoreReading.missing("absent"),
                StoreReading.read(List.of(new PullRequest(1, merged, true))), StoreReading.read(List.of()));
        var emptyLog = QualityFixtures.withReviews(plan, StoreReading.read(ROSTER), StoreReading.read(List.of()),
                StoreReading.read(List.of(new PullRequest(1, merged, true))), StoreReading.read(List.of()));
        var unreadRoster = QualityFixtures.withReviews(plan, StoreReading.missing("no_roster"),
                StoreReading.read(List.of()), StoreReading.read(List.of(new PullRequest(1, merged, true))),
                StoreReading.read(List.of()));

        assertAll(() -> assertEquals(Deficit.VACUOUS, deficit(section(new Roster(true, Set.of(), Set.of()))),
                        "the team requires no reviewer"),
                () -> assertEquals(Deficit.UNESTABLISHED, deficit(section((Roster) null)),
                        "nobody was asked for a review"),
                () -> assertEquals(Deficit.REQUIRED_ABSENT,
                        deficit(section(ROSTER, review(1, OTHER_BOT, State.PARTICIPATED, merged))),
                        "an optional reviewer does not stand in"),
                () -> assertEquals(Deficit.CLEAN,
                        deficit(section(ROSTER, review(1, BOT, State.PARTICIPATED_BUT_EMPTY, merged))),
                        "an empty review is one"),
                () -> assertEquals(Deficit.UNASSESSABLE, deficit(section(unread)), "nobody could read the record"),
                () -> assertEquals(Deficit.UNASSESSABLE, deficit(section(absentLog)), "an absent log is unassessable"),
                () -> assertTrue(section(absentLog).pullRequests().getFirst().bypasses().isEmpty(),
                        "no merge is called a bypass from an absent log"),
                () -> assertEquals(Participation.UNMEASURABLE,
                        section(absentLog).reviewers().getFirst().participation(),
                        "no reviewer reads as absent from an absent log"),
                () -> assertEquals(Deficit.REQUIRED_ABSENT, deficit(section(emptyLog)),
                        "an empty log leaves the required reviewer absent"),
                () -> assertEquals(Deficit.UNASSESSABLE, deficit(section(unreadRoster)),
                        "an unread roster is not one nobody asked"));
    }

    @Test
    @DisplayName("keeps the findings of a stale review, which counts for no deficit and no coverage")
    void staleReview() {
        var stale = review(1, BOT, State.PARTICIPATED_STALE, sha());
        var inputs = withFindings(reviewed(plan, ROSTER, List.of(new PullRequest(1, merged, true)), stale),
                resolved(FindingSourceKind.REVIEW, Resolution.FIXED).build());

        var section = section(inputs);
        var reviewer = section.reviewers().getFirst();

        assertAll(() -> assertEquals(Deficit.REQUIRED_ABSENT, deficit(section),
                        "a stale review is no clean review"),
                () -> assertEquals(ReportCount.measured(0, 2, ZeroReason.STARVED).over(1, 1),
                        section.plans().getFirst().coverage(), "it counts for no coverage"),
                () -> assertEquals(ReportCount.measured(1, 1, ZeroReason.FIRED), reviewer.findings(),
                        "its findings stay with the reviewer"),
                () -> assertEquals(List.of(1), reviewer.pullRequests(), "and its pull request stays named"));
    }

    @Test
    @DisplayName("makes the figures of a participation log read in part lower bounds")
    void partialLog() {
        var partial = QualityFixtures.withReviews(plan, StoreReading.read(ROSTER),
                StoreReading.partial(List.of(review(1, OTHER_BOT, State.PARTICIPATED, merged)), "refused_line"),
                StoreReading.read(List.of(new PullRequest(1, merged, true))), StoreReading.read(List.of()));
        var section = section(withFindings(partial,
                resolved(FindingSourceKind.REVIEW, Resolution.FIXED).botKind(OTHER_BOT).build()));
        var readable = section.reviewers().stream().filter(row -> OTHER_BOT.equals(row.botKind()))
                .findFirst().orElseThrow();
        var silent = section.reviewers().stream().filter(row -> BOT.equals(row.botKind()))
                .findFirst().orElseThrow();

        assertAll(() -> assertEquals(ReportCount.withheld(0, "refused_line").over(0, 1), section.coverage(),
                        "coverage is withheld with the partial reason"),
                () -> assertEquals(ReportCount.floor(1, 1), section.plans().getFirst().actionable(),
                        "the actionable findings are a floor"),
                () -> assertEquals(ReportCount.floor(1, 1), readable.findings(),
                        "the readable reviewer's findings are a floor"),
                () -> assertEquals(ReportCount.floor(0, 0), silent.findings(),
                        "the reviewer without a record has a floor too"),
                () -> assertEquals(ReportCount.floor(1, 1).over(1, 1), section.gateEscapes(),
                        "the escapes are a floor as well"),
                () -> assertEquals(ReportCount.floor(0, 1).over(1, 1), section.notEscapes(),
                        "and so is a zero over a partial log"),
                () -> assertEquals(Deficit.UNASSESSABLE, deficit(section),
                        "a partial log cannot assess the deficit"),
                () -> assertTrue(section.pullRequests().getFirst().bypasses().isEmpty(),
                        "a part read calls no merge a bypass"));
    }

    @Test
    @DisplayName("calls the tree unestablished when a partial log holds only an older review")
    void partialLogOlderReviewIsUnestablished() {
        var older = sha();
        var partial = QualityFixtures.withReviews(plan, StoreReading.read(ROSTER),
                StoreReading.partial(List.of(review(1, BOT, State.PARTICIPATED, older)), "refused_line"),
                StoreReading.read(List.of(new PullRequest(1, merged, true))), StoreReading.read(List.of()));
        var current = QualityFixtures.withReviews(plan, StoreReading.read(ROSTER),
                StoreReading.partial(List.of(review(1, BOT, State.PARTICIPATED, merged)), "refused_line"),
                StoreReading.read(List.of(new PullRequest(1, merged, true))), StoreReading.read(List.of()));

        assertAll(
                () -> assertEquals(ReviewedTree.UNESTABLISHED,
                        section(partial).pullRequests().getFirst().reviewedTree(),
                        "A partial log cannot prove the older review is stale"),
                () -> assertEquals(ReviewedTree.CURRENT,
                        section(current).pullRequests().getFirst().reviewedTree(),
                        "A readable review of the merged head stays current"));
    }

    @Test
    @DisplayName("leaves the deficit unassessable when a partial log would otherwise name it clean")
    void partialLogDeficit() {
        var records = List.of(review(1, BOT, State.PARTICIPATED, merged));
        var partial = QualityFixtures.withReviews(plan, StoreReading.read(ROSTER),
                StoreReading.partial(records, "refused_line"),
                StoreReading.read(List.of(new PullRequest(1, merged, true))), StoreReading.read(List.of()));
        var complete = QualityFixtures.withReviews(plan, StoreReading.read(ROSTER), StoreReading.read(records),
                StoreReading.read(List.of(new PullRequest(1, merged, true))), StoreReading.read(List.of()));

        assertAll(() -> assertEquals(Deficit.CLEAN, deficit(section(complete)),
                        "the readable log names the plan clean"),
                () -> assertEquals(Deficit.UNASSESSABLE, deficit(section(partial)),
                        "the partial log does not assess the deficit"));
    }

    @Test
    @DisplayName("withholds reviewer coverage for a partial participation log with its reason")
    void coverageOfPartialLog() {
        var records = List.of(review(1, BOT, State.PARTICIPATED, merged));
        var requests = List.of(new PullRequest(1, merged, true));
        var complete = section(QualityFixtures.withReviews(plan, StoreReading.read(ROSTER),
                StoreReading.read(records), StoreReading.read(requests), StoreReading.read(List.of())));
        var partial = section(QualityFixtures.withReviews(plan, StoreReading.read(ROSTER),
                StoreReading.partial(records, "refused_line"), StoreReading.read(requests),
                StoreReading.read(List.of())));

        assertAll(() -> assertEquals(ReportCount.measured(1, 2, ZeroReason.STARVED).over(1, 1),
                        complete.coverage(), "the complete log measures reviewer coverage"),
                () -> assertEquals(ReportCount.withheld(0, "refused_line").over(0, 1), partial.coverage(),
                        "a partial log withholds coverage with its reason"),
                () -> assertEquals(Deficit.UNASSESSABLE, deficit(partial),
                        "a partial log leaves the deficit unassessable"));
    }

    @Test
    @DisplayName("counts a review of a superseded pull request for coverage but not for the deficit")
    void coverageOfSupersededPullRequest() {
        var superseded = sha();
        var mergedHead = sha();
        var roster = new Roster(true, Set.of(BOT, OTHER_BOT), Set.of());
        var inputs = reviewed(plan, roster, List.of(new PullRequest(1, null, true),
                        new PullRequest(2, mergedHead, true)),
                review(1, BOT, State.PARTICIPATED, superseded),
                review(2, OTHER_BOT, State.PARTICIPATED, mergedHead));
        var section = section(inputs);

        assertAll(() -> assertEquals(Deficit.CLEAN, deficit(section), "the merged pull request was reviewed"),
                () -> assertEquals(ReportCount.measured(2, 2, ZeroReason.STARVED).over(1, 1),
                        section.plans().getFirst().coverage(), "both reviewers count for coverage"));
    }

    @Test
    @DisplayName("counts only reviews of the merged pull request for the deficit when one is merged")
    void deficitOfMergedPullRequest() {
        var supersededHead = sha();
        var mergedHead = sha();
        var onlySuperseded = reviewed(plan, ROSTER, List.of(new PullRequest(1, null, true),
                        new PullRequest(2, mergedHead, true)),
                review(1, BOT, State.PARTICIPATED, supersededHead));
        var noMerged = reviewed(plan, ROSTER, List.of(new PullRequest(1, null, true)),
                review(1, BOT, State.PARTICIPATED, supersededHead));

        assertAll(() -> assertEquals(Deficit.REQUIRED_ABSENT, deficit(section(onlySuperseded)),
                        "a superseded pull request is no review of the merged one"),
                () -> assertEquals(Deficit.CLEAN, deficit(section(noMerged)),
                        "without a merged pull request every pull request counts"));
    }

    @Test
    @DisplayName("makes the findings figures lower bounds when the ledger was read in part")
    void partialFindings() {
        var inputs = reviewed(plan, ROSTER, List.of(new PullRequest(1, merged, true)),
                review(1, BOT, State.PARTICIPATED, merged)).toBuilder()
                .findings(StoreReading.partial(List.of(
                        resolved(FindingSourceKind.REVIEW, Resolution.FIXED).build()), "refused_line")).build();
        var section = section(inputs);

        assertAll(() -> assertEquals(ReportCount.floor(1, 1), section.plans().getFirst().actionable(),
                        "the actionable findings are a lower bound"),
                () -> assertEquals(ReportCount.floor(1, 1), section.reviewers().getFirst().findings(),
                        "the reviewer findings are one too"),
                () -> assertEquals(ReportCount.floor(1, 1).over(0, 1), section.gateEscapes(),
                        "the escapes reach no store in full"),
                () -> assertEquals(ReportCount.floor(0, 1).over(0, 1), section.notEscapes(),
                        "and a zero is none any more"));
    }

    @Test
    @DisplayName("treats a roster read in part as unread, with its reason")
    void partialRoster() {
        var inputs = QualityFixtures.withReviews(plan, StoreReading.partial(ROSTER, "refused_line"),
                StoreReading.read(List.of(review(1, BOT, State.PARTICIPATED, merged))),
                StoreReading.read(List.of(new PullRequest(1, merged, true))), StoreReading.read(List.of()));
        var section = section(inputs);

        assertAll(() -> assertEquals(Deficit.UNASSESSABLE, deficit(section), "a partial roster is no known roster"),
                () -> assertEquals(ReportCount.withheld(0, "refused_line").over(1, 1), section.coverage(),
                        "coverage is withheld with the partial reason"),
                () -> assertTrue(section.pullRequests().getFirst().bypasses().isEmpty(),
                        "a partial roster calls no bypass"),
                () -> assertTrue(section.reviewers().isEmpty(), "no reviewer row is made up from a part"));
    }

    @Test
    @DisplayName("treats a pull request reading in part as unread, with its reason")
    void partialPullRequests() {
        var inputs = QualityFixtures.withReviews(plan, StoreReading.read(ROSTER),
                StoreReading.read(List.of(review(1, BOT, State.PARTICIPATED, merged))),
                StoreReading.partial(List.of(new PullRequest(1, merged, true)), "refused_line"),
                StoreReading.read(List.of()));
        var report = engine().report(inputs);

        assertAll(
                () -> assertNull(report.reviewRetrospective(),
                        "a partial pull request list yields no review section"),
                () -> assertEquals(List.of(new Missing(plan.planId(), "refused_line")),
                        report.reviewMissing(),
                        "the partial reading is named in the missing review list"));
    }

    @Test
    @DisplayName("has a row for each reviewer of the roster, also for one that never came")
    void reviewers() {
        var inputs = withFindings(reviewed(plan, ROSTER, List.of(new PullRequest(1, null, true),
                        new PullRequest(2, merged, true)), review(1, BOT, State.PARTICIPATED, sha()),
                review(2, BOT, State.PARTICIPATED, merged)),
                resolved(FindingSourceKind.REVIEW, Resolution.FIXED).build(),
                resolved(FindingSourceKind.REVIEW, Resolution.REJECTED).build());

        var section = section(inputs);
        var first = section.reviewers().getFirst();
        var second = section.reviewers().getLast();

        assertAll(() -> assertEquals(List.of(1, 2), first.pullRequests(), "a superseded pull request counts too"),
                () -> assertEquals(Participation.MEASURED, first.participation(), "it reviewed and found something"),
                () -> assertEquals(ReportCount.measured(2, 2, ZeroReason.FIRED), first.findings(),
                        "two findings in two reviews"),
                () -> assertEquals(ReportCount.measured(1, 2, ZeroReason.FIRED).over(1, 1), first.falsePositives(),
                        "one of its two findings was rejected"),
                () -> assertEquals(OTHER_BOT, second.botKind(), "the other one is listed"),
                () -> assertEquals(Participation.UNMEASURABLE, second.participation(), "the second one never reviewed"),
                () -> assertEquals(ReportCount.measured(1, 2, ZeroReason.STARVED).over(1, 1), section.coverage(),
                        "one of two reviewers came"),
                () -> assertEquals(1L, section.gateEscapes().value(), "one finding escaped the gates"),
                () -> assertEquals(1L, section.notEscapes().value(), "the rejected one did not"));
    }

    @ParameterizedTest(name = "{0} with findings: {1}")
    @CsvSource({"PARTICIPATED_BUT_EMPTY, true, empty_review_with_findings",
            "PARTICIPATED, false, review_without_findings",
            "REFUSED, true, findings_without_review"})
    @DisplayName("withholds a rate whose records contradict each other")
    void contradictions(State state, boolean hasFinding, String code) {
        var inputs = reviewed(plan, ROSTER, List.of(new PullRequest(1, merged, true)), review(1, BOT, state, merged));
        var reviewer = section(hasFinding ? withFindings(inputs, finding(FindingSourceKind.REVIEW).build()) : inputs)
                .reviewers().getFirst();

        assertAll(() -> assertEquals(List.of(code), reviewer.contradictions(), "it says what does not fit"),
                () -> assertEquals("contradicting_records", reviewer.falsePositives().withheldReason(),
                        "nothing was released, so the rate would be made up"));
    }

    @Test
    @DisplayName("never pools two versions of a reviewer")
    void versions() {
        var early = finding(FindingSourceKind.REVIEW).createdAt(START.plusSeconds(100)).build();
        var late = finding(FindingSourceKind.REVIEW).createdAt(START.plusSeconds(9_000)).build();
        var inputs = withFindings(reviewed(plan, ROSTER, List.of(new PullRequest(1, merged, true)),
                review(1, BOT, State.PARTICIPATED, merged)), early, late).toBuilder().versions(Map.of(BOT,
                List.of(new ProducerVersion(START, "1"), new ProducerVersion(START.plusSeconds(8_000), "2")))).build();

        var section = section(inputs);

        assertAll(() -> assertEquals(ReportCount.VERSIONS_DIFFER, section.gateEscapes().withheldReason(),
                        "the escapes are not added"),
                () -> assertEquals(ReportCount.VERSIONS_DIFFER, section.reviewers().getFirst().findings()
                        .withheldReason(), "nor are its findings"),
                () -> assertEquals(ReportCount.VERSIONS_DIFFER, section.plans().getFirst().actionable()
                        .withheldReason(), "nor what there is to act on"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = Resolution.class, names = {"REJECTED", "FIXED"})
    @DisplayName("withholds the rate of a version whose records contradict each other, beside that of another version")
    void contradictionOfAVersion(Resolution resolution) {
        var early = resolved(FindingSourceKind.REVIEW, resolution).createdAt(START.plusSeconds(100)).build();
        var late = finding(FindingSourceKind.REVIEW).createdAt(START.plusSeconds(9_000)).build();
        var inputs = withFindings(reviewed(plan, ROSTER, List.of(new PullRequest(1, merged, true))), early, late)
                .toBuilder().versions(Map.of(BOT, List.of(new ProducerVersion(START, "1"),
                new ProducerVersion(START.plusSeconds(8_000), "2")))).build();
        var contradicting = ReportCount.withheld(1, "contradicting_records");

        assertEquals(List.of(new ReportCount.Stratum("first@1", resolution == Resolution.REJECTED
                                ? ReportCount.measured(1, 1, ZeroReason.FIRED) : contradicting),
                        new ReportCount.Stratum("first@2", contradicting)),
                section(inputs).reviewers().getFirst().falsePositives().strata(), "each version has its own rate");
    }

    @ParameterizedTest(name = "observed {0} seconds after the start")
    @ValueSource(longs = {9_500, 8_500})
    @DisplayName("finds the version of a reviewer that has findings although all its reviews were empty")
    void emptyReviewOfAVersion(long observed) {
        var early = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(100)).build();
        var late = finding(FindingSourceKind.REVIEW).createdAt(START.plusSeconds(9_000)).providerRef(ofRequest(2))
                .build();
        var empty = review(2, BOT, State.PARTICIPATED_BUT_EMPTY, merged).toBuilder()
                .observedAt(START.plusSeconds(observed)).build();
        var requests = List.of(new PullRequest(1, merged, true), new PullRequest(2, merged, true));
        var full = review(1, BOT, State.PARTICIPATED, sha());
        var inputs = withFindings(reviewed(plan, ROSTER, requests, full, empty), early, late).toBuilder()
                .versions(Map.of(BOT, List.of(new ProducerVersion(START, "1"),
                        new ProducerVersion(START.plusSeconds(8_000), "2")))).build();

        var reviewer = section(inputs).reviewers().getFirst();

        assertAll(() -> assertEquals(List.of("empty_review_with_findings"), reviewer.contradictions(),
                        "the second version contradicts itself"),
                () -> assertEquals(List.of(
                                new ReportCount.Stratum("first@1", ReportCount.measured(0, 1, ZeroReason.FIRED)),
                                new ReportCount.Stratum("first@2", ReportCount.withheld(1, "contradicting_records"))),
                        reviewer.falsePositives().strata(), "and the first one keeps its rate"));
    }

    @Test
    @DisplayName("finds no contradiction when the version changed between a finding and the observation of its review")
    void versionChangedBeforeTheObservation() {
        var found = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(1_990)).build();
        var empty = review(1, BOT, State.PARTICIPATED_BUT_EMPTY, sha()).toBuilder().observedAt(START.plusSeconds(1_000))
                .build();
        var second = review(1, BOT, State.PARTICIPATED, merged).toBuilder().round(2)
                .observedAt(START.plusSeconds(2_010)).build();
        var inputs = withFindings(reviewed(plan, ROSTER, List.of(new PullRequest(1, merged, true)), empty, second),
                found).toBuilder().versions(Map.of(BOT, List.of(new ProducerVersion(START, "1"),
                new ProducerVersion(START.plusSeconds(2_000), "2")))).build();

        var reviewer = section(inputs).reviewers().getFirst();

        assertAll(() -> assertEquals(List.of(), reviewer.contradictions(), "the finding belongs to the later review"),
                () -> assertEquals(ReportCount.measured(0, 1, ZeroReason.FIRED).over(1, 1), reviewer.falsePositives(),
                        "so the rate of its version is known"));
    }

    @ParameterizedTest(name = "empty review of #{0} after {1} seconds, the other one of #{2}: {3}")
    @CsvSource({"1, 1000, 2, true", "2, 1995, 1, false"})
    @DisplayName("compares a finding with an empty review only when both are of one pull request")
    void emptyReviewOfThePullRequest(int emptyRequest, long emptyAt, int otherRequest, boolean isContradicting) {
        var found = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(1_990))
                .providerRef(ofRequest(1)).build();
        var empty = review(emptyRequest, BOT, State.PARTICIPATED_BUT_EMPTY, merged).toBuilder()
                .observedAt(START.plusSeconds(emptyAt)).build();
        var other = review(otherRequest, BOT, State.PARTICIPATED, merged).toBuilder()
                .observedAt(START.plusSeconds(2_010)).build();
        var requests = List.of(new PullRequest(1, merged, true), new PullRequest(2, merged, true));
        var inputs = withFindings(reviewed(plan, ROSTER, requests, empty, other), found).toBuilder()
                .versions(Map.of(BOT, List.of(new ProducerVersion(START, "1"),
                        new ProducerVersion(START.plusSeconds(2_000), "2")))).build();

        assertEquals(isContradicting ? List.of("empty_review_with_findings") : List.of(),
                section(inputs).reviewers().getFirst().contradictions(), "only its own pull request counts");
    }

    @ParameterizedTest(name = "a finding of #{0}: {1}")
    @CsvSource({"2, empty_review_with_findings", "3, findings_without_review"})
    @DisplayName("compares a finding with the reviews of its own pull request alone")
    void contradictionOfAPullRequest(int request, String code) {
        var requests = List.of(new PullRequest(1, merged, true), new PullRequest(2, merged, true),
                new PullRequest(3, merged, true));
        var fitting = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).providerRef(ofRequest(1)).build();
        var contradicting = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).providerRef(ofRequest(request))
                .build();

        var reviewer = section(withFindings(reviewed(plan, ROSTER, requests,
                review(1, BOT, State.PARTICIPATED, merged), review(2, BOT, State.PARTICIPATED_BUT_EMPTY, merged)),
                fitting, contradicting)).reviewers().getFirst();

        assertAll(() -> assertEquals(List.of(code), reviewer.contradictions(), "the other review explains nothing"),
                () -> assertEquals("contradicting_records", reviewer.falsePositives().withheldReason(),
                        "and the zero is not published"));
    }

    @ParameterizedTest(name = "a finding of the commit of round {0}")
    @CsvSource({"0, false", "1, false", "2, true"})
    @DisplayName("takes a finding of the first round for no contradiction to an empty second one")
    void roundsOfAPullRequest(int round, boolean isContradicting) {
        var older = sha();
        var first = review(1, BOT, State.PARTICIPATED, older).toBuilder().observedAt(START.plusSeconds(1_000)).build();
        var second = review(1, BOT, State.PARTICIPATED_BUT_EMPTY, merged).toBuilder().round(2)
                .observedAt(START.plusSeconds(2_000)).build();
        var commits = Map.of(1, older, 2, merged);
        var found = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(1_001))
                .providerRef(ofRequest(1)).reviewedCommitSha(commits.get(round)).build();

        var reviewer = section(withFindings(reviewed(plan, ROSTER, List.of(new PullRequest(1, merged, true)), first,
                second), found)).reviewers().getFirst();

        assertEquals(isContradicting ? List.of("empty_review_with_findings") : List.of(), reviewer.contradictions(),
                "a finding, its fix and a clean round fit");
    }

    @ParameterizedTest(name = "another commit: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("says nothing of a finding that a review can have made which is not on record or was not empty")
    void nothingToSay(boolean isOfAnotherCommit) {
        var empty = review(1, BOT, State.PARTICIPATED_BUT_EMPTY, merged).toBuilder().round(2)
                .observedAt(START.plusSeconds(2_000)).build();
        var full = review(1, BOT, State.PARTICIPATED, sha()).toBuilder().observedAt(START.plusSeconds(1_000)).build();
        var found = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(1_600))
                .providerRef(ofRequest(1)).reviewedCommitSha(isOfAnotherCommit ? sha() : null).build();
        var requests = List.of(new PullRequest(1, merged, true));
        var inputs = withFindings(isOfAnotherCommit ? reviewed(plan, ROSTER, requests, empty)
                : reviewed(plan, ROSTER, requests, full, empty), found).toBuilder().versions(Map.of(BOT,
                List.of(new ProducerVersion(START, "1"), new ProducerVersion(START.plusSeconds(1_500), "2")))).build();

        assertEquals(List.of(), section(inputs).reviewers().getFirst().contradictions(),
                "an earlier review explains the finding");
    }

    private static Finding.ProviderRef ofRequest(int number) {
        return new Finding.ProviderRef(number, null, null, null, null);
    }

    @Test
    @DisplayName("keeps the versions of a reviewer apart when nobody can read whether it came")
    void versionsWithoutParticipation() {
        var early = finding(FindingSourceKind.REVIEW).createdAt(START.plusSeconds(100)).build();
        var late = finding(FindingSourceKind.REVIEW).createdAt(START.plusSeconds(9_000)).build();
        var inputs = withFindings(plan, early, late).toBuilder().versions(Map.of(BOT,
                List.of(new ProducerVersion(START, "1"), new ProducerVersion(START.plusSeconds(8_000), "2"))))
                .reviews(new QualityInputs.Reviews(StoreReading.read(ROSTER), StoreReading.missing("unreadable"),
                        StoreReading.read(List.of(new PullRequest(1, merged, true))), StoreReading.read(List.of())))
                .build();

        assertEquals(List.of(new ReportCount.Stratum("first@1", ReportCount.floor(1, 0)),
                        new ReportCount.Stratum("first@2", ReportCount.floor(1, 0))),
                section(inputs).plans().getFirst().actionable().strata(), "each version has its lower bound");
    }

    @Test
    @DisplayName("has a lower bound and no empty population when nobody can read whether a reviewer came")
    void nothingFoundWithoutParticipation() {
        var section = section(plan.toBuilder().reviews(new QualityInputs.Reviews(StoreReading.read(ROSTER),
                StoreReading.missing("unreadable"), StoreReading.read(List.of(new PullRequest(1, merged, true))),
                StoreReading.read(List.of()))).build());

        assertAll(() -> assertEquals(ReportCount.floor(0, 0), section.plans().getFirst().actionable(),
                        "a review nobody read may ask for something"),
                () -> assertEquals(ReportCount.floor(0, 0), section.reviewers().getFirst().findings(),
                        "that holds for each reviewer too"));
    }

    @Test
    @DisplayName("tells a review of the merged head from one of an older head")
    void reviewedTree() {
        var older = sha();
        var requests = List.of(new PullRequest(1, merged, true), new PullRequest(2, merged, true),
                new PullRequest(3, null, true), new PullRequest(4, merged, true));

        var rows = section(reviewed(plan, ROSTER, requests, review(1, BOT, State.PARTICIPATED, merged),
                review(2, BOT, State.PARTICIPATED, older))).pullRequests();

        assertAll(() -> assertEquals(List.of(ReviewedTree.CURRENT, ReviewedTree.STALE, ReviewedTree.NOT_MERGED,
                        ReviewedTree.UNESTABLISHED), rows.stream()
                        .map(ReportReviews.PullRequestRow::reviewedTree).toList(), "each pull request has its own"),
                () -> assertEquals(List.of(new Reviewed(1, BOT, older)), rows.get(1).reviews(),
                        "the reviewed commit is named"));
    }

    @Test
    @DisplayName("keeps the rounds of the looped-back pull request #1386 apart, and #1343 stale until its second one")
    void rounds() {
        var older = sha();
        var first = review(1, BOT, State.PARTICIPATED, older);
        var second = review(1, BOT, State.PARTICIPATED, merged).toBuilder().round(2).build();
        var late = review(1, OTHER_BOT, State.PARTICIPATED, older).toBuilder().round(3)
                .observedAt(START.plusSeconds(8_000)).build();

        var before = section(ROSTER, first).pullRequests().getFirst();
        var after = section(ROSTER, late, second, first).pullRequests().getFirst();

        assertAll(() -> assertEquals(ReviewedTree.STALE, before.reviewedTree(), "the second round is not there yet"),
                () -> assertEquals(ReviewedTree.CURRENT, after.reviewedTree(),
                        "a later review of an older head undoes nothing"),
                () -> assertEquals(List.of(new Reviewed(1, BOT, older), new Reviewed(2, BOT, merged),
                        new Reviewed(3, OTHER_BOT, older)), after.reviews(), "each round names what it saw"));
    }

    @Test
    @DisplayName("does not take the head a review was observed at for the commit it covers")
    void reviewWithoutCommit() {
        var unnamed = review(1, BOT, State.PARTICIPATED, null).toBuilder().headAtObservation(merged).build();
        var older = review(1, OTHER_BOT, State.PARTICIPATED, sha());
        var outside = new PullRequest(1, merged, false);

        var byFinalize = section(ROSTER, unnamed, older).pullRequests().getFirst();
        var byAPerson = section(reviewed(plan, ROSTER, List.of(outside), unnamed)).pullRequests().getFirst();

        assertAll(() -> assertEquals(ReviewedTree.UNESTABLISHED, byFinalize.reviewedTree(),
                        "one review may have seen the merged head"),
                () -> assertEquals(List.of(), byFinalize.bypasses(), "the barrier of the merge judged that review"),
                () -> assertEquals(ReviewedTree.UNESTABLISHED, byAPerson.reviewedTree(), "nobody knows it here either"),
                () -> assertEquals(List.of(new Bypass(BOT, BypassKind.MERGED_OUTSIDE_FINALIZE, null)),
                        byAPerson.bypasses(), "and no barrier judged it"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"PARTICIPATED, false", "PARTICIPATED_STALE, true"})
    @DisplayName("calls the tree stale beside a review without a commit that cannot have seen the merged head")
    void reviewWithoutCommitOfAnOlderHead(State state, boolean isSeenAtMerged) {
        var older = sha();
        var named = review(1, BOT, State.PARTICIPATED, older);
        var unnamed = review(1, OTHER_BOT, state, null).toBuilder().headAtObservation(isSeenAtMerged ? merged : older)
                .build();

        assertEquals(ReviewedTree.STALE, section(ROSTER, named, unnamed).pullRequests().getFirst().reviewedTree(),
                "no review can have covered the merged head");
    }

    @Test
    @DisplayName("says of a reviewer whose findings cannot be read neither that it was silent nor how it did")
    void unreadLedger() {
        var section = section(reviewed(plan, ROSTER, List.of(new PullRequest(1, merged, true)),
                review(1, BOT, State.PARTICIPATED, merged)).toBuilder().findings(StoreReading.missing("unreadable"))
                .build());
        var reviewer = section.reviewers().getFirst();

        assertAll(() -> assertEquals(Participation.UNMEASURABLE, reviewer.participation(),
                        "nobody can tell without it"),
                () -> assertEquals(ReportCount.floor(0, 0).over(0, 1), section.gateEscapes(),
                        "the escapes have no ledger"),
                () -> assertEquals(ReportCount.floor(0, 0).over(0, 1), reviewer.falsePositives(),
                        "nor has the rate of the reviewer"),
                () -> assertEquals(ReportCount.floor(0, 1), section.plans().getFirst().actionable(),
                        "what there is to do is a lower bound"));
    }

    @Test
    @DisplayName("counts the findings to act on over the reviewers that came, and no one's without a review")
    void actionable() {
        var requests = List.of(new PullRequest(1, merged, true));
        var fixed = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).build();
        var rejected = resolved(FindingSourceKind.REVIEW, Resolution.REJECTED).build();
        var came = reviewed(plan, ROSTER, requests, review(1, BOT, State.PARTICIPATED, merged),
                review(1, OTHER_BOT, State.PARTICIPATED_BUT_EMPTY, merged));

        assertAll(() -> assertEquals(ReportCount.measured(1, 2, ZeroReason.FIRED),
                        section(withFindings(came, fixed, rejected)).plans().getFirst().actionable(),
                        "one of the two findings is left"),
                () -> assertEquals(ReportCount.floor(1, 0),
                        section(withFindings(reviewed(plan, ROSTER, requests), fixed)).plans().getFirst()
                                .actionable(), "a finding without a review is a lower bound"));
    }

    @Test
    @DisplayName("names why there is no section when the pull requests cannot be read")
    void unreadPullRequests() {
        var reviews = new QualityInputs.Reviews(StoreReading.read(ROSTER), StoreReading.read(List.of()),
                StoreReading.missing("no_prs"), StoreReading.read(List.of()));

        assertEquals(List.of(new Missing(plan.planId(), "no_prs")),
                engine().report(plan.toBuilder().reviews(reviews).build()).reviewMissing(),
                "unread is not the same as none");
    }

    @Nested
    @DisplayName("says of the gates before the review")
    class Gates {

        private GateVerdict verdict(QualityInputs inputs) {
            return section(reviewed(inputs, ROSTER, List.of(new PullRequest(1, merged, true)),
                    review(1, BOT, State.PARTICIPATED, merged))).plans().getFirst().gateVerdict();
        }

        private static Firing looped(long after, String head) {
            return firing(after, head).cause(Firing.Cause.LOOP_BACK).loopBackIteration(1).build();
        }

        @Test
        @DisplayName("that nothing is known of the escapes when no gate saw the reviewed tree")
        void withheldEscapes() {
            var section = section(withFindings(reviewed(withStep(plan, GATE, firing(0, sha()).build()), ROSTER,
                    List.of(new PullRequest(1, merged, true)), review(1, BOT, State.PARTICIPATED, merged)),
                    resolved(FindingSourceKind.REVIEW, Resolution.FIXED).build(),
                    resolved(FindingSourceKind.REVIEW, Resolution.REJECTED).build()));

            assertAll(() -> assertEquals(ReportCount.withheld(2, "gate_tree_unsubstantiated").over(1, 1),
                            section.gateEscapes(), "the gates ran on different commits"),
                    () -> assertEquals(1L, section.notEscapes().value(), "a released finding is none either way"));
        }

        @Test
        @DisplayName("that a step after the review is no gate before it")
        void onlyALaterStep() {
            var inputs = reviewed(plan.toBuilder().steps(StoreReading.read(Map.of(QualityFixtures.SONAR,
                            QualityFixtures.steps(plan).get(QualityFixtures.SONAR)))).build(), ROSTER,
                    List.of(new PullRequest(1, merged, true)), review(1, BOT, State.PARTICIPATED, merged));

            assertAll(() -> assertEquals(GateVerdict.NO_GATE, verdict(inputs), "the analysis runs after the review"),
                    () -> assertEquals(ReportCount.withheld(0, "no_gate_ran").over(1, 1),
                            section(inputs).gateEscapes(), "without a finding the figure is withheld too"));
        }

        @Test
        @DisplayName("that nobody's findings were looked at without a roster")
        void withoutRoster() {
            var section = section((Roster) null);

            assertAll(() -> assertEquals("unestablished", section.gateEscapes().withheldReason(),
                            "nothing is said of the escapes"),
                    () -> assertEquals("unestablished", section.notEscapes().withheldReason(),
                            "nor of those that are none"));
        }

        @Test
        @DisplayName("whether they ran on one tree, and after the last loop-back")
        void trees() {
            var otherTree = withStep(plan, GATE, firing(0, sha()).build());
            var loopBack = withStep(plan, AUTOMATIC_REVIEW, firing(300, sha()).build(),
                    looped(2_000, sha()));
            var steps = QualityFixtures.steps(plan);
            var withoutGates = plan.toBuilder().steps(StoreReading.read(Map.of(AUTOMATIC_REVIEW,
                    steps.get(AUTOMATIC_REVIEW)))).build();
            var unread = plan.toBuilder().steps(StoreReading.missing("unreadable")).build();
            var unstamped = withStep(plan, GATE, firing(0, sha()).headAtCompletion(null).build());
            var again = withStep(loopBack, SELF_REVIEW, firing(100, sha()).build(), looped(1_900,
                    steps.get(GATE).firings().getFirst().headAtCompletion()));

            assertAll(() -> assertEquals(GateVerdict.SUBSTANTIATED, verdict(plan), "all ran on one commit"),
                    () -> assertEquals(GateVerdict.TREE_UNSUBSTANTIATED, verdict(otherTree),
                            "one gate ran on another tree"),
                    () -> assertEquals(GateVerdict.TREE_UNSUBSTANTIATED, verdict(unstamped),
                            "one gate does not say on which tree it ran"),
                    () -> assertEquals(GateVerdict.REVIEWED_TREE_NOT_COVERED, verdict(loopBack),
                            "none ran after the loop-back"),
                    () -> assertEquals(GateVerdict.SUBSTANTIATED, verdict(again),
                            "the gate ran in the loop-back, before the review in it"),
                    () -> assertEquals(GateVerdict.TREE_UNSUBSTANTIATED, verdict(unread), "no step could be read"),
                    () -> assertEquals(GateVerdict.NO_GATE, verdict(withoutGates), "there was no gate at all"));
        }
    }

    @Nested
    @DisplayName("classifies a merge without a required review")
    class Bypasses {

        private List<Bypass> bypasses(PullRequest request, List<WaiverConsumptionRecord> waivers,
                ReviewParticipationRecord... records) {
            return section(plan.toBuilder().reviews(new QualityInputs.Reviews(StoreReading.read(ROSTER),
                    StoreReading.read(List.of(records)), StoreReading.read(List.of(request)),
                    StoreReading.read(waivers))).build()).pullRequests().getFirst().bypasses();
        }

        private List<Bypass> of(BypassKind kind) {
            return List.of(new Bypass(BOT, kind, null));
        }

        @Test
        @DisplayName("the merged pull requests #1438 and #1407 as a skipped barrier and a misread refusal")
        void recordedCases() {
            assertAll(() -> assertEquals(of(BypassKind.BARRIER_SKIPPED),
                            bypasses(new PullRequest(1438, merged, true), List.of(),
                                    review(1438, BOT, State.IN_PROGRESS, null)), "the review was still running"),
                    () -> assertEquals(of(BypassKind.REFUSAL_MISREAD),
                            bypasses(new PullRequest(1407, merged, true), List.of(),
                                    review(1407, BOT, State.REFUSED, null)), "the refusal was read as a review"));
        }

        @Test
        @DisplayName("one the finalize phase did not merge, and one a consumed waiver covers")
        void otherClasses() {
            var waiver = WaiverConsumptionRecord.builder().waiverId("W-7").gate("review_evidence:" + BOT).at(START)
                    .stateId("finalize.merge").headSha(merged).covered(List.of()).build();
            var ofOtherBot = WaiverConsumptionRecord.builder().waiverId("W-8").gate("review_evidence:" + OTHER_BOT)
                    .at(START).stateId("finalize.merge").headSha(merged).covered(List.of()).build();
            var outside = new PullRequest(1, merged, false);

            assertAll(() -> assertEquals(of(BypassKind.MERGED_OUTSIDE_FINALIZE), bypasses(outside, List.of()),
                            "a person merged the pull request"),
                    () -> assertEquals(List.of(new Bypass(BOT, BypassKind.UNREVIEWED_BY_WAIVER, "W-7")),
                            bypasses(outside, List.of(waiver)), "the waiver of the reviewer is named"),
                    () -> assertEquals(of(BypassKind.BARRIER_SKIPPED),
                            bypasses(new PullRequest(1, merged, true), List.of(ofOtherBot)),
                            "the waiver covers another reviewer"));
        }

        @Test
        @DisplayName("calls no merge a bypass when the waivers were read in part")
        void partialWaivers() {
            var inputs = plan.toBuilder().reviews(new QualityInputs.Reviews(StoreReading.read(ROSTER),
                    StoreReading.read(List.of(review(1, OTHER_BOT, State.PARTICIPATED, merged))),
                    StoreReading.read(List.of(new PullRequest(1, merged, true))),
                    StoreReading.partial(List.of(), "refused_line"))).build();

            assertTrue(section(inputs).pullRequests().getFirst().bypasses().isEmpty(),
                    "a partial waiver store calls no bypass");
        }

        @Test
        @DisplayName("and none where the required reviewer saw the merged head or nothing was merged")
        void noBypass() {
            assertAll(() -> assertTrue(bypasses(new PullRequest(1, merged, false), List.of(),
                            review(1, BOT, State.PARTICIPATED, merged)).isEmpty(), "the review covers the merge"),
                    () -> assertTrue(bypasses(new PullRequest(1, null, true), List.of()).isEmpty(),
                            "an open pull request bypassed nothing"));
        }
    }
}
