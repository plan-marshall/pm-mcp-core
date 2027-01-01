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

import static de.planmarshall.workflow.report.QualityFixtures.READ;
import static de.planmarshall.workflow.report.QualityFixtures.SELF_REVIEW;
import static de.planmarshall.workflow.report.QualityFixtures.SONAR;
import static de.planmarshall.workflow.report.QualityFixtures.START;
import static de.planmarshall.workflow.report.QualityFixtures.engine;
import static de.planmarshall.workflow.report.QualityFixtures.firing;
import static de.planmarshall.workflow.report.QualityFixtures.notFired;
import static de.planmarshall.workflow.report.QualityFixtures.plan;
import static de.planmarshall.workflow.report.QualityFixtures.resolved;
import static de.planmarshall.workflow.report.QualityFixtures.sha;
import static de.planmarshall.workflow.report.QualityFixtures.withFindings;
import static de.planmarshall.workflow.report.QualityFixtures.withStep;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.MetricsRow.Population;
import de.planmarshall.core.store.MetricsRow.SpendClass;
import de.planmarshall.core.store.QualityReportRecord.Missing;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportSpend;
import de.planmarshall.core.store.ReportSpend.Boundary;
import de.planmarshall.core.store.ServedModels;

/**
 * The usage section of the report (PM-WF-30, Phase Workflows § Usage &amp; Measurement Window): the tokens of the usage
 * rows that were written until the report. The phases and the classes are contract words of the metrics.
 */
@EnableGeneratorController
@DisplayName("The usage section")
class UsageSectionTest {

    private static final HarnessUsage UNMEASURED = HarnessUsage
            .unmeasured(HarnessUsage.UnmeasuredReason.NOT_REPORTED_BY_HARNESS);

    private QualityInputs plan;

    @BeforeEach
    void createPlan() {
        plan = plan();
    }

    static MetricsRow row(String task, Phase phase, SpendClass spendClass, HarnessUsage usage) {
        var job = "l-%016x".formatted(Generators.longs().next());
        return MetricsRow.builder().queueTaskId(task).attempt(1).role("reviewer").jobId(job).generationId(job)
                .harness("opencode").harnessVersion("1").model("model").effort("high")
                .servedModels(ServedModels.unmeasured()).form(MetricsRow.Form.FRESH).phase(phase)
                .outcome(MetricsRow.Outcome.SUBMITTED).causeClass(MetricsRow.CauseClass.BENIGN)
                .spendClass(spendClass).population(Population.MODEL_TASK).usage(usage).durationMs(1L)
                .durationBasis(MetricsRow.DurationBasis.TASK).recordedAt(READ).build();
    }

    private static QualityInputs using(QualityInputs plan, MetricsRow... rows) {
        return plan.toBuilder().usage(new QualityInputs.Usage(StoreReading.read(List.of(rows)),
                StoreReading.read(Set.of(Phase.PHASE_5_EXECUTE)))).build();
    }

    private static ReportSpend.PhaseRow phase(ReportSpend spend, Phase phase) {
        return spend.perPhase().stream().filter(row -> row.population() == Population.MODEL_TASK
                && row.phase() == phase).findFirst().orElseThrow();
    }

    private static ReportSpend.StepRow step(ReportSpend spend, String step) {
        return spend.perStep().stream().filter(row -> row.stepId().equals(step)).findFirst().orElseThrow();
    }

    private static ReportCount measured(long value, long population) {
        return ReportCount.measured(value, population, ZeroReason.FIRED).over(1, 1);
    }

    @Test
    @DisplayName("says until when it counted, and names the steps whose usage comes later")
    void window() {
        var spend = engine().report(plan).spend();

        assertAll(() -> assertEquals(READ, spend.measuredUntil(), "the instant the rows were read"),
                () -> assertEquals(List.of("default:plan-retrospective", "default:record-metrics",
                        QualityFixtures.LATE), spend.excludedSteps(), "the report's own step and those after it"));
    }

