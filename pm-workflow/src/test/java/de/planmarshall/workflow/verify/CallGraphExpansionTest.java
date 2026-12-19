/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.ast.StateBehavior;

/**
 * The call-resolved graph keys its states by unit and state (Workflow DSL § Compiled Invariants): the fixture plan unit
 * calls {@code phase-6-finalize} at its entry {@code hand_back} in a call state {@code finalize.hand-back}, and the
 * finalize phase unit declares a state of the same local id. A bare key merges the two states: the real state is
 * dropped by the first-in wins, the call state's edges are seeded and then replaced, and the owners map names one unit.
 * The qualified key keeps both states and their edges apart, with the local id kept for the diagnostics.
 */
@EnableGeneratorController
@DisplayName("CallGraphExpansion keys")
class CallGraphExpansionTest {

    /** The qualified key of the plan unit's call state. */
    private static final String PLAN_CALL_KEY = "plan/finalize.hand-back";

    /** The qualified key of the finalize phase unit's real state. */
    private static final String FINALIZE_REAL_KEY = "phase-6-finalize/finalize.hand-back";

    @Test
    @DisplayName("both states of finalize.hand-back are kept apart by their unit and their local id is kept")
    void collisionIsReproducedAndSeparated() {
        var units = InvariantFixtures.defaultUnits();
        var expansion = CallGraphExpansion.of(units.get("plan"), units);

        var sameLocalId = expansion.states().values().stream()
                .filter(state -> "finalize.hand-back".equals(state.id())).toList();

        assertAll(
                () -> assertEquals(2, sameLocalId.size(), "two states carry the local id finalize.hand-back"),
                () -> assertTrue(expansion.states().containsKey(PLAN_CALL_KEY),
                        "the plan unit's call state is keyed by unit and local id"),
                () -> assertTrue(expansion.states().containsKey(FINALIZE_REAL_KEY),
                        "the finalize unit's real state is keyed by unit and local id"),
                () -> assertEquals("plan", expansion.owners().get(PLAN_CALL_KEY),
                        "the call state is owned by the plan unit"),
                () -> assertEquals("phase-6-finalize", expansion.owners().get(FINALIZE_REAL_KEY),
                        "the real state is owned by the finalize phase unit"),
                () -> assertInstanceOf(StateBehavior.SubWorkflowCall.class,
                        expansion.states().get(PLAN_CALL_KEY).behavior(),
                        "the plan state is the call of phase-6-finalize"),
                () -> assertInstanceOf(StateBehavior.AutoStep.class,
                        expansion.states().get(FINALIZE_REAL_KEY).behavior(),
                        "the finalize state is the real auto state"));
    }

    @Test
    @DisplayName("the call state's edge enters the callee's entry and the real state keeps its own edges")
    void callAndRealStateEdgesStayApart() {
        var units = InvariantFixtures.defaultUnits();
        var expansion = CallGraphExpansion.of(units.get("plan"), units);
        var graph = expansion.graph();

        assertAll(
                () -> assertEquals(Set.of(FINALIZE_REAL_KEY), graph.successors(PLAN_CALL_KEY),
                        "the call state enters the finalize entry state of the same name"),
                () -> assertEquals(Set.of("phase-6-finalize/finalize.archive-plan"),
                        graph.successors(FINALIZE_REAL_KEY),
                        "the real state keeps its transition into finalize.archive-plan"),
                () -> assertTrue(graph.predecessors(FINALIZE_REAL_KEY).contains(PLAN_CALL_KEY),
                        "the callee entry is reached from the call state"),
                () -> assertTrue(graph.predecessors("phase-6-finalize/finalize.archive-plan")
                                .contains(FINALIZE_REAL_KEY),
                        "the real state's edge leads into the archive step"));
    }
}
