/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.UsagePointers;

/**
 * The multi-turn window of the stage {@code usage} (PM-CLIENT-5, Harness Profiles § One Turn Counted Once;
 * PM-WATCH-CLIENT-21): a {@code per_turn} and a {@code running_total} stub, a total that restarts and the turn after it,
 * a total that dips and recovers for each of the six components and the cost, a window that mixes lines with and without
 * usage, the final result line excluded, and the one-turn control that is the same under either accumulation. The
 * pointer and the result pointer are the profile's wire contract, so they are literals here.
 */
@EnableGeneratorController
@DisplayName("Usage turns")
class UsageTurnsTest {

    private static final String INPUT = "/usage/input_tokens";
    private static final String RESULT = "/result";
    private static final UsagePointers POINTERS = UsagePointers.builder().inputTokens(INPUT).build();

    // static: every expected total and difference is computed from it in the same test
    private static final long FIRST = Generators.longs(1, 1_000).next();
    // static: derived from FIRST by addition, so the running total keeps rising for every seed
    private static final long SECOND = FIRST + Generators.longs(1, 1_000).next();
    // static: derived from SECOND by addition, so the running total keeps rising for every seed
    private static final long THIRD = SECOND + Generators.longs(1, 1_000).next();

    @Test
    @DisplayName("a per_turn run sums the turns' own figures")
    void perTurnSumsTheTurns() {
        var turns = List.of(line(FIRST), line(SECOND), line(THIRD));

        var row = UsageTurns.row(POINTERS, Accumulation.PER_TURN, turns, null);

        assertEquals(FIRST + SECOND + THIRD, measured(row), "the figures of the turns are summed");
    }

    @Test
    @DisplayName("a running_total run turns the totals into each turn's own figures")
    void runningTotalTakesTheDifference() {
        var turns = List.of(line(FIRST), line(FIRST + SECOND), line(FIRST + SECOND + THIRD));

        var own = UsageTurns.ownFigures(POINTERS, Accumulation.RUNNING_TOTAL, turns, null);
        var row = UsageTurns.total(own);

        assertAll(
                () -> assertEquals(List.of(FIRST, SECOND, THIRD),
                        own.stream().map(UsageTurnsTest::measured).toList(), "each turn is its own difference"),
                () -> assertEquals(FIRST + SECOND + THIRD, measured(row), "the sum is the run's total"));
    }

    @Test
    @DisplayName("a total that restarts counts zero, and the turn after it counts over the highest value seen")
    void aRestartCountsZero() {
        var restarted = FIRST / 2;
        var turns = List.of(line(FIRST), line(FIRST + SECOND), line(restarted), line(FIRST + SECOND + THIRD));

        var own = UsageTurns.ownFigures(POINTERS, Accumulation.RUNNING_TOTAL, turns, null);

        assertAll(
                () -> assertEquals(SECOND, measured(own.get(1)), "the second turn is its increase"),
                () -> assertEquals(0L, measured(own.get(2)), "a restarted total counts zero"),
                () -> assertEquals(THIRD, measured(own.get(3)), "the turn after the restart counts over the highest"),
                () -> assertEquals(FIRST + SECOND + THIRD, measured(UsageTurns.total(own)),
                        "the sum is the highest total seen"));
    }

