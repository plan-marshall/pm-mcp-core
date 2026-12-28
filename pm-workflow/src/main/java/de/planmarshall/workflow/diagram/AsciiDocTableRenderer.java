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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.ast.LinkSpec;
import de.planmarshall.workflow.ast.ParamSpec;
import de.planmarshall.workflow.ast.ParamType;
import de.planmarshall.workflow.ast.Phase;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.ast.WorkflowScope;

/**
 * Renders a unit as AsciiDoc tables (PM-IMPL-5): for the phase the unit carries, if it is a phase sub-workflow, a
 * state table, a link table and an outcome table, each titled with that phase value.
 * <ul>
 * <li><b>States</b>: exactly the columns of the State Catalogue: <em>State id</em>, <em>Phase value</em>,
 * <em>Kind</em> ({@link StateKind}), <em>Entered from</em> ({@code start} for the start state, {@code entry <name>} for
 * each entry that binds the state, then the source of every incoming transition once), <em>Offered links /
 * outcomes</em> (the task label of a task state, the declared and implicit links, the distinct outcomes of the engine
 * transitions, or the outcome a terminal state reports),
 * <em>Exits to</em> (every target once) and <em>Defined in</em>, which is emitted empty because it is maintained by
 * hand in the catalogue. The <em>Phase value</em> of a unit that is no phase sub-workflow is empty: no unit and no
 * state declares a phase of its own, so the tables of such a unit carry no phase title and show {@code -} in that
 * column.</li>
 * <li><b>Links</b>: one row per declared link and per implicit link (see
 * {@link StateTransitions#implicitLinks(WorkflowScope, StateNode)}) with its relation, identifier, form, free
 * parameters and guard, the configuration clause of the guard included; emitted only for a group that has a link.</li>
 * <li><b>Outcomes</b>: one row per transition with its outcome (and the link whose action it routes), its result
 * guard and its next state; emitted only for a group that has a transition.</li>
 * </ul>
 * A cell that has nothing to show holds {@code -}; a {@code |} inside a cell is escaped.
 *
 * @since 0.1
 */
final class AsciiDocTableRenderer {

    private static final String NONE = "-";
    private static final String LIST_SEPARATOR = ", ";
    private static final String TABLE_DELIMITER = "|===";

    private final StringBuilder out = new StringBuilder();

    private AsciiDocTableRenderer() {
    }

    /**
     * Renders a unit.
     *
     * @param definition the unit
     * @return the tables, every line ended by a line feed
     */
    static String render(WorkflowDefinition definition) {
        var renderer = new AsciiDocTableRenderer();
        renderer.renderUnit(definition);
        return renderer.out.toString();
    }

    private void renderUnit(WorkflowDefinition definition) {
        var transitions = StateTransitions.of(definition);
        var phase = PhaseGroup.of(definition);
        var states = List.copyOf(definition.states().values());
        stateTable(definition, transitions, phase, states);
        linkTable(definition.scope(), phase, states);
        outcomeTable(transitions, phase, states);
    }

    private void stateTable(WorkflowDefinition definition, StateTransitions transitions, PhaseGroup phase,
            List<StateNode> states) {
        header(phase, "states", "2,1,1,2,3,2,2", "State id", "Phase value", "Kind", "Entered from",
                "Offered links / outcomes", "Exits to", "Defined in");
        for (var state : states) {
            row(code(state.id()), phase.cell(),
                    code(StateKind.of(state.behavior()).label()),
                    enteredFrom(definition, transitions, state), offered(definition.scope(), state),
                    exitsTo(transitions, state), "");
        }
        out.append(TABLE_DELIMITER).append('\n');
    }

    private void linkTable(WorkflowScope scope, PhaseGroup phase, List<StateNode> states) {
        var rows = new ArrayList<String[]>();
        for (var state : states) {
            for (var link : StateTransitions.links(state.behavior())) {
                rows.add(new String[]{code(state.id()), code(StateTransitions.lower(link.rel())),
                        code(link.idPattern()), code(StateTransitions.lower(link.form())), freeParams(link),
                        guardCell(link), "no"});
            }
            for (var link : StateTransitions.implicitLinks(scope, state)) {
                rows.add(new String[]{code(state.id()), code(StateTransitions.lower(link.rel())), code(link.id()),
                        code(StateTransitions.lower(link.rel().defaultForm())), NONE, NONE, "yes"});
            }
        }
        if (rows.isEmpty()) {
            return;
        }
        out.append('\n');
        header(phase, "links", "2,1,2,1,3,2,1", "State", "rel", "Identifier", "form", "Free parameters", "Guard",
                "Implicit link");
        rows.forEach(this::row);
        out.append(TABLE_DELIMITER).append('\n');
    }

    private void outcomeTable(StateTransitions transitions, PhaseGroup phase, List<StateNode> states) {
        var edges = states.stream().flatMap(state -> transitions.outgoing(state.id()).stream()).toList();
        if (edges.isEmpty()) {
            return;
        }
        out.append('\n');
        header(phase, "outcomes", "2,2,2,2", "State", "Outcome", "Guard", "Next state");
        for (var edge : edges) {
            var link = edge.link();
            var outcome = code(edge.outcome()) + (link != null ? " via " + code(link.idPattern()) : "");
            var resultGuard = edge.transition().resultGuard();
            row(code(edge.source().id()), outcome,
                    resultGuard != null ? code(StateTransitions.resultGuard(resultGuard)) : NONE,
                    code(edge.target()));
        }
        out.append(TABLE_DELIMITER).append('\n');
    }

