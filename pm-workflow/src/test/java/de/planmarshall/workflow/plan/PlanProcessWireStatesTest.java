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

import static de.planmarshall.workflow.plan.PlanFixtures.facts;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.nio.charset.StandardCharsets;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.engine.CompositionEvent;
import de.planmarshall.workflow.engine.InstancePosition;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;
import de.planmarshall.workflow.plan.PlanProcessStates.NodeState;

/**
 * The wire values of the pruned node states (Store Schemas § The Plan's History; Workflow DSL Specification, Plan
 * Instance, Display): a node the composition pruned is {@code not_in_plan} on the wire — the value the specification
 * and the {@code pm-api} node state {@code NOT_IN_PLAN} name — with its prune reason, whether the prune removed a call
 * site or a state inside a composed unit.
 * <p>
 * The assertions name the value through {@link PlanProcessStates.State#wireName()}, never through the constant, so the
 * class compiles and fails against a head whose constant still carries the old wire value — it is the test the wire
 * fix of PLAN-CL-22 is proved by.
 */
@EnableGeneratorController
@DisplayName("The wire values of the pruned node states")
class PlanProcessWireStatesTest {

    private static final String PRUNED_CALL = "phases.plan-light";
    private static final String PRUNED_STATE = "execute.deliverable-build";
    private static final String WIRE_VALUE = "not_in_plan";

    private static PlanInstance outline(Lane lane) {
        var start = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.START,
                facts().lane(lane).build(), null, InstancePosition.at("init.ready")));
        var first = assertInstanceOf(CompositionResult.Composed.class, start, "the start yields version 1").instance();
        var outline = PlanFixtures.perLaneComposer().compose(PlanFixtures.perLaneRequest(CompositionEvent.OUTLINE,
                facts().lane(lane).build(), first,
                InstancePosition.at(lane == Lane.DEEP ? "outline.deep" : "outline.light")));
        return assertInstanceOf(CompositionResult.Composed.class, outline, "the outline yields version 2").instance();
    }

    private static NodeState node(PlanInstance instance, String node) {
        return PlanProcessStates.derive(instance, List.of()).stream().filter(state -> node.equals(state.node()))
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("a pruned call yields the wire value not_in_plan with its prune reason")
    void prunedCallYieldsTheWireValue() {
        var pruned = node(outline(Lane.DEEP), PRUNED_CALL);

        assertAll(
                () -> assertEquals(WIRE_VALUE, pruned.state().wireName(), "a pruned call yields the wire value"),
                () -> assertEquals("other_lane", pruned.reason(), "a pruned call names its prune reason"));
    }

    @Test
    @DisplayName("a pruned state yields the wire value not_in_plan with its prune reason")
    void prunedStateYieldsTheWireValue() {
        var rules = ((CompositionRules.Loaded) CompositionRules.parse("""
                {"format_version": 1, "revision": "t1", "rules": [
                  {"id": "prune-a-nested-state",
                   "when": {"fact": "lane", "equals": "deep"},
                   "then": {"prune": [{"element": "state", "id": "execute.deliverable-build",
                                       "reason": "other_lane"}]}}]}
                """.getBytes(StandardCharsets.UTF_8))).rules();
        var instance = assertInstanceOf(CompositionResult.Composed.class,
                PlanFixtures.mergedComposer(rules).compose(PlanFixtures.mergedRequest(CompositionEvent.START,
                        facts().build(), null, InstancePosition.of("phase-1-init", "init.begin"), List.of())),
                "the merged start yields the instance").instance();

        var pruned = node(instance, PRUNED_STATE);

        assertAll(
                () -> assertEquals(WIRE_VALUE, pruned.state().wireName(), "a pruned state yields the wire value"),
                () -> assertEquals("other_lane", pruned.reason(), "a pruned state names its prune reason"));
    }
}
