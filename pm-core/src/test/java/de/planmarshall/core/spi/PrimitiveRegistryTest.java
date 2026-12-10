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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.spi.PrimitiveRegistrationException.Reason;

// The contract of this class is the fixture ids, the reason id grammar's 32- and 33-character bound, the refusal
// reasons and the asserted messages.
@DisplayName("Registry of primitives")
class PrimitiveRegistryTest {

    @AfterEach
    void resetWireName() {
        ReasonPrimitives.resetWireName();
    }

    static List<TestPrimitives.Refusal> refused() {
        return Stream.concat(TestPrimitives.refused().stream(), ReasonPrimitives.refused().stream()).toList();
    }

    private static List<Primitive<?, ?>> wellFormedWithJobStarting() {
        var primitives = new ArrayList<>(TestPrimitives.wellFormed());
        primitives.add(new TestPrimitives.StartJob());
        return primitives;
    }

    private static PrimitiveRegistrationException refusalOf(List<? extends Primitive<?, ?>> primitives) {
        return assertThrows(PrimitiveRegistrationException.class, () -> new PrimitiveRegistry(primitives),
                "malformed primitives are refused at construction");
    }

    @Nested
    @DisplayName("The condition kind of a reason is read without a cast")
    class ConditionKindBranches {

        @Test
        @DisplayName("a condition kind that is no Optional is refused as unmappable, and the detail says so")
        void noOptionalConditionKind() {
            var refusal = refusalOf(List.of(ReasonPrimitives.noOptionalCondition()));

            assertAll(
                    () -> assertEquals(Reason.UNMAPPABLE_REASON_CONDITION, refusal.getReason(),
                            "a missing Optional is an unmappable condition"),
                    () -> assertTrue(refusal.getMessage().contains("condition kind that is no Optional"),
                            "the detail names the missing Optional"));
        }

        @Test
        @DisplayName("a condition kind whose payload is no string is refused as unmappable, and the detail says so")
        void nonStringConditionKind() {
            var refusal = refusalOf(List.of(ReasonPrimitives.nonStringCondition()));

            assertAll(
                    () -> assertEquals(Reason.UNMAPPABLE_REASON_CONDITION, refusal.getReason(),
                            "a number payload is an unmappable condition"),
                    () -> assertTrue(refusal.getMessage().contains("condition kind that is no string"),
                            "the detail names the payload that is no string"));
        }
    }

    @Nested
    @DisplayName("The reason grammar's length bound")
    class ReasonWireNameBound {

        @Test
        @DisplayName("a 32-character reason wire name registers, the longest the grammar admits")
        void acceptsTheLongest() {
            // the boundary value is the contract of the grammar
            ReasonPrimitives.switchWireName("abcdefghijklmnopqrstuvwxyz012345");
            var reasoned = ReasonPrimitives.wellFormed();

            var registry = new PrimitiveRegistry(List.of(reasoned));

            assertSame(reasoned, registry.find("test.reasoned").orElseThrow(),
                    "the 32-character reason wire name registers");
        }

        @Test
        @DisplayName("a 33-character reason wire name is refused as malformed")
        void refusesOneOverTheLongest() {
            // one over the boundary is the contract of the grammar
            ReasonPrimitives.switchWireName("abcdefghijklmnopqrstuvwxyz0123456");

            var refusal = refusalOf(List.of(ReasonPrimitives.wellFormed()));

            assertAll(
                    () -> assertEquals(Reason.MALFORMED_REASON_WIRE_NAME, refusal.getReason(),
                            "one character over the bound is malformed"),
                    () -> assertTrue(refusal.getMessage().contains("abcdefghijklmnopqrstuvwxyz0123456"),
                            "the refusal names the overlong wire name"));
        }
    }

    @Nested
    @DisplayName("Well-formed primitives register")
    class Registration {

        @Test
        @DisplayName("a primitive of every outcome class and a job-starting one are found by their ids")
        void findsEveryRegisteredPrimitive() {
            var primitives = wellFormedWithJobStarting();

            var registry = new PrimitiveRegistry(primitives);

            assertAll(primitives.stream().<Executable>map(primitive -> () -> assertSame(primitive,
                    registry.find(primitive.id()).orElseThrow(), "the registry finds the primitive by its id")));
        }

        @Test
        @DisplayName("the ids are those of the primitives, in the order they were passed")
        void listsIdsInOrder() {
            var registry = new PrimitiveRegistry(wellFormedWithJobStarting());

            assertEquals(List.of("test.complete", "test.skip-absent", "test.fail", "test.observe", "test.hand-back",
                            "test.leave", "test.start-job"), List.copyOf(registry.ids()),
                    "the registry lists the ids in the order passed");
        }

