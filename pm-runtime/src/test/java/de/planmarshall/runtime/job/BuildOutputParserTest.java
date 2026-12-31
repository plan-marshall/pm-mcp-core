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

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.failures;
import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.build.BuildLogText;
import de.planmarshall.core.build.EslintOutputParser;
import de.planmarshall.core.build.TestCounts;
import de.planmarshall.core.build.TypeScriptOutputParser;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.runtime.job.JobEvidence.Exited;
import de.planmarshall.runtime.job.JobEvidence.LogState;
import de.planmarshall.runtime.job.JobEvidence.ParseResult;
import de.planmarshall.runtime.job.OutcomeDerivation.Outcome;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The adapter from the native build parsers to the runner's parser seam: the budget key selects the build system and
 * the log's markers select among the npm tools, the positive success marker of the parsed build is the only evidence of
 * a success, and a log no parser recognises yields nothing. Each case derives the outcome the runner would record, so a
 * green banner, a failure marker and a log without either are checked against the outcome table rather than against the
 * parser alone.
 * <p>
 * Contract literals that stay: the build logs, which are the golden output formats of Maven, Gradle, npm, tsc,
 * ESLint, Jest, TAP and pytest (the Java file and its line inside a Maven log are generated), the build-system part of
 * a budget key, the build systems without a parser, and the outcome rows of the outcome table. The plan, the job id,
 * the budget, the digest, the instant, the verb and module of a budget key and every failing exit code are generated.
 */
@EnableGeneratorController
@DisplayName("BuildOutputParser")
class BuildOutputParserTest {

    private static final BuildOutputParser PARSER = new BuildOutputParser();

    /** Parses a log this repository's reader did not cut: the fixture and the parser, no cut fact. */
    private static JobEvidence.ParseResult uncut(JobRecord job, String output) {
        return PARSER.parse(job, output, false);
    }

    /** The outcome rows of the outcome table: the contract of the derivation. */
    private static final Outcome SUCCEEDED = new Outcome(Fate.SUCCEEDED, 7);
    private static final Outcome INDETERMINATE = new Outcome(Fate.INDETERMINATE, 8);
    private static final Outcome FAILED = new Outcome(Fate.FAILED, 9);
    private static final Outcome FAILED_UNPARSED = new Outcome(Fate.FAILED_UNPARSED, 10);

    private static String maven() {
        return "maven:" + words().next();
    }

    private static String npm() {
        return "npm:" + words().next() + "@" + words().next();
    }

    /** @return a Maven compiler error line over a generated Java file and position */
    private static String mavenError() {
        return "[ERROR] /p/%s.java:[%d,%d] cannot find symbol".formatted(Generators.letterStrings(1, 16).next(),
                Generators.integers(1, 9999).next(), Generators.integers(1, 120).next());
    }

    @Test
    @DisplayName("a disabled build-system record yields nothing")
    void disabledRecordYieldsNothing() {
        var catalogue = """
                {"format_version":1,"records":[
                  {"build_system_id":"maven","served_domain":"maven",
                   "classify_globs":[{"glob":"pom.xml","role":"config","build_class":"verify"}],
                   "wrappers":["mvnw"],"canonical_templates":{"verify":["verify"]},"command_names":{},
                   "discovery_templates":{"modules":["help:all-profiles"]},
                   "discovery":"maven","log_parser":"maven","coverage_parser":"jacoco","enabled":false}
                ],"retired":[]}
                """;
        var records = BuildSystemRecords.parse(catalogue.getBytes(StandardCharsets.UTF_8),
                "build-systems.json", BuildSystemRecords.compiledRegistries());
        var parser = new BuildOutputParser(records);

        var parse = parser.parse(job(JobId.Kind.BUILD, maven()), "[INFO] BUILD SUCCESS\n", false);

        assertEquals(ParseResult.NOTHING, parse, "A disabled record selects no parser");
    }

    @Test
    @DisplayName("a cut Maven log's visible failing count contradicts the success banner")
    void cutMavenLogContradicts() {
        var tail = """
                [WARNING] Tests run: 5, Failures: 2, Errors: 0, Skipped: 0
                [INFO] BUILD SUCCESS
                """;

        var cut = PARSER.parse(job(JobId.Kind.BUILD, maven()), tail, true);
        var whole = PARSER.parse(job(JobId.Kind.BUILD, maven()), tail, false);

        assertAll(
                () -> assertTrue(cut.contradictingEvidence(), "a cut log keeps its visible failing count"),
                () -> assertFalse(whole.contradictingEvidence(), "an uncut tail without a marker is no evidence"));
    }

    @Test
    @DisplayName("the parse result carries the population a cut Maven log and a Jest log derive")
    void parseResultCarriesThePopulation() {
        var cutMaven = PARSER.parse(job(JobId.Kind.BUILD, maven()), """
                [INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
                [INFO] BUILD SUCCESS
                """, true);
        var jest = PARSER.parse(job(JobId.Kind.BUILD, npm()), """
                PASS src/example.test.js
                Tests: 4 passed, 4 total
                """, false);

        assertAll(
                () -> assertInstanceOf(TestCounts.Unmeasured.class, cutMaven.testCounts(),
                        "a cut log's unmeasured population leaves the dispatcher"),
                () -> assertInstanceOf(TestCounts.Measured.class, jest.testCounts(),
                        "a measured population leaves the dispatcher"));
    }

