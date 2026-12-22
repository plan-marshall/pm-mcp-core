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
import static org.junit.jupiter.api.Assertions.assertSame;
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
 * generated, not from either implementation.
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
        return CurrencyContext.builder().currentHeadSha(head).rebaseReplayedCommits(false)
                .changedRepoRelativePathsByHead(Map.of(head, Set.of()))
                .realizedFootprint(RealizedFootprint.unresolvable())
                .evaluator(new VerdictCurrencyEvaluator(path -> false)).build();
    }

    private MergeGateEntry.Decision gateEntry(List<GeneratedStep> steps, Map<String, StepRecord> records) {
        TransmissionRetryPort retry = createMock(TransmissionRetryPort.class);
        AdoptionWritePort adoption = createMock(AdoptionWritePort.class);
        DecisionLogPort log = createMock(DecisionLogPort.class);
        replay(retry, adoption, log);
        var base = WorkflowGenerators.identifiers(4, 12).next();
        return MergeGateEntry.evaluate(MergeGateEntry.Input.builder()
                .planId(WorkflowGenerators.identifiers(4, 12).next()).planBaseBranch(base).headSha(head)
                .observation(PullRequestObservation.builder().state(PullRequestObservation.State.OPEN).headSha(head)
                        .baseBranch(base).mergeQueueRequired(false).build())
                .findings(List.of()).hasPushRemote(true).terminusReviewOwed(false).targetOrder(LANDING_ORDER)
                .steps(steps.stream().map(GeneratedStep::descriptor).toList()).records(records)
                .currencyContext(context()).build(), retry, adoption, log);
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
    @DisplayName("a stale lower-order step makes the gate incomplete and names the step next-step re-fires")
    void staleLowerOrderStepIsRefiredNeverTheLanding() {
        // Order 20 below the landing's 70 is the scenario of the watch item; any lower order would do.
        var stale = new GeneratedStep(FinalizeFixtures.step(stepName(), 20).build(), Settled.FAILED);
        var settled = new GeneratedStep(FinalizeFixtures.step(stepName(), 40).build(), Settled.DONE);
        var steps = List.of(settled, stale);

        var decision = gateEntry(steps, recordsOf(steps));

        assertAll("the stale step of order 20",
                () -> assertEquals(Outcome.INCOMPLETE, decision.outcome(), "the gate entry ends incomplete"),
                () -> assertEquals(List.of(stale.descriptor().name()), decision.missingSteps(),
                        "missing_steps names the step of order 20"),
                () -> assertNotEquals(MergeGateEntry.MERGE_LEASE, decision.targetState(),
                        "the landing of order 70 is never entered"),
                () -> assertTrue(stale.descriptor().order() < LANDING_ORDER,
                        "the re-fired step is of a lower order"));
    }

    @Test
    @DisplayName("every caller resolves the one shared evaluator instance")
    void oneSharedInstance() {
        assertSame(PhaseExitCompleteness.shared(), PhaseExitCompleteness.shared(),
                "the shared evaluator is one instance");
    }
}
