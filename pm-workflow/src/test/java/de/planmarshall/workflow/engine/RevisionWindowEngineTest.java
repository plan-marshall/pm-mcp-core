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
import static de.planmarshall.workflow.engine.EngineFixtures.T0;
import static de.planmarshall.workflow.engine.EngineFixtures.callingPlan;
import static de.planmarshall.workflow.engine.EngineFixtures.parse;
import static de.planmarshall.workflow.engine.EngineFixtures.plan;
import static de.planmarshall.workflow.engine.EngineFixtures.planStatus;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.workflow.ast.WorkflowDefinition;

/**
 * The queued revision of a plan in an advance (State Catalogue § A Proposal's States): a transition with which the plan
 * leaves the window of a revision clears {@code queued_revision} in the same status write, also where no task boundary
 * comes any more, and a transition within the window keeps it. The state ids, the phases and the step
 * {@code default:branch-cleanup} are the contract of the State Catalogue.
 */
@EnableGeneratorController
@DisplayName("The queued revision in an advance")
class RevisionWindowEngineTest {

    private static final String FINALIZE = "phase-6-finalize";

    private final EngineFixtures fixtures = new EngineFixtures();

    private final QueuedRevision queued = ReplanFixtures.queued();

    private WorkflowStatus queuedAt(String phase, String state) {
        return planStatus(phase, state).toBuilder().queuedRevision(queued).build();
    }

    private WorkflowStatus advanced(String start, String states, WorkflowStatus status) {
        return fixtures.engine(plan(start, states)).advance(status).status();
    }

    @Test
    @DisplayName("is cleared by the transition that completes the merge step, which rests before any boundary")
    void clearedByTheMerge() {
        var status = advanced("finalize.merge-dispatch", """
                state finalize.merge-dispatch
                    auto test.step
                        done -> finalize.wait
                            completes default:branch-cleanup as done
                        failed -> handed_back
                            completes default:branch-cleanup as failed

                state finalize.wait
                    composite_job test.backoff
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """, queuedAt(FINALIZE, "finalize.merge-dispatch"));

        assertAll(
                () -> assertEquals("finalize.wait", status.state(), "the plan rests after the merge"),
                () -> assertTrue(status.queued().isEmpty(), "the merge clears the queued revision"),
                () -> assertEquals(StepRecord.Outcome.DONE, status.steps().get("default:branch-cleanup").outcome(),
                        "the landing step is recorded as done"),
                () -> assertFalse(RevisionWindow.contains(status), "the status alone tells the window is closed"));
    }

    @Test
    @DisplayName("matched control: a transition in finalize that completes another step keeps it")
    void keptBeforeTheMerge() {
        var status = advanced("finalize.create-pr", """
                state finalize.create-pr
                    auto test.step
                        done -> finalize.wait
                            completes default:create-pr as done
                        failed -> handed_back
                            completes default:create-pr as failed

                state finalize.wait
                    composite_job test.backoff
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """, queuedAt(FINALIZE, "finalize.create-pr"));

        assertAll(
                () -> assertEquals("finalize.wait", status.state(), "the plan rests before the merge"),
                () -> assertEquals(queued, status.queued().orElse(null), "the queued revision is kept"),
                () -> assertTrue(RevisionWindow.contains(status), "the plan is still within the window"));
    }

    @Test
    @DisplayName("is cleared where the plan passes the hand-back and goes on in finalize")
    void clearedByTheHandBack() {
        var before = queuedAt(FINALIZE, "finalize.settle");
        var status = advanced("finalize.settle", """
                state finalize.settle
                    auto test.step
                        done -> finalize.hand-back
                        failed -> finalize.hand-back

                state finalize.hand-back
                    auto test.mark
                        done -> finalize.wait
                        failed -> finalize.wait

                state finalize.wait
                    composite_job test.backoff
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """, before);

        assertAll(
                () -> assertEquals("finalize.wait", status.state(), "the plan rests after the hand-back"),
                () -> assertTrue(status.queued().isEmpty(), "the hand-back clears the queued revision"),
                () -> assertEquals(Optional.of(queued), RevisionWindow.lapsed(before, status),
                        "the lapse is told although the plan is back"),
                () -> assertTrue(status.postRunOnly(), "the status keeps that the plan was handed back"),
                () -> assertFalse(RevisionWindow.contains(status), "the window stays closed behind the hand-back"));
    }

