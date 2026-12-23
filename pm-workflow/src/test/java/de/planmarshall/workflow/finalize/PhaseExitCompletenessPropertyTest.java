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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor.InputScope;
import de.planmarshall.workflow.finalize.MergeGateEntry.Outcome;
import de.planmarshall.workflow.finalize.PhaseExitCompleteness.CurrencyContext;
import de.planmarshall.workflow.finalize.VerdictCurrencyEvaluator.RealizedFootprint;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The property of {@code PM-WATCH-PHASE-79} over generated step records: Phase-Exit Completeness has one decision
 * path. For every generated roster of lower-order steps and every generated set of step records, the merge gate entry
 * ({@link MergeGateEntry#evaluate}) and the shared evaluator ({@link PhaseExitCompleteness#shared()}), the one instance
 * {@code finalize.next-step} selects with, name the same unmet steps, and the gate never proceeds to the landing at
 * order {@code 70} while a lower-order step is unmet. The expected unmet steps are derived from how each record was
 * generated, not from either implementation. The scenario of the watch item, a {@code done} step of order {@code 20}
 * made stale by a new commit, runs through the gate entry with its matched control at the recorded head.
 */
@EnableGeneratorController
@DisplayName("Phase-Exit Completeness has one decision path (PM-WATCH-PHASE-79)")
class PhaseExitCompletenessPropertyTest {

    /** The order of {@code default:branch-cleanup}, the landing the merge gate enters: Step Catalogue. */
    private static final int LANDING_ORDER = 70;

    /** How the record of one generated step was settled. */
    private enum Settled {
        MISSING(false), OPEN(false), FAILED(false), DONE(true), SKIPPED(true);

        private final boolean satisfies;

        Settled(boolean satisfies) {
            this.satisfies = satisfies;
        }
    }

    private record GeneratedStep(FinalizeStepDescriptor descriptor, Settled settled) {
    }

    private final String head = WorkflowGenerators.commitShas().next();

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
    }

    private static String stepName() {
        return "default:" + WorkflowGenerators.identifiers(4, 12).next();
    }

    private static StepRecord recordOf(Settled settled) {
        var open = PhaseExitCompleteness.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of());
        return switch (settled) {
            case OPEN -> open;
            case FAILED -> PhaseExitCompleteness.completeFiring(open, Firing.Outcome.FAILED, null);
            case DONE -> PhaseExitCompleteness.completeFiring(open, Firing.Outcome.DONE, null);
            case SKIPPED -> PhaseExitCompleteness.completeFiring(open, Firing.Outcome.SKIPPED, null);
            case MISSING -> throw new IllegalArgumentException("a missing step has no record");
        };
    }

    private static List<GeneratedStep> generatedSteps() {
        var steps = new LinkedHashMap<String, GeneratedStep>();
        var count = Generators.integers(1, 8).next();
        while (steps.size() < count) {
            var name = stepName();
            var order = Generators.integers(1, LANDING_ORDER - 1).next();
            var settled = Generators.enumValues(Settled.class).next();
            steps.putIfAbsent(name, new GeneratedStep(FinalizeFixtures.step(name, order).build(), settled));
        }
        return List.copyOf(steps.values());
    }

    private static Map<String, StepRecord> recordsOf(List<GeneratedStep> steps) {
        var records = new LinkedHashMap<String, StepRecord>();
        for (var step : steps) {
            if (step.settled() != Settled.MISSING) {
                records.put(step.descriptor().name(), recordOf(step.settled()));
            }
        }
        return records;
    }

    private static List<String> expectedUnmet(List<GeneratedStep> steps) {
        var unmet = new ArrayList<FinalizeStepDescriptor>();
        for (var step : steps) {
            if (!step.settled().satisfies) {
                unmet.add(step.descriptor());
            }
        }
        unmet.sort(Comparator.comparingInt(FinalizeStepDescriptor::order).thenComparing(FinalizeStepDescriptor::name));
        return unmet.stream().map(FinalizeStepDescriptor::name).toList();
    }

    private CurrencyContext context() {
        return contextFrom(head, head, Set.of());
    }

    private static CurrencyContext contextFrom(String currentHead, String recordedHead, Set<String> changed) {
        return CurrencyContext.builder().currentHeadSha(currentHead).rebaseReplayedCommits(false)
                .changedRepoRelativePathsByHead(Map.of(recordedHead, changed))
                .realizedFootprint(RealizedFootprint.unresolvable())
                .evaluator(new VerdictCurrencyEvaluator(path -> false)).build();
    }

    private MergeGateEntry.Decision gateEntry(List<GeneratedStep> steps, Map<String, StepRecord> records) {
        return gateEntry(steps.stream().map(GeneratedStep::descriptor).toList(), records, head, context());
    }

    private static MergeGateEntry.Decision gateEntry(List<FinalizeStepDescriptor> steps,
            Map<String, StepRecord> records, String headSha, CurrencyContext context) {
        TransmissionRetryPort retry = createMock(TransmissionRetryPort.class);
        AdoptionWritePort adoption = createMock(AdoptionWritePort.class);
        DecisionLogPort log = createMock(DecisionLogPort.class);
        replay(retry, adoption, log);
        var base = WorkflowGenerators.identifiers(4, 12).next();
        return MergeGateEntry.evaluate(MergeGateEntry.Input.builder()
                .planId(WorkflowGenerators.identifiers(4, 12).next()).planBaseBranch(base).headSha(headSha)
                .observation(PullRequestObservation.builder().state(PullRequestObservation.State.OPEN)
                        .headSha(headSha).baseBranch(base).mergeQueueRequired(false).build())
                .findings(List.of()).hasPushRemote(true).terminusReviewOwed(false).targetOrder(LANDING_ORDER)
                .steps(steps).records(records).currencyContext(context).build(), retry, adoption, log);
    }

    @RepeatedTest(50)
    @DisplayName("the gate entry and the shared evaluator name the same unmet steps for generated step records")
    void gateAndSelectorAgreeOnGeneratedRecords() {
        var steps = generatedSteps();
        var records = recordsOf(steps);
        var expected = expectedUnmet(steps);

        var position = PhaseExitCompleteness.shared().evaluatePosition(LANDING_ORDER,
                steps.stream().map(GeneratedStep::descriptor).toList(), records, context());
        var decision = gateEntry(steps, records);

        assertAll("one decision path over " + steps,
                () -> assertEquals(expected, position.missingSteps(),
                        "the shared evaluator names the generated unmet steps"),
                () -> assertEquals(expected.isEmpty(), position.complete(),
                        "the position is complete only with no unmet step"),
                () -> assertEquals(expected, decision.missingSteps(),
                        "the gate entry names the same unmet steps"),
                () -> assertEquals(expected.isEmpty(), decision.outcome() != Outcome.INCOMPLETE,
                        "the gate is incomplete exactly when a step is unmet"),
                () -> assertEquals(expected.isEmpty() ? MergeGateEntry.SANITY_RECHECK : MergeGateEntry.NEXT_STEP,
                        decision.targetState(), "an unmet step re-enters next-step, never the landing"));
    }

    @Test
    @DisplayName("a done step of order 20 made stale by a new commit ends the gate incomplete; the same head passes")
    void staleLowerOrderStepIsRefiredNeverTheLanding() {
        var input = WorkflowGenerators.repoPaths().next();
        // Order 20 below the landing's 70 is the scenario of the watch item.
        var stale = FinalizeFixtures.step(stepName(), 20).headDependent(InputScope.DECLARED, input).build();
        var recorded = WorkflowGenerators.commitShas().next();
        var done = PhaseExitCompleteness.completeFiring(
                PhaseExitCompleteness.openFiring(null, instant(), Firing.Cause.FIRST, 0, null, List.of()),
                Firing.Outcome.DONE, null).withHeadAtCompletion(recorded);
        var records = Map.of(stale.name(), done);

        var afterCommit = gateEntry(List.of(stale), records, head, contextFrom(head, recorded, Set.of(input)));
        var sameHead = gateEntry(List.of(stale), records, recorded, contextFrom(recorded, recorded, Set.of()));

        assertAll("the done step of order 20",
                () -> assertEquals(Outcome.INCOMPLETE, afterCommit.outcome(),
                        "a commit that touched its input ends incomplete"),
                () -> assertEquals(List.of(stale.name()), afterCommit.missingSteps(),
                        "missing_steps names the step of order 20"),
                () -> assertEquals(MergeGateEntry.NEXT_STEP, afterCommit.targetState(),
                        "the gate re-enters next-step, not the landing"),
                () -> assertNotEquals(Outcome.INCOMPLETE, sameHead.outcome(),
                        "at the recorded head the step is current"),
                () -> assertTrue(sameHead.missingSteps().isEmpty(), "at the recorded head no step is missing"));
    }
}
