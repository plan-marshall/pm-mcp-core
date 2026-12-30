/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.Severity;
import de.planmarshall.core.findings.SuppressReason;
import de.planmarshall.core.store.Firing.Cause;
import de.planmarshall.core.store.MetricsRow;
import de.planmarshall.core.store.MetricsRow.Phase;
import de.planmarshall.core.store.MetricsRow.Population;
import de.planmarshall.core.store.MetricsRow.SpendClass;
import de.planmarshall.core.store.QualityReportRecord;
import de.planmarshall.core.store.QualityReportRecord.Instrument;
import de.planmarshall.core.store.QualityReportRecord.Missing;
import de.planmarshall.core.store.QualityReportRecord.Mode;
import de.planmarshall.core.store.QualityReportRecord.Note;
import de.planmarshall.core.store.QualityReportRecord.Populations;
import de.planmarshall.core.store.QualityReportRecord.Status;
import de.planmarshall.core.store.ReportCount;
import de.planmarshall.core.store.ReportCount.Share;
import de.planmarshall.core.store.ReportCount.ZeroReason;
import de.planmarshall.core.store.ReportFootprint;
import de.planmarshall.core.store.ReportFootprint.Deliverable;
import de.planmarshall.core.store.ReportFootprint.Difference;
import de.planmarshall.core.store.ReportQualityChain;
import de.planmarshall.core.store.ReportQualityChain.Presence;
import de.planmarshall.core.store.ReportQualityChain.Stage;
import de.planmarshall.core.store.ReportQualityChain.StepRow;
import de.planmarshall.core.store.ReportQualityChain.YieldFigures;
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
import de.planmarshall.core.store.ReportSpend;
import de.planmarshall.core.store.ReportSpend.Boundary;
import de.planmarshall.core.store.ReportSpend.CauseRow;
import de.planmarshall.core.store.ReportSpend.PhaseRow;
import de.planmarshall.core.store.ReportSpend.SpendClassRow;

/**
 * Generates quality reports of one plan with every section filled: a figure of each state, a figure withheld for its
 * versions, and a step of each presence. {@link #corpus()} gives the report of two plans, one of them without an
 * instance, a pull request and readable usage.
 */
public class QualityReportRecordGenerator implements TypedGenerator<QualityReportRecord> {

    private static ReportCount figure() {
        return ReportCount.measured(Generators.integers(0, 9).next(), Generators.integers(10, 99).next(),
                ZeroReason.FIRED);
    }

    private static ReportCount split() {
        return ReportCount.sumByProducer(List.of(new Share("default:self-review", "1.0", figure()),
                new Share("default:self-review", "1.1", figure())));
    }

    private static <E extends Enum<E>> Map<E, ReportCount> figures(Class<E> type, Collection<E> members) {
        var figures = new EnumMap<E, ReportCount>(type);
        members.forEach(member -> figures.put(member, figure()));
        return figures;
    }

    private static YieldFigures found() {
        return YieldFigures.builder().byResolution(figures(Resolution.class, Set.of(Resolution.values())))
                .bySource(figures(FindingSourceKind.class, Set.of(FindingSourceKind.values())))
                .bySeverity(figures(Severity.class, Set.of(Severity.values())))
                .bySuppressReason(figures(SuppressReason.class, Set.of(SuppressReason.values()))).scored(figure())
                .recordedDecisions(figure()).committed(split()).released(figure()).build();
    }

    private static StepRow step(String planId, Presence presence) {
        var fired = presence == Presence.FIRED || presence == Presence.FIRED_BUT_REFUSED;
        return StepRow.builder().planId(planId)
                .stepId("default:step-" + presence.wireName().replace('_', '-')).presence(presence)
                .reason(presence == Presence.NOT_ADMITTED ? "switched_off" : null)
                .firings(fired ? Generators.integers(1, 5).next() : 0)
                .assuranceVerdict(fired ? "checked" : null).structuralLimit(fired ? null : "names no caller")
                .versions(fired ? List.of("1.0") : List.of()).found(fired ? found() : null).build();
    }

    private static ReportQualityChain chain(String planId) {
        return ReportQualityChain.builder()
                .steps(Arrays.stream(Presence.values()).map(presence -> step(planId, presence)).toList())
                .coverage(figure()).admitted(figure().over(1, 1)).found(found())
                .unattributed(ReportCount.floor(0, 4).over(1, 2))
                .secondReadingYield(ReportCount.withheld(3, "one_reading"))
                .escapeDistance(figures(Stage.class, Set.of(Stage.values())))
                .apart(figures(FindingSourceKind.class, ReportQualityChain.SOURCES_APART)).build();
    }

    private static String sha() {
        return "%040x".formatted(Generators.longs().next());
    }

