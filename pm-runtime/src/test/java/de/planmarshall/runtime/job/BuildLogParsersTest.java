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

import de.planmarshall.core.build.Category;
import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.core.build.Severity;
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
    @DisplayName("each parser recognises its own test-count summary diagnostic")
    void parserRecognisesTestCountSummary() {
        var maven = PARSERS.require("maven");
        var gradle = PARSERS.require("gradle");
        var npm = PARSERS.require("npm");
        var pyproject = PARSERS.require("pyproject");

        assertAll("test-count summaries",
                () -> assertTrue(maven.isTestCountSummary(summary(
                                "Tests run: 5, Failures: 1, Errors: 0, Skipped: 0")),
                        "the Maven summary is recognised"),
                () -> assertTrue(gradle.isTestCountSummary(summary("5 tests completed, 2 failed")),
                        "the Gradle summary is recognised"),
                () -> assertTrue(npm.isTestCountSummary(summary("Tests: 1 failed, 2 total")),
                        "the npm summary is recognised"),
                () -> assertTrue(pyproject.isTestCountSummary(summary("1 failed in 2.00s")),
                        "the pytest summary is recognised"),
                () -> assertTrue(pyproject.isTestCountSummary(summary("2 passed, 1 warning in 0.12s")),
                        "a combined pytest summary is recognised"),
                () -> assertTrue(pyproject.isTestCountSummary(summary("1 failed in 120.00s (0:02:00)")),
                        "a parenthesized pytest duration is recognised"),
                () -> assertTrue(pyproject.isTestCountSummary(summary("no tests ran in 0.01s")),
                        "a no-tests pytest summary is recognised"),
                () -> assertFalse(pyproject.isTestCountSummary(summary(
                                "Connection pool exhausted: 1 failed acquisition in 2s")),
                        "prose mentioning a pytest count is no summary"),
                () -> assertFalse(gradle.isTestCountSummary(new Diagnostic("A.java", 1, null,
                                "5 tests completed, 2 failed", Category.TEST_FAILURE, Severity.ERROR, null)),
                        "a located diagnostic is not a summary"));
    }

    private static Diagnostic summary(String message) {
        return new Diagnostic(null, null, null, message, Category.TEST_FAILURE, Severity.ERROR, null);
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
