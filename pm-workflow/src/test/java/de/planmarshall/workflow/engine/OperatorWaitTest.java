/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * The operator wait of the engine (Workflow DSL, Waiting for the Operator; PM-WF-20): a resting link state awaits the
 * operator's act, opens no task, binds no job, holds no worker and no model slot, and nothing decides it by time. One
 * plan waiting does not hold another one back.
 */
@EnableGeneratorController
@DisplayName("Operator wait")
class OperatorWaitTest {

    // static: only handed to the engine as the plan scope and never compared with another id
    private static final String WAITING_PLAN =
            "scope-" + CoreGenerators.lowerCaseWords(3, 12).next();

    // static: only written into the operator act and compared with the same value the double sees
    private static final String NOTE = Generators.letterStrings(1, 40).next();

    private static final String STATES = """
            state execute.wait
                link next proceed ()
                    do test.proceed
                        done -> execute.build
                        failed -> handed_back
                link submit choose [submit] (note: text[1..80])
                    do test.note
                        done -> execute.build
                        failed -> handed_back

            state execute.build
                job test.build
                    succeeded -> completed
                    failed -> handed_back
                    cancelled -> handed_back
            """;

    private final EngineFixtures fixtures = new EngineFixtures();

    @Test
    @DisplayName("Should rest in the operator wait without a task, a job, a worker or a slot, and take no time")
    void restsWithoutWork() {
        var engine = fixtures.engine(EngineFixtures.plan("execute.wait", STATES));

        var started = assertInstanceOf(EngineStep.Resting.class,
                engine.start(JournalScopeType.PLAN, WAITING_PLAN),
                "the operator wait is entered as a rest");
        var status = started.status();
        var wait = engine.restingWait(status).orElseThrow();
        assertAll(
                () -> assertEquals("execute.wait", wait.stateId(), "the plan rests in its waiting state"),
                () -> assertEquals(AwaitedEvent.OPERATOR_ACT, wait.awaitedEvent(), "the wait awaits an operator act"),
                () -> assertTrue(status.activeJobBinding().isEmpty(), "the waiting status binds no job"),
                () -> assertTrue(status.activeJobs().isEmpty(), "the waiting status runs no job"),
                () -> assertTrue(status.activeTasks().isEmpty(), "the waiting status opens no task"),
                () -> assertTrue(fixtures.taskRequests.getValues().isEmpty(), "the operator wait offers no task"),
                () -> assertEquals(JournalScopeType.PLAN, status.scopeType(), "the status is scoped to the plan"));

        var time = new EngineEvent.TimeElapsed(EngineFixtures.T0.plus(Duration.ofDays(30)));
        assertThrows(IllegalArgumentException.class, () -> engine.advance(status, time),
                "time does not end an operator wait");
        assertEquals(started, engine.advance(status), "the wait is unchanged");

        var unknownLink = new EngineEvent.OperatorAct("execute.wait", "unknown");
        assertThrows(IllegalArgumentException.class, () -> engine.advance(status, unknownLink),
                "only a link the state offers is accepted");
        var otherState = new EngineEvent.OperatorAct("execute.build", "proceed");
        assertThrows(IllegalArgumentException.class, () -> engine.advance(status, otherState),
                "only the waiting state accepts its operator's act");
        var missingParameters = new EngineEvent.OperatorAct("execute.wait", "choose");
        assertThrows(IllegalArgumentException.class, () -> engine.advance(status, missingParameters),
                "a link with free parameters needs its submission");
        var surplusParameters = new EngineEvent.OperatorAct("execute.wait", "proceed", Map.of("note", NOTE));
        assertThrows(IllegalArgumentException.class, () -> engine.advance(status, surplusParameters),
                "a link without free parameters accepts none");

        var acted = assertInstanceOf(EngineStep.Resting.class,
                engine.advance(status, new EngineEvent.OperatorAct("execute.wait", "proceed")),
                "the operator's link moves the plan on");
        assertAll(
                () -> assertEquals("execute.build", acted.stateId(), "the link enters the build state"),
                () -> assertEquals(AwaitedEvent.JOB_SETTLED, acted.awaitedEvent(), "the build state awaits the job"),
                () -> assertEquals(1, fixtures.jobRequests.getValues().size(),
                        "the link's transition started the job"));
    }

    @Test
    @DisplayName("Should let another plan run on while one plan waits")
    void otherPlansRunOn() {
        var engine = fixtures.engine(EngineFixtures.plan("execute.wait", STATES));
        var waiting = assertInstanceOf(EngineStep.Resting.class,
                engine.start(JournalScopeType.PLAN, WAITING_PLAN),
                "the waiting plan starts into a rest").status();
        var running = fixtures.planStatus(EngineFixtures.EXECUTE, "execute.build").toBuilder()
                .activeJob(new WorkflowStatus.ActiveJob("execute.build", "b-0000000000000001"))
                .activeJobs(Map.of("test.build",
                        new WorkflowStatus.JobEntry("b-0000000000000001", "build", "running", EngineFixtures.T0)))
                .build();

        var settled = engine.advance(running, new EngineEvent.JobSettled("b-0000000000000001", "succeeded"));

        assertAll(
                () -> assertEquals("merged", assertInstanceOf(EngineStep.Ended.class, settled,
                        "the settled job ends the plan").outcomeId(), "the other plan ends merged"),
                () -> assertEquals(AwaitedEvent.OPERATOR_ACT,
                        engine.restingWait(waiting).orElseThrow().awaitedEvent(),
                        "the waiting plan still awaits its operator"),
                () -> assertTrue(waiting.activeTasks().isEmpty(), "the waiting plan still holds nothing"));
    }

    @Test
    @DisplayName("Should pass the operator's link parameters to the binder of the link's primitive")
    void operatorParametersReachTheBinder() {
        var unit = EngineFixtures.plan("execute.wait", STATES);
        var seen = new ArrayList<Map<String, String>>();
        var binder = new WorkflowEngine.ParameterBinder() {
            @Override
            public Record bind(Primitive<?, ?> primitive,
                    WorkflowStatus status) {
                return bindParameters(primitive, Map.of());
            }

            @Override
            public Record bind(Primitive<?, ?> primitive,
                    WorkflowStatus status, Map<String, String> parameters) {
                seen.add(parameters);
                return bindParameters(primitive, parameters);
            }
        };
        var engine = new WorkflowEngine(unit, WorkflowCatalog.empty(),
                fixtures.validator(), fixtures.registry(), binder, fixtures.ports());
        var status = assertInstanceOf(EngineStep.Resting.class,
                engine.start(JournalScopeType.PLAN, WAITING_PLAN),
                "the start of the waiting plan rests").status();

        engine.advance(status, new EngineEvent.OperatorAct("execute.wait", "choose", Map.of("note", NOTE)));

        assertEquals(List.of(Map.of("note", NOTE)), seen, "the binder sees the link's parameters");
        assertEquals(List.of(NOTE), fixtures.note.notes, "the note primitive receives the parameter");
    }

    private static Record bindParameters(Primitive<?, ?> primitive, Map<String, String> parameters) {
        return "test.note".equals(primitive.id())
                ? new EngineFixtures.NoteParams(parameters.getOrDefault("note", ""))
                : new EngineFixtures.NoParams();
    }
}
