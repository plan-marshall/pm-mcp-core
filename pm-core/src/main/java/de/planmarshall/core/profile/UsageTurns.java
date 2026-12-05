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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.Measurement;
import de.planmarshall.core.store.UsagePointers;

/**
 * The multi-turn window of the stage {@code usage} (PM-CLIENT-5, Harness Profiles § One Turn Counted Once;
 * PM-WATCH-CLIENT-21): the turns of one worker's output, each turn's own figures, and their sum.
 * <p>
 * The final result line of a harness that carries the usage of the whole run is not a turn: a line at which the profile's
 * {@code headless.output.result_pointer} resolves is excluded, so a run of several turns is not doubled by its summary. A
 * {@code per_turn} profile carries each turn's own figures already.
 * <p>
 * A {@code running_total} profile carries the totals of the run so far, so a turn's own figure is the increase of its
 * total over the highest value of that figure seen before in the window, and below {@code 0} it counts {@code 0}, never
 * a negative amount (Harness Profiles § Tokens, Not Money, "One turn counted once"). Each of the six components and the cost keeps its own
 * highest value. A total that restarts therefore counts {@code 0}, and so does every turn after it until its total
 * passes the highest value seen: the totals 10, 25, 5, 12 give 10, 15, 0, 0, and their sum is the highest total, 25.
 * <p>
 * A {@code running_total} window that mixes lines with and without a figure reads that figure line by line: a line that
 * does not measure the figure is unmeasured, and so is the line after it, because the line before carries no total to
 * count from; the line after that counts again over the highest value seen. The sum of a window with an unmeasured turn
 * is unmeasured, as {@link HarnessUsage#sum} records it.
 * <p>
 * The window is a pure function of the lines it is given: it reads no file and no clock, and the caller that captured the
 * output owns the redaction of what it recorded.
 *
 * @since 0.1
 */
@UtilityClass
public final class UsageTurns {

    /**
     * @param pointers       the usage pointers of the profile
     * @param accumulation   what the figures of a line are
     * @param lines          the parsed lines of the worker output, in their order
     * @param resultPointer  the profile's {@code result_pointer}; {@code null} when the format keeps no final line
     * @return each turn's own figures, in their order, without the final result line
     * @throws NullPointerException if a component or an element is {@code null}
     */
    public static List<HarnessUsage> ownFigures(UsagePointers pointers, Accumulation accumulation, List<JsonNode> lines,
            @Nullable String resultPointer) {
        Objects.requireNonNull(pointers, "pointers");
        Objects.requireNonNull(accumulation, "accumulation");
        Objects.requireNonNull(lines, "lines");
        var own = new ArrayList<HarnessUsage>();
        @Nullable HarnessUsage previous = null;
        @Nullable HarnessUsage highest = null;
        for (var line : lines) {
            Objects.requireNonNull(line, "line");
            if (isResultLine(line, resultPointer)) {
                continue;
            }
            var current = pointers.read(line);
            // highest is assigned with previous below, so a line that has a previous line has a highest value too
            own.add(accumulation == Accumulation.RUNNING_TOTAL && previous != null
                    ? increase(current, previous, Objects.requireNonNull(highest, "highest")) : current);
            highest = highest == null ? current : highest(current, highest);
            previous = current;
        }
        return List.copyOf(own);
    }

    /**
     * @param turns the turns' own figures, in their order
     * @return the sum of the turns, as {@link HarnessUsage#sum} records it
     */
    public static HarnessUsage total(List<HarnessUsage> turns) {
        return HarnessUsage.sum(turns);
    }

    /**
     * @param pointers      the usage pointers of the profile
     * @param accumulation  what the figures of a line are
     * @param lines         the parsed lines of the worker output
     * @param resultPointer the profile's {@code result_pointer}; {@code null} when the format keeps no final line
     * @return the row of the whole window: the sum of the turns' own figures
     */
    public static HarnessUsage row(UsagePointers pointers, Accumulation accumulation, List<JsonNode> lines,
            @Nullable String resultPointer) {
        return total(ownFigures(pointers, accumulation, lines, resultPointer));
    }

    /**
     * @param row the row of the whole window
     * @return the measured figure of each usage figure, by name; a figure the row did not measure is absent
     */
    public static Map<String, BigDecimal> figures(HarnessUsage row) {
        var figures = new LinkedHashMap<String, BigDecimal>();
        put(figures, "input_tokens", row.inputTokens());
        put(figures, "output_tokens", row.outputTokens());
        put(figures, "cache_read", row.cacheReadInputTokens());
        put(figures, "cache_creation", row.cacheCreationInputTokens());
        put(figures, "reasoning", row.reasoningTokens());
        put(figures, "tool_uses", row.toolUses());
        if (row.costUsd() != null) {
            figures.put("cost_usd", row.costUsd());
        }
        return Map.copyOf(figures);
    }

