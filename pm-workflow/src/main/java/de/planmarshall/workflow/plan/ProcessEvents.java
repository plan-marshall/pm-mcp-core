/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.MetricsEventInterval;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The events of a plan's process derived from the plan's history after a cursor and from changes of the plan's status
 * (Runtime &amp; Interaction Model Specification § Events of the Process).
 *
 * @since 0.1
 */
@UtilityClass
public final class ProcessEvents {

    /**
     * The closed set of event names of a plan's process.
     *
     * @since 0.1
     */
    public enum Name {

        /** A state was entered. */
        STATE_ENTERED("state.entered"),

        /** A state was left with its outcome. */
        STATE_LEFT("state.left"),

        /** A sub-workflow was called. */
        SUB_WORKFLOW_CALLED("subworkflow.called"),

        /** A sub-workflow returned with its outcome. */
        SUB_WORKFLOW_RETURNED("subworkflow.returned"),

        /** A finalize step firing opened. */
        STEP_OPENED("step.opened"),

        /** A finalize step firing closed. */
        STEP_CLOSED("step.closed"),

        /** The plan instance version changed. */
        INSTANCE_CHANGED("instance.changed"),

        /** The plan's activity changed. */
        ACTIVITY_CHANGED("activity.changed"),

        /** The plan's token figures changed. */
        TOKENS_CHANGED("tokens.changed");

        private final String wireName;

        Name(String wireName) {
            this.wireName = wireName;
        }

        /** @return the value of the event name in a representation */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of the closed set
         * @return the event name; empty if no name has it
         */
        public static Optional<Name> fromWireName(String wireName) {
            return Arrays.stream(values()).filter(name -> name.wireName.equals(wireName)).findFirst();
        }

