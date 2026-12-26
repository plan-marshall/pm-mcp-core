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
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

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
                    () -> assertFalse(output.reported(), "A truncated tree reports no module"),
                    () -> assertEquals(List.of(), output.externalDependencies(),
                            "The part of the tree is not stated as the whole"),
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
                    () -> assertFalse(module(outputs, PM_WORKFLOW).reported(),
                            "A module without a tree is not reported"));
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
                    "[INFO] a:app:jar:1.0",
                    "[INFO] BUILD SUCCESS");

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
                    "[INFO] +- de.example:two:jar:1.0:compile",
                    "[INFO] BUILD SUCCESS");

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

    @Nested
    @DisplayName("lines of the build between a banner and its tree")
    class LinesBeforeTheRoot {

        // Contract: the first line is what Maven 3.9.16 printed there on a cold repository (run of 2026-12-24); the
        // warning has the four colons of a coordinate and more.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "[INFO] Downloading from central: https://repo.maven.apache.org/maven2/org/slf4j/slf4j-api/2.0.18.pom",
                "[INFO] Downloaded from central: https://repo.maven.apache.org/maven2/org/slf4j.pom (1.5 kB at 39 kB/s)",
                "[WARNING] The POM for de.example:broken:jar:1.0:compile is invalid: transitive dependencies are missing",
                "[INFO] de.example:other:jar:1.0",
                "[INFO] "})
        @DisplayName("are skipped, so the module keeps its edges and no module is made of them")
        void foreignLineBeforeTheRootIsSkipped(String foreign) {
            var lines = List.of(
                    "[INFO] --- dependency:3.11.0:tree (default-cli) @ lib ---",
                    "[INFO] de.example:lib:jar:1.0",
                    "[INFO] ",
                    "[INFO] --- dependency:3.11.0:tree (default-cli) @ app ---",
                    foreign,
                    "[INFO] de.example:app:jar:1.0",
                    "[INFO] +- de.example:lib:jar:1.0:compile",
                    "[INFO] \\- org.slf4j:slf4j-api:jar:2.0.18:compile",
                    "[INFO] BUILD SUCCESS");

            var outputs = MavenDiscoveryOutputParser.parse(String.join("\n", lines));

            assertAll("the module behind a foreign line",
                    () -> assertEquals(List.of("de.example:lib", "de.example:app"), List.copyOf(outputs.keySet()),
                            "the foreign line makes no module of its own"),
                    () -> assertTrue(module(outputs, "de.example:app").reported(), "the module is reported"),
                    () -> assertEquals(List.of("de.example:lib"),
                            module(outputs, "de.example:app").moduleDependencies(), "the module edge is complete"),
                    () -> assertEquals(List.of(new ExternalDependency("org.slf4j:slf4j-api:2.0.18", "compile")),
                            module(outputs, "de.example:app").externalDependencies(),
                            "the external dependency is complete"));
        }
    }

    @Nested
    @DisplayName("a dependency tree that was not read")
    class UnreadTree {

        private static final String BANNER = "[INFO] --- dependency:3.11.0:tree (default-cli) @ app ---";

        private static final String ROOT = "[INFO] de.example:app:jar:1.0";

        private static final String PROFILES = "Listing Profiles for Project: de.example:app:jar:1.0";

        // Contract: the lines of a Maven log, a line per element.
        static Stream<Arguments> unreadTrees() {
            return Stream.of(
                    Arguments.of("a missing tree", List.of(PROFILES, "[INFO] BUILD SUCCESS"), "de.example:app"),
                    Arguments.of("a tree without a readable root", List.of(BANNER, "[INFO] BUILD SUCCESS"), "app"),
                    Arguments.of("a tree cut off by the end of the output",
                            List.of(BANNER, ROOT, "[INFO] +- org.slf4j:slf4j-api:jar:2.0.18:compile"),
                            "de.example:app"),
                    Arguments.of("a direct branch without a coordinate",
                            List.of(BANNER, ROOT, "[INFO] +- not-a-coordinate", "[INFO] BUILD SUCCESS"),
                            "de.example:app"),
                    Arguments.of("a transitive branch without a coordinate",
                            List.of(BANNER, ROOT, "[INFO] \\- org.slf4j:slf4j-api:jar:2.0.18:compile",
                                    "[INFO]    \\- not-a-coordinate", "[INFO] BUILD SUCCESS"),
                            "de.example:app"),
                    Arguments.of("a branch in no known form",
                            List.of(BANNER, ROOT, "[INFO] +-org.slf4j", "[INFO] BUILD SUCCESS"), "de.example:app"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("unreadTrees")
        @DisplayName("leaves the module unreported, with the reason and no fact")
        void unreadTreeLeavesTheModuleUnreported(String name, List<String> lines, String key) {
            var output = module(MavenDiscoveryOutputParser.parse(String.join("\n", lines)), key);

            assertAll(name,
                    () -> assertTrue(output.ran(), "the job ran, so the outcome stays ran"),
                    () -> assertFalse(output.reported(), "an unread tree reports no module"),
                    () -> assertFalse(output.diagnostics().isEmpty(), "the reason is kept as a diagnostic"),
                    () -> assertTrue(output.externalDependencies().isEmpty(), "no part of the tree is stated"));
        }

        @Test
        @DisplayName("keeps a dependency on a module whose own tree is missing a module dependency")
        void dependencyOnAnUnreadModuleStaysAModuleDependency() {
            var lines = List.of("Listing Profiles for Project: de.example:lib:jar:1.0", BANNER, ROOT,
                    "[INFO] +- de.example:lib:jar:1.0:compile", "[INFO] BUILD SUCCESS");

            var outputs = MavenDiscoveryOutputParser.parse(String.join("\n", lines));

            assertAll("a module beside an unread one",
                    () -> assertFalse(module(outputs, "de.example:lib").reported(), "the module without a tree is unread"),
                    () -> assertEquals(List.of("de.example:lib"),
                            module(outputs, "de.example:app").moduleDependencies(),
                            "the dependency on it is no external one"));
        }

        // Contract: an empty line ends a tree, so a branch after it belongs to a tree that was not read to its end.
        @ParameterizedTest(name = "after \"{0}\"")
        @ValueSource(strings = {"", "[INFO] ", "[INFO]"})
        @DisplayName("follows from a branch that stands after an empty line of the tree")
        void branchAfterAnEmptyLineIsUnread(String emptyLine) {
            var lines = List.of(BANNER, ROOT, "[INFO] +- org.slf4j:slf4j-api:jar:2.0.18:compile", emptyLine,
                    "[INFO] \\- de.example:lib:jar:1.0:compile", "[INFO] BUILD SUCCESS");

            var output = module(MavenDiscoveryOutputParser.parse(String.join("\n", lines)), "de.example:app");

            assertAll("a tree that goes on after an empty line",
                    () -> assertFalse(output.reported(), "a tree with a lost branch reports no module"),
                    () -> assertEquals(1, output.diagnostics().size(), "the lost branch is the diagnostic"));
        }

        // Contract: the lines dependency:3.11.0:tree printed on 2026-12-25 with -Dtokens=extended and -Dtokens=whitespace.
        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {
                "[INFO] └─ org.junit.jupiter:junit-jupiter-api:jar:6.1.3:test",
                "[INFO] ├─ org.opentest4j:opentest4j:jar:1.3.0:test",
                "[INFO]    org.junit.jupiter:junit-jupiter-api:jar:6.1.3:test",
                "[INFO] a line no form of a tree knows"})
        @DisplayName("follows from a line in other characters, which is the diagnostic")
        void lineInOtherCharactersIsUnread(String line) {
            var lines = List.of(BANNER, ROOT, line, "[INFO] ------", "[INFO] BUILD SUCCESS");

            var output = module(MavenDiscoveryOutputParser.parse(String.join("\n", lines)), "de.example:app");

            assertAll("a tree in other characters",
                    () -> assertFalse(output.reported(), "a tree that cannot be read reports no module"),
                    () -> assertEquals(List.of("an unreadable dependency line: "
                                    + line.substring("[INFO]".length()).strip()), output.diagnostics(),
                            "the line is the diagnostic of the module"));
        }

        // Contract: the lines the build prints itself, which can stand inside a tree.
        @ParameterizedTest(name = "\"{0}\"")
        @ValueSource(strings = {
                "[WARNING] a plugin prints a line of its own",
                "[ERROR] a plugin prints a line of its own",
                "[INFO] Downloading from central: https://repo.maven.apache.org/maven2/org/slf4j.pom",
                "[INFO] Downloaded from central: https://repo.maven.apache.org/maven2/org/slf4j.pom (1.5 kB at 39 kB/s)",
                "Downloading from central: https://repo.maven.apache.org/maven2/org/slf4j.pom"})
        @DisplayName("does not follow from a line the build prints itself")
        void lineOfTheBuildKeepsTheModuleReported(String line) {
            var lines = List.of(BANNER, ROOT, "[INFO] +- org.slf4j:slf4j-api:jar:2.0.18:compile", line,
                    "[INFO] BUILD SUCCESS");

            var output = module(MavenDiscoveryOutputParser.parse(String.join("\n", lines)), "de.example:app");

            assertAll("a foreign line inside a tree",
                    () -> assertTrue(output.reported(), "every branch was read, so the module is reported"),
                    () -> assertEquals(1, output.externalDependencies().size(), "the dependency is kept"),
                    () -> assertEquals(1, output.diagnostics().size(), "the foreign line is a diagnostic"));
        }
    }
}
