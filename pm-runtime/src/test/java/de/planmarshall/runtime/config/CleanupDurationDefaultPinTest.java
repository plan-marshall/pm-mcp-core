/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.config.CompiledDefaults;

/**
 * Holds the pm-runtime cleanup owner constants equal to their compiled default rows (G15, R10).
 */
@DisplayName("pm-runtime cleanup default owner pins")
class CleanupDurationDefaultPinTest {

    @Test
    @DisplayName("CleanupDuration and CleanupSettings constants equal their rows")
    void cleanupConstantsEqualTheirRows() {
        assertEquals(CleanupDuration.DEFAULT_DAYS,
                CompiledDefaults.valueOf("local-config.cleanup.plans_after_days").orElseThrow()
                        .integerValue().orElseThrow(),
                "The cleanup duration default should equal its row");
        assertEquals(CleanupDuration.DEFAULT_DAYS,
                CompiledDefaults.valueOf("local-config.cleanup.epics_after_days").orElseThrow()
                        .integerValue().orElseThrow(),
                "The cleanup epics duration should equal its row");
        assertEquals(CleanupDuration.DEFAULT_DAYS,
                CompiledDefaults.valueOf("local-config.cleanup.logs_after_days").orElseThrow()
                        .integerValue().orElseThrow(),
                "The cleanup logs duration should equal its row");
        assertEquals(CleanupSettings.DEFAULT_TASK_RECORDS_DAYS,
                CompiledDefaults.valueOf("local-config.retention.task_records_days").orElseThrow()
                        .integerValue().orElseThrow(),
                "The task record retention should equal its row");
        assertEquals(CleanupSettings.DEFAULT_RETIRED_LESSON_BODIES_DAYS,
                CompiledDefaults.valueOf("local-config.retention.retired_lesson_bodies_days").orElseThrow()
                        .integerValue().orElseThrow(),
                "The lesson body retention should equal its row");
        assertEquals(CleanupSettings.DEFAULT_ARCH_CONSTRAINT_QUIET_DAYS,
                CompiledDefaults.valueOf("local-config.retention.arch_constraint_quiet_days").orElseThrow()
                        .integerValue().orElseThrow(),
                "The arch constraint quiet window should equal its row");
        assertEquals(CleanupSettings.DEFAULT_WORKSPACE_ROWS_DAYS,
                CompiledDefaults.valueOf("local-config.retention.workspace_rows_days").orElseThrow()
                        .integerValue().orElseThrow(),
                "The workspace retention should equal its row");
    }
}
