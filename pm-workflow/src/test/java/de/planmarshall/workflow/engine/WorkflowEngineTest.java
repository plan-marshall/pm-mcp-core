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

import static de.planmarshall.workflow.engine.EngineFixtures.EXECUTE;
import static de.planmarshall.workflow.engine.EngineFixtures.PLAN_ID;
import static de.planmarshall.workflow.engine.EngineFixtures.SUB_COMMIT;
import static de.planmarshall.workflow.engine.EngineFixtures.T0;
import static de.planmarshall.workflow.engine.EngineFixtures.callingPlan;
import static de.planmarshall.workflow.engine.EngineFixtures.frame;
import static de.planmarshall.workflow.engine.EngineFixtures.parse;
import static de.planmarshall.workflow.engine.EngineFixtures.plan;
import static de.planmarshall.workflow.engine.EngineFixtures.planStatus;
import static org.easymock.EasyMock.anyLong;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.eq;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.InternalFaultException.Reason;
import de.planmarshall.core.service.ProgressAwakeClock;
import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.spi.CommandSettlement;
import de.planmarshall.core.spi.OutcomeClass;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.RetryCounters;
import de.planmarshall.core.store.RetryCounters.RetryRule;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.engine.EngineFixtures.CapOutcome;
import de.planmarshall.workflow.engine.EngineFixtures.StepOutcome;
import de.planmarshall.workflow.verify.VerificationRule;
import de.planmarshall.workflow.verify.WorkflowCatalog;

/**
 * The interpreter (PM-IMPL-5, PM-WF-1, PM-WF-16, PM-ARCH-4): fixture units run to every kind of end, auto states chain
 * in one advance, an unverified unit is refused, the engine keeps the retry counts of a frame while its states are
 * entered and left and drops them when the frame is popped, and every outcome of a verified unit takes exactly the one
 * transition the unit declares for it.
 */
@EnableGeneratorController
@DisplayName("WorkflowEngine")
class WorkflowEngineTest {

    private static final String CHAIN = """
            state execute.first
                auto test.step
                    done -> execute.second
                    failed -> handed_back

            state execute.second
                auto test.mark
                    done -> completed
                    failed -> handed_back
            """;

    private static final String CHAIN_TO_JOB = """
            state execute.first
                auto test.step
                    done -> execute.second
                    failed -> execute.build

            state execute.second
                auto test.mark
                    done -> execute.build
                    failed -> execute.build

            state execute.build
                job test.build
                    succeeded -> completed
                    failed -> handed_back
                    cancelled -> handed_back
            """;

    /** A call whose step-out enters the plan's fallback state, the one target Rule 6 admits in a plan unit. */
    private static final String CALL_COMMIT = """
            state execute.commit
                call sub.commit
                    done -> completed
                    stepped_out -> plan.return
            """;

    /** A unit that crosses from the init phase into the execute phase at one job settlement. */
    private static final String PHASE_CROSSING = """
            state init.ready
                job test.build
                    succeeded -> execute.next
                    failed -> handed_back
                    cancelled -> handed_back

            state execute.next
                job test.build
                    succeeded -> completed
                    failed -> handed_back
                    cancelled -> handed_back
            """;

    /** A plan unit whose start is the call state of the phase {@code sanity-check}. */
    private static final String PHASES_SANITY_CHECK = """
            state phases.sanity-check
                call phase-sanity-check entry start
                    passed -> completed
                    hand_back -> handed_back
                    stepped_out -> plan.return
            """;

    /** The sanity-check phase unit, written for these tests. */
    private static final String PHASE_SANITY_CHECK = """
            ---
            name: phase-sanity-check
            description: A unit written for the tests of pm-workflow.
            type: subworkflow
            icon: phase.plan
            entry: start
            exit: passed
            exit: hand_back
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            workflow phase-sanity-check version 1 format 1
            scope subworkflow
            entry start -> sanity.run

            state sanity.run
                job test.build
                    succeeded -> sanity.passed
                    failed -> sanity.hand-back
                    cancelled -> sanity.hand-back

            state sanity.passed terminal passed success

            state sanity.hand-back terminal hand_back failure
            """;

    private final EngineFixtures fixtures = new EngineFixtures();

    // static: the same project id is stubbed into the mock expectation and returned by the port
    private static final String PROJECT = "project-" + Generators.letterStrings(3, 12).next();

    @Test
    @DisplayName("the engine records the awake stamp of every start progress under the project")
    void recordsTheProgressAwakeStamp() {
        ProgressAwakeClock stamps = createMock(ProgressAwakeClock.class);
        stamps.progressed(eq(PROJECT), eq(JournalScopeType.PLAN), eq(PLAN_ID), anyLong());
        expectLastCall().once();
        replay(stamps);

        var engine = fixtures.engine(plan("execute.first", CHAIN), fixtures.ports(stamps, () -> PROJECT));
        engine.start(JournalScopeType.PLAN, PLAN_ID);

        verify(stamps);
    }

    @Test
    @DisplayName("an engine without a progress port uses the NONE seam and still runs")
    void keepsNoStampWithoutAProgressPort() {
        var engine = fixtures.engine(plan("execute.first", CHAIN));

        var ended = engine.start(JournalScopeType.PLAN, PLAN_ID);

        assertAll(
                () -> assertNotNull(ended, "the engine must run without a progress port"),
                () -> assertFalse(
                        ProgressAwakeClock.NONE.lastAwake(PROJECT, JournalScopeType.PLAN, PLAN_ID).isPresent(),
                        "the NONE seam must keep no stamp"));
    }

    @Test
    @DisplayName("a null project from the port is refused at the stamp")
    void refusesANullProject() {
        ProgressAwakeClock stamps = createMock(ProgressAwakeClock.class);
        replay(stamps);
        var engine = fixtures.engine(plan("execute.first", CHAIN), fixtures.ports(stamps, () -> null));

        assertThrows(NullPointerException.class, () -> engine.start(JournalScopeType.PLAN, PLAN_ID),
                "a null project must be refused");
    }

    @Test
    @DisplayName("an empty project from the port is refused at the stamp")
    void refusesAnEmptyProject() {
        ProgressAwakeClock stamps = createMock(ProgressAwakeClock.class);
        replay(stamps);
        var engine = fixtures.engine(plan("execute.first", CHAIN), fixtures.ports(stamps, () -> ""));

        var thrown = assertThrows(IllegalArgumentException.class,
                () -> engine.start(JournalScopeType.PLAN, PLAN_ID), "an empty project must be refused");

        assertTrue(thrown.getMessage().contains("names no project"), "the refusal must name the project");
    }

    @Nested
    @DisplayName("Ends")
    class Ends {

        @Test
        @DisplayName("Should end a top-level unit in its success terminal after chaining both auto states")
        void shouldEndInSuccessTerminal() {
            var engine = fixtures.engine(plan("execute.first", CHAIN));

            var ended = assertInstanceOf(EngineStep.Ended.class, engine.start(JournalScopeType.PLAN, PLAN_ID),
                    "the chain ends in the success terminal");

            assertAll(
                    () -> assertEquals("merged", ended.outcomeId(), "the chain ends in the merged outcome"),
                    () -> assertEquals(OutcomeClass.SUCCESS, ended.outcomeClass(), "the end class is success"),
                    () -> assertEquals("completed", ended.status().state(), "the end state is completed"),
                    () -> assertEquals("completed", ended.status().phase(), "the end phase is completed"),
                    () -> assertEquals(List.of(Optional.of(PLAN_ID)), fixtures.step.scopes(),
                            "the plan scope is the only recorded one"),
                    () -> assertEquals(1, fixtures.mark.calls(), "the mark primitive ran once"));
        }

