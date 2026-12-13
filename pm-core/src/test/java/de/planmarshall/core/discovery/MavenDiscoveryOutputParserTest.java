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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.domain.DiscoveryJobOutput;
import de.planmarshall.core.domain.DiscoveryJobOutput.ExternalDependency;

/**
 * The parse of the Maven discovery job output (Domain Extensions § Server-Owned Module Discovery). The fixture is the
 * recorded output named in {@code discovery-jobs/PROVENANCE.txt}; its module ids and coordinates are the contract.
 */
@DisplayName("Maven discovery output parser")
class MavenDiscoveryOutputParserTest {

    private static final String FIXTURE = "/discovery-jobs/maven-reactor-output.txt";

    private static String fixture() {
        try (InputStream stream = MavenDiscoveryOutputParserTest.class.getResourceAsStream(FIXTURE)) {
            if (stream == null) {
                throw new IllegalStateException("the fixture is absent: " + FIXTURE);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("the fixture cannot be read: " + FIXTURE, e);
        }
    }

    private static DiscoveryJobOutput module(Map<String, DiscoveryJobOutput> outputs, String module) {
        var output = outputs.get(module);
        if (output == null) {
            throw new AssertionError("The output holds no module " + module + " but " + outputs.keySet());
        }
        return output;
    }

    @Nested
    @DisplayName("the reactor modules")
    class ReactorModules {

        @Test
        @DisplayName("yields one output per module the output names")
        void yieldsOneOutputPerModule() {
            var outputs = MavenDiscoveryOutputParser.parse(fixture());

            assertEquals(List.of("pm-core", "pm-workflow", "pm-runtime"), List.copyOf(outputs.keySet()),
                    "The artifact ids of the reactor are the module keys");
        }

        @Test
        @DisplayName("reads the inter-module dependencies as module coordinates")
        void readsTheInterModuleDependencies() {
            var outputs = MavenDiscoveryOutputParser.parse(fixture());

            assertAll(
                    () -> assertEquals(List.of("de.planmarshall:pm-core"),
                            module(outputs, "pm-workflow").moduleDependencies(),
                            "pm-workflow depends on pm-core, once per coordinate"),
                    () -> assertEquals(List.of("de.planmarshall:pm-core"),
                            module(outputs, "pm-runtime").moduleDependencies(),
                            "pm-runtime depends on pm-core, once per coordinate"),
                    () -> assertTrue(module(outputs, "pm-core").moduleDependencies().isEmpty(),
                            "pm-core declares no module dependency"));
        }

        @Test
        @DisplayName("reads the external dependencies with their scope")
        void readsTheExternalDependencies() {
            var output = module(MavenDiscoveryOutputParser.parse(fixture()), "pm-workflow");

            assertAll(
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("org.projectlombok:lombok:1.18.48", "provided")),
                            "The provided Lombok dependency keeps its scope"),
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("org.easymock:easymock:5.7.0", "test")),
                            "The test dependency keeps its scope"),
                    () -> assertFalse(output.diagnostics().contains("an unreadable dependency line"),
                            "No dependency line of the fixture is unreadable"));
        }

        @Test
        @DisplayName("records a direct dependency, not the transitive tree")
        void recordsOnlyDirectDependencies() {
            var output = module(MavenDiscoveryOutputParser.parse(fixture()), "pm-runtime");

            assertAll(
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("de.cuioss:cui-http:3.2", "compile")),
                            "The direct cui-http dependency is read"),
                    () -> assertFalse(output.externalDependencies().stream()
                                    .anyMatch(dependency -> dependency.coordinate().startsWith("org.yaml:snakeyaml")),
                            "The transitive snakeyaml dependency is no direct edge"));
        }
    }

    @Nested
    @DisplayName("the profiles")
    class Profiles {

        @Test
        @DisplayName("separates the active profiles from the optional ones")
        void separatesActiveFromOptional() {
            var output = module(MavenDiscoveryOutputParser.parse(fixture()), "pm-core");

            assertAll(
                    () -> assertEquals(List.of("plan-marshall"), output.activeProfiles(),
                            "The settings profile is the active one"),
                    () -> assertTrue(output.optionalProfiles().contains("coverage"),
                            "coverage is an optional profile of pm-core"),
                    () -> assertTrue(output.optionalProfiles().contains("integration-tests"),
                            "integration-tests is an optional profile of pm-core"),
                    () -> assertFalse(output.optionalProfiles().contains("plan-marshall"),
                            "An active profile is no optional one"));
        }

        @Test
        @DisplayName("attributes every profile heading to its own module")
        void attributesEveryProfileHeadingToItsModule() {
            var outputs = MavenDiscoveryOutputParser.parse(fixture());

            assertAll(
                    () -> assertEquals(List.of("plan-marshall"), module(outputs, "pm-runtime").activeProfiles(),
                            "pm-runtime reads its own active profile"),
                    () -> assertTrue(module(outputs, "pm-runtime").optionalProfiles().contains("sonar"),
                            "pm-runtime reads its own optional profile"),
                    () -> assertFalse(module(outputs, "pm-workflow").optionalProfiles().contains("integration-tests"),
                            "A profile of another module is not attributed"));
        }
    }

    @Nested
    @DisplayName("an unreadable output")
    class UnreadableOutput {

        @Test
        @DisplayName("reports a truncated dependency tree as a diagnostic")
        void reportsATruncatedTree() {
            var lines = fixture().lines().toList();
            var banner = lines.indexOf("[INFO] --- dependency:3.11.0:tree (default-cli) @ pm-runtime ---");
            assertTrue(banner > 0, "The fixture carries the pm-runtime tree banner");
            var truncated = String.join("\n", lines.subList(0, banner + 1));

            var output = module(MavenDiscoveryOutputParser.parse(truncated), "pm-runtime");

            assertAll(
                    () -> assertTrue(output.ran(), "The job ran, so the outcome stays ran"),
                    () -> assertTrue(output.moduleDependencies().isEmpty(), "A truncated tree states no edge"),
                    () -> assertTrue(output.externalDependencies().isEmpty(), "A truncated tree states no dependency"),
                    () -> assertTrue(output.diagnostics().stream()
                                    .anyMatch(diagnostic -> diagnostic.contains("no readable module coordinate")),
                            "The missing coordinate is the diagnostic"));
        }

        @Test
        @DisplayName("reports a dependency line it cannot read as a diagnostic")
        void reportsAnUnreadableDependencyLine() {
            var lines = List.of(
                    "[INFO] --- dependency:3.11.0:tree (default-cli) @ app ---",
                    "[INFO] de.example:app:jar:1.0",
                    "[INFO] +- not-a-coordinate");

            var output = module(MavenDiscoveryOutputParser.parse(String.join("\n", lines)), "app");

            assertAll(
                    () -> assertTrue(output.externalDependencies().isEmpty(), "The unreadable line is no dependency"),
                    () -> assertTrue(output.diagnostics().contains("an unreadable dependency coordinate: +- "
                                    + "not-a-coordinate"),
                            "The unreadable coordinate is the diagnostic"));
        }

        @Test
        @DisplayName("yields no module for an output that names none")
        void yieldsNoModuleForAnEmptyOutput() {
            assertTrue(MavenDiscoveryOutputParser.parse("").isEmpty(), "An empty output names no module");
        }
    }
}
