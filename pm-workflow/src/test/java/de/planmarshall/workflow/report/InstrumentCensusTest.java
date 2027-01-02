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
import static de.planmarshall.workflow.report.QualityFixtures.notFired;
import static de.planmarshall.workflow.report.QualityFixtures.plan;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.QualityReportRecord;
import de.planmarshall.core.store.QualityReportRecord.Note;
import de.planmarshall.core.store.QualityReportRecord.Status;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.workflow.report.QualityInputs.ProducerVersion;
import de.planmarshall.workflow.report.QualityInputs.PullRequest;

/**
 * The instruments of the report and their census (PM-WF-30, Phase Workflows § Instrument Contract). The names of the
 * instruments and their reasons are contract words of the report.
 */
@EnableGeneratorController
@DisplayName("The instruments of the report")
class InstrumentCensusTest {

    private QualityInputs plan;

    @BeforeEach
    void createPlan() {
        plan = plan();
    }

    private static QualityReportRecord.Instrument instrument(QualityReportRecord report, String name) {
        return report.instruments().stream().filter(each -> each.instrument().equals(name)).findFirst().orElseThrow();
    }

    private static RetrospectiveAspectInstrument aspect() {
        RetrospectiveAspectInstrument aspect = createMock(RetrospectiveAspectInstrument.class);
        expect(aspect.domainId()).andStubReturn("java");
        expect(aspect.instrument()).andStubReturn("java/null-safety");
        expect(aspect.declaration()).andStubReturn(new Instrument.Declaration("which packages are null-marked",
                List.of("the tree can be read"), "it reads no report"));
        return aspect;
    }

    @Test
    @DisplayName("are all in the census, the census itself too")
    void all() {
        var report = engine().report(plan);

        assertAll(() -> assertEquals(Arrays.stream(Instrument.values()).map(Instrument::wireName).toList(),
                        report.instruments().stream().map(QualityReportRecord.Instrument::instrument).toList(),
                        "every instrument stands in the report"),
                () -> assertTrue(instrument(report, "census").selfIncluded(), "the census counts itself"),
                () -> assertEquals(Instrument.values().length, report.instrumentCensus().population(),
                        "the population is all of them"),
                () -> assertEquals(report.instruments().stream()
                                .filter(each -> each.status() == Status.MEASURED).count(), report.instrumentCensus().value(),
                        "those that measured are counted"));
    }

    @Test
    @DisplayName("each say what they prove, and why their own output is outside when it is")
    void declarations() {
        var outside = Arrays.stream(Instrument.values())
                .filter(instrument -> instrument.declaration().notIncludedReason() != null).toList();

        assertTrue(Arrays.stream(Instrument.values()).map(Instrument::declaration)
                .noneMatch(declaration -> declaration.proves().isBlank()), "each proves something");
        assertEquals(EnumSet.complementOf(EnumSet.of(Instrument.POPULATIONS, Instrument.CENSUS)),
                EnumSet.copyOf(outside), "all but the two that count the report itself");
        assertTrue(outside.stream().map(Instrument::declaration)
                .noneMatch(each -> String.valueOf(each.notIncludedReason()).isBlank()), "each of those says why");
        assertEquals(Optional.of(Instrument.USAGE), Instrument.fromWireName("usage"), "the name finds the instrument");
        assertEquals(Optional.empty(), Instrument.fromWireName("java/null-safety"), "an aspect is none of them");
        assertFalse(instrument(engine().report(plan), "usage").selfIncluded(), "its own usage is written later");
    }

    @Test
    @DisplayName("that say their own output is outside do not change when the step of the report leaves records")
    void ownOutputIsOutside() {
        var own = QualityFixtures.firing(9_000, QualityFixtures.sha()).build();
        var task = own.queueTaskIds().getFirst();
        var reporting = QualityFixtures.withStep(plan, "default:plan-retrospective", own);
        var filed = QualityFixtures.finding(FindingSourceKind.CI).queueTaskId(task).build();
        var used = UsageSectionTest.row(task, MetricsRow.Phase.PHASE_6_FINALIZE, MetricsRow.SpendClass.SUBMITTED,
                HarnessUsage.fromEndpoint(10L, 1L));

        var without = engine().report(reporting);
        var with = engine().report(QualityFixtures.withFindings(reporting, filed).toBuilder()
                .usage(new QualityInputs.Usage(StoreReading.read(List.of(used)), StoreReading.read(Set.of()))).build());

        assertEquals(without, with, "the report counts nothing its own step left");
    }