    @Test
    @DisplayName("counts until the report fired, also in the archive that holds what came after it")
    void archived() {
        var report = firing(9_000, sha()).build();
        var audit = firing(9_500, sha()).build();
        var before = row(QualityFixtures.task(), Phase.PHASE_6_FINALIZE, SpendClass.SUBMITTED,
                HarnessUsage.fromEndpoint(10L, 1L)).toBuilder().recordedAt(START.plusSeconds(8_000)).build();
        var early = before.toBuilder().queueTaskId(audit.queueTaskIds().getFirst()).build();
        var after = before.toBuilder().recordedAt(START.plusSeconds(9_001)).build();
        var own = before.toBuilder().queueTaskId(report.queueTaskIds().getFirst()).build();

        var spend = engine().report(using(withStep(withStep(plan, "default:plan-retrospective", report),
                QualityFixtures.LATE, audit), before, early, after, own)).spend();

        assertAll(() -> assertEquals(START.plusSeconds(9_000), spend.measuredUntil(), "the report fired then"),
                () -> assertEquals(measured(11, 1), phase(spend, Phase.PHASE_6_FINALIZE).totalTokens(),
                        "its own usage and what came later is not in here"));
    }

    @Test
    @DisplayName("groups the tokens by phase, and by spend class with the outcome")
    void groupings() {
        var spend = engine().report(using(plan,
                row(QualityFixtures.task(), Phase.PHASE_5_EXECUTE, SpendClass.SUBMITTED,
                        HarnessUsage.fromEndpoint(100L, 20L)),
                row(QualityFixtures.task(), Phase.PHASE_6_FINALIZE, SpendClass.NO_PRODUCT,
                        HarnessUsage.fromEndpoint(50L, 10L)))).spend();

        assertAll(() -> assertEquals(measured(120, 1), phase(spend, Phase.PHASE_5_EXECUTE).totalTokens(),
                        "the tokens of one phase"),
                () -> assertEquals(measured(100, 1), phase(spend, Phase.PHASE_5_EXECUTE).tokensIn(),
                        "the tokens that were read"),
                () -> assertEquals(measured(20, 1), phase(spend, Phase.PHASE_5_EXECUTE).tokensOut(),
                        "the tokens that were written"),
                () -> assertEquals(Boundary.RE_ENTERED, phase(spend, Phase.PHASE_5_EXECUTE).boundary(),
                        "the plan came back to it"),
                () -> assertEquals(Boundary.PROVISIONAL, phase(spend, Phase.PHASE_6_FINALIZE).boundary(),
                        "the report runs in it"),
                () -> assertEquals(60L, spend.perSpendClass().stream()
                        .filter(row -> row.spendClass() == SpendClass.NO_PRODUCT
                                && row.outcome() == MetricsRow.Outcome.SUBMITTED
                                && row.population() == Population.MODEL_TASK).findFirst().orElseThrow().totalTokens()
                        .value(), "what brought no product"));
    }

    @Test
    @DisplayName("shows the tokens of a step per cause of its firings, beside what it found")
    void perStep() {
        var first = firing(100, sha()).build();
        var again = firing(3_000, sha()).cause(Firing.Cause.LOOP_BACK).build();
        var inputs = using(withFindings(withStep(plan, SELF_REVIEW, first, again),
                resolved(FindingSourceKind.SELF_REVIEW, Resolution.FIXED).build()),
                row(first.queueTaskIds().getFirst(), Phase.PHASE_6_FINALIZE, SpendClass.SUBMITTED,
                        HarnessUsage.fromEndpoint(10L, 1L)),
                row(again.queueTaskIds().getFirst(), Phase.PHASE_6_FINALIZE, SpendClass.SUBMITTED,
                        HarnessUsage.fromEndpoint(20L, 2L)));

        var step = step(engine().report(inputs).spend(), SELF_REVIEW);

        assertAll(() -> assertEquals(1L, step.committed().value(), "one finding was taken on"),
                () -> assertEquals(List.of(measured(11, 1), measured(22, 1)), step.causes().stream()
                        .filter(row -> row.population() == Population.MODEL_TASK)
                        .map(ReportSpend.CauseRow::totalTokens).toList(), "the first firing and the one after it"));
    }