    /**
     * The totals 10, 25, 5, 12 are the specification's example of a running total that dips and recovers
     * (01-profile-schema.adoc, the increase over the highest value seen), so they are literals here.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("usageFigures")
    @DisplayName("a running total that dips and recovers counts only the increase over the highest value seen")
    void aDipAndRecoverCountsOnlyTheIncrease(String name) {
        var figure = Figure.forName(name);
        var turns = List.of(figure.line(10), figure.line(25), figure.line(5), figure.line(12));

        var own = UsageTurns.ownFigures(figure.pointers(), Accumulation.RUNNING_TOTAL, turns, null);

        assertAll(
                () -> assertEquals(List.of(10L, 15L, 0L, 0L), own.stream().map(figure::read).toList(),
                        "each turn is its increase"),
                () -> assertEquals(25L, figure.read(UsageTurns.total(own)), "the sum is the highest total seen"));
    }

    @Test
    @DisplayName("every figure of ProfileStages.USAGE_FIGURES has an adapter, and every adapter a figure")
    void theAdaptersMatchTheAuthoritativeFigures() {
        var authoritative = Set.copyOf(ProfileStages.USAGE_FIGURES);
        var adapted = Arrays.stream(Figure.values()).map(figure -> figure.member).collect(Collectors.toSet());

        assertAll(
                () -> assertEquals(Set.of(), difference(authoritative, adapted),
                        "every authoritative figure has an adapter"),
                () -> assertEquals(Set.of(), difference(adapted, authoritative),
                        "no adapter names a figure the list dropped"));
    }

    static Stream<String> usageFigures() {
        return ProfileStages.USAGE_FIGURES.stream();
    }

    private static Set<String> difference(Set<String> from, Set<String> without) {
        var rest = new TreeSet<>(from);
        rest.removeAll(without);
        return rest;
    }

    @Test
    @DisplayName("a line without usage values makes itself and the next line unmeasured")
    void aMixedWindowMakesTheNextLineUnmeasured() {
        var withoutUsage = ProfileFixtures.node(Map.of("type", "progress"));
        var turns = List.of(line(FIRST), withoutUsage, line(FIRST + SECOND), line(FIRST + SECOND + THIRD));

        var own = UsageTurns.ownFigures(POINTERS, Accumulation.RUNNING_TOTAL, turns, null);

        assertAll(
                () -> assertFalse(own.get(1).inputTokens().isMeasured(), "the line without usage is unmeasured"),
                () -> assertFalse(own.get(2).inputTokens().isMeasured(), "the line after it is unmeasured"),
                () -> assertEquals(THIRD, measured(own.get(3)), "the next line counts over the highest value"),
                () -> assertFalse(UsageTurns.total(own).inputTokens().isMeasured(),
                        "the window's sum is unmeasured"));
    }

    @Test
    @DisplayName("the final result line is not a turn")
    void theFinalResultLineIsExcluded() {
        var resultLine = ProfileFixtures.node(Map.of("usage", Map.of("input_tokens", FIRST + SECOND + THIRD),
                "result", "done"));
        var turns = List.of(line(FIRST), line(SECOND), resultLine);

        var own = UsageTurns.ownFigures(POINTERS, Accumulation.PER_TURN, turns, RESULT);

        assertEquals(2, own.size(), "the result line is excluded");
    }

    @Test
    @DisplayName("a one-turn run gives the same row under either accumulation")
    void oneTurnIsTheSameUnderEitherAccumulation() {
        var turns = List.of(line(FIRST));

        assertAll(
                () -> assertEquals(FIRST, measured(UsageTurns.row(POINTERS, Accumulation.PER_TURN, turns, null)),
                        "per_turn reads the one turn"),
                () -> assertEquals(FIRST,
                        measured(UsageTurns.row(POINTERS, Accumulation.RUNNING_TOTAL, turns, null)),
                        "running_total reads the one turn"));
    }

    @Test
    @DisplayName("the figures of the row are named as the profile names them")
    void figuresAreNamedAsTheProfileNamesThem() {
        var row = UsageTurns.row(POINTERS, Accumulation.PER_TURN, List.of(line(FIRST)), null);

        assertEquals(Map.of("input_tokens", BigDecimal.valueOf(FIRST)), UsageTurns.figures(row),
                "the measured figure carries its name");
    }

    @Test
    @DisplayName("a running_total run differences the cost with the same clamp")
    void runningTotalDifferencesTheCost() {
        var withCost = UsagePointers.builder().inputTokens(INPUT).costUsd("/usage/cost_usd").build();
        var first = lineWithCost(FIRST, "0.50");
        var second = lineWithCost(FIRST + SECOND, "1.10");
        var restarted = lineWithCost(FIRST / 2, "0.20");

        var own = UsageTurns.ownFigures(withCost, Accumulation.RUNNING_TOTAL,
                List.of(first, second, restarted), null);

        assertAll(
                () -> assertEquals(0, own.get(0).costUsd().compareTo(new BigDecimal("0.50")),
                        "the first turn carries its own cost"),
                () -> assertEquals(0, own.get(1).costUsd().compareTo(new BigDecimal("0.60")),
                        "the second turn is the difference"),
                () -> assertEquals(0, own.get(2).costUsd().signum(), "a restarted cost counts zero"));
    }

    @Test
    @DisplayName("a running_total turn whose predecessor reported no cost is unmeasured")
    void aMissingPredecessorCostStaysUnmeasured() {
        var withCost = UsagePointers.builder().inputTokens(INPUT).costUsd("/usage/cost_usd").build();
        var first = line(FIRST);
        var second = line(FIRST + SECOND);
        var third = lineWithCost(FIRST + SECOND + THIRD, "1.10");

        var own = UsageTurns.ownFigures(withCost, Accumulation.RUNNING_TOTAL, List.of(first, second, third), null);

        assertNull(own.get(2).costUsd(), "a cost without a predecessor is unmeasured");
    }

    /** The six usage components and the cost, each read through its own pointer. */
    private enum Figure {
        INPUT_TOKENS("input_tokens", UsagePointers.UsagePointersBuilder::inputTokens, HarnessUsage::inputTokens),
        OUTPUT_TOKENS("output_tokens", UsagePointers.UsagePointersBuilder::outputTokens, HarnessUsage::outputTokens),
        CACHE_READ("cache_read", UsagePointers.UsagePointersBuilder::cacheRead, HarnessUsage::cacheReadInputTokens),
        CACHE_CREATION("cache_creation", UsagePointers.UsagePointersBuilder::cacheCreation,
                HarnessUsage::cacheCreationInputTokens),
        REASONING("reasoning", UsagePointers.UsagePointersBuilder::reasoning, HarnessUsage::reasoningTokens),
        TOOL_USES("tool_uses", UsagePointers.UsagePointersBuilder::toolUses, HarnessUsage::toolUses),
        COST_USD("cost_usd", UsagePointers.UsagePointersBuilder::costUsd, null);

