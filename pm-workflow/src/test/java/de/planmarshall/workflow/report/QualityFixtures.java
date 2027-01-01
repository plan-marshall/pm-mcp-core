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
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.cuioss.test.generator.Generators;
import de.planmarshall.core.findings.Disposition;
import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingPhase;
import de.planmarshall.core.findings.FindingSourceKind;
import de.planmarshall.core.findings.FindingType;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.findings.ReviewParticipationRecord;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;
import de.planmarshall.core.findings.SuppressReason;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.ReferencesRecord;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.WaiverConsumptionRecord;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.plan.CompositionInputs;
import de.planmarshall.workflow.plan.PlanInstanceHeader;
import de.planmarshall.workflow.plan.PruneReason;
import de.planmarshall.workflow.plan.PrunedElement;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * Plans written for the tests of the quality report: a roster with a step per source of findings, and a plan whose
 * steps all ran and found nothing. A test changes what it is about.
 */
// Fixture helper, not a test class: the step ids, the bots and the instants are the fixture contract.
@UtilityClass
class QualityFixtures {

    static final String GATE = "default:pre-push-quality-gate";
    static final String SELF_REVIEW = "default:self-review";
    static final String CODE_REVIEW = "default:code-review";
    static final String AUTOMATIC_REVIEW = "default:automatic-review";
    static final String SONAR = "default:sonar-roundtrip";
    static final String REPORT = "default:plan-retrospective";
    static final String LATE = "default:late-audit";
    static final String BOT = "first";
    static final String OTHER_BOT = "second";
    static final Instant START = Instant.parse("2026-12-01T10:00:00Z");
    static final Instant READ = START.plusSeconds(10_000);

    static List<FinalizeStepDescriptor> roster() {
        return List.of(step(GATE, 10, true, "compiler", "arch_gate"), step(SELF_REVIEW, 20, true, "self_review"),
                step(CODE_REVIEW, 30, true, "code_review", "security_audit"),
                step("default:push", 35, false), step(AUTOMATIC_REVIEW, 40, true, "review"),
                step(SONAR, 50, true, "analysis"), step(REPORT, 995, false),
                step("default:record-metrics", 998, false), step(LATE, 999, false, "security_audit"));
    }

    /** The steps of the roster that file findings and run before the step of the report. */
    private static List<String> filing() {
        return roster().stream().takeWhile(step -> !REPORT.equals(step.name()))
                .filter(step -> !step.filesFindings().isEmpty()).map(FinalizeStepDescriptor::name).toList();
    }

    private static FinalizeStepDescriptor step(String name, int order, boolean headDependent, String... sources) {
        return FinalizeStepDescriptor.builder().name(name).order(order).defaultOn(true).presets(Set.of())
                .description(WorkflowGenerators.identifiers(1, 40).next()).headDependent(headDependent)
                .verdictInputs(List.of()).reads(List.of()).destroys(List.of()).recordsFacts(List.of())
                .requires(List.of()).configurable(List.of()).requiresPromptFields(List.of())
                .cannotReach(CODE_REVIEW.equals(name) ? "cannot tell a caller" : null)
                .filesFindings(List.of(sources)).build();
    }

    static QualityReportEngine engine(RetrospectiveAspectInstrument... aspects) {
        return new QualityReportEngine(roster(), List.of(aspects), "0.1");
    }