    private static ReportReviews reviews(String planId) {
        var bot = "a" + CoreGenerators.lowerCaseWords(3, 12).next();
        var landed = Generators.integers(1, 999).next();
        var abandoned = landed + 1;
        return ReportReviews.builder()
                .plans(List.of(PlanRow.builder().planId(planId).deficit(Deficit.CLEAN).actionable(figure())
                        .coverage(figure()).gateVerdict(GateVerdict.SUBSTANTIATED).build()))
                .pullRequests(List.of(
                        PullRequestRow.builder().planId(planId).prNumber(landed)
                                .reviewedTree(ReviewedTree.STALE).mergedHead(sha())
                                .reviews(List.of(new Reviewed(1, bot, sha()), new Reviewed(2, bot, null)))
                                .bypasses(List.of(new Bypass(bot, BypassKind.REFUSAL_MISREAD, null),
                                        new Bypass("b" + bot, BypassKind.UNREVIEWED_BY_WAIVER,
                                                CoreGenerators.lowerCaseWords(3, 12).next()))).build(),
                        PullRequestRow.builder().planId(planId).prNumber(abandoned)
                                .reviewedTree(ReviewedTree.NOT_MERGED).reviews(List.of()).bypasses(List.of()).build()))
                .reviewers(List.of(ReviewerRow.builder().planId(planId).botKind(bot).required(true)
                        .participation(Participation.MEASURED).pullRequests(List.of(landed)).findings(figure())
                        .falsePositives(ReportCount.unmeasurable()).contradictions(List.of("silent_with_findings"))
                        .build()))
                .coverage(figure()).gateEscapes(ReportCount.unmeasured(2)).notEscapes(figure()).build();
    }

    private static ReportSpend spend(Instant until) {
        return ReportSpend.builder().measuredUntil(until).excludedSteps(List.of("default:plan-retrospective"))
                .perPhase(List.of(PhaseRow.builder().population(Population.MODEL_JOB).phase(Phase.PHASE_5_EXECUTE)
                        .totalTokens(figure()).tokensIn(figure()).tokensOut(figure()).boundary(Boundary.RE_ENTERED)
                        .build()))
                .perSpendClass(List.of(SpendClassRow.builder().population(Population.MODEL_TASK)
                        .spendClass(SpendClass.FINDINGS_ONLY).outcome(MetricsRow.Outcome.SUBMITTED)
                        .totalTokens(figure()).build()))
                .perStep(List.of(new ReportSpend.StepRow("default:self-review", figure(),
                                List.of(new CauseRow(Population.MODEL_JOB, Cause.LOOP_BACK, figure()))),
                        new ReportSpend.StepRow("default:automatic-review", null, List.of()))).build();
    }

    private static ReportFootprint footprint(String planId) {
        var difference = new Difference(List.of("a/A.java"), List.of());
        return ReportFootprint.builder().planId(planId).state(ReportFootprint.MEASURED).declaredDerived(difference)
                .declaredRealized(difference).derivedRealized(difference).modifyShortfall(List.of("a/A.java"))
                .untouchedConditional(List.of("b/B.java")).untouchedReadOnly(List.of()).coverage(figure())
                .unplanned(List.of("c/C.java")).autofixPaths(List.of())
                .deliverables(List.of(new Deliverable(1, figure(), List.of("a/A.java")))).build();
    }

    private static ReportFootprint notCaptured(String planId) {
        return ReportFootprint.builder().planId(planId).state("unresolved").cause("no_capture")
                .modifyShortfall(List.of()).untouchedConditional(List.of()).untouchedReadOnly(List.of())
                .coverage(ReportCount.unmeasured(3)).unplanned(List.of()).autofixPaths(List.of())
                .deliverables(List.of()).build();
    }

    private static List<Instrument> instruments(String planId) {
        var census = Instrument.builder().instrument(QualityReportRecord.CENSUS).versions(List.of("0.1"))
                .proves("how many instruments measured").falsifiablePreconditions(List.of()).selfIncluded(true)
                .status(Status.MEASURED).findings(List.of()).build();
        return List.of(census, census.toBuilder().instrument("presence").selfIncluded(false)
                .selfIncludedReason("the step of the report is outside the window").status(Status.UNMEASURED)
                .reason("no_plan_instance").falsifiablePreconditions(List.of("the plan has an instance"))
                .findings(List.of(new Note(planId, "admitted_not_fired", "default:self-review"))).build());
    }

    @Override
    public QualityReportRecord next() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        var instant = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var instruments = instruments(planId);
        return QualityReportRecord.builder().mode(Mode.PLAN).plans(List.of(planId)).computedAt(instant)
                .engineVersion("0.1").populations(new Populations(List.of(planId), List.of()))
                .qualityChain(chain(planId)).reviewRetrospective(reviews(planId)).reviewMissing(List.of())
                .footprint(List.of(footprint(planId))).spend(spend(instant)).spendMissing(List.of())
                .instruments(instruments)
                .instrumentCensus(ReportCount.measured(1, instruments.size(), ZeroReason.NO_COUNT)).build();
    }

    /** @return the report of two plans */
    public QualityReportRecord corpus() {
        var first = next();
        var other = "other-" + CoreGenerators.lowerCaseWords(3, 12).next();
        var plans = new ArrayList<>(first.plans());
        plans.add(other);
        var footprints = new ArrayList<>(first.footprint());
        footprints.add(notCaptured(other));
        return first.toBuilder().mode(Mode.CORPUS).plans(plans)
                .populations(new Populations(first.plans(), List.of(other)))
                .repairedLandings(ReportCount.floor(1, 2)).footprint(footprints)
                .reviewMissing(List.of(new Missing(other, "no_pull_request")))
                .spendMissing(List.of(new Missing(other, "unreadable"))).build();
    }

    @Override
    public Class<QualityReportRecord> getType() {
        return QualityReportRecord.class;
    }
}