    /** The frontmatter of a phase unit written for these tests; the name and the entries are filled in. */
    private static final String PHASE_FRONTMATTER = """
            ---
            name: %s
            description: A unit written for the tests of pm-workflow.
            type: subworkflow
            icon: phase.plan
            entry: %s
            exit: done
            modification_date: 2026-01-15
            version: 0.1.0
            author: plan-marshall
            ---
            """;

    /** The execute phase: a job, whose end returns the phase to the plan unit. */
    private static final String PHASE_EXECUTE = PHASE_FRONTMATTER.formatted("phase-5-execute", "start") + """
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

    /** The finalize phase with its two entries: the run, and the hand-back the exit of execute leads to. */
    private static final String PHASE_FINALIZE = PHASE_FRONTMATTER.formatted("phase-6-finalize",
            "start\nentry: hand_back") + """
            workflow phase-6-finalize version 1 format 1
            scope subworkflow
            entry start -> finalize.wait
            entry hand_back -> finalize.hand-back

            state finalize.hand-back
                auto test.mark
                    done -> finalize.wait
                    failed -> finalize.wait

            state finalize.wait
                composite_job test.backoff
                    succeeded -> finalize.done
                    failed -> finalize.stepped-out
                    cancelled -> finalize.stepped-out

            state finalize.done terminal done success

            state finalize.stepped-out terminal stepped_out stepped_out
            """;

    /**
     * @param entry the entry of the finalize phase the plan unit calls when execute returns
     * @return the status of a plan paused {@code after_phase}, with a queued revision, after the job of execute ended:
     *         it rests at the state that calls finalize, before the call
     */
    private WorkflowStatus pausedBeforeFinalize(String entry) {
        var engine = fixtures.engine(callingPlan("phases.execute", """
                state phases.execute
                    call phase-5-execute entry start
                        done -> phases.finalize
                        stepped_out -> plan.return

                state phases.finalize
                    call phase-6-finalize entry %s
                        done -> completed
                        stepped_out -> plan.return
                """.formatted(entry)), parse("phase-5-execute.pmwf", PHASE_EXECUTE),
                parse("phase-6-finalize.pmwf", PHASE_FINALIZE));
        var atJob = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
        var paused = atJob.toBuilder().queuedRevision(queued).pause(PlanPauseRecord.builder()
                .point(PlanPauseRecord.AFTER_PHASE).requestedAt(T0).channel(PlanPauseRecord.CLI).build()).build();
        return engine.advance(paused, new EngineEvent.JobSettled(atJob.activeJobBinding().orElseThrow().jobId(),
                "succeeded")).status();
    }

    // The entry hand_back and the state finalize.hand-back are the contract of State Catalogue § finalize.hand-back.
    @Test
    @DisplayName("is cleared where a pause holds the plan at the call of the hand-back, before the call is made")
    void clearedAtTheCallOfTheHandBack() {
        var status = pausedBeforeFinalize("hand_back");

        assertAll(
                () -> assertEquals("phases.finalize", status.state(), "the plan rests at the call state"),
                () -> assertTrue(status.callStack().isEmpty(), "the hand-back was not entered yet"),
                () -> assertTrue(status.queued().isEmpty(), "the exit clears the queued revision"),
                () -> assertTrue(status.postRunOnly(), "the status says that the plan left its run"),
                () -> assertFalse(RevisionWindow.contains(status), "the paused plan takes no revision"));
    }

    @Test
    @DisplayName("matched control: a pause at the call of finalize's run keeps it")
    void keptAtTheCallOfFinalize() {
        var status = pausedBeforeFinalize("start");

        assertAll(
                () -> assertEquals("phases.finalize", status.state(), "the control rests at the call state"),
                () -> assertEquals(queued, status.queued().orElse(null), "the queued revision is kept"),
                () -> assertFalse(status.postRunOnly(), "the control has not left its run"));
    }

    /** The states and the two exits of a unit that runs one envelope task and ends {@code hand_back} where it is lost. */
    private static final String ENVELOPE_STATES = """

            state %1$s.envelope-ready
                job llm change role reviewer
                    approved -> %1$s.exit
                    lost -> %1$s.handed-back

            state %1$s.exit terminal done success

