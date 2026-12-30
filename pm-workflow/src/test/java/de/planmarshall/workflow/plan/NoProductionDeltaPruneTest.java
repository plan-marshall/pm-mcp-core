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

import static de.planmarshall.workflow.plan.PlanFixtures.composer;
import static de.planmarshall.workflow.plan.PlanFixtures.request;
import static de.planmarshall.workflow.plan.PlanFixtures.start;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.plan.PrunedElement.Kind;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The `no_production_delta` prune of the opt-in mutation step at the composition event `realized`
 * (PLAN-CL-52 deliverable 1, ADR workflow-plan/034): a tests-and-documents footprint prunes the step
 * {@code default:mutation} with the reason and the realized-footprint source fact, a footprint with one production
 * file keeps it, an unreadable footprint keeps it, and the realized version is composed again when a loop-back added
 * tasks.
 */
@EnableGeneratorController
@DisplayName("No-production-delta prune")
class NoProductionDeltaPruneTest {

    private static final String MUTATION = "default:mutation";

    private static final InstancePosition AT_START = InstancePosition.at("finalize.push-barrier");

    private static PlanInstance composed(CompositionResult result) {
        return assertInstanceOf(CompositionResult.Composed.class, result, "the composition yields an instance")
                .instance();
    }

    private static PlanFacts.Builder unpostured() {
        return PlanFacts.builder().lane(Lane.DEEP).configuration("integrations.sonar", "sonarcloud")
                .configuration("derived.push_remote", "origin");
    }

    private static List<String> documentation() {
        return List.of("doc/" + WorkflowGenerators.identifiers(1, 12).next() + ".adoc",
                WorkflowGenerators.identifiers(1, 12).next() + ".adoc");
    }

    private static List<String> testsAndDocuments() {
        var footprint = new ArrayList<>(documentation());
        // The fixture path follows the Maven test-tree layout the rule exempts.
        footprint.add("pm-core/src/test/java/" + WorkflowGenerators.identifiers(1, 12).next() + ".java");
        return footprint;
    }

    /** @return the request with the opt-in mutation step among its Phase 6 steps */
    private static CompositionRequest withMutation(CompositionRequest request) {
        var steps = new ArrayList<>(request.finalizeSteps());
        steps.add(new CompositionRequest.Step(MUTATION, 80));
        return new CompositionRequest(request.planId(), request.event(), request.template(), request.templates(),
                request.subUnits(), request.facts(), request.configHash(), request.providersDigest(),
                request.waivers(), request.position(), request.previous(), request.verificationSteps(), steps);
    }

    private static PlanInstance startWithMutation(PlanFacts facts) {
        return composed(composer().compose(withMutation(start(facts))));
    }

    private static PlanInstance realizedWithMutation(PlanFacts facts, PlanInstance previous) {
        return composed(composer().compose(withMutation(request(CompositionEvent.REALIZED, facts, previous,
                List.of(), AT_START))));
    }

    private static List<PrunedElement> noProductionDelta(PlanInstance instance) {
        return instance.header().pruned().stream()
                .filter(prune -> prune.reason() == PruneReason.NO_PRODUCTION_DELTA).toList();
    }

    private static CompositionRule noProductionDeltaRule() {
        var loaded = assertInstanceOf(CompositionRules.Loaded.class, CompositionRules.shipped(),
                "the shipped rule file loads");
        return loaded.rules().rules().stream()
                .filter(rule -> rule.prunes().stream()
                        .anyMatch(prune -> prune.reason() == PruneReason.NO_PRODUCTION_DELTA))
                .findFirst()
                .orElseThrow(() -> new AssertionError("the shipped rule no-production-delta exists"));
    }

    @Test
    @DisplayName("a realized version over a tests-and-documents-only footprint prunes the mutation step "
            + "no_production_delta")
    void prunesWithoutProductionSource() {
        var facts = unpostured().realizedFootprint(testsAndDocuments()).build();

        var instance = realizedWithMutation(facts, startWithMutation(unpostured().build()));

        assertAll(
                () -> assertTrue(noProductionDeltaRule().when().holds(facts),
                        "the tests-and-documents footprint holds the rule"),
                () -> assertEquals(List.of(new PrunedElement(Kind.STEP, MUTATION,
                                PruneReason.NO_PRODUCTION_DELTA, PlanFacts.REALIZED_FOOTPRINT_FACT)),
                        noProductionDelta(instance), "the mutation step is pruned no_production_delta"),
                () -> assertFalse(instance.header().steps().phase6().contains(MUTATION),
                        "the mutation step leaves the Phase 6 steps"),
                () -> assertEquals(List.of(), HeaderSchemaCheck.check(instance.header()),
                        "the realized header passes its schema"));
    }

