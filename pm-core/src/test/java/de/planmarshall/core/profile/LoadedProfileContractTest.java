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

import static java.nio.charset.StandardCharsets.UTF_8;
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
 * The canonical object methods of a loaded profile (PM-CLIENT-5): the harness id, the set, the document and the bytes
 * identify the value, and the mutable byte array is compared by content rather than by identity.
 */
@EnableGeneratorController
@DisplayName("Contract of a loaded profile")
class LoadedProfileContractTest implements ShouldHandleObjectContracts<LoadedProfile> {

    @Override
    public LoadedProfile getUnderTest() {
        var document = JsonNode.object(Map.of(Generators.letterStrings(1, 8).next(),
                JsonNode.string(Generators.letterStrings(1, 20).next())));
        return new LoadedProfile(Generators.letterStrings(1, 20).next(), ProfileSetKind.MACHINE, document,
                Generators.letterStrings(1, 40).next().getBytes(UTF_8), LoadedProfile.State.VERIFIED, null);
    }

    @Test
    @DisplayName("two profiles built from equal bytes in separate arrays are equal and hash alike, different bytes or document are not")
    void shouldCompareValuesByContent() {
        var harnessId = Generators.letterStrings(1, 20).next();
        var key = Generators.letterStrings(1, 8).next();
        var value = Generators.letterStrings(1, 20).next();
        var document = JsonNode.object(Map.of(key, JsonNode.string(value)));
        var equalDocument = JsonNode.object(Map.of(key, JsonNode.string(value)));
        var bytes = Generators.letterStrings(1, 40).next().getBytes(UTF_8);
        var first = new LoadedProfile(harnessId, ProfileSetKind.MACHINE, document, bytes.clone(),
                LoadedProfile.State.VERIFIED, null);
        var second = new LoadedProfile(harnessId, ProfileSetKind.MACHINE, equalDocument, bytes.clone(),
                LoadedProfile.State.VERIFIED, null);
        // The flipped byte must differ from the generated one, which is the contract of this case.
        var changed = bytes.clone();
        changed[0] ^= 0x01;
        var different = new LoadedProfile(harnessId, ProfileSetKind.MACHINE, document, changed,
                LoadedProfile.State.VERIFIED, null);
        var otherDocument = JsonNode.object(Map.of(key, JsonNode.string(value + "x")));
        var differentDocument = new LoadedProfile(harnessId, ProfileSetKind.MACHINE, otherDocument, bytes.clone(),
                LoadedProfile.State.VERIFIED, null);

        assertAll(
                () -> assertEquals(first, second, "equal content in two arrays should be equal"),
                () -> assertEquals(first.hashCode(), second.hashCode(), "equal profiles should hash alike"),
                () -> assertNotEquals(first, different, "different bytes should not be equal"),
                () -> assertNotEquals(first, differentDocument, "different document should not be equal"));
    }

    /**
     * A profile is handed on as its document bytes and canonical digest; Java serialization is not part of its
     * contract.
     */
    @Override
    @Test
    @DisplayName("a loaded profile is deliberately not Serializable")
    public void shouldImplementSerializable() {
        assertFalse(Serializable.class.isAssignableFrom(LoadedProfile.class),
                "Not Serializable; document bytes are the wire form");
    }
}
