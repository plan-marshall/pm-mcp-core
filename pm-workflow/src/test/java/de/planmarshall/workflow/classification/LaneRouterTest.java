/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.workflow.classification.LaneRoute.Lane;
import de.planmarshall.workflow.classification.LaneRoute.Signal;
import de.planmarshall.workflow.classification.LaneRoute.SignalName;
import de.planmarshall.workflow.classification.LaneRouter.Compatibility;
import de.planmarshall.workflow.classification.LaneRouter.Input;
import de.planmarshall.workflow.classification.LaneRouter.SourceKind;

@EnableGeneratorController
@DisplayName("The initial planning-lane router")
class LaneRouterTest {

    // Contract literal: the specification's example shape of a path reference with an extension.
    private static final String PATH_REFERENCE = "src/main/java/App.java";
    // Boundary literal: the specification's scan bound of 2,000 characters per line.
    private static final int MAX_LINE = 2_000;

    private static Input input(SourceKind source, String text, Compatibility compatibility, Lane minimumLane) {
        return Input.builder().sources(List.of(source)).recipeKey(null).texts(List.of(text))
                .compatibility(compatibility).minimumLane(minimumLane).build();
    }

    private static Signal signal(LaneRoute route, SignalName name) {
        return route.signals().stream().filter(signal -> signal.name() == name).findFirst()
                .orElseThrow(() -> new AssertionError("missing signal " + name));
    }

    private static String freeText() {
        return Generators.letterStrings(20, 60).next();
    }

    @Nested
    @DisplayName("Signals")
    class Signals {

        @Test
        @DisplayName("S1 source fires when no source is pre-specified and the request is not concrete")
        void s1SourceFires() {
            var route = LaneRouter.route(input(SourceKind.DESCRIPTION, freeText(), Compatibility.SMART_AND_ASK,
                    Lane.LIGHT)).orElseThrow();

            var s1 = signal(route, SignalName.S1_SOURCE);
            assertAll(
                    () -> assertTrue(s1.fired(), "the S1 signal should fire"),
                    () -> assertEquals(LaneRouter.NOT_PRE_SPECIFIED, s1.value(), "S1 names no preselected source"),
                    () -> assertEquals(Lane.DEEP, route.lane(), "a fired signal routes the deep lane"));
        }

        @Test
        @DisplayName("S1 source does not fire when a lesson is pre-specified")
        void s1SourceDoesNotFireForLesson() {
            var route = LaneRouter.route(input(SourceKind.LESSON, freeText(), Compatibility.SMART_AND_ASK,
                    Lane.LIGHT)).orElseThrow();

            var s1 = signal(route, SignalName.S1_SOURCE);
            assertAll(
                    () -> assertFalse(s1.fired(), "the S1 signal should not fire"),
                    () -> assertEquals(LaneRouter.PRE_SPECIFIED, s1.value(), "S1 names the lesson source"));
        }

        @Test
        @DisplayName("S1 source does not fire when an epic row is pre-specified")
        void s1SourceDoesNotFireForEpicRow() {
            var route = LaneRouter.route(input(SourceKind.EPIC_ROW, freeText(), Compatibility.SMART_AND_ASK,
                    Lane.LIGHT)).orElseThrow();

            var s1 = signal(route, SignalName.S1_SOURCE);
            assertAll(
                    () -> assertFalse(s1.fired(), "the S1 signal should not fire"),
                    () -> assertEquals(LaneRouter.PRE_SPECIFIED, s1.value(),
                            "the S1 signal should name the epic row source"));
        }

        @Test
        @DisplayName("S1 source does not fire for a recipe's plan and the recipe still counts as pre-specified")
        void s1SourceDoesNotFireForRecipe() {
            var input = Input.builder().sources(List.of())
                    .recipeKey(Generators.letterStrings(3, 12).next().toLowerCase(Locale.ROOT))
                    .texts(List.of(freeText()))
                    .compatibility(Compatibility.SMART_AND_ASK).minimumLane(Lane.LIGHT).build();

            var route = LaneRouter.route(input).orElseThrow();

            assertAll(
                    () -> assertFalse(signal(route, SignalName.S1_SOURCE).fired(), "the S1 signal should not fire"),
                    () -> assertEquals(LaneRouter.PRE_SPECIFIED, signal(route, SignalName.S1_SOURCE).value(),
                            "the recipe source should be pre-specified"));
        }

        @Test
        @DisplayName("S1 source does not fire when the request is concrete")
        void s1SourceDoesNotFireForConcrete() {
            var route = LaneRouter.route(input(SourceKind.DESCRIPTION, "Change " + PATH_REFERENCE,
                    Compatibility.SMART_AND_ASK, Lane.LIGHT)).orElseThrow();

            assertAll(
                    () -> assertFalse(signal(route, SignalName.S1_SOURCE).fired(), "the S1 signal should not fire"),
                    () -> assertFalse(signal(route, SignalName.S5_CONCRETENESS).fired(),
                            "the S5 signal should not fire"));
        }