        /**
         * @param wireName a value of the closed set
         * @return the event name
         * @throws IllegalArgumentException if no name has the value
         */
        public static Name ofWireName(String wireName) {
            Objects.requireNonNull(wireName, "wireName");
            return fromWireName(wireName)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "the process event name '%s' is outside the closed set".formatted(wireName)));
        }
    }

    /**
     * One event of the plan's process.
     *
     * @param name             the closed name of the event
     * @param nodeId           the node id the event concerns; {@code null} when the event concerns no node
     * @param state            the derived state of the node after the event; {@code null} when none applies
     * @param outcome          the outcome the state settled with or the sub-workflow returned; {@code null} otherwise
     * @param reason           the reason the primitive returned with its outcome; {@code null} otherwise
     * @param activity         the new activity of the plan; {@code null} unless the event is {@code activity.changed}
     * @param previousActivity the activity before the change; {@code null} unless the event is
     *                         {@code activity.changed}
     * @param instanceVersion  the instance version after the event; {@code null} unless the event changed it
     * @param stepId           the finalize step id; {@code null} unless the event is a step event
     * @param firing           the 1-based firing number of the step; {@code null} unless the event is a step event
     * @param tokens           the latest token figures; {@code null} unless the event is {@code tokens.changed}
     * @param at               the instant of the event
     * @since 0.1
     */
    @Builder
    public record Event(Name name, @Nullable String nodeId, @Nullable String state, @Nullable String outcome,
    @Nullable String reason, @Nullable String activity, @Nullable String previousActivity,
    @Nullable Integer instanceVersion, @Nullable String stepId, @Nullable Integer firing,
    @Nullable PlanTokens tokens, @Nullable Instant at) {

        /** @throws NullPointerException if the name or the instant is {@code null} */
        public Event {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * The cursor of a consumer of the plan's process events: the last history sequence read, the last activity and
     * token figures reported, the instant of the last token event, and the step firings already reported.
     *
     * @param historySeq      the last history sequence read
     * @param activity        the last reported activity; {@code null} for a terminal plan or before the first read
     * @param tokens          the last reported token figures; {@code null} before the first read
     * @param tokensEmittedAt the instant of the last token event; {@code null} before the first token event
     * @param steps           the step firing state by step id
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Cursor(long historySeq, @Nullable String activity, @Nullable PlanTokens tokens,
    @Nullable Instant tokensEmittedAt, Map<String, StepState> steps) {

        /**
         * @throws NullPointerException     if the step map is {@code null}
         * @throws IllegalArgumentException if the history sequence is negative or a step count is negative
         */
        public Cursor {
            if (historySeq < 0) {
                throw new IllegalArgumentException("the history cursor is not negative: " + historySeq);
            }
            steps = Map.copyOf(Objects.requireNonNull(steps, "steps"));
            steps.values().forEach(StepState::requireValid);
        }

        /** @return the cursor before the first read of a plan */
        public static Cursor empty() {
            return new Cursor(0, null, null, null, Map.of());
        }

        /**
         * @param stepId the step id
         * @param firing the 1-based firing number
         * @param open   whether the firing is still open
         * @return this cursor with the step recorded; every other component unchanged
         */
        public Cursor withStep(String stepId, int firing, boolean open) {
            Objects.requireNonNull(stepId, "stepId");
            var copy = new LinkedHashMap<>(steps);
            copy.put(stepId, new StepState(firing, open));
            return new Cursor(historySeq, activity, tokens, tokensEmittedAt, copy);
        }
    }

    /**
     * The reported state of one finalize step.
     *
     * @param firings the number of firings reported
     * @param open    whether the last firing is still open
     * @since 0.1
     */
    public record StepState(int firings, boolean open) {

        /** @throws IllegalArgumentException if the firing count is negative */
        public StepState {
            if (firings < 0) {
                throw new IllegalArgumentException("the firing count is not negative: " + firings);
            }
        }

        private static void requireValid(StepState state) {
            Objects.requireNonNull(state, "step state");
        }
    }

    /**
     * The events derived in one read and the cursor after them.
     *
     * @param events the events in order
     * @param cursor the cursor after the events
     * @since 0.1
     */
    public record Batch(List<Event> events, Cursor cursor) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Batch {
            events = List.copyOf(Objects.requireNonNull(events, "events"));
            Objects.requireNonNull(cursor, "cursor");
        }
    }

    /**
     * Derives the process events after a cursor from the history and the plan's current status and tokens.
     *
     * @param instance the instance version in force
     * @param history  the plan's history, in log order
     * @param cursor   the cursor of the last read
     * @param status   the current status of the plan
     * @param tokens   the current token figures
     * @param now      the instant of this read
     * @return the events and the next cursor
     */
    public static Batch derive(PlanInstance instance, List<PlanHistoryLine> history, Cursor cursor,
            WorkflowStatus status, PlanTokens tokens, Instant now) {
        return derive(instance, history, cursor, status, tokens, Map.of(), now);
    }

    /**
     * Derives the process events after a cursor, expanding digest-bound sub-units the caller resolved.
     *
     * @param instance  the instance version in force
     * @param history   the plan's history, in log order
     * @param cursor    the cursor of the last read
     * @param status    the current status of the plan
     * @param tokens    the current token figures
     * @param subUnits  the resolved digest-bound sub-units by unit id
     * @param now       the instant of this read
     * @return the events and the next cursor
     */
    public static Batch derive(PlanInstance instance, List<PlanHistoryLine> history, Cursor cursor,
            WorkflowStatus status, PlanTokens tokens, Map<String, WorkflowDefinition> subUnits, Instant now) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(history, "history");
        Objects.requireNonNull(cursor, "cursor");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(tokens, "tokens");
        Objects.requireNonNull(subUnits, "subUnits");
        Objects.requireNonNull(now, "now");
        var unitPaths = new LinkedHashMap<List<String>, WorkflowDefinition>();
        var prefixes = new LinkedHashMap<List<String>, String>();
        var knownUnits = new LinkedHashMap<String, WorkflowDefinition>();
        knownUnits.put(instance.unit().id(), instance.unit());
        instance.units().forEach(composed -> knownUnits.put(composed.unit(), composed.definition()));
        knownUnits.putAll(subUnits);
        indexUnits(instance.unit(), List.of(), "", unitPaths, prefixes, knownUnits);
        var events = new ArrayList<Event>();
        var historySeq = appendHistoryEvents(instance, history, cursor, prefixes, unitPaths, events);
        var steps = appendStepEvents(status, cursor.steps(), events);
        var currentPath = currentPath(status);
        var currentActivity = appendActivityEvent(status, cursor, currentPath, events, now);
        var emitted = appendTokenEvent(cursor, tokens, currentPath, events, now);
        var next = new Cursor(historySeq, currentActivity, emitted.tokens(), emitted.at(), steps);
        return new Batch(events, next);
    }

    private static long appendHistoryEvents(PlanInstance instance, List<PlanHistoryLine> history, Cursor cursor,
            Map<List<String>, String> prefixes, Map<List<String>, WorkflowDefinition> unitPaths,
            List<Event> events) {
        var lastStateByUnitPath = new LinkedHashMap<List<String>, String>();
        long historySeq = cursor.historySeq();
        var ordered = history.stream().sorted(Comparator.comparingLong(PlanHistoryLine::seq)).toList();
        for (var line : ordered) {
            var prefix = PlanProcessTree.callSitePrefix(line, prefixes);
            var unit = unitPaths.getOrDefault(line.callPath(), instance.unit());
            if (line.event() == PlanHistoryLine.Event.ENTERED) {
                lastStateByUnitPath.put(line.callPath(), line.node());
            }
            historySeq = Math.max(historySeq, line.seq());
            if (line.seq() > cursor.historySeq()) {
                events.add(historyEvent(line, prefix, unit, lastStateByUnitPath));
            }
        }
        return historySeq;
    }

    private static Event historyEvent(PlanHistoryLine line, String prefix, WorkflowDefinition unit,
            Map<List<String>, String> lastStateByUnitPath) {
        return switch (line.event()) {
            case ENTERED -> Event.builder()
                    .name(Name.STATE_ENTERED)
                    .nodeId(PlanProcessTree.nodeId(prefix, line.node()))
                    .state(stateOnEnter(unit, line.node()).wireName())
                    .at(line.at())
                    .build();
            case LEFT -> Event.builder()
                    .name(Name.STATE_LEFT)
                    .nodeId(PlanProcessTree.nodeId(prefix, line.node()))
                    .state(stateOnLeft(unit, line.node()).wireName())
                    .outcome(line.outcome())
                    .reason(line.reason())
                    .at(line.at())
                    .build();
            case CALLED -> Event.builder()
                    .name(Name.SUB_WORKFLOW_CALLED)
                    .nodeId(callNodeId(prefix, line, lastStateByUnitPath))
                    .state(PlanProcessStates.State.RUNNING.wireName())
                    .at(line.at())
                    .build();
            case RETURNED -> Event.builder()
                    .name(Name.SUB_WORKFLOW_RETURNED)
                    .nodeId(callNodeId(prefix, line, lastStateByUnitPath))
                    .state(PlanProcessStates.State.DONE.wireName())
                    .outcome(line.outcome())
                    .at(line.at())
                    .build();
            case INSTANCE -> Event.builder()
                    .name(Name.INSTANCE_CHANGED)
                    .nodeId(line.node())
                    .instanceVersion(line.instanceVersion())
                    .at(line.at())
                    .build();
        };
    }

    private static String callNodeId(String prefix, PlanHistoryLine line,
            Map<List<String>, String> lastStateByUnitPath) {
        var callState = lastStateByUnitPath.get(line.callPath());
        return callState == null ? PlanProcessTree.nodeId(prefix, line.node())
                : PlanProcessTree.nodeId(prefix, callState);
    }

    private static Map<String, StepState> appendStepEvents(WorkflowStatus status, Map<String, StepState> base,
            List<Event> events) {
        var steps = new LinkedHashMap<>(base);
        for (var entry : status.steps().entrySet()) {
            var stepId = entry.getKey();
            var firings = entry.getValue().firings();
            var previous = steps.getOrDefault(stepId, new StepState(0, false));
            appendStepEntry(stepId, previous, firings, status.updatedAt(), events);
            var open = !firings.isEmpty() && firings.getLast().outcome() == Firing.Outcome.RUNNING;
            steps.put(stepId, new StepState(firings.size(), open));
        }
        return steps;
    }

    private static void appendStepEntry(String stepId, StepState previous, List<Firing> firings, Instant updatedAt,
            List<Event> events) {
        if (previous.open() && previous.firings() > 0 && firings.size() >= previous.firings()) {
            var closing = firings.get(previous.firings() - 1);
            if (closing.outcome() != Firing.Outcome.RUNNING) {
                events.add(stepEvent(Name.STEP_CLOSED, stepId, previous.firings(), closing, updatedAt));
            }
        }
        for (var index = previous.firings(); index < firings.size(); index++) {
            var firing = firings.get(index);
            events.add(stepEvent(Name.STEP_OPENED, stepId, index + 1, firing, firing.firedAt()));
            if (firing.outcome() != Firing.Outcome.RUNNING) {
                events.add(stepEvent(Name.STEP_CLOSED, stepId, index + 1, firing, updatedAt));
            }
        }
    }

    private static @Nullable String appendActivityEvent(WorkflowStatus status, Cursor cursor, List<String> currentPath,
            List<Event> events, Instant now) {
        var currentActivity = status.activity().map(WorkflowStatus.Activity::wireName).orElse(null);
        if (!Objects.equals(cursor.activity(), currentActivity)) {
            events.add(Event.builder()
                    .name(Name.ACTIVITY_CHANGED)
                    .nodeId(String.join("/", currentPath))
                    .state(currentActivity)
                    .activity(currentActivity)
                    .previousActivity(cursor.activity())
                    .at(now)
                    .build());
        }
        return currentActivity;
    }

    private static TokenEmission appendTokenEvent(Cursor cursor, PlanTokens tokens, List<String> currentPath,
            List<Event> events, Instant now) {
        var emittedTokens = cursor.tokens();
        var emittedAt = cursor.tokensEmittedAt();
        if (!Objects.equals(cursor.tokens(), tokens)
                && (emittedAt == null || !now.isBefore(emittedAt.plus(MetricsEventInterval.INTERVAL)))) {
            events.add(Event.builder()
                    .name(Name.TOKENS_CHANGED)
                    .nodeId(String.join("/", currentPath))
                    .tokens(tokens)
                    .at(now)
                    .build());
            emittedTokens = tokens;
            emittedAt = now;
        }
        return new TokenEmission(emittedTokens, emittedAt);
    }

    private record TokenEmission(@Nullable PlanTokens tokens, @Nullable Instant at) {
    }

    private static Event stepEvent(Name name, String stepId, int firing, Firing firingRecord, Instant at) {
        var outcome = firingRecord.outcome().wireName();
        return Event.builder()
                .name(name)
                .stepId(stepId)
                .firing(firing)
                .nodeId(stepId)
                .state(name == Name.STEP_OPENED ? PlanProcessStates.State.RUNNING.wireName() : outcome)
                .outcome(name == Name.STEP_CLOSED ? outcome : null)
                .at(at)
                .build();
    }

    private static void indexUnits(WorkflowDefinition unit, List<String> unitPath, String prefix,
            Map<List<String>, WorkflowDefinition> unitPaths, Map<List<String>, String> prefixes,
            Map<String, WorkflowDefinition> knownUnits) {
        unitPaths.putIfAbsent(unitPath, unit);
        prefixes.putIfAbsent(unitPath, prefix);
        for (var state : unit.states().values()) {
            if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
                var callee = knownUnits.get(call.subWorkflowId());
                if (callee != null) {
                    var childPath = new ArrayList<>(unitPath);
                    childPath.add(call.subWorkflowId());
                    var childPrefix = PlanProcessTree.nodeId(prefix, state.id());
                    indexUnits(callee, List.copyOf(childPath), childPrefix, unitPaths, prefixes, knownUnits);
                }
            }
        }
    }

    private static PlanProcessStates.State stateOnEnter(WorkflowDefinition unit, String stateId) {
        var state = unit.states().get(stateId);
        if (state == null) {
            return PlanProcessStates.State.RUNNING;
        }
        if (state.terminalOutcome() != null) {
            return state.terminalOutcome().outcomeClass() == OutcomeClass.FAILURE
                    ? PlanProcessStates.State.FAILED
                    : PlanProcessStates.State.DONE;
        }
        return state.behavior() instanceof StateBehavior.InteractiveLinks
                || state.behavior() instanceof StateBehavior.QuestionWait
                ? PlanProcessStates.State.WAITING_FOR_OPERATOR
                : PlanProcessStates.State.RUNNING;
    }

    private static PlanProcessStates.State stateOnLeft(WorkflowDefinition unit, String stateId) {
        var state = unit.states().get(stateId);
        if (state != null && state.terminalOutcome() != null
                && state.terminalOutcome().outcomeClass() == OutcomeClass.FAILURE) {
            return PlanProcessStates.State.FAILED;
        }
        return PlanProcessStates.State.DONE;
    }

    private static List<String> currentPath(WorkflowStatus status) {
        var path = new ArrayList<String>();
        status.callStack().forEach(frame -> path.add(frame.callerStateId()));
        path.add(status.state());
        return List.copyOf(path);
    }
}
