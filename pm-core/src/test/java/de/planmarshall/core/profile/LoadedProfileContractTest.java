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
import java.time.Instant;
import java.util.List;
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
     * The record identifies the value by all six of its components: a difference in the harness id, the set, the state
     * or the verification record is a different profile even where the document bytes agree.
     */
    @Test
    @DisplayName("a difference in any component it names makes a different profile")
    void shouldDistinguishOneComponent() {
        var harnessId = "c" + Generators.letterStrings(3, 12).next();
        var document = JsonNode.object(Map.of(Generators.letterStrings(1, 8).next(),
                JsonNode.string(Generators.letterStrings(1, 20).next())));
        var bytes = Generators.letterStrings(1, 40).next().getBytes(UTF_8);
        var verification = new VerificationRecord(VerificationRecord.FORMAT_VERSION, harnessId,
                "%064x".formatted(Generators.longs().next()),
                Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()),
                new VerificationRecord.Tool("1.0.0", "%07x".formatted(Generators.integers(0, 0x0FFFFFF).next())),
                new VerificationRecord.HarnessBuild("acme-cli", "1.4.0",
                        "sha256:" + "%064x".formatted(Generators.longs().next()), List.of()),
                new VerificationRecord.Platform("linux", "x86_64", "none"),
                Map.of());
        var base = new LoadedProfile(harnessId, ProfileSetKind.MACHINE, document, bytes.clone(),
                LoadedProfile.State.VERIFIED, verification);
        // Each variant changes exactly the one component its name gives, so equality has to read that component.
        var otherHarness = new LoadedProfile(harnessId + "x", ProfileSetKind.MACHINE, document, bytes.clone(),
                LoadedProfile.State.VERIFIED, verification);
        var otherKind = new LoadedProfile(harnessId, ProfileSetKind.PROJECT, document, bytes.clone(),
                LoadedProfile.State.VERIFIED, verification);
        var otherState = new LoadedProfile(harnessId, ProfileSetKind.MACHINE, document, bytes.clone(),
                LoadedProfile.State.VERIFIED_ON_OTHER_BUILD, verification);
        var otherVerification = new VerificationRecord(VerificationRecord.FORMAT_VERSION, harnessId,
                "%064x".formatted(Generators.longs().next()),
                Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()),
                new VerificationRecord.Tool("1.0.0", "%07x".formatted(Generators.integers(0, 0x0FFFFFF).next())),
                new VerificationRecord.HarnessBuild("acme-cli", "1.4.0",
                        "sha256:" + "%064x".formatted(Generators.longs().next()), List.of()),
                new VerificationRecord.Platform("linux", "x86_64", "none"),
                Map.of());
        var otherRecord = new LoadedProfile(harnessId, ProfileSetKind.MACHINE, document, bytes.clone(),
                LoadedProfile.State.VERIFIED, otherVerification);
        var withoutRecord = new LoadedProfile(harnessId, ProfileSetKind.MACHINE, document, bytes.clone(),
                LoadedProfile.State.VERIFIED, null);

        assertAll(
                () -> assertNotEquals(base, otherHarness, "a different harness id is a different profile"),
                () -> assertNotEquals(base, otherKind, "a different set is a different profile"),
                () -> assertNotEquals(base, otherState, "a different state is a different profile"),
                () -> assertNotEquals(base, otherRecord, "another record is a different profile"),
                () -> assertNotEquals(base, withoutRecord, "an absent record is a different profile"));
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
