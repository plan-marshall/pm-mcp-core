/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.queue.QueueStore;
import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.UnitFrontmatter;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.ParseResult;
import de.planmarshall.workflow.dsl.WorkflowParser;

/**
 * The task protocol is proved against a fixture {@code worker-task} unit: the unit compiles with the protocol's states
 * and terminals, and the protocol's own transitions end at the terminal the fixture names (Model Work § The
 * {@code worker-task} Sub-Workflow).
 */
// The contract of this class is the fixture resource, its DSL state and exit names, the outcome classes and the
// queue-task id's wire form.
@SuppressWarnings("java:S5778")
// the fixture test calls one failing parse per case, by design
@DisplayName("Worker-task fixture unit")
class WorkerTaskUnitFixtureTest {

    @BeforeEach
    void reseedFixtures() {
        TaskFixtures.reseed();
    }

    private static final String RESOURCE = "task/worker-task-fixture.pmwf";

    private static WorkflowDefinition fixture() throws IOException {
        try (InputStream stream = WorkerTaskUnitFixtureTest.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            var source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            var parsed = WorkflowParser.parse(RESOURCE, source, UnitOrigin.DEFAULT);
            return assertInstanceOf(ParseResult.Parsed.class, parsed,
                    "the worker task fixture follows the grammar").definition();
        }
    }

    /** The outcome class of a terminal state of the unit; a state without a terminal outcome fails the test. */
    private static OutcomeClass outcomeClassOf(WorkflowDefinition unit, String stateId) {
        return Objects.requireNonNull(unit.states().get(stateId).terminalOutcome(), stateId).outcomeClass();
    }

    @Test
    @DisplayName("the fixture unit compiles with the protocol's states and terminals")
    void fixtureCompiles() throws Exception {
        var unit = fixture();

        assertAll(
                () -> assertEquals("worker-task", unit.id(), "the fixture unit is the worker task"),
                () -> assertEquals(List.of("task.queued"), unit.startingStates(), "the unit starts at task.queued"),
                () -> assertEquals(List.of("submitted", "asked", "infeasible", "lost"),
                        unit.frontmatter().exits().stream().map(UnitFrontmatter.InterfaceElement::name).toList(),
                        "the unit declares the four exit names"),
                () -> assertEquals(List.of("task.queued", "task.waiting", "task.offered", "task.executing",
                                "task.consulting", "task.awaiting_answer", "task.suspended", "task.submitted",
                                "task.asked", "task.infeasible", "task.lost"),
                        List.copyOf(unit.states().keySet()), "the unit declares every state"),
                () -> assertEquals(OutcomeClass.SUCCESS,
                        outcomeClassOf(unit, "task.submitted"), "submitted is a success"),
                () -> assertEquals(OutcomeClass.UNSETTLED,
                        outcomeClassOf(unit, "task.asked"), "asked stays unsettled"),
                () -> assertEquals(OutcomeClass.FAILURE,
                        outcomeClassOf(unit, "task.infeasible"), "infeasible is a failure"),
                () -> assertEquals(OutcomeClass.INDETERMINATE,
                        outcomeClassOf(unit, "task.lost"), "a lost task is indeterminate"),
                () -> assertInstanceOf(StateBehavior.TerminalState.class,
                        unit.states().get("task.lost").behavior(), "lost is a terminal state"));
    }

    @Test
    @DisplayName("the offer, the acknowledgement and the submission follow the fixture's transitions")
    void protocolFollowsFixture(@TempDir Path base) throws Exception {
        var unit = fixture();
        var locks = new TestLocks();
        var queue = QueueStore.ofProject(base, "project-a", locks);
        queue.create(TaskFixtures.queued("qt-0000000000000001", TaskFixtures.ROLE).build());
        var protocol = TaskProtocol.builder(queue, locks).build();

        var offered = TaskFixtures.task(protocol.wait(TaskFixtures.waitFor(TaskFixtures.GENERATION),
                TaskFixtures.AT));
        var acknowledged = assertInstanceOf(CallResult.Accepted.class,
                protocol.acknowledge(TaskFixtures.call(offered), TaskFixtures.AT.plusSeconds(1)),
                "the acknowledgement of the offer is accepted");
        var submitted = assertInstanceOf(CallResult.Accepted.class,
                protocol.submit(TaskFixtures.call(offered), TaskFixtures.AT.plusSeconds(2)),
                "the submission of the offer is accepted");

        assertAll(
                () -> assertEquals("task.offered",
                        targetOf(unit, "task.waiting", "offered"), "a wait step leads to offered"),
                () -> assertEquals("task.executing",
                        targetOf(unit, "task.offered", "acknowledged"), "an acknowledge leads to executing"),
                () -> assertEquals("task.submitted",
                        targetOf(unit, "task.executing", "submitted"), "a submit leads to submitted"),
                () -> assertEquals(QueueTaskRecord.Status.EXECUTING,
                        acknowledged.task().status(), "the acknowledged task is executing"),
                () -> assertEquals(QueueTaskRecord.Outcome.SUBMITTED,
                        submitted.task().outcome(), "the submitted outcome is recorded"));
    }

    private static String targetOf(WorkflowDefinition unit, String stateId, String outcome) {
        var behavior = unit.states().get(stateId).behavior();
        var transitions = switch (behavior) {
            case StateBehavior.JobStep job -> job.transitions();
            case StateBehavior.AutoStep auto -> auto.transitions();
            default -> List.<OutcomeTransition>of();
        };
        return transitions.stream().filter(transition -> transition.outcomeName().equals(outcome))
                .map(OutcomeTransition::targetStateId).findFirst().orElse(null);
    }
}