        @ParameterizedTest
        @EnumSource(Compatibility.class)
        @DisplayName("S4 compatibility fires only when the effective compatibility is breaking")
        void s4Compatibility(Compatibility compatibility) {
            var route = LaneRouter.route(input(SourceKind.DESCRIPTION, "Change " + PATH_REFERENCE, compatibility,
                    Lane.LIGHT)).orElseThrow();

            var s4 = signal(route, SignalName.S4_COMPATIBILITY);
            assertAll(
                    () -> assertEquals(compatibility == Compatibility.BREAKING, s4.fired(),
                            "the S4 signal should fire only for breaking"),
                    () -> assertEquals(compatibility.wireName(), s4.value(), "S4 names the compatibility value"),
                    () -> assertEquals(compatibility == Compatibility.BREAKING ? Lane.DEEP : Lane.LIGHT,
                            route.lane(), "the lane should follow S4"));
        }

        @Test
        @DisplayName("S5 concreteness fires when the request carries no path and no fence")
        void s5ConcretenessFires() {
            var route = LaneRouter.route(input(SourceKind.LESSON, freeText(), Compatibility.SMART_AND_ASK,
                    Lane.LIGHT)).orElseThrow();

            var s5 = signal(route, SignalName.S5_CONCRETENESS);
            assertAll(
                    () -> assertTrue(s5.fired(), "the S5 signal should fire"),
                    () -> assertEquals(LaneRouter.NOT_CONCRETE, s5.value(), "S5 names the request as not concrete"),
                    () -> assertEquals(Lane.DEEP, route.lane(), "the S5 signal routes the deep lane"));
        }

        @Test
        @DisplayName("S5 concreteness does not fire for a path reference or a fenced code block")
        void s5ConcretenessDoesNotFire() {
            var withPath = LaneRouter.route(input(SourceKind.DESCRIPTION, "Change " + PATH_REFERENCE,
                    Compatibility.SMART_AND_ASK, Lane.LIGHT)).orElseThrow();
            // Contract literal: a fenced code block is the specification's other concrete-request form.
            var withFence = LaneRouter.route(input(SourceKind.DESCRIPTION, "```\nchange the code\n```",
                    Compatibility.SMART_AND_ASK, Lane.LIGHT)).orElseThrow();

            assertAll(
                    () -> assertFalse(signal(withPath, SignalName.S5_CONCRETENESS).fired(),
                            "a path reference should be concrete"),
                    () -> assertFalse(signal(withFence, SignalName.S5_CONCRETENESS).fired(),
                            "a fenced code block should be concrete"),
                    () -> assertEquals(Lane.LIGHT, withPath.lane(), "a concrete request routes light"),
                    () -> assertEquals(Lane.LIGHT, withFence.lane(), "a fenced request routes light"));
        }

        @Test
        @DisplayName("A heading inside an ingested document never shortens the read text")
        void headingDoesNotShortenTheReadText() {
            var document = "# " + Generators.letterStrings(3, 12).next() + "\n\n## "
                    + Generators.letterStrings(3, 12).next() + "\n\nSee " + PATH_REFERENCE + "\n";
            var input = Input.builder().sources(List.of(SourceKind.DOCUMENTS)).recipeKey(null)
                    .texts(List.of(freeText(), document)).compatibility(Compatibility.SMART_AND_ASK)
                    .minimumLane(Lane.LIGHT).build();

            var route = LaneRouter.route(input).orElseThrow();

            assertFalse(signal(route, SignalName.S1_SOURCE).fired(),
                    "the path after the heading should make the request concrete");
        }
    }

    @Nested
    @DisplayName("Minimum lane")
    class MinimumLane {

        @Test
        @DisplayName("The team minimum lane deep wins over a light route and the signals stay recorded")
        void deepMinimumWinsOverLightRoute() {
            var input = Input.builder().sources(List.of(SourceKind.DESCRIPTION)).recipeKey(null)
                    .texts(List.of("Change " + PATH_REFERENCE)).compatibility(Compatibility.SMART_AND_ASK)
                    .minimumLane(Lane.DEEP).build();

            var route = LaneRouter.route(input).orElseThrow();

            assertAll(
                    () -> assertEquals(Lane.DEEP, route.minimumLane(), "the minimum lane is recorded as deep"),
                    () -> assertEquals(Lane.DEEP, route.lane(), "the minimum lane deep decides the lane"),
                    () -> assertFalse(route.signals().stream().anyMatch(Signal::fired),
                            "the signals are still evaluated and none fires"));
        }
    }

    @Nested
    @DisplayName("Scan bounds")
    class ScanBounds {