        private final String member;
        private final BiFunction<UsagePointers.UsagePointersBuilder, String, UsagePointers.UsagePointersBuilder> pointer;
        private final @Nullable Function<HarnessUsage, Measurement> component;

        Figure(String member,
                BiFunction<UsagePointers.UsagePointersBuilder, String, UsagePointers.UsagePointersBuilder> pointer,
                @Nullable Function<HarnessUsage, Measurement> component) {
            this.member = member;
            this.pointer = pointer;
            this.component = component;
        }

        /**
         * @param name a figure name of {@link ProfileStages#USAGE_FIGURES}
         * @return the adapter of that figure; a name without one fails the test rather than going untested
         */
        static Figure forName(String name) {
            var adapter = Arrays.stream(values()).filter(figure -> figure.member.equals(name)).findFirst();
            assertTrue(adapter.isPresent(), "the usage figure has a test adapter");
            return adapter.orElseThrow();
        }

        UsagePointers pointers() {
            return pointer.apply(UsagePointers.builder(), "/usage/" + member).build();
        }

        JsonNode line(long total) {
            var value = component == null ? JsonNode.decimal(BigDecimal.valueOf(total)) : JsonNode.integer(total);
            return JsonNode.object(Map.of("usage", JsonNode.object(Map.of(member, value))));
        }

        long read(HarnessUsage usage) {
            if (component == null) {
                return Objects.requireNonNull(usage.costUsd(), "cost").longValueExact();
            }
            var measurement = component.apply(usage);
            assertTrue(measurement.isMeasured(), "the figure of the turn is measured");
            return measurement.value();
        }
    }

    private static JsonNode lineWithCost(long inputTokens, String cost) {
        var usage = JsonNode.object(new LinkedHashMap<>(Map.of(
                "input_tokens", JsonNode.integer(inputTokens),
                "cost_usd", JsonNode.decimal(new BigDecimal(cost)))));
        return JsonNode.object(Map.of("usage", usage));
    }

    private static JsonNode line(long inputTokens) {
        var line = new LinkedHashMap<String, Object>();
        line.put("usage", Map.of("input_tokens", inputTokens));
        return ProfileFixtures.node(line);
    }

    private static long measured(HarnessUsage usage) {
        return usage.inputTokens().value();
    }
}
