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
import org.junit.jupiter.api.Test;

/**
 * The ported tests of {@link GradleOutputParser} (PM-TEST-2): one case per plain-file fixture below
 * {@code ported/build/gradle}, derived by hand from the original's log and its pytest case.
 * <p>
 * Contract: the fixture data is the golden data and is never generated; the {@code crlf}, {@code filter-out} and
 * inline {@code log} directives assemble the parser input from it.
 *
 * @since 0.1
 */
@DisplayName("GradleOutputParser")
class GradleOutputParserTest extends ParsedBuildPortedTest {

    private static final String DIRECTORY = "ported/build/gradle";

    private static final int FIXTURE_FLOOR = 5;

    private static final int ROSTER_CASES = 16;

    static List<BuildLogFixtures.Case> fixtures() {
        return BuildLogFixtures.load(DIRECTORY);
    }

    @Test
    @DisplayName("a Unicode-space-only task label is dropped, never a throwing parse")
    void aUnicodeSpaceOnlyLabelIsDropped() {
        String logText = String.join("\n",
                "> Task :\u2000:test",
                "com.example.SkippedTest > off SKIPPED",
                "> Task :pm-core:test",
                "com.example.SkippedTest > on SKIPPED",
                "3 tests completed, 1 skipped");

        ParsedBuild build = GradleOutputParser.parse(logText);

        assertAll("the Unicode-space label",
                () -> assertEquals(List.of(new SkippedTest("pm-core", "com.example.SkippedTest > on", null)),
                        build.skippedTests(), "The Unicode-space module is dropped"),
                () -> assertEquals(TestCounts.from(2, 0, 1, null), build.testCounts(),
                        "The task summary still supplies the counts"),
                () -> assertTrue(build.diagnostics().isEmpty(), "The rest of the parse is intact"));
    }

    @Test
    @DisplayName("a skipped test in a nested Gradle project keeps the full project path label")
    void skippedTestInNestedProjectKeepsFullPath() {
        var logText = String.join("\n",
                "> Task :subprojects:app-core:test",
                "com.example.SkippedTest > off SKIPPED");

        var build = GradleOutputParser.parse(logText);

        assertEquals(List.of(new SkippedTest("subprojects:app-core", "com.example.SkippedTest > off", null)),
                build.skippedTests(), "the nested skipped-test module keeps the full path");
    }

    @Test
    @DisplayName("an outcome-suffixed task line names its module and clears the test context")
    void outcomeSuffixedTaskLineNamesItsModule() {
        var logText = String.join("\n",
                "> Task :pm-core:test FAILED",
                "com.example.SkippedTest > off SKIPPED",
                "> Task :pm-provider-git:jar UP-TO-DATE",
                "com.example.SkippedTest > stale SKIPPED");

        var build = GradleOutputParser.parse(logText);

        assertEquals(List.of(new SkippedTest("pm-core", "com.example.SkippedTest > off", null)),
                build.skippedTests(), "the test task names its module, the jar task clears it");
    }

    @Test
    @DisplayName("a test name of a single non-breaking space is recorded, not refused")
    void aNonBreakingSpaceNameIsRecorded() {
        String logText = String.join("\n",
                "> Task :pm-core:test",
                "com.example.SkippedTest > \u00A0 SKIPPED",
                "2 tests completed, 1 skipped");

        ParsedBuild build = GradleOutputParser.parse(logText);

        assertEquals(List.of(new SkippedTest("pm-core", "com.example.SkippedTest > \u00A0", null)),
                build.skippedTests(), "The non-breaking name is recorded");
    }

    @Test
    @DisplayName("NO-SOURCE and SKIPPED compile or test tasks name no examined module")
    void nonExecutedOutcomesNameNoModule() {
        var mixedLog = """
                > Task :pm-core:compileJava NO-SOURCE
                > Task :pm-core:test SKIPPED
                > Task :app:test UP-TO-DATE
                BUILD SUCCESSFUL
                """;
        var allUnrunLog = """
                > Task :pm-core:compileJava NO-SOURCE
                > Task :pm-core:test SKIPPED
                BUILD SUCCESSFUL
                """;

        var mixedBuild = GradleOutputParser.parse(mixedLog);
        var unrunBuild = GradleOutputParser.parse(allUnrunLog);

        assertAll(
                () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES,
                        PopulationCheck.evaluate(mixedBuild.examinedPopulation(), List.of("pm-core", "app"))
                                .verdict(),
                        "skipped module stays missing from check"),
                () -> assertEquals(ExaminedPopulation.Unknown.INSTANCE, unrunBuild.examinedPopulation(),
                        "all non-executed tasks yield unknown"));
    }

    @Test
    @DisplayName("projects sharing a last path segment keep distinct labels and never cross-cover")
    void nestedProjectsDoNotCollapseEqualLastSegment() {
        var onlyA = GradleOutputParser.parse("> Task :a:core:test\n> Task :b:core:test SKIPPED\nBUILD SUCCESSFUL\n");
        var both = GradleOutputParser.parse("> Task :a:core:test\n> Task :b:core:test\nBUILD SUCCESSFUL\n");

        assertAll(
                () -> assertEquals(List.of("a:core"), ((ExaminedPopulation.Measured) onlyA.examinedPopulation())
                        .modules(), "nested path keeps its parent segment"),
                () -> assertEquals(List.of("b:core"),
                        PopulationCheck.evaluate(onlyA.examinedPopulation(), List.of("b:core")).missingModules(),
                        "a:core never covers sibling b:core"),
                () -> assertEquals(List.of("a:core", "b:core"),
                        ((ExaminedPopulation.Measured) both.examinedPopulation()).modules(),
                        "distinct nested projects stay distinct"));
    }

    @Test
    @DisplayName("a failed Gradle build may have stopped early and a successful one did not")
    void failedBuildMayHaveStoppedEarly() {
        var failed = GradleOutputParser.parse("> Task :app:test FAILED\nBUILD FAILED in 2s\n");
        var successful = GradleOutputParser.parse("> Task :app:test\nBUILD SUCCESSFUL in 2s\n");

        assertAll(
                () -> assertTrue(failed.mayHaveStoppedEarly(), "the first failed task can end the build"),
                () -> assertFalse(successful.mayHaveStoppedEarly(), "a successful build ran every task"));
    }

    @Test
    @DisplayName("compile task alone records the compiled module when tests were excluded")
    void compileTaskAloneNamesExaminedModule() {
        var build = GradleOutputParser.parse("> Task :pm-core:compileJava\nBUILD SUCCESSFUL\n");

        assertEquals(PopulationCheck.Verdict.PASS,
                PopulationCheck.evaluate(build.examinedPopulation(), List.of("pm-core")).verdict(),
                "compile prefix covers compiled module");
    }

    @Override
    ParsedBuild parse(String logText) {
        return GradleOutputParser.parse(logText);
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
