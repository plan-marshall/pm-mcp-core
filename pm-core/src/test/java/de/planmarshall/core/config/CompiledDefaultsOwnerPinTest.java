/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.store.QualificationSettings;
import de.planmarshall.core.store.ReviewBotWindows;

/**
 * Holds the pm-core owner constants equal to their compiled default rows (G15, R10).
 */
@DisplayName("pm-core compiled default owner pins")
class CompiledDefaultsOwnerPinTest {

    @Test
    @DisplayName("QualificationSettings constants equal their table rows")
    void qualificationSettingsConstantsEqualTheirRows() {
        assertEquals(QualificationSettings.DEFAULT_AGREEMENT_LEVEL,
                CompiledDefaults.valueOf("local-config.qualification.agreement_level").orElseThrow()
                        .integerValue().orElseThrow(),
                "The agreement level constant should equal its row");
        assertEquals(QualificationSettings.DEFAULT_ALLOWED_GAP,
                CompiledDefaults.valueOf("local-config.qualification.allowed_gap").orElseThrow()
                        .integerValue().orElseThrow(),
                "The allowed gap constant should equal its row");
    }

    @Test
    @DisplayName("EffectiveRole context budget equals its table row")
    void effectiveRoleContextBudgetEqualsItsRow() {
        assertEquals(EffectiveRole.COMPILED_CONTEXT_BUDGET,
                CompiledDefaults.valueOf("local-config.envelope_budget_tokens").orElseThrow()
                        .integerValue().orElseThrow(),
                "The context budget constant should equal its row");
    }

    @Test
    @DisplayName("The review-bot windows read the compiled floor constant")
    void reviewBotWindowsReadTheCompiledFloor() {
        assertEquals(CompiledDefaults.REVIEW_RATE_WINDOW_FLOOR_SECONDS, ReviewBotWindows.compiledFloorSeconds(),
                "The store should read the CompiledDefaults floor");
        assertEquals(CompiledDefaults.pinnedConstants().get(CompiledDefaults.RATE_WINDOW_FLOOR_KEY),
                ReviewBotWindows.compiledFloorSeconds(), "The store floor should equal the pinned constant");
    }
}
