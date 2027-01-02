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
import static de.planmarshall.workflow.report.QualityFixtures.CODE_REVIEW;
import static de.planmarshall.workflow.report.QualityFixtures.GATE;
import static de.planmarshall.workflow.report.QualityFixtures.LATE;
import static de.planmarshall.workflow.report.QualityFixtures.OTHER_BOT;
import static de.planmarshall.workflow.report.QualityFixtures.SELF_REVIEW;
import static de.planmarshall.workflow.report.QualityFixtures.SONAR;
import static de.planmarshall.workflow.report.QualityFixtures.START;
import static de.planmarshall.workflow.report.QualityFixtures.engine;
import static de.planmarshall.workflow.report.QualityFixtures.finding;
import static de.planmarshall.workflow.report.QualityFixtures.firing;
import static de.planmarshall.workflow.report.QualityFixtures.notFired;
import static de.planmarshall.workflow.report.QualityFixtures.plan;
import static de.planmarshall.workflow.report.QualityFixtures.resolved;
import static de.planmarshall.workflow.report.QualityFixtures.sha;
import static de.planmarshall.workflow.report.QualityFixtures.switchedOff;
import static de.planmarshall.workflow.report.QualityFixtures.withFindings;
import static de.planmarshall.workflow.report.QualityFixtures.withStep;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingPhase;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.State;
import de.planmarshall.core.store.ReportCount.Stratum;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportQualityChain;
import de.planmarshall.core.store.ReportQualityChain.Presence;
import de.planmarshall.core.store.ReportQualityChain.Stage;
import de.planmarshall.core.store.ReportQualityChain.StepRow;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.report.QualityInputs.ProducerVersion;

/**
 * The quality chain of the report (PM-WF-30, Phase Workflows § Quality Chain). The states, the reasons and the stages
 * are contract words of the report.
 */
@EnableGeneratorController
@DisplayName("The quality chain")
class QualityChainTest {

    private QualityInputs plan;

    @BeforeEach
    void createPlan() {
        plan = plan();
    }

    private static ReportQualityChain chain(QualityInputs inputs) {
        return engine().report(inputs).qualityChain();
    }

    private static StepRow row(ReportQualityChain chain, String step) {
        return chain.steps().stream().filter(row -> row.stepId().equals(step)).findFirst().orElseThrow();
    }

    private static Presence presence(QualityInputs inputs, String step) {
        return row(chain(inputs), step).presence();
    }

    @Test
    @DisplayName("has a row for each step that files findings, derived from what the steps declare")
    void stepSet() {
        assertEquals(List.of(GATE, SELF_REVIEW, CODE_REVIEW, AUTOMATIC_REVIEW, SONAR, LATE),
                chain(plan).steps().stream().map(StepRow::stepId).toList(), "the push files nothing");
    }