    @Test
    @DisplayName("name the versions of what they read beside that of the engine")
    void versionsOfTheInput() {
        var reviewed = reviewedOnce(QualityFixtures.finding(FindingSourceKind.REVIEW)
                        .createdAt(QualityFixtures.START.plusSeconds(9_000)).build(),
                ReviewParticipationRecord.State.PARTICIPATED).toBuilder().versions(Map.of(QualityFixtures.BOT,
                List.of(new ProducerVersion(QualityFixtures.START, "1"),
                        new ProducerVersion(QualityFixtures.START.plusSeconds(8_000), "2")))).build();

        var report = engine().report(reviewed);

        assertAll(() -> assertEquals(List.of("0.1", "first@1", "first@2"),
                        instrument(report, "false_positives").versions(), "the review and the finding have their own"),
                () -> assertEquals(List.of("0.1", "first@2"), instrument(report, "escape_distance").versions(),
                        "only the finding is counted there"),
                () -> assertTrue(instrument(report, "yield").versions()
                        .contains("default:automatic-review@unstated+first@2"), "the step names its reviewer too"),
                () -> assertEquals(List.of("0.1"), instrument(report, "populations").versions(),
                        "the engine alone tells the populations"));
    }

    @Test
    @DisplayName("withhold the rate of released findings when none of a reviewer is published")
    void withheldRates() {
        var contradicting = engine().report(reviewedOnce(QualityFixtures.finding(FindingSourceKind.REVIEW).build(),
                ReviewParticipationRecord.State.PARTICIPATED_BUT_EMPTY));

        assertAll(() -> assertEquals(Status.WITHHELD, instrument(contradicting, "false_positives").status(),
                        "no rate is published"),
                () -> assertEquals("contradicting_records", instrument(contradicting, "false_positives").reason(),
                        "the reason of the rates is that of the instrument"));
    }

    /** The plan with one review in a state, one finding, and a second reviewer that never came. */
    private QualityInputs reviewedOnce(Finding finding, ReviewParticipationRecord.State state) {
        var merged = QualityFixtures.sha();
        return QualityFixtures.withFindings(QualityFixtures.reviewed(plan,
                new QualityInputs.Roster(true, Set.of(QualityFixtures.BOT), Set.of(QualityFixtures.OTHER_BOT)),
                List.of(new PullRequest(1, merged, true)),
                QualityFixtures.review(1, QualityFixtures.BOT, state, merged)), finding);
    }

    @ParameterizedTest(name = "{0}: {1} for {2}")
    @CsvSource({"bypass_audit, WITHHELD, unestablished", "gate_escapes, WITHHELD, unestablished",
            "false_positives, WITHHELD, unestablished", "gate_escapes, WITHHELD, no_gate_ran",
            "usage, UNMEASURED, no_steps", "presence, UNMEASURED, no_steps",
            "escape_distance, UNMEASURED, no_steps",
            "footprint, UNMEASURED, change_ledger_unread",
            "second_reading, UNMEASURED, no_readings", "usage, UNMEASURED, no_reentries"})
    @DisplayName("name the store or the verdict that keeps them from measuring")
    void lacks(String name, Status status, String reason) {
        var reviewed = QualityFixtures.reviewed(plan, null, List.of(new PullRequest(1, QualityFixtures.sha(), true)));
        var inputs = switch (reason) {
            case "no_steps" -> reviewed.toBuilder().steps(StoreReading.missing(reason)).build();
            case "no_gate_ran" -> QualityFixtures.reviewed(plan, new QualityInputs.Roster(true,
                    Set.of(QualityFixtures.BOT), Set.of()), List.of(new PullRequest(1, QualityFixtures.sha(), true)))
                    .toBuilder()
                    .steps(StoreReading.read(Map.of())).build();
            case "change_ledger_unread" -> reviewed.toBuilder().footprint(new QualityInputs.Footprint(
                    plan.footprint().references(), StoreReading.missing(reason),
                    StoreReading.read(List.of()))).build();
            case "no_readings" -> reviewed.toBuilder().codeReadings(StoreReading.missing(reason)).build();
            case "no_reentries" -> reviewed.toBuilder().usage(new QualityInputs.Usage(
                    reviewed.usage().rows(), StoreReading.missing(reason))).build();
            default -> reviewed;
        };

        var instrument = instrument(engine().report(inputs), name);

        assertAll(() -> assertEquals(status, instrument.status(), "it could not measure all"),
                () -> assertEquals(reason, instrument.reason(), "and it says what is missing"));
    }