    @Test
    @DisplayName("a realized footprint with one production file keeps the mutation step")
    void keepsWithProductionFile() {
        var footprint = testsAndDocuments();
        // The fixture path follows the Maven production-source layout.
        footprint.add("pm-core/src/main/java/" + WorkflowGenerators.identifiers(1, 12).next() + ".java");

        var facts = unpostured().realizedFootprint(footprint).build();
        var instance = realizedWithMutation(facts, startWithMutation(unpostured().build()));

        assertAll(
                () -> assertFalse(noProductionDeltaRule().when().holds(facts),
                        "the production-source footprint does not hold the rule"),
                () -> assertEquals(List.of(), noProductionDelta(instance),
                        "a change with production source prunes no mutation step"),
                () -> assertTrue(instance.header().steps().phase6().contains(MUTATION),
                        "the mutation step stays among the Phase 6 steps"));
    }

    @Test
    @DisplayName("an unknown source suffix keeps the mutation step")
    void keepsWithUnknownSuffix() {
        var footprint = new ArrayList<>(documentation());
        // An unsupported source suffix is fail-closed: the rule does not list it as non-production.
        footprint.add("src/main/rust/" + WorkflowGenerators.identifiers(1, 12).next() + ".rs");

        var facts = unpostured().realizedFootprint(footprint).build();
        var instance = realizedWithMutation(facts, startWithMutation(unpostured().build()));

        assertAll(
                () -> assertFalse(noProductionDeltaRule().when().holds(facts),
                        "an unknown suffix does not hold the rule"),
                () -> assertEquals(List.of(), noProductionDelta(instance),
                        "an unknown suffix prunes no mutation step"),
                () -> assertTrue(instance.header().steps().phase6().contains(MUTATION),
                        "the mutation step stays among the Phase 6 steps"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"pom.xml", "package.json", "pyproject.toml", "Dockerfile", "Containerfile"})
    @DisplayName("a realized footprint with one build file keeps the mutation step")
    void keepsWithBuildFile(String buildFile) {
        var facts = unpostured().realizedFootprint(List.of(buildFile)).build();
        var instance = realizedWithMutation(facts, startWithMutation(unpostured().build()));

        assertAll(
                () -> assertFalse(noProductionDeltaRule().when().holds(facts),
                        "a build file is production source and does not hold the rule"),
                () -> assertEquals(List.of(), noProductionDelta(instance),
                        "a build file prunes no mutation step"),
                () -> assertTrue(instance.header().steps().phase6().contains(MUTATION),
                        "the mutation step stays among the Phase 6 steps"));
    }

    @Test
    @DisplayName("an unreadable realized footprint keeps the mutation step")
    void keepsWithoutFootprint() {
        var facts = unpostured().build();
        var instance = realizedWithMutation(facts, startWithMutation(unpostured().build()));

        assertAll(
                () -> assertFalse(noProductionDeltaRule().when().holds(facts),
                        "an absent footprint does not hold the rule"),
                () -> assertEquals(List.of(), noProductionDelta(instance),
                        "an absent footprint prunes no mutation step"),
                () -> assertTrue(instance.header().steps().phase6().contains(MUTATION),
                        "the mutation step stays among the Phase 6 steps"));
    }

    @Test
    @DisplayName("the realized version is composed again when a loop-back added tasks")
    void composedAgainAfterLoopBack() {
        var firstTask = WorkflowGenerators.identifiers(1, 12).next();
        var addedTask = WorkflowGenerators.identifiers(1, 12).next();
        var footprint = testsAndDocuments();
        var start = startWithMutation(unpostured().tasks(List.of(firstTask)).build());
        var realized = realizedWithMutation(
                unpostured().tasks(List.of(firstTask)).realizedFootprint(footprint).build(), start);
        var replanned = composed(composer().compose(withMutation(request(CompositionEvent.REPLAN,
                unpostured().tasks(List.of(firstTask, addedTask)).realizedFootprint(footprint).build(),
                realized, List.of(), AT_START))));
        var recomposedFacts = unpostured().tasks(List.of(firstTask, addedTask)).realizedFootprint(footprint)
                .build();

        var again = realizedWithMutation(recomposedFacts, replanned);

        assertAll(
                () -> assertEquals(2, realized.version(), "the first realized version follows start"),
                () -> assertEquals(3, replanned.version(), "the replan composes version three"),
                () -> assertEquals(List.of(), noProductionDelta(replanned),
                        "the replan event prunes no mutation step"),
                () -> assertEquals(4, again.version(), "the realized version is composed again after loop-back"),
                () -> assertEquals(CompositionEvent.REALIZED, again.header().event(),
                        "the header records the realized event"),
                () -> assertEquals(List.of(new PrunedElement(Kind.STEP, MUTATION,
                                PruneReason.NO_PRODUCTION_DELTA, PlanFacts.REALIZED_FOOTPRINT_FACT)),
                        noProductionDelta(again), "the mutation step is pruned again no_production_delta"),
                () -> assertEquals(recomposedFacts.digest(), again.header().inputs().planFactsDigest(),
                        "the header carries the facts of the added tasks"));
    }
}
