/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.buildsystem;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.build.CoverageFormat;
import de.planmarshall.core.build.CoverageParsers;
import de.planmarshall.core.discovery.DiscoveryParsers;
import de.planmarshall.core.discovery.DiscoveryTemplates;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.WrapperName;

/**
 * The shipped build-system records keep parity with the values compiled before the catalogue existed (Domain
 * Extensions § Catalogues as Data, Build Systems): the wrappers of {@code ProjectEnrolment}, the default discovery
 * templates of {@code DiscoveryTemplates}, the descriptor file names of {@code ModuleDiscovery} and the parser of each
 * build system.
 */
@DisplayName("Shipped build-system records parity")
class BuildSystemRecordsParityTest {

    private static final BuildSystemRecords RECORDS = BuildSystemRecords.compiled();

    private static List<String> arguments(Argv argv) {
        var arguments = new ArrayList<String>();
        for (var element : argv.elements()) {
            switch (element) {
                case Argv.Literal(var value) -> arguments.add(value);
                case Argv.ModuleGroup(var group) -> arguments.add(String.join(" ", group));
            }
        }
        return arguments;
    }

    @Test
    @DisplayName("the shipped catalogue holds the four build systems")
    void shippedCatalogueHoldsTheFourBuildSystems() {
        assertAll(
                () -> assertEquals(List.of("maven", "gradle", "npm", "pyproject"), List.copyOf(RECORDS.ids()),
                        "The shipped records are the four build systems"),
                () -> assertEquals(BuildSystemRecords.COMPILED_LOG_PARSERS, Set.of("maven", "gradle", "npm", "pyproject"),
                        "The compiled log parser ids are the four build systems"));
    }

    @Test
    @DisplayName("the wrappers equal the wrapper names compiled in ProjectEnrolment")
    void wrappersEqualTheCompiledWrapperNames() {
        var compiledNames = Arrays.stream(WrapperName.values()).map(WrapperName::wireName).toList();
        var shippedNames = RECORDS.records().stream().flatMap(buildSystem -> buildSystem.wrappers().stream())
                .toList();

        assertAll(
                () -> assertEquals(List.of("mvnw"), RECORDS.require("maven").wrappers(),
                        "Maven ships the mvnw wrapper"),
                () -> assertEquals(List.of("gradlew"), RECORDS.require("gradle").wrappers(),
                        "Gradle ships the gradlew wrapper"),
                () -> assertEquals(List.of(), RECORDS.require("npm").wrappers(), "npm ships no wrapper"),
                () -> assertEquals(List.of("pw"), RECORDS.require("pyproject").wrappers(),
                        "pyproject ships the pw wrapper"),
                () -> assertEquals(Set.copyOf(compiledNames), Set.copyOf(shippedNames),
                        "The shipped wrappers are the compiled wrapper names"));
    }

    @Test
    @DisplayName("the discovery templates equal the compiled defaults of DiscoveryTemplates")
    void discoveryTemplatesEqualTheCompiledDefaults() {
        var maven = RECORDS.require("maven").discoveryTemplates();
        var gradle = RECORDS.require("gradle").discoveryTemplates();

        assertAll(
                () -> assertEquals(List.of("help:all-profiles", "dependency:tree", "-DoutputType=text"),
                        arguments(maven.get(DiscoveryTemplates.TEMPLATE)),
                        "The Maven template is the compiled default"),
                () -> assertEquals(List.of("properties", "dependencies", "tasks", "--console=plain"),
                        arguments(gradle.get(DiscoveryTemplates.TEMPLATE)),
                        "The Gradle template is the compiled default"),
                () -> assertTrue(RECORDS.require("npm").discoveryTemplates().isEmpty(),
                        "npm ships no discovery template"),
                () -> assertTrue(RECORDS.require("pyproject").discoveryTemplates().isEmpty(),
                        "pyproject ships no discovery template"));
    }

