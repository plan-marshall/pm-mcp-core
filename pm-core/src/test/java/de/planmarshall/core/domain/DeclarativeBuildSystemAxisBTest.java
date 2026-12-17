/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Axis B as the declarative implementation classifies it (Domain Extensions § Sealed Java Interfaces for Axes A–D,
 * {@code classify_globs}, {@code classify_build_class}, {@code classifyPaths} and the argument templates): a production
 * path is {@code compile}, a test path {@code module-tests}, a configuration path {@code verify}, another role
 * {@code none}, a declared override wins for its exact path, the longest claiming glob of one build system wins and its
 * length is the specificity, an unmatched path is omitted, {@code **} is no route glob, and {@code {module}} is the only
 * argument-template placeholder.
 * <p>
 * The globs, paths and argument vectors are the fixture's own; the role names, the build-class names, the placeholder
 * and the canonical verb names are the wire format.
 */
@DisplayName("Axis B build routing")
class DeclarativeBuildSystemAxisBTest {

    private static final String TEST_PATH = "pm-core/src/test/java/ExampleTest.java";
    private static final String PRODUCTION_PATH = "pm-core/src/main/java/Example.java";
    private static final String IT_PATH = "pm-core/src/it/java/ExampleIT.java";

    private static DeclarativeBuildSystemAxisB maven() {
        return DeclarativeBuildSystemAxisB.builder()
                .buildSystemId("maven")
                .servedDomainKey("java")
                .classifyGlobs(List.of(
                        new BuildMapRoute("pom.xml", BuildMapRole.CONFIG),
                        new BuildMapRoute("*java/*.java", BuildMapRole.PRODUCTION),
                        new BuildMapRoute("*src/*/java/*.java", BuildMapRole.PRODUCTION),
                        new BuildMapRoute("*src/test/java/*.java", BuildMapRole.TEST),
                        new BuildMapRoute("*src/it/java/*.java", BuildMapRole.TEST)))
                .buildClassOverrides(Map.of(IT_PATH, BuildClass.VERIFY))
                .canonicalCommandTemplates(Map.of(
                        CanonicalBuildVerb.COMPILE, new ArgumentTemplate(List.of("compile")),
                        CanonicalBuildVerb.MODULE_TESTS,
                        new ArgumentTemplate(List.of("verify", "-pl", ArgumentTemplate.MODULE_SLOT))))
                .discoveryCommandTemplates(Map.of("modules",
                        new ArgumentTemplate(List.of("help:evaluate", "-Dexpression=project.modules"))))
                .build();
    }

    @Test
    @DisplayName("a role yields its default build class")
    void roleYieldsItsDefaultBuildClass() {
        var axis = maven();

        assertAll(
                () -> assertEquals(BuildClass.COMPILE,
                        axis.classifyBuildClass(PRODUCTION_PATH, BuildMapRole.PRODUCTION),
                        "A production path compiles"),
                () -> assertEquals(BuildClass.MODULE_TESTS, axis.classifyBuildClass(TEST_PATH, BuildMapRole.TEST),
                        "A test path runs module-tests"),
                () -> assertEquals(BuildClass.VERIFY, axis.classifyBuildClass("pom.xml", BuildMapRole.CONFIG),
                        "A config path verifies"));
    }

    @Test
    @DisplayName("a declared override wins for its exact path")
    void overrideWinsForItsExactPath() {
        var axis = maven();

        assertAll(
                () -> assertEquals(BuildClass.VERIFY, axis.classifyBuildClass(IT_PATH, BuildMapRole.TEST),
                        "The integration test path overrides the default"),
                () -> assertEquals(BuildClass.MODULE_TESTS, axis.classifyBuildClass(TEST_PATH, BuildMapRole.TEST),
                        "A path without an override keeps the default"));
    }

    @Test
    @DisplayName("a role the build map does not know yields none")
    void unknownRoleYieldsNone() {
        assertEquals(BuildClass.NONE, maven().classifyBuildClass("README.adoc", "documentation"),
                "An unknown role requires no build job");
    }

    @Test
    @DisplayName("an unknown role keeps an exact-path override")
    void unknownRoleKeepsAnExactPathOverride() {
        assertEquals(BuildClass.VERIFY, maven().classifyBuildClass(IT_PATH, "documentation"),
                "The exact-path override outranks the unknown role");
    }

    @Test
    @DisplayName("classifyPaths yields the role, the class and the specificity")
    void classifyPathsYieldsTheRoute() {
        var classified = maven().classifyPaths(List.of(PRODUCTION_PATH, TEST_PATH, "pm-core/pom.xml", "README.adoc"));

        assertAll(
                () -> assertEquals(3, classified.size(), "The unmatched path is omitted"),
                () -> assertEquals(new ClassifiedPathRoute(PRODUCTION_PATH, BuildMapRole.PRODUCTION, BuildClass.COMPILE,
                                "*src/*/java/*.java", "*src/*/java/*.java".length()), classified.getFirst(),
                        "The production path carries its route"),
                () -> assertEquals(BuildMapRole.TEST, classified.get(1).role(),
                        "The longer test glob claims the test path"),
                () -> assertEquals(BuildClass.MODULE_TESTS, classified.get(1).buildClass(),
                        "The test path runs module-tests"),
                () -> assertEquals("pom.xml", classified.get(2).glob(),
                        "The bare basename claims the root pom at any depth"),
                () -> assertEquals(BuildClass.VERIFY, classified.get(2).buildClass(),
                        "The root pom verifies"));
    }

