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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.store.ProjectEnrolment;

/**
 * The compiled default templates of the Maven and Gradle discovery jobs and their resolution against the enrolment
 * (Domain Extensions § Server-Owned Module Discovery). The argument vectors of the specification table are the
 * contract, so the expectations are written literally.
 */
@EnableGeneratorController
@DisplayName("Discovery templates")
class DiscoveryTemplatesTest {

    private static final ProjectEnrolment.BuildSystem MAVEN = ProjectEnrolment.BuildSystem.MAVEN;
    private static final ProjectEnrolment.BuildSystem GRADLE = ProjectEnrolment.BuildSystem.GRADLE;
    private static final ProjectEnrolment.BuildSystem NPM = ProjectEnrolment.BuildSystem.NPM;

    private static List<String> arguments(ProjectEnrolment.Argv argv) {
        var arguments = new ArrayList<String>();
        for (var element : argv.elements()) {
            switch (element) {
                case ProjectEnrolment.Argv.Literal(var value) -> arguments.add(value);
                case ProjectEnrolment.Argv.ModuleGroup(var group) -> arguments.add(String.join(" ", group));
                case ProjectEnrolment.Argv.ChangeGroup(var group) -> arguments.add(String.join(" ", group));
            }
        }
        return arguments;
    }

    private static ProjectEnrolment.Build enrolled(ProjectEnrolment.BuildSystem buildSystem,
            ProjectEnrolment.Argv argv) {
        return new ProjectEnrolment.Build(Map.of(), Map.of(buildSystem,
                new TreeMap<>(Map.of(DiscoveryTemplates.TEMPLATE, argv))));
    }

    @Nested
    @DisplayName("the compiled defaults")
    class CompiledDefaults {

        @Test
        @DisplayName("answers the Maven and Gradle templates of the specification table")
        void answersTheTemplatesOfTheSpecificationTable() {
            var maven = DiscoveryTemplates.compiledDefault(MAVEN).orElseThrow();
            var gradle = DiscoveryTemplates.compiledDefault(GRADLE).orElseThrow();

            assertAll(
                    () -> assertEquals(List.of("help:all-profiles", "dependency:tree", "-DoutputType=text"),
                            arguments(maven), "Maven profiles and the dependency tree text"),
                    () -> assertEquals(List.of("properties", "dependencies", "tasks", "--console=plain"),
                            arguments(gradle), "Gradle properties, dependencies and tasks"));
        }

        @Test
        @DisplayName("answers no template for a build system without a discovery job")
        void answersNoTemplateForNpmAndPyproject() {
            assertAll(
                    () -> assertFalse(DiscoveryTemplates.compiledDefault(NPM).isPresent(),
                            "npm has no discovery job"),
                    () -> assertFalse(DiscoveryTemplates.compiledDefault(ProjectEnrolment.BuildSystem.PYPROJECT)
                            .isPresent(), "pyproject has no discovery job"));
        }

        @Test
        @DisplayName("answers no template for a disabled record")
        void answersNoTemplateForDisabledRecord() {
            var disabled = SchemaResource.text("buildsystem/build-system.json")
                    .replace("\"enabled\": true", "\"enabled\": false");
            var catalogue = "{\"format_version\":1,\"records\":[" + disabled + "],\"retired\":[]}";
            var records = BuildSystemRecords.parse(catalogue.getBytes(StandardCharsets.UTF_8),
                    "build-systems.json", BuildSystemRecords.compiledRegistries());

            assertFalse(DiscoveryTemplates.compiledDefault(records, MAVEN).isPresent(),
                    "A disabled record supplies no discovery template");
        }
    }

    @Nested
    @DisplayName("the resolution against the enrolment")
    class Resolution {

        @Test
        @DisplayName("an absent override answers the compiled default")
        void anAbsentOverrideAnswersTheCompiledDefault() {
            var resolved = DiscoveryTemplates.resolve(ProjectEnrolment.Build.defaults(), MAVEN).orElseThrow();

            assertEquals(arguments(DiscoveryTemplates.compiledDefault(MAVEN).orElseThrow()), arguments(resolved),
                    "An absent override keeps the compiled default");
        }

        @Test
        @DisplayName("an enrolled template answers the enrolled vector")
        void anEnrolledTemplateAnswersTheEnrolledVector() {
            var enrolled = ProjectEnrolment.Argv.of("org.example:modules", "-DoutputType=text");

            var resolved = DiscoveryTemplates.resolve(enrolled(MAVEN, enrolled), MAVEN).orElseThrow();

            assertAll(
                    () -> assertEquals(List.of("org.example:modules", "-DoutputType=text"), arguments(resolved),
                            "The enrolled vector replaces the compiled default"),
                    () -> assertFalse(arguments(resolved).contains("help:all-profiles"),
                            "The enrolled vector does not merge the default"));
        }

        @Test
        @DisplayName("an enrolment may name a template for a build system without a compiled one")
        void anEnrolmentMayNameATemplateWithoutACompiledOne() {
            var resolved = DiscoveryTemplates.resolve(enrolled(NPM, ProjectEnrolment.Argv.of("run", "discover")), NPM);

            assertAll(
                    () -> assertTrue(resolved.isPresent(), "An enrolled npm template is resolved"),
                    () -> assertEquals(List.of("run", "discover"), arguments(resolved.orElseThrow()),
                            "The enrolled npm vector replaces no compiled default"));
        }

        @Test
        @DisplayName("an entry under another name belongs to no job")
        void anEntryUnderAnotherNameBelongsToNoJob() {
            var name = Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
            var payload = Generators.letterStrings(3, 8).next();
            var other = new ProjectEnrolment.Build(Map.of(), Map.of(MAVEN,
                    new TreeMap<>(Map.of(name, ProjectEnrolment.Argv.of(payload)))));

            var resolved = DiscoveryTemplates.resolve(other, MAVEN).orElseThrow();

            assertAll("An entry under another name is no job of the specification",
                    () -> assertEquals(arguments(DiscoveryTemplates.compiledDefault(MAVEN).orElseThrow()),
                            arguments(resolved), "The compiled default stands"),
                    () -> assertFalse(DiscoveryTemplates.resolve(other, NPM).isPresent(),
                            "The other name supplies no npm job either"));
        }
    }
}
