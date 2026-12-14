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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The examined population of a parsed build and the check of it (Job Runtime § Gate Honesty Verification, item 1): a
 * measured population covers every module the plan's footprint maps to, a missing module is named, and a log that names
 * no module answers {@link ExaminedPopulation.Unknown}, never a pass.
 * <p>
 * The logs are the contract — the marker each build tool prints (ADR {@code core-build/019}) — so they are written as
 * literals and the module labels are read from them, not generated.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("The examined population")
class PopulationCheckTest {

    private static final List<String> FOOTPRINT = List.of("pm-core", "pm-provider-git");

    @Nested
    @DisplayName("the population value")
    class Population {

        @Test
        @DisplayName("an empty measured population is refused, never recorded")
        void emptyMeasuredIsRefused() {
            var thrown = assertThrows(IllegalArgumentException.class,
                    () -> new ExaminedPopulation.Measured(List.of()),
                    "a measured population names at least one module");

            assertTrue(thrown.getMessage().contains("module"), "the refusal says what the population needs");
        }

        @Test
        @DisplayName("a log naming no label answers the unknown state")
        void noLabelIsUnknown() {
            assertAll("the unknown state",
                    () -> assertSame(ExaminedPopulation.Unknown.INSTANCE,
                            ExaminedPopulation.of(List.of("", "  ")), "no label gives the unknown state"),
                    () -> assertSame(ExaminedPopulation.Unknown.INSTANCE,
                            ExaminedPopulation.of(List.of()), "an empty listing gives the unknown state"));
        }

        @Test
        @DisplayName("the labels are trimmed, de-duplicated and sorted")
        void labelsAreCanonical() {
            var lower = Generators.letterStrings(1, 4).next();
            var upper = Generators.letterStrings(5, 8).next();
            var measured = ExaminedPopulation.of(List.of(" " + upper + " ", lower, upper));

            assertEquals(List.of(lower, upper).stream().sorted().toList(),
                    ((ExaminedPopulation.Measured) measured).modules(), "the labels are canonical");
        }

        @Test
        @DisplayName("the record's constructor canonicalises the labels too")
        void constructorCanonicalises() {
            var lower = Generators.letterStrings(1, 4).next();
            var upper = Generators.letterStrings(5, 8).next();
            var measured = new ExaminedPopulation.Measured(List.of(" " + upper + " ", lower, upper));

            assertAll("the constructor's labels",
                    () -> assertEquals(List.of(lower, upper).stream().sorted().toList(), measured.modules(),
                            "the labels are canonical"),
                    () -> assertTrue(measured.covers(lower),
                            "a built label is covered by its trimmed spelling"));
        }
    }

    @Nested
    @DisplayName("the check")
    class Check {

        @Test
        @DisplayName("a complete population passes")
        void completePopulationPasses() {
            var result = PopulationCheck.evaluate(ExaminedPopulation.of(FOOTPRINT), FOOTPRINT);

            assertAll("the passing check",
                    () -> assertEquals(PopulationCheck.Verdict.PASS, result.verdict(), "every module is examined"),
                    () -> assertTrue(result.passed(), "the verdict reads as a pass"),
                    () -> assertTrue(result.missingModules().isEmpty(), "a pass names no missing module"));
        }

        @Test
        @DisplayName("a footprint module the log never examined is named")
        void missingModuleIsNamed() {
            var result = PopulationCheck.evaluate(ExaminedPopulation.of(List.of("pm-core")), FOOTPRINT);

            assertAll("the missing module",
                    () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES, result.verdict(),
                            "the population is incomplete"),
                    () -> assertFalse(result.passed(), "an incomplete population never passes"),
                    () -> assertEquals(List.of("pm-provider-git"), result.missingModules(),
                            "the unexamined footprint module is named"));
        }

