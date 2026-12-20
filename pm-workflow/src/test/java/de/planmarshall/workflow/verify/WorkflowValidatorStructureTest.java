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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;
import de.planmarshall.workflow.verify.WorkflowStructure.CallTarget;
import de.planmarshall.workflow.verify.WorkflowStructure.Entry;
import de.planmarshall.workflow.verify.WorkflowStructure.ExitTarget;
import de.planmarshall.workflow.verify.WorkflowStructure.State;
import de.planmarshall.workflow.verify.WorkflowStructure.StateTarget;
import de.planmarshall.workflow.verify.WorkflowStructure.Structure;
import de.planmarshall.workflow.verify.WorkflowStructure.Transition;

/**
 * The structure of a validated unit for the validate answer (Workflow DSL § Designing a Process, item 3; inbox message
 * ui-improvements-orchestrator-003, ask 1): each state carries its first line, its outcome transitions with the target
 * of each outcome (a state id or an exit of the unit), its display outcomes and its call target; each entry carries
 * its bound state and the line of its binding.
 */
@DisplayName("Validator structure")
class WorkflowValidatorStructureTest {

    private static final String TEXT = """
            ---
            name: structure unit
            description: A unit written for the structure tests.
            type: subworkflow
            icon: workflow.default
            entry: main
            exit: done
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow structure.unit version 1 format 1
            scope subworkflow
            entry main -> flow.begin

            state flow.begin
                auto test.capped
                    retry -> flow.begin
                    exhausted -> flow.invoke

            state flow.invoke
                call phase-1-init entry start
                    deep -> flow.done
                    light -> flow.done
                    land -> flow.done
                    adopt -> flow.done
                    stepped_out -> flow.stepped

            state flow.done terminal done success

            state flow.stepped terminal stepped_out stepped_out
            """;

    private static WorkflowDefinition unit() {
        var result = WorkflowParser.parse("structure.unit.pmwf", TEXT, UnitOrigin.DEFAULT);
        return assertInstanceOf(ParseResult.Parsed.class, result, "the structure fixture parses").definition();
    }

    private static State state(Structure structure, String id) {
        return structure.states().stream().filter(state -> state.id().equals(id)).findFirst().orElseThrow();
    }

    private static Transition transition(State state, String outcome) {
        return state.transitions().stream().filter(transition -> transition.outcome().equals(outcome)).findFirst()
                .orElseThrow();
    }

    @Test
    @DisplayName("a unit with a loop, a call and an exit pins each state's line, transitions, outcomes and call")
    void structureOfLoopCallAndExit() {
        var unit = unit();
        var structure = WorkflowStructure.of(unit);
        var start = state(structure, "flow.begin");
        var call = state(structure, "flow.invoke");
        var done = state(structure, "flow.done");

        assertAll(
                () -> assertTrue(InvariantFixtures.validator().verify(unit).passed(),
                        "the structure fixture is a valid unit"),
                () -> assertEquals(List.of("flow.begin", "flow.invoke", "flow.done", "flow.stepped"),
                        structure.states().stream().map(State::id).toList(),
                        "the states keep their declaration order"),
                () -> assertEquals(InvariantFixtures.lineOf(TEXT, "state flow.begin"), start.line(),
                        "the state carries its first line"),
                () -> assertEquals(List.of("retry -> flow.begin", "exhausted -> flow.invoke"), start.outcomes(),
                        "the display outcomes of the loop are kept"),
                () -> assertEquals(2, start.transitions().size(), "the loop state has its two transitions"),
                () -> assertNull(start.call(), "a loop state has no call target"));
    }

    @Test
    @DisplayName("a transition into a state targets the state id and a transition into an exit targets the exit")
    void stateAndExitTargets() {
        var structure = WorkflowStructure.of(unit());
        var start = state(structure, "flow.begin");
        var call = state(structure, "flow.invoke");

        var loop = assertInstanceOf(StateTarget.class, transition(start, "retry").target(),
                "a transition to a non-terminal state targets the state id");
        var exhausted = assertInstanceOf(StateTarget.class, transition(start, "exhausted").target(),
                "a transition into the call state targets the state id");
        var deep = assertInstanceOf(ExitTarget.class, transition(call, "deep").target(),
                "a transition into an exit terminal targets the exit");
        var steppedOut = assertInstanceOf(ExitTarget.class, transition(call, "stepped_out").target(),
                "the implicit stepped_out exit is an exit target");

        assertAll(
                () -> assertEquals("flow.begin", loop.state(), "the loop target is the state id"),
                () -> assertEquals("flow.invoke", exhausted.state(), "the transition target is the state id"),
                () -> assertEquals("done", deep.name(), "the terminal's declared exit names the target"),
                () -> assertEquals("stepped_out", steppedOut.name(),
                        "a terminal of class stepped_out targets stepped_out"),
                () -> assertEquals("done", deep.display(), "an exit displays its name"));
    }

    @Test
    @DisplayName("a call state carries the called unit and entry and keeps its outcomes for display")
    void callTargetAndOutcomes() {
        var structure = WorkflowStructure.of(unit());
        var call = state(structure, "flow.invoke");
        var target = call.call();

        assertAll(
                () -> assertTrue(target != null, "a call state carries its call target"),
                () -> assertEquals(new CallTarget("phase-1-init", "start"), target,
                        "the call target names the unit and entry"),
                () -> assertEquals(List.of("deep -> done", "light -> done", "land -> done", "adopt -> done",
                                "stepped_out -> stepped_out"), call.outcomes(),
                        "the call state keeps its outcomes for display"));
    }

    @Test
    @DisplayName("each declared entry carries its bound state and the line of its binding")
    void entryBindingLine() {
        var structure = WorkflowStructure.of(unit());

        assertAll(
                () -> assertEquals(List.of(new Entry("main", "flow.begin",
                                InvariantFixtures.lineOf(TEXT, "entry main -> flow.begin"))), structure.entries(),
                        "the entry carries its bound state and binding line"),
                () -> assertTrue(structure.entries().getFirst().line() > 0,
                        "the entry line is a positive line"));
    }

    @Test
    @DisplayName("a terminal state has no transitions and the call target is nullable")
    void terminalState() {
        var structure = WorkflowStructure.of(unit());
        var done = state(structure, "flow.done");

        assertAll(
                () -> assertTrue(done.transitions().isEmpty(), "a terminal state has no transitions"),
                () -> assertTrue(done.outcomes().isEmpty(), "a terminal state has no outcomes"),
                () -> assertNull(done.call(), "a terminal state has no call target"),
                () -> assertInstanceOf(StateBehavior.TerminalState.class,
                        unit().states().get("flow.done").behavior(), "the fixture terminal is a terminal state"));
    }
}