    @Test
    @DisplayName("tell unread waivers from a merge without a review")
    void unreadWaivers() {
        var reviews = new QualityInputs.Reviews(StoreReading.read(
                        new QualityInputs.Roster(true, Set.of(QualityFixtures.BOT), Set.of())),
                StoreReading.read(List.of()), StoreReading.read(List.of(new PullRequest(1, QualityFixtures.sha(),
                        true))), StoreReading.missing("no_waivers"));

        var report = engine().report(plan.toBuilder().reviews(reviews).build());

        assertAll(() -> assertEquals("no_waivers", instrument(report, "bypass_audit").reason(),
                        "the audit names the store"),
                () -> assertEquals(List.of(), report.reviewRetrospective().pullRequests().getFirst().bypasses(),
                        "no merge is called a bypass"));
    }

    @Test
    @DisplayName("say why they did not measure, and none of them fails the report")
    void notMeasured() {
        var unread = engine().report(plan.toBuilder().findings(StoreReading.missing("unreadable"))
                .instances(StoreReading.read(List.of())).build());

        assertAll(() -> assertEquals(Status.UNMEASURED, instrument(unread, "yield").status(),
                        "no yield without a ledger"),
                () -> assertEquals("unreadable", instrument(unread, "yield").reason(), "with the reason of the store"),
                () -> assertEquals("no_plan_instance", instrument(unread, "presence").reason(),
                        "no instance, no presence"),
                () -> assertEquals("no_pull_request", instrument(unread, "bypass_audit").reason(),
                        "no pull request, no audit"),
                () -> assertEquals(Status.WITHHELD, instrument(engine().report(plan), "second_reading").status(),
                        "one reading withholds the second"),
                () -> assertEquals(Status.MEASURED, instrument(unread, "census").status(), "the census always counts"));
    }

    @Test
    @DisplayName("name a merged pull request of which nobody knows whether its head was reviewed")
    void unestablishedTree() {
        var merged = QualityFixtures.sha();
        var roster = new QualityInputs.Roster(true, Set.of(QualityFixtures.BOT), Set.of());
        var unnamed = QualityFixtures.review(7, QualityFixtures.BOT,
                ReviewParticipationRecord.State.PARTICIPATED, null).toBuilder().headAtObservation(merged).build();

        var report = engine().report(QualityFixtures.reviewed(plan, roster, List.of(new PullRequest(7, merged, true)),
                unnamed));

        assertEquals(List.of(new Note(plan.planId(), "unestablished",
                        "#7: no review is known to cover %s".formatted(merged))),
                instrument(report, "reviewed_tree").findings(), "a missing answer is no clean one");
    }

    @Test
    @DisplayName("mark the review instruments unmeasured when the roster cannot be read")
    void unreadRoster() {
        var reviews = new QualityInputs.Reviews(StoreReading.missing("no_roster"), StoreReading.read(List.of()),
                StoreReading.read(List.of(new PullRequest(1, QualityFixtures.sha(), true))),
                StoreReading.read(List.of()));
        var report = engine().report(plan.toBuilder().reviews(reviews).build());

        assertAll(() -> assertEquals(Status.UNMEASURED, instrument(report, "bypass_audit").status(),
                        "the audit cannot say"),
                () -> assertEquals("no_roster", instrument(report, "bypass_audit").reason(),
                        "and names the unread roster"),
                () -> assertEquals(Status.UNMEASURED, instrument(report, "review_deficit").status(),
                        "the deficit cannot be assessed"),
                () -> assertEquals(Status.UNMEASURED, instrument(report, "reviewer_coverage").status(),
                        "nor can the coverage be counted"));
    }

