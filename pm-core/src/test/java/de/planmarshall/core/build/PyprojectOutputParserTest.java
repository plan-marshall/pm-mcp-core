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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The ported tests of {@link PyprojectOutputParser} (PM-TEST-2): one case per plain-file fixture below
 * {@code ported/build/pyproject}, derived by hand from the original's log and its two pytest suites.
 * <p>
 * Contract: the fixture data is the golden data and is never generated; the {@code crlf}, {@code filter-out} and
 * inline {@code log} directives assemble the parser input from it.
 *
 * @since 0.1
 */
@DisplayName("PyprojectOutputParser")
class PyprojectOutputParserTest extends ParsedBuildPortedTest {

    private static final String DIRECTORY = "ported/build/pyproject";

    private static final int FIXTURE_FLOOR = 21;

    private static final int ROSTER_CASES = 57;

    static List<BuildLogFixtures.Case> fixtures() {
        return BuildLogFixtures.load(DIRECTORY);
    }

    @Test
    @DisplayName("names a collection-error path that carries a space")
    void reportsASpacedPath() {
        String logText = """
                ==================================== ERRORS ====================================
                _ ERROR collecting test/broken module/test_x.py _
                test/broken module/test_x.py:3: in <module>
                    raise ImportError('no such thing')
                E   ImportError: no such thing
                =========================== short test summary info ============================
                ERROR test/broken module/test_x.py
                ========================= 5 passed, 1 error in 2.00s ========================
                """;

        ParsedBuild build = PyprojectOutputParser.parse(logText);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The ERROR line files one diagnostic"),
                () -> assertEquals("test/broken module/test_x.py", build.diagnostics().getFirst().file(),
                        "The whole spaced path is reported"),
                () -> assertEquals(Integer.valueOf(3), build.diagnostics().getFirst().line(),
                        "The deepest frame supplies the line"),
                () -> assertEquals("ImportError: no such thing", build.diagnostics().getFirst().message(),
                        "The gutter supplies the exception line"));
    }

    @Test
    @DisplayName("splits the node id at the first path that ends it")
    void splitsAMessageNamingAPath() {
        String logText = """
                ERROR test/test_alpha.py::test_thing - ValueError: could not import test/test_beta.py::test_other
                ======================== 5 passed, 1 error in 2.00s ========================
                """;

        ParsedBuild build = PyprojectOutputParser.parse(logText);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The ERROR line files one diagnostic"),
                () -> assertEquals("test/test_alpha.py", build.diagnostics().getFirst().file(),
                        "The path ends at the first .py of the line"),
                () -> assertEquals("ValueError: could not import test/test_beta.py::test_other",
                        build.diagnostics().getFirst().message(), "The message keeps its own path"));
    }

    @Test
    @DisplayName("categorises a mypy import failure through the Python table")
    void categorisesAnImportFailure() {
        ParsedBuild build = PyprojectOutputParser.parse("src/app.py:5: error: No module named 'requests'\n");

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The mypy line files one diagnostic"),
                () -> assertEquals(Category.IMPORT_ERROR, build.diagnostics().getFirst().category(),
                        "The Python pattern table names the import failure"));
    }

    @Test
    @DisplayName("reports no test count for a filter that matched nothing")
    void reportsNoCountForAMatchedNothingFilter() {
        ParsedBuild build = PyprojectOutputParser.parse("================ no tests ran in 0.02s ================\n");

        assertAll(
                () -> assertNull(build.testCounts(), "A filter that matched nothing yields no count"),
                () -> assertFalse(build.noTestsRan(), "No positive success marker was printed"),
                () -> assertEquals(BuildStatus.SUCCESS, build.status(), "The log carries no failing diagnostic"));
    }

    @Test
    @DisplayName("reads a stub-file and a column-numbered mypy line")
    void readsTheWiderMypyForms() {
        ParsedBuild build = PyprojectOutputParser.parse("""
                src/types.pyi:12: error: Missing return statement
                src/app.py:12:5: error: Incompatible types in assignment
                """);

        assertAll(
                () -> assertEquals(2, build.diagnostics().size(), "Both mypy forms file one diagnostic"),
                () -> assertEquals("src/types.pyi", build.diagnostics().getFirst().file(),
                        "The stub path is reported"),
                () -> assertEquals(Integer.valueOf(12), build.diagnostics().getFirst().line(),
                        "The stub line is carried"),
                () -> assertEquals("src/app.py", build.diagnostics().get(1).file(),
                        "The column form names its file"),
                () -> assertEquals(BuildStatus.FAILURE, build.status(), "A failing mypy run is red"));
    }

    @Test
    @DisplayName("files a FAILED line whose node id carries a space")
    void filesASpacedFailedId() {
        ParsedBuild build = PyprojectOutputParser.parse("""
                FAILED test/test_api.py::test_case[a b] - AssertionError: boom
                ==================== 1 failed in 0.50s ====================
                """);

        assertAll(
                () -> assertEquals(1, build.diagnostics().size(), "The spaced node id files one diagnostic"),
                () -> assertEquals("test/test_api.py", build.diagnostics().getFirst().file(), "The path is reported"),
                () -> assertEquals("AssertionError: boom", build.diagnostics().getFirst().message(),
                        "The summary tail is the message"));
    }

    @Test
    @DisplayName("an absolute skip path keeps the parse and its module label")
    void anAbsoluteSkipPathKeepsTheParse() {
        String logText = String.join("\n",
                "SKIPPED [1] /abs/test_x.py:3: needs a fixture",
                "SKIPPED [1] tests/test_y.py:7: off",
                "== 1 failed, 2 skipped in 0.42s ==");

        ParsedBuild build = PyprojectOutputParser.parse(logText);

        assertAll("the absolute skip path",
                () -> assertEquals(List.of(new SkippedTest("abs", "/abs/test_x.py:3", "needs a fixture"),
                                new SkippedTest("tests", "tests/test_y.py:7", "off")), build.skippedTests(),
                        "Both skips keep their module labels"),
                () -> assertEquals(0, build.diagnostics().size(), "The short summary files no diagnostic"),
                () -> assertEquals(TestCounts.from(0, 1, 2, null), build.testCounts(),
                        "The short summary still supplies the counts"));
    }

    @Test
    @DisplayName("passing module is not missing when another module fails")
    void passingModuleCoversItselfBesideSiblingFailure() {
        var logText = """
                b/test_b.py::test_ok PASSED
                FAILED a/test_a.py::test_fail - AssertionError: boom
                1 passed, 1 failed in 0.12s
                """;

        var build = PyprojectOutputParser.parse(logText);

        assertEquals(PopulationCheck.Verdict.PASS,
                PopulationCheck.evaluate(build.examinedPopulation(), List.of("a", "b")).verdict(),
                "passing module b is recorded beside a");
    }

    static Stream<Arguments> passingAndQuietVariants() {
        return Stream.of(
                Arguments.of("verbose passing test names its module",
                        "mod_b/test_b.py::test_ok PASSED\n1 passed in 0.04s\n",
                        ExaminedPopulation.of(List.of("mod_b"))),
                Arguments.of("progress line reads first path segment",
                        "tests/unit/test_u.py .. [100%]\n2 passed in 0.04s\n",
                        ExaminedPopulation.of(List.of("tests"))),
                Arguments.of("quiet summary prints no path and stays unknown",
                        "4 passed in 0.09s\n",
                        ExaminedPopulation.Unknown.INSTANCE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("passingAndQuietVariants")
    @DisplayName("verbose or progress passing run names modules while quiet summary stays unknown")
    void verbosePassingRunIsMeasuredAndQuietSummaryRemainsUnknown(String caseName, String logText,
            ExaminedPopulation expected) {
        var build = PyprojectOutputParser.parse(logText);

        assertEquals(expected, build.examinedPopulation(), caseName);
    }

    @Test
    @DisplayName("ruff and mypy findings record module population without claiming tests ran")
    void ruffAndMypyRecordModuleWithoutTestEvidence() {
        var ruffOnly = PyprojectOutputParser.parse("lint_pkg/mod.py:4:1: F401 unused import\n");
        var mypyOnly = PyprojectOutputParser.parse("type_pkg/mod.py:5: error: incompatible type\n");

        assertAll(
                () -> assertEquals(List.of("lint_pkg"),
                        ((ExaminedPopulation.Measured) ruffOnly.examinedPopulation()).modules(),
                        "ruff finding names its module label"),
                () -> assertNull(ruffOnly.testCounts(), "ruff finding alone carries no test count"),
                () -> assertEquals(List.of("type_pkg"),
                        ((ExaminedPopulation.Measured) mypyOnly.examinedPopulation()).modules(),
                        "mypy finding names its module label"),
                () -> assertNull(mypyOnly.testCounts(), "mypy finding alone carries no test count"));
    }

    @Test
    @DisplayName("pytest names top-level segment for tests/unit and shared packages directory")
    void pytestNestedTestsUnitAndSharedPackagesLabels() {
        var logText = """
                tests/unit/test_core.py::test_ok PASSED
                packages/a/test_a.py::test_ok PASSED
                packages/b/test_b.py::test_ok PASSED
                3 passed in 0.08s
                """;

        var build = PyprojectOutputParser.parse(logText);

        assertAll(
                () -> assertEquals(List.of("packages", "tests"),
                        ((ExaminedPopulation.Measured) build.examinedPopulation()).modules(),
                        "pytest reads the first path segment"),
                () -> assertEquals(List.of("src"),
                        PopulationCheck.evaluate(build.examinedPopulation(), List.of("src")).missingModules(),
                        "unmapped src misses tests label"));
    }

    @Test
    @DisplayName("accepts nested brackets in parametrized node IDs and spaces in progress file paths")
    void nestedBracketsAndSpacedProgressPathsRecordModule() {
        var nestedBracket = PyprojectOutputParser.parse("pkg/test_ok.py::test_ok[a [b] c] PASSED [100%]\n");
        var spacedProgress = PyprojectOutputParser.parse("sub dir/test_ok.py . [100%]\n");

        assertAll(
                () -> assertEquals(List.of("pkg"),
                        ((ExaminedPopulation.Measured) nestedBracket.examinedPopulation()).modules(),
                        "nested brackets in pytest param ID still extract module"),
                () -> assertEquals(List.of("sub dir"),
                        ((ExaminedPopulation.Measured) spacedProgress.examinedPopulation()).modules(),
                        "spaced directory progress line extracts first segment"));
    }

    @Test
    @DisplayName("handles long malformed PASSED line linearly and respects PASSED word boundaries")
    void longMalformedPassedLineFailsSoftQuickly() {
        var build = PyprojectOutputParser.parse("pkg/test_ok.py PASSED" + " ".repeat(20_000) + "[not-digits%]\n");
        var prefixedPath = PyprojectOutputParser.parse("PASSED_cases/test_ok.py::test_ok PASSED [100%]\n");
        var spacedPrefixedPath = PyprojectOutputParser.parse("PASSED dir/test_ok.py::test_ok PASSED [100%]\n");
        var leadingFormOnly = PyprojectOutputParser.parse("PASSED dir/test_ok.py::test_ok\n");

        assertAll(
                () -> assertEquals(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                        "long malformed PASSED line yields Unknown"),
                () -> assertEquals(List.of("PASSED_cases"),
                        ((ExaminedPopulation.Measured) prefixedPath.examinedPopulation()).modules(),
                        "PASSED-prefixed directory falls back to trailing verdict"),
                () -> assertEquals(List.of("PASSED dir"),
                        ((ExaminedPopulation.Measured) spacedPrefixedPath.examinedPopulation()).modules(),
                        "PASSED-prefixed spaced directory reads trailing verdict"),
                () -> assertEquals(List.of("dir"),
                        ((ExaminedPopulation.Measured) leadingFormOnly.examinedPopulation()).modules(),
                        "leading PASSED parses path when no trailing verdict"));
    }

    @Override
    ParsedBuild parse(String logText) {
        return PyprojectOutputParser.parse(logText);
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

    /**
     * Recorded: what ruff 0.17.8 printed on 2026-12-27 for {@code python -m ruff check . --output-format=concise}, one
     * form the parser reads a located row from.
     */
    private static final String RUFF_CONCISE = """
            src/main.py:1:1: I001 [*] Import block is un-sorted or un-formatted
            src/main.py:1:8: F401 [*] `os` imported but unused
            src/main.py:2:8: F401 [*] `sys` imported but unused
            tests/test_x.py:8:12: PLR0133 Two constants compared in a comparison, consider replacing `1 == 2`
            Found 4 errors.
            [*] 3 fixable with `--fix`.
            """;

    /** Recorded: the first finding and the count of the same run in ruff's default format. */
    private static final String RUFF_DEFAULT = """
            F401 [*] `os` imported but unused
             --> src/main.py:1:8
              |
            1 | import os
              |        ^^
            2 | import sys
              |
            help: Remove unused import: `os`

            Found 1 error.
            [*] 1 fixable with `--fix`.
            """;

    @Test
    @DisplayName("the concise and default ruff logs leave a located diagnostic for each finding")
    void conciseRuffArgumentsLeaveLocatedFindings() {
        ParsedBuild concise = PyprojectOutputParser.parse(RUFF_CONCISE);
        ParsedBuild byDefault = PyprojectOutputParser.parse(RUFF_DEFAULT);

        assertAll(
                () -> assertEquals(List.of("src/main.py:1", "src/main.py:1", "src/main.py:2", "tests/test_x.py:8"),
                        concise.diagnostics().stream().map(diagnostic -> diagnostic.file() + ":" + diagnostic.line())
                                .toList(),
                        "Each finding names its file and its line"),
                () -> assertTrue(concise.everyFailureFiled(), "The count agrees with the located findings"),
                () -> assertEquals(1, byDefault.diagnostics().size(),
                        "The default format leaves one located finding"),
                () -> assertEquals("src/main.py:1:8", byDefault.diagnostics().getFirst().file() + ":"
                        + byDefault.diagnostics().getFirst().line() + ":" + byDefault.diagnostics().getFirst().column(),
                        "The default finding names its place"),
                () -> assertTrue(byDefault.everyFailureFiled(), "The count agrees with the located finding"));
    }

    @Test
    @DisplayName("the recorded full format of ruff yields the same located findings as the concise one")
    void recordedRuffFullFormatYieldsLocatedFindings() {
        // Contract: the recorded logs of ruff 0.17.8 under recorded/ruff, named by the README beside them.
        ParsedBuild full = PyprojectOutputParser.parse(
                BuildLogFixtures.read("recorded/ruff", "ruff-0.17.8-full.log"));
        ParsedBuild concise = PyprojectOutputParser.parse(
                BuildLogFixtures.read("recorded/ruff", "ruff-0.17.8-concise.log"));

        assertAll("the recorded ruff logs",
                () -> assertEquals(List.of("src/main.py:1", "src/main.py:2", "src/main.py:6", "tests/test_x.py:2"),
                        full.diagnostics().stream().map(diagnostic -> diagnostic.file() + ":" + diagnostic.line())
                                .toList(),
                        "The full form names every file and line"),
                () -> assertEquals(List.of(8, 8, 12, 12),
                        full.diagnostics().stream().map(Diagnostic::column).toList(),
                        "The full form carries every column"),
                () -> assertEquals(concise.diagnostics(), full.diagnostics(),
                        "Both formats file the same diagnostics"),
                () -> assertEquals(concise.examinedPopulation(), full.examinedPopulation(),
                        "Both formats name the same modules"),
                () -> assertTrue(full.everyFailureFiled(), "The full count agrees with the findings"),
                () -> assertEquals(BuildStatus.FAILURE, full.status(), "The recorded red log has failure status"));
    }

    @Test
    @DisplayName("a ruff location without its title names no ruff module")
    void fullRuffDetectionNeedsTitleForModulePopulation() {
        ParsedBuild build = PyprojectOutputParser.parse("""
                 --> mod_b/example.py:1:1
                PASSED mod_a/test_example.py::test_ok
                === 1 passed in 0.01s ===
                """);

        assertAll("the title gates the ruff module",
                () -> assertEquals(List.of(), build.diagnostics(), "A location without a title is no ruff finding"),
                () -> assertEquals(ExaminedPopulation.of(List.of("mod_a")), build.examinedPopulation(),
                        "Only the pytest module is examined"),
                () -> assertFalse(build.everyFailureFiled(), "An unknown title leaves no completeness evidence"));
    }

    @Test
    @DisplayName("the recorded syntax-error logs give a located ruff finding in both forms")
    void recordedSyntaxErrorGivesLocatedFindingInBothForms() {
        // Contract: the recorded logs of ruff 0.17.8 under recorded/ruff, named by the README beside them.
        ParsedBuild full = PyprojectOutputParser.parse(
                BuildLogFixtures.read("recorded/ruff", "ruff-0.17.8-syntax-full.log"));
        ParsedBuild concise = PyprojectOutputParser.parse(
                BuildLogFixtures.read("recorded/ruff", "ruff-0.17.8-syntax-concise.log"));

        assertAll("the recorded syntax-error logs",
                () -> assertEquals(List.of("src/broken.py:1:13"), places(full),
                        "The full form names the file, line and column"),
                () -> assertEquals(List.of("src/broken.py:1:13"), places(concise),
                        "The concise form names the file, line and column"),
                () -> assertTrue(full.diagnostics().getFirst().message().startsWith("invalid-syntax:"),
                        "The full form keeps the title message"),
                () -> assertTrue(concise.diagnostics().getFirst().message().startsWith("invalid-syntax:"),
                        "The concise form keeps the title message"),
                () -> assertTrue(full.everyFailureFiled(), "The syntax count agrees with the finding"),
                () -> assertTrue(concise.everyFailureFiled(), "The concise syntax count agrees with the finding"));
    }

    @Test
    @DisplayName("the recorded preview logs give located findings for rule names, .pyi and pyproject.toml")
    void recordedPreviewRuleNamesGiveLocatedFindingsInBothForms() {
        // Contract: the recorded logs of ruff 0.17.8 under recorded/ruff, named by the README beside them.
        ParsedBuild full = PyprojectOutputParser.parse(
                BuildLogFixtures.read("recorded/ruff", "ruff-0.17.8-preview-full.log"));
        ParsedBuild concise = PyprojectOutputParser.parse(
                BuildLogFixtures.read("recorded/ruff", "ruff-0.17.8-preview-concise.log"));

        assertAll("the recorded preview logs",
                () -> assertEquals(List.of("src/main.py:1:8", "src/types.pyi:1:20", "pyproject.toml:8:1"),
                        places(full), "The full form names the Python, stub and project places"),
                () -> assertEquals(places(full), places(concise),
                        "The concise form names the same places"),
                () -> assertEquals(full.diagnostics(), concise.diagnostics(),
                        "Both forms file the same titled diagnostics"),
                () -> assertTrue(full.everyFailureFiled(), "The full preview count agrees with the findings"),
                () -> assertTrue(concise.everyFailureFiled(), "The concise preview count agrees with the findings"));
    }

    @Test
    @DisplayName("a rule name without a hyphen is read in both forms")
    void ruleNameWithoutHyphenIsRead() {
        ParsedBuild concise = PyprojectOutputParser.parse("""
                src/main.py:1:1: print: `print` found
                src/main.py:2:1: assert: `assert` found
                Found 2 errors.
                """);
        ParsedBuild full = PyprojectOutputParser.parse("""
                print: `print` found
                 --> src/main.py:1:1
                assert: `assert` found
                 --> src/main.py:2:1
                Found 2 errors.
                """);

        assertAll("rule names without a hyphen",
                () -> assertEquals(List.of("src/main.py:1:1", "src/main.py:2:1"), places(concise),
                        "the concise form reads both rule names"),
                () -> assertEquals(places(concise), places(full), "the full form reads the same places"),
                () -> assertTrue(concise.everyFailureFiled(), "the concise count agrees"),
                () -> assertTrue(full.everyFailureFiled(), "the full count agrees"));
    }

    @Test
    @DisplayName("a column-numbered mypy note is never read as a concise ruff row")
    void mypyNoteIsNotARuffRow() {
        ParsedBuild build = PyprojectOutputParser.parse("""
                src/main.py:1:1: error: Incompatible types
                src/main.py:1:1: note: Did you mean to use a different type?
                """);

        assertAll("a mypy note line",
                () -> assertEquals(1, build.diagnostics().size(), "Only the mypy error files a diagnostic"),
                () -> assertEquals("Incompatible types", build.diagnostics().getFirst().message(),
                        "The mypy error keeps its message"));
    }

    @Test
    @DisplayName("a source excerpt line is never read as a concise ruff row")
    void excerptLineIsNeverAConciseRow() {
        ParsedBuild build = PyprojectOutputParser.parse("""
                src/main.py:1:8: F401 [*] `os` imported but unused
                12 | src/main.py:1:8: F401 [*] `os` imported but unused
                Found 1 error.
                """);

        assertAll("the excerpt line",
                () -> assertEquals(List.of("src/main.py:1:8"), places(build),
                        "Only the concise row files a diagnostic"),
                () -> assertTrue(build.everyFailureFiled(), "The count agrees with the one concise row"));
    }

    // Contract: the severity words a linter prints in the place of a rule name; error: in this form is a row of mypy.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"warning", "note", "info", "hint", "help", "fatal"})
    @DisplayName("a severity word in the place of a rule name is no row of ruff in either form")
    void severityWordIsNoRuleName(String word) {
        ParsedBuild concise = PyprojectOutputParser.parse("src/app.py:3:5: " + word + ": deprecated call\n");
        ParsedBuild full = PyprojectOutputParser.parse(word + ": deprecated call\n --> src/app.py:3:5\n");

        assertAll(word,
                () -> assertNothingRead(concise),
                () -> assertNothingRead(full),
                () -> assertFalse(full.everyFailureFiled(), "the unknown title takes the evidence away"));
    }

    @Test
    @DisplayName("the severity word error is a row of mypy and never a title of ruff")
    void errorIsNoRuleName() {
        ParsedBuild concise = PyprojectOutputParser.parse("src/app.py:3:5: error: deprecated call\n");
        ParsedBuild full = PyprojectOutputParser.parse("error: deprecated call\n --> src/app.py:3:5\n");

        assertAll("the word error",
                () -> assertEquals(List.of(Category.TYPE_ERROR),
                        concise.diagnostics().stream().map(Diagnostic::category).toList(),
                        "mypy alone files the concise line"),
                () -> assertNothingRead(full));
    }

    // Contract: how pytest prints a line of an exception, and how ruff prints the changed lines below its help: line.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "E       src/app.py:3:5: F401 `os` imported but unused",
            "E   src/app.py:3:5: unused-import: `os` imported but unused",
            "E       src/app.py:3:5: error: Incompatible types",
            "E       conf/pyproject.toml:3:5: RUF200 Failed to parse",
            "  E   src/app.py:3:5: F401 `os` imported but unused",
            ">       raise AssertionError('src/app.py:3:5: F401 `os` imported but unused')",
            "    message = 'src/app.py:3:5: F401 `os` imported but unused'",
            "/repo/tests/test_lint.py:5: AssertionError: src/app.py:3:5: F401 `os` imported but unused",
            "/repo/tests/test_lint.py:5: AssertionError: src/app.py:3: error: Incompatible types",
            "1 + src/app.py:3:5: F401 `os` imported but unused",
            "2 - src/app.py:3:5: F401 `os` imported but unused",
            "  - src/app.py:3:5: F401 `os` imported but unused",
            "  - src/app.py:3:5: error: Incompatible types",
            "12 + # src/app.py:3:5: print: `print` found",
            " 9 - conf/pyproject.toml:3:5: RUF200 Failed to parse"})
    @DisplayName("a line of a traceback or of a proposed change is no row, whatever it quotes")
    void quotedRowIsNoRow(String line) {
        assertNothingRead(PyprojectOutputParser.parse(line + "\n"));
    }

    // Contract: folders whose names start like the mark of a pytest traceback, which three blanks follow there.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"E package/app.py", "> package/app.py"})
    @DisplayName("a row of a path that starts like a mark of pytest is a row")
    void pathThatStartsLikeAMarkIsARow(String path) {
        ParsedBuild ruff = PyprojectOutputParser.parse(path + ":3:5: F401 `os` imported but unused\n");
        ParsedBuild mypy = PyprojectOutputParser.parse(path + ":3: error: Incompatible types\n");

        assertAll("the path of the row",
                () -> assertEquals(List.of(path), ruff.diagnostics().stream().map(Diagnostic::file).toList(),
                        "the row of ruff is filed under its path"),
                () -> assertEquals(List.of(path), mypy.diagnostics().stream().map(Diagnostic::file).toList(),
                        "the row of mypy is filed under its path"));
    }

    // Contract: the two lines of pytest's short summary, which repeat the start of the exception.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "FAILED tests/test_lint.py::test_clean - AssertionError: src/app.py:3:5: F401 `os` imported",
            "FAILED tests/test_lint.py::test_clean - AssertionError: src/app.py:3: error: Incompatible",
            "ERROR tests/test_lint.py::test_clean - AssertionError: src/app.py:3:5: F401 `os` imported"})
    @DisplayName("a summary line of pytest that quotes a row is the failure of its test alone")
    void summaryLineThatQuotesARowIsNoRow(String line) {
        ParsedBuild build = PyprojectOutputParser.parse(line + "\n1 failed in 0.12s\n");

        assertAll("the quoted row",
                () -> assertEquals(List.of("tests/test_lint.py"),
                        build.diagnostics().stream().map(Diagnostic::file).toList(),
                        "pytest's own failure is the one diagnostic"),
                () -> assertEquals(ExaminedPopulation.of(List.of("tests")), build.examinedPopulation(),
                        "the folder of the test is the one module"));
    }

    // Contract: the banners of pytest for a run that ended before its last test.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "!!!!!!!!!!!!!!!!!!!! Interrupted: 1 error during collection !!!!!!!!!!!!!!!!!!!!",
            "!!!!!!!!!!!!!!!!!!!!!!!!!! stopping after 1 failures !!!!!!!!!!!!!!!!!!!!!!!!!!!"})
    @DisplayName("a pytest run that says it ended early stopped early, and one without that banner did not")
    void pytestBannerOfAnEarlyEndIsRead(String banner) {
        var summary = "ERROR test/test_api.py\n" + banner + "\n1 error in 0.12s\n";

        assertAll("the early end",
                () -> assertTrue(PyprojectOutputParser.parse(summary).mayHaveStoppedEarly(),
                        "the banner says that tests did not run"),
                () -> assertFalse(PyprojectOutputParser.parse(summary.replace(banner + "\n", ""))
                        .mayHaveStoppedEarly(), "a run without the banner ran to its end"));
    }

    private static void assertNothingRead(ParsedBuild build) {
        assertAll("a log without a row",
                () -> assertEquals(List.of(), build.diagnostics(), "the line files no diagnostic"),
                () -> assertSame(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                        "the line names no examined module"));
    }

    @Test
    @DisplayName("a full-form place whose title the parser does not know takes completeness away")
    void unknownPlaceTitleDropsCompleteness() {
        ParsedBuild build = PyprojectOutputParser.parse("""
                F401 [*] `os` imported but unused
                 --> src/main.py:1:8
                  |
                1 | import os
                mystery title here
                 --> src/other.py:2:1
                  |
                2 | import sys
                Found 1 error.
                """);

        assertAll("an unknown place title",
                () -> assertEquals(List.of("src/main.py:1:8"), places(build),
                        "Only the known title files a diagnostic"),
                () -> assertFalse(build.everyFailureFiled(),
                        "The unknown place leaves no completeness evidence"));
    }

    private static List<String> places(ParsedBuild build) {
        return build.diagnostics().stream()
                .map(diagnostic -> diagnostic.file() + ":" + diagnostic.line() + ":" + diagnostic.column())
                .toList();
    }
}
