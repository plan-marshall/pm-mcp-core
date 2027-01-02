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
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.dialect.PlanUnitVerifier;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.engine.CompositionEvent;

// The findings are the contract: each names a rule of the shared core, a composed unit and a place in it.
@DisplayName("The generic rules of the shared core over the composed versions of the default units")
class ComposedUnitsGenericRulesTest {

    private static final List<String> LAND_PRUNED_ACTIONS = List.of("verify.calls phase-2-refine 27:1",
            "verify.calls phase-3-outline 32:1", "verify.calls phase-4-plan 27:1",
            "verify.calls phase-5-execute 53:1");

    @Test
    @DisplayName("find no finding a prune record of the composition settles, and pin every finding that is left")
    void findingsOverTheComposedVersions() {
        var findings = new ArrayList<String>();
        var expected = new ArrayList<String>();
        for (var composition : ComposedVersionsGoldenTest.COMPOSITIONS) {
            for (var lane : PlanInstanceHeader.Lane.values()) {
                for (var posture : PlanInstanceHeader.Posture.values()) {
                    var facts = PlanFixtures.facts().lane(lane).posture(posture).build();
                    var request = composition.request().apply(facts);
                    var label = "%s lane=%s posture=%s".formatted(composition.name(), lane.wireName(),
                            posture.wireName());
                    findings.addAll(findings(composition.composer(), request, label));
                    if ("merged".equals(composition.name()) && lane == PlanInstanceHeader.Lane.LAND) {
                        expected.addAll(prefixed(label, LAND_PRUNED_ACTIONS));
                    }
                }
            }
        }
        for (var lane : PlanInstanceHeader.Lane.values()) {
            for (var posture : PlanInstanceHeader.Posture.values()) {
                var facts = PlanFixtures.asking(PlanFacts.Level.PLAN, PlanFixtures.KEY_POINTS).lane(lane)
                        .posture(posture).build();
                findings.addAll(findings(PlanFixtures.composer(), PlanFixtures.start(facts),
                        "merge-by-operator lane=%s posture=%s".formatted(lane.wireName(), posture.wireName())));
            }
        }
        var routed = PlanFixtures.routedComposer();
        for (var lane : List.of(PlanInstanceHeader.Lane.LAND, PlanInstanceHeader.Lane.ADOPT)) {
            for (var posture : PlanInstanceHeader.Posture.values()) {
                var facts = PlanFixtures.facts().lane(lane).posture(posture).build();
                var started = started(routed, PlanFixtures.routedRequest(CompositionEvent.START, facts, null,
                        PlanFixtures.ROUTED_START), lane, posture);
                var request = PlanFixtures.routedRequest(CompositionEvent.OUTLINE, facts, started,
                        PlanFixtures.ROUTED_START);
                findings.addAll(findings(routed, request, "routed lane=%s posture=%s".formatted(lane.wireName(),
                        posture.wireName())));
            }
        }
        findings.sort(String::compareTo);
        expected.sort(String::compareTo);

        assertEquals(expected, findings, "the findings of the generic rules");
    }

    private static List<String> prefixed(String label, List<String> findings) {
        return findings.stream().map(finding -> label + " " + finding).toList();
    }

    private static List<String> findings(FixtureComposer composer, CompositionRequest request, String label) {
        var instance = switch (composer.compose(request)) {
            case CompositionResult.Composed(var composed) -> composed;
            case CompositionResult.Refused(var refusal, var violations) ->
                throw new AssertionError(label + " refused: " + refusal.wireName() + " " + violations);
        };
        var sources = new LinkedHashMap<String, String>();
        sources.put(request.template().id(), WorkflowPrinter.print(request.template()));
        request.subUnits().forEach(subUnit -> sources.put(subUnit.definition().id(),
                WorkflowPrinter.print(subUnit.definition())));
        sources.put(instance.unit().id(), instance.text());
        instance.units().forEach(unit -> sources.put(unit.unit(), unit.text()));
        return PlanUnitVerifier.verify(sources, PlanFixtures.context(), PlanFixtures.settled(request)).stream()
                .map(finding -> "%s %s %s %d:%d".formatted(label, finding.rule(), finding.resource(),
                        finding.line(), finding.column()))
                .toList();
    }

    private static PlanInstance started(FixtureComposer composer, CompositionRequest request,
            PlanInstanceHeader.Lane lane, PlanInstanceHeader.Posture posture) {
        return switch (composer.compose(request)) {
            case CompositionResult.Composed(var instance) -> instance;
            case CompositionResult.Refused(var refusal, var violations) ->
                throw new AssertionError("routed start refused for " + lane.wireName() + " "
                        + posture.wireName() + ": " + refusal.wireName() + " " + violations);
        };
    }
}
