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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.build.CoverageParsers;
import de.planmarshall.core.discovery.DiscoveryParsers;
import de.planmarshall.core.discovery.DiscoveryTemplates;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectEnrolment.Argv;
import de.planmarshall.core.store.ProjectEnrolment.WrapperName;

/**
 * The shipped build-system records keep parity with the compiled catalogues and registries (Domain Extensions §
 * Catalogues as Data, Build Systems): the wrappers of {@code ProjectEnrolment}, the discovery-template resolution of
 * {@code DiscoveryTemplates}, the discovery-parser ids of {@code DiscoveryParsers} and the parser-registry membership
 * of each catalogue record.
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
                case Argv.ChangeGroup(var group) -> arguments.add(String.join(" ", group));
            }
        }
        return arguments;
    }

    @Test
    @DisplayName("the shipped catalogue ids are the compiled discovery parser ids")
    void shippedCatalogueIdsAreTheDiscoveryParserIds() {
        assertEquals(Set.copyOf(DiscoveryParsers.compiled().ids()), RECORDS.ids(),
                "The shipped catalogue ids are the discovery registry ids");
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
    @DisplayName("the discovery templates are the specification table's through DiscoveryTemplates")
    void discoveryTemplatesAreResolvedFromTheRecords() {
        var parsed = DiscoveryParsers.compiled();

        assertAll(
                () -> assertEquals(List.of("help:all-profiles", "dependency:tree", "-DoutputType=text"),
                        arguments(DiscoveryTemplates.compiledDefault(ProjectEnrolment.BuildSystem.MAVEN)
                                .orElseThrow()), "Maven's template is the specification table's"),
                () -> assertEquals(List.of("properties", "dependencies", "tasks", "--console=plain"),
                        arguments(DiscoveryTemplates.compiledDefault(ProjectEnrolment.BuildSystem.GRADLE)
                                .orElseThrow()), "Gradle's template is the specification table's"),
                () -> assertTrue(DiscoveryTemplates.compiledDefault(ProjectEnrolment.BuildSystem.NPM).isEmpty(),
                        "npm ships no discovery template"),
                () -> assertTrue(DiscoveryTemplates.compiledDefault(ProjectEnrolment.BuildSystem.PYPROJECT).isEmpty(),
                        "pyproject ships no discovery template"),
                () -> assertEquals(List.copyOf(RECORDS.ids()), List.copyOf(parsed.ids()),
                        "The discovery registry ids are the record ids"));
    }

    @Test
    @DisplayName("every classify glob is a bare file name with the config role")
    void classifyGlobsAreBareConfigFileNames() {
        assertAll(
                () -> RECORDS.records().forEach(buildSystem -> buildSystem.classifyGlobs().forEach(glob -> {
                    assertFalse(glob.glob().isBlank(), "A classify glob is not blank");
                    assertFalse(glob.glob().contains("/") || glob.glob().contains("\\"),
                            "A classify glob is a bare file name, not a path");
                    assertEquals(BuildMapRole.CONFIG, glob.role(), "A descriptor route has the config role");
                })),
                () -> RECORDS.records().forEach(buildSystem -> assertEquals(
                        buildSystem.discovery(), buildSystem.logParser(),
                        "The shipped records name their own compiled parser")));
    }

    @Test
    @DisplayName("each record's parser ids resolve in the compiled registry")
    void parserIdsResolveInTheCompiledRegistry() {
        var discovery = DiscoveryParsers.compiled();
        var coverage = CoverageParsers.compiled();

        assertAll(
                () -> RECORDS.records().forEach(buildSystem -> {
                    assertTrue(discovery.find(buildSystem.discovery()).isPresent(),
                            "The discovery parser is registered: " + buildSystem.discovery());
                    assertNotNull(buildSystem.logParser(), "The build-log parser id is present");
                    if (buildSystem.coverageParser() != null) {
                        assertTrue(coverage.find(buildSystem.coverageParser()).isPresent(),
                                "The coverage parser is registered: " + buildSystem.coverageParser());
                    }
                }),
                () -> assertEquals(RECORDS.ids(), Set.copyOf(discovery.ids()),
                        "The discovery registry and the catalogue share their ids"));
    }

    // Contract: Job Runtime § Native Mutation Report Parsers names the two compiled parser ids.
    @Test
    @DisplayName("the compiled mutation parser ids are the two specified ids")
    void compiledMutationParserIdsAreTheSpecifiedIds() {
        assertEquals(BuildSystemRecords.COMPILED_MUTATION_PARSERS, Set.of("pit-xml", "mutation-report-json"),
                "The mutation parser registry carries the two ids");
    }

    // Contract: Domain Extensions § Build Systems and Phase Workflows § Mutation Step: only Maven ships a mutation
    // template, and it names the PIT XML parser.
    @Test
    @DisplayName("only Maven ships a mutation template and it names pit-xml")
    void mavenAloneShipsAMutationTemplate() {
        var maven = RECORDS.require("maven");
        var arguments = arguments(maven.canonicalTemplates().get("mutation"));

        assertAll("Only Maven ships a mutation template",
                () -> assertEquals(Set.of("maven"), RECORDS.records().stream()
                                .filter(buildSystem -> buildSystem.canonicalTemplates().containsKey("mutation"))
                                .map(BuildSystemRecord::buildSystemId).collect(Collectors.toSet()),
                        "Maven alone carries the mutation template"),
                () -> assertEquals("pit-xml", maven.mutationParser(), "Maven names the PIT XML parser"),
                () -> assertEquals("test-compile", arguments.getFirst(), "Maven compiles before PIT runs"),
                () -> assertTrue(arguments.contains("org.pitest:pitest-maven:mutationCoverage"),
                        "Maven calls the PIT plugin by coordinates"),
                () -> assertTrue(arguments.contains("-DtargetClasses={changed_classes}"),
                        "Maven renders changed classes into targetClasses"),
                () -> assertTrue(arguments.contains("-DmutationThreshold=0"), "The mutation threshold is zero"),
                () -> assertTrue(arguments.contains("-DcoverageThreshold=0"), "The coverage threshold is zero"),
                () -> assertTrue(arguments.contains("-DtestStrengthThreshold=0"), "The strength threshold is zero"),
                () -> assertTrue(arguments.contains("-DfailWhenNoMutations=false"),
                        "A run without mutants does not fail"),
                () -> assertTrue(arguments.contains("-DwithHistory=false"), "PIT's temporary history is disabled"),
                () -> assertTrue(arguments.contains("-DtimestampedReports=false"),
                        "Reports use the deterministic per-module report path"),
                () -> assertTrue(arguments.contains("-DoutputFormats=XML"), "PIT writes its XML report"),
                () -> assertTrue(arguments.contains(
                                "-DreportsDirectory={job_dir}/pit-reports/${project.groupId}/"
                                        + "${project.artifactId}/${project.version}"),
                        "Each module's report is written below its own job subdirectory"),
                () -> assertTrue(arguments.contains("-Dthreads={workers}"), "Workers follow the job allowance"),
                () -> assertNull(RECORDS.require("gradle").mutationParser(),
                        "Gradle names no mutation parser"),
                () -> assertNull(RECORDS.require("npm").mutationParser(), "npm names no mutation parser"),
                () -> assertNull(RECORDS.require("pyproject").mutationParser(),
                        "pyproject names no mutation parser"));
    }

    @Test
    @DisplayName("the PIT report path distinguishes full Maven coordinates whose parts contain dots")
    void pitReportPathIsUnambiguousForFullCoordinates() {
        var template = RECORDS.require("maven").canonicalTemplates().get("mutation");
        var prefix = "-DreportsDirectory=";
        var directory = arguments(template).stream().filter(argument -> argument.startsWith(prefix)).findFirst()
                .orElseThrow().substring(prefix.length());
        var first = directory.replace("${project.groupId}", "com.example")
                .replace("${project.artifactId}", "lib").replace("${project.version}", "1");
        var second = directory.replace("${project.groupId}", "com")
                .replace("${project.artifactId}", "example.lib").replace("${project.version}", "1");

        assertAll(
                () -> assertTrue(directory.contains("/${project.groupId}/${project.artifactId}/${project.version}"),
                        "The three coordinate parts are separated by path separators"),
                () -> assertFalse(first.equals(second),
                        "Coordinates with different groupId boundaries have different report paths"));
    }

    @Test
    @DisplayName("the Gradle record declares no integration-tests default that could skip the suite")
    void gradleDeclaresNoIntegrationTestsDefault() {
        assertFalse(RECORDS.require("gradle").canonicalTemplates().containsKey("integration-tests"),
                "Gradle omits the integration-tests default");
    }

    // Contract: Domain Extensions § Commands a Project Names Itself names these two literals and no template name.
    @Test
    @DisplayName("no shipped template of npm or pyproject calls a project command name")
    void noShippedTemplateCallsAProjectCommandName() {
        var npm = RECORDS.require("npm").canonicalTemplates();
        var pyproject = RECORDS.require("pyproject").canonicalTemplates();

        assertAll(
                () -> assertEquals(Set.of("prepare", "install"), npm.keySet(),
                        "npm keeps only prepare and install templates"),
                () -> assertEquals(Argv.of("ci"), npm.get("prepare"), "npm prepare stays the literal ci"),
                () -> assertEquals(Argv.of("install"), npm.get("install"),
                        "npm install is the literal install command"),
                () -> assertEquals(Set.of(), pyproject.keySet(),
                        "pyproject ships no default template that guesses a name"));
    }

    @Test
    @DisplayName("a disabled record is switched off in the catalogue")
    void disabledRecordIsSwitchedOff() {
        var disabled = SchemaResource.text("buildsystem/build-system.json")
                .replace("\"enabled\": true", "\"enabled\": false");
        var catalogue = "{\"format_version\":1,\"records\":[" + disabled + "],\"retired\":[]}";
        var records = BuildSystemRecords.parse(catalogue.getBytes(UTF_8), "build-systems.json",
                BuildSystemRecords.compiledRegistries());

        assertAll(
                () -> assertTrue(records.find("maven").isEmpty(), "A disabled record is not found by id"),
                () -> assertTrue(records.ids().isEmpty(), "A disabled record is not listed in the ids"));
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