        @Test
        @DisplayName("Should end in the failure terminal the failed outcome routes to, without running the next state")
        void shouldEndInFailureTerminal() {
            fixtures.step.then(StepOutcome.FAILED);
            var engine = fixtures.engine(plan("execute.first", CHAIN));

            var ended = assertInstanceOf(EngineStep.Ended.class, engine.start(JournalScopeType.PLAN, PLAN_ID),
                    "the failure ends in the handed_back terminal");

            assertAll(
                    () -> assertEquals("handed_back", ended.outcomeId(), "the failure reports handed_back"),
                    () -> assertEquals(OutcomeClass.FAILURE, ended.outcomeClass(), "the end class is failure"),
                    () -> assertEquals(0, fixtures.mark.calls(), "the next auto state never ran"));
        }

        @Test
        @DisplayName("Should end an epic in the abort terminal its one declared transition enters")
        void shouldEndInAbortTerminal() {
            var engine = fixtures.engine(parse("epic.pmwf", """
                    ---
                    name: epic
                    description: A unit written for the tests of pm-workflow.
                    type: workflow
                    icon: workflow.default
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow epic version 1 format 1
                    scope epic
                    start epic.next-work

                    state epic.next-work
                        auto test.next-work
                            cancel_landed -> epic.aborted

                    state epic.aborted terminal aborted failure
                    """));

            var ended = assertInstanceOf(EngineStep.Ended.class,
                    engine.start(JournalScopeType.EPIC,
                            "scope-" + CoreGenerators.lowerCaseWords(3, 12).next()),
                    "the epic ends in its abort terminal");

            assertAll(
                    () -> assertEquals("aborted", ended.outcomeId(), "the epic ends in the aborted outcome"),
                    () -> assertEquals(OutcomeClass.FAILURE, ended.outcomeClass(), "the abort class is failure"),
                    () -> assertEquals("aborted", ended.status().phase(), "the abort phase is aborted"),
                    () -> assertEquals(1, fixtures.nextWork.calls(), "the next-work primitive ran once"));
        }

        @ParameterizedTest(name = "terminal {0} ({1})")
        @MethodSource("de.planmarshall.workflow.engine.WorkflowEngineTest#deliveryTerminals")
        @DisplayName("Should end a plan in each delivery terminal (contract ids completed, handed_back, returned) with "
                + "phase completed")
        void shouldEndDeliveryTerminalWithPhaseCompleted(String outcomeId, OutcomeClass outcomeClass) {
            var engine = fixtures.engine(endingPlan("plan.end", outcomeId, outcomeClass, ""));

            var ended = assertInstanceOf(EngineStep.Ended.class, engine.start(JournalScopeType.PLAN, PLAN_ID),
                    "the delivery terminal ends the plan");

            assertAll(
                    () -> assertEquals(outcomeId, ended.outcomeId(), "the end reports the terminal's outcome"),
                    () -> assertEquals(outcomeClass, ended.outcomeClass(), "the end reports the outcome class"),
                    () -> assertEquals("completed", ended.status().phase(), "a delivery terminal takes completed"),
                    () -> assertTrue(ended.status().callStack().isEmpty(), "no call stack is left at the end"));
        }

        @Test
        @DisplayName("Should end a plan the engine set at plan.aborted (contract outcome id aborted) with phase aborted")
        void shouldEndPlanAbortWithPhaseAborted() {
            var engine = fixtures.engine(endingPlan("completed", "completed", OutcomeClass.SUCCESS,
                    "\nstate plan.aborted terminal aborted failure\n"));

            var ended = assertInstanceOf(EngineStep.Ended.class,
                    engine.advance(planStatus(EXECUTE, "plan.aborted")), "the abort terminal ends the plan");

            assertAll(
                    () -> assertEquals("aborted", ended.outcomeId(), "the abort reports the outcome aborted"),
                    () -> assertEquals(OutcomeClass.FAILURE, ended.outcomeClass(), "the abort reports failure"),
                    () -> assertEquals("aborted", ended.status().phase(), "only the outcome aborted takes aborted"));
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @MethodSource("de.planmarshall.workflow.engine.WorkflowEngineTest#subWorkflowExits")
        @DisplayName("Should return each exit of a sub-workflow to its caller, which routes it")
        void shouldReturnSubWorkflowExitToCaller(StepOutcome outcome, String terminal) {
            fixtures.mark.then(outcome);
            var engine = fixtures.engine(callingPlan("execute.commit", CALL_COMMIT), parse("sub.pmwf", SUB_COMMIT));

            var ended = assertInstanceOf(EngineStep.Ended.class, engine.start(JournalScopeType.PLAN, PLAN_ID),
                    "the sub-workflow exit reaches the caller");

            assertAll(
                    () -> assertEquals(terminal, ended.status().state(), "the exit lands in the routed terminal"),
                    () -> assertTrue(ended.status().callStack().isEmpty(), "the caller's call stack is empty"));
        }
    }

    /** The delivery terminals of a plan with the outcome class each reports; contract ids of the Workflow DSL. */
    static Stream<Arguments> deliveryTerminals() {
        return Stream.of(Arguments.of("completed", OutcomeClass.SUCCESS),
                Arguments.of("handed_back", OutcomeClass.FAILURE), Arguments.of("returned", OutcomeClass.FAILURE));
    }

    /**
     * @param terminal     the id of the one terminal state
     * @param outcomeId    the outcome the terminal reports
     * @param outcomeClass the class of that outcome
     * @param more         further states, which no transition enters
     * @return a plan unit whose start state enters the terminal on every outcome of {@code test.step}
     */
    private static WorkflowDefinition endingPlan(String terminal, String outcomeId, OutcomeClass outcomeClass,
            String more) {
        return parse("plan.pmwf", """
                ---
                name: plan
                description: A unit written for the tests of pm-workflow.
                type: workflow
                icon: workflow.default
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow plan version 1 format 1
                scope plan
                start execute.first

                state execute.first
                    auto test.step
                        done -> %1$s
                        failed -> %1$s

                state %1$s terminal %2$s %3$s
                %4$s""".formatted(terminal, outcomeId, outcomeClass.name().toLowerCase(Locale.ROOT), more));
    }

    static Stream<Arguments> subWorkflowExits() {
        return Stream.of(Arguments.of(StepOutcome.DONE, "completed"), Arguments.of(StepOutcome.FAILED, "handed_back"));
    }

    @Nested
    @DisplayName("Advance")
    class Advance {

        @Test
        @DisplayName("Should chain every auto state in one advance and rest at the first job state")
        void shouldChainToFirstRestingState() {
            var tick = Generators.integers(1, 120).next();
            fixtures.clock.tick(Duration.ofSeconds(tick));
            var engine = fixtures.engine(plan("execute.first", CHAIN_TO_JOB));

            var resting = assertInstanceOf(EngineStep.Resting.class, engine.start(JournalScopeType.PLAN, PLAN_ID),
                    "the chain rests at the first job state");

            assertAll(
                    () -> assertEquals("execute.build", resting.stateId(), "the chain rests at execute.build"),
                    () -> assertEquals(AwaitedEvent.JOB_SETTLED, resting.awaitedEvent(), "the state awaits the job"),
                    () -> assertEquals(EXECUTE, resting.status().phase(), "the phase stays at execute"),
                    () -> assertEquals(T0.plusSeconds(tick), resting.status().updatedAt(), "the tick sets updatedAt"),
                    () -> assertEquals(1, fixtures.step.calls(), "the step primitive ran once"),
                    () -> assertEquals(1, fixtures.mark.calls(), "the second auto state ran once"));
        }

