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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Whether the pyproject parser filed a diagnostic for every failure the log states (Job Runtime § Gate Honesty
 * Verification, item 4).
 * <p>
 * The logs are the contract: they hold the lines pytest, mypy and ruff print, so the tests state them as literals.
 *
 * @since 0.1
 */
@DisplayName("The evidence of every failure of a pyproject log")
class PythonFailureEvidenceTest {

    private static final String MYPY = """
            src/main.py:10: error: Incompatible types in assignment
            src/utils.py:25: error: Missing return statement
            """;

    private static final String MYPY_COUNT = "Found 2 errors in 2 files (checked 5 source files)\n";

    private static final String RUFF = "src/main.py:15:1: E501 Line too long (120 > 88)\n";

    private static final String RUFF_COUNT = "Found 1 error.\n";

    private static final String SESSION = "============ test session starts ============\n";

    private static final String PYTEST = """
            FAILED test/test_main.py::test_foo - assert False
            ERROR test/test_api.py::test_bar - RuntimeError: fixture blew up
            """;

    private static final String PYTEST_COUNT = "======= 1 failed, 5 passed, 1 error in 2.10s =======\n";

    private static final String MESSAGE_LIKE_A_COUNT = """
            ============ test session starts ============
            E   RuntimeError: request failed in 3.0s
            FAILED test/test_main.py::test_retry - RuntimeError: request failed in 3.0s
            ======= 1 failed in 3.10s =======
            """;

    private static final String MESSAGE_LIKE_A_BANNER = """
            ============ test session starts ============
            FAILED test/test_main.py::test_banner - AssertionError: no test session starts banner
            ======= 1 failed in 0.01s =======
            """;

    /** The banner of a test that runs pytest itself, in its captured output, as the banner of a session that broke off. */
    private static final String CAPTURED_BANNER = """
            ============ test session starts ============
            ------------- Captured stdout call -------------
            ============ test session starts ============
            FAILED test/test_main.py::test_banner - assert False
            ======= 1 failed in 0.01s =======
            """;

    private static final String STOPPED_COLLECTION = """
            ERROR test/test_api.py
            !!!!!!! Interrupted: 1 error during collection !!!!!!!
            1 error in 0.12s
            """;

    private static final String STOPPED_AT_THE_FIRST = """
            FAILED test/test_main.py::test_foo - assert 0
            !!!!!!! stopping after 1 failures !!!!!!!
            1 failed in 0.12s
            """;

    private static final String STOPPED_WORKERS = """
            FAILED test/test_main.py::test_foo - assert 0
            !!!!!!! xdist.dsession.Interrupted: stopping after 1 failures !!!!!!!
            1 failed in 0.12s
            """;

    /** Recorded: the end of {@code pytest -x -n 2} of pytest 9.2.0 with pytest-xdist 3.9.0 on 2026-12-27. */
    private static final String STOPPED_WORKERS_RECORDED = """
            FAILED tests/test_x.py::test_b - assert False
            FAILED tests/test_x.py::test_c - assert 1 == 2
            !!!!!!!!!!!!!!!!!!!!!!!!!! stopping after 2 failures !!!!!!!!!!!!!!!!!!!!!!!!!!!
            !!!!!!!!!!!! xdist.dsession.Interrupted: stopping after 1 failures !!!!!!!!!!!!!
            ========================= 2 failed, 1 passed in 1.92s ==========================
            """;

    /** Recorded: what pytest 9.2.0 printed on 2026-12-27 for a {@code conftest.py} it could not load, and nothing else. */
    private static final String CONFTEST_NOT_LOADED = """
            ImportError while loading conftest '/home/dev/probe/conftest.py'.
            conftest.py:1: in <module>
                import nothere
            E   ModuleNotFoundError: No module named 'nothere'
            """;

    /** Recorded: the interpreter of Python 3.15 on 2026-12-27 for a tool that is not installed. */
    private static final String NO_MODULE = "/opt/homebrew/opt/python@3.15/bin/python3.15: No module named ";

    /** Recorded: the first line Python 3.15 printed on 2026-12-27 for a test that aborted the interpreter. */
    private static final String FATAL_ERROR = "Fatal Python error: Aborted\n";

