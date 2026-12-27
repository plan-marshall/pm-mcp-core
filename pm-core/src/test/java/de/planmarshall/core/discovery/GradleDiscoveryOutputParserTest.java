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
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.domain.DiscoveryJobOutput;
import de.planmarshall.core.domain.DiscoveryJobOutput.ExternalDependency;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The parse of the Gradle discovery job output (Domain Extensions § Server-Owned Module Discovery). The fixture is the
 * recorded output of the two-project fixture named in {@code discovery-jobs/PROVENANCE.txt}; its project paths, source
 * sets and coordinates are the contract. The lines of a log written here are the contract as well: the wording Gradle
 * prints, the names of the configurations, plugins and source sets, and the project names that probe the parse of a
 * heading. The project and the coordinate such a log names without meaning are drawn.
 */
@EnableGeneratorController
@DisplayName("Gradle discovery output parser")
class GradleDiscoveryOutputParserTest {

    private static final String FIXTURE = "/discovery-jobs/gradle-build-output.txt";

    private static final String DESCRIBED_ROOT_FIXTURE = "/discovery-jobs/gradle-described-root-output.txt";

    private String projectPath;

    private String coordinate;

    @BeforeEach
    void drawTheProjectAndTheCoordinate() {
        projectPath = ":" + CoreGenerators.lowerCaseWords(3, 8).next();
        coordinate = coordinate();
    }

    private static String coordinate() {
        return "org.%s:%s:%d.%d.%d".formatted(CoreGenerators.lowerCaseWords(3, 8).next(),
                CoreGenerators.lowerCaseWords(3, 8).next(), Generators.integers(0, 9).next(),
                Generators.integers(0, 9).next(), Generators.integers(0, 9).next());
    }

    private String task(String name) {
        return "> Task " + projectPath + ":" + name;
    }

    private String projectHeading() {
        return "Project '" + projectPath + "'";
    }

    private static String fixture() {
        return fixture(FIXTURE);
    }