    @Test
    @DisplayName("tells a step that ran, was refused, never ran, was left out or runs after the report")
    void presences() {
        var refused = withStep(plan, SONAR, firing(400, sha()).refused("no_provider").build());
        var left = chain(switchedOff(plan, CODE_REVIEW));

        assertAll(() -> assertEquals(Presence.FIRED, presence(plan, SONAR), "the step ran on the last commit"),
                () -> assertEquals(Presence.FIRED_BUT_REFUSED, presence(refused, SONAR), "its provider refused"),
                () -> assertEquals(Presence.ADMITTED_NOT_FIRED, presence(notFired(plan, SONAR), SONAR),
                        "it was admitted and has no firing"),
                () -> assertEquals(Presence.NOT_ADMITTED, row(left, CODE_REVIEW).presence(),
                        "the posture left the step out"),
                () -> assertEquals("posture", row(left, CODE_REVIEW).reason(), "with the reason of the prune"),
                () -> assertEquals(Presence.AFTER_WINDOW, presence(plan, LATE), "it runs after the report"),
                () -> assertEquals("cannot tell a caller", row(left, CODE_REVIEW).structuralLimit(),
                        "the declared limit stands beside it"),
                () -> assertEquals("checked", row(left, SONAR).assuranceVerdict(), "the verdict stands beside it"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"SKIPPED, no_change, no_change", "SKIPPED, , skipped", "RUNNING, , running"})
    @DisplayName("takes a step that was skipped or is still open for none that ran, and says why")
    void didNotRun(Firing.Outcome outcome, @Nullable String skipReason, String reason) {
        var steps = new HashMap<>(QualityFixtures.steps(plan));
        steps.put(SONAR, QualityFixtures.fired(firing(400, sha()).outcome(outcome).build())
                .withSkipReason(skipReason).withAssuranceVerdict(null));

        var chain = chain(withFindings(plan, finding(FindingSourceKind.ANALYSIS).build()).toBuilder()
                .steps(StoreReading.read(steps)).build());

        assertAll(() -> assertEquals(Presence.ADMITTED_NOT_FIRED, row(chain, SONAR).presence(),
                        "no firing of the step ran"),
                () -> assertEquals(reason, row(chain, SONAR).reason(), "the record says why it did not run"),
                () -> assertEquals(0, row(chain, SONAR).firings(), "and there is no firing to count"),
                () -> assertEquals(StepRow.UNADJUDICATED, row(chain, SONAR).assuranceVerdict(),
                        "a record without a verdict is no pass"),
                () -> assertEquals(ReportCount.measured(4, 5, ZeroReason.STARVED), chain.coverage(),
                        "the step is not covered"),
                () -> assertEquals(1L, chain.unattributed().value(), "it cannot have filed the finding"));
    }

    @Test
    @DisplayName("counts a step that ran and was skipped later as one that ran, over the firings in which it did")
    void skippedLater() {
        var row = row(chain(withStep(plan, SONAR, firing(400, sha()).build(),
                firing(3_000, sha()).outcome(Firing.Outcome.SKIPPED).build())), SONAR);

        assertAll(() -> assertEquals(Presence.FIRED, row.presence(), "the first firing ran"),
                () -> assertEquals(1, row.firings(), "the skipped one did not"));
    }

    @Test
    @DisplayName("shows three steps that were admitted and never ran as three entries")
    void threeNotFired() {
        var missing = List.of(GATE, CODE_REVIEW, SONAR);
        var failed = firing(100, sha()).outcome(Firing.Outcome.FAILED).build();
        var repeated = withStep(plan, SELF_REVIEW, failed, firing(150, sha()).build());

        var chain = chain(notFired(repeated, missing.toArray(String[]::new)));

        assertAll(() -> assertEquals(2, row(chain, SELF_REVIEW).firings(), "one row counts both firings"),
                () -> assertEquals(missing, chain.steps().stream()
                                .filter(row -> row.presence() == Presence.ADMITTED_NOT_FIRED).map(StepRow::stepId).toList(),
                        "each of them is named"),
                () -> assertEquals(ReportCount.measured(2, 5, ZeroReason.STARVED), chain.coverage(),
                        "two of the five steps ran"),
                () -> assertEquals(ReportCount.measured(5, 5, ZeroReason.GATED), chain.admitted(),
                        "all five steps were admitted"));
    }

    @Test
    @DisplayName("does not raise the coverage when a gate is switched off")
    void coverageOfASwitchedOffGate() {
        var notRun = chain(notFired(plan, SONAR));
        var off = chain(switchedOff(notFired(plan, SONAR), SONAR));

        assertAll(() -> assertEquals(notRun.coverage(), off.coverage(), "the gate did not run either way"),
                () -> assertEquals(ReportCount.measured(4, 5, ZeroReason.STARVED), off.coverage(),
                        "the gate stays in the population"),
                () -> assertEquals(ReportCount.measured(4, 5, ZeroReason.GATED), off.admitted(),
                        "the smaller set is said beside it"),
                () -> assertEquals(ZeroReason.GATED, chain(switchedOff(plan, GATE, SELF_REVIEW, CODE_REVIEW,
                        AUTOMATIC_REVIEW, SONAR)).coverage().zeroReason(), "no gate was admitted at all"),
                () -> assertEquals(ZeroReason.STARVED, chain(notFired(plan, GATE, SELF_REVIEW, CODE_REVIEW,
                        AUTOMATIC_REVIEW, SONAR)).coverage().zeroReason(), "no admitted gate ran"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {GATE, SELF_REVIEW, CODE_REVIEW, AUTOMATIC_REVIEW, SONAR})
    @DisplayName("never covers more without a gate than with it, whichever gate it is")
    void coverageWithoutAGate(String gate) {
        var with = chain(plan).coverage();
        var without = chain(switchedOff(plan, gate)).coverage();

        assertAll(() -> assertEquals(ReportCount.measured(5, 5, ZeroReason.STARVED), with, "every one of them ran"),
                () -> assertEquals(ReportCount.measured(4, 5, ZeroReason.STARVED), without,
                        "the gate is missing from the figure"));
    }

    @Test
    @DisplayName("reads the version of the plan instance that was in force when the step would have run")
    void instanceInForce() {
        var first = switchedOff(plan, CODE_REVIEW).instances().orElse(List.of()).getFirst();
        var last = QualityFixtures.instance(plan.planId(), 2, START.plusSeconds(350),
                plan.instances().orElse(List.of()).getFirst().steps().phase6(), List.of());

        var readmittedLater = notFired(plan, CODE_REVIEW).toBuilder()
                .instances(StoreReading.read(List.of(first, last))).build();

        assertEquals(Presence.NOT_ADMITTED, presence(readmittedLater, CODE_REVIEW),
                "the next step ran under the first version");
    }

    @Test
    @DisplayName("counts what a step found over its firings, and tells the committed from the released")
    void yields() {
        var task = QualityFixtures.steps(plan).get(SELF_REVIEW).firings().getFirst().queueTaskIds().getFirst();
        var chain = chain(withFindings(plan,
                resolved(FindingSourceKind.SELF_REVIEW, Resolution.FIXED).build(),
                resolved(FindingSourceKind.SELF_REVIEW, Resolution.ACCEPTED).build(),
                resolved(FindingSourceKind.SELF_REVIEW, Resolution.REJECTED).build(),
                finding(FindingSourceKind.QGATE).queueTaskId(task).build()));

        var found = row(chain, SELF_REVIEW).found();

        assertAll(() -> assertEquals(ReportCount.measured(2, 1, ZeroReason.FIRED).over(1, 1),
                        found.committed(),
                        "two were taken on in one firing"),
                () -> assertEquals(1L, found.released().value(), "one finding was refuted"),
                () -> assertEquals(2L, found.scored().value(), "fixed and rejected ones are scored"),
                () -> assertEquals(1L, found.recordedDecisions().value(), "an accepted one is a decision"),
                () -> assertEquals(1L, found.bySource().get(FindingSourceKind.QGATE).value(),
                        "the task of the step filed it"),
                () -> assertEquals(ZeroReason.STRUCTURAL, found.bySource().get(FindingSourceKind.ANALYSIS)
                        .zeroReason(), "the step files no such finding"),
                () -> assertEquals(ZeroReason.FIRED, row(chain, SONAR).found().committed().zeroReason(),
                        "the step ran and found nothing"),
                () -> assertNull(row(chain, LATE).found(), "a step that did not run has no yield"),
                () -> assertEquals(ReportCount.measured(2, 5, ZeroReason.FIRED).over(1, 1),
                        chain.found().committed(), "the sum stands over all firings and one ledger"));
    }

    @Test
    @DisplayName("gives a finding no step of the plan can have filed to none")
    void unattributed() {
        var chain = chain(withFindings(notFired(plan, SONAR), finding(FindingSourceKind.ANALYSIS).build(),
                finding(FindingSourceKind.CI).build(), finding(FindingSourceKind.SELF_REVIEW).build()));

        assertEquals(ReportCount.measured(2, 3, ZeroReason.FIRED).over(1, 1), chain.unattributed(),
                "the step of the analysis did not run");
    }

    @Test
    @DisplayName("never pools the firings of two versions of a step")
    void versions() {
        var again = withStep(plan, SELF_REVIEW, firing(100, sha()).build(),
                firing(3_000, sha()).cause(Firing.Cause.LOOP_BACK).build());
        var early = resolved(FindingSourceKind.SELF_REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(200)).build();
        var late = resolved(FindingSourceKind.SELF_REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(3_100))
                .build();

        var committed = row(chain(withFindings(again, early, late, late).toBuilder().versions(Map.of(SELF_REVIEW,
                List.of(new ProducerVersion(START, "1.0"), new ProducerVersion(START.plusSeconds(2_000), "1.1"))))
                .build()), SELF_REVIEW).found().committed();

        assertAll(() -> assertEquals(ReportCount.VERSIONS_DIFFER, committed.withheldReason(),
                        "the versions are not added up"),
                () -> assertEquals(List.of(new Stratum(SELF_REVIEW + "@1.0", one(1)),
                        new Stratum(SELF_REVIEW + "@1.1", one(2))), committed.strata(), "each version stands alone"));
    }

    @Test
    @DisplayName("never pools what two versions of a reviewer found in one step, whose own version stayed")
    void versionsOfAReviewer() {
        var early = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(500)).build();
        var late = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(3_100)).build();
        var chain = chain(withFindings(plan, early, late, late).toBuilder().versions(Map.of(BOT, List.of(
                new ProducerVersion(START, "1"), new ProducerVersion(START.plusSeconds(2_000), "2")))).build());
        var strata = List.of(new Stratum(AUTOMATIC_REVIEW + "@unstated+first@1", one(1)),
                new Stratum(AUTOMATIC_REVIEW + "@unstated+first@2", one(2)));

        assertAll(() -> assertEquals(strata, row(chain, AUTOMATIC_REVIEW).found().committed().strata(),
                        "each version of the reviewer stands alone"),
                () -> assertEquals(1, row(chain, AUTOMATIC_REVIEW).firings(), "the step ran once all the same"),
                () -> assertEquals(ReportCount.VERSIONS_DIFFER, chain.found().committed().withheldReason(),
                        "nor does the figure over all steps add them"));
    }

    @Test
    @DisplayName("counts a silent review of an older version of the reviewer as a population of its own")
    void versionOfASilentReview() {
        var reviewed = QualityFixtures.reviewed(plan, null, List.of(), QualityFixtures.review(1, BOT,
                ReviewParticipationRecord.State.PARTICIPATED_BUT_EMPTY, sha()));
        var late = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(9_000)).build();

        var chain = chain(withFindings(reviewed, late).toBuilder().versions(Map.of(BOT, List.of(
                new ProducerVersion(START, "9"), new ProducerVersion(START.plusSeconds(8_000), "10")))).build());

        assertAll(() -> assertEquals(ReportCount.VERSIONS_DIFFER, row(chain, AUTOMATIC_REVIEW).found().committed()
                        .withheldReason(), "the silent review is not pooled with it"),
                () -> assertEquals(List.of("unstated+first@9", "unstated+first@10"),
                        row(chain, AUTOMATIC_REVIEW).versions(), "the versions stand in their order"));
    }

