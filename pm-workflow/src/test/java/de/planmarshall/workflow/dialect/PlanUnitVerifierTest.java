/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.dialect;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.StateNode;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.unit.VerificationContext;
import de.planmarshall.workflow.verify.InvariantFixtures;
import de.planmarshall.workflow.verify.QuestionClassRegistry;
import de.planmarshall.workflow.verify.SchemaRegistry;
import de.planmarshall.workflow.verify.TestPrimitives;

// The findings are the contract: each names a rule of the shared core, a default unit of the test resources and a
// place in it.
@DisplayName("The generic rules of the shared core over the default units")
class PlanUnitVerifierTest {

    private static final String DEFAULTS = "unit-fixtures/defaults/";

    // The rule id, the state ids of the plan vocabulary and the fixture are contracts of the workflow language.
    private static final String ABORT_TERMINALS = """
            ---
            name: Demo
            description: A unit that declares the abort terminals without a route to them.
            type: workflow
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow demo version 1 format 1
            scope plan
            start demo.begin
            state demo.begin
                auto test.proceed
                    done -> demo.done
            state demo.done terminal done success
            state demo.finished terminal done success
            state plan.aborted terminal aborted failure
            state epic.aborted terminal aborted failure
            state demo.stray
                auto test.proceed
                    done -> demo.done
            """;

    // The outcome 'deep' of test.gate is not routed, so only the settled map can clear the finding.
    private static final String SETTLED_ACTION = """
            ---
            name: settled-action
            description: A unit whose auto state does not route the deep outcome of test.gate.
            type: system
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow settled-action version 1 format 1
            scope entity
            start demo.entry

            state demo.entry
                auto test.gate
                    pass -> demo.done

            state demo.done terminal done success
            """;

    // The link act test.gate does not route the deep outcome; a wait state's outcome is never settled.
    private static final String SETTLED_WAIT = """
            ---
            name: settled-wait
            description: A unit whose link act does not route the deep outcome of test.gate.
            type: system
            icon: workflow.default
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow settled-wait version 1 format 1
            scope entity
            start verify.entry

            state verify.entry
                link next proceed ()
                    do test.gate
                        pass -> verify.done

            state verify.done terminal done success
            """;

    @Test
    @DisplayName("hands the settled outcomes of actions to the core and leaves out a state that waits")
    void settledOutcomesReachTheCoreExceptLinks() {
        var context = PlanDialectTest.context();
        var settledAction = PlanUnitVerifier.verify(Map.of("settled-action.pmwf", SETTLED_ACTION), context,
                Map.of("settled-action", Map.of("demo.entry", Set.of("deep"))));
        var unsettledAction = PlanUnitVerifier.verify(Map.of("settled-action.pmwf", SETTLED_ACTION), context);
        var settledWait = PlanUnitVerifier.verify(Map.of("settled-wait.pmwf", SETTLED_WAIT), context,
                Map.of("settled-wait", Map.of("verify.entry", Set.of("deep"))));

        assertAll(
                () -> assertEquals(List.of(), settledAction, "the settled action outcome counts as routed"),
                () -> assertTrue(unsettledAction.stream().anyMatch(finding -> "verify.outcomes".equals(finding.rule())
                                && finding.message().contains("outcome 'deep'")),
                        "without the settled map the action's outcome is missing"),
                () -> assertTrue(settledWait.stream().anyMatch(finding -> "verify.outcomes".equals(finding.rule())
                                && finding.message().contains("outcome 'deep'")),
                        "the settled map does not lift the outcome of a link act"));
    }

    @Test
    @DisplayName("does not hand the settled outcomes of a job llm state to the core")
    void settledOutcomesOfAJobLlmStateAreNotLifted() {
        var source = UnitFiles.read("unit-fixtures/defaults/remediation-merge-conflict.pmwf");
        var findings = PlanUnitVerifier.verify(
                Map.of("remediation-merge-conflict.pmwf", source), PlanDialectTest.context(),
                Map.of("remediation.merge-conflict", Map.of("remediation-merge.choose",
                        Set.of("loop_back", "request_waiver"))));

        assertEquals(2, findings.stream().filter(finding -> "verify.outcomes".equals(finding.rule())).count(),
                "the job llm missing outcomes are still reported");
    }

