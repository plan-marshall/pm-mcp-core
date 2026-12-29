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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The ported tests of {@link EslintOutputParser} (PM-TEST-2): one case per plain-file fixture below
 * {@code ported/build/npm-eslint}, derived by hand from the original's log and its pytest case.
 * <p>
 * The class does not extend {@link ParsedBuildPortedTest} because a parse yields an {@link EslintResult}: the problem
 * summary of the log is a fact beside the parsed build.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("EslintOutputParser")
class EslintOutputParserTest {

    private static final String DIRECTORY = "ported/build/npm-eslint";

    private static final int FIXTURE_FLOOR = 2;

    private static final int ROSTER_CASES = 31;

    static List<BuildLogFixtures.Case> fixtures() {
        return BuildLogFixtures.load(DIRECTORY);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fixtures")
    @DisplayName("parses its fixture as the original's pytest case expects")
    void parsesFixture(BuildLogFixtures.Case fixture) {
        Set<Integer> consumed = new HashSet<>();

        EslintResult result = EslintOutputParser.parse(fixture.log());

        PortedExpectations.eslint(fixture, result, consumed);
        BuildLogFixtures.assertConsumed(fixture, consumed);
    }

    @Test
    @DisplayName("drops a position that does not fit an int")
    void dropsAnUnrepresentablePosition() {
        EslintResult result = EslintOutputParser.parse("""
                ./src/a.ts
                   99999999999999999999:7  error  a message  rule-name
                """);

        assertAll(
                () -> assertEquals(1, result.build().diagnostics().size(), "The row is still filed"),
                () -> assertNull(result.build().diagnostics().getFirst().line(),
                        "An unrepresentable line is absent"));
    }

    @Test
    @DisplayName("reports no problem summary when the summed error counts overflow a long (stylish format)")
    void overflowingErrorSumIsNoSummary() {
        // The Long.MAX_VALUE counts and the log shape are the contract: the error counts wrap to 0.
        String logText = String.join("\n", "✖ 9223372036854775807 problems (9223372036854775807 errors, 0 warnings)",
                "✖ 9223372036854775807 problems (9223372036854775807 errors, 0 warnings)",
                "✖ 2 problems (2 errors, 0 warnings)");

        EslintResult result = EslintOutputParser.parse(logText);

        assertNull(result.problems(), "An overflowed error sum is no problem summary");
    }

    @Test
    @DisplayName("sums two ordinary problem summaries")
    void twoOrdinarySummariesAreSummed() {
        int firstErrors = Generators.integers(0, 1000).next();
        int secondErrors = Generators.integers(0, 1000).next();
        int warnings = Generators.integers(0, 1000).next();
        String logText = String.join("\n",
                "✖ %d problems (%d errors, %d warnings)".formatted(firstErrors + warnings, firstErrors, warnings),
                "✖ %d problems (%d errors, 0 warnings)".formatted(secondErrors, secondErrors));

        EslintResult result = EslintOutputParser.parse(logText);

        assertEquals(new EslintResult.ProblemCounts(firstErrors + secondErrors, warnings), result.problems(),
                "Two ordinary summaries sum their counts");
    }

    @Test
    @DisplayName("holds every fixture the ported and deliberate cases need")
    void populationFloor() {
        List<BuildLogFixtures.Case> fixtures = BuildLogFixtures.load(DIRECTORY);

        assertTrue(fixtures.size() >= FIXTURE_FLOOR, "the directory keeps its fixture population");
        assertTrue(fixtures.stream().anyMatch(BuildLogFixtures.Case::original), "an original-derived fixture exists");
        assertTrue(fixtures.stream().anyMatch(fixture -> !fixture.original()), "a deliberate fixture exists");
    }

    /** Contract: two files as the stylish formatter prints them, with three errors and a warning. */
    private static final String ROWS = """

            /w/src/a.ts
               5:10  error    'x' is defined but never used  no-unused-vars
              18:15  warning  Unexpected any                 @typescript-eslint/no-explicit-any

            /w/src/b.ts
               3:7   error  'y' is defined but never used  no-unused-vars
               8:1   error  Missing return type            @typescript-eslint/explicit-function-return-type

            """;

    private static final String SUMMARY = "✖ 4 problems (3 errors, 1 warning)\n";

    @Test
    @DisplayName("says that every failure is filed where the filed errors are as many as the summary states")
    void everyFailureIsFiledByCount() {
        assertAll("the member of an ESLint parse",
                () -> assertTrue(EslintOutputParser.parse(ROWS + SUMMARY).build().everyFailureFiled(),
                        "three errors are stated and filed"),
                () -> assertTrue(EslintOutputParser.parse(ROWS + SUMMARY + ROWS.replace("/w/", "/v/") + SUMMARY)
                        .build().everyFailureFiled(), "the errors of two runs are added up"),
                () -> assertFalse(EslintOutputParser.parse(ROWS + SUMMARY, true).build().everyFailureFiled(),
                        "a cut log can have lost a failure"),
                () -> assertFalse(EslintOutputParser.parse(ROWS + SUMMARY + ROWS.replace("/w/", "/v/") + SUMMARY, true)
                        .build().everyFailureFiled(), "two runs do not prove a cut log complete"));
    }

    // Recorded: the command lines npm 8.19.4 to 11.21.3 and npm 12.2.3 printed on 2026-12-28, whole and wrapped where
    // the script holds a line break.
    @ParameterizedTest(name = "[{index}]")
    @ValueSource(strings = {
            "\n> web@1.0.0 lint\n> eslint . && tsc --noEmit\n\n",
            "npm notice run web@1.0.0 lint\nnpm notice run eslint . && tsc --noEmit\n",
            "\n> web@1.0.0 lint\n> eslint .   &&\n>  tsc --noEmit\n\n",
            "\n> web@1.0.0 lint\n> npm run eslint && npm run format:check\n\n\n> web@1.0.0 eslint\n> eslint .\n\n"})
    @DisplayName("does not say that every failure is filed where the red ended a chain before its last command")
    void redThatEndedItsChainLeavesTheRestOpen(String commandLines) {
        var build = EslintOutputParser.parse(commandLines + ROWS + SUMMARY).build();

        assertAll(
                () -> assertEquals(4, build.diagnostics().size(), "the findings are filed as before"),
                () -> assertFalse(build.everyFailureFiled(), "what the chain left out can hold a failure"));
    }

    @ParameterizedTest(name = "[{index}]")
    @ValueSource(strings = {
            "\n> web@1.0.0 lint\n> eslint .\n\n",
            "\n> web@1.0.0 lint\n> tsc --noEmit && eslint .\n\n",
            "npm notice run web@1.0.0 lint\nnpm notice run tsc --noEmit && eslint .\n"})
    @DisplayName("says that every failure is filed where ESLint is the only or the last command")
    void redOfTheLastLinkIsFiledCompletely(String commandLines) {
        assertTrue(EslintOutputParser.parse(commandLines + ROWS + SUMMARY).build().everyFailureFiled(),
                "every command before ESLint ended well");
    }

    @Test
    @DisplayName("the recorded log states an error whose row is not read, so not every failure is filed")
    void recordedLogStatesAnUnfiledError() {
        // The row 15:1 of the recorded log has one space before its last word, which is no rule column.
        var recorded = BuildLogFixtures.read(DIRECTORY, "npm-eslint-errors.log");
        var asEslintPrintsIt = recorded.replace("found 4 indent", "found 4  indent");

        assertAll("the recorded log",
                () -> assertFalse(EslintOutputParser.parse(recorded).build().everyFailureFiled(),
                        "six errors are stated and five are filed"),
                () -> assertTrue(EslintOutputParser.parse(asEslintPrintsIt).build().everyFailureFiled(),
                        "with its rule column the sixth error is filed"),
                () -> assertFalse(EslintOutputParser.parse(asEslintPrintsIt, true).build().everyFailureFiled(),
                        "the recorded log can have lost one when cut"));
    }

    // Contract: the lines ESLint and the other tools of the npm family print.
    static Stream<Arguments> unprovenLogs() {
        return Stream.of(
                Arguments.of("no summary", ROWS),
                Arguments.of("a summary without its parts", ROWS + SUMMARY + "✖ 2 problems\n"),
                Arguments.of("a count too large to read", ROWS + "✖ 4 problems (99999999999999999999 errors, 1 warning)\n"),
                Arguments.of("an error more than the rows", ROWS + "✖ 5 problems (4 errors, 1 warning)\n"),
                Arguments.of("warnings alone", "✖ 1 problem (0 errors, 1 warning)\n"),
                Arguments.of("a duplicate row", ROWS.replace("   3:7 ", "   3:7   error  'y' is defined but never used"
                        + "  no-unused-vars\n   3:9 ") + "✖ 5 problems (4 errors, 1 warning)\n"),
                Arguments.of("too many warnings", ROWS + SUMMARY + "ESLint found too many warnings (maximum: 0).\n"),
                Arguments.of("a crash of ESLint", ROWS + SUMMARY + "Oops! Something went wrong! :(\n"),
                Arguments.of("a TypeScript error", ROWS + SUMMARY + "src/c.ts(1,2): error TS2322: Type 'a'.\n"),
                Arguments.of("a Jest suite", ROWS + SUMMARY + "FAIL src/c.test.ts\n"),
                Arguments.of("a TAP plan", ROWS + SUMMARY + "1..4\n"),
                Arguments.of("an npm error", ROWS + SUMMARY + "npm error code ELIFECYCLE\n"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unprovenLogs")
    @DisplayName("does not say that every failure is filed where a count or another tool leaves it open")
    void unprovenLogIsNotFiledCompletely(String name, String log) {
        assertFalse(EslintOutputParser.parse(log).build().everyFailureFiled(), "a log with an open failure is not complete");
    }

    @Test
    @DisplayName("closes the corpus of the original suite in both directions")
    void roster() {
        BuildLogFixtures.assertRoster(DIRECTORY, BuildLogFixtures.load(DIRECTORY), ROSTER_CASES);
    }
}