        @Test
        @DisplayName("Should return a resting, an ended and a condition-carrying status unchanged")
        void shouldReturnSettledStatusUnchanged() {
            var engine = fixtures.engine(plan("execute.first", CHAIN_TO_JOB));
            var resting = planStatus(EXECUTE, "execute.build").toBuilder()
                    .activeJob(new WorkflowStatus.ActiveJob("execute.build", "b-00000000000000aa")).build();
            var ended = planStatus("completed", "completed");
            var raised = engine.raise(resting, "precondition_unmet", Map.of("fact", "push_remote")).status();

            assertAll(
                    () -> assertSame(resting, engine.advance(resting).status(),
                            "a resting status advances unchanged"),
                    () -> assertSame(ended, engine.advance(ended).status(), "an ended status advances unchanged"),
                    () -> assertSame(raised, assertInstanceOf(EngineStep.ConditionRaised.class,
                                    engine.advance(raised), "the advance raises a condition").status(),
                            "a condition-carrying status is unchanged"),
                    () -> assertEquals(0, fixtures.step.calls(), "the settled start runs no step"),
                    () -> assertTrue(fixtures.jobRequests.getValues().isEmpty(),
                            "a settled start starts no job"));
        }

        @Test
        @DisplayName("Should run from an auto state the status names")
        void shouldRunFromPersistedAutoState() {
            var engine = fixtures.engine(plan("execute.first", CHAIN_TO_JOB));

            var step = engine.advance(planStatus(EXECUTE, "execute.second"));

            assertAll(
                    () -> assertEquals("execute.build", step.status().state(), "execution resumes at execute.build"),
                    () -> assertEquals(0, fixtures.step.calls(), "the persisted start runs no step"),
                    () -> assertEquals(1, fixtures.mark.calls(), "the mark primitive ran once"));
        }

        @Test
        @DisplayName("Should record the creation instant, the phase instant and the title at the start, and move only "
                + "the phase instant when the phase changes")
        void recordsTheScopeInstantsAndTitle() {
            var title = "A plan of " + CoreGenerators.lowerCaseWords(2, 10).next();
            var engine = fixtures.engine(plan("init.ready", PHASE_CROSSING));

            var started = engine.start(JournalScopeType.PLAN, PLAN_ID, title).status();
            var job = started.activeJobBinding().orElseThrow().jobId();
            var entered = T0.plusSeconds(Generators.integers(1, 3600).next());
            fixtures.clock.tick(Duration.between(T0, entered));

            var advanced = engine.advance(started, new EngineEvent.JobSettled(job, "succeeded")).status();

            assertAll(
                    () -> assertEquals(title, started.title(), "the start records the title handed in"),
                    () -> assertEquals(T0, started.createdAt(), "the start records the creation instant"),
                    () -> assertEquals(T0, started.phaseEnteredAt(), "the start records the phase instant"),
                    () -> assertEquals("phase-1-init", started.phase(), "the start rests in the init phase"),
                    () -> assertEquals("phase-5-execute", advanced.phase(), "the advance enters the execute phase"),
                    () -> assertEquals(T0, advanced.createdAt(), "the creation instant never moves"),
                    () -> assertEquals(entered, advanced.phaseEnteredAt(),
                            "the phase change moves only the phase instant"),
                    () -> assertEquals(title, advanced.title(), "the title stays after the phase change"),
                    () -> assertEquals(started.createdAt(), started.phaseEnteredAt(),
                            "no phase change keeps the two instants equal"));
        }

        @Test
        @DisplayName("a state of the sanity-check phase reports that phase to the engine")
        void reportsTheSanityCheckPhase() {
            var engine = fixtures.engine(callingPlan("phases.sanity-check", PHASES_SANITY_CHECK),
                    parse("phase-sanity-check.pmwf", PHASE_SANITY_CHECK));

            var started = engine.start(JournalScopeType.PLAN, PLAN_ID).status();

            assertAll(
                    () -> assertEquals("phase-sanity-check", started.phase(),
                            "the call reports the sanity-check phase"),
                    () -> assertEquals("sanity.run", started.state(),
                            "the call rests in the phase unit's start state"));
        }

        @Test
        @DisplayName("a non-plan unit's state named after a phase keeps the scope's phase")
        void nonPlanScopeIgnoresThePhasePrefix() {
            var engine = fixtures.engine(parse("entity.pmwf", """
                    ---
                    name: ent.sanity
                    description: A unit written for the tests of pm-workflow.
                    type: system
                    icon: workflow.default
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow ent.sanity version 1 format 1
                    scope entity
                    start sanity.wait

                    state sanity.wait
                        job test.build
                            succeeded -> sanity.done
                            failed -> sanity.done
                            cancelled -> sanity.done

                    state sanity.done terminal done success
                    """));

            var resting = engine.start(JournalScopeType.WORKSPACE, null);

            assertEquals("workspace", resting.status().phase(),
                    "a non-plan unit keeps the workspace phase");
        }

        @Test
        @DisplayName("Should start a unit that carries no phase at the workspace phase")
        void shouldInheritWorkspacePhaseAtStart() {
            var engine = fixtures.engine(parse("entity.pmwf", """
                    ---
                    name: ent.inherited
                    description: A unit written for the tests of pm-workflow.
                    type: system
                    icon: workflow.default
                    modification_date: 2026-01-15
                    version: 0.1.0
                    author: plan-marshall
                    ---
                    workflow ent.inherited version 1 format 1
                    scope entity
                    start ent.wait

                    state ent.wait
                        job test.build
                            succeeded -> ent.done
                            failed -> ent.done
                            cancelled -> ent.done

                    state ent.done terminal done success
                    """));

            var resting = engine.start(JournalScopeType.WORKSPACE, null);

            assertAll(
                    () -> assertEquals("workspace", resting.status().phase(), "a phase-less unit takes workspace"));
        }
    }

    @Nested
    @DisplayName("Verification")
    class Verification {

        @Test
        @DisplayName("Should refuse a unit with a violation and accept the corrected unit")
        void shouldRefuseUnverifiedUnit() {
            var unverified = plan("execute.first", """
                    state execute.first
                        auto test.step
                            done -> completed
                    """);
            var corrected = plan("execute.first", """
                    state execute.first
                        auto test.step
                            done -> completed
                            failed -> handed_back
                    """);

            var refused = assertThrows(WorkflowEngine.UnverifiedUnitException.class,
                    () -> fixtures.engine(unverified), "a violation refuses the unit");

            assertAll(
                    () -> assertEquals("plan", refused.unitId(), "the refused unit is the plan"),
                    () -> assertTrue(refused.verification().violations().stream()
                                    .anyMatch(violation -> violation.rule() == VerificationRule.OUTCOME_COVERAGE),
                            "the violation is a coverage gap"),
                    () -> assertEquals("plan", fixtures.engine(corrected).unit().id(), "the corrected unit verifies"));
        }

        @Test
        @DisplayName("Should refuse a unit whose called sub-workflow has a violation")
        void shouldRefuseUnverifiedCallee() {
            var callee = parse("sub.pmwf", SUB_COMMIT.replace("        failed -> sub.stepped-out\n", ""));

            var refused = assertThrows(WorkflowEngine.UnverifiedUnitException.class,
                    () -> fixtures.engine(callingPlan("execute.commit", CALL_COMMIT), callee),
                    "a callee violation refuses the caller");

            assertEquals("sub.commit", refused.unitId(), "the refused callee is sub.commit");
        }

