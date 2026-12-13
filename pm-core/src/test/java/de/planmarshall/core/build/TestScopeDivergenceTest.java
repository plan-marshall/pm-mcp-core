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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.build.TestScopeDivergence.Exclusion;
import de.planmarshall.core.build.TestScopeDivergence.Resolution;
import de.planmarshall.core.build.TestScopeDivergence.Selection;
import de.planmarshall.core.build.TestScopeDivergence.Verdict;

/**
 * The ported test-scope-divergence cases of the original {@code _test_scope_divergence.py} and its suite, beside the
 * specification's test-filter and skipped-test detection and the run-time skips the parsers record (PM-TEST-2, Job
 * Runtime § Gate Honesty Verification, item 3). The expected values are the plain-file fixture below {@code ported/gate}.
 *
 * @since 0.1
 */
@DisplayName("Test-scope divergence")
class TestScopeDivergenceTest {

    private static final Map<?, ?> FIXTURE = GateFixtures.load("test-scope-divergence-cases.json");

    private static final List<String> GLOBS = GateFixtures.strings(FIXTURE, "buildMapGlobs");

    private static final Set<String> REGISTERED =
            Set.copyOf(GateFixtures.strings(FIXTURE, "registeredModules"));

    @Nested
    @DisplayName("the scope resolution")
    class ResolutionCases {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("resolve_cases")).stream()
                    .map(TestScopeDivergenceTest.ResolutionCases::argument);
        }

        private static Arguments argument(Map<?, ?> item) {
            Set<String> registered = item.containsKey("registeredModules")
                    ? Set.copyOf(GateFixtures.strings(item, "registeredModules"))
                    : REGISTERED;
            return Arguments.of(GateFixtures.string(item, "id"), GateFixtures.strings(item, "footprint"),
                    registered, GateFixtures.strings(item, "modules"),
                    Boolean.parseBoolean(GateFixtures.string(item, "divergent")),
                    GateFixtures.string(item, "target"), GateFixtures.strings(item, "unresolved"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("the scoped module set, the divergence and the unresolved paths match the fixture")
        void resolutionMatches(String id, List<String> footprint, Set<String> registered, List<String> modules,
                boolean divergent, String target, List<String> unresolved) {
            Resolution resolution = TestScopeDivergence.resolve(footprint, GLOBS, registered);

            assertAll("the resolution of " + id,
                    () -> assertEquals(modules, resolution.scopedModules(), "the scoped modules match"),
                    () -> assertEquals(divergent, resolution.divergencePossible(), "the divergence matches"),
                    () -> assertEquals(target, resolution.recommendedTarget(), "the recommended target matches"),
                    () -> assertEquals(unresolved, resolution.unresolvedPaths(), "the unresolved paths match"));
        }

        @Test
        @DisplayName("an empty footprint is the one legitimate benign verdict")
        void emptyFootprintIsBenign() {
            Resolution resolution = TestScopeDivergence.resolve(List.of(), GLOBS, REGISTERED);

            assertAll("the empty footprint",
                    () -> assertTrue(resolution.scopedModules().isEmpty(), "no module is scoped by the run"),
                    () -> assertFalse(resolution.divergencePossible(), "no divergence is possible"),
                    () -> assertNull(resolution.recommendedTarget(), "no target is recommended"));
        }
    }

    @Nested
    @DisplayName("the outcome-pair classification")
    class OutcomePairs {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("divergence_pair_cases")).stream()
                    .map(item -> Arguments.of(GateFixtures.string(item, "id"),
                            GateFixtures.string(item, "scopedOutcome"),
                            GateFixtures.string(item, "wholeTreeOutcome"),
                            Boolean.parseBoolean(GateFixtures.string(item, "divergent"))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("the pair is divergent only when the scoped run passed and the whole-tree run did not")
        void truthTable(String id, String scoped, String wholeTree, boolean divergent) {
            Verdict verdict = TestScopeDivergence.classifyDivergence(scoped, wholeTree);

            assertAll("the reference truth table",
                    () -> assertEquals(divergent, verdict.divergent(), "the divergence matches the case"),
                    () -> assertEquals(divergent, verdict.caught(), "the catch mirrors the divergence"));
        }
    }

    @Nested
    @DisplayName("the test-filter and skip-property detection")
    class ExclusionCases {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("exclusion_cases")).stream()
                    .map(item -> Arguments.of(GateFixtures.string(item, "id"),
                            Set.copyOf(GateFixtures.strings(item, "modifiedModules")),
                            selection(item), Boolean.parseBoolean(GateFixtures.string(item, "divergent"))));
        }

        private static Selection selection(Map<?, ?> item) {
            return Selection.builder()
                    .moduleScope(GateFixtures.string(item, "moduleScope"))
                    .testFilters(GateFixtures.strings(item, "testFilters"))
                    .skipTests(Boolean.parseBoolean(GateFixtures.string(item, "skipTests")))
                    .skipTestCompilation(Boolean.parseBoolean(GateFixtures.string(item, "skipTestCompilation")))
                    .build();
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("a run that filtered out a modified module's tests is detected, and the control is not")
        void detection(String id, Set<String> modifiedModules, Selection selection, boolean divergent) {
            Exclusion exclusion = TestScopeDivergence.detectExclusion(modifiedModules, selection);

            assertAll("the exclusion detection of " + id,
                    () -> assertEquals(divergent, exclusion.divergent(), "the detection matches the fixture"),
                    () -> assertEquals(divergent, exclusion.reason() != null, "a divergence states its reason"));
        }

        @Test
        @DisplayName("the matched control is a whole-tree run with no filter and no skip property")
        void matchedControlIsClean() {
            var selection = Selection.builder().moduleScope(null).testFilters(List.of())
                    .skipTests(false).skipTestCompilation(false).build();

            Exclusion exclusion = TestScopeDivergence.detectExclusion(new LinkedHashSet<>(List.of("pm-core")),
                    selection);

            assertAll("the clean control",
                    () -> assertFalse(exclusion.divergent(), "the control is not a divergence"),
                    () -> assertNull(exclusion.reason(), "the control states no reason"));
        }
    }

    @Nested
    @DisplayName("the run-time skips the parsers record")
    class SkippedTests {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("skipped_test_cases")).stream()
                    .map(item -> Arguments.of(GateFixtures.string(item, "id"), GateFixtures.string(item, "parser"),
                            String.join("\n", GateFixtures.strings(item, "log")), GateFixtures.string(item, "module"),
                            GateFixtures.string(item, "test"), GateFixtures.string(item, "reason")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("a self-skipping test is recorded with its module, its name and its reason, null where none")
        void parsersRecordSkips(String id, String parser, String log, String module, String test, String reason) {
            List<SkippedTest> skipped = parse(parser, log).skippedTests();

            if (module == null) {
                assertTrue(skipped.isEmpty(), "a log that names no skipped test records none");
                return;
            }
            assertEquals(1, skipped.size(), "the fixture's log names one skipped test");
            SkippedTest recorded = skipped.getFirst();
            assertAll("the recorded skip",
                    () -> assertEquals(module, recorded.module(), "the module matches the fixture"),
                    () -> assertEquals(test, recorded.test(), "the test name matches the fixture"),
                    () -> assertEquals(reason, recorded.reason(), "the reason matches the fixture"));
        }

        @Test
        @DisplayName("a recorded skip changes no gate coverage verdict")
        void skipsChangeNoCoverage() {
            var facts = GateFacts.derive(List.of("ruff"), List.of(), List.of(), null, null);
            var withSkips = facts.withSkippedTests(List.of(new SkippedTest("pm-core", "com.example.Disabled", "off")));

            assertAll("a skip blocks nothing",
                    () -> assertEquals(facts.gateCoverage(), withSkips.gateCoverage(),
                            "the verdict is unchanged by a skip"),
                    () -> assertEquals(1, withSkips.skippedTests().size(), "the skip is recorded"),
                    () -> assertTrue(withSkips.degraded().isEmpty(), "the skip is no degradation"));
        }

        @Test
        @DisplayName("the skipped-test record refuses a blank module or name and normalises a blank reason")
        void recordInvariants() {
            var tooLongName = "x".repeat(SkippedTest.MAX_TEST + 1);
            var tooLongReason = "x".repeat(SkippedTest.MAX_REASON + 1);
            var atTheBound = "x".repeat(SkippedTest.MAX_TEST - 1) + "😀";
            var overTheBound = "x".repeat(SkippedTest.MAX_TEST) + "😀";
            assertAll("the skipped-test invariants",
                    () -> assertEquals(IllegalArgumentException.class,
                            assertThrows(IllegalArgumentException.class,
                                    () -> new SkippedTest(" ", "test", null), "a blank module is refused").getClass(),
                            "a blank module is refused"),
                    () -> assertNull(new SkippedTest("pm-core", "test", " ").reason(),
                            "a blank reason is normalised to null"),
                    () -> assertNotNull(new SkippedTest("pm-core", "test", "reason").reason(),
                            "a read reason is kept"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new SkippedTest("pm-core", tooLongName, null),
                            "an over-long test name is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new SkippedTest("pm-core", "test", tooLongReason),
                            "an over-long skip reason is refused"),
                    () -> assertEquals(atTheBound, SkippedTest.recorded("pm-core", atTheBound, null).orElseThrow().test(),
                            "a name at the code-point bound is kept"),
                    () -> assertEquals("x".repeat(SkippedTest.MAX_TEST),
                            SkippedTest.recorded("pm-core", overTheBound, null).orElseThrow().test(),
                            "the cut keeps the code point whole"));
        }

        @Test
        @DisplayName("a log-facing record never throws and drops only a line without a label")
        void aLogFacingRecordNeverThrows() {
            assertAll("the log-facing record",
                    () -> assertTrue(SkippedTest.recorded(" ", "test", null).isEmpty(),
                            "a blank module records nothing"),
                    () -> assertTrue(SkippedTest.recorded("pm-core", " ", null).isEmpty(),
                            "a blank test name records nothing"),
                    () -> assertTrue(SkippedTest.recorded("pm-core", "\u2000".repeat(SkippedTest.MAX_TEST) + "x",
                            null).isEmpty(), "a cut name of only spaces records nothing"),
                    () -> assertEquals("pm-core", SkippedTest.recorded("pm-core", "test", null)
                            .orElseThrow().module(), "a labelled test is recorded"));
        }

        @Test
        @DisplayName("the Jest and pytest parsers derive one module from an absolute path")
        void bothParsersDeriveOneModule() {
            var jest = parse("jest", String.join("\n", "PASS /abs/x.test.js", "  ○ skipped t"));
            var pytest = parse("pytest", String.join("\n", "SKIPPED [1] /abs/test_x.py:3: r"));

            assertAll("the shared module derivation",
                    () -> assertEquals("abs", jest.skippedTests().getFirst().module(), "Jest names the path segment"),
                    () -> assertEquals(jest.skippedTests().getFirst().module(),
                            pytest.skippedTests().getFirst().module(), "Both parsers derive the one module"));
        }

        private static ParsedBuild parse(String parser, String log) {
            return switch (parser) {
                case "maven" -> MavenOutputParser.parse(log);
                case "gradle" -> GradleOutputParser.parse(log);
                case "jest" -> JestOutputParser.parse(log);
                case "pytest" -> PyprojectOutputParser.parse(log);
                default -> throw new IllegalArgumentException("unknown fixture parser: " + parser);
            };
        }
    }
}
