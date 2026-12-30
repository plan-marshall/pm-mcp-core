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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.verify.GoldenFindings;
import de.planmarshall.workflow.verify.VerificationResult;
import de.planmarshall.workflow.verify.WorkflowCatalog;
import de.planmarshall.workflow.verify.WorkflowValidator;

/**
 * Pins every finding of the static verifier over the composed versions of the plan fixtures (PM-IMPL-5): each
 * composer of {@link PlanFixtures} that has templates of its own (the composer without rules composes the templates of
 * the first one and is left out) composes its start version for every lane and every posture, and the composed unit
 * is verified as {@link PlanInstanceComposer} verifies it, once without and once with what its prune records settle.
 * A composition the composer refuses is recorded with its refusal. A golden file holds every violation and every
 * advisory with its rule, its place and its message.
 */
// The golden file, the state ids of the positions and the composition names are the contract of this test.
@DisplayName("Golden findings of the composed versions")
class ComposedVersionsGoldenTest {

    /**
     * One composer of the fixtures with the request of its start version.
     *
     * @param name     the name its compositions are listed under
     * @param composer the composer
     * @param request  the start request for the facts of a composition
     */
    private record Composition(String name, FixtureComposer composer, Function<PlanFacts, CompositionRequest> request) {
    }

    private static final List<Composition> COMPOSITIONS = List.of(
            new Composition("template", PlanFixtures.composer(), PlanFixtures::start),
            new Composition("merged", PlanFixtures.mergedComposer(),
                    facts -> PlanFixtures.mergedRequest(CompositionEvent.START, facts, null,
                            InstancePosition.of("phase-1-init", "init.begin"), List.of())),
            new Composition("per-lane", PlanFixtures.perLaneComposer(),
                    facts -> PlanFixtures.perLaneRequest(CompositionEvent.START, facts, null,
                            InstancePosition.at("init.ready"))),
            new Composition("landing", PlanFixtures.landingComposer(),
                    facts -> PlanFixtures.landingRequest(CompositionEvent.START, facts, null,
                            InstancePosition.at("finalize.push-barrier"))),
            new Composition("merged-landing", PlanFixtures.mergedLandingComposer(),
                    facts -> PlanFixtures.mergedLandingRequest(CompositionEvent.START, facts, null,
                            InstancePosition.at("finalize.push-barrier"))));

    private static WorkflowValidator validator(CompositionRequest request) {
        var context = PlanFixtures.context();
        var catalog = new ArrayList<>(context.compiledUnits());
        request.subUnits().forEach(subUnit -> catalog.add(subUnit.definition()));
        return new WorkflowValidator(context.registry(), List.of(), context.entityKinds(), context.questionClasses(),
                context.schemas(), new WorkflowCatalog(catalog),
                new WorkflowValidator.Reads(context.configKeys(), context.factKinds()));
    }

    /**
     * @param template the unit the version was composed from
     * @param instance the composed version
     * @return by kept auto or job state, the outcomes whose transitions all led into a state the version pruned
     */
    private static Map<String, Set<String>> settled(WorkflowDefinition template, PlanInstance instance) {
        var removed = instance.header().pruned().stream()
                .filter(element -> element.element() == PrunedElement.Kind.STATE).map(PrunedElement::id)
                .collect(Collectors.toSet());
        var settled = new LinkedHashMap<String, Set<String>>();
        for (var state : template.states().values()) {
            var outcomes = removed.contains(state.id()) ? Set.<String>of() : settledOutcomes(state, removed);
            if (!outcomes.isEmpty()) {
                settled.put(state.id(), outcomes);
            }
        }
        return settled;
    }

    private static Set<String> settledOutcomes(StateNode state, Set<String> removed) {
        List<OutcomeTransition> transitions = switch (state.behavior()) {
            case StateBehavior.AutoStep auto -> auto.transitions();
            case StateBehavior.JobStep job -> job.transitions();
            default -> List.of();
        };
        var kept = transitions.stream().filter(transition -> !removed.contains(transition.targetStateId()))
                .map(OutcomeTransition::outcomeName).collect(Collectors.toSet());
        return transitions.stream().filter(transition -> removed.contains(transition.targetStateId()))
                .map(OutcomeTransition::outcomeName).filter(outcome -> !kept.contains(outcome))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static String findings(String name, CompositionRequest request, CompositionResult result,
            List<VerificationResult> settledResults) {
        return switch (result) {
            case CompositionResult.Refused(var refusal, var violations) ->
                GoldenFindings.section(name + " refused " + refusal.wireName(), violations);
            case CompositionResult.Composed(var instance) -> {
                var validator = validator(request);
                var settled = validator.verify(instance.unit(), settled(request.template(), instance));
                settledResults.add(settled);
                yield GoldenFindings.section(name + " unsettled", validator.verify(instance.unit())) + "\n"
                        + GoldenFindings.section(name + " settled", settled);
            }
        };
    }

    @Test
    @DisplayName("Should report the recorded findings for every start version of the fixture composers")
    void shouldKeepTheFindingsOfTheComposedVersions() {
        var sections = new ArrayList<String>();
        var settledResults = new ArrayList<VerificationResult>();
        for (var composition : COMPOSITIONS) {
            for (var lane : PlanInstanceHeader.Lane.values()) {
                for (var posture : PlanInstanceHeader.Posture.values()) {
                    var request = composition.request()
                            .apply(PlanFixtures.facts().lane(lane).posture(posture).build());
                    var name = "%s lane=%s posture=%s".formatted(composition.name(), lane.wireName(),
                            posture.wireName());
                    sections.add(findings(name, request, composition.composer().compose(request), settledResults));
                }
            }
        }

        assertEquals(List.of(), settledResults.stream().flatMap(result -> result.violations().stream()).toList(),
                "a composed version has no violation left");
        GoldenFindings.assertGolden("composed", String.join("\n", sections));
    }
}
