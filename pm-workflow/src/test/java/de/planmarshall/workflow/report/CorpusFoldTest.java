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
import static de.planmarshall.workflow.report.QualityFixtures.OTHER_BOT;
import static de.planmarshall.workflow.report.QualityFixtures.READ;
import static de.planmarshall.workflow.report.QualityFixtures.SELF_REVIEW;
import static de.planmarshall.workflow.report.QualityFixtures.SONAR;
import static de.planmarshall.workflow.report.QualityFixtures.START;
import static de.planmarshall.workflow.report.QualityFixtures.engine;
import static de.planmarshall.workflow.report.QualityFixtures.finding;
import static de.planmarshall.workflow.report.QualityFixtures.firing;
import static de.planmarshall.workflow.report.QualityFixtures.notFired;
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
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.MetricsRow.SpendClass;
import de.planmarshall.core.store.QualityReportCodec;
import de.planmarshall.core.store.QualityReportRecord;
import de.planmarshall.core.store.QualityReportRecord.Mode;
import de.planmarshall.core.store.QualityReportRecord.Populations;
import de.planmarshall.core.store.QualityReportRecord.Status;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.Stratum;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.workflow.report.QualityInputs.Landing;
import de.planmarshall.workflow.report.QualityInputs.ProducerVersion;
import de.planmarshall.workflow.report.QualityInputs.PullRequest;
import de.planmarshall.workflow.report.QualityInputs.Roster;

/**
 * The report of several plans (PM-WF-30, Phase Workflows § Corpus Mode): the same figures over more rows.
 */
@EnableGeneratorController
@DisplayName("The report of a corpus")
class CorpusFoldTest {

    private static final String REPORT = "default:plan-retrospective";

    private QualityInputs first;
    private QualityInputs second;

    @BeforeEach
    void createPlans() {
        var merged = sha();
        first = withFindings(reviewed(plan(), new Roster(true, Set.of(BOT), Set.of()),
                List.of(new PullRequest(1, merged, true)), review(1, BOT, State.PARTICIPATED, merged)),
                resolved(FindingSourceKind.SELF_REVIEW, Resolution.FIXED).build(),
                resolved(FindingSourceKind.REVIEW, Resolution.FIXED).build());
        second = notFired(plan(), SONAR);
    }

    private static QualityReportRecord corpus(QualityInputs... plans) {
        return engine().corpus(List.of(plans), READ);
    }

    @Test
    @DisplayName("equals the report of its plan when it holds one, but for the mode and the repaired landings")
    void onePlan() {
        var corpus = corpus(first);

        assertAll(() -> assertEquals(Mode.CORPUS, corpus.mode(), "the mode says what it is"),
                () -> assertEquals(ReportCount.floor(0, 1), corpus.repairedLandings(), "no plan names a repair"),
                () -> assertEquals(engine().report(first),
                        corpus.toBuilder().mode(Mode.PLAN).repairedLandings(null).build(),
                        "everything else is the same"));
    }

    @Test
    @DisplayName("reads from the archive of a landed plan what the plan's own report had read")
    void archive() {
        var open = firing(9_000, sha()).outcome(Firing.Outcome.RUNNING).build();
        var closed = open.toBuilder().outcome(Firing.Outcome.DONE).build();
        var audit = firing(9_500, sha()).build();
        var used = UsageSectionTest.row(QualityFixtures.task(), Phase.PHASE_6_FINALIZE, SpendClass.SUBMITTED,
                HarnessUsage.fromEndpoint(10L, 1L)).toBuilder().recordedAt(START.plusSeconds(8_000)).build();
        var later = used.toBuilder().queueTaskId(audit.queueTaskIds().getFirst()).recordedAt(audit.firedAt()).build();
        var live = withStep(first, REPORT, open).toBuilder().usage(new QualityInputs.Usage(
                StoreReading.read(List.of(used)), StoreReading.read(Set.of()))).build();
        var found = new ArrayList<>(live.findings().orElse(List.of()));
        found.add(finding(FindingSourceKind.SECURITY_AUDIT).queueTaskId(audit.queueTaskIds().getFirst())
                .createdAt(audit.firedAt()).build());
        var archived = withStep(withStep(live, REPORT, closed), QualityFixtures.LATE, audit).toBuilder()
                .findings(StoreReading.read(found)).usage(new QualityInputs.Usage(
                StoreReading.read(List.of(used, later)), StoreReading.read(Set.of())))
                .measuredUntil(READ.plusSeconds(500)).build();

        assertEquals(engine().report(live),
                corpus(archived).toBuilder().mode(Mode.PLAN).repairedLandings(null).build(),
                "nothing that came later is in it");
    }

