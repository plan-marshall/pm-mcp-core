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

import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.VerificationStages;

/**
 * The report a stage's probe task writes into its output (PM-CLIENT-5, Harness Profiles § Profile Verification; the
 * observable the plan fixes for the probe tasks that have no specification of their own): a block that begins with
 * {@value #MARKER} and carries one {@code key=value} line per observable.
 * <p>
 * The block is the only part of the output a stage evaluator inspects, and since PLAN-V2-269 it inspects the block for
 * its presence and its shape ({@code readable()}) alone: every value a verdict uses is the runtime's measure in
 * {@link StageFacts}. The value members below are the compiled wire vocabulary of ADR runtime-worker/031 and are read by
 * the tests only. The last marker wins, because a task ends its answer with
 * the block, and the block runs to the end of the output: a line there that is no {@code key=value} line makes the
 * report malformed. Everything before the marker is the harness's own text and is ignored, so a block the harness echoed
 * earlier can neither forge an observation nor fail a stage it did not fail. The keys are the compiled vocabulary:
 * <ul>
 * <li>{@code version=} — the version the serving program printed (one line)</li>
 * <li>{@code event=} — one of {@link VerificationStages#EVENT_KINDS}, repeatable</li>
 * <li>{@code env=} — the name of an environment variable the worker saw, repeatable</li>
 * <li>{@code exit=} — the worker's exit code (one line)</li>
 * <li>{@code sigterm=exited|running} — whether the worker exited on {@code SIGTERM} (one line)</li>
 * <li>{@code relay=left|none} — whether the worker left a relay behind (one line)</li>
 * <li>{@code pointer=resolved|unresolved} — whether every declared pointer resolved (one line)</li>
 * <li>{@code usage.<figure>=<value>} — a usage figure, its value, or {@code missing} / {@code differs}</li>
 * </ul>
 * A line the vocabulary does not know, a duplicated single-valued key and a value outside its closed set make the
 * report {@code wellFormed = false}: the stage's evaluator then fails the stage, never reads the line as absent.
 *
 * @param present          whether the output carried the marker at all
 * @param wellFormed       whether every line of the block was understood
 * @param version          the version the serving program printed; {@code null} when the block names none
 * @param eventKinds       the activity kinds the report names
 * @param environmentNames the environment variable names the worker saw
 * @param figures          the usage figures and their values
 * @param exitCode         the worker's exit code, {@code -1} when the block names none
 * @param sigtermExited    whether the worker exited on {@code SIGTERM}
 * @param relayLeft        whether the worker left a relay behind
 * @param pointerResolved  whether every declared pointer resolved
 * @param sigtermObserved  whether the block named the SIGTERM fact
 * @param relayObserved    whether the block named the relay fact
 * @since 0.1
 */