    /** A plan whose five finding-filing steps in the window ran once each on one commit. */
    static QualityInputs plan() {
        var head = sha();
        var steps = new HashMap<String, StepRecord>();
        var filing = filing();
        for (var index = 0; index < filing.size(); index++) {
            steps.put(filing.get(index), fired(firing(index * 100L, head).build()));
        }
        var planId = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
        return QualityInputs.builder().planId(planId).measuredUntil(READ)
                .instances(StoreReading.read(List.of(instance(planId, 1, START.minusSeconds(100), admitted(filing),
                        List.of()))))
                .steps(StoreReading.read(Map.copyOf(steps))).findings(StoreReading.read(List.of()))
                .codeReadings(StoreReading.read(1))
                .footprint(footprint(references()))
                .reviews(new QualityInputs.Reviews(StoreReading.read(QualityInputs.Roster.neverAsked()),
                        StoreReading.read(List.of()), StoreReading.read(List.of()), StoreReading.read(List.of())))
                .usage(new QualityInputs.Usage(StoreReading.read(List.of()), StoreReading.read(Set.of())))
                .landing(new QualityInputs.Landing(StoreReading.read(true), null))
                .detectedDomains(StoreReading.read(Set.of())).versions(Map.of()).build();
    }

    static List<String> admitted(List<String> filing) {
        var admitted = new ArrayList<>(filing);
        var all = filing();
        admitted.addAll(roster().stream().map(FinalizeStepDescriptor::name).filter(step -> !all.contains(step))
                .toList());
        return admitted;
    }

    static PlanInstanceHeader instance(String planId, int version, Instant at, List<String> phase6,
            List<PrunedElement> pruned) {
        return PlanInstanceHeader.builder().planId(planId).version(version).event(CompositionEvent.PLAN)
                .composedAt(at).inputs(CompositionInputs.builder().configHash("config").templates(List.of())
                .subUnits(List.of()).compositionRulesRevision("1").compositionRulesDigest("rules")
                .planFactsDigest("facts").build())
                .steps(new PlanInstanceHeader.Steps(List.of(), phase6)).pruned(pruned).policyCalls(List.of())
                .waivedGates(List.of()).build();
    }

    /** The plan with the given steps out of its instance, and without a firing. */
    static QualityInputs switchedOff(QualityInputs plan, String... names) {
        var off = Set.of(names);
        var steps = new HashMap<>(steps(plan));
        steps.keySet().removeAll(off);
        return plan.toBuilder().steps(StoreReading.read(steps)).instances(StoreReading.read(List.of(instance(
                plan.planId(), 1, START.minusSeconds(100), admitted(filing().stream()
                .filter(step -> !off.contains(step)).toList()),
                Arrays.stream(names).map(name -> new PrunedElement(PrunedElement.Kind.STEP, name, PruneReason.POSTURE,
                        "posture")).toList())))).build();
    }

    /** The plan with steps that are in its instance and never ran. */
    static QualityInputs notFired(QualityInputs plan, String... names) {
        var steps = new HashMap<>(steps(plan));
        steps.keySet().removeAll(Set.of(names));
        return plan.toBuilder().steps(StoreReading.read(steps)).build();
    }

    static QualityInputs withStep(QualityInputs plan, String name, Firing... firings) {
        var steps = new HashMap<>(steps(plan));
        steps.put(name, fired(firings));
        return plan.toBuilder().steps(StoreReading.read(steps)).build();
    }

    static QualityInputs withFindings(QualityInputs plan, Finding... findings) {
        return plan.toBuilder().findings(StoreReading.read(List.of(findings))).build();
    }

    static StepRecord fired(Firing... firings) {
        return StepRecord.builder().outcome(StepRecord.Outcome.DONE).assuranceVerdict("checked")
                .firings(List.of(firings)).build();
    }

    static Firing.FiringBuilder firing(long after, String head) {
        return Firing.builder().firedAt(START.plusSeconds(after)).cause(Firing.Cause.FIRST)
                .queueTaskIds(List.of(task())).outcome(Firing.Outcome.DONE).headAtCompletion(head)
                .proposals(List.of());
    }

    static String task() {
        return "qt-%016x".formatted(Generators.longs().next());
    }

    static String sha() {
        return WorkflowGenerators.commitShas().next();
    }

    private static Finding.CiFailure failedCheck() {
        return new Finding.CiFailure(CoreGenerators.lowerCaseWords(3, 12).next(),
                Finding.CiFailure.FailureClass.FAILURE, Finding.CiFailure.FailureKind.TEST, true);
    }