    @Test
    @DisplayName("a Maven BUILD SUCCESS log decides succeeded")
    void mavenSuccess() {
        var parse = uncut(job(JobId.Kind.BUILD, maven()), """
                [INFO] BUILD SUCCESS
                [INFO] Tests run: 3, Failures: 0, Errors: 0, Skipped: 0
                """);

        assertAll(
                () -> assertTrue(parse.successMarker(), "the Maven success marker was found"),
                () -> assertEquals(0, parse.diagnostics(), "a green Maven log files no diagnostic"),
                () -> assertFalse(parse.contradictingEvidence(), "a green Maven log contradicts nothing"),
                () -> assertEquals(SUCCEEDED, outcome(parse, 0), "a green Maven log decides succeeded"));
    }

    @Test
    @DisplayName("a warning beside a green build contradicts nothing")
    void warningBesideAGreenBuild() {
        var parse = uncut(job(JobId.Kind.BUILD, maven()), """
                [WARNING] /p/%s.java:[%d,1] deprecated API
                [INFO] BUILD SUCCESS
                """.formatted(Generators.letterStrings(1, 16).next(), Generators.integers(1, 9999).next()));

        assertAll(
                () -> assertEquals(1, parse.diagnostics(), "the warning was located"),
                () -> assertFalse(parse.contradictingEvidence(), "a warning is not a contradiction"),
                () -> assertEquals(SUCCEEDED, outcome(parse, 0), "a warning beside success still succeeds"));
    }

    @Test
    @DisplayName("a Maven build with a parsed error decides failed")
    void mavenFailure() {
        var parse = uncut(job(JobId.Kind.BUILD, maven()), mavenError() + "\n[INFO] BUILD FAILURE\n");

        assertAll(
                () -> assertEquals(1, parse.diagnostics(), "the compiler error was located"),
                () -> assertTrue(parse.contradictingEvidence(), "the error contradicts a success"),
                () -> assertEquals(FAILED, outcome(parse, failures().next()), "a parsed Maven error decides failed"));
    }

    @Test
    @DisplayName("a Gradle BUILD SUCCESSFUL log decides succeeded")
    void gradleSuccess() {
        var parse = uncut(job(JobId.Kind.BUILD, "gradle:" + words().next()),
                "BUILD SUCCESSFUL in " + Generators.integers(1, 999).next() + "s\n");

        assertEquals(SUCCEEDED, outcome(parse, 0), "a Gradle success log decides succeeded");
    }

