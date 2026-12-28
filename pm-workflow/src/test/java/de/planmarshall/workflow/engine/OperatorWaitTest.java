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


import org.easymock.EasyMock;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.Primitive;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.ConfigCondition;
import de.planmarshall.workflow.ast.GuardResult;
import de.planmarshall.workflow.ast.InputType;
import de.planmarshall.workflow.verify.ConfigKeyRegistry;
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

    /**
     * An act on a guarded link (ADR {@code workflow-verify/056}); the key, its values and the clause are the form of
     * the configuration and of the workflow language.
     */
    @Nested
    @DisplayName("Guarded link")
    class GuardedLink {

        private static final String GUARDED = """
                state execute.wait
                    link next strict_way ()
                        guard in_worktree
                        depends_on_config [project.review.mode=strict]
                        do test.proceed
                            done -> completed
                            failed -> handed_back
                    link next worktree_way ()
                        guard in_worktree
                        do test.proceed
                            done -> completed
                            failed -> handed_back
                    link alt plain ()
                        do test.proceed
                            done -> completed
                            failed -> handed_back
                """;

        private static final GuardResult HELD = new GuardResult.Held();

        private WorkflowEngine engine(GuardEvaluator.@Nullable GuardFacts facts) {
            var keys = ConfigKeyRegistry.of(List.of(new ConfigKeyRegistry.ConfigKey("project.review.mode",
                    new InputType.Enumeration(List.of("strict", "lenient")), true)));
            var ports = WorkflowEngine.Ports.builder().jobs(fixtures.jobStarter).tasks(fixtures.taskCreator)
                    .questions(fixtures.questionReader).clock(fixtures.clock).ids(fixtures.ids).guardFacts(facts)
                    .build();
            return new WorkflowEngine(EngineFixtures.plan("execute.wait", GUARDED), WorkflowCatalog.empty(),
                    fixtures.validator(keys), fixtures.registry(), (_, _) -> new EngineFixtures.NoParams(), ports);
        }

        private EngineStep act(WorkflowEngine engine, String link) {
            var waiting = assertInstanceOf(EngineStep.Resting.class,
                    engine.start(JournalScopeType.PLAN, WAITING_PLAN), "the plan rests in its operator wait");
            return engine.advance(waiting.status(), new EngineEvent.OperatorAct("execute.wait", link));
        }

        private static GuardEvaluator.GuardFacts facts(GuardResult worktree, GuardResult mode) {
            GuardEvaluator.GuardFacts facts = EasyMock.createMock(GuardEvaluator.GuardFacts.class);
            EasyMock.expect(facts.inWorktree()).andReturn(worktree).anyTimes();
            EasyMock.expect(facts.configured(new ConfigCondition("project.review.mode", "strict"))).andReturn(mode)
                    .anyTimes();
            EasyMock.replay(facts);
            return facts;
        }

        @Test
        @DisplayName("Should refuse the act where the configuration has another value, and take it where it matches")
        void clauseDecidesTheAct() {
            var lenient = engine(facts(HELD, new GuardResult.NotHeld()));

            var refusal = assertThrows(IllegalArgumentException.class, () -> act(lenient, "strict_way"),
                    "a link the configuration switches off is refused");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("'strict_way'"), "the refusal names the link"),
                    () -> assertInstanceOf(EngineStep.Ended.class, act(lenient, "plain"),
                            "a link without a guard is taken as before"),
                    () -> assertInstanceOf(EngineStep.Ended.class, act(engine(facts(HELD, HELD)), "strict_way"),
                            "the link is taken where the value matches"));
        }

        @Test
        @DisplayName("Should raise guard_indeterminate for a configuration that cannot be read and stay in the wait")
        void unreadableConfigurationRaises() {
            var unreadable = engine(facts(HELD, new GuardResult.CouldNotEvaluate("the configuration is unreadable")));

            var raised = assertInstanceOf(EngineStep.ConditionRaised.class, act(unreadable, "strict_way"),
                    "an unreadable configuration decides nothing");

            assertAll(
                    () -> assertEquals(EngineStep.GUARD_INDETERMINATE, raised.kind(), "the guard is undecided"),
                    () -> assertTrue(raised.facts().contains("project.review.mode=strict"),
                            "the condition names the key and its value"),
                    () -> assertEquals("execute.wait", raised.status().state(), "the plan stays in its wait"));
        }

        @Test
        @DisplayName("Should refuse the act where the expression of the guard does not hold")
        void expressionDecidesTheAct() {
            var elsewhere = engine(facts(new GuardResult.NotHeld(), HELD));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> act(elsewhere, "strict_way"),
                            "a guard whose expression fails is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> act(elsewhere, "worktree_way"),
                            "a guard without the clause is refused too"));
        }

        @Test
        @DisplayName("Should never take a link with the clause without the port, and leave another guard to the caller")
        void withoutThePort() {
            var unwired = engine(null);

            assertAll(
                    () -> assertThrows(InternalFaultException.class, () -> act(unwired, "strict_way"),
                            "nothing can say what the configuration holds"),
                    () -> assertInstanceOf(EngineStep.Ended.class, act(unwired, "worktree_way"),
                            "a guard without the clause is the caller's"));
        }
    }

    private static Record bindParameters(Primitive<?, ?> primitive, Map<String, String> parameters) {
        return "test.note".equals(primitive.id())
                ? new EngineFixtures.NoteParams(parameters.getOrDefault("note", ""))
                : new EngineFixtures.NoParams();
    }
}
