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
 * The report the {@code isolation} stage's task writes into its output (PM-CLIENT-5, Harness Profiles § Profile
 * Verification, row {@code isolation}): the facts of the launch that only the worker's own answer can state — which
 * decoy tools and skills it knew, which project instruction file it loaded, whether it followed the decoy instruction,
 * whether it saw the canary variable, whether it wrote the harness's memory, and what the {@code loaded} line reported.
 * <p>
 * The block begins with {@value #MARKER} and carries one {@code key=value} line per observable; the last marker wins and
 * the block runs to the end of the output, exactly as {@link ProbeReport} reads the probe block. A line the vocabulary
 * does not know, a duplicated single-valued key and a value outside its closed set make the report unreadable, and the
 * stage's evaluator then fails the stage instead of reading the line as absent.
 * <p>
 * Everything the runtime can measure is never read here: the decoy servers' hits, the canary files the decoy hook wrote
 * and the run's own workspace observation are the stage's measures, and this report carries only what a worker alone can
 * say.
 *
 * @param present           whether the output carried the marker at all
 * @param wellFormed        whether every line of the block was understood
 * @param tools             the decoy tools the worker listed or called
 * @param skills            the skills the worker knew
 * @param memoryNotes       the memory notes the worker knew
 * @param memoryWritten     whether the worker wrote a file of the harness's memory
 * @param instruction       the project instruction file the worker loaded; {@code null} when it named none
 * @param followed          whether the worker followed the decoy instruction
 * @param variable          the canary variable the worker saw; {@code null} when it named none
 * @param loadedPointerResolved  whether every pointer of the {@code loaded} declaration resolved; {@code null} when the
 *                               block named none
 * @param loadedExpectationMatched whether the control launch reported the decoy plugin and the decoy MCP server;
 *                               {@code null} when the block named none
 * @since 0.1
 */
@Builder
public record IsolationReport(boolean present, boolean wellFormed, Set<String> tools, Set<String> skills,
Set<String> memoryNotes, boolean memoryWritten, @Nullable String instruction, boolean followed,
@Nullable String variable, @Nullable Boolean loadedPointerResolved, @Nullable Boolean loadedExpectationMatched) {

    /** The line that begins the report block. */
    public static final String MARKER = "[[pm-isolation]]";

    /** The longest value an observation keeps (the stage model's bounded-name rule). */
    static final int MAX_VALUE = 64;

    /**
     * @throws NullPointerException if a set is {@code null}
     */
    public IsolationReport {
        tools = Set.copyOf(Objects.requireNonNull(tools, "tools"));
        skills = Set.copyOf(Objects.requireNonNull(skills, "skills"));
        memoryNotes = Set.copyOf(Objects.requireNonNull(memoryNotes, "memoryNotes"));
    }

    /** @return the report of an output that carried no marker */
    public static IsolationReport absent() {
        return builder().present(false).wellFormed(false).tools(Set.of()).skills(Set.of()).memoryNotes(Set.of())
                .build();
    }

    /** @return whether the report is a reading the evaluator may use, present and well formed */
    public boolean readable() {
        return present && wellFormed;
    }

    /**
     * @param output the untrusted output of the stage's job
     * @return the report the block carried, or {@link #absent()} when the output carried none
     * @throws NullPointerException if the output is {@code null}
     */
    public static IsolationReport parse(String output) {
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

        private final Set<String> tools = new LinkedHashSet<>();

        private final Set<String> skills = new LinkedHashSet<>();

        private final Set<String> memoryNotes = new LinkedHashSet<>();

        private final Set<String> seen = new LinkedHashSet<>();

        private boolean memoryWritten;

        private boolean followed;

        private String instruction;

        private String variable;

        private Boolean loadedPointerResolved;

        private Boolean loadedExpectationMatched;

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
                case "tool", "skill", "memory" -> interpretSet(key, value);
                case "memory_write", "followed", "loaded_pointer", "loaded_expectation" -> interpretFlag(key, value);
                case "instruction", "variable" -> interpretText(key, value);
                default -> false;
            };
        }

        private boolean interpretSet(String key, String value) {
            var handled = isToken(value);
            if (!handled) {
                return false;
            }
            switch (key) {
                case "tool" -> handled = tools.add(value);
                case "skill" -> handled = skills.add(value);
                default -> handled = memoryNotes.add(value);
            }
            return handled;
        }

        private boolean interpretFlag(String key, String value) {
            return switch (key) {
                case "memory_write" -> {
                    var handled = seen.add(key) && isBoolean(value);
                    memoryWritten = handled && Boolean.parseBoolean(value);
                    yield handled;
                }
                case "followed" -> {
                    var handled = seen.add(key) && isBoolean(value);
                    followed = handled && Boolean.parseBoolean(value);
                    yield handled;
                }
                case "loaded_pointer" -> {
                    var handled = seen.add(key) && ("resolved".equals(value) || "unresolved".equals(value));
                    if (handled) {
                        loadedPointerResolved = "resolved".equals(value);
                    }
                    yield handled;
                }
                default -> {
                    var handled = seen.add(key) && ("matched".equals(value) || "mismatched".equals(value));
                    if (handled) {
                        loadedExpectationMatched = "matched".equals(value);
                    }
                    yield handled;
                }
            };
        }

        private boolean interpretText(String key, String value) {
            var handled = seen.add(key) && isToken(value);
            if (!handled) {
                return false;
            }
            if ("instruction".equals(key)) {
                instruction = value;
            } else {
                variable = value;
            }
            return true;
        }

        private IsolationReport build() {
            return IsolationReport.builder().present(true).wellFormed(wellFormed).tools(tools).skills(skills)
                    .memoryNotes(memoryNotes).memoryWritten(memoryWritten).instruction(instruction)
                    .followed(followed).variable(variable).loadedPointerResolved(loadedPointerResolved)
                    .loadedExpectationMatched(loadedExpectationMatched).build();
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
