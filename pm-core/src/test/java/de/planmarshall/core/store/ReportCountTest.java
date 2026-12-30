/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.ReportCount.Share;
import de.planmarshall.core.store.ReportCount.State;
import de.planmarshall.core.store.ReportCount.Stratum;
import de.planmarshall.core.store.ReportCount.ZeroReason;

/**
 * One published figure (PM-WF-30, Store Schemas § Quality Report Record): a value has a population, a zero its reason,
 * and a figure without a value says which of the four kinds it is.
 */
@EnableGeneratorController
@DisplayName("A figure of the quality report")
class ReportCountTest {

    private static ReportCount measured(long value, long population) {
        return ReportCount.measured(value, population, ZeroReason.STRUCTURAL);
    }

    @Test
    @DisplayName("a zero has its reason, another value none, and an empty population no value at all")
    void measured() {
        assertAll(() -> assertEquals(ZeroReason.STRUCTURAL, measured(0, 4).zeroReason(), "a zero names its reason"),
                () -> assertNull(measured(3, 4).zeroReason(), "another value has no zero reason"),
                () -> assertEquals(ReportCount.unmeasurable(), measured(0, 0), "nothing was there to count"),
                () -> assertEquals(State.UNMEASURABLE, ReportCount.unmeasured(0).state(),
                        "nothing was there to miss"),
                () -> assertEquals(State.UNMEASURED, ReportCount.unmeasured(2).state(),
                        "something was there and not counted"),
                () -> assertNull(ReportCount.floor(0, 4).value(), "a lower bound of zero says nothing"));
    }

    @Test
    @DisplayName("a store that could not be read makes a figure a lower bound and takes its zero away")
    void unreachedStore() {
        var zero = measured(0, 4).over(1, 2);
        var value = measured(3, 4).over(1, 2);

        assertAll(() -> assertEquals(State.FLOOR, zero.state(), "the other store can hold more"),
                () -> assertNull(zero.value(), "no zero over a store nobody read"),
                () -> assertNull(zero.zeroReason(), "and no reason for one"),
                () -> assertEquals(3L, value.value(), "what was counted stays the lower bound"),
                () -> assertEquals(State.FLOOR, value.state(), "the value is a lower bound"),
                () -> assertEquals(State.MEASURED, measured(0, 4).over(2, 2).state(), "every store was read"),
                () -> assertEquals(State.WITHHELD, ReportCount.withheld(4, "one_reading").over(1, 2).state(),
                        "a withheld figure stays withheld"));
    }

    static Stream<Arguments> contradictions() {
        return Stream.of(refused("a zero without a reason", () -> of(0L, 1, State.MEASURED)),
                refused("a measured figure without a value", () -> of(null, 1, State.MEASURED)),
                refused("a value over nothing", () -> of(1L, 0, State.MEASURED)),
                refused("an unmeasurable figure over something", () -> of(null, 1, State.UNMEASURABLE)),
                refused("an unmeasured figure with a value", () -> of(1L, 1, State.UNMEASURED)),
                refused("a withheld figure without a reason", () -> of(null, 1, State.WITHHELD)),
                refused("a withheld figure with a value", () -> ReportCount.withheld(1, "one_reading").toBuilder()
                        .value(1L).build()),
                refused("a measured figure with a reason", () -> measured(1, 1).toBuilder()
                        .withheldReason("one_reading").build()),
                refused("a lower bound of zero", () -> measured(0, 1).toBuilder().state(State.FLOOR).build()),
                refused("a negative value", () -> of(-1L, 1, State.MEASURED)),
                refused("a negative population", () -> of(1L, -1, State.MEASURED)),
                refused("one of the two store counts", () -> measured(1, 1).toBuilder().storesReached(1).build()),
                refused("more stores than expected", () -> measured(1, 1).toBuilder().storesReached(2)
                        .storesExpected(1).build()),
                refused("a measured figure over an unread store", () -> measured(1, 1).toBuilder().storesReached(1)
                        .storesExpected(2).build()),
                refused("strata of a measured figure", () -> measured(1, 1).toBuilder()
                        .strata(List.of(new Stratum("a@1", measured(1, 1)))).build()),
                refused("a stratum without a version", () -> new Stratum(" ", measured(1, 1))),
                refused("a stratum with strata", () -> new Stratum("a@1", ReportCount.sumByProducer(List.of(
                        new Share("a", "1", measured(1, 1)), new Share("a", "2", measured(1, 1)))))));
    }

    private static ReportCount of(Long value, long population, State state) {
        return ReportCount.builder().value(value).population(population).state(state).strata(List.of()).build();
    }

