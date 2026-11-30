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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.HarnessUsage;
import de.planmarshall.core.store.UsagePointers;

/**
 * The harness's own record of a run, read as the lines of its session log (PM-CLIENT-5, Harness Profiles § Profile
 * Verification, row {@code usage}): "a reader of the harness's own session log", which the stage compares field by field
 * with the figures it parsed from the output.
 * <p>
 * The log is one JSON value per line. The reader is bounded before any value of it is used: at most
 * {@value #MAX_LINES} lines, each one document of {@link JsonDocument}'s own bounds, a line that is not JSON is a refusal
 * naming the line, and an empty line is skipped. The figures are then read through the same usage pointers and the same
 * accumulation as the worker output, so the comparison is between one harness's two reports of the same turns and never
 * between two parsers.
 *
 * @param lines the parsed lines of the log, in their order
 * @since 0.1
 */
public record SessionLog(List<JsonNode> lines) {

    /** The largest session log the reader accepts, in lines. */
    public static final int MAX_LINES = 10_000;

    /**
     * @throws NullPointerException if the list or an element is {@code null}
     */
    public SessionLog {
        lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
    }

    /** The largest session log the reader accepts, in bytes. */
    public static final int MAX_BYTES = 8 * 1024 * 1024;

    /**
     * @param document the session log, UTF-8 encoded
     * @param name     the log, as a refusal names it
     * @return the parsed log
     * @throws ProfileRefusal if the log is over its byte bound, a line is not JSON, a line breaks a bound of
     *                        {@link JsonDocument}, or the log holds more than {@value #MAX_LINES} lines
     */
    public static SessionLog parse(byte[] document, String name) {
        if (document.length > MAX_BYTES) {
            throw ProfileRefusal.invalid(name, "",
                    "the session log has more than the %d bytes of a log".formatted(MAX_BYTES));
        }
        var parsed = new ArrayList<JsonNode>();
        var text = new String(document, StandardCharsets.UTF_8);
        var lines = text.split("\n", -1);
        for (var index = 0; index < lines.length; index++) {
            var line = lines[index];
            var trimmed = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
            if (trimmed.isBlank()) {
                continue;
            }
            if (parsed.size() == MAX_LINES) {
                throw ProfileRefusal.invalid(name, "",
                        "the session log has more than the %d lines of a log".formatted(MAX_LINES));
            }
            parsed.add(JsonDocument.parse(trimmed.getBytes(StandardCharsets.UTF_8),
                    "%s:%d".formatted(name, index + 1)));
        }
        return new SessionLog(parsed);
    }

    /**
     * @param pointers      the usage pointers of the profile
     * @param accumulation  what the figures of a line are
     * @param resultPointer the profile's {@code result_pointer}; {@code null} when the format keeps no final line
     * @return each turn's own figures, as {@link UsageTurns} computes them over the log
     */
    public List<HarnessUsage> ownFigures(UsagePointers pointers, Accumulation accumulation,
            @Nullable String resultPointer) {
        return UsageTurns.ownFigures(pointers, accumulation, lines, resultPointer);
    }

    /**
     * @param pointers      the usage pointers of the profile
     * @param accumulation  what the figures of a line are
     * @param resultPointer the profile's {@code result_pointer}; {@code null} when the format keeps no final line
     * @return the measured figure of each usage figure over the whole log, by name
     */
    public Map<String, BigDecimal> figures(UsagePointers pointers, Accumulation accumulation,
            @Nullable String resultPointer) {
        return UsageTurns.figures(UsageTurns.row(pointers, accumulation, lines, resultPointer));
    }
}
