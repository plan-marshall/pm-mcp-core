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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * What the parsers that take the cut of a log say of a log file ({@code parse(Path)}): a file the read cut never says
 * that every failure is filed, because the lost head can hold another one (Job Runtime § Gate Honesty Verification,
 * item 4).
 * <p>
 * The logs are the contract: each holds the lines its tool prints for one completely filed red, so the tests state them
 * as literals.
 *
 * @since 0.1
 */
@DisplayName("The log file of a parser that takes the cut")
class CutLogFileTest {

    /** A line no parser reads, repeated until the file is longer than the read takes. */
    private static final String FILLER = "> the build goes on\n";

    static Stream<Arguments> parsers() {
        Function<Path, ParsedBuild> eslint = file -> EslintOutputParser.parse(file).build();
        return Stream.of(
                Arguments.of("Maven", (Function<Path, ParsedBuild>) MavenOutputParser::parse,
                        "[ERROR] /w/src/main/java/p/A.java:[4,7] cannot find symbol\n[INFO] BUILD FAILURE\n"),
                Arguments.of("Gradle", (Function<Path, ParsedBuild>) GradleOutputParser::parse, """
                        > Task :a:compileJava FAILED
                        /w/src/main/java/p/A.java:4: error: cannot find symbol
                        1 error

                        FAILURE: Build failed with an exception.

                        * What went wrong:
                        Execution failed for task ':a:compileJava'.
                        > See the output above.

                        BUILD FAILED in 4s
                        """),
                Arguments.of("TypeScript", (Function<Path, ParsedBuild>) TypeScriptOutputParser::parse,
                        "src/a.ts(1,2): error TS2322: Type 'string' is not assignable to type 'number'.\n"),
                Arguments.of("ESLint", eslint, """

                        /w/src/a.ts
                           5:10  error    'x' is defined but never used  no-unused-vars

                        ✖ 1 problem (1 error, 0 warnings)
                        """),
                Arguments.of("Jest", (Function<Path, ParsedBuild>) JestOutputParser::parse, """
                        FAIL src/a.test.ts
                          ● a › fails

                            expect(received).toBe(expected)
                            at Object.<anonymous> (src/a.test.ts:7:9)

                        Test Suites: 1 failed, 1 total
                        Tests:       1 failed, 2 passed, 3 total
                        """),
                Arguments.of("pyproject", (Function<Path, ParsedBuild>) PyprojectOutputParser::parse, """
                        src/main.py:10: error: Incompatible types in assignment
                        Found 1 error in 1 file (checked 5 source files)
                        """));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    @DisplayName("files every failure of a whole file and never says so of a file the read cut")
    void cutFileNeverSaysThatEveryFailureIsFiled(String name, Function<Path, ParsedBuild> parse, String log,
            @TempDir Path directory) throws IOException {
        var whole = Files.writeString(directory.resolve("whole.log"), log);
        var cut = directory.resolve("cut.log");
        var filler = FILLER.repeat(BuildLogText.MAX_BYTES / FILLER.length() + 1);
        Files.writeString(cut, filler + log, StandardCharsets.UTF_8);

        assertAll(name,
                () -> assertTrue(parse.apply(whole).everyFailureFiled(), "every failure of the whole file is filed"),
                () -> assertFalse(parse.apply(cut).everyFailureFiled(), "the lost head can hold another failure"),
                () -> assertFalse(parse.apply(cut).diagnostics().isEmpty(), "the tail is still parsed"));
    }
}
