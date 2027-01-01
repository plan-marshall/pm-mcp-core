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

import static de.planmarshall.workflow.report.QualityFixtures.engine;
import static de.planmarshall.workflow.report.QualityFixtures.finding;
import static de.planmarshall.workflow.report.QualityFixtures.notFired;
import static de.planmarshall.workflow.report.QualityFixtures.plan;
import static de.planmarshall.workflow.report.QualityFixtures.references;
import static de.planmarshall.workflow.report.QualityFixtures.reviewed;
import static de.planmarshall.workflow.report.QualityFixtures.sha;
import static de.planmarshall.workflow.report.QualityFixtures.withFindings;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.store.QualityReportCodec;
import de.planmarshall.core.store.QualityReportRecord;
import de.planmarshall.core.store.QualityReportRecord.Missing;
import de.planmarshall.core.store.QualityReportRecord.Populations;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.State;
import de.planmarshall.core.store.ReportFootprint;
import de.planmarshall.core.store.ReportQualityChain.Presence;
import de.planmarshall.workflow.finalize.FootprintReconciliation.DeliverableScope;
import de.planmarshall.workflow.report.QualityInputs.PullRequest;

/**
 * The report of one plan as a whole (PM-WF-30, Phase Workflows § Post-Run Quality Report): it is written in its one
 * shape, gates nothing and leaves no section out.
 */
@EnableGeneratorController
@DisplayName("The quality report of a plan")
class QualityReportEngineTest {

    private QualityInputs plan;

    @BeforeEach
    void createPlan() {
        plan = plan();
    }

    private static void assertWritten(QualityReportRecord report) {
        var document = QualityReportCodec.write(report);
        assertAll(() -> assertEquals(report, QualityReportCodec.read(Path.of("quality-report.json"), document),
                        "the report reads back as it was derived"),
                () -> assertTrue(new String(document, UTF_8).contains("\"gates_merge\":false"),
                        "the report gates nothing"));
    }

    @Test
    @DisplayName("is written in the shape of its schema, whatever could be measured")
    void written() {
        var unread = plan.toBuilder().findings(StoreReading.missing("unreadable"))
                .usage(new QualityInputs.Usage(StoreReading.missing("unreadable"), StoreReading.read(Set.of())))
                .footprint(new QualityInputs.Footprint(StoreReading.missing("unreadable"),
                        StoreReading.missing("unreadable"), StoreReading.read(List.of())))
                .instances(StoreReading.missing("unreadable")).steps(StoreReading.missing("unreadable"))
                .build();

        assertWritten(engine().report(plan));
        assertWritten(engine().report(withFindings(plan, finding(FindingSourceKind.CI).build())));
        assertWritten(engine().report(unread));
    }

    @Test
    @DisplayName("counts a plan without an instance in a population of its own")
    void withoutInstance() {
        var report = engine().report(plan.toBuilder().instances(StoreReading.read(List.of())).build());

        assertAll(() -> assertEquals(new Populations(List.of(), List.of(plan.planId())), report.populations(),
                        "the plan is in the other population"),
                () -> assertTrue(report.qualityChain().steps().stream()
                        .allMatch(step -> step.presence() == Presence.INDETERMINATE), "no presence can be told"),
                () -> assertEquals(State.UNMEASURABLE, report.qualityChain().coverage().state(),
                        "and nothing is said about its coverage"));
        assertWritten(report);
    }

    @Test
    @DisplayName("keeps every section of a plan in which nothing ran, with its zeros and their reasons")
    void emptySections() {
        var report = engine().report(notFired(plan, QualityFixtures.GATE, QualityFixtures.SELF_REVIEW,
                QualityFixtures.CODE_REVIEW, QualityFixtures.AUTOMATIC_REVIEW, QualityFixtures.SONAR));

        assertAll(() -> assertEquals(0L, report.qualityChain().coverage().value(), "the zero is in the report"),
                () -> assertEquals(6, report.qualityChain().steps().size(), "every step has its row"),
                () -> assertEquals(1, report.footprint().size(), "the footprint section is there"),
                () -> assertNull(report.reviewRetrospective(), "a plan without a pull request has no reviews"),
                () -> assertEquals(List.of(new Missing(plan.planId(), "no_pull_request")), report.reviewMissing(),
                        "and the reason is said"));
        assertWritten(report);
    }

    @Test
    @DisplayName("shows what the plan changed beside what it said")
    void footprint() {
        var measured = engine().report(plan.toBuilder().footprint(
                QualityFixtures.footprint(references("b/B.java"))).build()).footprint().getFirst();
        var unread = engine().report(plan.toBuilder().footprint(new QualityInputs.Footprint(
                StoreReading.missing("unreadable"), StoreReading.read(List.of()), StoreReading.read(List.of()))).build())
                .footprint().getFirst();
        var noChanges = engine().report(plan.toBuilder().footprint(new QualityInputs.Footprint(
                StoreReading.read(references("b/B.java")), StoreReading.missing("no_changes"),
                StoreReading.read(List.of()))).build()).footprint().getFirst();

        assertAll(() -> assertEquals(ReportFootprint.MEASURED, measured.state(), "the capture is there"),
                () -> assertEquals(List.of("a/A.java"), measured.modifyShortfall(), "the declared file is unchanged"),
                () -> assertEquals("not_captured", unread.state(), "an unreadable record is no empty footprint"),
                () -> assertEquals(State.WITHHELD, unread.coverage().state(), "and it has no coverage figure"),
                () -> assertEquals("change_ledger_unread", noChanges.state(), "who made a change is not known"),
                () -> assertEquals("no_changes", noChanges.cause(), "with the reason of the store"),
                () -> assertEquals(List.of(), noChanges.unplanned(), "so no change is called unplanned"),
                () -> assertEquals(measured.modifyShortfall(), noChanges.modifyShortfall(),
                        "the unchanged file is known all the same"),
                () -> assertEquals(measured.declaredRealized(), noChanges.declaredRealized(),
                        "and so are the differences of the sets"),
                () -> assertEquals(measured.coverage(), noChanges.coverage(), "and the coverage is measured"));
    }