            state %1$s.handed-back terminal hand_back failure
            """;

    /** The frontmatter of a unit with the exits {@code done} and {@code hand_back}. */
    private static String handingBack(String unit) {
        return PHASE_FRONTMATTER.formatted(unit, "start").replace("exit: done", "exit: done\nexit: hand_back") + """
                workflow %s version 1 format 1
                scope subworkflow
                """.formatted(unit);
    }

    /** The execute phase whose envelope task the phase itself waits for. */
    private static final String EXECUTE_ENVELOPE = handingBack("phase-5-execute")
            + "entry start -> execute.envelope-ready\n" + ENVELOPE_STATES.formatted("execute");

    /** The execute phase of the land lane: the call state {@code execute.land}, whose exits are the phase's. */
    private static final String EXECUTE_LAND = handingBack("phase-5-execute") + """
            entry start -> execute.land

            state execute.land
                call land entry start
                    done -> execute.exit
                    hand_back -> execute.handed-back
                    stepped_out -> execute.handed-back

            state execute.exit terminal done success

            state execute.handed-back terminal hand_back failure
            """;

    private static final String LAND = handingBack("land") + "entry start -> land.envelope-ready\n"
            + ENVELOPE_STATES.formatted("land");

    /** @return an engine over a plan unit whose execute phase leads to finalize, or to its hand-back */
    private WorkflowEngine envelopeEngine(String handBackEntry, String... units) {
        var callees = Stream.concat(Stream.of(units), Stream.of(PHASE_FINALIZE))
                .map(source -> parse("unit.pmwf", source)).toArray(WorkflowDefinition[]::new);
        return fixtures.engine(callingPlan("phases.execute", """
                state phases.execute
                    call phase-5-execute entry start
                        done -> phases.finalize
                        hand_back -> phases.hand-back
                        stepped_out -> plan.return

                state phases.finalize
                    call phase-6-finalize entry start
                        done -> completed
                        stepped_out -> plan.return

                state phases.hand-back
                    call phase-6-finalize entry %s
                        done -> handed_back
                        stepped_out -> plan.return
                """.formatted(handBackEntry)), callees);
    }

    /** @return the status of a plan paused {@code after_task} with a queued revision, whose envelope ended so */
    private WorkflowStatus pausedAfterTask(WorkflowEngine engine, String outcome) {
        var atTask = engine.start(JournalScopeType.PLAN, PLAN_ID).status();
        var paused = atTask.toBuilder().queuedRevision(queued).pause(PlanPauseRecord.builder()
                .point(PlanPauseRecord.AFTER_TASK).requestedAt(T0).channel(PlanPauseRecord.CLI).build()).build();
        return engine.advance(paused, new EngineEvent.TasksSettled(Map.of(EngineFixtures.CHANGE_KIND, "lost"),
                outcome)).status();
    }

    // The exits hand_back and lost are the contract of State Catalogue § execute.envelope-ready and § Land Lane.
    @Test
    @DisplayName("is cleared where a pause after the lost task holds the plan at the exit hand_back of its phase")
    void clearedAtTheExitOfThePhase() {
        var status = pausedAfterTask(envelopeEngine("hand_back", EXECUTE_ENVELOPE), "lost");
        var restarted = WorkflowStatusCodec.read(Path.of("status.json"), WorkflowStatusCodec.write(status));

        assertAll(
                () -> assertEquals("execute.handed-back", status.state(), "the plan rests at the exit of its phase"),
                () -> assertEquals(EXECUTE, status.phase(), "the plan is still in the phase execute"),
                () -> assertTrue(status.queued().isEmpty(), "the exit clears the queued revision"),
                () -> assertTrue(status.postRunOnly(), "the status says that the plan left its run"),
                () -> assertFalse(RevisionWindow.contains(status), "the resting plan takes no revision"),
                () -> assertFalse(RevisionWindow.contains(restarted), "it takes none behind a restart either"));
    }

    @Test
    @DisplayName("is cleared where the lane land ends with hand_back inside the phase, two exits before the call")
    void clearedAtTheExitOfTheLandLane() {
        var status = pausedAfterTask(envelopeEngine("hand_back", EXECUTE_LAND, LAND), "lost");

        assertAll(
                () -> assertEquals("land.handed-back", status.state(), "the plan rests at the exit of the lane"),
                () -> assertEquals(2, status.callStack().size(), "the plan rests two calls deep"),
                () -> assertTrue(status.queued().isEmpty(), "the exit clears the queued revision"),
                () -> assertFalse(RevisionWindow.contains(status), "the resting plan takes no revision"));
    }

    @Test
    @DisplayName("matched control: a pause at the exit of a phase that leads to finalize's run keeps it")
    void keptAtTheExitThatGoesOn() {
        var done = pausedAfterTask(envelopeEngine("hand_back", EXECUTE_ENVELOPE), "approved");
        var otherEntry = pausedAfterTask(envelopeEngine("start", EXECUTE_ENVELOPE), "lost");

        assertAll(
                () -> assertEquals("execute.exit", done.state(), "the control rests at the exit done"),
                () -> assertEquals(queued, done.queued().orElse(null), "the exit done keeps the revision"),
                () -> assertFalse(done.postRunOnly(), "the control has not left its run"),
                () -> assertEquals("execute.handed-back", otherEntry.state(), "the second rests at hand_back"),
                () -> assertTrue(RevisionWindow.contains(otherEntry), "the route decides, not the name of the exit"));
    }

    @Test
    @DisplayName("stays cleared when the held plan goes on from the exit of its phase to the hand-back")
    void theHeldPlanGoesOnToTheHandBack() {
        var engine = envelopeEngine("hand_back", EXECUTE_ENVELOPE);
        var held = pausedAfterTask(engine, "lost");

        var status = engine.advance(held.toBuilder().pause(null).build()).status();

        assertAll(
                () -> assertEquals("finalize.wait", status.state(), "the plan passed the hand-back"),
                () -> assertTrue(status.postRunOnly(), "the status still says that it left its run"));
    }

    // The step default:land-files and its exit `written` are the contract of State Catalogue § finalize.land-files.
    @Test
    @DisplayName("the landing record of finalize.land-files says that it wrote where the plan goes on to the next step")
    void landFilesWrote() {
        var status = advanced("finalize.land-files", """
                state finalize.land-files
                    auto test.step
                        done -> finalize.wait
                            completes default:land-files as done
                        failed -> finalize.hand-back

