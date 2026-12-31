/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.diagram;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The fixtures of the unit-adapter tests: the verified fixture unit {@code diagram/diagram-fixture.pmwf}, the identity
 * functions the caller supplies, and what the tests expect of the graph the adapter builds from it.
 * <p>
 * Every identifier, kind and edge below is contract, not sampled test data: the fixture unit is the contract the three
 * existing diagram forms already render, and the lists restate its declared states, their kinds and their outcome
 * transitions in declaration order, so a change of the adapter shows as a difference here.
 *
 * @since 0.1
 */
@UtilityClass
final class UnitLayoutFixtures {

    /** A caller's identity function that keeps every state identifier as it is. */
    static final UnaryOperator<String> IDENTITY = id -> id;

    /** A caller's identity function that prefixes every state identifier. */
    static final UnaryOperator<String> PREFIXED = id -> "node:" + id;

    /** The prefix {@link #PREFIXED} puts in front of every identifier. */
    static final String PREFIX = "node:";

    /** A state a caller prunes, so that the tests can ask for a graph without it. */
    static final String PRUNED = "build.judge";

    /** The engine-owned abort terminal a verifier-accepted unit may name as a target without declaring it. */
    static final String ABORT_TERMINAL = "epic.aborted";

    /** A state targeted by an incoming transition of {@link #PRUNED}, which the pruned graph has no edge of. */
    static final String PRUNED_PREDECESSOR = "build.implement";

    /** A state the pruned state used to reach, which the pruned graph has no edge of. */
    static final String PRUNED_SUCCESSOR = "build.commit";

    /** The states of the fixture unit, the start state first and the rest in declaration order. */
    static final List<String> STATE_IDS = List.of("review.entry", "review.prepare", "build.compile", "build.compose",
            "build.implement", "build.judge", "build.commit", "review.ask", "diagram.done", "diagram.failed");

    /** The states of {@link #startNotFirst()}, the start state declared after another state. */
    static final List<String> UNORDERED_IDS = List.of("review.prepare", "review.entry", "build.compile", "build.compose",
            "build.implement", "build.judge", "build.commit", "review.ask", "diagram.done", "diagram.failed");

    /**
     * A unit whose only transition targets the engine-owned abort terminal {@link #ABORT_TERMINAL}, which the unit does
     * not declare: the static verifier accepts such a unit, because the engine enters that terminal. Written for the
     * adapter's refusal path — {@code DiagramFixtures} keeps its validator private, so the test cannot run it here.
     */
    private static final String ABORT_TERMINAL_UNIT = """
            ---
            name: epic.next-work
            description: A unit whose abort link targets the engine abort terminal.
            type: task
            icon: unit.task
            exit: done
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow epic.next-work version 1 format 1
            scope subworkflow
            start epic.source

            state epic.source
                link abort cancel_landed ()
                    do diagram.proceed
                        done -> epic.aborted
            """;

    /** The kind of every state of the fixture unit, as the diagrams name it. */
    static final Map<String, String> KINDS = Map.ofEntries(
            Map.entry("review.entry", "link"),
            Map.entry("review.prepare", "auto"),
            Map.entry("build.compile", "job"),
            Map.entry("build.compose", "composite_job"),
            Map.entry("build.implement", "job"),
            Map.entry("build.judge", "job"),
            Map.entry("build.commit", "call"),
            Map.entry("review.ask", "awaiting_user"),
            Map.entry("diagram.done", "terminal"),
            Map.entry("diagram.failed", "terminal"));

    /** The outcome transitions of the fixture unit in declaration order, as {@code from->to:outcome}. */
    static final List<String> EDGES = List.of(
            "review.entry->review.prepare:done",
            "review.entry->build.compile:chosen",
            "review.entry->review.entry:declined",
            "review.entry->review.ask:done",
            "review.prepare->build.compile:done",
            "review.prepare->build.compose:skipped",
            "build.compile->build.compose:succeeded",
            "build.compile->diagram.failed:failed",
            "build.compile->diagram.failed:cancelled",
            "build.compose->build.implement:succeeded",
            "build.compose->diagram.failed:failed",
            "build.compose->diagram.failed:cancelled",
            "build.implement->build.judge:approved",
            "build.implement->diagram.failed:lost",
            "build.judge->build.commit:approved",
            "build.judge->diagram.failed:lost",
            "build.commit->diagram.done:done",
            "build.commit->review.ask:done",
            "build.commit->diagram.failed:stepped_out",
            "review.ask->review.entry:answered");

    /** @return the verified fixture unit the adapter reads */
    static WorkflowDefinition unit() {
        return DiagramFixtures.fixture();
    }

    /**
     * @return the verified fixture unit with its state map reordered, so that its start state is declared after another
     *         state; the unit's graph, its types and its verification are the fixture's, only the map order differs
     */
    static WorkflowDefinition startNotFirst() {
        var unit = unit();
        var startState = unit.startState();
        var reordered = new LinkedHashMap<String, StateNode>();
        unit.states().values().stream()
                .filter(state -> !state.id().equals(startState))
                .findFirst()
                .ifPresent(state -> reordered.put(state.id(), state));
        unit.states().forEach(reordered::putIfAbsent);
        return WorkflowDefinition.builder()
                .frontmatter(unit.frontmatter())
                .id(unit.id())
                .version(unit.version())
                .scope(unit.scope())
                .resultSchema(unit.resultSchema())
                .instance(unit.instance())
                .declarations(unit.declarations())
                .decisions(unit.decisions())
                .formatVersion(unit.formatVersion())
                .origin(unit.origin())
                .derivedFrom(unit.derivedFrom())
                .startState(startState)
                .entryBindings(unit.entryBindings())
                .migrations(unit.migrations())
                .states(reordered)
                .location(unit.location())
                .build();
    }

    /** @return the pruned state set of a caller that leaves {@link #PRUNED} out */
    static Set<String> prunedStates() {
        return Set.of(PRUNED);
    }

    /** @return a unit whose transition targets the engine abort terminal it does not declare */
    static WorkflowDefinition abortTerminal() {
        return DiagramFixtures.parse("layout-abort.pmwf", ABORT_TERMINAL_UNIT);
    }

    /**
     * @param graph the graph the adapter built
     * @return its edges in declaration order, as {@code from->to:outcome}
     */
    static List<String> edgeKeys(LayoutGraph graph) {
        return graph.edges().stream()
                .map(edge -> "%s->%s:%s".formatted(edge.from(), edge.to(), edge.kind()))
                .toList();
    }
}