    @Test
    @DisplayName("equal glob lengths break by the glob string's order")
    void equalLengthsBreakAlphabetically() {
        var axis = DeclarativeBuildSystemAxisB.builder()
                .buildSystemId("tie")
                .servedDomainKey("tie")
                .classifyGlobs(List.of(
                        new BuildMapRoute("x*", BuildMapRole.PRODUCTION),
                        new BuildMapRoute("*x", BuildMapRole.TEST)))
                .buildClassOverrides(Map.of())
                .canonicalCommandTemplates(Map.of())
                .discoveryCommandTemplates(Map.of())
                .build();

        var classified = axis.classifyPaths(List.of("x")).getFirst();

        assertAll(
                () -> assertEquals("*x", classified.glob(), "The alphabetically first glob claims the path"),
                () -> assertEquals(BuildMapRole.TEST, classified.role(), "The claiming route's role is carried"));
    }

    @Test
    @DisplayName("a recursive route glob is refused")
    void recursiveGlobRefused() {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new BuildMapRoute("**/*.java", BuildMapRole.PRODUCTION), "A recursive glob is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new BuildMapRoute(" ", BuildMapRole.PRODUCTION), "A blank glob is refused"));
    }

    @Test
    @DisplayName("a glob that occurs twice is refused")
    void duplicateGlobRefused() {
        var builder = DeclarativeBuildSystemAxisB.builder()
                .buildSystemId("twice")
                .servedDomainKey("twice")
                .classifyGlobs(List.of(
                        new BuildMapRoute("*.java", BuildMapRole.PRODUCTION),
                        new BuildMapRoute("*.java", BuildMapRole.TEST)))
                .buildClassOverrides(Map.of())
                .canonicalCommandTemplates(Map.of())
                .discoveryCommandTemplates(Map.of());

        assertThrows(IllegalArgumentException.class, builder::build, "A glob that occurs twice is refused");
    }

    @Test
    @DisplayName("a null template value is refused")
    void nullTemplateValueRefused() {
        var templates = new EnumMap<CanonicalBuildVerb, ArgumentTemplate>(CanonicalBuildVerb.class);
        templates.put(CanonicalBuildVerb.COMPILE, null);
        var builder = DeclarativeBuildSystemAxisB.builder()
                .buildSystemId("null")
                .servedDomainKey("null")
                .classifyGlobs(List.of())
                .buildClassOverrides(Map.of())
                .canonicalCommandTemplates(templates)
                .discoveryCommandTemplates(Map.of());

        assertThrows(NullPointerException.class, builder::build, "A null template value is refused");
    }

    @Test
    @DisplayName("a wildcard matches a line terminator in the path")
    void wildcardMatchesALineTerminator() {
        var classified = maven().classifyPaths(List.of("pm-core/src/main/java/Line\nBreak.java"));

        assertEquals("pm-core/src/main/java/Line\nBreak.java", classified.getFirst().path(),
                "A path with a line terminator is claimed");
    }

    @Test
    @DisplayName("the module slot renders and a foreign placeholder is refused")
    void moduleSlotRenders() {
        var template = new ArgumentTemplate(List.of("verify", "-pl", ArgumentTemplate.MODULE_SLOT, "-am"));
        var foreign = List.of("-P{profile}");

        assertAll(
                () -> assertEquals(List.of("verify", "-pl", "pm-core", "-am"), template.render("pm-core"),
                        "The module slot is substituted"),
                () -> assertThrows(IllegalArgumentException.class, () -> new ArgumentTemplate(foreign),
                        "A foreign placeholder is refused"),
                () -> assertEquals(List.of("-Pintegration-tests"),
                        new ArgumentTemplate(List.of("-Pintegration-tests")).render("pm-core"),
                        "A literal profile argument stays literal"));
    }

    @Test
    @DisplayName("the classification calls the shared route precedence rule (structural guard)")
    void callsTheSharedRoutePrecedenceRule() {
        var imported = new ClassFileImporter().importPackages("de.planmarshall.core.domain");
        var axisB = imported.get(DeclarativeBuildSystemAxisB.class);
        var dependsOnSharedRule = axisB.getDirectDependenciesFromSelf().stream()
                .anyMatch(dependency -> RoutePrecedenceRule.class.getName()
                        .equals(dependency.getTargetClass().getName()));

        assertTrue(dependsOnSharedRule, "Axis B calls the shared RoutePrecedenceRule");
    }

    @Test
    @DisplayName("the canonical and discovery templates are carried")
    void templatesAreCarried() {
        var axis = maven();

        assertAll(
                () -> assertEquals(List.of("verify", "-pl", "pm-core"),
                        axis.canonicalCommandTemplates().get(CanonicalBuildVerb.MODULE_TESTS).render("pm-core"),
                        "The canonical template renders the module"),
                () -> assertTrue(axis.discoveryCommandTemplates().containsKey("modules"),
                        "The discovery template is carried"),
                () -> assertEquals(CanonicalBuildVerb.MODULE_TESTS,
                        CanonicalBuildVerb.fromWire("module-tests").orElseThrow(),
                        "The canonical verb reads its wire name"),
                () -> assertEquals(BuildMapRole.CONFIG, BuildMapRole.fromWire("config").orElseThrow(),
                        "The role reads its wire name"),
                () -> assertEquals(BuildClass.NONE, BuildClass.fromWire("none").orElseThrow(),
                        "The build class reads its wire name"));
    }
}
