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
 * The parse of the Gradle discovery job output (Domain Extensions § Server-Owned Module Discovery). The fixture is the
 * two-project output named in {@code discovery-jobs/PROVENANCE.txt}; its project paths and source sets are the
 * contract.
 */
@DisplayName("Gradle discovery output parser")
class GradleDiscoveryOutputParserTest {

    private static final String FIXTURE = "/discovery-jobs/gradle-build-output.txt";

    private static String fixture() {
        try (InputStream stream = GradleDiscoveryOutputParserTest.class.getResourceAsStream(FIXTURE)) {
            if (stream == null) {
                throw new IllegalStateException("the fixture is absent: " + FIXTURE);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("the fixture cannot be read: " + FIXTURE, e);
        }
    }

    private static DiscoveryJobOutput project(Map<String, DiscoveryJobOutput> outputs, String path) {
        var output = outputs.get(path);
        if (output == null) {
            throw new AssertionError("The output holds no project " + path + " but " + outputs.keySet());
        }
        return output;
    }

    @Nested
    @DisplayName("the projects of the build")
    class Projects {

        @Test
        @DisplayName("yields one output per project, keyed by its Gradle path")
        void yieldsOneOutputPerProject() {
            var outputs = GradleDiscoveryOutputParser.parse(fixture());

            assertEquals(List.of(":", ":app", ":lib"), List.copyOf(outputs.keySet()),
                    "The root project and its two subprojects are the keys");
        }

        @Test
        @DisplayName("reads the inter-project dependencies as project paths")
        void readsTheInterProjectDependencies() {
            var outputs = GradleDiscoveryOutputParser.parse(fixture());

            assertAll(
                    () -> assertEquals(List.of(":lib"), project(outputs, ":app").moduleDependencies(),
                            ":app depends on :lib in two configurations"),
                    () -> assertTrue(project(outputs, ":lib").moduleDependencies().isEmpty(),
                            ":lib depends on no project of the build"));
        }

        @Test
        @DisplayName("reads the source sets the properties report states")
        void readsTheSourceSets() {
            var outputs = GradleDiscoveryOutputParser.parse(fixture());

            assertAll(
                    () -> assertEquals(List.of("main", "test", "integrationTest"),
                            project(outputs, ":app").sourceSets(),
                            "The app project names three source sets"),
                    () -> assertEquals(List.of("main", "test"), project(outputs, ":lib").sourceSets(),
                            "The lib project names two source sets"));
        }

        @Test
        @DisplayName("reads the applied plugins from the property class names")
        void readsTheAppliedPlugins() {
            var outputs = GradleDiscoveryOutputParser.parse(fixture());

            assertAll(
                    () -> assertEquals(List.of("help-tasks", "java", "application"),
                            project(outputs, ":").plugins(), "The root project applies three plugins"),
                    () -> assertEquals(List.of("help-tasks", "java-library"),
                            project(outputs, ":lib").plugins(), "The lib project applies the java-library plugin"));
        }
    }

    @Nested
    @DisplayName("the dependencies")
    class Dependencies {

        @Test
        @DisplayName("scopes every external dependency by its configuration")
        void scopesEveryExternalDependency() {
            var output = project(GradleDiscoveryOutputParser.parse(fixture()), ":lib");

            assertAll(
                    () -> assertEquals(List.of(new ExternalDependency("org.example:core:1.0.0", "compileClasspath")),
                            output.externalDependencies(), "The compile classpath names one external dependency"),
                    () -> assertTrue(output.diagnostics().isEmpty(), "The fixture has no unreadable section"));
        }

        @Test
        @DisplayName("reads a direct dependency, not the transitive tree")
        void readsOnlyDirectDependencies() {
            var output = project(GradleDiscoveryOutputParser.parse(fixture()), ":app");

            assertAll(
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("org.example:shared:1.2.3", "compileClasspath")),
                            "The direct shared dependency is read"),
                    () -> assertFalse(output.externalDependencies().stream()
                                    .anyMatch(dependency -> dependency.coordinate().startsWith("org.example:core")),
                            "The transitive core dependency is no direct edge"));
        }
    }

    @Nested
    @DisplayName("an unreadable output")
    class UnreadableOutput {

        @Test
        @DisplayName("reports a truncated report as a diagnostic, not as an empty list")
        void reportsATruncatedReport() {
            var lines = fixture().lines().toList();
            var header = lines.indexOf("compileClasspath - Compile classpath for source set 'main'.");
            var lastProject = lines.lastIndexOf("api - API dependencies for the 'main' feature. (n)");
            assertTrue(header > 0 && lastProject > header, "The fixture carries both configuration headers");
            var truncated = String.join("\n", lines.subList(0, lastProject + 1));

            var output = project(GradleDiscoveryOutputParser.parse(truncated), ":lib");

            assertAll(
                    () -> assertTrue(output.ran(), "The job ran, so the outcome stays ran"),
                    () -> assertTrue(output.externalDependencies().isEmpty(), "The truncated report states no edge"),
                    () -> assertTrue(output.diagnostics().stream()
                                    .anyMatch(diagnostic -> diagnostic.contains("ends without the build's closing line")),
                            "The missing closing line is the diagnostic"));
        }

        @Test
        @DisplayName("reports a dependency line outside a configuration as a diagnostic")
        void reportsADependencyLineWithoutAConfiguration() {
            var lines = List.of(
                    "> Task :app:dependencies",
                    "",
                    "------------------------------------------------------------",
                    "Project ':app'",
                    "------------------------------------------------------------",
                    "",
                    "+--- org.example:shared:1.2.3",
                    "",
                    "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), ":app");

            assertAll(
                    () -> assertTrue(output.externalDependencies().isEmpty(), "The line is no dependency without a "
                                    + "configuration"),
                    () -> assertTrue(output.diagnostics().contains(
                                    "a dependency line names no configuration: +--- org.example:shared:1.2.3"),
                            "The missing configuration is the diagnostic"));
        }

        @Test
        @DisplayName("yields no project for an output that names none")
        void yieldsNoProjectForAnEmptyOutput() {
            assertTrue(GradleDiscoveryOutputParser.parse("").isEmpty(), "An empty output names no project");
        }
    }
}
