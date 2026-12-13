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
 * recorded output named in {@code discovery-jobs/PROVENANCE.txt}; its module coordinates are the contract.
 */
@DisplayName("Maven discovery output parser")
class MavenDiscoveryOutputParserTest {

    private static final String FIXTURE = "/discovery-jobs/maven-reactor-output.txt";
    private static final String PM_CORE = "de.planmarshall:pm-core";
    private static final String PM_WORKFLOW = "de.planmarshall:pm-workflow";
    private static final String PM_RUNTIME = "de.planmarshall:pm-runtime";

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

    private static String truncateAfter(int index) {
        var lines = fixture().lines().toList();
        return String.join("\n", lines.subList(0, index));
    }

    @Nested
    @DisplayName("the reactor modules")
    class ReactorModules {

        @Test
        @DisplayName("yields one output per module, keyed by groupId and artifactId")
        void yieldsOneOutputPerModule() {
            var outputs = MavenDiscoveryOutputParser.parse(fixture());

            assertEquals(List.of(PM_CORE, PM_WORKFLOW, PM_RUNTIME), List.copyOf(outputs.keySet()),
                    "The coordinates of the reactor are the module keys");
        }

        @Test
        @DisplayName("reads the inter-module dependencies as module coordinates")
        void readsTheInterModuleDependencies() {
            var outputs = MavenDiscoveryOutputParser.parse(fixture());

            assertAll(
                    () -> assertEquals(List.of(PM_CORE), module(outputs, PM_WORKFLOW).moduleDependencies(),
                            "pm-workflow depends on pm-core, once per coordinate"),
                    () -> assertEquals(List.of(PM_CORE), module(outputs, PM_RUNTIME).moduleDependencies(),
                            "pm-runtime depends on pm-core, once per coordinate"),
                    () -> assertTrue(module(outputs, PM_CORE).moduleDependencies().isEmpty(),
                            "pm-core declares no module dependency"));
        }

