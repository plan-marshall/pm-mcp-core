/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.buildsystem.BuildSystemRecordValidator;

/**
 * {@link DiscoveredModuleFacts} is the module record Axis A reads: the build-system predicate holds for a member, the
 * value {@code none} holds only for a module discovery attributes no build system, and the module record of the
 * {@code module_discovery} fact carries the decided {@code build_systems} array (PM-WATCH-EXT-36, operator decision
 * 2026-10-29). The module ids, paths and coordinates are the fixture's own; the schema member names and the build-system
 * values are the wire format.
 */
@DisplayName("Discovered module facts")
class DiscoveredModuleFactsTest {

    private static final String MODULE_SCHEMA = "de/planmarshall/core/store/fact-module-discovery.schema.json";

    /** The SHA-256 of no bytes; the descriptor hash of a module without a descriptor (the wire value, not data). */
    private static final String DESCRIPTOR_HASH =
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855";

    private static DiscoveredModuleFacts facts(@Nullable String packaging,
            Set<String> buildSystems) {
        return DiscoveredModuleFacts.builder()
                .moduleId("pm-core")
                .path("pm-core")
                .packaging(packaging)
                .declaredDependencies(List.of("de.cuioss:cui-java-tools:1.0", "de.planmarshall:pm-api:1.0"))
                .buildSystems(buildSystems)
                .testDirectoryPresent(true)
                .files(Set.of("pom.xml", "src/main/java"))
                .coordinates(Map.of("maven", "de.planmarshall:pm-core"))
                .parent("reactor")
                .componentRefs(List.of())
                .descriptorHash(DESCRIPTOR_HASH)
                .build();
    }

    @Test
    @DisplayName("the facts answer the predicates Axis A asks")
    void factsAnswerThePredicates() {
        var facts = facts("jar", Set.of("maven", "npm"));

        assertAll(
                () -> assertEquals("pm-core", facts.moduleId(), "The module id is the fixture's"),
                () -> assertEquals("pm-core", facts.path(), "The module path is the fixture's"),
                () -> assertEquals("jar", facts.packagingFact().orElse(""), "The packaging fact is the module's"),
                () -> assertTrue(facts.hasBuildSystem("maven"), "The module is attributed maven"),
                () -> assertTrue(facts.hasBuildSystem("npm"), "The module is attributed npm"),
                () -> assertFalse(facts.hasBuildSystem("none"), "A module with a build system is not none"),
                () -> assertTrue(facts.declaresDependencyContaining("de.cuioss"),
                        "A coordinate contains the fragment"),
                () -> assertFalse(facts.declaresDependencyContaining("org.springframework"),
                        "No coordinate contains the fragment"),
                () -> assertTrue(facts.fileExists("pom.xml"), "The module carries the file"),
                () -> assertFalse(facts.fileExists("build.gradle"), "The module carries no such file"));
    }

    @Test
    @DisplayName("none holds only for a module without a build system")
    void noneHoldsWithoutABuildSystem() {
        var facts = facts(null, Set.of());

        assertAll(
                () -> assertTrue(facts.hasBuildSystem("none"), "An unattributed module is none"),
                () -> assertFalse(facts.hasBuildSystem("maven"), "An unattributed module is not maven"),
                () -> assertTrue(facts.packagingFact().isEmpty(), "A module without packaging reports none"));
    }

    @Test
    @DisplayName("carries the coordinate, the parent and the component references")
    void carriesTheCarriedFacts() {
        var facts = facts("jar", Set.of("maven"));

        assertAll(
                () -> assertEquals("de.planmarshall:pm-core", facts.coordinate("maven").orElse(""),
                        "The Maven coordinate is carried"),
                () -> assertTrue(facts.coordinate("npm").isEmpty(), "A build system without a coordinate is empty"),
                () -> assertEquals("reactor", facts.parentModule().orElse(""), "The reactor parent is carried"),
                () -> assertTrue(facts.componentRefs().isEmpty(), "A module names no component reference"),
                () -> assertEquals(DESCRIPTOR_HASH, facts.descriptorHash(), "The descriptor hash is carried"));
    }

    @Test
    @DisplayName("a blank module id or path is refused")
    void blankIdentityRefused() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, DiscoveredModuleFactsTest::blankModuleId,
                        "A blank module id is refused"),
                () -> assertThrows(IllegalArgumentException.class, DiscoveredModuleFactsTest::blankModulePath,
                        "A blank module path is refused"));
    }

    private static void blankModuleId() {
        DiscoveredModuleFacts.builder()
                .moduleId(" ")
                .path("pm-core")
                .declaredDependencies(List.of())
                .buildSystems(Set.of())
                .files(Set.of())
                .coordinates(Map.of())
                .componentRefs(List.of())
                .descriptorHash(DESCRIPTOR_HASH)
                .build();
    }

    private static void blankModulePath() {
        DiscoveredModuleFacts.builder()
                .moduleId("pm-core")
                .path("")
                .declaredDependencies(List.of())
                .buildSystems(Set.of())
                .files(Set.of())
                .coordinates(Map.of())
                .componentRefs(List.of())
                .descriptorHash(DESCRIPTOR_HASH)
                .build();
    }

    @Test
    @DisplayName("the module record carries the decided build_systems array")
    void moduleRecordCarriesTheBuildSystemsArray() {
        var modules = SchemaResource.object(SchemaResource.object(SchemaResource.load(MODULE_SCHEMA).get("properties"))
                .get("modules"));
        var module = SchemaResource.object(modules.get("items"));
        var properties = SchemaResource.object(module.get("properties"));
        var required = SchemaResource.array(module.get("required")).stream().map(String::valueOf).toList();
        var buildSystems = SchemaResource.object(properties.get("build_systems"));
        var items = SchemaResource.object(buildSystems.get("items"));

        assertAll(
                () -> assertTrue(required.contains("build_systems"), "The record requires the array"),
                () -> assertFalse(properties.containsKey("build_system"), "The single string member is gone"),
                () -> assertEquals("array", buildSystems.get("type"), "The member is an array"),
                () -> assertEquals(BuildSystemRecordValidator.BUILD_SYSTEM_ID_PATTERN,
                        items.get("pattern"), "The array carries the build-system id grammar"),
                () -> assertTrue(Pattern.matches(BuildSystemRecordValidator.BUILD_SYSTEM_ID_PATTERN,
                                "marshall-plugin"),
                        "The grammar accepts the compiled hyphenated id"),
                () -> assertFalse(items.containsKey("enum"), "No closed enumeration binds the ids"));
    }
}