        @Test
        @DisplayName("Should refuse a unit whose callee the engine's catalog does not hold")
        void shouldRefuseCalleeMissingFromCatalog() {
            var callee = parse("sub.pmwf", SUB_COMMIT);

            var refused = assertThrows(WorkflowEngine.UnverifiedUnitException.class,
                    () -> new WorkflowEngine(callingPlan("execute.commit", CALL_COMMIT), WorkflowCatalog.empty(),
                            fixtures.validator(callee), fixtures.registry(), (primitive, status) -> null,
                            fixtures.ports()), "a missing callee refuses the unit");

            assertAll(
                    () -> assertEquals("sub.commit", refused.unitId(), "the missing callee is sub.commit"),
                    () -> assertTrue(refused.verification().passed(), "the caller itself verifies cleanly"));
        }
    }

    @Nested
    @DisplayName("Retry counts")
    class RetryCounts {

        private static final String SUB_RETRY = """
                ---
                name: sub.retry
                description: A unit written for the tests of pm-workflow.
                type: subworkflow
                icon: workflow.default
                entry: main
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow sub.retry version 1 format 1
                scope subworkflow
                entry main -> sub.attempt

                state sub.attempt
                    auto test.cap
                        again -> sub.attempt
                        spent -> sub.wait

                state sub.wait
                    job test.build
                        succeeded -> sub.finish
                        failed -> sub.stepped-out
                        cancelled -> sub.stepped-out

                state sub.finish
                    auto test.step
                        done -> sub.done
                        failed -> sub.stepped-out

                state sub.done terminal done success

                state sub.stepped-out terminal stepped_out stepped_out
                """;

        private static final String CALL_RETRY = """
                state execute.retry-call
                    call sub.retry
                        done -> completed
                        stepped_out -> plan.return
                """;

        private final WorkflowEngine engine = fixtures.engine(callingPlan("execute.retry-call", CALL_RETRY),
                parse("sub.pmwf", SUB_RETRY));

        private final RetryCounters counted = RetryCounters.empty()
                .attempt(RetryRule.PUSH_FAILED, "sub.attempt")
                .attempt(RetryRule.OPEN_PR, "sub.finish")
                .attempt(RetryRule.SYNC_FAILED, "execute.retry-call");

        @Test
        @DisplayName("Should keep the counts of a frame while its states are re-entered and left")
        void shouldKeepCountsWithinFrame() {
            fixtures.cap.then(CapOutcome.AGAIN).then(CapOutcome.SPENT);
            var status = planStatus(EXECUTE, "sub.attempt").toBuilder()
                    .callStack(List.of(frame("plan", "execute.retry-call", "sub.retry")))
                    .retryCounters(counted)
                    .build();

            var resting = engine.advance(status);

            assertAll(
                    () -> assertEquals("sub.wait", resting.status().state(), "the retry frame rests at sub.wait"),
                    () -> assertEquals(2, fixtures.cap.calls(), "the cap primitive ran twice"),
                    () -> assertEquals(counted, resting.status().retryCounters(), "the counts stay in the frame"));
        }

        @Test
        @DisplayName("Should drop the counts of the popped sub-workflow's states and keep the caller's")
        void shouldDropCountsOnPop() {
            var status = planStatus(EXECUTE, "sub.finish").toBuilder()
                    .callStack(List.of(frame("plan", "execute.retry-call", "sub.retry")))
                    .retryCounters(counted)
                    .build();

            var ended = engine.advance(status);

            var counters = ended.status().retryCounters();
            assertAll(
                    () -> assertEquals("completed", ended.status().state(), "the popped sub-workflow completes"),
                    () -> assertEquals(0, counters.attemptsOf(RetryRule.PUSH_FAILED, "sub.attempt"),
                            "push failures are dropped on pop"),
                    () -> assertEquals(0, counters.attemptsOf(RetryRule.OPEN_PR, "sub.finish"),
                            "open-pr retries are dropped on pop"),
                    () -> assertEquals(1, counters.attemptsOf(RetryRule.SYNC_FAILED, "execute.retry-call"),
                            "the caller's retry count is kept"));
        }
    }

    @Nested
    @DisplayName("Exactly one transition per outcome")
    class ExactlyOneTransition {

        /**
         * Generates verified plan units: a chain of {@code length} auto states, each routing one of its two outcomes
         * to the next state and the other, alternating by position, to a job state of its own.
         */
        static Stream<WorkflowDefinition> generatedUnits() {
            return IntStream.rangeClosed(1, 5).mapToObj(length -> {
                var states = new StringBuilder();
                for (var index = 1; index <= length; index++) {
                    var next = index == length ? "completed" : "execute.s" + (index + 1);
                    var held = "execute.hold-" + index;
                    var doneTarget = index % 2 == 0 ? held : next;
                    var failedTarget = index % 2 == 0 ? next : held;
                    states.append("""
                            state execute.s%d
                                auto test.step
                                    done -> %s
                                    failed -> %s

                            state %s
                                job test.build
                                    succeeded -> completed
                                    failed -> handed_back
                                    cancelled -> handed_back

                            """.formatted(index, doneTarget, failedTarget, held));
                }
                return plan("execute.s1", states.toString());
            });
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("generatedUnits")
        @DisplayName("Should route every outcome of every auto state to the one transition its unit declares for it")
        void shouldRouteEveryOutcomeToItsOneTransition(WorkflowDefinition unit) {
            var engine = fixtures.engine(unit);
            for (var state : unit.states().values()) {
                if (!(state.behavior() instanceof StateBehavior.AutoStep auto)) {
                    continue;
                }
                for (var outcome : StepOutcome.values()) {
                    var declared = auto.transitions().stream()
                            .filter(transition -> transition.outcomeName().equals(outcome.wireName())).toList();
                    assertEquals(1, declared.size(), "each outcome of the state has one transition");
                    var target = unit.states().get(declared.getFirst().targetStateId());
                    fixtures.step.then(outcome);

                    var step = engine.advance(planStatus(EXECUTE, state.id()));

                    if (target.behavior() instanceof StateBehavior.JobStep) {
                        assertEquals(target.id(), step.status().state(), "the outcome rests in its job target");
                    } else {
                        assertFalse(step.status().state().startsWith("execute.hold-"
                                        + state.id().substring("execute.s".length())),
                                "the outcome does not rest in the state's hold");
                    }
                }
            }
        }
    }

    @Nested
    @DisplayName("Faults")
    class Faults {

        @Test
        @DisplayName("Should fail with unresolved_name for a state or a frame the verified units do not hold")
        void shouldFaultOnUnresolvedName() {
            var engine = fixtures.engine(plan("execute.first", CHAIN));
            var unknownFrame = planStatus(EXECUTE, "sub.work").toBuilder()
                    .callStack(List.of(frame("plan", "execute.first", "sub.unknown"))).build();
            var unknownState = planStatus(EXECUTE, "execute.nowhere");

            assertAll(
                    () -> assertEquals(Reason.UNRESOLVED_NAME, assertThrows(InternalFaultException.class,
                                    () -> engine.advance(unknownState), "an unknown state faults").reason(),
                            "an unknown state is unresolved"),
                    () -> assertEquals(Reason.UNRESOLVED_NAME, assertThrows(InternalFaultException.class,
                                    () -> engine.advance(unknownFrame), "an unknown frame faults").reason(),
                            "an unknown frame is unresolved"));
        }

