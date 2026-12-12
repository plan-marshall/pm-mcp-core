/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.domain.DiscoveredModuleFacts;

/**
 * The snapshot carries the three members the {@code module_discovery} schema requires — {@code descriptor_tree_hash},
 * {@code modules} and {@code diagnostics} — and validates its tree hash (Domain Extensions § Live Crawl, Snapshot as
 * Cache). The schema member names are the wire format, the contract of the snapshot.
 */
@DisplayName("Module discovery snapshot")
class ModuleDiscoverySnapshotTest {

    private static final String SCHEMA = "de/planmarshall/core/store/fact-module-discovery.schema.json";

    private static ModuleDiscoverySnapshot snapshot(String hash) {
        return new ModuleDiscoverySnapshot(hash, List.of(DiscoveredModuleFacts.builder()
                .moduleId("pm-core")
                .path("pm-core")
                .declaredDependencies(List.of())
                .buildSystems(Set.of("maven"))
                .files(Set.of("pom.xml"))
                .coordinates(Map.of("maven", "de.planmarshall:pm-core"))
                .componentRefs(List.of())
                .descriptorHash("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")
                .build()), List.of(new DiscoveryDiagnostic("pom.xml", "the diagnostic")));
    }

    @Test
    @DisplayName("carries the three required schema members")
    void carriesTheRequiredMembers() {
        var required = SchemaResource.array(SchemaResource.load(SCHEMA).get("required")).stream()
                .map(String::valueOf).collect(Collectors.toSet());
        var components = Arrays.stream(ModuleDiscoverySnapshot.class.getRecordComponents())
                .map(component -> component.getName().replaceAll("([A-Z])", "_$1").toLowerCase())
                .collect(Collectors.toSet());

        assertAll(
                () -> assertEquals(Set.of("descriptor_tree_hash", "modules", "diagnostics"), required,
                        "The schema requires the three snapshot members"),
                () -> assertEquals(required, components, "The snapshot record carries the required members"));
    }

    @Test
    @DisplayName("finds a module by its id")
    void findsModuleById() {
        var snapshot = snapshot("a".repeat(64));

        assertAll(
                () -> assertTrue(snapshot.module("pm-core").isPresent(), "The discovered module is found"),
                () -> assertTrue(snapshot.module("absent").isEmpty(), "An absent module is empty"));
    }

    @Test
    @DisplayName("refuses a tree hash that is not 64 lowercase hexadecimal characters")
    void refusesInvalidHash() {
        assertThrows(IllegalArgumentException.class, () -> snapshot("not-a-hash"),
                "A hash outside the schema pattern is refused");
    }
}
