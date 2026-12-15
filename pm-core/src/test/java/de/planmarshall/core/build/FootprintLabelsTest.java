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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.build.FootprintLabels.BuildFamily;
import de.planmarshall.core.build.FootprintLabels.ModuleInput;
import de.planmarshall.core.build.FootprintLabels.Resolution;
import de.planmarshall.core.domain.DiscoveredModuleFacts;

/**
 * Verifies {@link FootprintLabels} mapping from module discovery facts to build-parser labels and fail-closed
 * {@code UNKNOWN} verdicts on unmappable, underivable, or colliding modules (PLAN-AR-09 D6(b) operator decision).
 *
 * @since 0.1
 */
@DisplayName("FootprintLabels")
class FootprintLabelsTest {

    @Test
    @DisplayName("reaches PASS through mapped family labels rather than identical literals")
    void reachesPassThroughMappedLabelsAcrossFamilies() {
        var mavenParsed = MavenOutputParser.parse("""
                [INFO] Building Core Engine 1.0-SNAPSHOT
                [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                [INFO] BUILD SUCCESS
                """);
        var gradleParsed = GradleOutputParser.parse("""
                > Task :app-core:test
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

        var mavenModule = DiscoveredModuleFacts.builder()
                .moduleId("core-engine")
                .path("modules/core")
                .declaredDependencies(List.of())
                .buildSystems(Set.of("maven"))
                .testDirectoryPresent(true)
                .files(Set.of("pom.xml"))
                .coordinates(Map.of("maven", "de.example:core-engine"))
                .componentRefs(List.of())
                .descriptorHash("0".repeat(64))
                .build();
        var gradleModule = DiscoveredModuleFacts.builder()
                .moduleId("app-core")
                .path("subprojects/app-core")
                .declaredDependencies(List.of())
                .buildSystems(Set.of("gradle"))
                .testDirectoryPresent(true)
                .files(Set.of("build.gradle.kts"))
                .coordinates(Map.of("gradle", ":subprojects:app-core"))
                .componentRefs(List.of())
                .descriptorHash("0".repeat(64))
                .build();

        var mavenInput = ModuleInput.fromDiscovery(mavenModule, BuildFamily.MAVEN, "Core Engine", null).orElseThrow();
        var gradleInput = ModuleInput.fromDiscovery(gradleModule, BuildFamily.GRADLE, null, null).orElseThrow();
        var jestInput = ModuleInput.jest("packages/client", "tests/unit/client.test.ts");
        var pytestInput = ModuleInput.pytest("src", "tests/unit/test_core.py");

        var mavenResult = FootprintLabels.evaluate(mavenParsed.examinedPopulation(), List.of(mavenInput));
        var gradleResult = FootprintLabels.evaluate(gradleParsed.examinedPopulation(), List.of(gradleInput));
        var jestResult = FootprintLabels.evaluate(jestParsed.examinedPopulation(), List.of(jestInput));
        var pytestResult = FootprintLabels.evaluate(pytestParsed.examinedPopulation(), List.of(pytestInput));

        assertAll("mapped PASS without identical literals",
                () -> assertEquals(PopulationCheck.Verdict.PASS, mavenResult.verdict(),
                        "Maven passes via mapped POM name"),
                () -> assertEquals(PopulationCheck.Verdict.PASS, gradleResult.verdict(),
                        "Gradle passes via mapped last segment"),
                () -> assertEquals(PopulationCheck.Verdict.PASS, jestResult.verdict(),
                        "Jest passes via mapped first test segment"),
                () -> assertEquals(PopulationCheck.Verdict.PASS, pytestResult.verdict(),
                        "pytest passes via mapped test segment"));
    }

    @Test
    @DisplayName("returns UNKNOWN when a footprint module's label cannot be derived")
    void returnsUnknownWhenLabelCannotBeDerived() {
        var measured = ExaminedPopulation.of(List.of("pm-core"));
        var mavenWithoutName = ModuleInput.maven("modules/core", null);
        var blankMavenName = ModuleInput.maven("modules/core", "   ");
        var jestWithoutTestPath = ModuleInput.jest("packages/client", null);
        var pytestWithoutTestPath = ModuleInput.pytest("src", "");
        var blankModulePath = ModuleInput.gradle("   ");

        assertAll("underivable module labels return UNKNOWN",
                () -> assertSame(Resolution.Unknown.INSTANCE, FootprintLabels.resolve(List.of(mavenWithoutName)),
                        "missing Maven name yields Unknown"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(blankMavenName)).verdict(),
                        "blank Maven name yields UNKNOWN verdict"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(jestWithoutTestPath)).verdict(),
                        "missing Jest test path yields UNKNOWN"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(pytestWithoutTestPath)).verdict(),
                        "blank pytest path yields UNKNOWN"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(blankModulePath)).verdict(),
                        "blank module path yields UNKNOWN"));
    }

    @Test
    @DisplayName("returns UNKNOWN for unmatchable path artifacts (., .., absolute, Windows)")
    void returnsUnknownForUnmatchableLabels() {
        var measured = ExaminedPopulation.of(List.of("abs", "root", "pm-core"));

        assertAll("unmatchable path inputs fail closed to UNKNOWN",
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(ModuleInput.jest("src", "./x.test.js")))
                                .verdict(),
                        "leading dot segment yields UNKNOWN"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(ModuleInput.pytest("src", "../x/y.py")))
                                .verdict(),
                        "parent-dir segment yields UNKNOWN"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(ModuleInput.pytest("src", "/abs/x.py")))
                                .verdict(),
                        "absolute path directory yields UNKNOWN"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured,
                                List.of(ModuleInput.jest("src", "C:\\repo\\x.test.js"))).verdict(),
                        "Windows backslash path yields UNKNOWN"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured,
                                List.of(ModuleInput.jest("src", "C:/repo/x.test.js"))).verdict(),
                        "Windows forward-slash path yields UNKNOWN"),
                () -> assertSame(Resolution.Unknown.INSTANCE,
                        FootprintLabels.resolve(List.of(ModuleInput.gradle("."))),
                        "standalone dot yields Unknown"),
                () -> assertSame(Resolution.Unknown.INSTANCE,
                        FootprintLabels.resolve(List.of(ModuleInput.maven("/abs/mod", "abs-mod"))),
                        "absolute module path yields Unknown"));
    }

    @Test
    @DisplayName("returns UNKNOWN when two distinct projects map to the same label (:a:core and :b:core)")
    void returnsUnknownWhenDistinctProjectsCollideOnOneLabel() {
        var measured = ExaminedPopulation.of(List.of("core", "packages"));
        var aCore = ModuleInput.gradle(":a:core");
        var bCore = ModuleInput.gradle(":b:core");
        var pkgA = ModuleInput.jest("packages/a", "packages/a/a.test.ts");
        var pkgB = ModuleInput.jest("packages/b", "packages/b/b.test.ts");

        assertAll("colliding projects yield UNKNOWN",
                () -> assertSame(Resolution.Unknown.INSTANCE, FootprintLabels.resolve(List.of(aCore, bCore)),
                        ":a:core and :b:core collide into Unknown"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(aCore, bCore)).verdict(),
                        "colliding Gradle projects yield UNKNOWN verdict"),
                () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                        FootprintLabels.evaluate(measured, List.of(pkgA, pkgB)).verdict(),
                        "colliding Jest packages yield UNKNOWN verdict"));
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
                () -> assertEquals(List.of("Alpha Module", "beta"), multiResolved.labels(),
                        "resolved labels are distinct and sorted"));
    }

    @Test
    @DisplayName("accepts ModuleDiscovery root sentinel '.' across families while rejecting '.' as label")
    void acceptsDiscoveryRootSentinelAcrossFamilies() {
        var mavenRoot = DiscoveredModuleFacts.builder()
                .moduleId("root-pom").path(".").declaredDependencies(List.of())
                .buildSystems(Set.of("maven")).testDirectoryPresent(true).files(Set.of("pom.xml"))
                .coordinates(Map.of("maven", "de.example:root-pom")).componentRefs(List.of())
                .descriptorHash("0".repeat(64)).build();
        var gradleRoot = DiscoveredModuleFacts.builder()
                .moduleId("root").path(".").declaredDependencies(List.of())
                .buildSystems(Set.of("gradle")).testDirectoryPresent(true).files(Set.of("build.gradle.kts"))
                .coordinates(Map.of("gradle", ".")).componentRefs(List.of())
                .descriptorHash("0".repeat(64)).build();
        var jestRoot = DiscoveredModuleFacts.builder()
                .moduleId("js-root").path(".").declaredDependencies(List.of())
                .buildSystems(Set.of("npm")).testDirectoryPresent(true).files(Set.of("package.json"))
                .coordinates(Map.of("npm", ".")).componentRefs(List.of())
                .descriptorHash("0".repeat(64)).build();

        var mavenInput = ModuleInput.fromDiscovery(mavenRoot, BuildFamily.MAVEN, "Root App", null).orElseThrow();
        var gradleInput = ModuleInput.fromDiscovery(gradleRoot, BuildFamily.GRADLE, null, null).orElseThrow();
        var jestInput = ModuleInput.fromDiscovery(jestRoot, BuildFamily.JEST, null, "tests/app.test.ts")
                .orElseThrow();

        var mavenPass = FootprintLabels.evaluate(ExaminedPopulation.of(List.of("Root App")), List.of(mavenInput));
        var gradlePass = FootprintLabels.evaluate(ExaminedPopulation.of(List.of("root")), List.of(gradleInput));
        var jestPass = FootprintLabels.evaluate(ExaminedPopulation.of(List.of("tests")), List.of(jestInput));
        var dotAsLabel = FootprintLabels.resolve(List.of(ModuleInput.maven(".", ".")));

        assertAll("root discovery sentinel resolves via family label",
                () -> assertEquals(PopulationCheck.Verdict.PASS, mavenPass.verdict(),
                        "root Maven module resolves via POM project name"),
                () -> assertEquals(PopulationCheck.Verdict.PASS, gradlePass.verdict(),
                        "root Gradle module with coordinate '.' resolves to 'root'"),
                () -> assertEquals(PopulationCheck.Verdict.PASS, jestPass.verdict(),
                        "root Jest module resolves via test path segment"),
                () -> assertSame(Resolution.Unknown.INSTANCE, dotAsLabel,
                        "literal '.' as derived label still fails closed as Unknown"));
    }
}
