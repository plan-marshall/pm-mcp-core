/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.buildsystem.BuildSystemRecords;

/**
 * The build-log parser registry holds the four compiled parsers by id and refuses an unknown id without a default.
 */
@DisplayName("Build-log parser registry")
class BuildLogParsersTest {

    private static final BuildLogParsers PARSERS = BuildLogParsers.compiled();

    @Test
    @DisplayName("the compiled log parser ids are the build-system catalogue's set")
    void compiledLogParserIdsAreTheCatalogueSet() {
        assertEquals(BuildSystemRecords.COMPILED_LOG_PARSERS, BuildLogParsers.compiled().ids(),
                "The log parser ids are the build-system catalogue's set");
    }

    @Test
    @DisplayName("the registry holds the four compiled build-log parsers by id")
    void holdsTheFourCompiledParsersById() {
        assertAll(
                () -> assertEquals(Set.of("maven", "gradle", "npm", "pyproject"), PARSERS.ids(),
                        "The registry ids are the four build systems"),
                () -> assertTrue(PARSERS.find("maven").isPresent(), "The Maven parser is registered"),
                () -> assertTrue(PARSERS.find("npm").isPresent(), "The npm parser family is registered"),
                () -> assertTrue(PARSERS.find("pyproject").isPresent(), "The pyproject parser is registered"));
    }

    @Test
    @DisplayName("an unknown id is absent and never a default parser")
    void unknownIdIsAbsent() {
        assertFalse(PARSERS.find("ant").isPresent(), "An unknown parser id has no default parser");
    }

    @Test
    @DisplayName("an unknown id is refused by its name")
    void unknownIdIsRefusedByName() {
        var refusal = assertThrows(IllegalArgumentException.class, () -> PARSERS.require("ant"),
                "The unknown parser id is refused");

        assertTrue(refusal.getMessage().contains("ant"), "The refusal names the unknown parser id");
    }

    @Test
    @DisplayName("a second parser under the same id is refused")
    void duplicateParserIdIsRefused() {
        var maven = PARSERS.require("maven");
        var duplicate = List.of(maven, maven);

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new BuildLogParsers(duplicate), "A duplicate parser id is refused");

        assertTrue(refusal.getMessage().contains("maven"), "The refusal names the duplicate parser id");
    }

    @Test
    @DisplayName("an ESLint warning row without a summary is no contradicting evidence")
    void eslintRowWithoutSummary() {
        var parse = PARSERS.require("npm").parse("test", "/web/src/a.js\n  1:10  warning  Unexpected var  no-var\n",
                false);

        assertAll(
                () -> assertTrue(parse.isPresent(), "The ESLint row selects the ESLint parser"),
                () -> assertFalse(parse.orElseThrow().contradictingEvidence(),
                        "A warning without a summary contradicts nothing"));
    }

    @Test
    @DisplayName("an ESLint summary with zero errors is no contradicting evidence")
    void eslintSummaryWithZeroErrors() {
        var parse = PARSERS.require("npm").parse("test", "✖ 1 problem (0 errors, 1 warning)\n", false);

        assertAll(
                () -> assertTrue(parse.isPresent(), "The ESLint summary selects the ESLint parser"),
                () -> assertFalse(parse.orElseThrow().contradictingEvidence(),
                        "A summary with zero errors contradicts nothing"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"install", "clean-install", "prepare"})
    @DisplayName("the completion line of npm is the evidence of a verb that installs, and of no other one")
    void completionLineOfAnInstall(String verb) {
        var output = "added 1 package, and audited 2 packages in 83ms\n";

        var installed = PARSERS.require("npm").parse(verb, output, false).orElseThrow();
        var tested = PARSERS.require("npm").parse("module-tests", output, false).orElseThrow();

        assertAll(
                () -> assertTrue(installed.successMarker(), "The install is proven by its completion line"),
                () -> assertFalse(tested.successMarker(), "The line proves no other verb"));
    }

    @Test
    @DisplayName("a clean lint line is no success marker of an e2e gate without a pytest summary")
    void cleanCheckLineNeedsTestsUnderE2e() {
        var lintOnly = PARSERS.require("pyproject").parse("e2e", "All checks passed!\n", false).orElseThrow();
        var withTests = PARSERS.require("pyproject")
                .parse("e2e", "All checks passed!\n=== 2 passed in 0.10s ===\n", false).orElseThrow();

        assertAll("the e2e gate claims tests",
                () -> assertFalse(lintOnly.successMarker(),
                        "a clean check alone is no success marker of e2e"),
                () -> assertTrue(withTests.successMarker(),
                        "a pytest summary with the clean check admits the marker"));
    }

    @Test
    @DisplayName("a measured failing Jest summary contradicts a success without a diagnostic")
    void jestSummaryWithFailingTestsContradicts() {
        var parse = PARSERS.require("npm").parse("test", "Tests: 1 failed, 1 total\n", false);

        assertAll(
                () -> assertTrue(parse.isPresent(), "The Jest summary selects the Jest parser"),
                () -> assertEquals(0, parse.orElseThrow().diagnostics(),
                        "The summary alone files no diagnostic"),
                () -> assertTrue(parse.orElseThrow().contradictingEvidence(),
                        "A measured failing test count contradicts a success"));
    }
}