    @Test
    @DisplayName("adds the rows of its plans and derives the figures from all of them")
    void twoPlans() {
        var corpus = corpus(first, second);

        assertAll(() -> assertEquals(ReportCount.measured(9, 10, ZeroReason.STARVED),
                        corpus.qualityChain().coverage(), "nine of ten steps ran"),
                () -> assertEquals(12, corpus.qualityChain().steps().size(), "every step of both plans has a row"),
                () -> assertEquals(2, corpus.qualityChain().found().committed().storesReached(),
                        "each plan has one ledger for its steps"),
                () -> assertEquals(2, corpus.footprint().size(), "each plan has its footprint"),
                () -> assertEquals(1, corpus.reviewRetrospective().plans().size(), "one of them has reviews"),
                () -> assertEquals(second.planId(), corpus.reviewMissing().getFirst().planId(),
                        "the other one is named"),
                () -> assertEquals(corpus, QualityReportCodec.read(Path.of("quality-report.json"),
                        QualityReportCodec.write(corpus)), "the report has the shape of its schema"));
    }

    @Test
    @DisplayName("keeps plans without an instance apart, and says of an instrument the weakest status")
    void populations() {
        var corpus = corpus(first, second.toBuilder().instances(StoreReading.read(List.of())).build());
        var presence = corpus.instruments().stream().filter(each -> "presence".equals(each.instrument())).findFirst()
                .orElseThrow();

        assertAll(() -> assertEquals(new Populations(List.of(first.planId()), List.of(second.planId())),
                        corpus.populations(), "one plan is in each of the two"),
                () -> assertEquals(ReportCount.measured(5, 5, ZeroReason.STARVED), corpus.qualityChain().coverage(),
                        "the plan without one is in no figure of the presence"),
                () -> assertEquals(Status.UNMEASURED, presence.status(), "it measured only one of the plans"));
    }

    @Test
    @DisplayName("never pools two versions of a step over its plans")
    void versions() {
        var newer = withFindings(plan(), resolved(FindingSourceKind.SELF_REVIEW, Resolution.FIXED).build());

        var committed = corpus(with(first, "1.0"), with(newer, "1.1")).qualityChain().found().committed();

        assertAll(() -> assertEquals(ReportCount.VERSIONS_DIFFER, committed.withheldReason(),
                        "the versions are not added up"),
                () -> assertEquals(List.of(1L, 1L), committed.strata().stream()
                        .filter(stratum -> stratum.version().startsWith(SELF_REVIEW))
                        .map(stratum -> stratum.count().value()).toList(), "each version has its own figure"));
    }

    @Test
    @DisplayName("keeps the figure of a review step whole while no reviewer that took part changed between the plans")
    void reviewersWithoutPart() {
        var other = withFindings(plan(), resolved(FindingSourceKind.REVIEW, Resolution.FIXED).build(),
                resolved(FindingSourceKind.REVIEW, Resolution.FIXED).botKind(OTHER_BOT).build());

        var committed = corpus(reviewers(first, "1", "1"), reviewers(second, "1", "2"), reviewers(other, "1", "3"))
                .qualityChain().found().committed();

        assertAll(() -> assertNull(committed.withheldReason(), "nobody made records in two versions"),
                () -> assertEquals(4, committed.value(), "the findings of all plans are added up"));
    }

    @Test
    @DisplayName("never pools what two versions of a reviewer found in different plans")
    void versionsOfAReviewer() {
        var newer = withFindings(plan(), resolved(FindingSourceKind.REVIEW, Resolution.FIXED).build());

        var committed = corpus(reviewers(first, "1", "1"), reviewers(second, "1", "1"), reviewers(newer, "2", "1"))
                .qualityChain().found().committed();

        assertEquals(List.of(AUTOMATIC_REVIEW + "@unstated", AUTOMATIC_REVIEW + "@unstated+first@1",
                        AUTOMATIC_REVIEW + "@unstated+first@2"), committed.strata().stream().map(Stratum::version)
                        .filter(version -> version.startsWith(AUTOMATIC_REVIEW)).toList(),
                "each names the reviewers that took part");
    }