    private static void put(Map<String, BigDecimal> figures, String name, Measurement measurement) {
        if (measurement.isMeasured()) {
            figures.put(name, BigDecimal.valueOf(measurement.value()));
        }
    }

    /**
     * @param current  the line's figures
     * @param previous the line before it
     * @param highest  the highest value of each figure seen before the line
     * @return the turn's own figures: each measured figure's increase over its highest value seen, {@code 0} where it
     *         is not above it, unmeasured where the line before did not measure it, and a figure the line itself does
     *         not measure as the line states it
     */
    private static HarnessUsage increase(HarnessUsage current, HarnessUsage previous, HarnessUsage highest) {
        return HarnessUsage.builder()
                .inputTokens(increase(current.inputTokens(), previous.inputTokens(), highest.inputTokens()))
                .outputTokens(increase(current.outputTokens(), previous.outputTokens(), highest.outputTokens()))
                .cacheReadInputTokens(increase(current.cacheReadInputTokens(), previous.cacheReadInputTokens(),
                        highest.cacheReadInputTokens()))
                .cacheCreationInputTokens(increase(current.cacheCreationInputTokens(),
                        previous.cacheCreationInputTokens(), highest.cacheCreationInputTokens()))
                .reasoningTokens(increase(current.reasoningTokens(), previous.reasoningTokens(),
                        highest.reasoningTokens()))
                .toolUses(increase(current.toolUses(), previous.toolUses(), highest.toolUses()))
                .costUsd(costIncrease(current.costUsd(), previous.costUsd(), highest.costUsd()).orElse(null))
                .unmeasuredReason(current.unmeasuredReason())
                .build();
    }

    private static Measurement increase(Measurement current, Measurement previous, Measurement highest) {
        if (!current.isMeasured()) {
            return current;
        }
        if (!previous.isMeasured() || !highest.isMeasured()) {
            return Measurement.unmeasured();
        }
        return Measurement.measured(Math.max(0, current.value() - highest.value()));
    }

    private static Optional<BigDecimal> costIncrease(@Nullable BigDecimal current, @Nullable BigDecimal previous,
            @Nullable BigDecimal highest) {
        if (current == null || previous == null || highest == null) {
            return Optional.empty();
        }
        return Optional.of(current.subtract(highest).max(BigDecimal.ZERO));
    }

    /**
     * @param current the line's figures
     * @param highest the highest value of each figure seen before the line
     * @return the highest value of each figure seen up to and including the line; a figure no line measured keeps the
     *         state the line before recorded
     */
    private static HarnessUsage highest(HarnessUsage current, HarnessUsage highest) {
        return HarnessUsage.builder()
                .inputTokens(higher(current.inputTokens(), highest.inputTokens()))
                .outputTokens(higher(current.outputTokens(), highest.outputTokens()))
                .cacheReadInputTokens(higher(current.cacheReadInputTokens(), highest.cacheReadInputTokens()))
                .cacheCreationInputTokens(
                        higher(current.cacheCreationInputTokens(), highest.cacheCreationInputTokens()))
                .reasoningTokens(higher(current.reasoningTokens(), highest.reasoningTokens()))
                .toolUses(higher(current.toolUses(), highest.toolUses()))
                .costUsd(higherCost(current.costUsd(), highest.costUsd()).orElse(null))
                .build();
    }

    private static Measurement higher(Measurement current, Measurement highest) {
        if (!current.isMeasured()) {
            return highest;
        }
        return highest.isMeasured() && highest.value() >= current.value() ? highest : current;
    }

    private static Optional<BigDecimal> higherCost(@Nullable BigDecimal current, @Nullable BigDecimal highest) {
        if (current == null) {
            return Optional.ofNullable(highest);
        }
        return Optional.of(highest == null ? current : current.max(highest));
    }

    private static boolean isResultLine(JsonNode line, @Nullable String resultPointer) {
        if (resultPointer == null || resultPointer.isEmpty()) {
            return false;
        }
        try {
            JsonPointer.resolve(line, resultPointer, "harness output");
            return true;
        } catch (ProfileRefusal _) {
            return false;
        }
    }
}
