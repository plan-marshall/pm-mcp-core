/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.finalize.CloneCandidate;
import de.planmarshall.workflow.finalize.FinalizeStepDescriptor;
import de.planmarshall.workflow.finalize.LineRange;
import de.planmarshall.workflow.finalize.ProposalRecord;
import de.planmarshall.workflow.finalize.SimplifyProposal;
import de.planmarshall.workflow.finalize.SimplifyStep;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The simplify step on a fixture plan (Phase Workflows Specification, Finalize Step Ordering Bands): the step sits in
 * the finalize roster at order 5 and runs end to end — clone candidates as the review evidence, the recorded proposals,
 * the accepted subset and the route through {@code finalize.settle-commit} — while a {@code land} plan prunes it with
 * the reason {@code land_lane}.
 *
 * @since 0.1
 */
// The contract of this class is the step id, its order, the prune reason and the settle state.
@EnableGeneratorController
@DisplayName("The simplify step on a fixture plan")
class SimplifyStepPlanTest {

    @Test
    @DisplayName("a deep plan keeps the simplify step at order five and runs it end to end")
    void deepPlanRunsTheStepEndToEnd() {
        var instance = composed(PlanFixtures.composer()
                .compose(PlanFixtures.start(PlanFixtures.facts().build())));
        var candidate = new CloneCandidate("new/Copy.java", new LineRange(1, 10), "old/Library.java",
                new LineRange(2, 11), 50);
        var reviewFacts = SimplifyStep.reviewFacts(List.of(candidate));
        var records = SimplifyStep.recordProposals(List.of(proposal()), 1, List.of());
        var applied = SimplifyStep.apply(records, List.of("SP-1"));

        assertAll(
                () -> assertTrue(instance.header().steps().phase6().contains(SimplifyStep.NAME),
                        "the deep plan keeps the simplify step"),
                () -> assertEquals(FinalizeStepDescriptor.SIMPLIFY_ORDER, orderOfTheStep(),
                        "the step sits at order five in the roster"),
                () -> assertEquals(List.of(candidate), reviewFacts.get(SimplifyStep.CLONE_CANDIDATES),
                        "the review facts carry the clone candidates"),
                () -> assertEquals(ProposalRecord.Disposition.ACCEPTED, applied.records().getFirst().disposition(),
                        "the accepted proposal is applied"),
                () -> assertEquals(SimplifyStep.SETTLE_STATE, applied.settleState(),
                        "the applied change routes through the settle commit"));
    }

    @Test
    @DisplayName("a land plan prunes the simplify step with the reason land_lane")
    void landPlanPrunesTheStep() {
        var instance = composed(PlanFixtures.composer()
                .compose(PlanFixtures.start(PlanFixtures.facts().lane(Lane.LAND).build())));
        var pruned = instance.header().pruned().stream()
                .filter(prune -> SimplifyStep.NAME.equals(prune.id()))
                .toList();

        assertAll(
                () -> assertEquals(List.of(PruneReason.LAND_LANE),
                        pruned.stream().map(PrunedElement::reason).toList(),
                        "the land plan prunes the step with land_lane"),
                () -> assertFalse(instance.header().steps().phase6().contains(SimplifyStep.NAME),
                        "the pruned step leaves the kept step list"));
    }

    private static int orderOfTheStep() {
        return PlanFixtures.FINALIZE_STEPS.stream().filter(step -> SimplifyStep.NAME.equals(step.id()))
                .findFirst().orElseThrow().order();
    }

    private static SimplifyProposal proposal() {
        return new SimplifyProposal("pm-core/src/main/java/%s.java".formatted(
                WorkflowGenerators.identifiers(1, 10).next()),
                WorkflowGenerators.identifiers(10, 40).next(), WorkflowGenerators.identifiers(5, 30).next());
    }

    private static PlanInstance composed(CompositionResult result) {
        return assertInstanceOf(CompositionResult.Composed.class, result, "the fixture plan composes")
                .instance();
    }
}
