/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.ast;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * One entry of a {@code depends_on_config} clause (PM-IMPL-5): a key and the value the guard needs, written as
 * {@code key=value}.
 */
@EnableGeneratorController
@DisplayName("ConfigCondition")
class ConfigConditionTest {

    @Test
    @DisplayName("Should write itself as key=value and refuse a missing key or value")
    void shouldWriteItselfAndRefuseNull() {
        var key = WorkflowGenerators.identifiers(1, 8).next();
        var value = WorkflowGenerators.identifiers(1, 8).next();

        var condition = new ConfigCondition(key, value);

        assertAll(() -> assertEquals(key + "=" + value, condition.sourceText(), "the entry is written key=value"),
                () -> assertThrows(NullPointerException.class, () -> new ConfigCondition(null, value),
                        "an entry without a key is refused"),
                () -> assertThrows(NullPointerException.class, () -> new ConfigCondition(key, null),
                        "an entry without a value is refused"));
    }
}