    @Test
    @DisplayName("has a lower bound per cause when the steps of another plan cannot be read")
    void unreadSteps() {
        var firing = firing(100, sha()).build();
        var used = row(firing.queueTaskIds().getFirst(), Phase.PHASE_6_FINALIZE, SpendClass.SUBMITTED,
                HarnessUsage.fromEndpoint(10L, 1L));
        var unread = using(plan(), row(QualityFixtures.task(), Phase.PHASE_6_FINALIZE, SpendClass.SUBMITTED,
                HarnessUsage.fromEndpoint(20L, 2L))).toBuilder().steps(StoreReading.missing("unreadable")).build();

        var spend = engine().corpus(List.of(using(withStep(plan, SELF_REVIEW, firing), used), unread), READ).spend();

        assertAll(() -> assertEquals(List.of(ReportCount.floor(11, 1).over(1, 2)), step(spend, SELF_REVIEW).causes()
                                .stream().filter(row -> row.population() == Population.MODEL_TASK)
                                .map(ReportSpend.CauseRow::totalTokens).toList(),
                        "nobody knows which step used the other tokens"),
                () -> assertEquals(ReportCount.measured(33, 2, ZeroReason.FIRED).over(2, 2),
                        phase(spend, Phase.PHASE_6_FINALIZE).totalTokens(), "their phase is known"));
    }

    @Test
    @DisplayName("has no findings and no causes for a step that did not run")
    void notRun() {
        var step = step(engine().report(notFired(plan, SONAR)).spend(), SONAR);

        assertAll(() -> assertNull(step.committed(), "a step that did not run found nothing out"),
                () -> assertEquals(List.of(), step.causes(), "and the step had no cause"));
    }

    @Test
    @DisplayName("does not call a step without findings when nobody knows whether it ran")
    void presenceUnknown() {
        var spend = engine().report(plan.toBuilder().instances(StoreReading.read(List.of())).build()).spend();

        assertEquals(ReportCount.withheld(0, "indeterminate"), step(spend, SONAR).committed(),
                "the figure is withheld with the reason");
    }

    @Test
    @DisplayName("makes a sum with an unmeasured row a lower bound")
    void unmeasuredRow() {
        var spend = engine().report(using(plan,
                row(QualityFixtures.task(), Phase.PHASE_5_EXECUTE, SpendClass.SUBMITTED,
                        HarnessUsage.fromEndpoint(100L, 20L)),
                row(QualityFixtures.task(), Phase.PHASE_5_EXECUTE, SpendClass.UNMEASURED, UNMEASURED))).spend();

        assertAll(() -> assertEquals(ReportCount.floor(120, 2).over(1, 1),
                        phase(spend, Phase.PHASE_5_EXECUTE).totalTokens(), "one task said nothing"),
                () -> assertEquals(ReportCount.unmeasured(2).over(1, 1),
                        phase(spend, Phase.PHASE_5_EXECUTE).tokensIn(), "the split cannot be told"));
    }

    @Test
    @DisplayName("does not call a phase closed when the phases entered again cannot be read")
    void unreadReEntered() {
        var used = row(QualityFixtures.task(), Phase.PHASE_5_EXECUTE, SpendClass.SUBMITTED,
                HarnessUsage.fromEndpoint(10L, 1L));
        var spend = engine().report(plan.toBuilder().usage(new QualityInputs.Usage(
                StoreReading.read(List.of(used)), StoreReading.missing("no_reentries"))).build()).spend();

        assertAll(() -> assertEquals(Boundary.NOT_KNOWN, phase(spend, Phase.PHASE_5_EXECUTE).boundary(),
                        "the boundary is not known, not closed"),
                () -> assertEquals(Boundary.PROVISIONAL, phase(spend, Phase.PHASE_6_FINALIZE).boundary(),
                        "the report phase stays provisional"));
    }

