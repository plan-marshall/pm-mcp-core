/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.spi.TestPrimitives.CompleteOutcome;
import de.planmarshall.core.spi.TestPrimitives.CompleteParams;
import de.planmarshall.core.spi.TestPrimitives.FailOutcome;
import de.planmarshall.core.spi.TestPrimitives.StartJobParams;
import de.planmarshall.core.testing.generators.CoreGenerators;

@EnableGeneratorController
@DisplayName("Contract of the primitive SPI")
class PrimitiveContractTest {

    // static: an arbitrary scope id, only carried into the facts it is compared with.
    private static final String PLAN_ID = "p" + CoreGenerators.lowerCaseWords(3, 10).next();

    // static: an arbitrary subject, only carried into the facts it is compared with.
    private static final String SUBJECT = Generators.letterStrings(5, 20).next();

    // static: derived from SUBJECT so the later value cannot collide with the one it replaces.
    private static final String OTHER_SUBJECT = SUBJECT + "-" + Generators.letterStrings(1, 5).next();

    // static: an arbitrary fact name, only inserted after the copy and never compared.
    private static final String ADDED_FACT = "fact-" + Generators.letterStrings(3, 10).next();

    // static: an arbitrary fact value, only inserted after the copy and never compared.
    private static final String LATER_VALUE = Generators.letterStrings(5, 20).next();

    static List<TestPrimitives.Case> oneForEveryOutcomeClass() {
        return TestPrimitives.oneForEveryOutcomeClass();
    }

    @Nested
    @DisplayName("A primitive of every outcome class runs through the SPI")
    class EveryOutcomeClass {