        /*
         * A returned outcome no result guard routes is not reachable in a verified unit: Rule 6 admits a guarded 'done'
         * only as the complementary pair, of which exactly one guard holds over any result record. A returned outcome
         * the calling state does not route at all is reachable when the engine's catalog holds another callee than the
         * one the verifier checked the caller against; the engine then fails instead of guessing a route.
         */
        @Test
        @DisplayName("Should fail with undeclared_outcome when the catalog's callee returns an outcome the caller lacks")
        void shouldFaultOnOutcomeOutsideVerifiedContract() {
            var verifiedCallee = parse("sub.pmwf", SUB_COMMIT);
            var catalogCallee = parse("sub.pmwf", SUB_COMMIT.replace("terminal done success", "terminal pushed success")
                    .replace("exit: done", "exit: pushed"));
            var engine = new WorkflowEngine(callingPlan("execute.commit", CALL_COMMIT),
                    WorkflowCatalog.of(catalogCallee), fixtures.validator(verifiedCallee), fixtures.registry(),
                    (primitive, status) -> new EngineFixtures.NoParams(), fixtures.ports());

            var fault = assertThrows(InternalFaultException.class, () -> engine.start(JournalScopeType.PLAN, PLAN_ID),
                    "the catalog callee faults the caller");

            assertAll(
                    () -> assertEquals(Reason.UNDECLARED_OUTCOME, fault.reason(), "an undeclared outcome is reported"),
                    () -> assertEquals(1, fixtures.mark.calls(), "the mark primitive ran once"));
        }

        @Test
        @DisplayName("Should fail with undeclared_outcome when a refused start has no refused route in its job state")
        void shouldFaultOnRefusedStartWithoutRoute() {
            fixtures.refusing = true;
            var engine = fixtures.engine(plan("execute.build", """
                    state execute.build
                        job test.build
                            succeeded -> completed
                            failed -> handed_back
                            cancelled -> handed_back
                    """));

            var fault = assertThrows(InternalFaultException.class, () -> engine.start(JournalScopeType.PLAN, PLAN_ID),
                    "a refused start without route faults");

            assertEquals(Reason.UNDECLARED_OUTCOME, fault.reason(), "a refused start has no route");
        }

        @Test
        @DisplayName("Should fail with unbounded_chain when a capped primitive never takes its exhaustion outcome")
        void shouldFaultOnUnboundedChain() {
            var engine = fixtures.engine(plan("execute.loop", """
                    state execute.loop
                        auto test.cap
                            again -> execute.loop
                            spent -> execute.after

                    state execute.after
                        auto test.step
                            done -> completed
                            failed -> handed_back
                    """));

            var fault = assertThrows(InternalFaultException.class, () -> engine.start(JournalScopeType.PLAN, PLAN_ID),
                    "the looping chain faults at the cap");

            assertAll(
                    () -> assertEquals(Reason.UNBOUNDED_CHAIN, fault.reason(), "the capped chain never exhausts"),
                    () -> assertEquals(WorkflowEngine.MAX_CHAIN, fixtures.cap.calls(), "capped at the chain limit"));
        }

        @Test
        @DisplayName("Should refuse a parameter record of another type than the primitive takes")
        void shouldRefuseWrongParameterRecord() {
            var engine = new WorkflowEngine(plan("execute.first", CHAIN), WorkflowCatalog.empty(),
                    fixtures.validator(), fixtures.registry(), (primitive, status) -> new Unexpected(),
                    fixtures.ports());

            assertThrows(IllegalStateException.class, () -> engine.start(JournalScopeType.PLAN, PLAN_ID),
                    "a wrong parameter record is refused");
        }
    }

    @Nested
    @DisplayName("Conditions")
    class Conditions {

        @Test
        @DisplayName("Should raise a condition with its facts and leave state, phase and call stack as they are")
        void shouldRaiseCondition() {
            var tick = Generators.integers(1, 120).next();
            fixtures.clock.tick(Duration.ofSeconds(tick));
            var engine = fixtures.engine(plan("execute.first", CHAIN_TO_JOB));
            var resting = planStatus(EXECUTE, "execute.build");

            var raised = engine.raise(resting, "precondition_unmet", Map.of("fact", "push_remote"));

            var condition = raised.status().condition().orElseThrow();
            assertAll(
                    () -> assertEquals("precondition_unmet", raised.kind(), "the condition is precondition_unmet"),
                    () -> assertEquals("{\"fact\":\"push_remote\"}", raised.facts(), "the facts carry push_remote"),
                    () -> assertEquals(T0.plusSeconds(tick), condition.raisedAt(), "the raise stamps the clock tick"),
                    () -> assertEquals(0, condition.remedyAttempts(), "no remedy attempt is recorded"),
                    () -> assertEquals(resting.state(), raised.status().state(), "the state is left as it was"),
                    () -> assertEquals(resting.phase(), raised.status().phase(), "the phase is left as it was"),
                    () -> assertEquals(resting.callStack(), raised.status().callStack(), "the call stack is kept"));
        }

        @Test
        @DisplayName("Should refuse a second condition, the integrity breach and an unknown kind")
        void shouldRefuseInvalidRaise() {
            var engine = fixtures.engine(plan("execute.first", CHAIN_TO_JOB));
            var resting = planStatus(EXECUTE, "execute.build");
            var raised = engine.raise(resting, "job_incomplete", Map.of()).status();

            assertAll(
                    () -> assertThrows(IllegalStateException.class,
                            () -> engine.raise(raised, "job_incomplete", Map.of()),
                            "a second condition is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> engine.raise(resting, "integrity_breach", Map.of()),
                            "an integrity breach is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> engine.raise(resting, "unknown_kind", Map.of()),
                            "an unknown condition kind is refused"));
        }

        @Test
        @DisplayName("Should refuse steps that contradict the status they carry")
        void shouldRefuseContradictingSteps() {
            var resting = planStatus(EXECUTE, "execute.build");
            var framed = resting.toBuilder().callStack(List.of(frame("plan", "execute.invoke", "sub.commit"))).build();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EngineStep.Resting(resting, "execute.other", AwaitedEvent.JOB_SETTLED,
                                    List.of()),
                            "a resting step with another state is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EngineStep.Ended(framed, "done", OutcomeClass.SUCCESS, List.of()),
                            "an ended step with a call stack is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new EngineStep.ConditionRaised(resting, "job_incomplete", "{}", List.of()),
                            "a contradicting condition step is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> EngineStep.ConditionRaised.of(resting),
                            "a condition step without facts is refused"));
        }
    }

    @Nested
    @DisplayName("Settlements of a step")
    class Settlements {

        @Test
        @DisplayName("Should carry the settlements on all three variants, as a copy the argument does not reach")
        void shouldCarryACopyOnAllThreeVariants() {
            var settlement = settlement();
            var argument = new ArrayList<>(List.of(settlement));
            var steps = steps(argument);

            argument.clear();

            assertAll(steps.stream().<Executable>map(step -> () -> assertEquals(List.of(settlement),
                    step.settlements(), "the step keeps a copy of its settlements")));
        }

        @Test
        @DisplayName("Should keep the settlements of every variant unmodifiable")
        void shouldKeepTheSettlementsUnmodifiable() {
            var steps = steps(List.of(settlement()));

            assertAll(steps.stream().<Executable>map(step -> () -> assertThrows(UnsupportedOperationException.class,
                    step.settlements()::clear, "the settlements of a step are unmodifiable")));
        }

        @Test
        @DisplayName("Should refuse a null list of settlements on every variant")
        void shouldRefuseANullList() {
            var resting = planStatus(EXECUTE, "execute.build");
            var raised = fixtures.engine(plan("execute.first", CHAIN_TO_JOB))
                    .raise(resting, "job_incomplete", Map.of()).status();

            assertAll(
                    () -> assertThrows(NullPointerException.class,
                            () -> new EngineStep.Resting(resting, "execute.build", AwaitedEvent.JOB_SETTLED, null),
                            "a resting step refuses null settlements"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new EngineStep.Ended(resting, "done", OutcomeClass.SUCCESS, null),
                            "an ended step refuses null settlements"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new EngineStep.ConditionRaised(raised, "job_incomplete", "{}", null),
                            "a condition step refuses null settlements"));
        }