    @Test
    @DisplayName("does not call a phase closed when the phases entered again were read in part")
    void partialReEntered() {
        var used = row(QualityFixtures.task(), Phase.PHASE_5_EXECUTE, SpendClass.SUBMITTED,
                HarnessUsage.fromEndpoint(10L, 1L));
        var spend = engine().report(plan.toBuilder().usage(new QualityInputs.Usage(
                StoreReading.read(List.of(used)), StoreReading.partial(Set.of(), "refused_line"))).build()).spend();
        var named = engine().report(plan.toBuilder().usage(new QualityInputs.Usage(
                StoreReading.read(List.of(used)), StoreReading.partial(Set.of(Phase.PHASE_5_EXECUTE),
                        "refused_line"))).build()).spend();

        assertAll(() -> assertEquals(Boundary.NOT_KNOWN, phase(spend, Phase.PHASE_5_EXECUTE).boundary(),
                        "a partial set does not close an earlier phase"),
                () -> assertEquals(Boundary.PROVISIONAL, phase(spend, Phase.PHASE_6_FINALIZE).boundary(),
                        "the report phase stays provisional"),
                () -> assertEquals(Boundary.RE_ENTERED, phase(named, Phase.PHASE_5_EXECUTE).boundary(),
                        "a partial read keeps a phase it names re_entered"),
                () -> assertEquals(Boundary.NOT_KNOWN, phase(named, Phase.PHASE_4_PLAN).boundary(),
                        "a partial read leaves an unnamed phase not known"));
    }

    @Test
    @DisplayName("makes the token figures lower bounds when the rows were read in part")
    void partialRows() {
        var used = row(QualityFixtures.task(), Phase.PHASE_5_EXECUTE, SpendClass.SUBMITTED,
                HarnessUsage.fromEndpoint(100L, 20L));
        var spend = engine().report(plan.toBuilder().usage(new QualityInputs.Usage(
                StoreReading.partial(List.of(used), "refused_line"),
                StoreReading.read(Set.of(Phase.PHASE_5_EXECUTE)))).build()).spend();

        assertAll(() -> assertEquals(ReportCount.floor(120, 1).over(1, 1),
                        phase(spend, Phase.PHASE_5_EXECUTE).totalTokens(), "the total is a lower bound"),
                () -> assertEquals(ReportCount.floor(100, 1).over(1, 1),
                        phase(spend, Phase.PHASE_5_EXECUTE).tokensIn(), "the input split is one too"),
                () -> assertEquals(ReportCount.floor(20, 1).over(1, 1),
                        phase(spend, Phase.PHASE_5_EXECUTE).tokensOut(), "the output split is one too"));
    }

    @Test
    @DisplayName("makes the step cause figures lower bounds when step records were read in part")
    void partialSteps() {
        var firing = firing(100, sha()).build();
        var used = row(firing.queueTaskIds().getFirst(), Phase.PHASE_6_FINALIZE, SpendClass.SUBMITTED,
                HarnessUsage.fromEndpoint(10L, 1L));
        var complete = withStep(plan(), SELF_REVIEW, firing);
        var partial = using(complete, used).toBuilder()
                .steps(StoreReading.partial(QualityFixtures.steps(complete), "refused_line")).build();

        var spend = engine().report(partial).spend();

        assertEquals(List.of(ReportCount.floor(11, 1).over(0, 1)),
                step(spend, SELF_REVIEW).causes().stream().filter(row -> row.population() == Population.MODEL_TASK)
                        .map(ReportSpend.CauseRow::totalTokens).toList(),
                "nobody knows which step used the tokens from a part");
    }

    @Test
    @DisplayName("is missing with a reason when the rows cannot be read")
    void unreadable() {
        var report = engine().report(plan.toBuilder().usage(new QualityInputs.Usage(
                StoreReading.missing("unreadable"), StoreReading.read(Set.of()))).build());

        assertAll(() -> assertNull(report.spend(), "there is no section of zeros"),
                () -> assertEquals(List.of(new Missing(plan.planId(), "unreadable")), report.spendMissing(),
                        "the reason stands in the report"));
    }
}