    static Stream<Arguments> completeLogs() {
        return Stream.of(
                Arguments.of("mypy", MYPY + MYPY_COUNT),
                Arguments.of("mypy without the checked files", MYPY + "Found 2 errors in 2 files\n"),
                Arguments.of("ruff", RUFF + RUFF_COUNT),
                Arguments.of("pytest", SESSION + PYTEST + PYTEST_COUNT),
                Arguments.of("a collection error alone", SESSION + "ERROR test/test_api.py\n"
                        + "======= 1 error in 0.12s =======\n"),
                Arguments.of("two runs of pytest", SESSION + PYTEST + PYTEST_COUNT + SESSION
                        + PYTEST.replace("test/", "it/") + PYTEST_COUNT),
                Arguments.of("a failing run beside a passing one", SESSION + PYTEST + PYTEST_COUNT + SESSION
                        + "======= 5 passed in 1.00s =======\n"),
                Arguments.of("all three tools", MYPY + MYPY_COUNT + RUFF + RUFF_COUNT + PYTEST + PYTEST_COUNT),
                Arguments.of("a failing test whose message reads like a count", MESSAGE_LIKE_A_COUNT),
                Arguments.of("a failing test whose message reads like a banner", MESSAGE_LIKE_A_BANNER),
                Arguments.of("a quiet run of pytest", PYTEST + "1 failed, 5 passed, 1 error in 2.10s\n"),
                Arguments.of("a collection that stopped at its error", STOPPED_COLLECTION),
                Arguments.of("a failing mypy beside a pytest that skipped a test", MYPY + MYPY_COUNT
                        + "5 passed, 1 skipped in 0.04s\n"),
                Arguments.of("a failing mypy beside a passing pytest", MYPY + MYPY_COUNT + SESSION
                        + "======= 5 passed in 1.00s =======\n"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("completeLogs")
    @DisplayName("is there where each tool in the log filed as many failures as it states")
    void everyFailureIsFiledByCount(String name, String log) {
        assertAll(name,
                () -> assertTrue(PyprojectOutputParser.parse(log).everyFailureFiled(), "every stated failure is filed"),
                () -> assertFalse(PyprojectOutputParser.parse(log, true).everyFailureFiled(),
                        "a cut log can have lost a failure"));
    }

    static Stream<Arguments> unprovenLogs() {
        var complete = MYPY + MYPY_COUNT;
        return Stream.of(
                Arguments.of("no failure", "======= 5 passed in 1.00s =======\n"),
                Arguments.of("mypy without its count", MYPY),
                Arguments.of("ruff without its count", RUFF + complete),
                Arguments.of("pytest without its count", PYTEST + complete),
                Arguments.of("a count of mypy without its lines", RUFF + RUFF_COUNT + MYPY_COUNT),
                Arguments.of("a count of ruff without its lines", complete + RUFF_COUNT),
                Arguments.of("a count of pytest without its lines", complete + PYTEST_COUNT),
                Arguments.of("two failures of mypy that leave one diagnostic",
                        MYPY + MYPY + "Found 4 errors in 2 files\n"),
                Arguments.of("two failures of ruff that leave one diagnostic", RUFF + RUFF + "Found 2 errors.\n"),
                Arguments.of("two failures of pytest that leave one diagnostic",
                        PYTEST + PYTEST.replace("_foo", "_other").replace("_bar", "_next")
                                + "== 2 failed, 2 errors in 2.10s ==\n"),
                Arguments.of("an error counted as a failed test", PYTEST + "== 2 failed in 2.10s ==\n"),
                Arguments.of("a failed count without a number", PYTEST
                        + "== 1 failed, 1 error, 3 subtests failed in 2.10s ==\n"),
                Arguments.of("a count too large to read", PYTEST
                        + "== 99999999999999999999 failed, 1 error in 2.10s ==\n"),
                Arguments.of("a session without its count", complete + SESSION),
                Arguments.of("a session without its count after a quiet run",
                        complete + "1 passed in 0.01s\n" + SESSION),
                Arguments.of("a session without its count before a quiet run",
                        complete + SESSION + SESSION + "1 passed in 0.01s\n1 passed in 0.01s\n"),
                Arguments.of("a banner in the captured output of a test", CAPTURED_BANNER),
                Arguments.of("a pytest that found no test", complete + "no tests ran in 0.03s\n"),
                Arguments.of("a pytest that ran none of the tests it found", complete + SESSION
                        + "======= 2 deselected in 0.19s =======\n"),
                Arguments.of("a pytest that skipped alone, as one whose only module skips itself",
                        complete + "1 skipped in 0.04s\n"),
                Arguments.of("a unittest that found no test", complete + "Ran 0 tests in 0.000s\n\nNO TESTS RAN\n"),
                Arguments.of("a count line in the form of neither tool", RUFF + RUFF_COUNT
                        + "Found 3 errors (1 fixed, 2 remaining).\n"),
                Arguments.of("a run of pytest that a test ended", PYTEST
                        + "!!!!!!! _pytest.outcomes.Exit: database is down !!!!!!!\n" + PYTEST_COUNT),
                Arguments.of("a run of pytest that a test ended in the words of a stop", PYTEST
                        + "!!!!!!! _pytest.outcomes.Exit: stopping after 1 failures !!!!!!!\n" + PYTEST_COUNT),
                Arguments.of("a run of pytest that was interrupted", PYTEST + "!!!!!!! KeyboardInterrupt !!!!!!!\n"
                        + PYTEST_COUNT),
                Arguments.of("a configuration ruff cannot read", PYTEST + PYTEST_COUNT
                        + "ruff failed\n  Cause: Unknown rule selector `NOPE1` in `select`\n"),
                Arguments.of("a directory without a file for mypy", RUFF + RUFF_COUNT
                        + "There are no .py[i] files in directory 'empty'\n"),
                Arguments.of("a failing run of unittest", complete + "Ran 1 test in 0.002s\n\nFAILED (failures=1)\n"),
                Arguments.of("a finding of pylint", complete + "src/a.py:1:0: C0114: Missing module docstring\n"),
                Arguments.of("an error of pyright", complete + "1 error, 0 warnings, 0 informations\n"),
                Arguments.of("an internal error of pytest", PYTEST + PYTEST_COUNT + "INTERNALERROR> Traceback\n"),
                Arguments.of("an unreached coverage threshold", PYTEST + "FAIL Required test coverage of 80% not reached."
                        + " Total coverage: 75.00%\n" + PYTEST_COUNT),
                Arguments.of("the coverage failure of a newer pytest-cov", PYTEST + PYTEST_COUNT
                        + "ERROR: Coverage failure: total of 75 is less than fail-under=80\n"),
                Arguments.of("an error ruff counts nowhere", RUFF + RUFF_COUNT + "error: Failed to parse src/a.py\n"),
                Arguments.of("a file mypy cannot read", complete + "mypy: can't read file 'x': No such file\n"),
                Arguments.of("a file to reformat", RUFF + RUFF_COUNT + "1 file would be reformatted\n"),
                Arguments.of("a run that stopped at the first failure", STOPPED_AT_THE_FIRST),
                Arguments.of("a run of several workers that stopped at the first failure", STOPPED_WORKERS),
                Arguments.of("the recorded run of two workers that stopped", STOPPED_WORKERS_RECORDED),
                Arguments.of("a pytest that could not load its conftest", complete + CONFTEST_NOT_LOADED),
                Arguments.of("an interpreter without pytest", complete + NO_MODULE + "pytest\n"),
                Arguments.of("an interpreter without mypy", RUFF + RUFF_COUNT + NO_MODULE + "mypy\n"),
                Arguments.of("an interpreter without ruff", complete + NO_MODULE + "ruff\n"),
                Arguments.of("an interpreter that aborted", complete + FATAL_ERROR),
                Arguments.of("an interpreter that aborted behind the dots of a quiet run",
                        complete + ".." + FATAL_ERROR),
                Arguments.of("an interpreter that aborted behind the file of a run", complete
                        + "tests/test_fatal.py " + FATAL_ERROR));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unprovenLogs")
    @DisplayName("is missing where a count or an uncounted failure leaves one open")
    void unprovenLogIsNotFiledCompletely(String name, String log) {
        assertFalse(PyprojectOutputParser.parse(log).everyFailureFiled(), "a log with an open failure is not complete");
    }
}