    @Test
    @DisplayName("the classify globs are the descriptor file names compiled in ModuleDiscovery")
    void classifyGlobsAreTheDescriptorFileNames() {
        var expected = new LinkedHashMap<String, List<String>>();
        expected.put("maven", List.of("pom.xml"));
        expected.put("gradle", List.of("settings.gradle", "settings.gradle.kts"));
        expected.put("npm", List.of("package.json"));
        expected.put("pyproject", List.of("pyproject.toml"));

        assertAll(
                () -> assertEquals(expected.get("maven"), globs("maven"), "Maven declares pom.xml"),
                () -> assertEquals(expected.get("gradle"), globs("gradle"),
                        "Gradle declares its settings descriptors"),
                () -> assertEquals(expected.get("npm"), globs("npm"), "npm declares package.json"),
                () -> assertEquals(expected.get("pyproject"), globs("pyproject"),
                        "pyproject declares pyproject.toml"),
                () -> RECORDS.records().forEach(buildSystem -> buildSystem.classifyGlobs()
                        .forEach(glob -> assertEquals(BuildMapRole.CONFIG, glob.role(),
                                "A descriptor route has the config role"))));
    }

    private static List<String> globs(String id) {
        return RECORDS.require(id).classifyGlobs().stream().map(BuildSystemRecord.ClassifyGlob::glob).toList();
    }

    @Test
    @DisplayName("each record names the parser the build system uses today")
    void parserIdsEqualTheCompiledParsers() {
        var coverage = new LinkedHashMap<String, String>();
        coverage.put("maven", "jacoco");
        coverage.put("gradle", "jacoco");
        coverage.put("npm", "istanbul");
        coverage.put("pyproject", "cobertura");

        assertAll(
                () -> RECORDS.records().forEach(buildSystem -> assertEquals(buildSystem.buildSystemId(),
                        buildSystem.discovery(), "The discovery parser is the build system's own")),
                () -> RECORDS.records().forEach(buildSystem -> assertEquals(buildSystem.buildSystemId(),
                        buildSystem.logParser(), "The build log parser is the build system's own")),
                () -> RECORDS.records().forEach(buildSystem -> assertEquals(
                        coverage.get(buildSystem.buildSystemId()), buildSystem.coverageParser(),
                        "The coverage parser is the build system's")),
                () -> assertEquals(Set.of("maven", "gradle", "npm", "pyproject"),
                        Set.copyOf(DiscoveryParsers.compiled().ids()), "The discovery registry ids are the four"),
                () -> assertEquals(Set.of("jacoco", "cobertura", "lcov", "istanbul"),
                        Set.copyOf(CoverageParsers.compiled().ids()), "The coverage registry ids are the formats"),
                () -> assertEquals(Arrays.stream(CoverageFormat.values()).map(CoverageFormat::id).toList(),
                        List.copyOf(CoverageParsers.compiled().ids()), "The coverage ids follow the formats"));
    }

    @Test
    @DisplayName("the Gradle integration-tests default is the standard check task")
    void gradleIntegrationTestsDefaultIsCheck() {
        var template = RECORDS.require("gradle").canonicalTemplates().get("integration-tests");

        assertAll(
                () -> assertNotNull(template, "Gradle declares an integration-tests template"),
                () -> assertEquals(List.of("check"), arguments(template),
                        "The Gradle integration-tests default runs check"));
    }

    @Test
    @DisplayName("an unknown build-system id is absent and never a default record")
    void unknownBuildSystemIsAbsent() {
        assertAll(
                () -> assertFalse(RECORDS.find("ant").isPresent(), "An unknown build system is absent"),
                () -> assertFalse(RECORDS.ids().contains("ant"), "The ids do not list an unknown build system"));
    }

    @Test
    @DisplayName("each parser registry refuses an unknown id naming it")
    void eachParserRegistryRefusesAnUnknownIdNamingIt() {
        var discoveryParsers = DiscoveryParsers.compiled();
        var coverageParsers = CoverageParsers.compiled();
        var discovery = assertThrows(IllegalArgumentException.class,
                () -> discoveryParsers.require("ant"),
                "The discovery registry refuses an unknown id");
        var coverage = assertThrows(IllegalArgumentException.class,
                () -> coverageParsers.require("clover"),
                "The coverage registry refuses an unknown id");

        assertAll(
                () -> assertTrue(discovery.getMessage().contains("ant"),
                        "The discovery refusal names the unknown id"),
                () -> assertTrue(coverage.getMessage().contains("clover"),
                        "The coverage refusal names the unknown id"));
    }
}