    private static Arguments refused(String name, Supplier<Object> figure) {
        return Arguments.of(name, figure);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("contradictions")
    @DisplayName("a figure whose parts contradict each other is refused")
    void contradiction(String name, Supplier<Object> figure) {
        assertThrows(IllegalArgumentException.class, figure::get, "%s is refused".formatted(name));
    }

    @Nested
    @DisplayName("a sum")
    class Sum {

        @Test
        @DisplayName("adds values and populations, and keeps the strongest reason of its zeros")
        void values() {
            var first = Generators.integers(1, 9).next();
            var second = Generators.integers(1, 9).next();
            var population = Generators.integers(10, 99).next();
            var other = Generators.integers(10, 99).next();

            assertAll(() -> assertEquals(measured(first + second, population + other),
                            ReportCount.sum(List.of(measured(first, population), measured(second, other))),
                            "both figures are added"),
                    () -> assertEquals(ZeroReason.STARVED, ReportCount.sum(List.of(
                                    ReportCount.measured(0, 1, ZeroReason.STARVED), measured(0, 1),
                                    ReportCount.measured(0, 1, ZeroReason.FIRED))).zeroReason(),
                            "one that saw nothing decides the reason"),
                    () -> assertNull(ReportCount.sum(List.of(measured(0, 1), measured(1, 1))).zeroReason(),
                            "a sum above zero has no zero reason"),
                    () -> assertEquals(ReportCount.unmeasurable(), ReportCount.sum(List.of()),
                            "without a figure no sum"));
        }

        @Test
        @DisplayName("is a lower bound beside a figure nobody measured, and leaves a withheld one out")
        void otherStates() {
            var withheld = ReportCount.withheld(7, "one_reading");
            var bound = ReportCount.sum(List.of(measured(2, 3), ReportCount.unmeasured(4)));

            assertAll(() -> assertEquals(ReportCount.floor(2, 7), bound, "the unmeasured part can add more"),
                    () -> assertEquals(measured(2, 3), ReportCount.sum(List.of(measured(2, 3), withheld)),
                            "a withheld figure adds no population"),
                    () -> assertEquals(ReportCount.withheld(14, "one_reading"),
                            ReportCount.sum(List.of(withheld, withheld)), "nothing but withheld figures"),
                    () -> assertEquals(ReportCount.unmeasured(9), ReportCount.sum(List.of(ReportCount.unmeasured(4),
                            ReportCount.unmeasured(5))), "nothing but unmeasured figures"),
                    () -> assertEquals(measured(2, 3), ReportCount.sum(List.of(measured(2, 3),
                            ReportCount.unmeasurable())), "an empty population changes nothing"));
        }

        @Test
        @DisplayName("adds the stores, so one that was not read makes the whole sum a lower bound")
        void stores() {
            var sum = ReportCount.sum(List.of(measured(0, 3).over(1, 1), measured(2, 3).over(0, 1)));

            assertAll(() -> assertEquals(1, sum.storesReached(), "one of the stores was read"),
                    () -> assertEquals(2, sum.storesExpected(), "two stores were expected"),
                    () -> assertEquals(State.FLOOR, sum.state(), "the sum is a lower bound"));
        }

        @Test
        @DisplayName("never pools two versions of one producer and shows each with its population")
        void versions() {
            var shares = List.of(new Share("review", "1", measured(1, 10)), new Share("review", "2", measured(2, 5)),
                    new Share("build", "1", measured(3, 4)), new Share("review", "1", measured(4, 1)));

            var split = ReportCount.sumByProducer(shares);

            assertAll(() -> assertEquals(ReportCount.VERSIONS_DIFFER, split.withheldReason(),
                            "it names the reason for it"),
                    () -> assertNull(split.value(), "there is no pooled value"),
                    () -> assertEquals(20, split.population(), "the population is the whole one"),
                    () -> assertEquals(List.of(new Stratum("build@1", measured(3, 4)),
                                    new Stratum("review@1", measured(5, 11)), new Stratum("review@2", measured(2, 5))),
                            split.strata(), "one figure per producer and version"),
                    () -> assertEquals(measured(4, 14), ReportCount.sumByProducer(List.of(shares.get(0),
                            shares.get(2))), "two producers of any version are added"));
        }

        @Test
        @DisplayName("keeps the population of a withheld figure out of a split one, unless all are withheld")
        void withheldStratum() {
            var held = new Share("plan", "", ReportCount.withheld(7, "no_plan_instance"));
            var first = new Share("review", "1", measured(1, 10));
            var second = new Share("review", "2", measured(2, 5));
            var allHeld = List.of(new Share("review", "1", held.count()), new Share("review", "2", held.count()));

            assertAll(() -> assertEquals(15, ReportCount.sumByProducer(List.of(held, first, second)).population(),
                            "the withheld one adds nothing"),
                    () -> assertEquals(3, ReportCount.sumByProducer(List.of(held, first, second)).strata().size(),
                            "it still stands among the figures"),
                    () -> assertEquals(14, ReportCount.sumByProducer(allHeld).population(),
                            "there is no other population"));
        }

        @Test
        @DisplayName("splits a figure that was split before, so a corpus of corpora counts nothing twice")
        void nestedVersions() {
            var first = ReportCount.sumByProducer(List.of(new Share("review", "1", measured(1, 10)),
                    new Share("review", "2", measured(2, 5))));

            var split = ReportCount.sumByProducer(List.of(new Share("review", "2", measured(1, 1)),
                    new Share("plan", "", first)));

            assertEquals(List.of(new Stratum("review@1", measured(1, 10)), new Stratum("review@2", measured(3, 6))),
                    split.strata(), "the strata are added per version");
        }
    }
}