    private static QualityInputs reviewers(QualityInputs plan, String version, String otherVersion) {
        return plan.toBuilder().versions(Map.of(BOT, List.of(new ProducerVersion(START, version)), OTHER_BOT,
                List.of(new ProducerVersion(START, otherVersion)))).build();
    }

    private static QualityInputs with(QualityInputs plan, String version) {
        return plan.toBuilder().versions(Map.of(SELF_REVIEW, List.of(new ProducerVersion(START, version)))).build();
    }

    @Test
    @DisplayName("counts the landed plans another one repairs, as a lower bound")
    void repairedLandings() {
        var repair = second.toBuilder().landing(new Landing(StoreReading.read(false), first.planId())).build();

        assertEquals(ReportCount.floor(1, 1), corpus(first, repair).repairedLandings(),
                "a repair nobody linked is not counted");
    }

    @Test
    @DisplayName("counts no plan as repaired that names itself")
    void repairsItself() {
        var itself = first.toBuilder().landing(new Landing(StoreReading.read(true), first.planId())).build();

        assertEquals(ReportCount.floor(0, 2), corpus(itself, second).repairedLandings(), "no other plan names it");
    }

    @Test
    @DisplayName("leaves the repaired landings unmeasured when whether a plan landed cannot be read")
    void unreadLanding() {
        var unread = second.toBuilder().landing(new Landing(StoreReading.missing("no_landing"), null)).build();

        assertEquals(ReportCount.unmeasured(2), corpus(first, unread).repairedLandings(),
                "no zero is made up from an unread landing");
    }

    @Test
    @DisplayName("leaves the repaired landings unmeasured when a landing was read in part")
    void partialLanding() {
        var partial = second.toBuilder().landing(new Landing(StoreReading.partial(true, "refused_line"), null))
                .build();

        assertEquals(ReportCount.unmeasured(2), corpus(first, partial).repairedLandings(),
                "no zero is made up from a partial landing");
    }

    @Test
    @DisplayName("makes the figures of the reviews lower bounds when the pull requests of a plan cannot be read")
    void unreadPullRequests() {
        var unread = second.toBuilder().reviews(new QualityInputs.Reviews(
                StoreReading.read(Roster.neverAsked()), StoreReading.read(List.of()),
                StoreReading.missing("unreadable"), StoreReading.read(List.of()))).build();

        var complete = corpus(first, second).reviewRetrospective();
        var partial = corpus(first, unread).reviewRetrospective();

        assertAll(() -> assertEquals(ReportCount.measured(1, 1, ZeroReason.FIRED).over(1, 1), complete.coverage(),
                        "a plan without a pull request lacks nothing"),
                () -> assertEquals(ReportCount.floor(1, 1).over(1, 2), partial.coverage(),
                        "the coverage reached one of two plans"),
                () -> assertEquals(ReportCount.floor(1, 1).over(1, 2), partial.gateEscapes(),
                        "so did the escapes of the gates"),
                () -> assertEquals(ReportCount.floor(0, 1).over(1, 2), partial.notEscapes(),
                        "and a zero is none any more"));
    }

    @Test
    @DisplayName("counts the plan without a roster among those whose reviews were read")
    void storesOfTheCoverage() {
        var withoutRoster = QualityFixtures.reviewed(first, null, List.of(new PullRequest(1, sha(), true)));
        var unread = second.toBuilder().reviews(new QualityInputs.Reviews(
                StoreReading.read(Roster.neverAsked()), StoreReading.read(List.of()),
                StoreReading.missing("unreadable"), StoreReading.read(List.of()))).build();

        assertEquals(ReportCount.withheld(0, "unestablished").over(1, 2),
                corpus(withoutRoster, unread).reviewRetrospective().coverage(), "one of the two plans was read");
    }

    @Test
    @DisplayName("needs a plan, and each only once")
    void refusals() {
        var engine = engine();
        List<QualityInputs> none = List.of();
        var twice = List.of(first, first);

        assertAll(() -> assertThrows(IllegalArgumentException.class, () -> engine.corpus(none, READ),
                        "no plan gives no report"),
                () -> assertThrows(IllegalArgumentException.class, () -> engine.corpus(twice, READ),
                        "a plan would count double"));
    }
}