        @Test
        @DisplayName("reads the external dependencies with their scope")
        void readsTheExternalDependencies() {
            var output = module(MavenDiscoveryOutputParser.parse(fixture()), PM_WORKFLOW);

            assertAll(
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("org.projectlombok:lombok:1.18.48", "provided")),
                            "The provided Lombok dependency keeps its scope"),
                    () -> assertTrue(output.externalDependencies().contains(
                                    new ExternalDependency("org.easymock:easymock:5.7.0", "test")),
                            "The test dependency keeps its scope"),
                    () -> assertTrue(output.diagnostics().isEmpty(),
                            "The fixture leaves no diagnostic for pm-workflow"));
        }

        @Test
        @DisplayName("records a direct dependency, not the transitive tree")
        void recordsOnlyDirectDependencies() {
            var output = module(MavenDiscoveryOutputParser.parse(fixture()), PM_RUNTIME);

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
            var output = module(MavenDiscoveryOutputParser.parse(fixture()), PM_CORE);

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
                    () -> assertEquals(List.of("plan-marshall"), module(outputs, PM_RUNTIME).activeProfiles(),
                            "pm-runtime reads its own active profile"),
                    () -> assertTrue(module(outputs, PM_RUNTIME).optionalProfiles().contains("sonar"),
                            "pm-runtime reads its own optional profile"),
                    () -> assertFalse(module(outputs, PM_WORKFLOW).optionalProfiles().contains("integration-tests"),
                            "A profile of another module is not attributed"));
        }
    }

    @Nested
    @DisplayName("an unreadable output")
    class UnreadableOutput {

        @Test
        @DisplayName("reports a tree whose module coordinate never arrived")
        void reportsATreeWithoutACoordinate() {
            var lines = fixture().lines().toList();
            var banner = lines.indexOf("[INFO] --- dependency:3.11.0:tree (default-cli) @ pm-runtime ---");
            assertTrue(banner > 0, "The fixture carries the pm-runtime tree banner");

            var outputs = MavenDiscoveryOutputParser.parse(truncateAfter(banner + 1));
            var output = module(outputs, "pm-runtime");

            assertAll(
                    () -> assertTrue(output.ran(), "The job ran, so the outcome stays ran"),
                    () -> assertTrue(output.moduleDependencies().isEmpty(), "A tree without a coordinate states no edge"),
                    () -> assertTrue(output.diagnostics().contains(
                                    "the dependency tree of pm-runtime states no readable module coordinate"),
                            "The missing coordinate is the diagnostic"));
        }

        @Test
        @DisplayName("reports a tree the output cuts off")
        void reportsATruncatedTree() {
            var lines = fixture().lines().toList();
            var banner = lines.indexOf("[INFO] --- dependency:3.11.0:tree (default-cli) @ pm-runtime ---");
            assertTrue(banner > 0, "The fixture carries the pm-runtime tree banner");

            var outputs = MavenDiscoveryOutputParser.parse(truncateAfter(banner + 3));
            var output = module(outputs, PM_RUNTIME);

            assertAll(
                    () -> assertEquals(List.of(new ExternalDependency("org.projectlombok:lombok:1.18.48", "provided")),
                            output.externalDependencies(),
                            "The truncated tree keeps the dependency it carried"),
                    () -> assertTrue(output.diagnostics().contains(
                                    "the dependency tree of de.planmarshall:pm-runtime is truncated by the end of the "
                                            + "output"),
                            "The truncation is the diagnostic"));
        }

        @Test
        @DisplayName("reports a module whose dependency tree never arrived")
        void reportsAModuleWithoutADependencyTree() {
            var lines = fixture().lines().toList();
            var firstTree = lines.indexOf("[INFO] --- dependency:3.11.0:tree (default-cli) @ pm-core ---");
            assertTrue(firstTree > 0, "The fixture carries the profiles before the first tree");

            var outputs = MavenDiscoveryOutputParser.parse(truncateAfter(firstTree));

            assertAll(
                    () -> assertEquals(List.of(PM_CORE, PM_WORKFLOW, PM_RUNTIME), List.copyOf(outputs.keySet()),
                            "The profile headings name all three modules"),
                    () -> assertTrue(module(outputs, PM_WORKFLOW).moduleDependencies().isEmpty(),
                            "A module without a tree states no edge"),
                    () -> assertTrue(module(outputs, PM_WORKFLOW).diagnostics().contains(
                                    "the output states no dependency tree of de.planmarshall:pm-workflow"),
                            "The missing tree is the diagnostic"),
                    () -> assertTrue(module(outputs, PM_WORKFLOW).optionalProfiles().contains("coverage"),
                            "The profiles of the module are still read"));
        }

        @Test
        @DisplayName("leaves a profile entry of an unreadable heading unattributed")
        void leavesAProfileOfAnUnreadableHeadingUnattributed() {
            var lines = List.of(
                    "Listing Profiles for Project: a:app:jar:1.0",
                    "  Profile Id: first (Active: true, Source: pom)",
                    "Listing Profiles for Project: no-coordinate",
                    "  Profile Id: second (Active: true, Source: pom)",
                    "[INFO] --- dependency:3.11.0:tree (default-cli) @ app ---",
                    "[INFO] a:app:jar:1.0");

            var outputs = MavenDiscoveryOutputParser.parse(String.join("\n", lines));

            assertAll(
                    () -> assertEquals(List.of("first"), module(outputs, "a:app").activeProfiles(),
                            "The first heading keeps its own profile"),
                    () -> assertFalse(module(outputs, "a:app").activeProfiles().contains("second"),
                            "The entry of the unreadable heading is not attributed"));
        }

        @Test
        @DisplayName("reports a dependency line it cannot read as a diagnostic")
        void reportsAnUnreadableDependencyLine() {
            var lines = List.of(
                    "[INFO] --- dependency:3.11.0:tree (default-cli) @ app ---",
                    "[INFO] de.example:app:jar:1.0",
                    "[INFO] +- not-a-coordinate");

            var output = module(MavenDiscoveryOutputParser.parse(String.join("\n", lines)), "de.example:app");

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

        @Test
        @DisplayName("keeps two modules apart that share an artifact id")
        void keepsTwoModulesApart() {
            var lines = List.of(
                    "Listing Profiles for Project: a:shared:jar:1.0",
                    "  Profile Id: first (Active: true, Source: pom)",
                    "Listing Profiles for Project: b:shared:jar:1.0",
                    "  Profile Id: second (Active: true, Source: pom)",
                    "[INFO] --- dependency:3.11.0:tree (default-cli) @ shared ---",
                    "[INFO] a:shared:jar:1.0",
                    "[INFO] +- de.example:one:jar:1.0:compile",
                    "[INFO] --- dependency:3.11.0:tree (default-cli) @ shared ---",
                    "[INFO] b:shared:jar:1.0",
                    "[INFO] +- de.example:two:jar:1.0:compile");

            var outputs = MavenDiscoveryOutputParser.parse(String.join("\n", lines));

            assertAll(
                    () -> assertEquals(List.of("a:shared", "b:shared"), List.copyOf(outputs.keySet()),
                            "Two modules sharing an artifact id stay apart"),
                    () -> assertEquals(List.of("first"), module(outputs, "a:shared").activeProfiles(),
                            "The first module keeps its own profile"),
                    () -> assertTrue(module(outputs, "a:shared").externalDependencies().contains(
                                    new ExternalDependency("de.example:one:1.0", "compile")),
                            "The first module keeps its own dependency"),
                    () -> assertTrue(module(outputs, "b:shared").externalDependencies().contains(
                                    new ExternalDependency("de.example:two:1.0", "compile")),
                            "The second module keeps its own dependency"));
        }
    }
}