                state finalize.hand-back
                    auto test.mark
                        done -> finalize.wait
                        failed -> finalize.wait

                state finalize.wait
                    composite_job test.backoff
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """, queuedAt(FINALIZE, "finalize.land-files"));
        var landing = status.steps().get("default:land-files");

        assertAll(
                () -> assertEquals(StepRecord.Outcome.DONE, landing.outcome(), "the hand-over step is done"),
                () -> assertEquals(Boolean.TRUE, landing.workPerformed(), "the record says the files were written"),
                () -> assertFalse(status.postRunOnly(), "a written hand-over entered no hand-back"),
                () -> assertFalse(RevisionWindow.contains(status), "the landed plan is outside the window"));
    }

    @Test
    @DisplayName("is cleared by the transition back to the outline")
    void clearedByTheReturnToTheOutline() {
        var status = advanced("execute.first", """
                state execute.first
                    auto test.step
                        done -> outline.wait
                        failed -> handed_back

                state outline.wait
                    composite_job test.backoff
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """, queuedAt(EXECUTE, "execute.first"));

        assertAll(
                () -> assertEquals("phase-3-outline", status.phase(), "the plan is in the outline phase"),
                () -> assertTrue(status.queued().isEmpty(), "the phase change clears the queued revision"));
    }

    @Test
    @DisplayName("is cleared where the plan ends")
    void clearedByTheEnd() {
        var status = advanced("execute.first", """
                state execute.first
                    auto test.step
                        done -> completed
                        failed -> handed_back
                """, queuedAt(EXECUTE, "execute.first"));

        assertAll(
                () -> assertEquals("completed", status.phase(), "the plan has reached its end"),
                () -> assertTrue(status.queued().isEmpty(), "the end clears the queued revision"));
    }

    @Test
    @DisplayName("matched control: a transition within Phase 5 keeps it")
    void keptWithinExecute() {
        var status = advanced("execute.first", """
                state execute.first
                    auto test.step
                        done -> execute.wait
                        failed -> handed_back

                state execute.wait
                    composite_job test.backoff
                        succeeded -> completed
                        failed -> handed_back
                        cancelled -> handed_back
                """, queuedAt(EXECUTE, "execute.first"));

        assertEquals(queued, status.queued().orElse(null), "the queued revision is kept in Phase 5");
    }
}