    @Test
    @DisplayName("declare the step records as a precondition when they do not measure without them")
    void preconditionOfTheSteps() {
        var report = engine().report(plan.toBuilder().steps(StoreReading.missing("no_steps")).build());

        assertEquals(List.of(), report.instruments().stream().filter(each -> "no_steps".equals(each.reason()))
                .filter(each -> !each.falsifiablePreconditions().contains("the step records can be read"))
                .map(QualityReportRecord.Instrument::instrument).toList(), "each names what it needs");
    }

    @Test
    @DisplayName("get no reason and no finding without a text")
    void blankTexts() {
        List<RetrospectiveAspectInstrument.Observation> none = List.of();

        assertAll(() -> assertThrows(IllegalArgumentException.class, () -> StoreReading.missing(" "),
                        "a store says why it was not read"),
                () -> assertThrows(IllegalArgumentException.class, () -> StoreReading.partial(List.of(), " "),
                        "a part-read store says why it was read in part"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new RetrospectiveAspectInstrument.Result("", none), "an aspect says why it did not look"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new RetrospectiveAspectInstrument.Observation("", "de.example"),
                        "a finding has a code of its own"));
    }

    @Test
    @DisplayName("refuse a partial reading without content or beside a missing reason")
    void contradictoryStoreReading() {
        var missingReason = "unreadable";
        var partialReason = "refused_line";

        assertAll(() -> assertThrows(IllegalArgumentException.class,
                        () -> new StoreReading<>(null, missingReason, partialReason),
                        "a partial reading has its content"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new StoreReading<>(null, null, partialReason),
                        "a partial reading is not a missing store"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new StoreReading<>(List.of(), missingReason, partialReason),
                        "a store is read or missing, not both"));
    }

    @Test
    @DisplayName("treat a store read in part as unread by the instruments that need it")
    void partialInputs() {
        var used = UsageSectionTest.row(QualityFixtures.task(), MetricsRow.Phase.PHASE_6_FINALIZE,
                MetricsRow.SpendClass.SUBMITTED, HarnessUsage.fromEndpoint(10L, 1L));
        var steps = engine().report(plan.toBuilder()
                .steps(StoreReading.partial(QualityFixtures.steps(plan), "refused_line")).build());
        var ledger = engine().report(plan.toBuilder().findings(StoreReading.partial(List.of(), "refused_line"))
                .build());
        var readings = engine().report(plan.toBuilder().codeReadings(StoreReading.partial(1, "refused_line"))
                .build());
        var usage = engine().report(plan.toBuilder().usage(new QualityInputs.Usage(
                StoreReading.partial(List.of(used), "refused_line"), StoreReading.read(Set.of()))).build());
        var roster = engine().report(plan.toBuilder().reviews(new QualityInputs.Reviews(
                StoreReading.partial(new QualityInputs.Roster(true, Set.of(QualityFixtures.BOT), Set.of()),
                        "refused_line"), StoreReading.read(List.of()),
                StoreReading.read(List.of(new PullRequest(1, QualityFixtures.sha(), true))),
                StoreReading.read(List.of()))).build());

        assertAll(() -> assertEquals("refused_line", instrument(steps, "presence").reason(),
                        "presence names the partial step records"),
                () -> assertEquals(Status.UNMEASURED, instrument(steps, "coverage").status(),
                        "coverage cannot measure from a part"),
                () -> assertEquals(Status.UNMEASURED, instrument(ledger, "yield").status(),
                        "yield cannot measure from a partial ledger"),
                () -> assertEquals("refused_line", instrument(ledger, "escape_distance").reason(),
                        "the distance names the partial ledger"),
                () -> assertEquals(Status.UNMEASURED, instrument(readings, "second_reading").status(),
                        "the second reading cannot count from a part"),
                () -> assertEquals("refused_line", instrument(readings, "second_reading").reason(),
                        "and names the partial count"),
                () -> assertEquals(Status.UNMEASURED, instrument(usage, "usage").status(),
                        "usage cannot count from partial rows"),
                () -> assertEquals("refused_line", instrument(usage, "usage").reason(),
                        "and names the partial rows"),
                () -> assertEquals(Status.UNMEASURED, instrument(roster, "review_deficit").status(),
                        "the deficit cannot assess a partial roster"),
                () -> assertEquals("refused_line", instrument(roster, "review_deficit").reason(),
                        "and names the partial roster"));
    }