    @Test
    @DisplayName("an npm error log decides failed")
    void npmError() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                npm ERR! code E404
                npm ERR! 404 'missing' is not in this registry
                """);

        assertAll(
                () -> assertEquals(1, parse.diagnostics(), "the npm error block was filed once"),
                () -> assertEquals(FAILED, outcome(parse, failures().next()), "an npm error log decides failed"));
    }

    @Test
    @DisplayName("a TypeScript log decides failed")
    void typeScript() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                src/a.ts(1,2): error TS2304: Cannot find name 'x'.
                """);

        assertAll(
                () -> assertEquals(1, parse.diagnostics(), "the tsc error was located"),
                () -> assertEquals(FAILED, outcome(parse, failures().next()), "a TypeScript error decides failed"));
    }

    @Test
    @DisplayName("an ESLint log decides failed")
    void eslint() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                /web/src/a.js
                  1:10  error  Unexpected var  no-var

                ✖ 1 problem (1 error, 0 warnings)
                """);

        assertAll(
                () -> assertEquals(1, parse.diagnostics(), "the ESLint row was located"),
                () -> assertEquals(FAILED, outcome(parse, failures().next()), "an ESLint error decides failed"));
    }

    @Test
    @DisplayName("an ESLint summary alone is contradicting evidence")
    void eslintSummaryAlone() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                /web/src/a.js

                ✖ 1 problem (1 error, 0 warnings)
                """);

        assertAll(
                () -> assertEquals(0, parse.diagnostics(), "no row was placed in the parse result"),
                () -> assertTrue(parse.contradictingEvidence(), "the summary's error contradicts a success"));
    }

    @Test
    @DisplayName("a Jest log decides failed")
    void jest() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                FAIL src/a.test.ts
                  ● adds two numbers
                    expect(received).toBe(expected)

                    at Object.<anonymous> (src/a.test.ts:4:5)

                Tests:       1 failed, 1 total
                """);

        assertAll(
                () -> assertTrue(parse.diagnostics() > 0, "the failed test was located"),
                () -> assertEquals(FAILED, outcome(parse, failures().next()), "a failed Jest test decides failed"));
    }

    @Test
    @DisplayName("a TAP log decides failed")
    void tap() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                TAP version 13
                1..1
                not ok 1 - adds
                  ---
                  message: boom
                  ...
                # tests 1
                # fail 1
                """);

        assertAll(
                () -> assertTrue(parse.diagnostics() > 0, "the failed test was located"),
                () -> assertEquals(FAILED, outcome(parse, failures().next()), "a failed TAP test decides failed"));
    }

    @Test
    @DisplayName("a pyproject failure decides failed and a passed summary decides succeeded")
    void pyproject() {
        var budgetKey = "pyproject:" + words().next();
        var failure = uncut(job(JobId.Kind.BUILD, budgetKey), """
                FAILED tests/test_a.py::test_x - AssertionError: x
                1 failed in 0.10s
                """);
        var success = uncut(job(JobId.Kind.BUILD, budgetKey), "===== 1 passed in 0.10s =====\n");

        assertAll(
                () -> assertEquals(FAILED, outcome(failure, failures().next()), "a pytest failure decides failed"),
                () -> assertTrue(success.successMarker(), "the pytest passed summary is the positive marker"),
                () -> assertEquals(SUCCEEDED, outcome(success, 0), "a pytest passed summary succeeds"));
    }

    @Test
    @DisplayName("a passing Jest run decides succeeded")
    void jestPassingRun() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                PASS src/a.test.ts
                Tests:       5 passed, 5 total
                """);

        assertAll(
                () -> assertTrue(parse.successMarker(), "the Jest passing summary is the marker"),
                () -> assertEquals(SUCCEEDED, outcome(parse, 0), "a passing Jest run decides succeeded"));
    }

    // Recorded: the blocks Jest 30.5.2 printed on 2026-12-28 in a passing run, for a suite that writes to the console,
    // for an option Jest does not know and for a deprecated one.
    @ParameterizedTest(name = "[{index}]")
    @ValueSource(strings = {
            "  ● Console\n\n    console.log\n      hello\n\n      at Object.log (src/a.test.js:1:30)\n\n",
            "● Validation Warning:\n\n  Unknown option \"unknownOption\" with value true was found.\n\n",
            "● Deprecation Warning:\n\n  Option \"testURL\" was replaced.\n\n"})
    @DisplayName("a passing Jest run that writes to the console or warns decides succeeded")
    void jestPassingRunWithABlockThatIsNoFailure(String block) {
        var parse = uncut(job(JobId.Kind.BUILD, "npm:module-tests"), "PASS src/b.test.js\nPASS src/a.test.js\n" + block
                + "Test Suites: 2 passed, 2 total\nTests:       2 passed, 2 total\n");

        assertAll(
                () -> assertEquals(0, parse.diagnostics(), "the block is no finding of the run"),
                () -> assertFalse(parse.contradictingEvidence(), "nothing contradicts the passing summary"),
                () -> assertEquals(SUCCEEDED, outcome(parse, 0), "the passing Jest run decides succeeded"));
    }

    @Test
    @DisplayName("a passing TAP run decides succeeded")
    void tapPassingRun() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                TAP version 13
                1..5
                ok 1 - a
                ok 2 - b
                ok 3 - c
                ok 4 - d
                ok 5 - e
                # tests 5
                # pass 5
                # fail 0
                """);

        assertAll(
                () -> assertTrue(parse.successMarker(), "the TAP passing summary is the marker"),
                () -> assertEquals(SUCCEEDED, outcome(parse, 0), "a passing TAP run decides succeeded"));
    }

    @Test
    @DisplayName("a TAP bailout after a passing summary is no marker")
    void tapBailout() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                TAP version 13
                1..5
                ok 1 - a
                # tests 5
                # pass 5
                # fail 0
                Bail out! database unavailable
                """);

        assertAll(
                () -> assertFalse(parse.successMarker(), "a bailout is no passing summary"),
                () -> assertEquals(INDETERMINATE, outcome(parse, 0), "a bailout keeps a zero exit indeterminate"));
    }

    @Test
    @DisplayName("a failed Jest test suite is no marker")
    void jestFailedSuite() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                PASS src/a.test.ts
                Test Suites: 1 failed, 1 passed, 2 total
                Tests:       3 passed, 3 total
                """);

        assertAll(
                () -> assertFalse(parse.successMarker(), "a failed suite is no passing summary"),
                () -> assertEquals(INDETERMINATE, outcome(parse, 0), "a failed suite keeps a zero exit indeterminate"));
    }

    @Test
    @DisplayName("an unmeasured Jest summary stays indeterminate")
    void jestUnmeasuredSummary() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                PASS src/a.test.ts
                Tests:       7 total
                """);

        assertAll(
                () -> assertFalse(parse.successMarker(), "an unmeasured summary is no marker"),
                () -> assertEquals(INDETERMINATE, outcome(parse, 0), "an unmeasured summary stays indeterminate"));
    }

    @Test
    @DisplayName("a measured TAP zero stays indeterminate")
    void tapZeroCount() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                TAP version 13
                1..0
                # tests 0
                # pass 0
                # fail 0
                # skipped 0
                """);

        assertAll(
                () -> assertFalse(parse.successMarker(), "a measured zero is no marker"),
                () -> assertEquals(INDETERMINATE, outcome(parse, 0), "a measured zero stays indeterminate"));
    }

    @Test
    @DisplayName("an all-skipped Jest run stays indeterminate")
    void jestAllSkipped() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                PASS src/a.test.ts
                Tests:       3 skipped, 3 total
                """);

        assertAll(
                () -> assertFalse(parse.successMarker(), "a skipped-only run is no marker"),
                () -> assertEquals(INDETERMINATE, outcome(parse, 0), "an all-skipped run stays indeterminate"));
    }

    @Test
    @DisplayName("a zero count alone is not a success marker")
    void zeroCountIsNoMarker() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                PASS src/a.test.ts
                Tests:       0 total
                """);

        assertAll(
                () -> assertFalse(parse.successMarker(), "Jest prints no positive success marker"),
                () -> assertEquals(INDETERMINATE, outcome(parse, 0), "a zero count decides indeterminate"));
    }

    @Test
    @DisplayName("a success banner over an error is not a success")
    void successBannerOverAnError() {
        var parse = uncut(job(JobId.Kind.BUILD, maven()), mavenError() + "\n[INFO] BUILD SUCCESS\n");

        assertAll(
                () -> assertTrue(parse.successMarker(), "the success banner is present"),
                () -> assertTrue(parse.contradictingEvidence(), "the error contradicts the banner"),
                () -> assertEquals(INDETERMINATE, outcome(parse, 0), "a contradicted banner is indeterminate"));
    }

    @Test
    @DisplayName("an install completion line decides succeeded instead of nothing")
    void unrecognisedLog() {
        // Changed deliberately: this log read as NOTHING before the install family's completion line
        // became its passing summary (PLAN-V2-127, D2).
        // Moved to the install verb: the completion line is a marker only for an install job (PLAN-V2-138, D5).
        var parse = uncut(job(JobId.Kind.BUILD, "npm:install"), "up to date, audited 5 packages\n");

        assertAll(
                () -> assertTrue(parse.successMarker(), "the install completion line is the marker"),
                () -> assertEquals(SUCCEEDED, outcome(parse, 0), "a clean install decides succeeded"));
    }

    @Test
    @DisplayName("a log no parser recognises still yields nothing")
    void opaqueLog() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), "compiling something\n");

        assertAll(
                () -> assertEquals(ParseResult.NOTHING, parse, "an unrecognised log parses to nothing"),
                () -> assertEquals(INDETERMINATE, outcome(parse, 0), "nothing with exit 0 is indeterminate"),
                () -> assertEquals(FAILED_UNPARSED, outcome(parse, failures().next()),
                        "nothing with a failing exit is unparsed"));
    }

    @Test
    @DisplayName("an npm error log in the current prefix decides failed")
    void npmErrorCurrentPrefix() {
        var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                npm error code E404
                npm error 404  The requested resource 'missing@1' could not be found or you do not have permission to access it.
                """);

        assertAll(
                () -> assertEquals(1, parse.diagnostics(), "the new-prefix error block was filed"),
                () -> assertEquals(FAILED, outcome(parse, failures().next()),
                        "a new-prefix npm error decides failed rather than unparsed"));
    }

    /**
     * A clean {@code tsc} or ESLint run prints only the {@code npm run} banner ({@code > <package>@<version> <script>}
     * and {@code > <command>}), the npm wire format; the package name is generated. Each tool has its own input: its
     * own banner, and the core parser of that tool checked over that log.
     */
    @Test
    @DisplayName("a clean tsc or ESLint log prints no marker, so exit 0 stays indeterminate")
    void cleanSyntaxToolLogs() {
        var tscLog = "> " + words().next() + "@1.0.0 typecheck\n> tsc --noEmit\n\n";
        var eslintLog = "> " + words().next() + "@1.0.0 lint\n> eslint .\n\n";

        var tscParse = uncut(job(JobId.Kind.BUILD, npm()), tscLog);
        var eslintParse = uncut(job(JobId.Kind.BUILD, npm()), eslintLog);

        assertAll(
                () -> assertFalse(TypeScriptOutputParser.parse(tscLog).successMarker(),
                        "the tsc parser reads no marker in the log"),
                () -> assertEquals(ParseResult.NOTHING, tscParse, "a clean tsc run prints no marker"),
                () -> assertEquals(INDETERMINATE, outcome(tscParse, 0), "a clean tsc run stays indeterminate"),
                () -> assertFalse(EslintOutputParser.parse(eslintLog).build().successMarker(),
                        "the ESLint parser reads no marker in the log"),
                () -> assertEquals(ParseResult.NOTHING, eslintParse, "a clean ESLint run prints no marker"),
                () -> assertEquals(INDETERMINATE, outcome(eslintParse, 0), "a clean ESLint run stays indeterminate"));
    }

    // Recorded: the passing lines of ruff 0.17.8 and mypy 2.5.0 on 2026-12-27, and ruff's warning for a tree without a
    // Python file; the verbs are contract literals of the budget key.
    static Stream<Arguments> cleanPythonLogs() {
        return Stream.of(
                Arguments.of("ruff", "All checks passed!\n"),
                Arguments.of("mypy", "Success: no issues found in 1 source file\n"),
                Arguments.of("mypy over several files", "Success: no issues found in 12 source files\n"),
                Arguments.of("both", "All checks passed!\nSuccess: no issues found in 12 source files\n"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cleanPythonLogs")
    @DisplayName("a clean ruff or mypy log is the marker of a Python gate that claims no tests")
    void cleanPythonQualityGate(String tool, String log) {
        var qualityGate = uncut(job(JobId.Kind.BUILD, "pyproject:quality-gate"), log);
        var scoped = uncut(job(JobId.Kind.BUILD, "pyproject:quality-gate@" + words().next()), log);
        var compile = uncut(job(JobId.Kind.BUILD, "pyproject:compile"), log);

        assertAll(tool,
                () -> assertEquals(SUCCEEDED, outcome(qualityGate, 0), "a clean quality gate decides succeeded"),
                () -> assertEquals(SUCCEEDED, outcome(scoped, 0), "a clean gate of one module succeeds"),
                () -> assertEquals(SUCCEEDED, outcome(compile, 0), "a verb that claims no tests succeeds"),
                () -> assertNotEquals(Fate.SUCCEEDED, outcome(qualityGate, 1).fate(),
                        "another exit is no success whatever the line"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("cleanPythonLogs")
    @DisplayName("the clean line in the kept tail of a cut log is no marker: the part cut off is not seen")
    void cleanPythonLineInACutLog(String tool, String log) {
        var job = job(JobId.Kind.BUILD, "pyproject:quality-gate");

        var cut = PARSER.parse(job, log, true);

        assertAll(tool,
                () -> assertFalse(cut.successMarker(), "a cut log has no marker of a clean check"),
                () -> assertNotEquals(Fate.SUCCEEDED, outcome(cut, 0).fate(),
                        "a cut clean log decides no success"));
    }

    static Stream<Arguments> pythonLogsWithAShortenedLine() {
        // Contract: the parsers see BuildLogText.MAX_LINE_LENGTH characters of a line, so the text behind them is lost.
        var blanks = " ".repeat(BuildLogText.MAX_LINE_LENGTH);
        var clean = "All checks passed!\n";
        return Stream.of(
                Arguments.of("a failure behind a line of blanks",
                        blanks + "Fatal Python error: Segmentation fault\n" + clean),
                Arguments.of("a failure behind the clean line itself",
                        "All checks passed!" + blanks + "sh: 1: mypy: not found\n"),
                Arguments.of("a line shortened by one more character before a surrogate pair",
                        blanks.substring(1) + Character.toString(0x1F4A5) + " crashed\n" + clean));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pythonLogsWithAShortenedLine")
    @DisplayName("the clean line is no marker in a log with a line that was shortened: its end is not seen")
    void cleanPythonLineBesideAShortenedLine(String form, String log) {
        var parse = uncut(job(JobId.Kind.BUILD, "pyproject:quality-gate"), log);

        assertAll(form,
                () -> assertFalse(parse.successMarker(), "a shortened line takes the marker away"),
                () -> assertNotEquals(Fate.SUCCEEDED, outcome(parse, 0).fate(),
                        "a log with a shortened line is no success"));
    }

    static Stream<String> testVerbs() {
        return BuildLogParsers.TEST_VERBS.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("testVerbs")
    @DisplayName("a clean ruff or mypy log is no marker of a Python gate that claims tests")
    void cleanPythonLogUnderATestVerb(String verb) {
        var lint = uncut(job(JobId.Kind.BUILD, "pyproject:" + verb),
                "All checks passed!\nSuccess: no issues found in 1 source file\n");
        var tested = uncut(job(JobId.Kind.BUILD, "pyproject:" + verb), "All checks passed!\n===== 1 passed in 0.10s =====\n");
        var skippedAlone = uncut(job(JobId.Kind.BUILD, "pyproject:" + verb), "All checks passed!\n1 skipped in 0.04s\n");

        assertAll(verb,
                () -> assertEquals(INDETERMINATE, outcome(lint, 0), "a gate that claims tests needs pytest's summary"),
                () -> assertEquals(SUCCEEDED, outcome(tested, 0), "pytest's passing summary is the marker as before"),
                () -> assertEquals(INDETERMINATE, outcome(skippedAlone, 0), "a summary without a passed test is none"));
    }

    // Recorded: ruff's warning of 2026-12-27; the count lines and the findings are the contract of the two tools.
    static Stream<Arguments> pythonLogsWithoutAMarker() {
        return Stream.of(
                Arguments.of("ruff found no Python files",
                        "warning: No Python files found under the given path(s)\nAll checks passed!\n"),
                Arguments.of("a count of findings of mypy",
                        "All checks passed!\nFound 2 errors in 2 files (checked 5 source files)\n"),
                Arguments.of("a count of findings of ruff",
                        "Success: no issues found in 1 source file\nFound 1 error.\n"),
                Arguments.of("a count in the form of neither tool",
                        "All checks passed!\nFound 3 errors (1 fixed, 2 remaining).\n"),
                Arguments.of("a tool that did not start beside the passing line of the other",
                        "/usr/bin/python: No module named mypy\nAll checks passed!\n"),
                Arguments.of("an interpreter that died beside a passing line",
                        "Fatal Python error: Segmentation fault\nSuccess: no issues found in 1 source file\n"),
                Arguments.of("an error of ruff itself beside the passing line of mypy",
                        "ruff failed\nSuccess: no issues found in 2 source files\n"),
                Arguments.of("a count line of pytest with an error and no row of it",
                        "===== 1 error in 0.01s =====\nAll checks passed!\n"),
                Arguments.of("a quiet count line of pytest with a failed test",
                        "1 failed, 2 deselected in 0.10s\nSuccess: no issues found in 1 source file\n"),
                Arguments.of("a session of pytest that never printed its count line",
                        "===== test session starts =====\ncollected 1 item\nAll checks passed!\n"),
                Arguments.of("the traceback of a tool that crashed",
                        "Traceback (most recent call last):\nAll checks passed!\n"),
                Arguments.of("a tool the shell did not find", "sh: 1: mypy: not found\nAll checks passed!\n"),
                Arguments.of("a tool another shell did not find",
                        "bash: mypy: command not found\nAll checks passed!\n"),
                Arguments.of("a tool the system killed", "Killed\nAll checks passed!\n"),
                Arguments.of("a tool the shell of a wrapper did not find",
                        "/bin/sh: 1: mypy: not found\nAll checks passed!\n"),
                Arguments.of("a tool make saw killed",
                        "make: *** [Makefile:4: typecheck] Killed\nAll checks passed!\n"),
                Arguments.of("a module of another tool the interpreter did not find",
                        "/usr/bin/python: No module named pylint\nAll checks passed!\n"),
                Arguments.of("a step a wrapper ignored",
                        "make: [Makefile:4: typecheck] Error 127 (ignored)\nAll checks passed!\n"),
                Arguments.of("a warning of ruff beside its passing line",
                        "warning: The top-level linter settings are deprecated\nAll checks passed!\n"),
                Arguments.of("any other line beside the passing line", "ruff 0.17.8\nAll checks passed!\n"),
                Arguments.of("a passing line that goes on", "All checks passed! (cached)\n"),
                Arguments.of("no passing line", "ruff 0.17.8\n"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pythonLogsWithoutAMarker")
    @DisplayName("a Python quality gate without a clean passing line stays indeterminate")
    void pythonQualityGateWithoutAMarker(String name, String log) {
        var parse = uncut(job(JobId.Kind.BUILD, "pyproject:quality-gate"), log);

        assertAll(name,
                () -> assertFalse(parse.successMarker(), "the log holds no passing line that counts"),
                () -> assertEquals(INDETERMINATE, outcome(parse, 0), "exit 0 without a marker is indeterminate"));
    }

    @Test
    @DisplayName("a filed error of mypy beside ruff's passing line decides failed")
    void filedPythonErrorBesideAPassingLine() {
        var parse = uncut(job(JobId.Kind.BUILD, "pyproject:quality-gate"), """
                All checks passed!
                src/main.py:10: error: Incompatible types in assignment
                Found 1 error in 1 file (checked 5 source files)
                """);

        assertAll(
                () -> assertFalse(parse.successMarker(), "a log that files an error has no marker"),
                () -> assertEquals(FAILED, outcome(parse, 1), "the filed error decides failed"));
    }

    // Build systems the runtime knows no parser for: contract literals of the budget key.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"cargo", "make"})
    @DisplayName("a key of an unknown build system yields nothing")
    void unknownBuildSystem(String buildSystem) {
        var parse = uncut(job(JobId.Kind.BUILD, buildSystem + ":" + words().next()), mavenError() + "\n");

        assertEquals(ParseResult.NOTHING, parse, "an unknown build system parses to nothing");
    }

    @Test
    @DisplayName("a job of another kind yields nothing")
    void otherKind() {
        var parse = uncut(job(JobId.Kind.GIT, maven()), "BUILD SUCCESS\n");

        assertEquals(ParseResult.NOTHING, parse, "a git job parses to nothing");
    }

    @Test
    @DisplayName("a speech job's exit 0 is its success marker, also with an empty text")
    void speechJobMarkerIsItsExit() {
        var spoken = uncut(job(JobId.Kind.SPEECH, "speech:transcribe"), words().next() + "\n");
        var silent = uncut(job(JobId.Kind.SPEECH, "speech:transcribe"), " \n");

        assertAll(
                () -> assertTrue(spoken.successMarker(), "Speech output is the success marker"),
                () -> assertEquals(0, spoken.diagnostics(), "Speech output files no diagnostic"),
                () -> assertFalse(spoken.contradictingEvidence(), "Speech output contradicts nothing"),
                () -> assertTrue(silent.successMarker(), "An empty text is an answer, no failure"),
                () -> assertEquals(Fate.SUCCEEDED, outcome(silent, 0).fate(), "Exit 0 without a text succeeded"),
                () -> assertNotEquals(Fate.SUCCEEDED, outcome(spoken, 1).fate(),
                        "Another exit is no success whatever the text"));
    }

    private static Outcome outcome(ParseResult parse, int exitCode) {
        return OutcomeDerivation.derive(new JobEvidence.ProcessEnded(JobId.Kind.BUILD, null,
                new Exited(exitCode), LogState.READABLE, parse, Set.of(), true));
    }

    private static JobRecord job(JobId.Kind kind, String budgetKey) {
        var scope = kind == JobId.Kind.SPEECH ? new Scope(Scope.Type.MACHINE, null)
                : new Scope(Scope.Type.PLAN, RuntimeGenerators.planIds().next());
        var build = kind == JobId.Kind.BUILD || kind == JobId.Kind.PROJECT_SCRIPT;
        return JobRecord.builder().jobId(new JobId(RuntimeGenerators.jobIds(kind).next()))
                .execution(Execution.PROCESS).scope(scope)
                .budgetKey(budgetKey).budgetSeconds(Generators.integers(10, 3600).next())
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .argvDigest(RuntimeGenerators.sha256Digests().next()).status(Status.RUNNING)
                .confinement(Confinement.CONFINED).landlockAbi(Generators.integers(3, 6).next())
                .egress(build ? JobRecord.Egress.UNENFORCED : null)
                .createdAt(Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()))
                .clampedValues(List.of()).build();
    }

    @Nested
    @DisplayName("the npm tool markers")
    class NpmMarkers {

        @Test
        @DisplayName("select the TypeScript scanner from the TS code before the npm error parser")
        void typeScriptBeforeNpmErrors() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                    npm ERR! code ELIFECYCLE
                    npm ERR! code ENOENT
                    src/a.ts(1,2): error TS2304: Cannot find name 'x'.
                    """);

            assertAll(
                    () -> assertEquals(1, parse.diagnostics(), "only the tsc error is filed, not the npm blocks"),
                    () -> assertTrue(parse.contradictingEvidence(), "the tsc error contradicts a success"));
        }

        @Test
        @DisplayName("select the npm parser from a colour-coded log")
        void colourCodedNpmErrors() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                    \u001B[31mnpm ERR!\u001B[39m code E404
                    \u001B[31mnpm ERR!\u001B[39m 404 'missing' is not in this registry
                    """);

            assertAll(
                    () -> assertEquals(1, parse.diagnostics(), "the stripped npm error block is filed"),
                    () -> assertEquals(FAILED, outcome(parse, failures().next()), "a colour-coded npm error fails"));
        }
    }

    /**
     * The install family's completion line is a marker only under an install verb. The verbs {@code install},
     * {@code clean-install} and {@code module-tests} are contract literals of the budget key; the module is generated.
     */
    @Nested
    @DisplayName("the install completion line")
    class InstallVerb {

        @Test
        @DisplayName("is no marker for an unscanned runner after npm ci under a non-install verb")
        void nonInstallVerbGivesNoMarker() {
            var parse = uncut(job(JobId.Kind.BUILD, "npm:module-tests"), """
                    added 12 packages, and audited 13 packages in 2s

                      3 passing (12ms)
                    """);

            assertAll(
                    () -> assertFalse(parse.successMarker(), "an install line is no marker for module-tests"),
                    () -> assertEquals(INDETERMINATE, outcome(parse, 0), "the unscanned runner stays indeterminate"));
        }

        @Test
        @DisplayName("is the marker under the install verb")
        void installVerbGivesMarker() {
            var parse = uncut(job(JobId.Kind.BUILD, "npm:install"), "added 12 packages in 2s\n");

            assertAll(
                    () -> assertTrue(parse.successMarker(), "the install line is the marker of an install"),
                    () -> assertEquals(SUCCEEDED, outcome(parse, 0), "a clean install decides succeeded"));
        }

        @Test
        @DisplayName("is the marker under the clean-install verb with a module")
        void cleanInstallVerbGivesMarker() {
            var parse = uncut(job(JobId.Kind.BUILD, "npm:clean-install@" + words().next()),
                    "added 12 packages in 2s\n");

            assertAll(
                    () -> assertTrue(parse.successMarker(), "the install line is the marker of clean-install"),
                    () -> assertEquals(SUCCEEDED, outcome(parse, 0), "a clean clean-install decides succeeded"));
        }

        @Test
        @DisplayName("keeps the npm error diagnostics under a non-install verb")
        void nonInstallVerbKeepsDiagnostics() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                    npm error code E404
                    npm error 404  'missing@1' is not in this registry.
                    """);

            assertAll(
                    () -> assertEquals(1, parse.diagnostics(), "the npm error block is still filed"),
                    () -> assertEquals(FAILED, outcome(parse, failures().next()), "the npm error still fails"));
        }
    }

    /**
     * The dispatch sees every line cut at the limit, and its multi-line markers lead with horizontal space only, so a
     * blank-line run is never crossed by one repetition. Each case is a fixed log with an asserted result, no clock: a
     * leading {@code \s*} would backtrack over the whole run at every line start of it, and a dispatch that read a whole
     * hostile line would select the tool its tail names.
     * <p>
     * Contract literals that stay: the ESLint, Jest and tsc lines, the golden output formats of those tools.
     */
    @Nested
    @DisplayName("the line bound of the dispatch")
    class DispatchLineBound {

        /** A million lines, every other one blank and every other one horizontal whitespace. */
        private static final String BLANK_RUN = "\n \t\n".repeat(500_000);

        private static final String ESLINT_ROW = "  1:10  error  Unexpected var  no-var";

        @Test
        @DisplayName("an ESLint row after a million blank lines still selects ESLint")
        void eslintRowAfterABlankRun() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), "/web/src/a.js" + BLANK_RUN + ESLINT_ROW + "\n");

            assertAll(
                    () -> assertEquals(1, parse.diagnostics(), "the row after the blank run is filed"),
                    () -> assertEquals(FAILED, outcome(parse, failures().next()), "the ESLint error decides failed"));
        }

        @Test
        @DisplayName("a Jest summary after a million blank lines still selects Jest")
        void jestSummaryAfterABlankRun() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), BLANK_RUN + "Tests:       5 passed, 5 total\n");

            assertAll(
                    () -> assertTrue(parse.successMarker(), "the summary after the blank run is the marker"),
                    () -> assertEquals(SUCCEEDED, outcome(parse, 0), "the passing Jest run decides succeeded"));
        }

        @Test
        @DisplayName("a million blank lines before an opaque line yield nothing")
        void blankRunBeforeAnOpaqueLine() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), BLANK_RUN + "compiling something\n");

            assertEquals(ParseResult.NOTHING, parse, "no marker crosses the blank run");
        }

        @Test
        @DisplayName("a row led by a form feed after a blank line is no ESLint row")
        void formFeedLeadsNoRow() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), "/web/src/a.js\n\n\f" + ESLINT_ROW.strip() + "\n");

            assertEquals(ParseResult.NOTHING, parse, "only horizontal space leads an ESLint row");
        }

        @Test
        @DisplayName("an ESLint row at the limit selects ESLint")
        void eslintRowAtTheLimit() {
            var row = " ".repeat(BuildLogText.MAX_LINE_LENGTH - ESLINT_ROW.length()) + ESLINT_ROW;

            var parse = uncut(job(JobId.Kind.BUILD, npm()), "/web/src/a.js\n" + row + "\n");

            assertEquals(1, parse.diagnostics(), "a row at the limit is dispatched and filed");
        }

        @Test
        @DisplayName("a tsc marker behind the cut selects no parser")
        void typeScriptMarkerBeyondTheLimit() {
            var line = " ".repeat(BuildLogText.MAX_LINE_LENGTH * 32)
                    + "src/a.ts(1,2): error TS2304: Cannot find name 'x'.";

            var parse = uncut(job(JobId.Kind.BUILD, npm()), line + "\n");

            assertEquals(ParseResult.NOTHING, parse, "a marker behind the cut selects no parser");
        }
    }

    /**
     * Every repetition of the ESLint and Jest markers is horizontal space, so a marker never takes the next line's first
     * word: a token that ends its line is no marker. The single-line Jest and ESLint logs of the cases above still select
     * their scanners.
     * <p>
     * Contract literals that stay: the npm, ESLint and Jest lines, the golden output formats of those tools, cut at a
     * line end where the case says so.
     */
    @Nested
    @DisplayName("the markers that stay on one line")
    class MarkersOnOneLine {

        /** An npm E404 block: a scanner selected by a marker that crossed a line end would not file it. */
        private static final String NPM_E404 = """
                npm error code E404
                npm error 404 'missing' is not in this registry
                """;

        @Test
        @DisplayName("a PASS line before an npm error block selects the npm error parser, not Jest")
        void passBeforeNpmErrorSelectsNpm() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), "PASS\n" + NPM_E404);

            assertAll(
                    () -> assertEquals(1, parse.diagnostics(), "the E404 block is filed by the npm parser"),
                    () -> assertEquals(FAILED, outcome(parse, failures().next()), "the npm error decides failed"));
        }

        @Test
        @DisplayName("an ESLint position that ends its line selects no ESLint scan")
        void eslintPositionAtTheLineEnd() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                    /web/src/a.js
                      1:10
                    error  Unexpected var  no-var
                    """ + NPM_E404);

            assertAll(
                    () -> assertEquals(1, parse.diagnostics(), "the npm parser, not ESLint, files the E404"),
                    () -> assertEquals(FAILED, outcome(parse, failures().next()), "the npm error decides failed"));
        }

        @Test
        @DisplayName("an ESLint summary mark that ends its line selects no ESLint scan")
        void eslintSummaryMarkAtTheLineEnd() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                    /web/src/a.js
                    ✖
                    1 problem (1 error, 0 warnings)
                    """ + NPM_E404);

            assertAll(
                    () -> assertEquals(1, parse.diagnostics(), "the npm parser, not ESLint, files the E404"),
                    () -> assertEquals(FAILED, outcome(parse, failures().next()), "the npm error decides failed"));
        }

        @Test
        @DisplayName("a Tests: label that ends its line selects no Jest scan")
        void jestTestsLabelAtTheLineEnd() {
            var parse = uncut(job(JobId.Kind.BUILD, npm()), """
                    Tests:
                    5 passed, 5 total
                    """ + NPM_E404);

            assertAll(
                    () -> assertEquals(1, parse.diagnostics(), "the npm parser, not Jest, files the E404"),
                    () -> assertEquals(FAILED, outcome(parse, failures().next()), "the npm error decides failed"));
        }
    }
}