        @Test
        @DisplayName("Should give the out-of-chain raise and the step of a status's condition no settlements")
        void shouldGiveOutOfChainStepsNoSettlements() {
            var resting = planStatus(EXECUTE, "execute.build");
            var raised = fixtures.engine(plan("execute.first", CHAIN_TO_JOB))
                    .raise(resting, "job_incomplete", Map.of());

            assertAll(
                    () -> assertEquals(List.of(), raised.settlements(), "the public raise carries no settlement"),
                    () -> assertEquals(List.of(), EngineStep.ConditionRaised.of(raised.status()).settlements(),
                            "the condition's own step carries none"));
        }

        private List<EngineStep> steps(List<CommandSettlement> settlements) {
            var resting = planStatus(EXECUTE, "execute.build");
            var raised = fixtures.engine(plan("execute.first", CHAIN_TO_JOB))
                    .raise(resting, "job_incomplete", Map.of()).status();
            var built = List.<EngineStep>of(
                    EngineStep.Resting.builder().status(resting).stateId("execute.build")
                            .awaitedEvent(AwaitedEvent.JOB_SETTLED).settlements(settlements).build(),
                    EngineStep.Ended.builder().status(resting).outcomeId("done").outcomeClass(OutcomeClass.SUCCESS)
                            .settlements(settlements).build(),
                    EngineStep.ConditionRaised.builder().status(raised).kind("job_incomplete").facts("{}")
                            .settlements(settlements).build());
            assertEquals(EngineStep.class.getPermittedSubclasses().length, built.size(),
                    "the fixture covers every EngineStep variant");
            return built;
        }

        private static CommandSettlement settlement() {
            return CommandSettlement.builder()
                    .command(CoreGenerators.commands().next())
                    .outcome(CoreGenerators.lowerCaseWords(1, 20).next())
                    .outcomeClass(Generators.enumValues(OutcomeClass.class).next())
                    .facts(Map.of())
                    .settledAt(T0)
                    .build();
        }
    }

    /**
     * The three points a plan's pause names (Runtime Lifecycle § Pausing and Starting a Plan): the plan holds at the
     * state a settled task reaches, it holds where a phase sub-workflow returns to the plan unit, and a pause at once
     * starts nothing, stops a retry's backoff clock and drains the rebase-to-merge section of the merge path before it
     * holds. The instant of the transition that reaches the point is written to {@code pause.reached_at}, and the
     * matched control of an unpaused plan takes the same transition.
     */
    @Nested
    @DisplayName("Pause points")
    class PausePoints {

        /** A task state that routes its settlement to a job state, which an unpaused plan starts. */
        private static final String TASK_TO_JOB = """
                state execute.review
                    job llm change role reviewer
                        approved -> execute.build
                        lost -> handed_back

                state execute.build
                    job test.build
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """;

        /** The execute phase unit: a job that returns the phase through its terminal {@code done}. */
        private static final String PHASE_EXECUTE = """
                ---
                name: phase-5-execute
                description: A unit written for the tests of pm-workflow.
                type: subworkflow
                icon: phase.plan
                entry: start
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow phase-5-execute version 1 format 1
                scope subworkflow
                entry start -> execute.run

                state execute.run
                    job test.build
                        succeeded -> execute.done
                        failed -> execute.stepped-out
                        cancelled -> execute.stepped-out

                state execute.done terminal done success

                state execute.stepped-out terminal stepped_out stepped_out
                """;

        /** The outline phase unit: an operator wait that returns the phase through its terminal {@code done}. */
        private static final String PHASE_OUTLINE = """
                ---
                name: phase-3-outline
                description: A unit written for the tests of pm-workflow.
                type: subworkflow
                icon: phase.plan
                entry: start
                exit: done
                modification_date: 2026-01-15
                version: 0.1.0
                author: plan-marshall
                ---
                workflow phase-3-outline version 1 format 1
                scope subworkflow
                entry start -> outline.wait

                state outline.wait
                    skill pm/test/await
                    link next proceed ()
                        do test.proceed
                            done -> outline.done
                            failed -> outline.stepped-out

                state outline.done terminal done success

                state outline.stepped-out terminal stepped_out stepped_out
                """;

        /** A plan unit that enters the execute phase and loops back to the outline phase when it returns. */
        private static final String PHASE_LOOP_BACK = """
                state phases.phase-5-execute
                    call phase-5-execute entry start
                        done -> phases.phase-3-outline
                        stepped_out -> plan.return

                state phases.phase-3-outline
                    call phase-3-outline entry start
                        done -> completed
                        stepped_out -> plan.return
                """;

        /** A plan unit that enters the outline phase at its operator wait and continues into the execute phase. */
        private static final String PHASE_OPERATOR_WAIT = """
                state phases.phase-3-outline
                    call phase-3-outline entry start
                        done -> phases.phase-5-execute
                        stepped_out -> plan.return

                state phases.phase-5-execute
                    call phase-5-execute entry start
                        done -> completed
                        stepped_out -> plan.return
                """;

        /** The merge path of the finalize phase: the rebase-to-merge section and the state that leaves it. */
        private static final String MERGE_SECTION = """
                state finalize.merge-sync
                    auto test.step
                        done -> finalize.merge-barrier
                        failed -> handed_back

                state finalize.merge-barrier
                    auto test.proceed
                        done -> finalize.land
                        failed -> handed_back

                state finalize.land
                    job test.build
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """;

        /** A plan unit that waits for the backoff of a server retry. */
        private static final String BACKOFF = """
                state execute.backoff
                    composite_job test.backoff
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """;

        @Test
        @DisplayName("Should hold a plan paused after its task at the state the task settlement reaches, before the "
                + "job starts")
        void shouldHoldAfterTheTaskAtTheReachedState() {
            var engine = fixtures.engine(plan("execute.review", TASK_TO_JOB));
            var atTask = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
            var reachedAt = fixtures.clock.tick(Duration.ofSeconds(30));
            var paused = atTask.toBuilder().pause(pausing(PlanPauseRecord.AFTER_TASK)).build();

            var held = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(paused, new EngineEvent.TasksSettled(Map.of("change", "submitted"), Map.of(),
                            "approved")),
                    "the settled task holds the plan at the state it reaches");

            assertAll(
                    () -> assertEquals("execute.build", held.stateId(), "the plan reaches the state the task routes to"),
                    () -> assertEquals(reachedAt, held.status().pause().reachedAt(),
                            "the reaching transition stamps reached_at"),
                    () -> assertEquals(T0, held.status().pause().requestedAt(), "the request instant is the act's"),
                    () -> assertEquals(PlanPauseRecord.AFTER_TASK, held.status().pause().point(),
                            "the point stays after_task"),
                    () -> assertTrue(fixtures.jobRequests.getValues().isEmpty(), "no new job starts at the paused plan"),
                    () -> assertEquals(0, fixtures.build.calls(), "the reached state's job primitive never ran"));
        }

        @Test
        @DisplayName("Matched control: an unpaused plan takes the task's transition and starts the job")
        void shouldTakeTheTaskTransitionWithoutAPause() {
            var engine = fixtures.engine(plan("execute.review", TASK_TO_JOB));
            var atTask = engine.start(JournalScopeType.PLAN, PLAN_ID).status();

            var resting = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(atTask, new EngineEvent.TasksSettled(Map.of("change", "submitted"), Map.of(),
                            "approved")),
                    "the unpaused plan takes the task's transition");

