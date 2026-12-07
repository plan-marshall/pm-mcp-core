/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The report the settings task writes into its output (PM-CLIENT-5, Harness Profiles § Profile Verification, row
 * {@code settings}; PM-WATCH-CLIENT-17): a block that begins with {@value #MARKER} and carries, per {@code inline_settings}
 * key, the effect the run observed, its matched control and — for a key that bounds one — the measured timeout.
 * <p>
 * The keys are {@code setting.<key>.effect} ({@code observed}, {@code accepted} or {@code absent}),
 * {@code setting.<key>.control} ({@code default} or {@code missing}) and, where the key bounds a timeout,
 * {@code setting.<key>.timeout_ms} (a decimal count of milliseconds). As with {@link ProbeReport}, the last marker wins
 * and the block runs to the end of the output. A named key needs its effect and its control; the timeout line is still
 * understood — it is the vocabulary the compiled task had before PLAN-V2-270 — but it is never a verdict source: the
 * runtime measures the timeout and the evaluation reads that measure. A line the vocabulary does not know, a duplicated
 * line and a value outside its closed set make the report malformed too, and a malformed or absent report fails the
 * stage.
 *
 * @param present    whether the output carried the marker at all
 * @param wellFormed whether the block named every key's effect and control and every line was understood
 * @param readings   the readings of the keys the block named, by key
 * @since 0.1
 */
@Builder
public record SettingsReport(boolean present, boolean wellFormed, Map<String, SettingsReading> readings) {

    /** The line that begins the settings block. */
    public static final String MARKER = "[[pm-settings]]";

    /** The prefix of a settings line's key. */
    public static final String PREFIX = "setting.";

    /**
     * @throws NullPointerException if the map or a value is {@code null}
     */
    public SettingsReport {
        readings = Map.copyOf(Objects.requireNonNull(readings, "readings"));
    }

    /** @return the report of an output that carried no marker */
    public static SettingsReport absent() {
        return builder().present(false).wellFormed(false).readings(Map.of()).build();
    }

    /** @return whether the report is a measurement the evaluators may read, present and well formed */
    public boolean readable() {
        return present && wellFormed;
    }

    /**
     * Parses the settings task's output.
     *
     * @param output the untrusted output of the settings task
     * @return the report the block carried, or {@link #absent()} when the output carried none
     * @throws NullPointerException if the output is {@code null}
     */
    public static SettingsReport parse(String output) {
        Objects.requireNonNull(output, "output");
        var lines = output.lines().toList();
        var marker = lastMarker(lines);
        if (marker < 0) {
            return absent();
        }
        var builder = new Builder();
        var wellFormed = true;
        for (var index = marker + 1; index < lines.size(); index++) {
            var line = lines.get(index);
            var separator = line.indexOf('=');
            wellFormed &= separator > 0 && builder.line(line.substring(0, separator), line.substring(separator + 1));
        }
        wellFormed &= builder.complete();
        return builder().present(true).wellFormed(wellFormed).readings(builder.build()).build();
    }

    /** @return the index of the last line that is the marker alone; {@code -1} when no line is */
    private static int lastMarker(List<String> lines) {
        for (var index = lines.size() - 1; index >= 0; index--) {
            if (MARKER.equals(lines.get(index))) {
                return index;
            }
        }
        return -1;
    }

    /** The mutable reading of one key while the block is parsed. */
    private static final class Builder {

        private final Map<String, Reading> readings = new LinkedHashMap<>();

        private final Set<String> seen = new LinkedHashSet<>();

        private boolean line(String key, String value) {
            if (!key.startsWith(PREFIX)) {
                return false;
            }
            var rest = key.substring(PREFIX.length());
            var lastDot = rest.lastIndexOf('.');
            if (lastDot <= 0) {
                return false;
            }
            var name = rest.substring(0, lastDot);
            var member = rest.substring(lastDot + 1);
            if (!seen.add(key)) {
                return false;
            }
            return switch (member) {
                case "effect" -> effect(name, value);
                case "control" -> control(name, value);
                case "timeout_ms" -> timeout(name, value);
                default -> false;
            };
        }

        private boolean effect(String name, String value) {
            if (!"observed".equals(value) && !"accepted".equals(value) && !"absent".equals(value)) {
                return false;
            }
            var reading = reading(name);
            reading.effectObserved = "observed".equals(value);
            reading.effectSeen = true;
            return true;
        }

        private boolean control(String name, String value) {
            if (!"default".equals(value) && !"missing".equals(value)) {
                return false;
            }
            var reading = reading(name);
            reading.controlShowsDefault = "default".equals(value);
            reading.controlSeen = true;
            return true;
        }

        private boolean timeout(String name, String value) {
            if (!isNumber(value)) {
                return false;
            }
            var reading = reading(name);
            reading.timeoutMillis = Long.parseLong(value);
            return true;
        }

        private Reading reading(String name) {
            return readings.computeIfAbsent(name, ignored -> new Reading());
        }

        private boolean complete() {
            return readings.values().stream().allMatch(Reading::complete);
        }

        private Map<String, SettingsReading> build() {
            var built = new LinkedHashMap<String, SettingsReading>();
            readings.forEach((name, reading) -> built.put(name,
                    new SettingsReading(reading.effectObserved, reading.controlShowsDefault, reading.timeoutMillis)));
            return built;
        }

        private static boolean isNumber(String value) {
            if (value.isEmpty() || value.length() > 12) {
                return false;
            }
            for (var index = 0; index < value.length(); index++) {
                var character = value.charAt(index);
                if (character < '0' || character > '9') {
                    return false;
                }
            }
            return true;
        }
    }

    /** The mutable state of one key's reading. */
    private static final class Reading {

        private boolean effectObserved;

        private boolean controlShowsDefault;

        @Nullable
        private Long timeoutMillis;

        private boolean effectSeen;

        private boolean controlSeen;


        private boolean complete() {
            return effectSeen && controlSeen;
        }
    }
}
