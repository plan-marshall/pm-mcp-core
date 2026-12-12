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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;

/**
 * A lane is the plan unit's choice of phases (Phase Workflows Specification, Plan Unit Phases; Store Schemas
 * Specification, Phases as Sub-Workflows): the deep and light lanes call all seven phases, the land lane calls no
 * refine, outline or plan phase, and the adopt lane calls init and finalize only. Every phase is either called or
 * pruned, never both.
 *
 * @since 0.1
 */
// The contract of this class is the phase order and the lane's choice, not drawn data.
@DisplayName("LanePhases")
class LanePhasesTest {

    @Test
    @DisplayName("the deep and light lanes call all seven phases and prune none")
    void requestLanesCallEveryPhase() {
        assertAll(Arrays.stream(new Lane[]{Lane.DEEP, Lane.LIGHT}).map(lane -> () -> assertAll(
                () -> assertEquals(Phase.unitIds(), LanePhases.called(lane).stream().map(Phase::unitId).toList(),
                        "the lane calls all seven phases in order"),
                () -> assertEquals(List.of(), LanePhases.pruned(lane), "the lane prunes no phase"))));
    }

    @Test
    @DisplayName("the land lane calls init, execute, sanity-check and finalize")
    void landLaneChoice() {
        assertAll(
                () -> assertEquals(List.of(Phase.INIT, Phase.EXECUTE, Phase.SANITY_CHECK, Phase.FINALIZE),
                        LanePhases.called(Lane.LAND), "the land lane calls four phases"),
                () -> assertEquals(List.of(Phase.REFINE, Phase.OUTLINE, Phase.PLAN),
                        LanePhases.pruned(Lane.LAND), "the land lane prunes the planning phases"));
    }

    @Test
    @DisplayName("the adopt lane calls init and finalize only")
    void adoptLaneChoice() {
        assertAll(
                () -> assertEquals(List.of(Phase.INIT, Phase.FINALIZE), LanePhases.called(Lane.ADOPT),
                        "the adopt lane calls init and finalize"),
                () -> assertEquals(List.of(Phase.REFINE, Phase.OUTLINE, Phase.PLAN, Phase.EXECUTE,
                                Phase.SANITY_CHECK), LanePhases.pruned(Lane.ADOPT),
                        "the adopt lane prunes every other phase"));
    }

    @ParameterizedTest
    @EnumSource(Lane.class)
    @DisplayName("every phase is either called or pruned, never both")
    void theChoiceIsAPartition(Lane lane) {
        var called = LanePhases.called(lane);
        var pruned = LanePhases.pruned(lane);

        assertAll(
                () -> assertTrue(called.stream().noneMatch(pruned::contains),
                        "no phase is called and pruned at once"),
                () -> assertEquals(Phase.values().length, called.size() + pruned.size(),
                        "every phase is decided by the lane"));
    }
}