        @Test
        @DisplayName("an id no primitive has finds nothing")
        void findsNothingForUnknownId() {
            var registry = new PrimitiveRegistry(TestPrimitives.wellFormed());

            assertEquals(Optional.empty(), registry.find("test.unknown"), "an unknown id finds no primitive");
        }

        @Test
        @DisplayName("no primitives make an empty registry")
        void acceptsNoPrimitives() {
            var registry = new PrimitiveRegistry(List.of());

            assertEquals(Set.of(), registry.ids(), "an empty registry has no ids");
        }

        @Test
        @DisplayName("the set of ids cannot be changed")
        void idsAreUnmodifiable() {
            var ids = new PrimitiveRegistry(TestPrimitives.wellFormed()).ids();

            assertAll(
                    () -> assertThrows(UnsupportedOperationException.class, () -> ids.add("test.added"),
                            "the returned id set cannot be added to"),
                    () -> assertThrows(UnsupportedOperationException.class, () -> ids.remove("test.fail"),
                            "no id can be removed from the set"));
        }

        @Test
        @DisplayName("a primitive added to the collection afterwards is not registered")
        void keepsItsOwnPrimitives() {
            var primitives = new ArrayList<>(TestPrimitives.wellFormed());
            var registry = new PrimitiveRegistry(primitives);

            primitives.add(new TestPrimitives.StartJob());

            assertEquals(Optional.empty(), registry.find("test.start-job"),
                    "a primitive added afterwards is not registered");
        }

        @Test
        @DisplayName("a primitive with an attempt cap registers when its exhaustion outcome is a failure")
        void acceptsAttemptCapWithFailureExhaustion() {
            var capped = TestPrimitives.capped();

            var registry = new PrimitiveRegistry(List.of(capped));

            assertSame(capped, registry.find("test.retry-capped").orElseThrow(),
                    "the capped primitive is registered under its id");
        }

        @Test
        @DisplayName("a free parameter whose bounds meet registers, beside a component that is no free parameter")
        void acceptsFreeParameterWithMeetingBounds() {
            var exact = TestPrimitives.withParameters("test.free-exact", TestPrimitives.ExactParams.class);

            var registry = new PrimitiveRegistry(List.of(exact));

            assertSame(exact, registry.find("test.free-exact").orElseThrow(),
                    "the free-parameter primitive registers");
        }

