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
import static org.junit.jupiter.api.Assertions.assertNull;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.UsagePointers;

/**
 * The multi-turn window of the stage {@code usage} (PM-CLIENT-5, Harness Profiles § One Turn Counted Once;
 * PM-WATCH-CLIENT-21): a {@code per_turn} and a {@code running_total} stub, a total that restarts, the final result line
 * excluded, and the one-turn control that is the same under either accumulation. The pointer and the result pointer are
 * the profile's wire contract, so they are literals here.
 */
@EnableGeneratorController
@DisplayName("Usage turns")
class UsageTurnsTest {

    private static final String INPUT = "/usage/input_tokens";
    private static final String RESULT = "/result";
    private static final UsagePointers POINTERS = UsagePointers.builder().inputTokens(INPUT).build();

    private static final long FIRST = Generators.longs(1, 1_000).next();
    private static final long SECOND = FIRST + Generators.longs(1, 1_000).next();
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
    @DisplayName("a total that restarts counts that turn as zero")
    void aRestartCountsZero() {
        var restarted = FIRST / 2;
        var turns = List.of(line(FIRST), line(FIRST + SECOND), line(restarted));

        var own = UsageTurns.ownFigures(POINTERS, Accumulation.RUNNING_TOTAL, turns, null);

        assertAll(
                () -> assertEquals(SECOND, measured(own.get(1)), "the second turn is its difference"),
                () -> assertEquals(0L, measured(own.get(2)), "a restarted total counts zero"));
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