    /** A pending finding of a source; {@link #resolved} gives it another resolution. */
    static Finding.FindingBuilder finding(FindingSourceKind source) {
        var generated = CoreGenerators.findings().next();
        return generated.toBuilder().source(source)
                .findingType(source == FindingSourceKind.MUTATION ? FindingType.SURVIVING_MUTANT : null)
                .provider(source.carriesProvider() ? "sonar" : null)
                .ciFailure(source == FindingSourceKind.CI ? failedCheck() : null)
                .phase(FindingPhase.PHASE_6_FINALIZE).queueTaskId(null).batchId(null).screen(null)
                .submittedSeverity(null)
                .security(source == FindingSourceKind.SECURITY_AUDIT ? generated.security() : null)
                .disposition(null).suppressReason(null).resolution(Resolution.PENDING).carriedTo(null)
                .botKind(source == FindingSourceKind.REVIEW ? BOT : null).reading(null).providerRef(null)
                .reviewedCommitSha(null)
                .createdAt(START.plusSeconds(5_000));
    }

    static Finding.FindingBuilder resolved(FindingSourceKind source, Resolution resolution) {
        var isReleased = resolution == Resolution.REJECTED || resolution == Resolution.SUPPRESSED;
        return finding(source).resolution(resolution)
                .disposition(isReleased ? Disposition.SUPPRESS : null)
                .suppressReason(isReleased ? SuppressReason.CLAIM_REFUTED : null);
    }

    static ReviewParticipationRecord review(int prNumber, String bot, State state, @Nullable String covered) {
        var generated = CoreGenerators.reviewParticipationRecords().next().toBuilder().prNumber(prNumber).round(1)
                .botKind(bot).state(state).coveredCommitSha(covered).observedAt(START.plusSeconds(4_000));
        return covered == null ? generated.shaSource(null).build()
                : generated.shaSource(ReviewParticipationRecord.ShaSource.values()[0]).headAtObservation(covered)
                .build();
    }

    static QualityInputs reviewed(QualityInputs plan, QualityInputs.@Nullable Roster roster,
            List<QualityInputs.PullRequest> requests, ReviewParticipationRecord... records) {
        return withReviews(plan, StoreReading.read(roster == null ? QualityInputs.Roster.neverAsked() : roster),
                StoreReading.read(List.of(records)), StoreReading.read(requests), StoreReading.read(List.of()));
    }

    static QualityInputs withReviews(QualityInputs plan, StoreReading<QualityInputs.Roster> roster,
            StoreReading<List<ReviewParticipationRecord>> participation,
            StoreReading<List<QualityInputs.PullRequest>> requests,
            StoreReading<List<WaiverConsumptionRecord>> waivers) {
        return plan.toBuilder().reviews(new QualityInputs.Reviews(roster, participation, requests, waivers)).build();
    }

    static Map<String, StepRecord> steps(QualityInputs plan) {
        return plan.steps().orElse(Map.of());
    }

    static QualityInputs.Footprint footprint(ReferencesRecord references) {
        return new QualityInputs.Footprint(StoreReading.read(references), StoreReading.read(List.of()),
                StoreReading.read(List.of()));
    }

    static ReferencesRecord references(String... realized) {
        return ReferencesRecord.builder().declaredFiles(List.of("a/A.java"))
                .derivedFiles(new ReferencesRecord.Derived(List.of("a/A.java"), List.of(), List.of()))
                .unplannedChanges(List.of()).realizedFiles(realized.length == 0 ? List.of("a/A.java")
                : List.of(realized))
                .realizedRenames(List.of()).realizedState(ReferencesRecord.RealizedState.builder()
                .state(ReferencesRecord.State.MEASURED).baseRef(sha()).baseCommitsBehind(0)
                .capturedAt(START).build())
                .build();
    }
}
