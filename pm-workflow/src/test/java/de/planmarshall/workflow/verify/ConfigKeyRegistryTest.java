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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The registry of the closed configuration: its map key and the key of the value it holds are one, so {@code find} and
 * {@code contains} never disagree with the value's own key.
 */
@EnableGeneratorController
@DisplayName("The configuration key registry")
class ConfigKeyRegistryTest {

    /** @return a dotted configuration key whose segments are generated, as the registry stores arbitrary keys */
    private static String key() {
        return "project." + CoreGenerators.lowerCaseWords(1, 8).next();
    }

    @Test
    @DisplayName("refuses a map whose key differs from the key of its value")
    void refusesAMismatchedMapKey() {
        var key = key();
        var value = new ConfigKeyRegistry.ConfigKey(key, null, false);
        var mismatched = Map.of(key + "x", value);

        assertThrows(IllegalArgumentException.class, () -> new ConfigKeyRegistry(mismatched),
                "the registry refuses a mismatched map key");
    }

    @Test
    @DisplayName("of derives the keys from the values and refuses a duplicate")
    void ofDerivesTheKeys() {
        var key = key();
        var first = new ConfigKeyRegistry.ConfigKey(key, null, false);
        var second = new ConfigKeyRegistry.ConfigKey(key, new InputType.Enumeration(List.of("a")), true);
        var duplicates = List.of(first, second);
        var registry = ConfigKeyRegistry.of(List.of(first));

        assertAll(
                () -> assertTrue(registry.contains(key), "the key is registered by its value's key"),
                () -> assertSame(first, registry.find(key).orElseThrow(),
                        "the value is found by its key"),
                () -> assertThrows(IllegalArgumentException.class, () -> ConfigKeyRegistry.of(duplicates),
                        "a key registered twice is refused"));
    }
}
