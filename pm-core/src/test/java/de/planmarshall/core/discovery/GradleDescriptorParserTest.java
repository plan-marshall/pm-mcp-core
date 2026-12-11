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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The Gradle descriptor parser reads the {@code rootProject.name} and the {@code include} lines of a settings file and
 * normalises {@code :a:b} to {@code a/b} (Domain Extensions § Server-Owned Module Discovery, Gradle row). The settings
 * texts are the fixture content, the contract of the parser.
 */
@DisplayName("Gradle descriptor parser")
class GradleDescriptorParserTest {

    private static final String SETTINGS = "settings.gradle.kts";

    private static GradleDescriptorParser.GradleSettings parse(String settings) {
        return GradleDescriptorParser.parse(settings.getBytes(StandardCharsets.UTF_8), SETTINGS);
    }

    @Test
    @DisplayName("reads the root name and the included subprojects")
    void readsIncludes() {
        var settings = parse("""
                rootProject.name = "fixture"
                // a comment names no subproject
                include("app", "lib")
                include ":tools:generator"
                """);

        assertAll(
                () -> assertEquals("fixture", settings.rootProjectName(), "The root project name is read"),
                () -> assertEquals(List.of("app", "lib", "tools/generator"), settings.includedProjects(),
                        "The included subproject paths are normalised"));
    }

    @Test
    @DisplayName("reads Groovy single-quoted includes")
    void readsGroovyIncludes() {
        var settings = parse("include 'app', 'lib'\n");

        assertEquals(List.of("app", "lib"), settings.includedProjects(),
                "The Groovy include list is read in order");
    }

    @Test
    @DisplayName("ignores includeBuild and commented includes")
    void ignoresIncludeBuildAndComments() {
        var settings = parse("""
                includeBuild("../shared")
                /*
                include(":ghost")
                */
                include(":app")
                """);

        assertEquals(List.of("app"), settings.includedProjects(),
                "Neither includeBuild nor a commented include is a subproject");
    }

    @Test
    @DisplayName("reads an include after a URL in a quoted value")
    void readsIncludeAfterUrl() {
        var settings = parse("""
                pluginManagement { repositories { maven { url = uri("https://repo.example.org/releases") } } }
                include(":app")
                """);

        assertEquals(List.of("app"), settings.includedProjects(),
                "The URL comment marker does not hide the include");
    }

    @Test
    @DisplayName("reads a multi-line include call")
    void readsMultiLineInclude() {
        var settings = parse("include(\n  \":api\",\n  \":lib\"\n)\n");

        assertEquals(List.of("api", "lib"), settings.includedProjects(),
                "The multi-line include list is read in order");
    }

    @Test
    @DisplayName("leaves a settings file without a root name empty")
    void leavesMissingRootNameEmpty() {
        var settings = parse("include 'app'\n");

        assertNull(settings.rootProjectName(), "A settings file without root name has none");
    }

    @Test
    @DisplayName("refuses an unbalanced quoted project path")
    void refusesUnbalancedQuote() {
        var settings = "include 'app\n";

        assertThrows(DescriptorParseException.class, () -> parse(settings),
                "An unbalanced quoted path must be refused");
    }
}