        @Test
        @DisplayName("A line over 2,000 characters is skipped and a line of 2,000 is read")
        void lineOverTheBoundIsSkipped() {
            // Boundary literal: 2,000 characters is the specification's line bound and PATH_REFERENCE is its token.
            var accepted = PATH_REFERENCE + " " + "a".repeat(MAX_LINE - PATH_REFERENCE.length() - 1);
            var skipped = accepted + "a";
            var readRoute = LaneRouter.route(input(SourceKind.DESCRIPTION, accepted, Compatibility.SMART_AND_ASK,
                    Lane.LIGHT)).orElseThrow();
            var skippedRoute = LaneRouter.route(input(SourceKind.DESCRIPTION, skipped, Compatibility.SMART_AND_ASK,
                    Lane.LIGHT)).orElseThrow();

            assertAll(
                    () -> assertEquals(MAX_LINE, accepted.length(), "the accepted line has 2,000 characters"),
                    () -> assertEquals(MAX_LINE + 1, skipped.length(), "the skipped line has 2,001 characters"),
                    () -> assertFalse(signal(readRoute, SignalName.S5_CONCRETENESS).fired(),
                            "a line of 2,000 characters is read"),
                    () -> assertTrue(signal(skippedRoute, SignalName.S5_CONCRETENESS).fired(),
                            "a line over 2,000 characters is skipped"));
        }

        @Test
        @DisplayName("The scan stops after 50,000 characters and sees no path beyond it")
        void scanStopsAfterTheCharacterBound() {
            // Boundary literals: 50,000 characters is the specification's scan bound and 2,000 its line bound.
            var line = "a".repeat(MAX_LINE);
            var filler = String.join("\n", Collections.nCopies(25, line));
            var beyond = LaneRouter.route(input(SourceKind.DESCRIPTION, filler + "\n" + PATH_REFERENCE,
                    Compatibility.SMART_AND_ASK, Lane.LIGHT)).orElseThrow();
            var before = LaneRouter.route(input(SourceKind.DESCRIPTION, PATH_REFERENCE + "\n" + filler,
                    Compatibility.SMART_AND_ASK, Lane.LIGHT)).orElseThrow();

            assertAll(
                    () -> assertTrue(signal(beyond, SignalName.S5_CONCRETENESS).fired(),
                            "a path after 50,000 characters is not read"),
                    () -> assertFalse(signal(before, SignalName.S5_CONCRETENESS).fired(),
                            "a path before 50,000 characters is read"));
        }
    }

    @Nested
    @DisplayName("Not routed plans")
    class NotRouted {

        @ParameterizedTest
        @ValueSource(strings = {"LOCAL_CHANGES", "PR"})
        @DisplayName("A local_changes or pr plan is not routed and records nothing")
        void localChangesAndPrAreNotRouted(String kind) {
            var source = SourceKind.valueOf(kind);
            AuditSink audit = createMock(AuditSink.class);
            replay(audit);

            var route = LaneRouter.route(input(source, "Change " + PATH_REFERENCE, Compatibility.SMART_AND_ASK,
                    Lane.LIGHT), audit);

            assertAll(
                    () -> assertEquals(Optional.empty(), route, "the plan should not be routed"),
                    () -> verify(audit));
        }
    }

    @Nested
    @DisplayName("The lane_route record")
    class Record {

        @Test
        @DisplayName("The record carries every signal with its value and fired flag, the minimum lane and the lane")
        void recordCarriesEverySignal() {
            var input = input(SourceKind.DESCRIPTION, "Change " + PATH_REFERENCE, Compatibility.BREAKING, Lane.DEEP);
            AuditSink audit = createMock(AuditSink.class);
            var expected = LaneRouter.route(input).orElseThrow();
            audit.append(expected.auditEvent());
            expectLastCall().once();
            replay(audit);

            var route = LaneRouter.route(input, audit).orElseThrow();

            var event = route.auditEvent();
            assertAll(
                    () -> assertEquals(LaneRoute.AUDIT_EVENT, event.event(), "the event is named lane_route"),
                    () -> assertEquals(AuditEvent.CATEGORY_TRANSITION, event.category(),
                            "the event is a transition record"),
                    () -> assertEquals(AuditEvent.OUTCOME_SUCCEEDED, event.outcome(),
                            "the event records success"),
                    () -> assertEquals(route, expected, "the routed value matches the pure route"),
                    () -> assertEquals(3, route.signals().size(), "the route carries all three signals"),
                    () -> assertEquals(List.of(SignalName.S1_SOURCE, SignalName.S4_COMPATIBILITY,
                                    SignalName.S5_CONCRETENESS), route.signals().stream().map(Signal::name).toList(),
                            "the signals keep specification order"),
                    () -> assertEquals(Map.ofEntries(
                                    Map.entry(SignalName.S1_SOURCE.wireName(), LaneRouter.NOT_PRE_SPECIFIED),
                                    Map.entry(recordFiredKey(SignalName.S1_SOURCE), false),
                                    Map.entry(SignalName.S4_COMPATIBILITY.wireName(),
                                            Compatibility.BREAKING.wireName()),
                                    Map.entry(recordFiredKey(SignalName.S4_COMPATIBILITY), true),
                                    Map.entry(SignalName.S5_CONCRETENESS.wireName(), LaneRouter.CONCRETE),
                                    Map.entry(recordFiredKey(SignalName.S5_CONCRETENESS), false),
                                    Map.entry(LaneRoute.DETAIL_MINIMUM_LANE, Lane.DEEP.wireName()),
                                    Map.entry(LaneRoute.DETAIL_LANE, Lane.DEEP.wireName())),
                            event.details(), "the record carries every signal and both lanes"),
                    () -> verify(audit));
        }

