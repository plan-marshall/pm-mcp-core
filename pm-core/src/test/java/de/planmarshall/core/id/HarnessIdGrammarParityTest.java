/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.id;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.role.RoleClass;
import de.planmarshall.core.role.qualification.GradedConfiguration;

/**
 * The harness-id grammar is the registry's {@link HarnessId#PATTERN}; every copy that reads it — the two schemas, the
 * graded configuration and the role artifact validator — must refuse the one-character id the registry refuses, so no
 * copy drifts back to the one-to-32 character form.
 * <p>
 * The two copies a schema does not state, the file-name grammar of {@code ShippedProfiles} and the bundled-icon grammar
 * of {@code ProfileValidator}, are private to their package; their one-character refusals are pinned beside them, by
 * {@code ShippedProfilesTest#refusesAOneCharacterFileName} and
 * {@code ProfileValidatorTest#oneCharacterBundledIconRefused}.
 */
@DisplayName("Harness-id grammar parity")
class HarnessIdGrammarParityTest {

    private static final String HARNESS_PROFILE = "de/planmarshall/core/profile/harness-profile-v1.schema.json";
    private static final String ROLE_ARTIFACT = "de/planmarshall/core/role/role-artifact-v1.schema.json";

    @Test
    @DisplayName("the registry grammar accepts two characters and refuses one")
    void registryGrammar() {
        assertAll(
                () -> assertTrue(HarnessId.matches("ab"), "a two-character id is a harness id"),
                () -> assertFalse(HarnessId.matches("a"), "a one-character id is not a harness id"));
    }

    @Test
    @DisplayName("the harness profile schema states the registry grammar")
    void harnessProfileSchema() {
        var properties = SchemaResource.object(SchemaResource.load(HARNESS_PROFILE).get("properties"));
        var harnessId = SchemaResource.object(properties.get("harness_id")).get("pattern");
        var icon = SchemaResource.object(properties.get("icon"));
        var bundled = SchemaResource.object(SchemaResource.object(icon.get("properties")).get("bundled"))
                .get("pattern");

        assertAll(
                () -> assertEquals(HarnessId.PATTERN.pattern(), harnessId,
                        "the harness id pattern is the registry's"),
                () -> assertEquals(HarnessId.PATTERN.pattern(), bundled,
                        "the bundled icon pattern is the registry's"));
    }

    @Test
    @DisplayName("the role artifact schema states the registry grammar")
    void roleArtifactSchema() {
        var properties = SchemaResource.object(SchemaResource.load(ROLE_ARTIFACT).get("properties"));
        var harness = SchemaResource.object(properties.get("harness")).get("pattern");

        assertEquals(HarnessId.PATTERN.pattern(), harness, "the role's harness pattern is the registry's");
    }

    @Test
    @DisplayName("the graded configuration refuses a one-character harness")
    void gradedConfigurationRefusesOneCharacter() {
        var refusal = assertThrows(IllegalArgumentException.class,
                HarnessIdGrammarParityTest::invalidGradedConfiguration,
                "a one-character harness is refused");

        assertTrue(refusal.getMessage().contains("harness"), "the refusal names the harness");
    }

    private static GradedConfiguration invalidGradedConfiguration() {
        // Contract: the profile digest's wire form, sha256: and 64 lower-case hexadecimal digits
        return GradedConfiguration.builder()
                .harness("a")
                .harnessVersion("1.0")
                .model("model")
                .tools(List.of())
                .roleClass(RoleClass.WRITER)
                .skillDigests(Map.of())
                .profileDigest("sha256:" + "0".repeat(64))
                .build();
    }
}