        @Test
        @DisplayName("an unknown population never passes, whatever the footprint")
        void unknownNeverPasses() {
            assertAll("the unknown verdict",
                    () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                            PopulationCheck.evaluate(ExaminedPopulation.unknown(), FOOTPRINT).verdict(),
                            "an unknown population certifies nothing"),
                    () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                            PopulationCheck.evaluate(ExaminedPopulation.unknown(), List.of()).verdict(),
                            "an unknown population passes an empty footprint too"));
        }

        @Test
        @DisplayName("a malformed footprint mapping is refused, never read as covered")
        void blankFootprintIsRefused() {
            var population = ExaminedPopulation.of(List.of("pm-core"));
            var blank = List.of(" ");
            var thrown = assertThrows(IllegalArgumentException.class,
                    () -> PopulationCheck.evaluate(population, blank),
                    "a blank footprint label is a malformed mapping");

            assertTrue(thrown.getMessage().contains("footprint"), "the refusal names the footprint label");
        }

        @Test
        @DisplayName("an unknown verdict pairs only with an unknown population")
        void verdictPairsWithItsPopulation() {
            var empty = List.<String>of();
            var measured = ExaminedPopulation.of(List.of("pm-core"));
            var unknown = ExaminedPopulation.unknown();

            assertAll("the verdict pairing",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new PopulationCheck.Result(PopulationCheck.Verdict.UNKNOWN, empty, measured),
                            "an unknown verdict needs an unknown population"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new PopulationCheck.Result(PopulationCheck.Verdict.PASS, empty, unknown),
                            "a pass needs a measured population"));
        }

        @Test
        @DisplayName("a pass and an unknown verdict name no missing module")
        void nonMissingVerdictsCarryNoModule() {
            var missing = List.of("pm-core");
            var unknown = ExaminedPopulation.unknown();

            assertThrows(IllegalArgumentException.class,
                    () -> new PopulationCheck.Result(PopulationCheck.Verdict.PASS, missing, unknown),
                    "only a missing-modules verdict names modules");
        }

        @Test
        @DisplayName("reaches PASS through a caller-supplied parser label mapping and fails closed without it")
        void passesThroughCallerSuppliedLabelMapping() {
            var mavenPop = ExaminedPopulation.of(List.of("Core Engine"));
            var gradlePop = ExaminedPopulation.of(List.of("a:core"));
            var pytestPop = ExaminedPopulation.of(List.of("tests"));

            assertAll("caller-supplied mapping contract",
                    () -> assertEquals(PopulationCheck.Verdict.PASS,
                            PopulationCheck.evaluate(mavenPop, List.of("pm-core"),
                                    Map.of("Core Engine", "pm-core")).verdict(),
                            "mapped Maven label satisfies footprint"),
                    () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES,
                            PopulationCheck.evaluate(mavenPop, List.of("pm-core")).verdict(),
                            "unmapped different label fails closed"),
                    () -> assertEquals(PopulationCheck.Verdict.PASS,
                            PopulationCheck.evaluate(gradlePop, List.of("mod-a-core"),
                                    Map.of("a:core", "mod-a-core")).verdict(),
                            "mapped Gradle path satisfies footprint"),
                    () -> assertEquals(PopulationCheck.Verdict.PASS,
                            PopulationCheck.evaluate(pytestPop, List.of("src"),
                                    Map.of("tests", "src")).verdict(),
                            "mapped test segment satisfies src"));
        }

        @Test
        @DisplayName("unmatchable labels fail closed and are refused in footprint or mapping contracts")
        void unmatchableLabelsFailClosedAndAreRefused() {
            var dotBuild = JestOutputParser.parse("PASS ./x.test.js\nTests: 1 passed, 1 total\n");
            var parentBuild = PyprojectOutputParser.parse("FAILED ../x/y.py::t - boom\n1 failed in 0.1s\n");
            var absBuild = PyprojectOutputParser.parse("FAILED /abs/x.py::t - boom\n1 failed in 0.1s\n");
            var winBackslashBuild = JestOutputParser.parse("PASS C:\\repo\\x.test.js\nTests: 1 passed, 1 total\n");
            var winSlashBuild = JestOutputParser.parse("PASS C:/repo/x.test.js\nTests: 1 passed, 1 total\n");
            var validPop = ExaminedPopulation.of(List.of("pm-core"));

            assertAll("unmatchable labels fail closed",
                    () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES,
                            PopulationCheck.evaluate(dotBuild.examinedPopulation(), List.of("pm-core")).verdict(),
                            "dot label misses footprint module"),
                    () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES,
                            PopulationCheck.evaluate(parentBuild.examinedPopulation(), List.of("pm-core")).verdict(),
                            "parent-dir label misses footprint module"),
                    () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES,
                            PopulationCheck.evaluate(absBuild.examinedPopulation(), List.of("pm-core")).verdict(),
                            "absolute-path label misses footprint"),
                    () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES,
                            PopulationCheck.evaluate(winBackslashBuild.examinedPopulation(), List.of("pm-core"))
                                    .verdict(),
                            "Windows-backslash label misses footprint"),
                    () -> assertEquals(PopulationCheck.Verdict.MISSING_MODULES,
                            PopulationCheck.evaluate(winSlashBuild.examinedPopulation(), List.of("pm-core"))
                                    .verdict(),
                            "Windows-slash label misses footprint"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> PopulationCheck.evaluate(validPop, List.of("."), Map.of()),
                            "dot rejected as footprint label"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> PopulationCheck.evaluate(validPop, List.of("pm-core"), Map.of("..", "pm-core")),
                            "parent-dir rejected in label mapping"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> PopulationCheck.evaluate(validPop, List.of("pm-core"), Map.of("/abs", "pm-core")),
                            "absolute path rejected in label mapping"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> PopulationCheck.evaluate(validPop, List.of("pm-core"),
                                    Map.of("C:/repo", "pm-core")),
                            "Windows slash path rejected in mapping"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> PopulationCheck.evaluate(validPop, List.of("pm-core"),
                                    Map.of("C:\\repo", "pm-core")),
                            "Windows path rejected in label mapping"));
        }

        @Test
        @DisplayName("trims footprint labels like Measured and answers PASS for an empty footprint when Measured")
        void trimsFootprintAndStatesEmptyFootprintWithMeasured() {
            var measured = ExaminedPopulation.of(List.of("pm-core"));

            var trimmedResult = PopulationCheck.evaluate(measured, List.of("  pm-core\t"));
            var emptyFootprintResult = PopulationCheck.evaluate(measured, List.of());

            assertAll("trim and empty-footprint semantics",
                    () -> assertEquals(PopulationCheck.Verdict.PASS, trimmedResult.verdict(),
                            "trimmed footprint matches canonical label"),
                    () -> assertEquals(PopulationCheck.Verdict.PASS, emptyFootprintResult.verdict(),
                            "measured covers empty footprint vacuously"),
                    () -> assertTrue(emptyFootprintResult.missingModules().isEmpty(),
                            "empty footprint leaves no missing module"));
        }
    }

    @Nested
    @DisplayName("each parser family")
    class Families {

        @Test
        @DisplayName("a Maven log names its projects and skips its packaging lines")
        void mavenNamesItsProjects() {
            var log = """
                    [INFO] Building pm-parent 1.0-SNAPSHOT
                    [INFO] Building pm-core 1.0-SNAPSHOT [2/4]
                    [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                    [INFO] Building jar: /w/pm-core/target/pm-core-1.0-SNAPSHOT.jar
                    [INFO] Building pm-provider-git 1.0-SNAPSHOT [3/4]
                    [INFO] Reactor Summary for pm-parent 1.0-SNAPSHOT:
                    [INFO]
                    [INFO] pm-parent ......................................... SUCCESS [  0.4 s]
                    [INFO] pm-core ........................................... SUCCESS [  4.1 s]
                    [INFO] pm-provider-git ................................... SUCCESS [  1.0 s]
                    [INFO] BUILD SUCCESS
                    """;

            var build = MavenOutputParser.parse(log);

            assertAll("the Maven population",
                    () -> assertEquals(List.of("pm-core", "pm-parent", "pm-provider-git"),
                            modules(build), "the lifecycle lines and the reactor rows name the projects"),
                    () -> assertEquals(PopulationCheck.Verdict.PASS,
                            PopulationCheck.evaluate(build.examinedPopulation(), FOOTPRINT).verdict(),
                            "the footprint is covered"));
        }

        @Test
        @DisplayName("a skipped reactor row names no examined module")
        void mavenSkippedRowIsNoModule() {
            var log = """
                    [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                    [INFO] Reactor Summary for pm-parent 1.0-SNAPSHOT:
                    [INFO]
                    [INFO] pm-parent ......................................... SUCCESS [  0.2 s]
                    [INFO] pm-core ........................................... SKIPPED
                    [INFO] pm-provider-git ................................... SUCCESS [  1.0 s]
                    [INFO] BUILD SUCCESS
                    """;

            var build = MavenOutputParser.parse(log);

            assertAll("the resumed reactor",
                    () -> assertEquals(List.of("pm-parent", "pm-provider-git"), modules(build),
                            "the skipped row is no examined module"),
                    () -> assertEquals(List.of("pm-core"),
                            PopulationCheck.evaluate(build.examinedPopulation(), List.of("pm-core"))
                                    .missingModules(),
                            "the unbuilt module is named missing"));
        }

        @Test
        @DisplayName("a Maven project name may carry punctuation")
        void mavenProjectNameMayCarryPunctuation() {
            var log = """
                    [INFO] Building Example: Core 1.0
                    [INFO] Compiling 1 source file with javac
                    [INFO] Building jar: /w/core/target/core-1.0.jar
                    [INFO] Building tar: /tmp/release bundle.tar
                    [INFO] Building jar: C:\\work\\release bundle.jar
                    [INFO] BUILD SUCCESS
                    """;

            var build = MavenOutputParser.parse(log);

            assertEquals(List.of("Example: Core"), modules(build),
                    "the name keeps its punctuation, packaging lines no module");
        }

        @Test
        @Timeout(10)
        @DisplayName("a long run of spaces after the prefix is rejected in time")
        void longSpaceRunIsRejected() {
            var build = MavenOutputParser.parse("[INFO]" + " ".repeat(4000) + "x\n");

            assertSame(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                    "a prefix with a long space run names no module");
        }

        @Test
        @DisplayName("a Maven 4 error-level reactor row names its failed module")
        void mavenErrorRowNamesItsModule() {
            var log = """
                    [INFO] Tests run: 2, Failures: 2, Errors: 0, Skipped: 0
                    [ERROR] pm-core .................................................. FAILURE [  0.953 s]
                    [ERROR] pm-provider-git .......................................... FAILURE [  0.388 s]
                    [INFO] BUILD FAILURE
                    """;

            assertEquals(List.of("pm-core", "pm-provider-git"), modules(MavenOutputParser.parse(log)),
                    "a failed reactor row at error level names its module");
        }

        @Test
        @DisplayName("a lifecycle line whose name carries a dot run records one label")
        void lifecycleLineWithDotRunRecordsOneLabel() {
            var log = """
                    [INFO] Building Example ... Core 1.0
                    [INFO] Compiling 1 source file with javac
                    [INFO] BUILD SUCCESS
                    """;

            assertEquals(List.of("Example ... Core"), modules(MavenOutputParser.parse(log)),
                    "the lifecycle line is not read again as a reactor row");
        }

        @Test
        @DisplayName("a project name with a dot run keeps its row")
        void mavenDottedNameKeepsItsRow() {
            var log = """
                    [INFO] Compiling 1 source file with javac
                    [INFO] Example...Core ........ SUCCESS [  1.0 s]
                    [INFO] BUILD SUCCESS
                    """;

            assertEquals(List.of("Example...Core"), modules(MavenOutputParser.parse(log)),
                    "a dot run inside the name is no separator");
        }

        @Test
        @DisplayName("a Maven log that names no project answers the unknown state")
        void mavenWithoutProjectsIsUnknown() {
            var build = MavenOutputParser.parse("[ERROR] COMPILATION ERROR\n[INFO] BUILD FAILURE\n");

            assertAll("the Maven unknown",
                    () -> assertSame(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                            "no lifecycle line and no reactor row is unknown"),
                    () -> assertEquals(PopulationCheck.Verdict.UNKNOWN,
                            PopulationCheck.evaluate(build.examinedPopulation(), FOOTPRINT).verdict(),
                            "an unknown population is no pass"));
        }

        @Test
        @DisplayName("a Gradle log names the projects of its task lines")
        void gradleNamesItsProjects() {
            var log = """
                    > Task :pm-core:compileJava
                    > Task :pm-core:test
                    > Task :pm-providers:pm-provider-git:test FAILED
                    > Task :test
                    BUILD SUCCESSFUL
                    """;

            var build = GradleOutputParser.parse(log);

            assertEquals(List.of("pm-core", "pm-providers:pm-provider-git", "root"), modules(build),
                    "the task paths keep nested segments and root");
        }

        @Test
        @DisplayName("a Gradle cleaning task with a Test suffix names no module")
        void gradleCleanTestNamesNoModule() {
            var build = GradleOutputParser.parse("> Task :app:cleanTest\nBUILD SUCCESSFUL\n");

            assertSame(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                    "cleanTest deletes outputs and examines nothing");
        }

        @Test
        @DisplayName("a Gradle integration-test task names its module")
        void gradleIntegrationTestTaskNamesItsModule() {
            var log = """
                    > Task :a:test
                    > Task :b:integrationTest
                    BUILD SUCCESSFUL
                    """;

            assertEquals(List.of("a", "b"), modules(GradleOutputParser.parse(log)),
                    "the integration-test task is a test task and names b");
        }

        @Test
        @DisplayName("a clearing task names no examined module")
        void gradleClearingTaskIsNoModule() {
            var build = GradleOutputParser.parse("> Task :app:clean\nBUILD SUCCESSFUL\n");

            assertSame(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                    "a task that neither compiles nor tests examines nothing");
        }

        @Test
        @DisplayName("a Gradle log without a task line answers the unknown state")
        void gradleWithoutTasksIsUnknown() {
            var build = GradleOutputParser.parse("BUILD SUCCESSFUL\n");

            assertSame(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                    "a log without a task line names no module");
        }

        @Test
        @DisplayName("a Jest log names the module label of every suite header")
        void jestNamesItsSuiteModules() {
            var log = """
                    PASS app/src/core/format.test.js
                    FAIL lib/src/util/parse.test.js
                    Tests:       1 failed, 3 passed, 4 total
                    """;

            var build = JestOutputParser.parse(log);

            assertEquals(List.of("app", "lib"), modules(build),
                    "each suite path names its first non-empty segment");
        }

        @Test
        @DisplayName("a Jest summary without a suite header answers the unknown state")
        void jestWithoutSuiteIsUnknown() {
            var build = JestOutputParser.parse("Tests:       2 passed, 2 total\n");

            assertSame(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                    "a summary alone names no module");
        }

        @Test
        @DisplayName("a pyproject log names the module label of every path its tools print")
        void pyprojectNamesItsToolPaths() {
            var log = """
                    src/pkg/module.py:12: error: incompatible type "str"
                    FAILED tests/unit/test_alpha.py::test_one - AssertionError: assert 1
                    SKIPPED [1] docs/conf.py:7: needs the network
                    1 passed, 1 failed in 0.12s
                    """;

            var build = PyprojectOutputParser.parse(log);

            assertEquals(List.of("docs", "src", "tests"), modules(build),
                    "the tool paths name their first non-empty segment");
        }

        @Test
        @DisplayName("a skip-only pytest log names its skipped module")
        void pyprojectSkipOnlyNamesItsModule() {
            var log = """
                    SKIPPED [1] docs/conf.py:7: needs the network
                    =============================== 1 skipped in 0.01s ===============================
                    """;

            var build = PyprojectOutputParser.parse(log);

            assertAll("the skip-only log",
                    () -> assertEquals(List.of("docs"), modules(build),
                            "the skipped path names its module"),
                    () -> assertEquals(BuildStatus.SUCCESS, build.status(),
                            "the skipped run is no failure"));
        }

        @Test
        @DisplayName("a pyproject log of a passing run names no module")
        void pyprojectWithoutPathIsUnknown() {
            var build = PyprojectOutputParser.parse("4 passed in 0.09s\n");

            assertSame(ExaminedPopulation.Unknown.INSTANCE, build.examinedPopulation(),
                    "a passing summary names no path");
        }

        private List<String> modules(ParsedBuild build) {
            return ((ExaminedPopulation.Measured) build.examinedPopulation()).modules();
        }
    }
}
