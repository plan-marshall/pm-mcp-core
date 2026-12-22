/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The one rule of a ledger path shared by the landing's diff refusal and the epic staging set: a path below
 * {@code .marshall/epics/} is a ledger path, and one below {@code .marshall/archived-epics/} only while the epic
 * archives.
 */
@EnableGeneratorController
@DisplayName("LedgerPaths")
class LedgerPathsTest {

    @ParameterizedTest(name = "{0} archiving={1} -> {2}")
    @CsvSource({
            "'.marshall/epics/epic-a/epic.json', false, true",
            "'.marshall/epics/epic-a/queue/plan-a.json', false, true",
            "'.marshall/archived-epics/epic-a-2026-12-18/epic.json', false, false",
            "'.marshall/archived-epics/epic-a-2026-12-18/epic.json', true, true",
            "'.marshall/config/project.json', false, false",
            "'.marshall/epicsX/epic.json', true, false",
            "'.marshall/epics', false, false",
            "'.marshall/epics/../config/project.json', false, false",
            "'.marshall/epics/./epic-a/epic.json', false, false",
            "'/abs/.marshall/epics/epic-a/epic.json', false, false"
    })
    @DisplayName("is a ledger path only under the epic root and, while archiving, the archived root")
    void ledgerPathRule(String path, boolean archiving, boolean expected) {
        assertEquals(expected, LedgerPaths.isLedgerPath(path, archiving), "the ledger path rule holds");
    }

    @DisplayName("a missing path is refused")
    @Test
    void missingPathIsRefused() {
        assertThrows(NullPointerException.class, () -> LedgerPaths.isLedgerPath(null, false),
                "a missing path is refused");
    }
}