        private static String recordFiredKey(SignalName name) {
            return name.wireName() + LaneRoute.FIRED_SUFFIX;
        }

        @Test
        @DisplayName("The record requires every signal exactly once in specification order")
        void recordRequiresEverySignal() {
            var one = new Signal(SignalName.S1_SOURCE, LaneRouter.NOT_PRE_SPECIFIED, false);
            var three = List.of(one, new Signal(SignalName.S4_COMPATIBILITY,
                            Compatibility.SMART_AND_ASK.wireName(), false),
                    new Signal(SignalName.S5_CONCRETENESS, LaneRouter.CONCRETE, false));

            var missing = List.of(one);
            var duplicates = new ArrayList<>(List.of(one, one, one));
            var outOfOrder = new ArrayList<>(List.of(three.get(1), one, three.get(2)));
            var nullSignal = Arrays.asList(one, null, three.get(2));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new LaneRoute(missing, Lane.LIGHT, Lane.LIGHT),
                            "a route missing a signal is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new LaneRoute(duplicates, Lane.LIGHT, Lane.LIGHT),
                            "duplicate signals are refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new LaneRoute(outOfOrder, Lane.LIGHT, Lane.LIGHT),
                            "signals out of order are refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new LaneRoute(nullSignal, Lane.LIGHT, Lane.LIGHT),
                            "a null signal is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new LaneRoute(three, null, Lane.LIGHT),
                            "a route without a minimum lane is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new LaneRoute(three, Lane.LIGHT, null),
                            "a route without a lane is refused"));
        }
    }

    @Nested
    @DisplayName("Input refusals")
    class Inputs {

        @Test
        @DisplayName("The input refuses an absent value and a blank recipe key")
        void inputRefusesAbsentValues() {
            var withoutSources = Input.builder().texts(List.of()).compatibility(Compatibility.SMART_AND_ASK)
                    .minimumLane(Lane.LIGHT);
            var withoutTexts = Input.builder().sources(List.of()).compatibility(Compatibility.SMART_AND_ASK)
                    .minimumLane(Lane.LIGHT);
            var blankRecipe = Input.builder().sources(List.of()).recipeKey(" ").texts(List.of())
                    .compatibility(Compatibility.SMART_AND_ASK).minimumLane(Lane.LIGHT);
            var withoutCompatibility = Input.builder().sources(List.of()).texts(List.of()).minimumLane(Lane.LIGHT);
            var withoutMinimumLane = Input.builder().sources(List.of()).texts(List.of())
                    .compatibility(Compatibility.SMART_AND_ASK);
            var nullSource = Input.builder().sources(Arrays.asList((SourceKind) null)).texts(List.of())
                    .compatibility(Compatibility.SMART_AND_ASK).minimumLane(Lane.LIGHT);
            var nullText = Input.builder().sources(List.of()).texts(Arrays.asList((String) null))
                    .compatibility(Compatibility.SMART_AND_ASK).minimumLane(Lane.LIGHT);

            assertAll(
                    () -> assertThrows(NullPointerException.class, () -> withoutSources.build(),
                            "an input without sources is refused"),
                    () -> assertThrows(NullPointerException.class, () -> withoutTexts.build(),
                            "an input without texts is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> blankRecipe.build(),
                            "a blank recipe key is refused"),
                    () -> assertThrows(NullPointerException.class, () -> withoutCompatibility.build(),
                            "an input without compatibility is refused"),
                    () -> assertThrows(NullPointerException.class, () -> withoutMinimumLane.build(),
                            "an input without a minimum lane is refused"),
                    () -> assertThrows(NullPointerException.class, () -> nullSource.build(),
                            "a null source kind is refused"),
                    () -> assertThrows(NullPointerException.class, () -> nullText.build(),
                            "a null request text is refused"));
        }
    }
}
