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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.valueobjects.junit5.contracts.ShouldHandleObjectContracts;
import java.io.Serializable;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The canonical object methods of the profile tree (PM-CLIENT-5): two trees are equal exactly when they carry the same
 * members, elements and values, so a tree can be compared and used as a map key.
 */
@EnableGeneratorController
@DisplayName("Contract of the profile JSON tree")
class JsonNodeContractTest implements ShouldHandleObjectContracts<JsonNode> {

    @Override
    public JsonNode getUnderTest() {
        return JsonNode.object(Map.of(Generators.letterStrings(1, 8).next(),
                JsonNode.string(Generators.letterStrings(1, 20).next())));
    }

    @Test
    @DisplayName("two trees carrying equal members and values are equal and hash alike, a changed value or member is not")
    void shouldCompareTreesByValue() {
        var key = Generators.letterStrings(1, 8).next();
        var value = Generators.letterStrings(1, 20).next();
        var first = JsonNode.object(Map.of(key, JsonNode.string(value)));
        var second = JsonNode.object(Map.of(key, JsonNode.string(value)));
        // The changed value and the changed member name must differ from the generated ones, which is the contract.
        var different = JsonNode.object(Map.of(key, JsonNode.string(value + "x")));
        var differentMember = JsonNode.object(Map.of(key + "y", JsonNode.string(value)));

        assertAll(
                () -> assertEquals(first, second, "equal tree content should be equal"),
                () -> assertEquals(first.hashCode(), second.hashCode(), "equal trees should hash alike"),
                () -> assertNotEquals(first, different, "a changed value should not be equal"),
                () -> assertNotEquals(first, differentMember, "a changed member name should not be equal"));
    }

    /**
     * The tree is never written with Java serialization: canonical JSON is its wire form, and a profile is hashed and
     * compared as those bytes.
     */
    @Override
    @Test
    @DisplayName("the tree is deliberately not Serializable")
    public void shouldImplementSerializable() {
        assertFalse(Serializable.class.isAssignableFrom(JsonNode.class),
                "Not Serializable; canonical JSON is the wire form");
    }
}
