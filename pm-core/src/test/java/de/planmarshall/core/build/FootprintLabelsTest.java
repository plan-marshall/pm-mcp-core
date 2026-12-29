/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.build.FootprintLabels.BuildFamily;
import de.planmarshall.core.build.FootprintLabels.ModuleInput;
import de.planmarshall.core.build.FootprintLabels.Resolution;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Verifies {@link FootprintLabels} mapping from module discovery facts to build-parser labels and fail-closed
 * {@code UNKNOWN} verdicts on unmappable, underivable, or colliding modules (PLAN-AR-09 D6(b) operator decision).
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("FootprintLabels")
class FootprintLabelsTest {

    private static String randomHash() {
        var alphabet = "0123456789abcdef";
        var builder = new StringBuilder(64);
        for (int i = 0; i < 64; i++) {
            builder.append(alphabet.charAt(Generators.integers(0, 15).next()));
        }
        return builder.toString();
    }

    private static DiscoveredModuleFacts moduleFacts(String path, String system, Map<String, String> coords,
            String buildFile) {
        return DiscoveredModuleFacts.builder()
                .moduleId("mod-" + CoreGenerators.lowerCaseWords(3, 8).next())
                .path(path)
                .declaredDependencies(List.of())
                .buildSystems(Set.of(system))
                .testDirectoryPresent(true)
                .files(Set.of(buildFile))
                .coordinates(coords)
                .componentRefs(List.of())
                .descriptorHash(randomHash())
                .build();
    }

