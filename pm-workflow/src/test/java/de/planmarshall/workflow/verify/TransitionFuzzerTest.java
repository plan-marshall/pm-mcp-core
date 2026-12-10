/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.stream.IntStream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The seeded transition fuzzer (PM-TEST-3): it finds the dead state planted in {@code planted-dead-state.pmwf} and
 * names it with its location and a witnessing assignment, it reports nothing on the matched control
 * {@code control.pmwf} with the same seed, and the same configuration gives the same report.
 */
// The contract of this class is the fixture paths and the planted state and guard; the seed and the runs and steps
// bounds are the test's own fuzzing inputs.
@DisplayName("TransitionFuzzer")
class TransitionFuzzerTest {

    private static final String PLANTED = "verify/fuzz/planted-dead-state.pmwf";

    private static final String CONTROL = "verify/fuzz/control.pmwf";

    private static final String PLANTED_GUARD = "        guard in_worktree";

    private static final String DEAD_STATE = "verify.gate";

    private static final long SEED = 42L;

    private static final int RUNS = 64;

    private static final int MAX_STEPS = 16;

    private static final FuzzConfiguration CONFIGURATION = new FuzzConfiguration(SEED, RUNS, MAX_STEPS);

    private final TransitionFuzzer fuzzer = new TransitionFuzzer();

    private static WorkflowDefinition planted() {
        return VerifyFixtures.parse(PLANTED);
    }

    private static WorkflowDefinition control() {
        return VerifyFixtures.parse(CONTROL);
    }

    private static int lineOf(String resource, String text) {
        var lines = VerifyFixtures.read(resource).lines().toList();
        return IntStream.range(0, lines.size())
                .filter(index -> lines.get(index).equals(text))
                .findFirst()
                .orElseThrow() + 1;
    }

    private static List<String> statements(String resource) {
        return VerifyFixtures.read(resource).lines().filter(line -> !line.startsWith("#")).toList();
    }

    @Nested
    @DisplayName("Fixtures")
    class Fixtures {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {PLANTED, CONTROL})
        @DisplayName("Should pass the static verifier")
        void shouldPassTheStaticVerifier(String resource) {
            var validator = new WorkflowValidator(TestPrimitives.registry(), List.of("verify.entry"),
                    TestPrimitives.entityKinds(), QuestionClassRegistry.defaults(), SchemaRegistry.defaults(),
                    TestPrimitives.catalog());

            var result = validator.verify(VerifyFixtures.parse(resource));

            assertAll(() -> assertTrue(result.passed(), "the fixture passes the static verifier"),
                    () -> assertEquals(List.of(), result.violations(), "the fixture has no violation"));
        }

