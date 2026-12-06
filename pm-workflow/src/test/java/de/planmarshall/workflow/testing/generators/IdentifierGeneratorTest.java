/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.testing.generators;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.IntStream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;

@DisplayName("Identifier generator")
@EnableGeneratorController
class IdentifierGeneratorTest {

    private static final int DRAWS = 100;

    private final IdentifierGenerator generator = new IdentifierGenerator(1, 8);

    @Test
    @DisplayName("Should yield letter identifiers within the requested bounds on every draw")
    void shouldYieldLetterIdentifiersWithinTheBounds() {
        var identifiers = IntStream.range(0, DRAWS).mapToObj(index -> generator.next()).toList();

        assertAll("the generated identifiers",
                () -> assertTrue(identifiers.stream().allMatch(id -> !id.isEmpty() && id.length() <= 8),
                        "Every identifier is within the requested bounds"),
                () -> assertTrue(identifiers.stream().allMatch(id -> id.chars().allMatch(Character::isLetter)),
                        "Every identifier holds letters only"),
                () -> assertTrue(identifiers.stream().distinct().count() > 1, "Repeated draws differ"));
    }

    @Test
    @DisplayName("Should accept a single-character bound as the shortest identifier")
    void shouldAcceptTheShortestBound() {
        var identifier = new IdentifierGenerator(1, 1).next();

        assertEquals(1, identifier.length(), "The shortest bound yields one character");
    }

    @Test
    @DisplayName("Should refuse a minimum below one and a maximum below the minimum")
    void shouldRefuseInvalidBounds() {
        assertAll("the refused bounds",
                () -> assertThrows(IllegalArgumentException.class, () -> new IdentifierGenerator(0, 5),
                        "A minimum below one is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new IdentifierGenerator(5, 4),
                        "A maximum below the minimum is refused"));
    }

    @Test
    @DisplayName("Should report the generated type")
    void shouldReportTheGeneratedType() {
        assertEquals(String.class, generator.getType(), "The generator names the identifier type");
    }

    @Test
    @DisplayName("Should be registered by the factory of the artifact")
    void shouldBeRegisteredByTheFactory() {
        assertInstanceOf(IdentifierGenerator.class, WorkflowGenerators.identifiers(1, 8),
                "The factory yields the generator");
    }
}
