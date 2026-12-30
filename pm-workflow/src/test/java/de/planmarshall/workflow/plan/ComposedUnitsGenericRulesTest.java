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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.dialect.PlanUnitVerifier;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.verify.InvariantFixtures;

// The findings are the contract: each names a rule of the shared core, a composed unit and a place in it.
@DisplayName("The generic rules of the shared core over the composed versions of the default units")
class ComposedUnitsGenericRulesTest {

    private static final InstancePosition AT_INIT = InstancePosition.of("phase-1-init", "init.begin");

    private static final List<String> EXIT_NAMED_AS_A_STATE = List.of("verify.graph phase-6-finalize 10:1",
            "verify.graph phase-6-finalize 11:1", "verify.graph phase-6-finalize 12:1");

    private static final List<String> PRUNED_ACTIONS = List.of("verify.calls phase-2-refine 27:1",
            "verify.calls phase-3-outline 32:1", "verify.calls phase-4-plan 27:1",
            "verify.calls phase-5-execute 53:1");

    @ParameterizedTest
    @EnumSource(Lane.class)
    @DisplayName("find the exit named as a state in every lane, and in the land lane the pruned actions of a call")
    void findingsOverTheComposedVersion(Lane lane) {
        var composed = assertInstanceOf(CompositionResult.Composed.class,
                PlanFixtures.mergedComposer().compose(PlanFixtures.mergedRequest(CompositionEvent.START,
                        PlanFixtures.facts().lane(lane).build(), null, AT_INIT, List.of())),
                "the lane is composed");
        var sources = new LinkedHashMap<String, String>();
        InvariantFixtures.passingUnits(UnitOrigin.DEFAULT)
                .forEach((id, unit) -> sources.put(id, WorkflowPrinter.print(unit)));
        sources.put(composed.instance().unit().id(), composed.instance().text());
        composed.instance().units().forEach(unit -> sources.put(unit.unit(), unit.text()));

        var findings = PlanUnitVerifier.verify(sources, PlanFixtures.context()).stream()
                .map(finding -> "%s %s %d:%d".formatted(finding.rule(), finding.resource(), finding.line(),
                        finding.column()))
                .sorted().toList();

        var expected = new ArrayList<>(EXIT_NAMED_AS_A_STATE);
        if (lane == Lane.LAND) {
            expected.addAll(PRUNED_ACTIONS);
        }
        assertEquals(expected.stream().sorted().toList(), findings, "the findings of the generic rules");
    }
}
