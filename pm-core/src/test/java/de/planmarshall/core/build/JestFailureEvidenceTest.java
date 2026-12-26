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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Whether the Jest parser filed a diagnostic for every failure the log states (Job Runtime § Gate Honesty
 * Verification, item 4).
 * <p>
 * The logs are the contract: one is recorded, the others hold the lines Jest prints, so the tests state them as
 * literals.
 *
 * @since 0.1
 */
@DisplayName("The evidence of every failure of a Jest log")
class JestFailureEvidenceTest {

    private static final String FAILING = """
            FAIL src/a.test.ts
              ● a › fails

                expect(received).toBe(expected)
                at Object.<anonymous> (src/a.test.ts:7:9)

            """;

    private static final String NOT_RUN = """
            FAIL src/b.test.ts
              ● Test suite failed to run

                Cannot find module './b' from 'src/b.test.ts'
                at Resolver._throwModNotFoundError (node_modules/jest-resolve/build/resolver.js:427:11)

            """;

    private static final String CONSOLE = """
              ● Console

                console.log
                  hello
                  at Object.log (src/a.test.ts:3:11)

            """;

    private static final String CONFIGURATION_WARNING = """
            ● Validation Warning:

              Unknown option "noSuchOption" with value true was found.
              This is probably a typing mistake. Fixing it will remove this message.

            """;

    private static String summary(String suites, String tests) {
        return "Test Suites: " + suites + "\nTests:       " + tests + "\nTime:        1.2 s\n";
    }

    private static final String ONE_FAILED = summary("1 failed, 1 total", "1 failed, 2 passed, 3 total");

