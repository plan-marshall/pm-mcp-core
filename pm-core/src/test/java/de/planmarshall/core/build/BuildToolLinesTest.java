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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The closed list of the lines a build tool prints itself (Job Runtime § Gate Honesty Verification, item 4): the forms
 * whose run time takes no part in the fingerprint.
 * <p>
 * The lines are the contract: each is the output format of Maven with surefire or of Gradle, so the tests state them as
 * literals. The forms recorded below {@code ported/build} are marked as recorded; the others are the forms of older or
 * newer versions of the tools.
 *
 * @since 0.1
 */
@DisplayName("The lines a build tool prints itself")
class BuildToolLinesTest {

    private static Diagnostic testFailure(String message) {
        return new Diagnostic(null, null, null, message, Category.TEST_FAILURE, Severity.ERROR, null);
    }

    @Nested
    @DisplayName("the run time of a closed form")
    class RunTime {

        /** Contract: the count part of a Maven count line, which the cases below name by {@code COUNTS}. */
        private static final String COUNTS = "Tests run: 3, Failures: 1, Errors: 1, Skipped: 0";

        private static final String COUNTS_MARK = "COUNTS";

        // Contract: the line as the tool prints it, and the line the fingerprint reads in its place.
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', textBlock = """
                p.BTest.fails -- Time elapsed: 0.012 s <<< FAILURE! | p.BTest.fails -- Time elapsed: <<< FAILURE!
                p.BTest.breaks -- Time elapsed: 3 s <<< ERROR! | p.BTest.breaks -- Time elapsed: <<< ERROR!
                fails(p.BTest) Time elapsed: 0.05 sec <<< FAILURE! | fails(p.BTest) Time elapsed: <<< FAILURE!
                p.BTest.fails -- Time elapsed: 1,204.5 s <<< FAILURE! | p.BTest.fails -- Time elapsed: <<< FAILURE!
                COUNTS, Time elapsed: 0.031 s <<< FAILURE! -- in p.BTest | COUNTS, Time elapsed: <<< FAILURE! -- in p.BTest
                COUNTS, Time elapsed: 0.05 sec <<< ERROR! - in p.BTest | COUNTS, Time elapsed: <<< ERROR! - in p.BTest
                COUNTS, Time elapsed: 1.5 s -- in p.BTest | COUNTS, Time elapsed: -- in p.BTest
                COUNTS, Time elapsed: 7 s | COUNTS, Time elapsed:
                COUNTS, Flakes: 1, Time elapsed: 2.25 s <<< FAILURE! | COUNTS, Flakes: 1, Time elapsed: <<< FAILURE!
                BUILD FAILED in 15s | BUILD FAILED in
                BUILD FAILED in 504ms | BUILD FAILED in
                BUILD FAILED in 1m 12s | BUILD FAILED in
                BUILD FAILED in 2h 1m 12s | BUILD FAILED in
                """)
        @DisplayName("is left out of a line of the closed list")
        void closedFormLosesItsRunTime(String line, String withoutRunTime) {
            assertEquals(withoutRunTime.replace(COUNTS_MARK, COUNTS),
                    BuildToolLines.withoutRunTime(line.replace(COUNTS_MARK, COUNTS)),
                    "the run time is left out of the line");
        }

        // Contract: lines that hold a run time or a number and are none of the closed forms.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "BTest.fails:10 expected: <Time elapsed: 5 s> but was: <Time elapsed: 6 s>",
                "BTest.waits:21 the job reported Time elapsed: 5 s <<< FAILURE! before it ended",
                "Time elapsed: 5 s <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: soon s <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: 5 min <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: 5 seconds <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: 5. s <<< FAILURE!",
                "probe.b.BTest.fails -- Time elapsed: 5 s",
                "probe.b.BTest.fails -- Time elapsed: 5 s <<< FAILURE! <<< FAILURE!",
                "Tests run: 1, Failures: 1, Errors: 0, Time elapsed: 0.031 s",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0 and Time elapsed: 0.031 s",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s in probe.b.BTest",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s <<< FAILURE! probe.b.BTest",
                "Tests run: 1, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s -- in ",
                "Tests run: 1234567890, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s",
                "Tests run: many, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: 0.031 s",
                "Tests run: 5, Failures: 1, Errors: 0, Skipped: 0",
                "BUILD FAILED",
                "BUILD FAILED in",
                "BUILD FAILED in 15 seconds",
                "BUILD FAILED in s",
                "BUILD FAILED in 15s with 2 failures",
                "BUILD FAILED into 15s",
                "E501 Line too long (120 > 88)",
                "5 tests completed, 2 failed"})
        @DisplayName("stays in every other line, and so does every other number")
        void otherLineIsUnchanged(String line) {
            assertEquals(line, BuildToolLines.withoutRunTime(line), "a line of no closed form is unchanged");
        }
    }

    @Nested
    @DisplayName("the recorded outputs of the other parser families")
    class OtherFamilies {

        /** Contract: the fixture directories of the families that are neither Maven nor Gradle. */
        private static final List<String> DIRECTORIES = List.of("ported/build/pyproject", "ported/build/npm-jest",
                "ported/build/npm-tap", "ported/build/npm-eslint", "ported/build/npm-typescript",
                "ported/build/npm-errors");

        private static List<String> filedMessages(String directory) {
            return BuildLogFixtures.load(directory).stream()
                    .flatMap(fixture -> fixture.of("diagnostic").stream())
                    .map(expectation -> expectation.split(6).get(5))
                    .toList();
        }

        @Test
        @DisplayName("hold no line with a run time of a closed form and no count that is read")
        void noOtherFamilyFilesARunTimeOrACount() {
            for (String directory : DIRECTORIES) {
                var messages = filedMessages(directory);
                assertFalse(messages.isEmpty(), "the family has recorded diagnostics");
                for (String message : messages) {
                    var diagnostic = testFailure(message);
                    assertAll(directory + ": " + message,
                            () -> assertEquals(FailureFingerprint.normalize(message),
                                    BuildToolLines.withoutRunTime(FailureFingerprint.normalize(message)),
                                    "the fingerprint reads the whole line"),
                            () -> assertTrue(TestCountSummaries.counts(diagnostic).isEmpty(),
                                    "the line is no summary whose count is read"));
                }
            }
        }
    }
}