        @ParameterizedTest(name = "with the measure {0}")
        @EnumSource(value = CycleMeasure.class, names = "ATTEMPT_CAP", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("a primitive without an attempt cap registers when it declares no exhaustion outcome")
        void acceptsOtherMeasureWithoutExhaustion(CycleMeasure measure) {
            var measured = new TestPrimitives.Measured("test.measured", measure, Optional.empty());

            var registry = new PrimitiveRegistry(List.of(measured));

            assertSame(measured, registry.find("test.measured").orElseThrow(),
                    "a non-capped measure registers with no exhaustion");
        }

        /**
         * A primitive that returns no exhaustion at all declares none, exactly like one that returns an empty one.
         */
        @Test
        @DisplayName("a primitive without an attempt cap registers when its exhaustion outcome is null")
        void acceptsMissingExhaustionWithoutAttemptCap() {
            var measured = new TestPrimitives.Measured("test.measured", CycleMeasure.NONE, null);

            var registry = new PrimitiveRegistry(List.of(measured));

            assertSame(measured, registry.find("test.measured").orElseThrow(),
                    "a missing exhaustion still registers without a cap");
        }

        @Test
        @DisplayName("a primitive whose FAILURE, SKIP or INDETERMINATE outcome declares reasons registers")
        void acceptsOutcomesThatDeclareReasons() {
            var reasoned = ReasonPrimitives.wellFormed();
            var skipping = ReasonPrimitives.wellFormedSkip();
            var indeterminate = ReasonPrimitives.wellFormedIndeterminate();

            var registry = new PrimitiveRegistry(List.of(reasoned, skipping, indeterminate));

            assertAll(
                    () -> assertSame(reasoned, registry.find("test.reasoned").orElseThrow(),
                            "the FAILURE outcome with reasons registers"),
                    () -> assertSame(skipping, registry.find("test.reasoned-skip").orElseThrow(),
                            "the SKIP outcome with reasons registers"),
                    () -> assertSame(indeterminate, registry.find("test.reasoned-indeterminate").orElseThrow(),
                            "the INDETERMINATE outcome with reasons registers"));
        }

        @Test
        @DisplayName("a missing collection and a missing primitive are refused")
        void refusesNull() {
            var withNull = Arrays.<Primitive<?, ?>>asList(TestPrimitives.capped(), null);

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> new PrimitiveRegistry(null),
                            "a null collection of primitives is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new PrimitiveRegistry(withNull),
                            "a null primitive inside the list is refused"));
        }
    }

    @Nested
    @DisplayName("Malformed primitives are refused at registration")
    class Refusals {

        @Test
        @DisplayName("the malformed primitives cover every reason of a refusal")
        void fixtureCoversEveryReason() {
            var covered = refused().stream().map(TestPrimitives.Refusal::reason).toList();

            assertEquals(EnumSet.allOf(Reason.class), EnumSet.copyOf(covered),
                    "the fixture covers every refusal reason");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.spi.PrimitiveRegistryTest#refused")
        @DisplayName("the refusal carries its reason and the id of the refused primitive")
        void refusesWithReason(TestPrimitives.Refusal refusal) {
            var thrown = refusalOf(refusal.primitives());

            assertAll(
                    () -> assertEquals(refusal.reason(), thrown.getReason(),
                            "the thrown refusal carries its reason"),
                    () -> assertEquals(refusal.refusedId(), thrown.getPrimitiveId(),
                            "the refusal names the refused primitive id"),
                    () -> assertTrue(thrown.getMessage().startsWith(refusal.reason() + ": primitive '"
                            + refusal.refusedId() + "' "), "the refusal message leads with reason and id"));
        }

        @Test
        @DisplayName("a malformed wire name decides the refusal before a reason declaration is looked at")
        void keepsOldRefusalReasonBeforeReasonChecks() {
            var thrown = refusalOf(List.of(ReasonPrimitives.oldDefectBeforeReasonDefect()));

            assertEquals(Reason.MALFORMED_WIRE_NAME, thrown.getReason(),
                    "the old wire-name refusal is the one that decides");
        }

        /**
         * An outcome's wire name may carry a hyphen, but the history line stores a reason only as letters, digits
         * and underscores. A reason the registry admitted with a hyphen would run its primitive and then fail when
         * the engine writes the history, so the registry refuses it before any workflow runs.
         */
        @Test
        @DisplayName("a reason wire name with a hyphen is refused, as the history line cannot store it (contract)")
        void refusesHyphenatedReasonWireName() {
            var thrown = refusalOf(List.of(ReasonPrimitives.hyphenatedReason()));

            assertAll(
                    () -> assertEquals(Reason.MALFORMED_REASON_WIRE_NAME, thrown.getReason(),
                            "a hyphenated reason wire name is refused"),
                    () -> assertEquals("MALFORMED_REASON_WIRE_NAME: primitive 'test.reason-hyphenated' has the "
                            + "reason OUTSIDE_FOOTPRINT with the wire name 'outside-footprint', which is not a "
                            + "lower-case identifier of letters, digits and underscores", thrown.getMessage(),
                            "the refusal names the reason and the grammar"));
        }

        @Test
        @DisplayName("a second primitive with the id of the first is refused")
        void refusesDuplicateId() {
            var first = TestPrimitives.fixed("git.commit", TestPrimitives.FailParams.class,
                    TestPrimitives.FailOutcome.class, TestPrimitives.FailOutcome.FAILED);
            var second = TestPrimitives.fixed("git.commit", TestPrimitives.SkipParams.class,
                    TestPrimitives.SkipOutcome.class, TestPrimitives.SkipOutcome.SKIPPED_NO_INPUT);

            var thrown = refusalOf(List.of(first, second));

            assertAll(
                    () -> assertEquals(Reason.DUPLICATE_ID, thrown.getReason(),
                            "a duplicated id is refused as a duplicate"),
                    () -> assertEquals("git.commit", thrown.getPrimitiveId(),
                            "the refusal names the second primitive id"));
        }

        @Test
        @DisplayName("an outcome type without a constant is refused as an open outcome set")
        void refusesOpenOutcomeSet() {
            var open = new TestPrimitives.Fixed<TestPrimitives.FailParams, TestPrimitives.NoOutcome>("git.commit",
                    TestPrimitives.FailParams.class, TestPrimitives.NoOutcome.class, null);

            var thrown = refusalOf(List.of(open));

            assertEquals(Reason.OPEN_OUTCOME_SET, thrown.getReason(),
                    "an outcome type without a constant is refused");
        }

        @Test
        @DisplayName("a primitive that enqueues a job without a job-starting outcome is refused")
        void refusesUndeclaredJobSideEffect() {
            var thrown = refusalOf(List.of(TestPrimitives.enqueuingWithoutJobStartingOutcome()));

            assertEquals(Reason.UNDECLARED_JOB_SIDE_EFFECT, thrown.getReason(),
                    "a job side effect without the outcome is refused");
        }

        static Stream<Arguments> malformedFreeParameters() {
            return Stream.of(
                    Arguments.of(TestPrimitives.NumberParams.class,
                            "declares the free parameter 'count', which is of the type int and not a text"),
                    Arguments.of(TestPrimitives.NegativeLeastParams.class,
                            "declares the free parameter 'subject', which has the negative least length -1"),
                    Arguments.of(TestPrimitives.NegativeGreatestParams.class,
                            "declares the free parameter 'subject', which has the negative greatest length -1"),
                    Arguments.of(TestPrimitives.InvertedParams.class,
                            "declares the free parameter 'subject', which has the least length 5 above the greatest "
                                    + "length 4"));
        }

        @ParameterizedTest(name = "{1}")
        @MethodSource("malformedFreeParameters")
        @DisplayName("the refusal of a free parameter names the parameter and what is wrong with it")
        void refusesMalformedFreeParameter(Class<? extends Record> parameterType, String detail) {
            var thrown = refusalOf(List.of(TestPrimitives.withParameters("test.free", parameterType)));

            assertAll(
                    () -> assertEquals(Reason.MALFORMED_FREE_PARAMETER, thrown.getReason(),
                            "a malformed free parameter is refused"),
                    () -> assertEquals("MALFORMED_FREE_PARAMETER: primitive 'test.free' " + detail,
                            thrown.getMessage(), "the refusal names the parameter and its defect"));
        }

        /**
         * A primitive without an attempt cap never spends one, so an exhaustion outcome it names is one no pass can
         * return: a workflow that routes on it would wait for an outcome that never comes (PM-IMPL-5).
         */
        @Test
        @DisplayName("an exhaustion outcome on a primitive without an attempt cap is refused, and named")
        void refusesExhaustionWithoutAttemptCap() {
            var measured = new TestPrimitives.Measured("test.measured", CycleMeasure.STEP_LIST, Optional.of("failed"));

            var thrown = refusalOf(List.of(measured));

            assertAll(
                    () -> assertEquals(Reason.EXHAUSTION_OUTCOME_WITHOUT_ATTEMPT_CAP, thrown.getReason(),
                            "an exhaustion outcome without a cap is refused"),
                    () -> assertTrue(thrown.getMessage().contains("'failed'"),
                            "the refusal names the exhaustion outcome"),
                    () -> assertTrue(thrown.getMessage().contains("STEP_LIST"),
                            "the refusal names the cycle measure"));
        }

        /**
         * A cycle the engine chains ends only because the measure of a primitive on it runs out. With an attempt
         * cap that is the outcome the primitive returns once the cap is spent: if that outcome were a success, the
         * workflow could route it back into the cycle and the cap would end nothing (PM-IMPL-5).
         */
        @Test
        @DisplayName("an attempt cap whose exhaustion outcome is not of class FAILURE is refused")
        void refusesAttemptCapWithoutFailureExhaustion() {
            var thrown = refusalOf(List.of(TestPrimitives.cappedWithSuccessAsExhaustion()));

            assertEquals(Reason.ATTEMPT_CAP_WITHOUT_FAILURE_EXHAUSTION, thrown.getReason(),
                    "a cap whose exhaustion is no failure is refused");
        }

        /**
         * A retry is worth a pass only when an event can have changed the outcome since the last one. A primitive
         * that leaves the event open cannot be told from one that waits for nothing, so it is refused before a
         * workflow can retry it (PM-IMPL-5).
         */
        @Test
        @DisplayName("a primitive that declares no awaited event is refused")
        void refusesMissingAwaitedEvent() {
            var thrown = refusalOf(List.of(TestPrimitives.awaitingNothingDeclared()));

            assertEquals(Reason.MISSING_AWAITED_EVENT, thrown.getReason(),
                    "a primitive awaiting no declared event is refused");
        }

        @Test
        @DisplayName("one malformed primitive after well-formed ones leaves no registry, and is the one named")
        void refusesAllForOneMalformed() {
            var primitives = wellFormedWithJobStarting();
            primitives.add(TestPrimitives.awaitingNothingDeclared());

            var thrown = refusalOf(primitives);

            assertEquals("test.await-undeclared", thrown.getPrimitiveId(),
                    "the malformed primitive is the one named");
        }
    }
}
