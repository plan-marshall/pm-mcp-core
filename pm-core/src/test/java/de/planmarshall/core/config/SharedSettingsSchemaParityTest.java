/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Holds {@link SharedSettings} against {@code $defs/settings} of {@code local-config.schema.json}, the definition
 * {@code project_defaults} of {@code machine-config.schema.json} refers to (PM-EXT-6).
 */
@EnableGeneratorController
@DisplayName("Shared settings schema parity")
class SharedSettingsSchemaParityTest {

    // the resource path and the JSON Schema keywords are the contract of the schema file
    private static final String LOCAL_CONFIG = "de/planmarshall/core/config/local-config.schema.json";

    @Test
    @DisplayName("Should hold exactly the members $defs/settings declares, in their order")
    void shouldHoldExactlyTheDeclaredMembers() {
        var settings = SchemaResource.object(SchemaResource.object(SchemaResource.load(LOCAL_CONFIG).get("$defs"))
                .get("settings"));
        var declared = SchemaResource.object(settings.get("properties")).keySet().stream().map(String::valueOf)
                .toList();

        assertAll(() -> assertEquals(declared, SharedSettings.members(), "the list equals the schema's members"),
                () -> assertTrue(declared.contains("qualification"), "the schema declares the qualification"));
    }

    @Test
    @DisplayName("Should refuse an undeclared member by its name and pass every declared one")
    void shouldRefuseAnUndeclaredMember() {
        var misspelled = "qualificaton";
        var unknown = CoreGenerators.lowerCaseWords(12, 20).next() + "_x";

        assertAll(() -> assertEquals(List.of(), SharedSettings.members().stream()
                                .filter(member -> SharedSettings.refusalOf(member).isPresent()).toList(),
                        "no declared member is refused"),
                () -> assertTrue(SharedSettings.refusalOf(misspelled).orElseThrow()
                                .startsWith("'project_defaults' declares the undeclared member 'qualificaton'"),
                        "the refusal names the misspelled member"),
                () -> assertTrue(SharedSettings.refusalOf(unknown).orElseThrow().contains("'" + unknown + "'"),
                        "the refusal names an unknown member"),
                () -> assertTrue(SharedSettings.refusalOf(unknown).orElseThrow()
                        .endsWith(String.join(", ", SharedSettings.members())), "the refusal lists the members"),
                () -> assertEquals(Optional.empty(), SharedSettings.refusalOf("epic"), "a declared member passes"),
                () -> assertThrows(NullPointerException.class, () -> SharedSettings.refusalOf(null),
                        "a null member is refused"));
    }
}
