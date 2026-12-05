/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The {@code headless.usage.accumulation} of a profile as {@link Accumulation#of} reads it (PM-CLIENT-5, Harness Profiles §
 * One Turn Counted Once; ADR core-profile/020): an absent member is {@code per_turn}, an explicit JSON {@code null} is
 * refused like any other non-name, and a closed name is read. The member name and the closed names are the schema's wire
 * contract.
 */
@EnableGeneratorController
@DisplayName("Accumulation")
class AccumulationTest {

    @Test
    @DisplayName("an absent member reads per_turn")
    void anAbsentMemberIsPerTurn() {
        var usage = JsonNode.object(Map.of());

        assertEquals(Accumulation.PER_TURN, Accumulation.of(usage), "an absent accumulation is per_turn");
    }

    @Test
    @DisplayName("an explicit JSON null is refused like any non-name")
    void anExplicitNullIsRefused() {
        var usage = JsonNode.object(Map.of(ProfileStages.ACCUMULATION, JsonNode.nullValue()));

        var refusal = assertThrows(IllegalArgumentException.class, () -> Accumulation.of(usage),
                "an explicit null accumulation is refused");

        assertEquals("'headless.usage.accumulation' must be a closed name", refusal.getMessage(),
                "the refusal names the closed-name rule");
    }

    @Test
    @DisplayName("a string outside the closed names is refused")
    void anUnknownNameIsRefused() {
        var name = Generators.letterStrings(3, 10).next();
        var usage = JsonNode.object(Map.of(ProfileStages.ACCUMULATION, JsonNode.string(name)));

        var refusal = assertThrows(IllegalArgumentException.class, () -> Accumulation.of(usage),
                "an unknown accumulation name is refused");

        assertEquals("Not an accumulation: " + name, refusal.getMessage(), "the refusal names the unknown name");
    }

    @ParameterizedTest
    @EnumSource(Accumulation.class)
    @DisplayName("a closed name is read")
    void aClosedNameIsRead(Accumulation accumulation) {
        var usage = JsonNode.object(Map.of(ProfileStages.ACCUMULATION, JsonNode.string(accumulation.wireName())));

        assertEquals(accumulation, Accumulation.of(usage), "the declared closed name is read");
    }
}