    private static String guardCell(LinkSpec link) {
        var guard = link.guard();
        return guard != null ? code(StateTransitions.guard(guard)) : NONE;
    }

    private void header(PhaseGroup phase, String title, String cols, String... columns) {
        out.append(phase.title(title)).append('\n');
        out.append("[cols=\"").append(cols).append("\"]\n");
        out.append(TABLE_DELIMITER).append('\n');
        out.append(Arrays.stream(columns).map(column -> "|" + column).collect(Collectors.joining(" "))).append('\n');
    }

    private void row(String... cells) {
        out.append('\n');
        for (var cell : cells) {
            out.append('|').append(escape(cell)).append('\n');
        }
    }

    private static String enteredFrom(WorkflowDefinition definition, StateTransitions transitions, StateNode state) {
        var sources = new LinkedHashSet<String>();
        if (state.id().equals(definition.startState())) {
            sources.add("start");
        }
        definition.entryBindings().forEach((entry, binding) -> {
            if (binding.stateId().equals(state.id())) {
                sources.add("entry " + code(entry));
            }
        });
        transitions.incoming(state.id()).forEach(edge -> sources.add(code(edge.source().id())));
        return joinedOrNone(sources);
    }

    private static String offered(WorkflowScope scope, StateNode state) {
        var parts = new ArrayList<String>();
        if (state.behavior() instanceof StateBehavior.ModelJob job) {
            parts.add(code(StateTransitions.taskLabel(job)));
        }
        var links = new ArrayList<String>();
        StateTransitions.links(state.behavior()).forEach(link -> links.add(code(link.idPattern())));
        StateTransitions.implicitLinks(scope, state).forEach(link -> links.add(code(link.id())));
        if (!links.isEmpty()) {
            parts.add("links " + String.join(LIST_SEPARATOR, links));
        }
        var outcomes = new LinkedHashSet<String>();
        StateTransitions.engineTransitions(state.behavior())
                .forEach(transition -> outcomes.add(code(transition.outcomeName())));
        if (!outcomes.isEmpty()) {
            parts.add("outcomes " + String.join(LIST_SEPARATOR, outcomes));
        }
        var outcome = state.terminalOutcome();
        if (outcome != null) {
            parts.add("reports %s (%s)".formatted(code(outcome.id()),
                    code(StateTransitions.lower(outcome.outcomeClass()))));
        }
        return parts.isEmpty() ? NONE : String.join("; ", parts);
    }

    private static String exitsTo(StateTransitions transitions, StateNode state) {
        var targets = new LinkedHashSet<String>();
        transitions.outgoing(state.id()).forEach(edge -> targets.add(code(edge.target())));
        return joinedOrNone(targets);
    }

    private static String freeParams(LinkSpec link) {
        if (link.freeParams().isEmpty()) {
            return NONE;
        }
        return link.freeParams().stream().map(param -> code(param(param))).collect(Collectors.joining(
                LIST_SEPARATOR));
    }

    private static String param(ParamSpec param) {
        return param.name() + ": " + type(param.type()) + (param.optional() ? "?" : "");
    }

    private static String type(ParamType type) {
        return switch (type) {
            case ParamType.Text(var minLength, var maxLength) -> "text" + range(minLength, maxLength);
            case ParamType.Secret(var minLength, var maxLength) -> "secret" + range(minLength, maxLength);
            case ParamType.Int(var min, var max) -> "int" + range(min, max);
            case ParamType.EnumOf(var values) -> "enum[" + String.join("|", values) + "]";
            case ParamType.SchemaRef(var schemaName) -> "schema[" + schemaName + "]";
            case ParamType.ListOf(var elementType) -> "list<" + type(elementType) + ">";
        };
    }

    private static String range(@Nullable Integer low, @Nullable Integer high) {
        if (low == null || high == null) {
            return "";
        }
        return "[" + low + ".." + high + "]";
    }

    private static String joinedOrNone(LinkedHashSet<String> values) {
        return values.isEmpty() ? NONE : String.join(LIST_SEPARATOR, values);
    }

    private static String code(String text) {
        return "`" + text + "`";
    }

    private static String escape(String cell) {
        return cell.replace("|", "\\|");
    }

    /**
     * The phase group the tables of a unit form: titled with the phase value of a phase sub-workflow, untitled by
     * phase for every other unit, whose <em>Phase value</em> cell shows {@code -}.
     *
     * @param cell        the <em>Phase value</em> cell of every state row
     * @param titlePrefix the title before the table name, {@code .Phase `<value>`: }; empty for a unit without a phase
     */
    private record PhaseGroup(String cell, String titlePrefix) {

        static PhaseGroup of(WorkflowDefinition definition) {
            return Phase.ofUnit(definition.id()).map(Phase::wireName)
                    .map(value -> new PhaseGroup(code(value), ".Phase " + code(value) + ": "))
                    .orElseGet(() -> new PhaseGroup(NONE, ""));
        }

        /** The title line of a table: the phase prefix and the table name, or the capitalised name alone. */
        String title(String name) {
            return titlePrefix.isEmpty() ? "." + capitalize(name) : titlePrefix + name;
        }

        private static String capitalize(String text) {
            return Character.toUpperCase(text.charAt(0)) + text.substring(1);
        }
    }
}
