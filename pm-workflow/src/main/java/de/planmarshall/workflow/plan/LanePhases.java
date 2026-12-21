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

import java.util.Arrays;
import java.util.List;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.plan.PlanInstanceHeader.Lane;

/**
 * The plan unit's choice of phases, per lane (PM-IMPL-5, PM-WF-16): a lane is the plan unit's choice of the phases it
 * calls, never a phase of its own. The {@code deep} and {@code light} lanes call all seven phases; the {@code land}
 * lane calls no refine, outline or plan phase and calls the {@code land.*} sub-workflow inside {@code execute}; the
 * {@code adopt} lane calls {@code init} and then {@code finalize}. A phase a lane does not call is a pruned call of the
 * plan instance, which {@link InstancePruner} records with the reason {@link PruneReason#OTHER_LANE}.
 *
 * @since 0.1
 */
@UtilityClass
public final class LanePhases {

    /**
     * @param lane the lane
     * @return the phases the lane calls, in phase order
     */
    public static List<Phase> called(Lane lane) {
        return Arrays.stream(Phase.values()).filter(phase -> !pruned(lane).contains(phase)).toList();
    }

    /**
     * @param lane the lane
     * @return the phases the lane does not call, in phase order; empty for the deep and light lanes, which call all
     *         seven
     */
    public static List<Phase> pruned(Lane lane) {
        return switch (lane) {
            case DEEP, LIGHT -> List.of();
            case LAND -> List.of(Phase.REFINE, Phase.OUTLINE, Phase.PLAN);
            case ADOPT -> List.of(Phase.REFINE, Phase.OUTLINE, Phase.PLAN, Phase.EXECUTE, Phase.SANITY_CHECK);
        };
    }
}