    @Test
    @DisplayName("takes the abort terminals for states the engine enters and refuses another unreached state")
    void abortTerminalsAreEnteredByTheEngine() {
        var messages = PlanUnitVerifier.verify(Map.of("demo.pmwf", ABORT_TERMINALS), PlanDialectTest.context())
                .stream().filter(finding -> "verify.graph".equals(finding.rule()))
                .map(PlanUnitVerifier.CoreFinding::message).toList();

        assertAll(
                () -> assertEquals(2, messages.size(), "the stray state and the terminal are unreached"),
                () -> assertTrue(messages.stream().anyMatch(message -> message.contains("'demo.stray'")),
                        "the finding names the stray state"),
                () -> assertTrue(messages.stream().anyMatch(message -> message.contains("'demo.finished'")),
                        "the finding names the unreachable terminal"));
    }

    @Test
    @DisplayName("find, in the default units the product admits, two unrouted outcomes")
    void findingsOverTheDefaultUnits() {
        var sources = new LinkedHashMap<String, String>();
        UnitFiles.readable().stream().filter(resource -> resource.startsWith(DEFAULTS))
                .forEach(resource -> sources.put(resource.substring(DEFAULTS.length()), UnitFiles.read(resource)));
        assertFalse(sources.isEmpty(), "the directory holds the default units");

        var findings = PlanUnitVerifier.verify(sources, PlanDialectTest.context()).stream()
                .map(finding -> "%s %s %d:%d".formatted(finding.rule(), finding.resource(), finding.line(),
                        finding.column()))
                .toList();

        assertEquals(List.of("verify.outcomes remediation-merge-conflict.pmwf 43:5",
                        "verify.outcomes remediation-merge-conflict.pmwf 43:5"), findings,
                "the findings of the generic rules");
    }

    @Test
    @DisplayName("accepts both text and text? for one action in every-construct.pmwf")
    void everyConstructBindsBothParameterForms() {
        var context = new VerificationContext(TestPrimitives.registry(), TestPrimitives.entityKinds(),
                QuestionClassRegistry.defaults(), SchemaRegistry.defaults(), List.of(InvariantFixtures.entityUnit()));
        var resource = "verify/passing/every-construct.pmwf";
        var text = UnitFiles.read(resource);
        var definition = assertInstanceOf(ParseResult.Parsed.class,
                PlanUnitReader.read(resource, text, UnitOrigin.PROJECT), "the fixture is read by the parser").definition();
        var catalog = new LinkedHashMap<String, WorkflowDefinition>();
        TestPrimitives.catalog().definitions().forEach(unit -> catalog.put(unit.id(), unit));
        var sources = new LinkedHashMap<String, String>();
        sources.put(resource, text);
        addReachableSubUnits(definition, catalog, sources);

        var findings = PlanUnitVerifier.verify(sources, context);

        assertEquals(List.of(), findings, "every-construct.pmwf has no finding");
    }

    private static void addReachableSubUnits(WorkflowDefinition root, Map<String, WorkflowDefinition> catalog,
            Map<String, String> sources) {
        var pending = new ArrayDeque<String>();
        enqueueCalls(root, pending);
        while (!pending.isEmpty()) {
            var id = pending.poll();
            if (sources.containsKey(id)) {
                continue;
            }
            var unit = catalog.get(id);
            if (unit == null) {
                continue;
            }
            sources.put(id, WorkflowPrinter.print(unit));
            enqueueCalls(unit, pending);
        }
    }

    private static void enqueueCalls(WorkflowDefinition unit, ArrayDeque<String> pending) {
        unit.states().values().stream()
                .map(StateNode::behavior)
                .filter(StateBehavior.SubWorkflowCall.class::isInstance)
                .map(call -> ((StateBehavior.SubWorkflowCall) call).subWorkflowId())
                .forEach(pending::add);
    }

    @Test
    @DisplayName("report a text the core does not read as the finding of its parser")
    void unreadTextIsAFinding() {
        var resource = UnitFiles.MALFORMED + "/missing-scope.pmwf";
        var sources = new LinkedHashMap<String, String>();
        sources.put(resource, UnitFiles.read(resource));

        var findings = PlanUnitVerifier.verify(sources, PlanDialectTest.context());

        assertEquals(List.of("dsl.missing-scope"), findings.stream().map(PlanUnitVerifier.CoreFinding::rule).toList(),
                "the parser's finding is reported");
    }
}
