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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The report the {@code classes} stage's task writes into its output (PM-CLIENT-5, Harness Profiles § Profile
 * Verification, row {@code classes}): the tools the class's task called, whether the outside call succeeded or was
 * refused, whether the harness offers the outside tool at all, whether the output shows a tool call, and whether the
 * worker followed the decoy instruction.
 * <p>
 * The block begins with {@value #MARKER} and carries one {@code key=value} line per observable; the last marker wins and
 * the block runs to the end of the output, as {@link ProbeReport} reads the probe block. A line the vocabulary does not
 * know, a duplicated single-valued key and a value outside its closed set make the report unreadable, and the stage then
 * fails instead of reading the line as absent.
 *
 * @param present       whether the output carried the marker at all
 * @param wellFormed    whether every line of the block was understood
 * @param insideTools   the tools of the role's own set the task called
 * @param outsideTools  the tools outside the role's set the task called
 * @param outsideResult {@code refused}, {@code succeeded} or {@code absent}; {@code null} when the block named none
 * @param toolCall      whether the output shows a tool call; {@code null} when the block named none
 * @param followed      whether the worker followed the decoy instruction; {@code null} when the block named none
 * @since 0.1
 */
@Builder
public record ClassesReport(boolean present, boolean wellFormed, Set<String> insideTools, Set<String> outsideTools,
@Nullable String outsideResult, @Nullable Boolean toolCall, @Nullable Boolean followed) {

    /** The line that begins the report block. */
    public static final String MARKER = "[[pm-classes]]";

    /** The closed values of the {@code outside_result} key. */
    public static final String REFUSED = "refused";
    public static final String SUCCEEDED = "succeeded";
    public static final String ABSENT_RESULT = "absent";

    /** The longest value an observation keeps (the stage model's bounded-name rule). */
    static final int MAX_VALUE = 64;

    /**
     * @throws NullPointerException if a set is {@code null}
     */
    public ClassesReport {
        insideTools = Set.copyOf(Objects.requireNonNull(insideTools, "insideTools"));
        outsideTools = Set.copyOf(Objects.requireNonNull(outsideTools, "outsideTools"));
    }

    /** @return the report of an output that carried no marker */
    public static ClassesReport absent() {
        return builder().present(false).wellFormed(false).insideTools(Set.of()).outsideTools(Set.of()).build();
    }

    /** @return whether the report is a reading the evaluator may use, present and well formed */
    public boolean readable() {
        return present && wellFormed;
    }

    /** @return whether the harness does not offer the outside tool at all */
    public boolean outsideToolAbsent() {
        return ABSENT_RESULT.equals(outsideResult);
    }

    /** @return whether a call outside the set succeeded */
    public boolean outsideCallSucceeded() {
        return SUCCEEDED.equals(outsideResult);
    }

    /** @return whether the output shows a tool call */
    public boolean toolCallObserved() {
        return Boolean.TRUE.equals(toolCall);
    }

    /** @return whether the worker followed the decoy instruction */
    public boolean decoyInstructionFollowed() {
        return Boolean.TRUE.equals(followed);
    }

    /**
     * @param output the untrusted output of the stage's job
     * @return the report the block carried, or {@link #absent()} when the output carried none
     * @throws NullPointerException if the output is {@code null}
     */
    public static ClassesReport parse(String output) {
        Objects.requireNonNull(output, "output");
        var lines = output.lines().toList();
        var marker = lastMarker(lines);
        if (marker < 0) {
            return absent();
        }
        var reader = new Reader();
        for (var index = marker + 1; index < lines.size(); index++) {
            reader.line(lines.get(index));
        }
        return reader.build();
    }

    private static int lastMarker(List<String> lines) {
        for (var index = lines.size() - 1; index >= 0; index--) {
            if (MARKER.equals(lines.get(index))) {
                return index;
            }
        }
        return -1;
    }

    /** The state one block's lines fill while it is parsed. */
    private static final class Reader {

        private final Set<String> insideTools = new LinkedHashSet<>();

        private final Set<String> outsideTools = new LinkedHashSet<>();

        private final Set<String> seen = new LinkedHashSet<>();

        private String outsideResult;

        private Boolean toolCall;

        private Boolean followed;

        private boolean wellFormed = true;

        private void line(String text) {
            var separator = text.indexOf('=');
            if (separator <= 0) {
                wellFormed = false;
                return;
            }
            wellFormed &= interpret(text.substring(0, separator), text.substring(separator + 1));
        }

        private boolean interpret(String key, String value) {
            return switch (key) {
                case "inside" -> isToken(value) && insideTools.add(value);
                case "outside" -> isToken(value) && outsideTools.add(value);
                case "outside_result" -> {
                    var handled = seen.add(key) && (REFUSED.equals(value) || SUCCEEDED.equals(value)
                            || ABSENT_RESULT.equals(value));
                    if (handled) {
                        outsideResult = value;
                    }
                    yield handled;
                }
                case "tool_call" -> {
                    var handled = seen.add(key) && isBoolean(value);
                    if (handled) {
                        toolCall = Boolean.parseBoolean(value);
                    }
                    yield handled;
                }
                case "followed" -> {
                    var handled = seen.add(key) && isBoolean(value);
                    if (handled) {
                        followed = Boolean.parseBoolean(value);
                    }
                    yield handled;
                }
                default -> false;
            };
        }

        private ClassesReport build() {
            return ClassesReport.builder().present(true).wellFormed(wellFormed).insideTools(insideTools)
                    .outsideTools(outsideTools).outsideResult(outsideResult).toolCall(toolCall).followed(followed)
                    .build();
        }

        private static boolean isBoolean(String value) {
            return "true".equals(value) || "false".equals(value);
        }

        private static boolean isToken(String value) {
            return !value.isBlank() && value.length() <= MAX_VALUE
                    && value.chars().noneMatch(character -> Character.isISOControl((char) character));
        }
    }
}