        @Test
        @DisplayName("the test primitives cover every outcome class exactly once")
        void fixtureCoversEveryOutcomeClass() {
            var covered = oneForEveryOutcomeClass().stream()
                    .map(TestPrimitives.Case::outcomeClass)
                    .toList();

            assertAll(
                    () -> assertEquals(OutcomeClass.values().length, covered.size(),
                            "the fixture has one case per outcome class"),
                    () -> assertEquals(EnumSet.allOf(OutcomeClass.class), EnumSet.copyOf(covered),
                            "the cases cover every outcome class"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.spi.PrimitiveContractTest#oneForEveryOutcomeClass")
        @DisplayName("execute returns the outcome with its class and its wire name")
        void returnsOutcomeOfItsClass(TestPrimitives.Case testCase) {
            var result = TestPrimitives.run(testCase.primitive(), TestPrimitives.scope(PLAN_ID),
                    testCase.parameters());

            assertAll(
                    () -> assertEquals(testCase.outcomeClass(), result.outcome().outcomeClass(),
                            "the outcome reports the class of its case"),
                    () -> assertEquals(testCase.wireName(), result.outcome().wireName(),
                            "the outcome wire name matches the case"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.spi.PrimitiveContractTest#oneForEveryOutcomeClass")
        @DisplayName("the outcome a primitive returns is a constant of its declared outcome type")
        void outcomeBelongsToDeclaredType(TestPrimitives.Case testCase) {
            var result = TestPrimitives.run(testCase.primitive(), TestPrimitives.scope(PLAN_ID),
                    testCase.parameters());

            assertEquals(testCase.primitive().outcomeType(), result.outcome().getDeclaringClass(),
                    "the returned outcome keeps the declared type");
        }

        /**
         * A step whose operation failed must never be recorded as done, and an operation whose result could not be
         * established must never be folded into a failure or a success (PM-IMPL-5). The step record is derived from
         * the class of the outcome, so the class has to reach the caller exactly as the primitive declared it.
         */
        @Test
        @DisplayName("a FAILURE and an INDETERMINATE outcome keep their own class")
        void failureAndIndeterminateKeepTheirClass() {
            var classesByWireName = oneForEveryOutcomeClass().stream()
                    .<PrimitiveOutcome>map(testCase -> TestPrimitives.run(testCase.primitive(), TestPrimitives.workspace(),
                            testCase.parameters()).outcome())
                    .collect(Collectors.toMap(PrimitiveOutcome::wireName, PrimitiveOutcome::outcomeClass));

            assertAll(
                    () -> assertEquals(OutcomeClass.FAILURE, classesByWireName.get("failed"),
                            "the failed wire name carries FAILURE"),
                    () -> assertEquals(OutcomeClass.INDETERMINATE, classesByWireName.get("unobservable"),
                            "the unobservable wire name maps to INDETERMINATE"),
                    () -> assertEquals(OutcomeClass.SUCCESS, classesByWireName.get("done"),
                            "the done wire name carries SUCCESS"));
        }
    }

    @Nested
    @DisplayName("The context names the scope of the call")
    class Scope {

        @Test
        @DisplayName("a primitive reads the identifier of the plan or epic the call addresses")
        void planScope() {
            var result = new TestPrimitives.Complete().execute(TestPrimitives.scope(PLAN_ID),
                    new CompleteParams(SUBJECT));

            assertEquals(Map.of("subject", SUBJECT, "scope", PLAN_ID), result.updatedFacts(),
                    "the plan scope is added to the facts");
        }

        @Test
        @DisplayName("the workspace scope has no identifier")
        void workspaceScope() {
            var result = new TestPrimitives.Complete().execute(TestPrimitives.workspace(),
                    new CompleteParams(SUBJECT));

            assertEquals(Map.of("subject", SUBJECT), result.updatedFacts(),
                    "a workspace scope adds no scope fact");
        }
    }

    @Nested
    @DisplayName("Defaults of the SPI")
    class Defaults {

        private final Primitive<?, ?> primitive = TestPrimitives.fixed("test.fail", TestPrimitives.FailParams.class,
                FailOutcome.class, FailOutcome.FAILED);

        @Test
        @DisplayName("a primitive that overrides nothing declares no side effect, no measure and no exhaustion")
        void primitiveDefaults() {
            assertAll(
                    () -> assertEquals(Set.of(), primitive.producedArtifacts(),
                            "no artifacts are produced by default"),
                    () -> assertEquals(Set.of(), primitive.requiredArtifacts(),
                            "no artifacts are required by default"),
                    () -> assertEquals(Set.of(), primitive.waivableGates(), "no gates are waivable by default"),
                    () -> assertFalse(primitive.enqueuesJob(), "a primitive enqueues no job by default"),
                    () -> assertEquals(CycleMeasure.NONE, primitive.cycleMeasure(),
                            "the cycle measure defaults to NONE"),
                    () -> assertEquals(Optional.empty(), primitive.exhaustionOutcome(),
                            "no exhaustion outcome is declared"));
        }

        @Test
        @DisplayName("an outcome starts no job unless it says so")
        void outcomeStartsNoJob() {
            assertFalse(FailOutcome.FAILED.startsJob(), "a plain outcome starts no job");
        }

        @Test
        @DisplayName("a job-starting primitive reports the job with its job-starting outcome")
        void jobStartingPrimitive() {
            var jobStarter = new TestPrimitives.StartJob();

            var result = jobStarter.execute(TestPrimitives.scope(PLAN_ID), new StartJobParams());

            assertAll(
                    () -> assertTrue(jobStarter.enqueuesJob(), "the job-starting primitive enqueues a job"),
                    () -> assertTrue(result.outcome().startsJob(), "the returned outcome starts a job"),
                    () -> assertEquals(TestPrimitives.SPAWNED_JOB_ID, result.spawnedJobId(),
                            "the outcome carries the spawned job_id"));
        }
    }

    @Nested
    @DisplayName("The result of an execution")
    class Result {

        static Stream<Arguments> resultsWithNull() {
            var factWithoutValue = new HashMap<String, Object>();
            factWithoutValue.put("subject", null);
            var factWithoutName = new HashMap<String, Object>();
            factWithoutName.put(null, SUBJECT);
            return Stream.of(
                    Arguments.of("outcome", (Executable) () -> new PrimitiveResult<CompleteOutcome>(null, Map.of(),
                            null)),
                    Arguments.of("updatedFacts", (Executable) () -> new PrimitiveResult<>(CompleteOutcome.DONE, null,
                            null)),
                    Arguments.of("value of a fact", (Executable) () -> new PrimitiveResult<>(CompleteOutcome.DONE,
                            factWithoutValue, null)),
                    Arguments.of("name of a fact", (Executable) () -> new PrimitiveResult<>(CompleteOutcome.DONE,
                            factWithoutName, null)));
        }

        @ParameterizedTest(name = "null {0}")
        @MethodSource("resultsWithNull")
        @DisplayName("refuses a null component and a null in a fact, naming it")
        void refusesNull(String refused, Executable construction) {
            var thrown = assertThrows(NullPointerException.class, construction,
                    "the refusal names the null component");

            assertEquals(refused, thrown.getMessage(), "the message names the refused component");
        }

        @Test
        @DisplayName("keeps its own copy of the facts")
        void copiesFacts() {
            var facts = new HashMap<String, Object>();
            facts.put("subject", SUBJECT);
            var result = new PrimitiveResult<>(CompleteOutcome.DONE, facts, null);

            facts.put("subject", OTHER_SUBJECT);
            facts.put(ADDED_FACT, LATER_VALUE);

            assertEquals(Map.of("subject", SUBJECT), result.updatedFacts(),
                    "the later fact does not leak in");
        }

        @Test
        @DisplayName("hands out facts that cannot be changed")
        void factsAreUnmodifiable() {
            var result = new PrimitiveResult<>(CompleteOutcome.DONE, Map.of("subject", SUBJECT), null);
            var facts = result.updatedFacts();

            assertThrows(UnsupportedOperationException.class, () -> facts.put(ADDED_FACT, LATER_VALUE),
                    "the returned facts are unmodifiable");
        }
    }
}
