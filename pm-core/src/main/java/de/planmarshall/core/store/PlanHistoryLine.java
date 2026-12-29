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

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One line of a plan's history {@code mcp/history.jsonl} (Store Schemas § The Plan's History): a state entered or left,
 * a sub-workflow called or returned, or an instance version taking force, with the plan's phase, the call stack and the
 * instance version in force at the line.
 * <p>
 * The history is append-only and never rewritten, and it is the record from which the runtime derives the state of
 * every node of the plan's process: {@code mcp/status.json} records where the plan is, the history records where it
 * has been, which branch it took and with which outcome.
 * <p>
 * A {@code left} line names the reason of its outcome when the primitive's result carried one: the reason is data
 * that explains the outcome and never chose the transition. It is an optional member, written only when present, so a
 * line without a reason is the line of format version {@value #FORMAT_VERSION} it always was.
 * <p>
 * A line written while a unit runs in a call names the calling states: {@code callerPath} holds the id of the state
 * that made the call of every frame of the call stack, beside the sub-workflow ids of {@code callPath}. Two states
 * that call the same unit give its lines the same call path and different caller paths, so a reader places a line
 * under the step that made the call. The member is optional too: a line outside a call carries none, and a line
 * written before the member existed is read with an empty caller path.
 *
 * @param formatVersion   the format version, always {@value #FORMAT_VERSION}
 * @param seq             the position of the line in the plan's history, one above the last
 * @param event           what the line records
 * @param node            the fully qualified state id, the sub-workflow id, or {@code plan} for an instance line
 * @param callPath        the sub-workflow id of every frame of the call stack, bottom to top
 * @param callerPath      the id of the calling state of every frame of the call stack, bottom to top, one per entry of
 *                        {@code callPath}; empty outside a call and on a line written before the member existed
 * @param phase           the plan's phase value at the line; {@code null} before the first phase is called
 * @param outcome         the outcome the state settled or the sub-workflow returned, or on an instance line the wire
 *                        name of the composition event its version took force by ({@code null} on an instance line
 *                        written before the event was named); {@code null} otherwise
 * @param reason          the wire name of the reason of the outcome of a {@code left} line whose result carried one;
 *                        {@code null} otherwise
 * @param instanceVersion the instance version in force at the line
 * @param at              when the line was written
 * @since 0.1
 */
@Builder
public record PlanHistoryLine(int formatVersion, long seq, Event event, String node, List<String> callPath,
@Nullable List<String> callerPath, @Nullable String phase, @Nullable String outcome, @Nullable String reason, int instanceVersion, Instant at) {

    /** The format version of the history line. */
    public static final int FORMAT_VERSION = 1;

    /** The most frames a plan's call stack can have, so the most entries a line's call path can carry. */
    public static final int MAX_CALL_PATH = 5;

    /**
     * The grammar of an outcome: a lower-case letter, then lower-case letters, digits, {@code _} or {@code -}, so every
     * outcome wire name the primitive registry admits is written (ADR {@code core-spi/013}).
     */
    static final Pattern OUTCOME_PATTERN = Pattern.compile("^[a-z][a-z0-9_-]*$");

    /**
     * The grammar of a reason: a lower-case letter, then lower-case letters, digits or {@code _}; no hyphen, as the
     * registry's reason wire names have none.
     */
    static final Pattern REASON_PATTERN = Pattern.compile("^[a-z][a-z0-9_]*$");

    /**
     * Refuses a line that does not fit the schema. A {@code null} phase or outcome is a value, not a missing component.
     *
     * @param formatVersion   the format version
     * @param seq             the position of the line, from {@code 1}
     * @param event           what the line records
     * @param node            the node of the line
     * @param callPath        the call stack of the line
     * @param callerPath      the calling states of the call stack, or {@code null} for none
     * @param phase           the phase at the line, or {@code null}
     * @param outcome         the outcome of the line, or {@code null}
     * @param reason          the reason of the outcome of a {@code left} line, or {@code null}
     * @param instanceVersion the instance version in force
     * @param at              when the line was written
     * @throws IllegalArgumentException if the format version, the sequence, the node, the call path, the caller path,
     *                                  the outcome, the reason or the instance version does not fit, a caller path
     *                                  names another number of frames than the call path or an empty state id, or a
     *                                  reason is on a line that is no {@code left} line or carries no outcome
     * @throws NullPointerException     if a required component is {@code null}
     */
    public PlanHistoryLine {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("the history line format version is %d, not %d"
                    .formatted(formatVersion, FORMAT_VERSION));
        }
        if (seq < 1) {
            throw new IllegalArgumentException("the history line sequence is %d, not from 1".formatted(seq));
        }
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(node, "node");
        Objects.requireNonNull(callPath, "callPath");
        Objects.requireNonNull(at, "at");
        callPath = List.copyOf(callPath);
        if (node.isEmpty()) {
            throw new IllegalArgumentException("the history line names no node");
        }
        if (callPath.size() > MAX_CALL_PATH) {
            throw new IllegalArgumentException("the history line carries %d call frames, not at most %d"
                    .formatted(callPath.size(), MAX_CALL_PATH));
        }
        callerPath = callerPath == null ? List.of() : List.copyOf(callerPath);
        if (!callerPath.isEmpty() && callerPath.size() != callPath.size()) {
            throw new IllegalArgumentException("the history line names %d calling states for %d call frames"
                    .formatted(callerPath.size(), callPath.size()));
        }
        if (callerPath.stream().anyMatch(String::isEmpty)) {
            throw new IllegalArgumentException("the history line names a calling state without an id");
        }
        if (outcome != null && !OUTCOME_PATTERN.matcher(outcome).matches()) {
            throw new IllegalArgumentException("the history line outcome '%s' is not a lowercase identifier"
                    .formatted(outcome));
        }
        if (reason != null) {
            requireReason(event, outcome, reason);
        }
        if (instanceVersion < 1) {
            throw new IllegalArgumentException("the history line names the instance version %d, not from 1"
                    .formatted(instanceVersion));
        }
    }

    /**
     * @param seq             the position of the line
     * @param event           what the line records
     * @param node            the node of the line
     * @param callPath        the call stack at the line
     * @param phase           the phase at the line, or {@code null}
     * @param outcome         the outcome of the line, or {@code null}
     * @param instanceVersion the instance version in force
     * @param at              when the line was written
     * @return the line
     */
    public static PlanHistoryLine of(long seq, Event event, String node, List<String> callPath, String phase,
            String outcome, int instanceVersion, Instant at) {
        return new PlanHistoryLine(FORMAT_VERSION, seq, event, node, callPath, null, phase, outcome, null,
                instanceVersion, at);
    }

    private static void requireReason(Event event, @Nullable String outcome, String reason) {
        if (!REASON_PATTERN.matcher(reason).matches()) {
            throw new IllegalArgumentException("the history line reason '%s' is not a lowercase identifier"
                    .formatted(reason));
        }
        if (event != Event.LEFT) {
            throw new IllegalArgumentException("the history line reason '%s' is on a '%s' line, not a 'left' line"
                    .formatted(reason, event.wireName()));
        }
        if (outcome == null) {
            throw new IllegalArgumentException("the history line reason '%s' explains no outcome".formatted(reason));
        }
    }

    /**
     * The path of the calling states as a reader joins it: the call-site prefix of the node ids of the unit the line
     * was written in.
     *
     * @return the calling states of the line's call stack; empty for a line outside a call and for a line written
     *         before the member existed, which a reader tells apart by the call path
     */
    @Override
    public List<String> callerPath() {
        var path = callerPath;
        return path == null ? List.of() : path;
    }

    /**
     * Whether the line was written in the unit a reader reached through these frames. A line that names its calling
     * states belongs to the one call site; a line written before the member existed names none and belongs to every
     * call site of its call path, as it always did.
     *
     * @param unitCallPath the sub-workflow id of every frame down to the unit, bottom to top
     * @param callSitePath the id of the calling state of every such frame
     * @return whether the line belongs to the unit called through these states
     * @throws NullPointerException if an argument is {@code null}
     */
    public boolean writtenIn(List<String> unitCallPath, List<String> callSitePath) {
        Objects.requireNonNull(unitCallPath, "unitCallPath");
        Objects.requireNonNull(callSitePath, "callSitePath");
        return callPath.equals(unitCallPath) && (callerPath().isEmpty() || callerPath().equals(callSitePath));
    }

    /**
     * @return the outcome as an optional value
     */
    public Optional<String> outcomeValue() {
        return Optional.ofNullable(outcome);
    }

    /**
     * @return the reason of the outcome as an optional value; empty for a line without one
     */
    public Optional<String> reasonValue() {
        return Optional.ofNullable(reason);
    }

    /**
     * @return the phase as an optional value
     */
    public Optional<String> phaseValue() {
        return Optional.ofNullable(phase);
    }

    /**
     * What a history line records (Store Schemas § The Plan's History).
     *
     * @since 0.1
     */
    public enum Event {

        /** A state was entered. */
        ENTERED("entered"),

        /** A state was left, its outcome settled. */
        LEFT("left"),

        /** A sub-workflow was called. */
        CALLED("called"),

        /** A sub-workflow returned. */
        RETURNED("returned"),

        /** A new instance version took force. */
        INSTANCE("instance");

        private final String wireName;

        Event(String wireName) {
            this.wireName = wireName;
        }

        /**
         * @return the value of the {@code event} member of a history line
         */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the value of the {@code event} member
         * @return the event
         * @throws IllegalArgumentException if no event carries the name
         */
        public static Event ofWireName(String wireName) {
            for (var event : values()) {
                if (event.wireName.equals(wireName)) {
                    return event;
                }
            }
            throw new IllegalArgumentException("no history event is named '%s'".formatted(wireName));
        }
    }
}