    @Test
    @DisplayName("keeps a figure whole when no reviewer that took part in the step changed")
    void reviewersWithoutPart() {
        var beforeTheStep = finding(FindingSourceKind.REVIEW).botKind(OTHER_BOT).createdAt(START.plusSeconds(100))
                .build();
        var comment = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(START.plusSeconds(500)).build();
        var ofAPerson = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).botKind(null)
                .createdAt(START.plusSeconds(3_100)).build();
        var changed = List.of(new ProducerVersion(START, "1"), new ProducerVersion(START.plusSeconds(2_000), "2"));

        var row = row(chain(withFindings(plan, beforeTheStep, comment, ofAPerson).toBuilder()
                .versions(Map.of(BOT, changed, OTHER_BOT, changed)).build()), AUTOMATIC_REVIEW);

        assertAll(() -> assertEquals(one(2), row.found().committed(), "the comments of both are one figure"),
                () -> assertEquals(List.of("unstated+first@1"), row.versions(),
                        "only the reviewer that commented is named"));
    }

    @Test
    @DisplayName("dates a review that was seen again after a push by when it was made")
    void staleReview() {
        var loopBack = withStep(plan, AUTOMATIC_REVIEW, firing(400, sha()).build(),
                firing(3_000, sha()).cause(Firing.Cause.LOOP_BACK).build());
        var made = START.plusSeconds(500);
        var stale = QualityFixtures.review(1, BOT, ReviewParticipationRecord.State.PARTICIPATED_STALE, sha())
                .toBuilder().evidence(new ReviewParticipationRecord.Evidence(
                ReviewParticipationRecord.Evidence.Kind.values()[0], "review-1", made, null)).build();
        var reviewed = QualityFixtures.reviewed(loopBack, new QualityInputs.Roster(true, Set.of(BOT), Set.of()), List.of(
                new QualityInputs.PullRequest(1, null, true)), stale);
        var comment = resolved(FindingSourceKind.REVIEW, Resolution.FIXED).createdAt(made).build();

        var report = engine().report(withFindings(reviewed, comment).toBuilder().versions(Map.of(BOT, List.of(
                new ProducerVersion(START, "1"), new ProducerVersion(START.plusSeconds(2_000), "2")))).build());

        assertAll(() -> assertEquals(List.of("unstated+first@1"),
                        row(report.qualityChain(), AUTOMATIC_REVIEW).versions(), "the newer version did nothing"),
                () -> assertEquals(ReportCount.measured(1, 1, ZeroReason.FIRED), report.reviewRetrospective()
                        .reviewers().getFirst().findings(), "nor are the findings of the reviewer split"));
    }

    @Test
    @DisplayName("never pools two versions of a producer in the figures over all findings either")
    void versionsOfAllFigures() {
        var again = withStep(plan, SELF_REVIEW, firing(100, sha()).build(),
                firing(3_000, sha()).cause(Firing.Cause.LOOP_BACK).build());
        var early = finding(FindingSourceKind.SELF_REVIEW).createdAt(START.plusSeconds(200)).build();
        var late = finding(FindingSourceKind.SELF_REVIEW).createdAt(START.plusSeconds(3_100)).build();

        var chain = chain(withFindings(again, early, late, late).toBuilder().versions(Map.of(SELF_REVIEW,
                List.of(new ProducerVersion(START, "1.0"), new ProducerVersion(START.plusSeconds(2_000), "1.1"))))
                .build());

        var distance = chain.escapeDistance().get(Stage.SELF_REVIEW);
        assertAll(() -> assertEquals(ReportCount.VERSIONS_DIFFER, distance.withheldReason(),
                        "the stage has no common figure"),
                () -> assertEquals(List.of(1L, 2L), distance.strata().stream().map(each -> each.count().value())
                        .toList(), "each version has its own"),
                () -> assertEquals(ReportCount.VERSIONS_DIFFER, chain.unattributed().withheldReason(),
                        "nor has the share of the unattributed"),
                () -> assertEquals(ReportCount.VERSIONS_DIFFER, chain.apart().get(FindingSourceKind.QGATE)
                        .withheldReason(), "nor has a source apart"));
    }

    @Test
    @DisplayName("says of a source that the step filing it ran, though the other steps never file it")
    void pooledSource() {
        var bySource = chain(plan).found().bySource();

        assertAll(() -> assertEquals(ReportCount.measured(0, 1, ZeroReason.FIRED).over(1, 1),
                        bySource.get(FindingSourceKind.ANALYSIS), "one step looks for it and found nothing"),
                () -> assertEquals(ReportCount.measured(0, 5, ZeroReason.STRUCTURAL).over(1, 1),
                        bySource.get(FindingSourceKind.QGATE), "no step looks for it"));
    }

    @Test
    @DisplayName("attributes nothing in a plan whose instance or step records are missing, and says why")
    void indeterminate() {
        var found = withFindings(plan, finding(FindingSourceKind.CI).build());
        var without = chain(found.toBuilder().instances(StoreReading.read(List.of())).build());
        var unreadInstance = chain(found.toBuilder().instances(StoreReading.missing("no_header")).build());
        var unreadSteps = chain(found.toBuilder().steps(StoreReading.missing("no_status")).build());

        assertAll(() -> assertEquals("no_plan_instance", without.unattributed().withheldReason(),
                        "nobody knows which steps ran"),
                () -> assertEquals("no_header", unreadInstance.unattributed().withheldReason(),
                        "an unread instance is no missing one"),
                () -> assertEquals("no_status", unreadSteps.unattributed().withheldReason(), "nor are unread steps"),
                () -> assertTrue(unreadSteps.steps().stream()
                        .allMatch(step -> step.presence() == Presence.INDETERMINATE), "no step reads as not fired"),
                () -> assertEquals(1L, without.escapeDistance().get(Stage.BUILD).value(),
                        "the stage of a finding needs no step"));
    }

    @Test
    @DisplayName("leaves out what came after the report, as in the archive of a landed plan")
    void window() {
        var report = firing(9_000, sha()).build();
        var audit = firing(9_500, sha()).build();
        var archived = withStep(withStep(plan, "default:plan-retrospective", report), LATE, audit);
        var inside = finding(FindingSourceKind.CI).build();

        var chain = chain(withFindings(archived, inside,
                finding(FindingSourceKind.SECURITY_AUDIT).queueTaskId(audit.queueTaskIds().getFirst()).build(),
                finding(FindingSourceKind.CI).createdAt(START.plusSeconds(9_100)).build()));

        assertEquals(chain(withFindings(plan, inside)).escapeDistance(), chain.escapeDistance(),
                "one finding of the three is left");
        assertEquals(1L, chain.unattributed().population(), "it is the only one the report had");
    }

    @Test
    @DisplayName("gives a finding of an open or skipped firing to none, not to the firing before it")
    void findingOfAFiringThatDidNotRun() {
        var open = firing(3_000, sha()).cause(Firing.Cause.LOOP_BACK).outcome(Firing.Outcome.RUNNING).build();
        var looped = withStep(plan, SELF_REVIEW, firing(100, sha()).build(), open);

        var chain = chain(withFindings(looped, finding(FindingSourceKind.SELF_REVIEW)
                .queueTaskId(open.queueTaskIds().getFirst()).build()));
        var withoutTask = chain(withFindings(looped, finding(FindingSourceKind.SELF_REVIEW)
                .createdAt(START.plusSeconds(3_100)).build()));

        assertAll(() -> assertEquals(0L, row(chain, SELF_REVIEW).found().bySource()
                        .get(FindingSourceKind.SELF_REVIEW).value(), "the first firing did not find it"),
                () -> assertEquals(1L, chain.unattributed().value(), "no firing that ran filed it"),
                () -> assertEquals(0L, row(withoutTask, SELF_REVIEW).found().bySource()
                        .get(FindingSourceKind.SELF_REVIEW).value(), "nor when the daemon filed it without a task"),
                () -> assertEquals(1L, withoutTask.unattributed().value(), "it belongs to the open firing"));
    }

    @ParameterizedTest(name = "{0} at {1}: {2}")
    @CsvSource({"PHASE_6_FINALIZE, -10, 1", "PHASE_6_FINALIZE, 10, 0", ", 10, 0", "PHASE_5_EXECUTE, 10, 1"})
    @DisplayName("gives a finding made before the step ran, or in another phase, to none")
    void findingOfAnotherPhase(@Nullable FindingPhase phase, long after, long unattributed) {
        var chain = chain(withFindings(plan, finding(FindingSourceKind.COMPILER).phase(phase)
                .createdAt(START.plusSeconds(after)).build()));

        assertAll(() -> assertEquals(unattributed, chain.unattributed().value(), "the findings of no step"),
                () -> assertEquals(1 - unattributed, row(chain, GATE).found().bySource()
                        .get(FindingSourceKind.COMPILER).value(), "the findings of the gate"));
    }

    @Test
    @DisplayName("keeps the versions of a producer apart in a plan without an instance, and between two plans")
    void versionsWithoutPresence() {
        var versions = Map.of(SELF_REVIEW, List.of(new ProducerVersion(START, "1.0"),
                new ProducerVersion(START.plusSeconds(2_000), "1.1")));
        var again = withStep(plan, SELF_REVIEW, firing(100, sha()).build(), firing(3_000, sha()).build());
        var early = finding(FindingSourceKind.SELF_REVIEW).createdAt(START.plusSeconds(200)).build();
        var late = finding(FindingSourceKind.SELF_REVIEW).createdAt(START.plusSeconds(3_100)).build();
        var without = withFindings(again, early, late).toBuilder().versions(versions)
                .instances(StoreReading.read(List.of())).build();
        var other = plan();
        var first = withFindings(other, early).toBuilder().versions(versions).build();
        var second = withFindings(withStep(plan, SELF_REVIEW, firing(3_000, sha()).build()), late).toBuilder()
                .versions(versions).steps(StoreReading.missing("no_status")).build();

        var corpus = engine().corpus(List.of(first, second), QualityFixtures.READ).qualityChain();

        assertAll(() -> assertEquals(ReportCount.VERSIONS_DIFFER, chain(without).escapeDistance()
                        .get(Stage.SELF_REVIEW).withheldReason(), "one plan with two versions"),
                () -> assertEquals(List.of(SELF_REVIEW + "@1.0", SELF_REVIEW + "@1.1"), corpus.escapeDistance()
                                .get(Stage.SELF_REVIEW).strata().stream().map(Stratum::version).toList(),
                        "two plans with a version each"));
    }

    @Test
    @DisplayName("keeps the version of an open firing apart from that of a plan whose firing ran")
    void versionOfAnOpenFiring() {
        var versions = Map.of(SELF_REVIEW, List.of(new ProducerVersion(START, "1.0"),
                new ProducerVersion(START.plusSeconds(2_000), "1.1")));
        var early = finding(FindingSourceKind.SELF_REVIEW).createdAt(START.plusSeconds(200)).build();
        var late = finding(FindingSourceKind.SELF_REVIEW).createdAt(START.plusSeconds(3_100)).build();
        var open = firing(3_000, sha()).outcome(Firing.Outcome.RUNNING).build();
        var ran = withFindings(plan(), early).toBuilder().versions(versions).build();
        var running = withFindings(withStep(plan, SELF_REVIEW, open), late).toBuilder().versions(versions).build();

        var figure = engine().corpus(List.of(ran, running), QualityFixtures.READ).qualityChain().escapeDistance()
                .get(Stage.SELF_REVIEW);

        assertAll(() -> assertEquals(ReportCount.VERSIONS_DIFFER, figure.withheldReason(),
                        "the versions are not mixed"),
                () -> assertEquals(List.of(SELF_REVIEW + "@1.0", SELF_REVIEW + "@1.1"),
                        figure.strata().stream().map(Stratum::version).toList(), "each is named with its step"));
    }

    @Test
    @DisplayName("counts a plan whose ledger is unread only for the steps that look for a source")
    void pooledSourceOfAnUnreadLedger() {
        var unread = plan().toBuilder().findings(StoreReading.missing("unreadable")).build();

        var analysis = engine().corpus(List.of(plan, unread), QualityFixtures.READ).qualityChain().found().bySource()
                .get(FindingSourceKind.ANALYSIS);

        assertEquals(ReportCount.floor(0, 2).over(1, 2), analysis, "one firing of the analysis in each plan");
    }

    @Test
    @DisplayName("says nothing about a step after the report, also when the archive has its record")
    void stepAfterTheReport() {
        var archived = withStep(plan, LATE, firing(9_500, sha()).build());

        assertEquals(row(chain(plan), LATE), row(chain(archived), LATE), "the plan's own report had no record");
    }

    @Test
    @DisplayName("keeps a finding made before the report whose source only a later step files")
    void sourceOfALaterStep() {
        var roster = QualityFixtures.roster().stream().filter(step -> !CODE_REVIEW.equals(step.name())).toList();
        var chain = new QualityReportEngine(roster, List.of(), "0.1").report(withFindings(plan,
                finding(FindingSourceKind.SECURITY_AUDIT).build())).qualityChain();

        assertAll(() -> assertEquals(1L, chain.apart().get(FindingSourceKind.SECURITY_AUDIT).value(),
                        "the source has the finding"),
                () -> assertEquals(1L, chain.unattributed().value(), "and no step of the window filed it"));
    }

    @Test
    @DisplayName("never pools two versions of a producer in the yield of the second reading")
    void versionsOfTheSecondReading() {
        var again = withStep(plan, CODE_REVIEW, firing(200, sha()).build(), firing(3_000, sha()).build());
        var second = resolved(FindingSourceKind.CODE_REVIEW, Resolution.FIXED).reading(Finding.Reading.SECOND);

        var read = chain(withFindings(again, second.createdAt(START.plusSeconds(300)).build(),
                second.createdAt(START.plusSeconds(3_100)).build()).toBuilder()
                .codeReadings(StoreReading.read(2))
                .versions(Map.of(CODE_REVIEW, List.of(new ProducerVersion(START, "1.0"),
                        new ProducerVersion(START.plusSeconds(2_000), "1.1")))).build()).secondReadingYield();

        assertEquals(List.of(1L, 1L), read.strata().stream().map(stratum -> stratum.count().value()).toList(),
                "each version has its own yield");
    }

    private static ReportCount one(long value) {
        return ReportCount.measured(value, 1, ZeroReason.FIRED).over(1, 1);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"COMPILER, BUILD", "CI, BUILD", "ARCH_GATE, BUILD", "MUTATION, BUILD", "SELF_REVIEW, SELF_REVIEW",
            "REVIEW, AUTOMATIC_REVIEW"})
    @DisplayName("puts a finding of each source with a place in the order into its stage")
    void stages(FindingSourceKind source, Stage stage) {
        var chain = chain(withFindings(plan, finding(source).build()));

        for (var each : Stage.values()) {
            assertEquals(each == stage ? 1L : 0L, chain.escapeDistance().get(each).value(),
                    "the finding is in one stage only");
        }
    }

    @Test
    @DisplayName("puts the comment of a person into the last stage")
    void humanStage() {
        var chain = chain(withFindings(plan, finding(FindingSourceKind.REVIEW).botKind(null).build()));

        assertAll(() -> assertEquals(1L, chain.escapeDistance().get(Stage.HUMAN).value(), "a person found the finding"),
                () -> assertEquals(0L, chain.escapeDistance().get(Stage.AUTOMATIC_REVIEW).value(),
                        "and no bot found any"));
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = FindingSourceKind.class, names = {"QGATE", "CODE_REVIEW", "SECURITY_AUDIT", "ANALYSIS"})
    @DisplayName("lists a source without a place in the order apart, and no figure of the distance changes")
    void apart(FindingSourceKind source) {
        var staged = finding(FindingSourceKind.CI).build();
        var before = chain(withFindings(plan, staged));

        var after = chain(withFindings(plan, staged, finding(source).build()));

        assertAll(() -> assertEquals(before.escapeDistance(), after.escapeDistance(), "the distance stays as it was"),
                () -> assertEquals(1L, after.apart().get(source).value(), "the finding has its own count"));
    }

    @Test
    @DisplayName("says why a stage caught nothing")
    void zeroReasons() {
        var gated = chain(switchedOff(withFindings(plan, finding(FindingSourceKind.CI).build()), SELF_REVIEW));
        var starved = chain(notFired(withFindings(plan, finding(FindingSourceKind.CI).build()), SELF_REVIEW));

        assertAll(() -> assertEquals(ZeroReason.GATED, gated.escapeDistance().get(Stage.SELF_REVIEW).zeroReason(),
                        "the step was left out"),
                () -> assertEquals(ZeroReason.STARVED, starved.escapeDistance().get(Stage.SELF_REVIEW).zeroReason(),
                        "the step was never reached"),
                () -> assertEquals(ZeroReason.FIRED, gated.escapeDistance().get(Stage.HUMAN).zeroReason(),
                        "the review ran and nobody found anything"),
                () -> assertEquals(ZeroReason.NO_COUNT, gated.apart().get(FindingSourceKind.QGATE).zeroReason(),
                        "no step says that it files them"));
    }

    @Test
    @DisplayName("takes a step whose only firing ended waived for one that did not run, and one that failed for one that ran")
    void waivedAndFailed() {
        var waivedFiring = firing(400, sha()).outcome(Firing.Outcome.WAIVED).build();
        var waivedSteps = new HashMap<>(QualityFixtures.steps(plan));
        waivedSteps.put(SONAR, QualityFixtures.fired(waivedFiring).toBuilder()
                .outcome(StepRecord.Outcome.WAIVED).waiverRef("W-1").assuranceVerdict(null).build());
        var waived = plan.toBuilder().steps(StoreReading.read(waivedSteps)).build();
        var failed = withStep(plan, SONAR, firing(400, sha()).outcome(Firing.Outcome.FAILED).build());

        assertAll(() -> assertEquals(Presence.ADMITTED_NOT_FIRED, presence(waived, SONAR),
                        "a waived step did not run"),
                () -> assertEquals("waived", row(chain(waived), SONAR).reason(),
                        "with the outcome of its firing as reason"),
                () -> assertEquals(0, row(chain(waived), SONAR).firings(), "its waived firing is none"),
                () -> assertNull(row(chain(waived), SONAR).found(), "and it found nothing"),
                () -> assertEquals(ReportCount.measured(4, 5, ZeroReason.STARVED), chain(waived).coverage(),
                        "so it raises no coverage"),
                () -> assertEquals(Presence.FIRED, presence(failed, SONAR), "a failed step did run"),
                () -> assertEquals(1, row(chain(failed), SONAR).firings(), "its failed firing counts"),
                () -> assertEquals(ReportCount.measured(5, 5, ZeroReason.STARVED), chain(failed).coverage(),
                        "and it covers the step"));
    }

    @Test
    @DisplayName("leaves the second reading unmeasured when the code readings cannot be read")
    void unreadCodeReadings() {
        var found = resolved(FindingSourceKind.CODE_REVIEW, Resolution.FIXED).reading(Finding.Reading.FIRST).build();
        var secondReading = chain(withFindings(plan, found).toBuilder()
                .codeReadings(StoreReading.missing("no_readings")).build()).secondReadingYield();

        assertAll(() -> assertEquals(State.UNMEASURED, secondReading.state(), "the figure is unmeasured"),
                () -> assertNull(secondReading.value(), "and no number is made up"),
                () -> assertEquals(1L, secondReading.population(), "over the committed findings of the readings"),
                () -> assertNull(secondReading.withheldReason(), "it is not called one reading"));
    }

    @Test
    @DisplayName("counts what the second code reading alone found, and withholds it after one reading")
    void secondReading() {
        var first = resolved(FindingSourceKind.CODE_REVIEW, Resolution.FIXED).reading(Finding.Reading.FIRST).build();
        var same = first.toBuilder().reading(Finding.Reading.SECOND).build();
        var other = resolved(FindingSourceKind.CODE_REVIEW, Resolution.FIXED).reading(Finding.Reading.SECOND)
                .filePath("other/B.java").build();
        var found = withFindings(plan, first, same, other);

        assertAll(() -> assertEquals(ReportCount.measured(1, 3, ZeroReason.FIRED).over(1, 1),
                        chain(found.toBuilder().codeReadings(StoreReading.read(2)).build()).secondReadingYield(),
                        "a duplicate of the first is no yield"),
                () -> assertEquals(ReportCount.withheld(3, "one_reading").over(1, 1), chain(found).secondReadingYield(),
                        "there was no second reading"));
    }

    @Test
    @DisplayName("withholds the second-reading yield when its ledger was read in part")
    void secondReadingOverAPartialLedger() {
        var first = resolved(FindingSourceKind.CODE_REVIEW, Resolution.FIXED).reading(Finding.Reading.FIRST)
                .filePath("A.java").line(7).build();
        var second = first.toBuilder().reading(Finding.Reading.SECOND).build();
        var inputs = withFindings(plan, first, second).toBuilder()
                .codeReadings(StoreReading.read(2))
                .findings(StoreReading.partial(List.of(second), "refused_line")).build();
        var figure = chain(inputs).secondReadingYield();

        assertAll(() -> assertEquals(State.WITHHELD, figure.state(), "a partial ledger cannot publish the yield"),
                () -> assertNull(figure.value(), "no deduplicated numerator is published"),
                () -> assertEquals("refused_line", figure.withheldReason(), "the read reason is named"),
                () -> assertEquals(1L, figure.population(), "the readable committed finding is counted"),
                () -> assertEquals(0, figure.storesReached(), "the ledger was not reached in full"),
                () -> assertEquals(1, figure.storesExpected(), "one ledger should have been read"));
    }

    @Test
    @DisplayName("keeps the second reading unmeasured over a partial ledger when the count is unread")
    void unreadCodeReadingsOverAPartialLedger() {
        var found = resolved(FindingSourceKind.CODE_REVIEW, Resolution.FIXED).reading(Finding.Reading.FIRST).build();
        var secondReading = chain(plan.toBuilder()
                .findings(StoreReading.partial(List.of(found), "refused_line"))
                .codeReadings(StoreReading.missing("no_readings")).build()).secondReadingYield();

        assertAll(() -> assertEquals(State.UNMEASURED, secondReading.state(), "unread code readings stay unmeasured"),
                () -> assertNull(secondReading.value(), "and no lower bound is made up"),
                () -> assertEquals(1L, secondReading.population(), "the readable committed finding is counted"),
                () -> assertEquals(0, secondReading.storesReached(), "the ledger was read in part"),
                () -> assertEquals(1, secondReading.storesExpected(), "the plan's one ledger is expected"));
    }

    @Test
    @DisplayName("keeps the second reading unmeasurable over an empty partial ledger when the count is unread")
    void unreadCodeReadingsOverAnEmptyPartialLedger() {
        var secondReading = chain(plan.toBuilder()
                .findings(StoreReading.partial(List.of(), "refused_line"))
                .codeReadings(StoreReading.missing("no_readings")).build()).secondReadingYield();

        assertAll(() -> assertEquals(State.UNMEASURABLE, secondReading.state(),
                        "unread code readings stay unmeasured, not a floor"),
                () -> assertNull(secondReading.value(), "and no lower bound is made up"),
                () -> assertEquals(0L, secondReading.population(), "the empty ledger holds no finding"),
                () -> assertEquals(0, secondReading.storesReached(), "the ledger was read in part"),
                () -> assertEquals(1, secondReading.storesExpected(), "the plan's one ledger is expected"));
    }

    @Test
    @DisplayName("takes an unreadable ledger for no zero")
    void unreadableLedger() {
        var chain = chain(plan.toBuilder().findings(StoreReading.missing("unreadable")).build());

        assertAll(() -> assertEquals(State.FLOOR, chain.found().committed().state(), "a finding can be in it"),
                () -> assertNull(chain.found().committed().value(), "nobody could count them"),
                () -> assertEquals(0, chain.found().committed().storesReached(), "the ledger was not reached"),
                () -> assertEquals(5L, chain.coverage().value(), "the coverage needs no ledger"));
    }

    @Test
    @DisplayName("takes a missing findings ledger as a floor when two readings were recorded")
    void missingLedgerWithTwoReadings() {
        var secondReading = chain(plan.toBuilder()
                .findings(StoreReading.missing("unreadable"))
                .codeReadings(StoreReading.read(2)).build()).secondReadingYield();

        assertAll(() -> assertEquals(State.FLOOR, secondReading.state(),
                        "An unreached ledger yields a lower bound"),
                () -> assertNull(secondReading.value(), "No lower bound value is made up"),
                () -> assertEquals(0L, secondReading.population(), "The missing ledger counted no finding"),
                () -> assertEquals(0, secondReading.storesReached(), "The ledger was not reached"),
                () -> assertEquals(1, secondReading.storesExpected(), "The plan's one ledger is expected"));
    }

    @Test
    @DisplayName("makes the findings figures lower bounds when the ledger was read in part")
    void partialLedger() {
        var fixed = resolved(FindingSourceKind.SELF_REVIEW, Resolution.FIXED).build();
        var chain = chain(plan.toBuilder().findings(StoreReading.partial(List.of(fixed), "refused_line")).build());

        assertAll(() -> assertEquals(ReportCount.floor(1, 1).over(0, 1),
                        row(chain, SELF_REVIEW).found().committed(), "the step yield is a lower bound"),
                () -> assertEquals(State.FLOOR, chain.found().committed().state(), "the pooled yield is one too"),
                () -> assertEquals(1L, chain.found().committed().value(), "the readable finding is kept"),
                () -> assertEquals(ReportCount.floor(1, 1).over(0, 1),
                        chain.escapeDistance().get(Stage.SELF_REVIEW), "the stage count is a lower bound"),
                () -> assertEquals(0, chain.found().committed().storesReached(), "the ledger was read in part"));
    }

    @Test
    @DisplayName("leaves the second reading unmeasured when its count was read in part")
    void partialCodeReadings() {
        var found = resolved(FindingSourceKind.CODE_REVIEW, Resolution.FIXED).reading(Finding.Reading.FIRST).build();
        var secondReading = chain(withFindings(plan, found).toBuilder()
                .codeReadings(StoreReading.partial(1, "refused_line")).build()).secondReadingYield();

        assertAll(() -> assertEquals(State.UNMEASURED, secondReading.state(), "the figure is unmeasured"),
                () -> assertNull(secondReading.withheldReason(), "a partial count is not called one reading"));
    }

    @Test
    @DisplayName("leaves presence indeterminate when the step records were read in part")
    void partialSteps() {
        var chain = chain(plan.toBuilder()
                .steps(StoreReading.partial(QualityFixtures.steps(plan), "refused_line")).build());

        assertAll(() -> assertTrue(chain.steps().stream()
                                .allMatch(step -> step.presence() == Presence.INDETERMINATE),
                        "no step presence is told from a part"),
                () -> assertEquals(State.UNMEASURABLE, chain.coverage().state(), "coverage is not measured"),
                () -> assertEquals("refused_line", chain.unattributed().withheldReason(),
                        "no finding is attributed to a step from a part"));
    }
}
