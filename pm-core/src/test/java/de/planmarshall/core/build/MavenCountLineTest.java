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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The count part of a Maven {@code Tests run:} line. The labels and their order are the contract, surefire's output
 * format; the counts are generated.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("The count part of a Maven count line")
class MavenCountLineTest {

    @Test
    @DisplayName("the failing count is the failures and the errors, and the part ends after the skipped count")
    void failingCountIsFailuresAndErrors() {
        int failures = Generators.integers(0, 500).next();
        int errors = Generators.integers(0, 500).next();
        var counts = "Tests run: " + Generators.integers(1000, 9000).next() + ", Failures: " + failures + ", Errors: "
                + errors + ", Skipped: " + Generators.integers(0, 500).next();

        var line = MavenCountLine.parse(counts + ", Time elapsed: 0.031 s").orElseThrow();

        assertAll("the count part",
                () -> assertEquals(failures + errors, line.failing(), "failures and errors are the failing count"),
                () -> assertEquals(counts.length(), line.end(), "the part ends after the skipped count"));
    }

    @Test
    @DisplayName("a flakes count belongs to the count part and is no failing test")
    void flakesBelongToTheCountPart() {
        var counts = "Tests run: 4, Failures: 1, Errors: 0, Skipped: 0, Flakes: " + Generators.integers(1, 9).next();

        var line = MavenCountLine.parse(counts).orElseThrow();

        assertAll("the count part with flakes",
                () -> assertEquals(1, line.failing(), "a flake is no failing test"),
                () -> assertEquals(counts.length(), line.end(), "the part ends after the flakes count"));
    }

    // Contract: lines that do not start with the four counts in surefire's order.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "Tests run: 4",
            "Tests run: 4, Failures: 1, Errors: 0",
            "Tests run: 4, Errors: 0, Failures: 1, Skipped: 0",
            "Tests run: , Failures: 1, Errors: 0, Skipped: 0",
            "Tests run: 4, Failures: one, Errors: 0, Skipped: 0",
            "Tests run: 4, Failures: 1234567890, Errors: 0, Skipped: 0",
            "Tests run:4, Failures: 1, Errors: 0, Skipped: 0",
            "tests run: 4, Failures: 1, Errors: 0, Skipped: 0",
            ""})
    @DisplayName("a line without the four readable counts is not read")
    void incompleteCountsAreNotRead(String message) {
        assertTrue(MavenCountLine.parse(message).isEmpty(), "the line holds no readable count part");
    }
}
