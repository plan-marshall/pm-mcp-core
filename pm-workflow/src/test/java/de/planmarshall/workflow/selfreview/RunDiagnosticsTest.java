/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.core.build.Category;
import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.core.build.Severity;
import de.planmarshall.workflow.finalize.LineRange;

/** The paths are the contract: they decide whether a diagnostic is about the footprint. */
@DisplayName("The diagnostics of the plan's own runs")
class RunDiagnosticsTest {

    private static final String WORKTREE = "/work/tree";
    private static final List<ChangedContent> FOOTPRINT = List.of(ChangedContent.unchanged("a/pom.xml", "x"));

    private static Diagnostic diagnostic(@Nullable String file, @Nullable Integer line, String message) {
        return new Diagnostic(file, line, null, message, Category.TEST_FAILURE, Severity.ERROR, null);
    }

    @ParameterizedTest(name = "{0} at {1}")
    @CsvSource(nullValues = "-", textBlock = """
            /work/tree/a/pom.xml, 3, broken,                      3
            a/pom.xml,            -, broken,                      1
            ./a/pom.xml,          2, broken,                      2
            -,                    -, 'the drift is in a/pom.xml', 1
            b/B.java,             5, 'see a/pom.xml.',            1
            -,                    -, 'see /work/tree/a/pom.xml',  1
            -,                    -, 'see ./a/pom.xml:7',         1
            """)
    @DisplayName("one that points into the footprint or names a file of it is a candidate")
    void about(@Nullable String file, @Nullable Integer line, String message, int expected) {
        var candidates = RunDiagnostics.of(List.of(diagnostic(file, line, message)), WORKTREE, FOOTPRINT);

        assertEquals(1, candidates.size(), "the diagnostic is about the footprint");
        assertEquals(new LineRange(expected, expected), candidates.getFirst().lines(), "it stands on its line");
    }

    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(nullValues = "-", textBlock = """
            /work/tree/pom.xml,   broken
            /other/a/pom.xml,     broken
            b/pom.xml,            'pom.xml is broken'
            -,                    'ba/pom.xml is broken'
            -,                    'b/a/pom.xml is broken'
            -,                    'a/pom.xml/x is broken'
            -,                    'see a/pom.xml.bak'
            """)
    @DisplayName("one about another file is none")
    void aboutAnotherFile(@Nullable String file, String message) {
        assertTrue(RunDiagnostics.of(List.of(diagnostic(file, null, message)), WORKTREE, FOOTPRINT).isEmpty(),
                "the footprint does not hold the file");
    }

    @Test
    @DisplayName("the same diagnostic of two runs is one candidate")
    void once() {
        var twice = diagnostic("a/pom.xml", 3, "broken");

        assertEquals(1, RunDiagnostics.of(List.of(twice, twice), WORKTREE, FOOTPRINT).size(), "one place to look at");
    }
}
