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

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * The ported tests of {@link TypeScriptOutputParser} (PM-TEST-2): one case per plain-file fixture below
 * {@code ported/build/npm-typescript}, derived by hand from the original's log and its pytest case.
 * <p>
 * Contract: the fixture data is the golden data and is never generated; the {@code crlf}, {@code filter-out} and
 * inline {@code log} directives assemble the parser input from it.
 *
 * @since 0.1
 */
@DisplayName("TypeScriptOutputParser")
class TypeScriptOutputParserTest extends ParsedBuildPortedTest {

    private static final String DIRECTORY = "ported/build/npm-typescript";

    private static final int FIXTURE_FLOOR = 3;

    private static final int ROSTER_CASES = 31;

    static List<BuildLogFixtures.Case> fixtures() {
        return BuildLogFixtures.load(DIRECTORY);
    }

    @Test
    @DisplayName("reads the colon-separated form when it is the only form present")
    void readsColonSeparatedForm() {
        ParsedBuild build = TypeScriptOutputParser.parse(
                "src/b.ts:9:4 - error TS2339: Property 'x' does not exist on type 'Y'.\n");

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The colon form files one diagnostic"),
                () -> assertEquals(Category.COMPILATION_ERROR, build.diagnostics().getFirst().category(),
                        "The diagnostic is a compilation error"),
                () -> assertEquals("src/b.ts", build.diagnostics().getFirst().file(), "The file precedes the line"),
                () -> assertEquals(Integer.valueOf(9), build.diagnostics().getFirst().line(),
                        "The line number of the diagnostic is carried"),
                () -> assertEquals(Integer.valueOf(4), build.diagnostics().getFirst().column(), "The column is carried"),
                () -> assertEquals("TS2339: Property 'x' does not exist on type 'Y'.",
                        build.diagnostics().getFirst().message(), "The code prefixes the message"));
    }

    @Test
    @DisplayName("drops a position that does not fit an int")
    void dropsAnUnrepresentablePosition() {
        ParsedBuild build = TypeScriptOutputParser.parse(
                "src/a.ts(99999999999999999999,7): error TS2322: Type 'string' is not assignable to type 'number'.\n");

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The diagnostic is still filed"),
                () -> assertEquals("src/a.ts", build.diagnostics().getFirst().file(),
                        "The file is kept when the position is dropped"),
                () -> assertNull(build.diagnostics().getFirst().line(), "An unrepresentable line is absent"),
                () -> assertNull(build.diagnostics().getFirst().column(), "The column follows its line"));
    }

    private static final String FIRST = "src/a.ts(1,2): error TS2322: Type 'string' is not assignable to type 'number'.\n";

    private static final String SECOND = "src/b.ts:9:4 - error TS2339: Property 'x' does not exist on type 'Y'.\n";

    @Test
    @DisplayName("says that every failure is filed where each error line is filed and the count lines agree")
    void everyFailureIsFiledByCount() {
        // Contract: the count lines tsc prints at the end of a run and in its watch mode.
        assertAll("the member of a TypeScript parse",
                () -> assertTrue(TypeScriptOutputParser.parse(BuildLogFixtures.read(DIRECTORY,
                        "npm-typescript-error-real.log")).everyFailureFiled(), "the recorded log files its three errors"),
                () -> assertTrue(TypeScriptOutputParser.parse(FIRST + SECOND).everyFailureFiled(),
                        "a run without a count line files each line"),
                () -> assertTrue(TypeScriptOutputParser.parse(FIRST + "Found 1 error in src/a.ts:1\n" + SECOND
                                + "Found 1 error. Watching for file changes.\n").everyFailureFiled(),
                        "each count line counts the errors above it"),
                () -> assertFalse(TypeScriptOutputParser.parse(FIRST + SECOND, true).everyFailureFiled(),
                        "a cut log can have lost a failure"),
                () -> assertFalse(TypeScriptOutputParser.parse(BuildLogFixtures.read(DIRECTORY,
                                "npm-typescript-error-real.log"), true).everyFailureFiled(),
                        "the recorded log can have lost one when cut"),
                () -> assertFalse(TypeScriptOutputParser.parse(FIRST + "Found 1 error in src/a.ts:1\n" + SECOND
                                + "Found 1 error. Watching for file changes.\n", true).everyFailureFiled(),
                        "count lines do not prove a cut log complete"));
    }

    // Contract: the command line npm prints before it runs the script.
    @Test
    @DisplayName("says that every failure is filed where tsc is the last command of its chain, and not before that")
    void aChainIsReadByItsLastCommand() {
        assertAll("the member of a TypeScript parse behind a chain",
                () -> assertTrue(TypeScriptOutputParser.parse("\n> web@1.0.0 lint\n> eslint . && tsc --noEmit\n\n"
                        + FIRST).everyFailureFiled(), "ESLint ended well before tsc ran"),
                () -> assertFalse(TypeScriptOutputParser.parse("\n> web@1.0.0 lint\n> tsc --noEmit && eslint .\n\n"
                        + FIRST).everyFailureFiled(), "ESLint did not run behind the red of tsc"));
    }

    // Contract: the lines tsc and the other tools of the npm family print.
    static Stream<Arguments> unprovenLogs() {
        return Stream.of(
                Arguments.of("no error", "Found 0 errors.\n"),
                Arguments.of("an error without a file", FIRST + "error TS5023: Unknown compiler option 'x'.\n"),
                Arguments.of("an error more than the lines", FIRST + "Found 2 errors in 2 files.\n"),
                Arguments.of("an error less than the lines", FIRST + SECOND + "Found 1 error in src/b.ts:9\n"),
                Arguments.of("a count too large to read", FIRST + "Found 99999999999999999999 errors in 2 files.\n"),
                Arguments.of("a duplicate error", FIRST + FIRST + "Found 2 errors in 1 file.\n"),
                Arguments.of("an ESLint summary", FIRST + "✖ 1 problem (1 error, 0 warnings)\n"),
                Arguments.of("a Jest summary", FIRST + "Tests: 1 failed, 1 total\n"),
                Arguments.of("an npm error", FIRST + "npm ERR! code ELIFECYCLE\n"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unprovenLogs")
    @DisplayName("does not say that every failure is filed where a line, a count or another tool leaves it open")
    void unprovenLogIsNotFiledCompletely(String name, String log) {
        assertFalse(TypeScriptOutputParser.parse(log).everyFailureFiled(), "a log with an open failure is not complete");
    }

    @Override
    ParsedBuild parse(String logText) {
        return TypeScriptOutputParser.parse(logText);
    }

    @Override
    String directory() {
        return DIRECTORY;
    }

    @Override
    int fixtureFloor() {
        return FIXTURE_FLOOR;
    }

    @Override
    int rosterCases() {
        return ROSTER_CASES;
    }
}