    static Stream<Arguments> completeLogs() {
        return Stream.of(
                Arguments.of("the recorded log",
                        BuildLogFixtures.read("ported/build/npm-jest", "npm-jest-test-failure.log")),
                Arguments.of("one failing test", FAILING + ONE_FAILED),
                Arguments.of("a suite that failed to run", NOT_RUN + summary("1 failed, 1 total", "0 total")),
                Arguments.of("both", FAILING + NOT_RUN
                        + summary("2 failed, 2 total", "1 failed, 2 passed, 3 total")),
                Arguments.of("a console block", FAILING.replace("  ● a", CONSOLE + "  ● a") + ONE_FAILED),
                Arguments.of("console blocks of two passing suites", "PASS src/b.test.ts\n" + CONSOLE
                        + "PASS src/c.test.ts\n" + CONSOLE.replace("hello", "bye") + FAILING + ONE_FAILED),
                Arguments.of("a console block without a body", FAILING.replace("  ● a", "  ● Console\n  ● a") + ONE_FAILED),
                Arguments.of("a warning about the configuration", CONFIGURATION_WARNING + FAILING + ONE_FAILED),
                Arguments.of("a run that removed snapshots",
                        FAILING + ONE_FAILED + "Snapshots:   1 removed, 2 passed, 2 total\n"),
                Arguments.of("the failures printed again at the end",
                        FAILING + "Summary of all failing tests\n" + FAILING + ONE_FAILED),
                Arguments.of("two packages", FAILING + ONE_FAILED + FAILING.replace("src/a", "lib/c") + ONE_FAILED));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("completeLogs")
    @DisplayName("is there where the filed failing tests and suites are as many as the summary states")
    void everyFailureIsFiledByCount(String name, String log) {
        assertAll(name,
                () -> assertTrue(JestOutputParser.parse(log).everyFailureFiled(), "every stated failure is filed"),
                () -> assertFalse(JestOutputParser.parse(log, true).everyFailureFiled(),
                        "a cut log can have lost a failure"));
    }

    static Stream<Arguments> unprovenLogs() {
        return Stream.of(
                Arguments.of("no summary", FAILING),
                Arguments.of("no failure", summary("1 passed, 1 total", "3 passed, 3 total")),
                Arguments.of("no suite summary", FAILING + "Tests: 1 failed, 2 passed, 3 total\n"),
                Arguments.of("an unreadable test summary", FAILING + summary("1 failed, 1 total", "1 failed")),
                Arguments.of("a suite count too large to read",
                        FAILING + summary("99999999999999999999 failed, 1 total", "1 failed, 2 passed, 3 total")),
                Arguments.of("a failing test more than the blocks",
                        FAILING + summary("1 failed, 1 total", "2 failed, 1 passed, 3 total")),
                Arguments.of("a failing suite more than the blocks",
                        FAILING + summary("2 failed, 2 total", "1 failed, 2 passed, 3 total")),
                Arguments.of("two failing tests that leave one diagnostic",
                        FAILING + FAILING + summary("1 failed, 1 total", "2 failed, 1 passed, 3 total")),
                Arguments.of("a dropped block with another cause", FAILING
                        + FAILING.replace("toBe(expected)", "toEqual(expected)") + ONE_FAILED),
                Arguments.of("a block without a body", FAILING.replace("  ● a", "  ● a › no body\n  ● a") + ONE_FAILED),
                Arguments.of("a failing test without a suite header",
                        FAILING.replace("FAIL src/a.test.ts\n", "") + ONE_FAILED),
                Arguments.of("a missed coverage threshold", FAILING + ONE_FAILED
                        + "Jest: \"global\" coverage threshold for lines (80%) not met: 75%\n"),
                Arguments.of("a teardown that failed", FAILING + ONE_FAILED + "Error: Jest: Got error running"
                        + " globalTeardown - /src/teardown.js, reason: containers did not stop\n"),
                Arguments.of("two failing tests named as a console block",
                        FAILING + (FAILING + FAILING.replace("toBe(expected)", "toEqual(expected)"))
                                .replaceAll("● .*", "● Console")
                                + summary("1 failed, 1 total", "3 failed, 3 total")),
                Arguments.of("an obsolete snapshot", FAILING + summary("1 failed, 1 passed, 2 total",
                        "1 failed, 2 passed, 3 total") + "Snapshots:   1 obsolete, 0 total\n"),
                Arguments.of("a second run that found no test", FAILING + summary("1 failed, 1 passed, 2 total",
                        "1 failed, 2 passed, 3 total") + "No tests found, exiting with code 1\n"),
                Arguments.of("an obsolete snapshot file", FAILING + summary("1 failed, 1 passed, 2 total",
                        "1 failed, 2 passed, 3 total") + "Snapshots:   1 file obsolete, 0 total\n"),
                Arguments.of("a file prettier would change", FAILING + ONE_FAILED + "[warn] src/a.ts\n"
                        + "[warn] Code style issues found in the above file. Run Prettier with --write to fix.\n"),
                Arguments.of("a TypeScript error", FAILING + ONE_FAILED + "src/c.ts(1,2): error TS2322: Type 'a'.\n"),
                Arguments.of("an ESLint summary", FAILING + ONE_FAILED + "✖ 1 problem (1 error, 0 warnings)\n"),
                Arguments.of("an npm error", FAILING + ONE_FAILED + "npm error Test failed. See above for more.\n"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unprovenLogs")
    @DisplayName("is missing where a count, a block or another tool leaves a failure open")
    void unprovenLogIsNotFiledCompletely(String name, String log) {
        assertFalse(JestOutputParser.parse(log).everyFailureFiled(), "a log with an open failure is not complete");
    }

    @Test
    @DisplayName("is never there for TAP and for npm's own error blocks, which state no comparable number")
    void tapAndNpmErrorsAreNeverComplete() {
        assertAll("the two tools without a comparable count",
                () -> assertFalse(TapOutputParser.parse("TAP version 13\nnot ok 1 - adds\n1..1\n# tests 1\n# fail 1\n")
                        .everyFailureFiled(), "a TAP line can be a suite"),
                () -> assertFalse(NpmErrorParser.parse("npm error code E404\nnpm error 404 Not Found\n")
                        .everyFailureFiled(), "npm states no number of errors"));
    }
}
