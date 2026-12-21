/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.TerminalOutcome;
import de.planmarshall.workflow.ast.UnitFrontmatter.InterfaceElement;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The structure of a validated unit for the designer's validate answer (Workflow DSL § Designing a Process, item 3):
 * what the client draws and what the terminal client prints without parsing the DSL text itself.
 * <p>
 * Each state carries its first line in the source, its outcome transitions with their target (either a state id or
 * an exit of the unit), its display strings in the form {@code "<outcome> -> <target>"} kept for display, and for a
 * {@code call} state the called unit and entry. Each declared entry carries the state it binds and the line of the
 * binding. The wire names are stated in the developer guide of this package.
 * <p>
 * The structure is read from the tree a {@link WorkflowValidator} accepts: the exits are the frontmatter's declared
 * exits, and a transition into a terminal state whose outcome is such an exit (or the implicit control exit
 * {@code stepped_out} of a terminal of that class) targets the exit rather than the terminal state.
 *
 * @since 0.1
 */
@UtilityClass
public class WorkflowStructure {

    /**
     * Builds the structure of a unit.
     *
     * @param unit the validated unit
     * @return the structure of the unit
     * @throws NullPointerException if the unit is {@code null}
     */
    public static Structure of(WorkflowDefinition unit) {
        Objects.requireNonNull(unit, "unit");
        var exits = unit.frontmatter().exits().stream().map(InterfaceElement::name).toList();
        var states = new ArrayList<State>();
        for (var state : unit.states().values()) {
            states.add(state(unit, state, exits));
        }
        var entries = unit.entryBindings().entrySet().stream().map(entry -> new Entry(entry.getKey(),
                entry.getValue().stateId(), entry.getValue().location().line())).toList();
        return new Structure(states, entries);
    }

    private static State state(WorkflowDefinition unit, StateNode state, List<String> exits) {
        var transitions = new ArrayList<Transition>();
        var outcomes = new ArrayList<String>();
        for (var transition : UnitGraph.allTransitions(state.behavior())) {
            var target = target(unit, transition, exits);
            transitions.add(new Transition(transition.outcomeName(), target));
            outcomes.add(transition.outcomeName() + " -> " + target.display());
        }
        return new State(state.id(), state.location().line(), outcomes, transitions, call(state).orElse(null));
    }

    private static Optional<CallTarget> call(StateNode state) {
        if (state.behavior() instanceof StateBehavior.SubWorkflowCall call) {
            return Optional.of(new CallTarget(call.subWorkflowId(), call.entry()));
        }
        return Optional.empty();
    }

    private static Target target(WorkflowDefinition unit, OutcomeTransition transition, List<String> exits) {
        var targetState = unit.states().get(transition.targetStateId());
        if (targetState != null) {
            var terminal = targetState.terminalOutcome();
            if (terminal != null && isExit(terminal, exits)) {
                return new ExitTarget(terminal.id());
            }
        }
        return new StateTarget(transition.targetStateId());
    }

    private static boolean isExit(TerminalOutcome outcome, List<String> exits) {
        return exits.contains(outcome.id()) || outcome.outcomeClass() == OutcomeClass.STEPPED_OUT;
    }

    /**
     * The structure of a validated unit.
     *
     * @param states  the states in declaration order
     * @param entries the declared entry bindings in declaration order
     * @since 0.1
     */
    public record Structure(List<State> states, List<Entry> entries) {

        /** @throws NullPointerException if a list or an element is {@code null} */
        public Structure {
            states = List.copyOf(states);
            entries = List.copyOf(entries);
        }
    }

    /**
     * One state of the structure.
     *
     * @param id          the state id
     * @param line        the line of the state declaration
     * @param outcomes    the display strings of its outcome transitions
     * @param transitions the transitions of its outcomes
     * @param call        the called unit and entry of a call state; {@code null} for every other state
     * @since 0.1
     */
    @Builder
    public record State(String id, int line, List<String> outcomes, List<Transition> transitions,
    @Nullable CallTarget call) {

        /** @throws NullPointerException if a list or an element is {@code null} */
        public State {
            outcomes = List.copyOf(outcomes);
            transitions = List.copyOf(transitions);
        }
    }

    /**
     * One outcome transition of a state.
     *
     * @param outcome the outcome name
     * @param target  the state id or the exit of the unit
     * @since 0.1
     */
    public record Transition(String outcome, Target target) {

        /** @throws NullPointerException if a component is {@code null} */
        public Transition {
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(target, "target");
        }
    }

    /**
     * The target of a transition: a state of the unit or an exit of its interface.
     *
     * @since 0.1
     */
    public sealed interface Target permits StateTarget, ExitTarget {

        /** @return the text a display string shows for the target */
        String display();
    }

    /**
     * A transition into a state of the unit. Its wire form is the state id as a JSON string.
     *
     * @param state the target state id
     * @since 0.1
     */
    public record StateTarget(String state) implements Target {

        /** @throws NullPointerException if the state is {@code null} */
        public StateTarget {
            Objects.requireNonNull(state, "state");
        }

        @Override
        public String display() {
            return state;
        }
    }

    /**
     * A transition into an exit of the unit. Its wire form is the object {@code {"kind":"exit","name":...}}.
     *
     * @param name the exit name
     * @since 0.1
     */
    public record ExitTarget(String name) implements Target {

        /** @throws NullPointerException if the name is {@code null} */
        public ExitTarget {
            Objects.requireNonNull(name, "name");
        }

        @Override
        public String display() {
            return name;
        }
    }

    /**
     * The called unit and entry of a call state.
     *
     * @param unit  the called unit id
     * @param entry the callee entry the call names; {@code null} when the call omits it
     * @since 0.1
     */
    public record CallTarget(String unit, @Nullable String entry) {

        /** @throws NullPointerException if the unit is {@code null} */
        public CallTarget {
            Objects.requireNonNull(unit, "unit");
        }
    }

    /**
     * One declared entry binding.
     *
     * @param name  the entry name
     * @param state the state the entry is bound to
     * @param line  the line of the binding
     * @since 0.1
     */
    public record Entry(String name, String state, int line) {

        /** @throws NullPointerException if a name or state is {@code null} */
        public Entry {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(state, "state");
        }
    }
}