        @Test
        @DisplayName("Should differ only in the planted guard")
        void shouldDifferOnlyInThePlantedGuard() {
            var planted = statements(PLANTED);

            var withoutGuard = planted.stream().filter(line -> !PLANTED_GUARD.equals(line)).toList();

            assertAll(() -> assertEquals(planted.size() - 1, withoutGuard.size(),
                            "the planted unit states exactly one more line"),
                    () -> assertEquals(statements(CONTROL), withoutGuard,
                            "the remaining statements match the control"));
        }
    }

    @Nested
    @DisplayName("Dead states")
    class DeadStates {

        @Test
        @DisplayName("Should find the planted dead state with its location and a witnessing assignment")
        void shouldFindThePlantedDeadState() {
            var report = fuzzer.fuzz(planted(), CONFIGURATION);

            assertTrue(report.foundDeadState(), "the fuzzer finds the planted dead state");
            assertEquals(1, report.deadStates().size(), "the fuzzer reports one dead state");
            var dead = report.deadStates().getFirst();
            assertAll(() -> assertEquals(DEAD_STATE, dead.stateId(),
                            "the fuzzer names the planted dead state"),
                    () -> assertEquals(PLANTED, dead.location().resourceName(),
                            "the dead state is located in the planted unit"),
                    () -> assertEquals(lineOf(PLANTED, "state " + DEAD_STATE), dead.location().line(),
                            "the location names the line of the state declaration"),
                    () -> assertEquals(Boolean.FALSE, dead.assignment().get(UnitGraph.IN_WORKTREE),
                            "the witness assigns in_worktree false"),
                    () -> assertTrue(dead.run() >= 1 && dead.run() <= RUNS,
                            "the witness run lies within the runs"),
                    () -> assertEquals(CONFIGURATION, report.configuration(),
                            "the report keeps the fuzzing configuration"),
                    () -> assertEquals(RUNS, report.runsExecuted(), "the fuzzer executes every configured run"));
        }

        @Test
        @DisplayName("Should draw the guard atoms of the unit in the order of their first occurrence")
        void shouldDrawEveryAtomInOrder() {
            var dead = fuzzer.fuzz(planted(), CONFIGURATION).deadStates().getFirst();

            assertEquals(List.of(UnitGraph.HAS_OPEN_FINDINGS, UnitGraph.PREDICATE_PREFIX + TestPrimitives.READY,
                            UnitGraph.ALL_TASKS_COMPLETED, UnitGraph.IN_WORKTREE),
                    List.copyOf(dead.assignment().keySet()),
                    "the witness draws the atoms in first-occurrence order");
        }

        @Test
        @DisplayName("Should draw only the atoms the guards of the unit name")
        void shouldDrawOnlyTheNamedAtoms() {
            var atoms = TransitionFuzzer.atomsOf(control());

            assertEquals(List.of(UnitGraph.HAS_OPEN_FINDINGS, UnitGraph.PREDICATE_PREFIX + TestPrimitives.READY,
                            UnitGraph.ALL_TASKS_COMPLETED), atoms,
                    "only the atoms the guards of the control name");
        }

        @Test
        @DisplayName("Should count the witness run from one")
        void shouldCountTheWitnessRunFromOne() {
            var source = VerifyFixtures.read(PLANTED).replace("start verify.entry", "start " + DEAD_STATE)
                    .replace(PLANTED_GUARD, PLANTED_GUARD + " and not in_worktree");

            var report = fuzzer.fuzz(VerifyFixtures.parseSource(PLANTED, source), new FuzzConfiguration(SEED, 3, 1));

            assertAll(() -> assertEquals(List.of(DEAD_STATE),
                            report.deadStates().stream().map(DeadState::stateId).toList(),
                            "the planted state is the only dead state"),
                    () -> assertEquals(1, report.deadStates().getFirst().run(), "the witness is found in run one"),
                    () -> assertEquals(3, report.runsExecuted(), "three runs are executed as configured"));
        }

        @Test
        @DisplayName("Should report no dead state on the control with the same seed")
        void shouldReportNothingOnTheControl() {
            var report = fuzzer.fuzz(control(), CONFIGURATION);

            assertAll(() -> assertFalse(report.foundDeadState(), "the control has no dead state"),
                    () -> assertEquals(RUNS, report.runsExecuted(), "the control executes every configured run"));
        }

        @Test
        @DisplayName("Should not report the planted state when a sub-workflow can step out of it")
        void shouldTakeTheImplicitStepOut() {
            var source = VerifyFixtures.read(PLANTED).replace("scope entity", "scope subworkflow");

            var report = fuzzer.fuzz(VerifyFixtures.parseSource(PLANTED, source), CONFIGURATION);

            assertFalse(report.foundDeadState(), "the step-out keeps the state from dying");
        }

        @Test
        @DisplayName("Should walk a unit with entries from each entry-bound state, under the same assignment")
        void shouldWalkFromEachEntry() {
            var bothEntries = VerifyFixtures.read(PLANTED).replace("start verify.entry",
                    "entry first -> verify.done\nentry second -> " + DEAD_STATE);
            var firstEntryOnly = VerifyFixtures.read(PLANTED).replace("start verify.entry",
                    "entry first -> verify.done");

            var report = fuzzer.fuzz(VerifyFixtures.parseSource(PLANTED, bothEntries), CONFIGURATION);
            var control = fuzzer.fuzz(VerifyFixtures.parseSource(PLANTED, firstEntryOnly), CONFIGURATION);

            assertAll(() -> assertEquals(List.of(DEAD_STATE),
                            report.deadStates().stream().map(DeadState::stateId).toList(),
                            "the second entry reaches the dead state"),
                    () -> assertEquals(Boolean.FALSE, report.deadStates().getFirst().assignment()
                            .get(UnitGraph.IN_WORKTREE), "the witness still assigns in_worktree false"),
                    () -> assertFalse(control.foundDeadState(), "the first entry alone finds no dead state"),
                    () -> assertEquals(RUNS, report.runsExecuted(), "the report executes every configured run"));
        }

        @Test
        @DisplayName("Should stop a run at the greatest number of steps")
        void shouldStopAtTheGreatestNumberOfSteps() {
            var report = fuzzer.fuzz(planted(), new FuzzConfiguration(SEED, RUNS, 1));

            assertFalse(report.foundDeadState(), "a one-step run finds no dead state");
        }
    }

    @Nested
    @DisplayName("Seeds")
    class Seeds {

        @Test
        @DisplayName("Should give equal reports for the same seed")
        void shouldGiveEqualReportsForTheSameSeed() {
            var first = fuzzer.fuzz(planted(), CONFIGURATION);

            var second = fuzzer.fuzz(planted(), CONFIGURATION);

            assertEquals(first, second, "the same seed gives the same fuzz report");
        }

        @ParameterizedTest(name = "seed {0}")
        @ValueSource(longs = {1L, 7L, -3L, Long.MAX_VALUE})
        @DisplayName("Should find the planted state with a different seed within the configured runs")
        void shouldFindThePlantedStateWithAnotherSeed(long seed) {
            var report = fuzzer.fuzz(planted(), new FuzzConfiguration(seed, RUNS, MAX_STEPS));

            assertAll(() -> assertEquals(List.of(DEAD_STATE),
                            report.deadStates().stream().map(DeadState::stateId).toList(),
                            "the other seed finds the planted state"),
                    () -> assertFalse(report.deadStates().getFirst().assignment().get(UnitGraph.IN_WORKTREE),
                            "the seeded witness assigns in_worktree false"));
        }
    }

    @Nested
    @DisplayName("Configuration")
    class Configuration {

        @ParameterizedTest(name = "runs {0}, maxSteps {1}")
        @CsvSource({"0, 16", "-1, 16", "64, 0", "64, -5"})
        @DisplayName("Should refuse a count that is not positive")
        void shouldRefuseANonPositiveCount(int runs, int maxSteps) {
            assertThrows(IllegalArgumentException.class, () -> new FuzzConfiguration(SEED, runs, maxSteps),
                    "a non-positive count is refused");
        }

        @Test
        @DisplayName("Should refuse a missing argument")
        void shouldRefuseAMissingArgument() {
            var definition = planted();

            assertAll(() -> assertThrows(NullPointerException.class, () -> fuzzer.fuzz(null, CONFIGURATION),
                            "a missing unit definition is refused"),
                    () -> assertThrows(NullPointerException.class, () -> fuzzer.fuzz(definition, null),
                            "a missing configuration is refused"));
        }
    }
}
