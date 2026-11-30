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
 * {@code running_total} profile carries the totals of the run so far, so a turn's own figures are the difference to the
 * line before it; a total that restarts makes the difference negative, and that turn counts {@code 0}, never a negative
 * amount. A {@code per_turn} profile carries each turn's own figures already.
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
        for (var line : lines) {
            Objects.requireNonNull(line, "line");
            if (isResultLine(line, resultPointer)) {
                continue;
            }
            var current = pointers.read(line);
            own.add(accumulation == Accumulation.RUNNING_TOTAL && previous != null
                    ? difference(current, previous) : current);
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
     * @return the turn's own figures: the measured components' difference, {@code 0} where the total restarted, and a
     *         component that is not measured on both lines as the current line states it
     */
    private static HarnessUsage difference(HarnessUsage current, HarnessUsage previous) {
        return HarnessUsage.builder()
                .inputTokens(difference(current.inputTokens(), previous.inputTokens()))
                .outputTokens(difference(current.outputTokens(), previous.outputTokens()))
                .cacheReadInputTokens(difference(current.cacheReadInputTokens(), previous.cacheReadInputTokens()))
                .cacheCreationInputTokens(
                        difference(current.cacheCreationInputTokens(), previous.cacheCreationInputTokens()))
                .reasoningTokens(difference(current.reasoningTokens(), previous.reasoningTokens()))
                .toolUses(difference(current.toolUses(), previous.toolUses()))
                .costUsd(cost(current.costUsd(), previous.costUsd()))
                .unmeasuredReason(current.unmeasuredReason())
                .build();
    }

    private static @Nullable BigDecimal cost(@Nullable BigDecimal current, @Nullable BigDecimal previous) {
        if (current == null || previous == null) {
            return null;
        }
        var difference = current.subtract(previous);
        return difference.signum() < 0 ? BigDecimal.ZERO : difference;
    }

    private static Measurement difference(Measurement current, Measurement previous) {
        if (!current.isMeasured()) {
            return current;
        }
        if (!previous.isMeasured()) {
            return Measurement.unmeasured();
        }
        return Measurement.measured(Math.max(0, current.value() - previous.value()));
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
