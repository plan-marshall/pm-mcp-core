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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.build.GateFacts.DegradedDimension;
import de.planmarshall.core.build.GateFacts.ParityDimension;
import de.planmarshall.core.build.GateFacts.Uncovered;
import de.planmarshall.core.build.GateScope.WholeTreeGateVerb;
import de.planmarshall.core.build.StructuralLimits.AnalysisLimit;

/**
 * The ported gate-coverage cases of the original {@code _gate_coverage.py} and its suites (PM-TEST-2): the boundary
 * verdict, the structural limit per checked analysis kind, the uncovered dimensions split by reason, the recorded parity
 * population and the gate scope. The expected values are the plain-file fixtures below {@code ported/gate}.
 *
 * @since 0.1
 */
@DisplayName("Gate coverage facts")
class GateCoverageTest {

    private static final Map<?, ?> FIXTURE = GateFixtures.load("gate-coverage-cases.json");

    @Nested
    @DisplayName("the boundary verdict")
    class BoundaryVerdict {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("coverage_cases")).stream()
                    .map(GateCoverageTest.BoundaryVerdict::argument);
        }

        private static Arguments argument(Map<?, ?> item) {
            var degraded = new ArrayList<DegradedDimension>();
            for (Map<?, ?> entry : GateFixtures.objects(item.get("degraded"))) {
                degraded.add(new DegradedDimension(GateFixtures.string(entry, "dimension"),
                        GateFixtures.string(entry, "reason")));
            }
            return Arguments.of(GateFixtures.string(item, "id"), GateFixtures.strings(item, "checked"), degraded,
                    GateFixtures.strings(item, "emptyScope"), GateFixtures.string(item, "expected"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("the verdict is COMPLETE, PARTIAL or UNKNOWN as the fixture derives it")
        void verdictIsDerived(String id, List<String> checked, List<DegradedDimension> degraded,
                List<String> emptyScope, String expected) {
            var facts = GateFacts.derive(checked, degraded, emptyScope, null, null);

            assertEquals(GateCoverage.valueOf(expected), facts.gateCoverage(), "the verdict matches the fixture case");
        }

        @Test
        @DisplayName("an empty boundary certifies nothing and is UNKNOWN, never COMPLETE")
        void emptyBoundaryIsUnknown() {
            var facts = GateFacts.derive(List.of(), List.of(), List.of(), null, null);

            assertEquals(GateCoverage.UNKNOWN, facts.gateCoverage(), "an empty boundary is the explicit unknown");
        }

        @Test
        @DisplayName("an empty-scope record is not an affirmative coverage signal")
        void emptyScopeAloneIsUnknown() {
            var facts = GateFacts.derive(List.of(), List.of(), List.of("mypy(production)"), null, null);

            assertEquals(GateCoverage.UNKNOWN, facts.gateCoverage(), "an empty scope alone certifies nothing");
        }

        @Test
        @DisplayName("a degraded dimension makes the verdict PARTIAL and is kept with its reason")
        void degradedIsPartial() {
            var facts = GateFacts.derive(List.of("mypy(production)"),
                    List.of(new DegradedDimension("mypy(test)", "freshness suspect")), List.of(), null, null);

            assertEquals(GateCoverage.PARTIAL, facts.gateCoverage(), "a degraded dimension makes it partial");
            assertEquals(List.of("mypy(test)"), facts.degraded().stream().map(DegradedDimension::dimension).toList(),
                    "the degraded dimension is named with its reason");
        }

        @Test
        @DisplayName("a dimension that could have run at this scope and was not attempted is degraded")
        void dimensionThatCouldHaveRunIsDegraded() {
            // Contract: registered dimension stems; the gate performs all three, and mypy needs a wider scope.
            var facts = GateFacts.derive(List.of("ruff"), List.of(), List.of(), Set.of("ruff", "module-tests"),
                    Set.of("ruff", "module-tests", "mypy"));

            assertAll("the dimension that did not run",
                    () -> assertEquals(GateCoverage.PARTIAL, facts.gateCoverage(), "the verdict is no longer complete"),
                    () -> assertEquals(List.of("module-tests"),
                            facts.degraded().stream().map(DegradedDimension::dimension).toList(),
                            "the dimension that did not run is named"),
                    () -> assertTrue(facts.degraded().getFirst().reason().contains("not attempted"),
                            "the reason says that it was not attempted"),
                    () -> assertEquals(List.of("mypy"), facts.uncovered().notAtThisScope(),
                            "a dimension of a wider scope stays uncovered"));
        }

        @Test
        @DisplayName("an attempted dimension and an undeclared scope degrade nothing")
        void attemptedOrUndeclaredDimensionIsNotDegraded() {
            // Contract: registered dimension stems, one checked with its scope suffix and one over an empty scope.
            var attempted = GateFacts.derive(List.of("ruff [test]"), List.of(), List.of("module-tests"),
                    Set.of("ruff", "module-tests"), Set.of("ruff", "module-tests"));
            var undeclaredScope = GateFacts.derive(List.of("ruff"), List.of(), List.of(), null,
                    Set.of("ruff", "module-tests"));
            var undeclaredGate = GateFacts.derive(List.of("ruff"), List.of(), List.of(),
                    Set.of("ruff", "module-tests"), null);

            assertAll("the runs without a degraded dimension",
                    () -> assertEquals(GateCoverage.COMPLETE, attempted.gateCoverage(),
                            "every dimension of the gate was attempted"),
                    () -> assertEquals(GateCoverage.COMPLETE, undeclaredScope.gateCoverage(),
                            "an undeclared scope keeps the verdict"),
                    () -> assertEquals(GateCoverage.COMPLETE, undeclaredGate.gateCoverage(),
                            "an undeclared gate keeps the verdict"));
        }

        @Test
        @DisplayName("a non-partial verdict cannot carry a degraded dimension")
        void nonPartialRejectsDegraded() {
            var builder = GateFacts.builder()
                    .gateCoverage(GateCoverage.COMPLETE)
                    .degraded(List.of(new DegradedDimension("ruff", "reason")))
                    .emptyScope(List.of())
                    .structuralLimits(Map.of())
                    .uncovered(new Uncovered(List.of(), List.of(), List.of()))
                    .parityPopulation(GateFacts.recordedParityPopulation())
                    .skippedTests(List.of())
                    .sideState(GateFacts.SideState.none())
                    .uncoveredChanges(UncoveredChanges.emptyDerived());

            var thrown = assertThrows(IllegalArgumentException.class, builder::build,
                    "a COMPLETE verdict refuses a degraded dimension");

            assertTrue(thrown.getMessage().contains("PARTIAL"), "the refusal names the PARTIAL invariant");
        }
    }

    @Nested
    @DisplayName("the structural limits")
    class Limits {

        @ParameterizedTest(name = "{0}")
        @MethodSource("stems")
        @DisplayName("a recorded dimension is keyed by the text before its scope suffix")
        void stemStripsSuffix(String id, String dimension, String stem) {
            assertEquals(stem, StructuralLimits.stem(dimension), "the analysis-kind stem matches the fixture");
        }

        static Stream<Arguments> stems() {
            return GateFixtures.objects(FIXTURE.get("limit_cases")).stream()
                    .filter(item -> item.containsKey("dimension"))
                    .map(item -> Arguments.of(GateFixtures.string(item, "id"),
                            GateFixtures.string(item, "dimension"), GateFixtures.string(item, "stem")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("renderedCases")
        @DisplayName("the limit block is derived from the checked dimensions, one entry per kind")
        void limitsAreDerived(String id, List<String> checked, List<String> expectedStems, List<String> rendered) {
            Map<String, String> limits = StructuralLimits.forDimensions(checked);

            assertEquals(expectedStems, List.copyOf(limits.keySet()), "the limit keys follow the fixture stems");
            for (int index = 0; index < rendered.size(); index++) {
                String expected = rendered.get(index);
                String actual = limits.get(expectedStems.get(index));
                if ("UNKNOWN".equals(expected)) {
                    assertEquals(StructuralLimits.UNKNOWN, actual, "an unregistered kind is UNKNOWN, not omitted");
                } else {
                    assertEquals(expected, actual, "the registered limit is the fixture's sentence");
                }
            }
        }

        static Stream<Arguments> renderedCases() {
            return GateFixtures.objects(FIXTURE.get("limit_cases")).stream()
                    .filter(item -> item.containsKey("checked"))
                    .map(item -> Arguments.of(GateFixtures.string(item, "id"),
                            GateFixtures.strings(item, "checked"), GateFixtures.strings(item, "stems"),
                            GateFixtures.strings(item, "rendered")));
        }

        @Test
        @DisplayName("every registered analysis states what its green cannot evaluate")
        void everyRegisteredKindStatesItsLimit() {
            for (String kind : StructuralLimits.registeredKinds()) {
                AnalysisLimit limit = StructuralLimits.limit(kind).orElseThrow();
                assertAll("the registered limit of " + kind,
                        () -> assertFalse(limit.analysis().isBlank(), "the limit names the analysis"),
                        () -> assertFalse(limit.cannotEvaluate().isBlank(), "the limit names what it cannot decide"));
            }
        }

        @Test
        @DisplayName("the limits name defect classes, never scope statements")
        void limitsNameDefectClasses() {
            var typing = StructuralLimits.limit("mypy(production)").orElseThrow();
            var tests = StructuralLimits.limit("module-tests").orElseThrow();
            var lint = StructuralLimits.limit("plugin-doctor").orElseThrow();

            assertAll("the ported limit texts",
                    () -> assertTrue(typing.cannotEvaluate().toLowerCase().contains("correct"),
                            "type analysis cannot decide the correct value"),
                    () -> assertTrue(tests.cannotEvaluate().toLowerCase().contains("no test"),
                            "test execution is silent on inputs no test supplies"),
                    () -> assertTrue(lint.cannotEvaluate().toLowerCase().contains("true"),
                            "structural lint never checks whether a claim is true"));
        }
    }

    @Nested
    @DisplayName("the uncovered dimensions")
    class UncoveredDimensions {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("uncovered_cases")).stream()
                    .map(GateCoverageTest.UncoveredDimensions::argument);
        }

        private static Arguments argument(Map<?, ?> item) {
            Object couldRun = item.get("couldRun");
            Object gateDimensions = item.get("gateDimensions");
            var attempted = new LinkedHashSet<String>();
            attempted.addAll(GateFixtures.strings(item, "checked"));
            for (Map<?, ?> entry : GateFixtures.objects(item.get("degraded"))) {
                attempted.add(GateFixtures.string(entry, "dimension"));
            }
            attempted.addAll(GateFixtures.strings(item, "emptyScope"));
            return Arguments.of(GateFixtures.string(item, "id"), attempted,
                    couldRun == null ? null : Set.copyOf(GateFixtures.strings(item, "couldRun")),
                    gateDimensions == null ? null : Set.copyOf(GateFixtures.strings(item, "gateDimensions")),
                    GateFixtures.strings(item, "notAtThisScope"), GateFixtures.strings(item, "notByThisGate"),
                    GateFixtures.strings(item, "undeclared"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("the uncovered dimensions are split by why, each reason implying its remedy")
        void splitByReason(String id, Set<String> attempted, Set<String> couldRun, Set<String> gateDimensions,
                List<String> notAtThisScope, List<String> notByThisGate, List<String> undeclared) {
            Uncovered uncovered = Uncovered.split(gateDimensions, couldRun, attempted);

            assertAll("the uncovered split of " + id,
                    () -> assertEquals(notAtThisScope, uncovered.notAtThisScope(),
                            "the scope-limited dimensions match the fixture"),
                    () -> assertEquals(notByThisGate, uncovered.notByThisGate(),
                            "the never-performed dimensions match the fixture"),
                    () -> assertEquals(undeclared, uncovered.undeclared(),
                            "the undeclared candidates match the fixture"));
        }

        @Test
        @DisplayName("an undeclared scope names its candidates instead of an empty split")
        void undeclaredIsNotEmpty() {
            Uncovered uncovered = Uncovered.split(null, null, Set.of("ruff"));

            assertFalse(uncovered.undeclared().isEmpty(), "an undeclared scope names the unclassified candidates");
            assertTrue(uncovered.notAtThisScope().isEmpty(), "an undeclared scope claims no scope-limited set");
            assertTrue(uncovered.notByThisGate().isEmpty(), "an undeclared scope claims no never-performed set");
        }

        @Test
        @DisplayName("a degraded dimension is not also reported as uncovered")
        void degradedIsNotUncovered() {
            Set<String> gateDimensions = Set.copyOf(StructuralLimits.registeredKinds());
            Set<String> couldRun = new LinkedHashSet<>(gateDimensions);
            couldRun.remove("mypy(production)");
            Uncovered uncovered = Uncovered.split(gateDimensions, couldRun,
                    Set.of("ruff", "mypy(production)"));

            assertAll("a degraded dimension is reported by PARTIAL alone",
                    () -> assertFalse(uncovered.notAtThisScope().contains("mypy(production)"),
                            "the degraded dimension is not scope-limited"),
                    () -> assertFalse(uncovered.notByThisGate().contains("mypy(production)"),
                            "the degraded dimension is not never-performed"));
        }
    }

    @Nested
    @DisplayName("the parity population")
    class Parity {

        @Test
        @DisplayName("the recorded table is non-empty and matches the fixture")
        void recordedTableMatchesFixture() {
            List<ParityDimension> expected = GateFixtures.objects(FIXTURE.get("parity_population")).stream()
                    .map(item -> new ParityDimension(GateFixtures.string(item, "dimension"),
                            relation(GateFixtures.string(item, "relation"))))
                    .toList();

            assertEquals(expected, GateFacts.recordedParityPopulation(),
                    "the recorded parity population is the fixture's table");
            assertFalse(GateFacts.recordedParityPopulation().isEmpty(), "the parity population must be non-empty");
        }

        @Test
        @DisplayName("the table spans the scope and freshness axes")
        void tableSpansBothAxes() {
            Set<String> dimensions = GateFacts.recordedParityPopulation().stream()
                    .map(ParityDimension::dimension).collect(Collectors.toUnmodifiableSet());

            assertAll("the parity axes",
                    () -> assertTrue(dimensions.contains("freshness"), "the freshness axis is recorded"),
                    () -> assertTrue(dimensions.contains("coverage-boundary"), "the boundary axis is recorded"),
                    () -> assertTrue(dimensions.contains("mypy-production"), "a scope axis is recorded"));
        }

        private static ParityDimension.Relation relation(String wire) {
            for (ParityDimension.Relation relation : ParityDimension.Relation.values()) {
                if (relation.wire().equals(wire)) {
                    return relation;
                }
            }
            throw new IllegalArgumentException("unknown parity relation: " + wire);
        }
    }

    @Nested
    @DisplayName("the gate scope")
    class Scope {

        static Stream<Arguments> cases() {
            return GateFixtures.objects(FIXTURE.get("scope_cases")).stream()
                    .map(item -> Arguments.of(GateFixtures.string(item, "id"),
                            GateFixtures.string(item, "module"), GateFixtures.string(item, "runVerb"),
                            WholeTreeGateVerb.valueOf(GateFixtures.string(item, "requiredVerb")),
                            Boolean.parseBoolean(GateFixtures.string(item, "satisfied"))));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("cases")
        @DisplayName("a whole-tree gate needs a whole-tree run of that same verb")
        void scopeSatisfaction(String id, String module, String runVerb, WholeTreeGateVerb required,
                boolean satisfied) {
            GateScope scope = GateScope.of(module);

            assertEquals(satisfied, scope.satisfiesWholeTreeGate(required, runVerb),
                    "the scope satisfaction matches the fixture");
        }

        @Test
        @DisplayName("the scope is read from the module argument, never from the verb")
        void scopeReadsTheModuleOnly() {
            assertAll("the scope records its module",
                    () -> assertTrue(GateScope.of(null).wholeTree(), "an absent module is the whole tree"),
                    () -> assertFalse(GateScope.of("pm-core").wholeTree(), "a present module is that module only"));
        }
    }
}