    @Test
    @DisplayName("name what they found")
    void findings() {
        var report = engine().report(notFired(plan, QualityFixtures.SONAR));

        assertEquals(List.of(new Note(plan.planId(), "admitted_not_fired", QualityFixtures.SONAR)),
                instrument(report, "presence").findings(), "the step that never ran is named");
    }

    @Test
    @DisplayName("hold the aspect of a domain only when the domain was detected")
    void aspectOfADomain() {
        var aspect = aspect();
        var java = plan.toBuilder().detectedDomains(StoreReading.read(Set.of("java"))).build();
        expect(aspect.examine(java)).andReturn(new RetrospectiveAspectInstrument.Result(null,
                List.of(new RetrospectiveAspectInstrument.Observation("not_marked", "de.example"))));
        replay(aspect);

        var detected = engine(aspect).report(java);
        var other = engine(aspect).report(plan.toBuilder().detectedDomains(StoreReading.read(Set.of("documentation")))
                .build());

        assertAll(() -> assertEquals(List.of(new Note(plan.planId(), "not_marked", "de.example")),
                        instrument(detected, "java/null-safety").findings(), "the aspect found something"),
                () -> assertEquals(Instrument.values().length + 1L, detected.instrumentCensus().population(),
                        "the census counts the aspect"),
                () -> assertEquals(Instrument.values().length, other.instruments().size(),
                        "the aspect of another domain is not there"));
        verify(aspect);
    }

    @Test
    @DisplayName("hold an aspect unmeasured and not left out when the detected domains cannot be read")
    void unreadDetectedDomains() {
        var aspect = aspect();
        replay(aspect);
        var report = engine(aspect).report(plan.toBuilder()
                .detectedDomains(StoreReading.missing("no_domains")).build());
        var partial = engine(aspect).report(plan.toBuilder()
                .detectedDomains(StoreReading.partial(Set.of("java"), "refused_line")).build());
        var result = instrument(report, "java/null-safety");
        var partialResult = instrument(partial, "java/null-safety");

        assertAll(() -> assertEquals(Status.UNMEASURED, result.status(), "the aspect is in the report"),
                () -> assertEquals("no_domains", result.reason(), "and says that its domains were not read"),
                () -> assertEquals(Instrument.values().length + 1L, report.instrumentCensus().population(),
                        "the census counts the unmeasured aspect"),
                () -> assertEquals(Status.UNMEASURED, partialResult.status(),
                        "a partial domain set leaves the aspect unmeasured"),
                () -> assertEquals("refused_line", partialResult.reason(),
                        "and names why the domains were read in part"),
                () -> assertEquals(Instrument.values().length + 1L, partial.instrumentCensus().population(),
                        "the census still counts that aspect"));
    }

    @Test
    @DisplayName("hold an aspect that could not look, with its reason")
    void unmeasuredAspect() {
        var aspect = aspect();
        var java = plan.toBuilder().detectedDomains(StoreReading.read(Set.of("java"))).build();
        expect(aspect.examine(java)).andReturn(new RetrospectiveAspectInstrument.Result("tree_gone", List.of()));
        replay(aspect);

        var result = instrument(engine(aspect).report(java), "java/null-safety");

        assertAll(() -> assertEquals(Status.UNMEASURED, result.status(), "the aspect could not look"),
                () -> assertEquals("tree_gone", result.reason(), "and it says why it did not"));
    }

    @Test
    @DisplayName("have one name each")
    void names() {
        var aspect = aspect();
        replay(aspect);

        assertThrows(IllegalArgumentException.class, () -> engine(aspect, aspect), "two of one name cannot be told");
    }

    @Test
    @DisplayName("are counted with a reason when none of them measured")
    void nothingMeasured() {
        var none = QualityReportRecord.Instrument.builder().instrument("yield").versions(List.of("0.1"))
                .proves("something").falsifiablePreconditions(List.of()).selfIncluded(true)
                .status(Status.UNMEASURED).reason("unreadable").findings(List.of()).build();

        assertEquals(ReportCount.measured(0, 1, ZeroReason.NO_COUNT), InstrumentCensus.count(List.of(none)),
                "the zero has its reason");
    }
}