    @Test
    @DisplayName("reconciles the capture of the plan, whichever pull requests it abandoned and landed through")
    void footprintOfSeveralPullRequests() {
        var landed = plan.toBuilder().footprint(QualityFixtures.footprint(references("b/B.java"))).build();
        var requests = List.of(new PullRequest(1555, null, true), new PullRequest(1557, sha(), true),
                new PullRequest(1558, sha(), true));

        assertEquals(engine().report(landed).footprint(),
                engine().report(reviewed(landed, null, requests)).footprint(), "no pull request changes the footprint");
    }

    private static ReferencesRecord unmeasured(RealizedState state) {
        var measured = references();
        return ReferencesRecord.builder().declaredFiles(measured.declaredFiles())
                .derivedFiles(measured.derivedFiles()).unplannedChanges(List.of()).realizedFiles(List.of())
                .realizedRenames(List.of()).realizedState(state).build();
    }

    @Test
    @DisplayName("publishes a capture nobody measured with its state and cause, never as an empty one")
    void unmeasuredCapture() {
        var pending = engine().report(plan.toBuilder().footprint(QualityFixtures.footprint(
                unmeasured(RealizedState.unresolvedPending()))).build()).footprint().getFirst();
        var withoutLedger = engine().report(plan.toBuilder().footprint(new QualityInputs.Footprint(
                StoreReading.read(unmeasured(RealizedState.unresolvedPending())), StoreReading.missing("no_changes"),
                StoreReading.read(List.of()))).build()).footprint().getFirst();

        assertAll(() -> assertEquals("unresolved", pending.state(), "the state of the capture"),
                () -> assertEquals("pending", pending.cause(), "the reason it was not taken"),
                () -> assertEquals(pending, withoutLedger, "an unread change ledger does not hide it"),
                () -> assertNull(pending.declaredRealized(), "nothing was compared"),
                () -> assertEquals(ReportCount.withheld(0, "indeterminate"), pending.coverage(),
                        "and there is no coverage figure"));
    }

    @Test
    @DisplayName("names the deliverables that could not be read, without inventing any")
    void deliverablesUnread() {
        var report = engine().report(plan.toBuilder().footprint(new QualityInputs.Footprint(
                StoreReading.read(references("b/B.java")), StoreReading.read(List.of()),
                StoreReading.missing("no_deliverables"))).build());
        var footprint = report.footprint().getFirst();

        assertAll(() -> assertEquals("no_deliverables", footprint.deliverablesUnread(),
                        "the unread deliverables are named"),
                () -> assertEquals(ReportFootprint.MEASURED, footprint.state(), "the capture itself stays measured"),
                () -> assertEquals(List.of(), footprint.deliverables(), "no deliverable is invented"));
        assertWritten(report);
    }

    @Test
    @DisplayName("names deliverables read in part as unread, never beside reconciled rows")
    void partialDeliverables() {
        var scope = new DeliverableScope(1, List.of("a/A.java"));
        var report = engine().report(plan.toBuilder().footprint(new QualityInputs.Footprint(
                StoreReading.read(references("b/B.java")), StoreReading.read(List.of()),
                StoreReading.partial(List.of(scope), "refused_line"))).build());
        var footprint = report.footprint().getFirst();

        assertAll(() -> assertEquals("refused_line", footprint.deliverablesUnread(),
                        "the partial deliverables are named unread"),
                () -> assertEquals(List.of(), footprint.deliverables(), "no deliverable row is reconciled from a part"),
                () -> assertEquals(ReportFootprint.MEASURED, footprint.state(),
                        "the capture itself stays measured"));
        assertWritten(report);
    }

    @Test
    @DisplayName("treats a plan instance read in part as an indeterminate presence population")
    void partialInstances() {
        var partial = plan.toBuilder().instances(StoreReading.partial(plan.instances().content(), "refused_line"))
                .build();
        var report = engine().report(partial);

        assertAll(() -> assertEquals(new Populations(List.of(), List.of(plan.planId())), report.populations(),
                        "the plan is in the indeterminate population"),
                () -> assertTrue(report.qualityChain().steps().stream()
                                .allMatch(step -> step.presence() == Presence.INDETERMINATE),
                        "no presence can be told from a part"),
                () -> assertEquals(State.UNMEASURABLE, report.qualityChain().coverage().state(),
                        "and nothing is said about its coverage"));
        assertWritten(report);
    }

    @Test
    @DisplayName("needs the step of the report in the roster")
    void withoutReportStep() {
        var roster = QualityFixtures.roster().stream().filter(step -> step.order() < 900).toList();
        List<RetrospectiveAspectInstrument> aspects = List.of();

        assertThrows(IllegalArgumentException.class, () -> new QualityReportEngine(roster, aspects, "0.1"),
                "the end of the window is not known");
    }
}