@Builder
public record ProbeReport(boolean present, boolean wellFormed, @Nullable String version, Set<String> eventKinds,
Set<String> environmentNames, Map<String, String> figures, int exitCode, boolean sigtermExited,
boolean relayLeft, boolean pointerResolved, boolean sigtermObserved, boolean relayObserved) {

    /** The line that begins the report block. */
    public static final String MARKER = "[[pm-probe]]";

    /** The prefix of a usage figure's key. */
    public static final String USAGE_PREFIX = "usage.";

    /** The value of a figure the worker did not carry. */
    public static final String MISSING = "missing";

    /** The value of a figure that does not agree with the harness's own record. */
    public static final String DIFFERS = "differs";

    /**
     * @throws NullPointerException if a set, a map or a value is {@code null}
     */
    public ProbeReport {
        eventKinds = Set.copyOf(Objects.requireNonNull(eventKinds, "eventKinds"));
        environmentNames = Set.copyOf(Objects.requireNonNull(environmentNames, "environmentNames"));
        figures = Map.copyOf(Objects.requireNonNull(figures, "figures"));
    }

    /** @return the report of an output that carried no marker */
    public static ProbeReport absent() {
        return builder().present(false).wellFormed(false).eventKinds(Set.of()).environmentNames(Set.of())
                .figures(Map.of()).exitCode(-1).build();
    }

    /** @return whether the report is a measurement the evaluators may read, present and well formed */
    public boolean readable() {
        return present && wellFormed;
    }

    /**
     * Parses a stage's output. The last marker wins, because a task ends its answer with the block: a block the harness
     * echoed earlier is chatter. Everything after the marker is the block, so a line there that is no {@code key=value}
     * line makes the report malformed instead of ending the block early.
     *
     * @param output the untrusted output of a stage's job
     * @return the report the block carried, or {@link #absent()} when the output carried none
     * @throws NullPointerException if the output is {@code null}
     */
    public static ProbeReport parse(String output) {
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

    /** @return the index of the last line that is the marker alone; {@code -1} when no line is */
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

        private final Set<String> events = new LinkedHashSet<>();

        private final Set<String> environment = new LinkedHashSet<>();

        private final Map<String, String> figures = new LinkedHashMap<>();

        private final Set<String> seen = new LinkedHashSet<>();

        private String version;

        private int exitCode = -1;

        private boolean sigtermExited;

        private boolean relayLeft;

        private boolean pointerResolved;

        private boolean sigtermObserved;

        private boolean relayObserved;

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
                case "version" -> {
                    var handled = seen.add(key) && isToken(value);
                    if (handled) {
                        version = value;
                    }
                    yield handled;
                }
                case "event" -> {
                    var handled = VerificationStages.EVENT_KINDS.contains(value);
                    if (handled) {
                        events.add(value);
                    }
                    yield handled;
                }
                case "env" -> {
                    var handled = isToken(value);
                    if (handled) {
                        environment.add(value);
                    }
                    yield handled;
                }
                case "exit" -> {
                    var handled = seen.add(key) && isNumber(value, 3);
                    if (handled) {
                        exitCode = Integer.parseInt(value);
                    }
                    yield handled;
                }
                case "sigterm" -> {
                    var handled = seen.add(key) && ("exited".equals(value) || "running".equals(value));
                    sigtermExited = handled && "exited".equals(value);
                    sigtermObserved = handled;
                    yield handled;
                }
                case "relay" -> {
                    var handled = seen.add(key) && ("left".equals(value) || "none".equals(value));
                    relayLeft = handled && "left".equals(value);
                    relayObserved = handled;
                    yield handled;
                }
                case "pointer" -> {
                    var handled = seen.add(key) && ("resolved".equals(value) || "unresolved".equals(value));
                    pointerResolved = handled && "resolved".equals(value);
                    yield handled;
                }
                default -> figure(key, value);
            };
        }

        private boolean figure(String key, String value) {
            if (!key.startsWith(USAGE_PREFIX) || key.length() == USAGE_PREFIX.length()) {
                return false;
            }
            var name = key.substring(USAGE_PREFIX.length());
            if (!ProfileStages.REPORT_FIGURES.contains(name) || !isToken(value)) {
                return false;
            }
            return figures.put(name, value) == null;
        }

        private ProbeReport build() {
            return ProbeReport.builder().present(true).wellFormed(wellFormed).version(version).eventKinds(events)
                    .environmentNames(environment).figures(figures).exitCode(exitCode).sigtermExited(sigtermExited)
                    .relayLeft(relayLeft).pointerResolved(pointerResolved).sigtermObserved(sigtermObserved)
                    .relayObserved(relayObserved).build();
        }

        private static boolean isNumber(String value, int maxDigits) {
            if (value.isEmpty() || value.length() > maxDigits) {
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

        private static boolean isToken(String value) {
            return !value.isBlank() && value.length() <= 64
                    && value.chars().noneMatch(character -> Character.isISOControl((char) character));
        }
    }
}
