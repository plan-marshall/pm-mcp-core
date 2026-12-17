/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.primitive;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.SourceManifest.Kind;
import de.planmarshall.workflow.plan.PlanAxisLevels;
import de.planmarshall.workflow.plan.PlanFacts.Level;

/**
 * The decision of what {@code init.options} asks: the posture only where no level sets it, with {@code standard}
 * preselected; the base branch only where no level sets it and never for a {@code pr} start.
 */
@DisplayName("Init options asked when needed")
class InitOptionsNeedTest {

    @Test
    @DisplayName("Should ask the posture only where no level sets it")
    void asksPostureOnlyWhereNoLevelSetsIt() {
        var unset = PlanAxisLevels.builder().build();
        var project = PlanAxisLevels.builder().level(Level.PROJECT, Map.of("posture", "full")).build();
        var machine = PlanAxisLevels.builder().level(Level.MACHINE, Map.of("posture", "minimal")).build();
        var plan = PlanAxisLevels.builder().level(Level.PROJECT, Map.of("posture", "full"))
                .level(Level.PLAN, Map.of("posture", "minimal")).build();

        assertTrue(InitOptionsNeed.asksPosture(unset), "No level should ask the posture");
        assertFalse(InitOptionsNeed.asksPosture(project), "A project posture should not be asked");
        assertFalse(InitOptionsNeed.asksPosture(machine), "A machine posture should not be asked");
        assertFalse(InitOptionsNeed.asksPosture(plan), "A plan posture should not be asked");
        assertEquals("standard", InitOptionsNeed.defaultPosture(), "The offer should preselect the standard posture");
    }

    @Test
    @DisplayName("Should ask posture and base branch exactly by the levels that set them")
    void asksNoneOneOrBoth() {
        var unset = PlanAxisLevels.builder().build();
        var withPosture = PlanAxisLevels.builder().level(Level.PROJECT, Map.of("posture", "standard")).build();

        var none = InitOptionsNeed.options(withPosture, "main", null, null, Kind.DESCRIPTION);
        var baseOnly = InitOptionsNeed.options(withPosture, null, null, null, Kind.DESCRIPTION);
        var postureOnly = InitOptionsNeed.options(unset, "main", null, null, Kind.DESCRIPTION);
        var both = InitOptionsNeed.options(unset, null, null, null, Kind.DESCRIPTION);
        var projectBase = InitOptionsNeed.options(unset, null, "main", null, Kind.DESCRIPTION);
        var machineBase = InitOptionsNeed.options(unset, null, null, "main", Kind.DESCRIPTION);

        assertTrue(none.none(), "Both set values should ask nothing");
        assertTrue(baseOnly.baseBranch() && !baseOnly.posture(), "Only the base branch should be asked");
        assertTrue(postureOnly.posture() && !postureOnly.baseBranch(), "Only the posture should be asked");
        assertTrue(both.posture() && both.baseBranch(), "Both values should be asked");
        assertTrue(!projectBase.baseBranch(), "A project base branch should not be asked");
        assertTrue(!machineBase.baseBranch(), "A machine base branch should not be asked");
    }

    @Test
    @DisplayName("Should never ask the base branch for a pr start")
    void neverAsksBaseBranchForPullRequest() {
        var unset = PlanAxisLevels.builder().build();

        var pr = InitOptionsNeed.options(unset, null, null, null, Kind.PR);
        var description = InitOptionsNeed.options(unset, null, null, null, Kind.DESCRIPTION);

        assertFalse(pr.baseBranch(), "A pr start should never be asked its base branch");
        assertTrue(description.baseBranch(), "A description start should be asked its base branch");
    }
}