    static Stream<Arguments> mappedPassCases() {
        var mavenParsed = MavenOutputParser.parse("""
                [INFO] Building Core Engine 1.0-SNAPSHOT
                [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                [INFO] BUILD SUCCESS
                """);
        var gradleParsed = GradleOutputParser.parse("""
                > Task :subprojects:app-core:test
                BUILD SUCCESSFUL
                """);
        var jestParsed = JestOutputParser.parse("""
                PASS tests/unit/client.test.ts
                Tests:       1 passed, 1 total
                """);
        var pytestParsed = PyprojectOutputParser.parse("""
                tests/unit/test_core.py::test_ok PASSED
                1 passed in 0.05s
                """);
        var mavenModule = moduleFacts("modules/core", "maven", Map.of("maven", "de.example:core-engine"), "pom.xml");
        var gradleModule = moduleFacts("subprojects/app-core", "gradle", Map.of("gradle", ":subprojects:app-core"),
                "build.gradle.kts");

        return Stream.of(
                Arguments.of("Maven POM name", mavenParsed.examinedPopulation(),
                        ModuleInput.fromDiscovery(mavenModule, BuildFamily.MAVEN, "Core Engine", null).orElseThrow()),
                Arguments.of("Gradle full project path", gradleParsed.examinedPopulation(),
                        ModuleInput.fromDiscovery(gradleModule, BuildFamily.GRADLE, null, null).orElseThrow()),
                Arguments.of("Gradle colon coordinate", gradleParsed.examinedPopulation(),
                        ModuleInput.gradle(":subprojects:app-core")),
                Arguments.of("Jest first test segment", jestParsed.examinedPopulation(),
                        ModuleInput.jest("packages/client", "tests/unit/client.test.ts")),
                Arguments.of("pytest first test segment", pytestParsed.examinedPopulation(),
                        ModuleInput.pytest("src", "tests/unit/test_core.py")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("mappedPassCases")
    @DisplayName("reaches PASS through mapped family labels rather than identical literals")
    void reachesPassThroughMappedLabelsAcrossFamilies(String caseName, ExaminedPopulation examined, ModuleInput input) {
        var result = FootprintLabels.evaluate(examined, List.of(input));

        assertEquals(PopulationCheck.Verdict.PASS, result.verdict(), caseName + " passes via mapped label");
    }

    static Stream<Arguments> underivableInputs() {
        return Stream.of(
                Arguments.of("missing Maven POM name", ModuleInput.maven("modules/core", null)),
                Arguments.of("blank Maven POM name", ModuleInput.maven("modules/core", "   ")),
                Arguments.of("missing Jest test path", ModuleInput.jest("packages/client", null)),
                Arguments.of("blank pytest test path", ModuleInput.pytest("src", "")),
                Arguments.of("blank Gradle module path", ModuleInput.gradle("   ")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("underivableInputs")
    @DisplayName("returns UNKNOWN when a footprint module's label cannot be derived")
    void returnsUnknownWhenLabelCannotBeDerived(String caseName, ModuleInput input) {
        var measured = ExaminedPopulation.of(List.of("pm-core"));

        assertAll(caseName,
                () -> assertSame(Resolution.Unknown.INSTANCE, FootprintLabels.resolve(List.of(input)),
                        "resolve yields Unknown for " + caseName),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(input)).verdict(),
                        "evaluate yields UNKNOWN for " + caseName));
    }

    static Stream<Arguments> unmatchablePathArtifactInputs() {
        return Stream.of(
                Arguments.of("leading dot segment", ModuleInput.jest("src", "./x.test.js")),
                Arguments.of("parent-dir segment", ModuleInput.pytest("src", "../x/y.py")),
                Arguments.of("absolute path directory", ModuleInput.pytest("src", "/abs/x.py")),
                Arguments.of("Windows backslash path", ModuleInput.jest("src", "C:\\repo\\x.test.js")),
                Arguments.of("Windows forward-slash path", ModuleInput.jest("src", "C:/repo/x.test.js")),
                Arguments.of("Windows drive-relative test path",
                        ModuleInput.jest("packages/client", "C:repo/tests/client.test.js")),
                Arguments.of("standalone dot", ModuleInput.gradle(".")),
                Arguments.of("absolute module path", ModuleInput.maven("/abs/mod", "abs-mod")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unmatchablePathArtifactInputs")
    @DisplayName("returns UNKNOWN for unmatchable path artifacts (., .., absolute, Windows)")
    void returnsUnknownForUnmatchableLabels(String caseName, ModuleInput input) {
        var measured = ExaminedPopulation.of(List.of("abs", "root", "pm-core", "C:repo"));

        assertAll(caseName,
                () -> assertSame(Resolution.Unknown.INSTANCE, FootprintLabels.resolve(List.of(input)),
                        "resolve fails closed as Unknown"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(input)).verdict(),
                        "evaluate fails closed as UNKNOWN"));
    }

    @Test
    @DisplayName("nested Gradle projects keep distinct full-path labels while colliding Jest packages yield UNKNOWN")
    void nestedGradleProjectsStayDistinct() {
        var measured = ExaminedPopulation.of(List.of("packages"));
        var aCore = ModuleInput.gradle(":a:core");
        var bCore = ModuleInput.gradle(":b:core");
        var pkgA = ModuleInput.jest("packages/a", "packages/a/a.test.ts");
        var pkgB = ModuleInput.jest("packages/b", "packages/b/b.test.ts");

        assertAll("colliding projects yield UNKNOWN and nested Gradle projects stay distinct",
                () -> assertEquals(List.of("a:core", "b:core"),
                        ((Resolution.Resolved) FootprintLabels.resolve(List.of(aCore, bCore))).labels(),
                        ":a:core and :b:core keep their full project paths"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(pkgA, pkgB)).verdict(),
                        "colliding Jest packages yield UNKNOWN verdict"));
    }

    @Test
    @DisplayName("a nested Gradle log matches its footprint and an unrelated top-level :core does not")
    void nestedGradleLogMatchesFullProjectPath() {
        var nested = GradleOutputParser.parse("""
                > Task :subprojects:app-core:test
                BUILD SUCCESSFUL
                """);
        var topLevel = GradleOutputParser.parse("""
                > Task :core:test
                BUILD SUCCESSFUL
                """);
        var nestedFootprint = ModuleInput.gradle(":subprojects:app-core");
        var unrelatedFootprint = ModuleInput.gradle(":x:core");

        assertAll("full Gradle project path",
                () -> assertEquals(PopulationCheck.Verdict.PASS,
                        FootprintLabels.evaluate(nested.examinedPopulation(), List.of(nestedFootprint)).verdict(),
                        "the nested footprint passes against its log"),
                () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES,
                        FootprintLabels.evaluate(topLevel.examinedPopulation(), List.of(unrelatedFootprint)).verdict(),
                        "the unrelated top-level :core does not satisfy :x:core"));
    }

    @Test
    @DisplayName("resolves sorted distinct labels for empty or non-colliding module lists")
    void resolvesEmptyAndDistinctLists() {
        var emptyResolved = assertInstanceOf(Resolution.Resolved.class, FootprintLabels.resolve(List.of()),
                "empty footprint resolves cleanly");
        var multiResolved = assertInstanceOf(Resolution.Resolved.class,
                FootprintLabels.resolve(List.of(
                        ModuleInput.gradle("sub/beta"),
                        ModuleInput.maven("mod/alpha", "Alpha Module"),
                        ModuleInput.gradle(":sub:beta"))),
                "non-colliding inputs resolve cleanly");

        assertAll("resolved label lists",
                () -> assertTrue(emptyResolved.labels().isEmpty(), "empty input produces empty label list"),
                () -> assertEquals(List.of("Alpha Module", "sub:beta"), multiResolved.labels(),
                        "resolved labels are distinct and sorted"));
    }

    static Stream<Arguments> discoveryRootSentinelCases() {
        var mavenRoot = moduleFacts(".", "maven", Map.of("maven", "de.example:root-pom"), "pom.xml");
        var gradleRoot = moduleFacts(".", "gradle", Map.of("gradle", "."), "build.gradle.kts");
        var jestRoot = moduleFacts(".", "npm", Map.of("npm", "."), "package.json");

        return Stream.of(
                Arguments.of("root Maven POM", "Root App",
                        ModuleInput.fromDiscovery(mavenRoot, BuildFamily.MAVEN, "Root App", null).orElseThrow()),
                Arguments.of("root Gradle '.' coordinate", "root",
                        ModuleInput.fromDiscovery(gradleRoot, BuildFamily.GRADLE, null, null).orElseThrow()),
                Arguments.of("root Jest test segment", "tests",
                        ModuleInput.fromDiscovery(jestRoot, BuildFamily.JEST, null, "tests/app.test.ts")
                                .orElseThrow()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("discoveryRootSentinelCases")
    @DisplayName("accepts ModuleDiscovery root sentinel '.' across families")
    void acceptsDiscoveryRootSentinelAcrossFamilies(String caseName, String expectedLabel, ModuleInput input) {
        var verdict = FootprintLabels.evaluate(ExaminedPopulation.of(List.of(expectedLabel)), List.of(input)).verdict();

        assertEquals(PopulationCheck.Verdict.PASS, verdict, "root sentinel resolves via family label");
    }

    @Test
    @DisplayName("the Gradle directory factory keeps the module directory and carries no coordinate")
    void gradleFactoryTakesModuleDirectory() {
        var input = ModuleInput.gradle("subprojects/app-core");

        assertAll("Gradle directory factory",
                () -> assertEquals("subprojects/app-core", input.modulePath(),
                        "the factory stores the module directory"),
                () -> assertNull(input.labelSource(),
                        "a directory factory carries no separate project coordinate"));
    }

    @Test
    @DisplayName("discovery keeps the repository-relative module directory as modulePath")
    void discoveryKeepsModuleDirectoryAsModulePath() {
        var gradle = moduleFacts("subprojects/app-core", "gradle",
                Map.of("gradle", ":subprojects:app-core"), "build.gradle.kts");

        var input = ModuleInput.fromDiscovery(gradle, BuildFamily.GRADLE, null, null).orElseThrow();

        assertAll("discovered module path",
                () -> assertEquals("subprojects/app-core", input.modulePath(),
                        "Gradle modulePath is its directory"),
                () -> assertEquals(":subprojects:app-core", input.labelSource(),
                        "Gradle label source is the coordinate"));
    }

    @Test
    @DisplayName("rejects literal '.' as derived label even when module path is '.'")
    void rejectsLiteralDotAsDerivedLabel() {
        assertAll(
                () -> assertSame(Resolution.Unknown.INSTANCE, FootprintLabels.resolve(List.of(ModuleInput.maven(".", "."))),
                        "literal '.' as derived label still fails closed as Unknown"),
                () -> assertSame(Resolution.Unknown.INSTANCE,
                        FootprintLabels.resolve(List.of(ModuleInput.maven(". ", "Root"))),
                        "whitespace-padded root token '. ' is rejected as Unknown"),
                () -> assertSame(Resolution.Unknown.INSTANCE,
                        FootprintLabels.resolve(List.of(
                                ModuleInput.maven("mod/a", " A "),
                                ModuleInput.maven(" mod/a ", "A"))),
                        "distinct unstripped colliding paths yield Unknown"),
                () -> assertSame(Resolution.Unknown.INSTANCE,
                        FootprintLabels.resolve(List.of(
                                ModuleInput.gradle("app", "app"),
                                ModuleInput.gradle(" app", " app"))),
                        "whitespace-distinct Gradle paths collide as Unknown"));
    }

    /** Contract: the id of the build system whose modules are of the npm family. */
    private static final String NPM = "npm";

    private static String modulePath() {
        return CoreGenerators.lowerCaseWords(3, 8).next();
    }

    // Contract: the ids of the build systems and the families of a footprint; the paths only tell the modules apart.
    static Stream<Arguments> footprints() {
        var web = ModuleInput.jest("web", null);
        var lib = ModuleInput.pytest("lib", "tests/test_a.py");
        return Stream.of(
                Arguments.of("npm over npm modules alone", "npm", List.of(web, ModuleInput.jest("api", null)), true),
                Arguments.of("pyproject over Python modules alone", "pyproject", List.of(lib), true),
                Arguments.of("Maven over an npm module", "maven", List.of(web), false),
                Arguments.of("Gradle over an npm module", "gradle", List.of(web), false),
                Arguments.of("pyproject over an npm module", "pyproject", List.of(web), false),
                Arguments.of("npm over a Python module", "npm", List.of(lib), false),
                Arguments.of("Maven over a Python module", "maven", List.of(lib), false),
                Arguments.of("an unknown build system over an npm module", "cargo", List.of(web), false),
                Arguments.of("npm over an npm and a Python module", "npm", List.of(web, lib), false),
                Arguments.of("npm over an npm and a Maven module", "npm",
                        List.of(web, ModuleInput.maven("core", "Core")), false),
                Arguments.of("Maven over a Maven module", "maven", List.of(ModuleInput.maven("core", "Core")), false),
                Arguments.of("Gradle over a Gradle module", "gradle", List.of(ModuleInput.gradle("app")), false),
                Arguments.of("an npm module with a blank path", "npm", List.of(ModuleInput.jest(" ", null)), false),
                Arguments.of("an npm module whose path starts with a blank", "npm",
                        List.of(web, ModuleInput.jest(" web", null)), false),
                Arguments.of("an npm module whose path ends with a blank", "npm",
                        List.of(ModuleInput.jest("web ", null)), false),
                Arguments.of("no module", "npm", List.of(), false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("footprints")
    @DisplayName("the scope of the command decides for the modules of the build system that ran it alone")
    void commandScopeDecidesForItsOwnFamily(String name, String buildSystem, List<ModuleInput> modules,
            boolean expected) {
        assertEquals(expected, FootprintLabels.isCommandScoped(buildSystem, modules),
                "the footprint is decided as expected");
    }

    @Test
    @DisplayName("a command without a module covers every module, and a scoped one its module alone")
    void commandScopeCoversWhatTheCommandNames() {
        var web = modulePath();
        var api = web + "-api";
        var modules = List.of(ModuleInput.jest(web, null), ModuleInput.jest(api, null));

        var wholeTree = FootprintLabels.evaluateCommandScope(NPM, null, modules);
        var scoped = FootprintLabels.evaluateCommandScope(NPM, web, modules);
        var own = FootprintLabels.evaluateCommandScope(NPM, web, List.of(ModuleInput.jest(web, null)));
        var other = FootprintLabels.evaluateCommandScope(NPM, api, List.of(ModuleInput.jest(web, null)));

        assertAll(
                () -> assertEquals(PopulationCheck.Verdict.PASS, wholeTree.verdict(),
                        "a command over the tree covers every module"),
                () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES, scoped.verdict(),
                        "a scoped command leaves the other module out"),
                () -> assertEquals(List.of(api), scoped.missingModules(), "the module outside the scope is named"),
                () -> assertEquals(PopulationCheck.Verdict.PASS, own.verdict(), "a scoped command covers its module"),
                () -> assertEquals(List.of(web), other.missingModules(), "another module's scope covers nothing here"));
    }

    @Test
    @DisplayName("refuses a footprint the scope of a command does not decide")
    void commandScopeRefusesWhatItDoesNotDecide() {
        var maven = List.of(ModuleInput.maven(modulePath(), "Core"));
        var npm = List.of(ModuleInput.jest(modulePath(), null));

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> FootprintLabels.evaluateCommandScope("maven", null, maven),
                        "a Maven footprint is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> FootprintLabels.evaluateCommandScope("maven", null, npm),
                        "a Maven command over npm modules is refused"));
    }

    @ParameterizedTest(name = "[{index}] the scope \"{0}\"")
    @ValueSource(strings = {" ", " %s", "%s "})
    @DisplayName("a scope that is blank or differs from the path by a blank covers no module (path identity)")
    void scopeThatIsNotThePathCoversNothing(String form) {
        var path = modulePath();

        var result = FootprintLabels.evaluateCommandScope(NPM, form.formatted(path),
                List.of(ModuleInput.jest(path, null)));

        assertEquals(PopulationCheck.Verdict.UNKNOWN, result.verdict(), "the population stays unknown");
    }
}