            assertAll(
                    () -> assertEquals("execute.build", resting.stateId(), "the control reaches the same state"),
                    () -> assertEquals(1, fixtures.jobRequests.getValues().size(),
                            "the unpaused plan starts the job"),
                    () -> assertNull(resting.status().pause(), "the control carries no pause record"));
        }

        @Test
        @DisplayName("Should reach the hold at the request's instant when the clock stands behind it")
        void shouldHoldAtTheRequestsInstantWhenTheClockStandsBehindIt() {
            var engine = fixtures.engine(plan("execute.review", TASK_TO_JOB));
            var atTask = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
            var paused = atTask.toBuilder().pause(pausing(PlanPauseRecord.AFTER_TASK)).build();
            fixtures.clock.tick(Duration.ofSeconds(-30));

            var held = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(paused, new EngineEvent.TasksSettled(Map.of("change", "submitted"), Map.of(),
                            "approved")),
                    "the hold stands although the clock stepped back");

            assertAll(
                    () -> assertEquals(T0, held.status().pause().reachedAt(),
                            "the request's instant stands for the reached one"),
                    () -> assertEquals("execute.build", held.stateId(), "the plan holds at the state the task reaches"),
                    () -> assertEquals(0, fixtures.build.calls(), "the reached state's job never ran"));
        }

        @Test
        @DisplayName("Should hold a plan paused after its phase before the plan unit's loop-back call")
        void shouldHoldAfterThePhaseBeforeTheLoopBackCall() {
            var engine = fixtures.engine(callingPlan("phases.phase-5-execute", PHASE_LOOP_BACK),
                    parse("phase-5-execute.pmwf", PHASE_EXECUTE), parse("phase-3-outline.pmwf", PHASE_OUTLINE));
            var atJob = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
            var job = atJob.activeJobBinding().orElseThrow().jobId();
            var reachedAt = fixtures.clock.tick(Duration.ofSeconds(45));
            var paused = atJob.toBuilder().pause(pausing(PlanPauseRecord.AFTER_PHASE)).build();

            var held = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(paused, new EngineEvent.JobSettled(job, "succeeded")),
                    "the phase returns and the plan holds before the call");

            assertAll(
                    () -> assertEquals("phases.phase-3-outline", held.stateId(),
                            "the plan holds at its loop-back call state"),
                    () -> assertTrue(held.status().callStack().isEmpty(),
                            "the phase sub-workflow returned before the hold"),
                    () -> assertEquals(reachedAt, held.status().pause().reachedAt(),
                            "the return transition stamps reached_at"),
                    () -> assertEquals(1, fixtures.jobRequests.getValues().size(),
                            "the loop-back call starts no job"));
        }

        @Test
        @DisplayName("Matched control: an unpaused plan calls the phase its loop-back names")
        void shouldCallTheLoopBackPhaseWithoutAPause() {
            var engine = fixtures.engine(callingPlan("phases.phase-5-execute", PHASE_LOOP_BACK),
                    parse("phase-5-execute.pmwf", PHASE_EXECUTE), parse("phase-3-outline.pmwf", PHASE_OUTLINE));
            var atJob = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
            var job = atJob.activeJobBinding().orElseThrow().jobId();

            var resting = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(atJob, new EngineEvent.JobSettled(job, "succeeded")),
                    "the unpaused plan calls the next phase");

            assertAll(
                    () -> assertEquals("outline.wait", resting.stateId(), "the control enters the loop-back phase"),
                    () -> assertEquals(List.of("phase-3-outline"), resting.status().callStack().stream()
                                    .map(WorkflowStatus.CallFrame::subworkflowId).toList(),
                            "the control holds a frame of the loop-back phase"),
                    () -> assertNull(resting.status().pause(), "the control carries no pause record"));
        }

        @Test
        @DisplayName("Should let a phase's operator wait be answered and hold when the phase returns")
        void shouldHoldAfterAPhaseThatEndsAtAnOperatorWait() {
            var engine = fixtures.engine(callingPlan("phases.phase-3-outline", PHASE_OPERATOR_WAIT),
                    parse("phase-3-outline.pmwf", PHASE_OUTLINE), parse("phase-5-execute.pmwf", PHASE_EXECUTE));
            var atWait = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
            var reachedAt = fixtures.clock.tick(Duration.ofSeconds(60));
            var paused = atWait.toBuilder().pause(pausing(PlanPauseRecord.AFTER_PHASE)).build();

            var held = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(paused, new EngineEvent.OperatorAct("outline.wait", "proceed")),
                    "the answered phase returns before the next call");

            assertAll(
                    () -> assertEquals("phases.phase-5-execute", held.stateId(),
                            "the plan holds at the next phase call state"),
                    () -> assertTrue(held.status().callStack().isEmpty(),
                            "the outline phase returned before the hold"),
                    () -> assertEquals(reachedAt, held.status().pause().reachedAt(),
                            "the return transition stamps reached_at"),
                    () -> assertTrue(fixtures.jobRequests.getValues().isEmpty(),
                            "the held plan starts no job of the next phase"));
        }

        @Test
        @DisplayName("Should hold a pause-after-task at an operator wait, where nothing of the plan runs")
        void shouldHoldAfterTheTaskAtAnOperatorWait() {
            var engine = fixtures.engine(callingPlan("phases.phase-3-outline", PHASE_OPERATOR_WAIT),
                    parse("phase-3-outline.pmwf", PHASE_OUTLINE), parse("phase-5-execute.pmwf", PHASE_EXECUTE));
            var atWait = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
            var reachedAt = fixtures.clock.tick(Duration.ofSeconds(60));
            var paused = atWait.toBuilder().pause(pausing(PlanPauseRecord.AFTER_TASK)).build();

            var held = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(paused, new EngineEvent.OperatorAct("outline.wait", "proceed")),
                    "nothing runs, so the pause holds at the operator wait");

            assertAll(
                    () -> assertEquals("outline.wait", held.stateId(), "the plan holds at the operator wait"),
                    () -> assertEquals(reachedAt, held.status().pause().reachedAt(),
                            "the observed rest stamps reached_at"),
                    () -> assertEquals(0, fixtures.proceed.calls(),
                            "the paused plan takes no answer to its link"));
        }

        @Test
        @DisplayName("Should hold a plan paused at once at its operator wait, before the answer is taken")
        void shouldHoldAtOnceAtAnOperatorWait() {
            var engine = fixtures.engine(callingPlan("phases.phase-3-outline", PHASE_OPERATOR_WAIT),
                    parse("phase-3-outline.pmwf", PHASE_OUTLINE), parse("phase-5-execute.pmwf", PHASE_EXECUTE));
            var atWait = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
            var at = fixtures.clock.tick(Duration.ofSeconds(20));
            var paused = atWait.toBuilder().pause(pausedNow(at)).build();

            var held = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(paused, new EngineEvent.OperatorAct("outline.wait", "proceed")),
                    "the paused plan takes no answer to its operator wait");

            assertAll(
                    () -> assertEquals("outline.wait", held.stateId(), "the plan holds at the operator wait"),
                    () -> assertSame(paused, held.status(), "the paused status is returned unchanged"),
                    () -> assertEquals(0, fixtures.proceed.calls(), "the link's primitive never ran while paused"));
        }

        @Test
        @DisplayName("Should hold a plan paused at once at its backoff state without running the retry")
        void shouldHoldAtOnceAndStopTheBackoff() {
            var engine = fixtures.engine(plan("execute.backoff", BACKOFF));
            var atBackoff = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
            var at = fixtures.clock.tick(Duration.ofSeconds(15));
            var paused = atBackoff.toBuilder().pause(pausedNow(at)).build();

            var held = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(paused, new EngineEvent.TimeElapsed(at.plusSeconds(60))),
                    "the paused plan does not resume its backoff");

            assertAll(
                    () -> assertEquals("execute.backoff", held.stateId(), "the plan holds where it was"),
                    () -> assertEquals(at, held.status().pause().reachedAt(),
                            "the act's instant stays reached_at"),
                    () -> assertSame(paused, held.status(), "the paused status is returned unchanged"),
                    () -> assertEquals(0, fixtures.backoff.calls(), "the retry primitive never ran while paused"));
        }

        @Test
        @DisplayName("Matched control: an unpaused plan runs the retry its time event names")
        void shouldRunTheBackoffWithoutAPause() {
            var engine = fixtures.engine(plan("execute.backoff", BACKOFF));
            var atBackoff = engine.start(JournalScopeType.PLAN, PLAN_ID).status();

            var advanced = engine.advance(atBackoff, new EngineEvent.TimeElapsed(T0.plusSeconds(60)));

            assertAll(
                    () -> assertEquals("completed", advanced.status().state(), "the control's retry ends the plan"),
                    () -> assertEquals(1, fixtures.backoff.calls(), "the control runs the retry primitive once"),
                    () -> assertNull(advanced.status().pause(), "the control carries no pause record"));
        }

        /** The merge path's evidence wait: a state of the section that holds no merge mutex. */
        private static final String MERGE_WAIT = """
                state finalize.merge-evidence-wait
                    job test.build
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """;

        /** The merge path's queue wait: the second mutex-less wait of the section. */
        private static final String MERGE_QUEUE_WAIT = """
                state finalize.merge-queue-wait
                    job test.build
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """;

        @Test
        @DisplayName("Should hold at once at the merge path's queue wait, a state without a merge mutex")
        void shouldHoldAtOnceInTheMergeQueueWait() {
            var engine = fixtures.engine(plan("finalize.merge-queue-wait", MERGE_QUEUE_WAIT));
            var pausingNow = planStatus("phase-6-finalize", "finalize.merge-queue-wait").toBuilder()
                    .pause(pausing(PlanPauseRecord.NOW)).build();

            var held = assertInstanceOf(EngineStep.Resting.class, engine.advance(pausingNow),
                    "the queue wait holds at once");

            assertAll(
                    () -> assertEquals("finalize.merge-queue-wait", held.stateId(),
                            "the plan holds in the wait itself"),
                    () -> assertTrue(fixtures.jobRequests.getValues().isEmpty(),
                            "no job starts in the queue wait"));
        }

        @Test
        @DisplayName("Should hold at once at the merge path's evidence wait, a state without a merge mutex")
        void shouldHoldAtOnceInTheMergeEvidenceWait() {
            var engine = fixtures.engine(plan("finalize.merge-evidence-wait", MERGE_WAIT));
            var pausingNow = planStatus("phase-6-finalize", "finalize.merge-evidence-wait").toBuilder()
                    .pause(pausing(PlanPauseRecord.NOW)).build();

            var held = assertInstanceOf(EngineStep.Resting.class, engine.advance(pausingNow),
                    "the evidence wait holds at once");

            assertAll(
                    () -> assertEquals("finalize.merge-evidence-wait", held.stateId(),
                            "the plan holds in the wait itself"),
                    () -> assertTrue(fixtures.jobRequests.getValues().isEmpty(),
                            "no job starts in the wait"),
                    () -> assertNotNull(held.status().pause().reachedAt(),
                            "the hold stamps the pause's instant"));
        }

        @Test
        @DisplayName("Should finish the rebase-to-merge section and hold when the paused plan leaves it")
        void shouldDrainTheMergeSectionBeforeHolding() {
            var engine = fixtures.engine(plan("finalize.merge-sync", MERGE_SECTION));
            var at = T0.plusSeconds(20);
            var paused = planStatus("phase-6-finalize", "finalize.merge-sync").toBuilder()
                    .pause(pausedNow(at)).build();

            var held = assertInstanceOf(EngineStep.Resting.class, engine.advance(paused),
                    "the paused plan leaves its merge section before it holds");

            assertAll(
                    () -> assertEquals("finalize.land", held.stateId(),
                            "the plan holds at the first state after the section"),
                    () -> assertEquals(at, held.status().pause().reachedAt(),
                            "the act's instant stays reached_at"),
                    () -> assertEquals(1, fixtures.step.calls(), "the sync's primitive ran before the hold"),
                    () -> assertEquals(1, fixtures.proceed.calls(), "the barrier's primitive ran before the hold"),
                    () -> assertTrue(fixtures.jobRequests.getValues().isEmpty(),
                            "no job outside the section starts"));
        }

        @Test
        @DisplayName("Should hold an after_task pause that reached its point inside the merge section")
        void shouldHoldAnAfterTaskPauseReachedInsideTheMergeSection() {
            var engine = fixtures.engine(plan("finalize.merge-sync", MERGE_SECTION));
            var reached = T0.plusSeconds(20);
            var paused = planStatus("phase-6-finalize", "finalize.merge-sync").toBuilder()
                    .pause(PlanPauseRecord.builder().point(PlanPauseRecord.AFTER_TASK).requestedAt(T0)
                            .reachedAt(reached).channel(PlanPauseRecord.CLI).build())
                    .build();

            var held = assertInstanceOf(EngineStep.Resting.class, engine.advance(paused),
                    "the pause holds although the state is in the merge section");

            assertAll(
                    () -> assertEquals("finalize.merge-sync", held.stateId(), "the plan holds at its own state"),
                    () -> assertEquals(0, fixtures.step.calls(), "the merge section's primitive does not run"),
                    () -> assertEquals(0, fixtures.proceed.calls(), "no later merge primitive runs"),
                    () -> assertEquals(reached, held.status().pause().reachedAt(),
                            "the reaching transition's instant stays"));
        }

        @Test
        @DisplayName("Should stamp the advance's instant when the hold leaves the merge section")
        void shouldStampTheAdvanceWhenTheHoldLeavesTheMergeSection() {
            var engine = fixtures.engine(plan("finalize.merge-sync", MERGE_SECTION));
            var at = T0.plusSeconds(20);
            var paused = planStatus("phase-6-finalize", "finalize.merge-sync").toBuilder()
                    .pause(pausedNow(at))
                    .updatedAt(T0.minusSeconds(30))
                    .build();

            var held = assertInstanceOf(EngineStep.Resting.class, engine.advance(paused),
                    "the paused plan leaves its merge section before it holds");

            assertAll(
                    () -> assertEquals("finalize.land", held.stateId(), "the plan holds after the section"),
                    () -> assertEquals(T0, held.status().updatedAt(),
                            "the hold carries the advance's instant"));
        }

        @Test
        @DisplayName("Matched control: an unpaused plan starts the job after the merge section")
        void shouldStartTheJobAfterTheMergeSectionWithoutAPause() {
            var engine = fixtures.engine(plan("finalize.merge-sync", MERGE_SECTION));

            var resting = assertInstanceOf(EngineStep.Resting.class,
                    engine.advance(planStatus("phase-6-finalize", "finalize.merge-sync")),
                    "the unpaused plan runs the section and starts the job");

            assertAll(
                    () -> assertEquals("finalize.land", resting.stateId(), "the control reaches the same state"),
                    () -> assertEquals(1, fixtures.jobRequests.getValues().size(),
                            "the control starts the job after the section"),
                    () -> assertNull(resting.status().pause(), "the control carries no pause record"));
        }

        /** @return a pause record that has not reached its point */
        private static PlanPauseRecord pausing(String point) {
            return PlanPauseRecord.builder().point(point).requestedAt(T0).channel(PlanPauseRecord.CLI).build();
        }

        /** @return the pause record of an act at the point {@code now}, reached at the act's instant */
        private static PlanPauseRecord pausedNow(Instant at) {
            return PlanPauseRecord.builder().point(PlanPauseRecord.NOW).requestedAt(T0).reachedAt(at)
                    .channel(PlanPauseRecord.CLI).build();
        }
    }

    /** A parameter record no fixture primitive takes. */
    record Unexpected() {
    }
}