    private static String fixture(String path) {
        try (InputStream stream = GradleDiscoveryOutputParserTest.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("the fixture is absent: " + path);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("the fixture cannot be read: " + path, e);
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
                            ":app depends on :lib in five configurations"),
                    () -> assertFalse(project(outputs, ":app").moduleDependencies().contains("lib"),
                            "The bare project reference is normalized once"),
                    () -> assertTrue(project(outputs, ":lib").moduleDependencies().isEmpty(),
                            ":lib depends on no project of the build"));
        }

        @Test
        @DisplayName("reads a described root heading and keeps its dependencies on the root project")
        void readsADescribedRootHeading() {
            var outputs = GradleDiscoveryOutputParser.parse(fixture(DESCRIBED_ROOT_FIXTURE));

            assertAll("The described root heading",
                    () -> assertEquals(List.of(":lib"), project(outputs, ":").moduleDependencies(),
                            "The root report owns its dependency"),
                    () -> assertEquals(List.of(":lib"), project(outputs, ":app").moduleDependencies(),
                            "The app report keeps its own dependency"),
                    () -> assertTrue(project(outputs, ":lib").moduleDependencies().isEmpty(),
                            "The lib report gains no root dependency"));
        }

        @Test
        @DisplayName("keeps an apostrophe inside a described or undescribed Gradle project name")
        void keepsAnApostropheInsideAProjectName() {
            var apostrophe = List.of(
                    "> Task :properties",
                    "",
                    "------------------------------------------------------------",
                    "Root project 'team's-root' - team's build",
                    "------------------------------------------------------------",
                    "",
                    "BUILD SUCCESSFUL in 1s");
            var undescribed = List.of(
                    "> Task :properties",
                    "",
                    "------------------------------------------------------------",
                    "Root project 'team's-root'",
                    "------------------------------------------------------------",
                    "",
                    "BUILD SUCCESSFUL in 1s");

            assertAll("A Gradle project name that carries an apostrophe",
                    () -> assertTrue(GradleDiscoveryOutputParser.parse(String.join("\n", apostrophe)).containsKey(":"),
                            "The described apostrophe heading is the root project"),
                    () -> assertTrue(GradleDiscoveryOutputParser.parse(String.join("\n", undescribed)).containsKey(":"),
                            "The undescribed apostrophe heading is the root project"));
        }

        @Test
        @DisplayName("keeps an apostrophe and a spaced dash inside a subproject heading")
        void keepsAnApostropheAndASpacedDashInsideASubprojectName() {
            var lines = List.of(
                    "> Task :team' - service:dependencies",
                    "",
                    "------------------------------------------------------------",
                    "Project ':team' - service'",
                    "------------------------------------------------------------",
                    "",
                    "No dependencies",
                    "",
                    "BUILD SUCCESSFUL in 1s");

            var outputs = GradleDiscoveryOutputParser.parse(String.join("\n", lines));

            assertAll("A subproject name with an apostrophe and a spaced dash",
                    () -> assertTrue(outputs.containsKey(":team' - service"),
                            "The subproject heading keeps its full path"),
                    () -> assertFalse(outputs.containsKey(":team"),
                            "The prefix is not a separate project"));
        }

        @Test
        @DisplayName("reads the source sets the configuration descriptions name")
        void readsTheSourceSets() {
            var outputs = GradleDiscoveryOutputParser.parse(fixture());

            assertAll(
                    () -> assertEquals(List.of("main", "test"), project(outputs, ":app").sourceSets(),
                            "The app project names two source sets"),
                    () -> assertEquals(List.of("main"), project(outputs, ":lib").sourceSets(),
                            "The lib project names one source set"),
                    () -> assertTrue(project(outputs, ":").sourceSets().isEmpty(),
                            "The root project names no source set"));
        }

        @Test
        @DisplayName("names no plugin id for the rendering the report states")
        void namesNoPluginIdForACollectionRendering() {
            var outputs = GradleDiscoveryOutputParser.parse(fixture());

            assertAll(
                    () -> assertTrue(project(outputs, ":app").plugins().isEmpty(),
                            "A plugin collection rendering names no id"),
                    () -> assertTrue(project(outputs, ":").plugins().isEmpty(),
                            "The root project names no plugin id"));
        }

        @Test
        @DisplayName("reads a plugin and a source-set list of another rendering")
        void readsAPluginAndSourceSetList() {
            var lines = List.of(
                    task("properties"),
                    "",
                    "------------------------------------------------------------",
                    projectHeading(),
                    "------------------------------------------------------------",
                    "",
                    "plugins: [org.gradle.api.plugins.JavaPlugin@1a2b, org.gradle.api.plugins.java.JavaLibraryPlugin@3c4d]",
                    "sourceSets: [source set main, source set test, source set integrationTest]",
                    "",
                    task("dependencies"),
                    "",
                    "No configurations",
                    "",
                    "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), projectPath);

            assertAll(
                    () -> assertEquals(List.of("java", "java-library"), output.plugins(),
                            "A bracketed plugin list names the plugin ids"),
                    () -> assertEquals(List.of("main", "test", "integrationTest"), output.sourceSets(),
                            "A bracketed source-set list names the source sets"));
        }

        @Test
        @DisplayName("keeps the namespace of an explicit plugin id")
        void keepsTheNamespaceOfAnExplicitPluginId() {
            var lines = List.of(
                    task("properties"),
                    "",
                    "------------------------------------------------------------",
                    projectHeading(),
                    "------------------------------------------------------------",
                    "",
                    "plugins: [com.diffplug.spotless, com.example.myPlugin, org.gradle.api.plugins.JavaPlugin@1a2b]",
                    "",
                    task("dependencies"),
                    "",
                    "No configurations",
                    "",
                    "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), projectPath);

            assertEquals(List.of("com.diffplug.spotless", "com.example.myPlugin", "java"), output.plugins(),
                    "An explicit id keeps its namespace and its spelling");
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
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("com.google.guava:guava:33.4.8-jre", "compileClasspath")),
                            "The compile classpath names the guava dependency"),
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("com.google.guava:guava:33.4.8-jre", "api")),
                            "The api configuration names it too"),
                    () -> assertTrue(output.diagnostics().isEmpty(), "The fixture has no unreadable section"));
        }

        @Test
        @DisplayName("reads a direct dependency, not the transitive tree")
        void readsOnlyDirectDependencies() {
            var output = project(GradleDiscoveryOutputParser.parse(fixture()), ":app");

            assertAll(
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("org.slf4j:slf4j-api:2.0.18", "compileClasspath")),
                            "The direct slf4j dependency is read"),
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("org.junit.jupiter:junit-jupiter:5.11.4", "testCompileClasspath")),
                            "The direct test dependency is read"),
                    () -> assertFalse(output.externalDependencies().stream()
                                    .anyMatch(dependency -> dependency.coordinate().startsWith("com.google.guava")),
                            "The transitive guava dependency is no direct edge"));
        }
    }

    @Nested
    @DisplayName("an unreadable output")
    class UnreadableOutput {

        @Test
        @DisplayName("reports a truncated report as a diagnostic, not as an empty list")
        void reportsATruncatedReport() {
            var lines = fixture().lines().toList();
            var api = lines.lastIndexOf("api - API dependencies for the 'main' feature. (n)");
            assertTrue(api > 0, "The fixture carries the api configuration of :lib");
            var truncated = String.join("\n", lines.subList(0, api + 1));

            var output = project(GradleDiscoveryOutputParser.parse(truncated), ":lib");

            assertAll(
                    () -> assertTrue(output.ran(), "The job ran, so the outcome stays ran"),
                    () -> assertTrue(output.externalDependencies().isEmpty(), "The truncated report states no edge"),
                    () -> assertTrue(output.diagnostics().stream()
                                    .anyMatch(diagnostic -> diagnostic.contains("ends without the build's closing line")),
                            "The missing closing line is the diagnostic"));
        }

        @Test
        @DisplayName("records no constraint as a dependency")
        void recordsNoConstraintAsADependency() {
            var lines = List.of(
                    task("dependencies"),
                    "",
                    "------------------------------------------------------------",
                    projectHeading(),
                    "------------------------------------------------------------",
                    "",
                    "compileClasspath - Compile classpath for source set 'main'.",
                    "+--- " + coordinate,
                    "\\--- " + coordinate() + " (c)",
                    "",
                    "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), projectPath);

            assertEquals(List.of(new ExternalDependency(coordinate, "compileClasspath")),
                    output.externalDependencies(), "The constraint of the tree is no dependency");
        }

        @Test
        @DisplayName("reports a project the output states no dependency report of")
        void reportsAProjectWithoutADependencyReport() {
            var lines = List.of(
                    task("properties"),
                    "",
                    "------------------------------------------------------------",
                    projectHeading(),
                    "------------------------------------------------------------",
                    "",
                    "sourceSets: SourceSet container",
                    "",
                    "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), projectPath);

            assertAll(
                    () -> assertTrue(output.externalDependencies().isEmpty(), "The report states no dependency"),
                    () -> assertTrue(output.diagnostics().contains(
                                    "the output states no dependency report of " + projectPath),
                            "The missing report is the diagnostic"));
        }

        @Test
        @DisplayName("records no project constraint as a dependency either")
        void recordsNoProjectConstraintAsADependency() {
            var lines = List.of(
                    task("dependencies"),
                    "",
                    "------------------------------------------------------------",
                    projectHeading(),
                    "------------------------------------------------------------",
                    "",
                    "api - API dependencies for the 'main' feature. (n)",
                    "+--- project :" + CoreGenerators.lowerCaseWords(3, 8).next() + " (c)",
                    "",
                    "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), projectPath);

            assertTrue(output.moduleDependencies().isEmpty(), "A project constraint is no module dependency");
        }

        @Test
        @DisplayName("recognizes an explicit empty report as read")
        void recognizesAnExplicitEmptyReport() {
            var lines = List.of(
                    "> Task :dependencies",
                    "",
                    "------------------------------------------------------------",
                    "Root project '" + CoreGenerators.lowerCaseWords(3, 8).next() + "'",
                    "------------------------------------------------------------",
                    "",
                    "No configurations",
                    "",
                    "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), ":");

            assertAll(
                    () -> assertTrue(output.diagnostics().isEmpty(), "The empty report leaves no diagnostic"),
                    () -> assertTrue(output.moduleDependencies().isEmpty(), "The empty report states no edge"));
        }

        @Test
        @DisplayName("reports a dependency line outside a configuration as a diagnostic")
        void reportsADependencyLineWithoutAConfiguration() {
            var lines = List.of(
                    task("dependencies"),
                    "",
                    "------------------------------------------------------------",
                    projectHeading(),
                    "------------------------------------------------------------",
                    "",
                    "+--- " + coordinate,
                    "",
                    "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), projectPath);

            assertAll(
                    () -> assertTrue(output.externalDependencies().isEmpty(), "The line is no dependency without a "
                            + "configuration"),
                    () -> assertTrue(output.diagnostics().contains(
                                    "a dependency line names no configuration: +--- " + coordinate),
                            "The missing configuration is the diagnostic"));
        }

        @Test
        @DisplayName("yields no project for an output that names none")
        void yieldsNoProjectForAnEmptyOutput() {
            assertTrue(GradleDiscoveryOutputParser.parse("").isEmpty(), "An empty output names no project");
        }
    }

    @Nested
    @DisplayName("a dependency report that was not read")
    class UnreadReport {

        private static final String RULE = "------------------------------------------------------------";

        private static final String PROJECT_SLOT = "%1$s";

        private static final String COORDINATE_SLOT = "%2$s";

        private static List<String> report(String project, String... body) {
            var lines = new ArrayList<>(List.of("> Task " + project + ":dependencies", "", RULE,
                    "Project '" + project + "'", RULE, "",
                    "implementation - Implementation dependencies for the 'main' feature. (n)"));
            lines.addAll(List.of(body));
            return lines;
        }

        // Contract: the lines of a Gradle log, a line per element. The two slots take the project path and the
        // coordinate, which the test draws.
        static Stream<Arguments> unreadReports() {
            return Stream.of(
                    Arguments.of("a missing report", List.of("> Task " + PROJECT_SLOT + ":properties", "", RULE,
                            "Project '" + PROJECT_SLOT + "'", RULE, "", "BUILD SUCCESSFUL in 1s")),
                    Arguments.of("a report cut off by the end of the output",
                            report(PROJECT_SLOT, "+--- " + COORDINATE_SLOT)),
                    Arguments.of("a direct branch without a coordinate",
                            report(PROJECT_SLOT, "+--- garbled", "", "BUILD SUCCESSFUL in 1s")),
                    Arguments.of("a transitive branch without a coordinate",
                            report(PROJECT_SLOT, "+--- " + COORDINATE_SLOT, "|    \\--- garbled", "",
                                    "BUILD SUCCESSFUL in 1s")),
                    Arguments.of("a branch in no known form",
                            report(PROJECT_SLOT, "+-- " + COORDINATE_SLOT, "", "BUILD SUCCESSFUL in 1s")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("unreadReports")
        @DisplayName("leaves the project unreported, with the reason and no fact")
        void unreadReportLeavesTheProjectUnreported(String name, List<String> lines) {
            var log = String.join("\n", lines).formatted(projectPath, coordinate);

            var output = project(GradleDiscoveryOutputParser.parse(log), projectPath);

            assertAll(name,
                    () -> assertTrue(output.ran(), "the job ran, so the outcome stays ran"),
                    () -> assertFalse(output.reported(), "an unread report reports no project"),
                    () -> assertFalse(output.diagnostics().isEmpty(), "the reason is kept as a diagnostic"),
                    () -> assertTrue(output.externalDependencies().isEmpty(), "no part of the report is stated"));
        }

        // Contract: configuration names Gradle accepts beside plain identifiers; a build can name one in any of these.
        @ParameterizedTest(name = "{0}")
        @CsvSource({"_internal_tool_binary - The tool, _internal_tool_binary", "kotlin-extension (n), kotlin-extension",
                "my-tools - Own tools. (n), my-tools"})
        @DisplayName("does not follow from a configuration whose name holds an underscore or a hyphen")
        void configurationOfAnyNameIsRead(String heading, String configuration) {
            var lines = List.of(task("dependencies"), "", "-".repeat(60), projectHeading(), "-".repeat(60), "",
                    heading, "\\--- " + coordinate, "", "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), projectPath);

            assertAll("a configuration with another name",
                    () -> assertTrue(output.reported(), "every line of the report was read"),
                    () -> assertEquals(List.of(configuration), output.externalDependencies().stream()
                            .map(ExternalDependency::scope).toList(), "the scope is the bare name"),
                    () -> assertTrue(output.diagnostics().isEmpty(), "nothing of the report is unread"));
        }

        // Contract: what Gradle 9.8.1 prints for a dependency on files, which has no coordinate (run of 2026-12-24).
        @Test
        @DisplayName("does not follow from a dependency on files, which Gradle prints without a coordinate")
        void fileDependencyKeepsTheProjectReported() {
            var lines = report(projectPath, "+--- unspecified (n)", "\\--- " + coordinate + " (n)", "",
                    "BUILD SUCCESSFUL in 1s");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), projectPath);

            assertAll("a dependency on files",
                    () -> assertTrue(output.reported(), "every line of the report was read"),
                    () -> assertEquals(List.of(new ExternalDependency(coordinate, "implementation")),
                            output.externalDependencies(), "the dependency with a coordinate is kept"),
                    () -> assertEquals(1, output.diagnostics().size(), "the one without a coordinate is noted"));
        }

        @Test
        @DisplayName("does not follow from an output that is cut off after the report")
        void outputCutOffAfterTheReportKeepsTheProjectReported() {
            var lines = report(projectPath, "+--- " + coordinate, "", task("tasks"), "");

            var output = project(GradleDiscoveryOutputParser.parse(String.join("\n", lines)), projectPath);

            assertAll("an output cut off in the tasks report",
                    () -> assertTrue(output.reported(), "the dependency report was complete"),
                    () -> assertEquals(1, output.externalDependencies().size(), "the dependency is kept"),
                    () -> assertEquals(1, output.diagnostics().size(), "the missing closing line is noted"));
        }
    }
}
