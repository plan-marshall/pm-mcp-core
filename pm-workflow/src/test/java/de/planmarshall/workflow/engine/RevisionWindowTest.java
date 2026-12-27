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

import static de.planmarshall.workflow.engine.EngineFixtures.planStatus;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.Firing;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.ReplanRecord;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.workflow.ast.OutcomeTransition;
import de.planmarshall.workflow.ast.SourceLocation;
import de.planmarshall.workflow.ast.StepCompletion;
import de.planmarshall.workflow.ast.StepCompletionStatus;

/**
 * The window of a revision read from a plan's status (Phase Workflows § Revision from a Chat). The phases, the states
 * and the step ids are the contract of the State Catalogue.
 */
@EnableGeneratorController
@DisplayName("RevisionWindow")
class RevisionWindowTest {

    private static final Instant AT = Instant.parse("2026-12-26T09:00:00Z");

    private static WorkflowStatus stepped(String step, StepRecord.Outcome outcome, Firing.Outcome fired) {
        var firing = Firing.builder().firedAt(AT).cause(Firing.Cause.FIRST).queueTaskIds(List.of())
                .proposals(List.of()).outcome(fired).build();
        return planStatus("phase-6-finalize", "finalize.next-step").toBuilder()
                .steps(Map.of(step, StepRecord.builder().outcome(outcome).firings(List.of(firing)).build())).build();
    }

    @ParameterizedTest(name = "{0} at {1}: {2}")
    @CsvSource({"phase-5-execute, execute.replan-check, true", "phase-6-finalize, finalize.next-step, true",
            "phase-6-finalize, finalize.hand-back, false", "phase-sanity-check, sanity.check, false",
            "phase-3-outline, outline.deep, false", "phase-4-plan, plan.derive, false",
            "completed, completed, false", "aborted, plan.aborted, false"})
    @DisplayName("holds Phase 5 and finalize before the hand-back, and no other phase")
    void phaseAndState(String phase, String state, boolean contained) {
        assertEquals(contained, RevisionWindow.contains(planStatus(phase, state)),
                "the phase and state decide the window");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"default:branch-cleanup", "default:land-files"})
    @DisplayName("closes when the step that lands the work is done, and not while it runs or after it failed")
    void landingStep(String step) {
        assertAll(
                () -> assertFalse(RevisionWindow.contains(stepped(step, StepRecord.Outcome.DONE,
                        Firing.Outcome.DONE)), "the landed plan is outside"),
                () -> assertTrue(RevisionWindow.contains(stepped(step, StepRecord.Outcome.RUNNING,
                        Firing.Outcome.RUNNING)), "the landing under way is inside"),
                () -> assertTrue(RevisionWindow.contains(stepped(step, StepRecord.Outcome.FAILED,
                        Firing.Outcome.FAILED)), "a failed landing is inside"),
                () -> assertTrue(RevisionWindow.contains(stepped("default:create-pr", StepRecord.Outcome.DONE,
                        Firing.Outcome.DONE)), "another step lands nothing"));
    }

    // The states are the post-run band and Phase 5 of the State Catalogue.
    @ParameterizedTest(name = "{0} at {1}")
    @CsvSource({"phase-6-finalize, finalize.next-step", "phase-6-finalize, finalize.record-metrics",
            "phase-6-finalize, finalize.archive-plan", "phase-5-execute, execute.replan-check"})
    @DisplayName("stays closed for a plan that was handed back or returned, in every state it passes afterwards")
    void postRunOnly(String phase, String state) {
        var left = planStatus(phase, state).toBuilder().postRunOnly(true).build();

        assertAll(
                () -> assertFalse(RevisionWindow.contains(left), "the plan that left its run stays outside"),
                () -> assertTrue(RevisionWindow.contains(planStatus(phase, state)),
                        "control: the same state of a running plan is inside"));
    }

    // The steps, the states and the exits are the contract of State Catalogue § finalize.land-files and § Merge Path.
    @ParameterizedTest(name = "{0} into {1} says {2}")
    @CsvSource(value = {"default:land-files, finalize.next-step, true", "default:land-files, finalize.hand-back, false",
            "default:branch-cleanup, finalize.next-step, NULL"}, nullValues = "NULL")
    @DisplayName("the record of a landing step says whether the hand-over wrote the plan's files")
    void landingSaysWhetherItWrote(String step, String target, Boolean wrote) {
        var nowhere = new SourceLocation("", 0, 0);
        var transition = new OutcomeTransition("done", target, null,
                List.of(new StepCompletion(step, StepCompletionStatus.DONE, nowhere)), nowhere);

        var landed = RevisionWindow.passed(planStatus("phase-6-finalize", "finalize.land-files"), transition, AT)
                .steps().get(step);

        assertAll(
                () -> assertEquals(StepRecord.Outcome.DONE, landed.outcome(), "the landing step is recorded done"),
                () -> assertEquals(wrote, landed.workPerformed(), "the record says whether it wrote"));
    }

    @Test
    @DisplayName("names the lapsed revision of a transition, and none for one applied at its boundary")
    void lapsedRevision() {
        var replan = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.OPERATOR);
        var known = ReplanFixtures.queued();
        var queued = QueuedRevision.builder().chatId(replan.chat().chatId().value())
                .turnId(replan.chat().turnId().value()).subject(known.subject()).applies(known.applies()).build();
        var before = planStatus("phase-5-execute", "execute.first").withQueuedRevision(queued);
        var outside = planStatus("phase-3-outline", "outline.deep");
        var inside = planStatus("phase-5-execute", "execute.second");
        var applied = inside.toBuilder().replans(List.of(replan)).build();
        var another = before.withQueuedRevision(known);

        assertAll(
                () -> assertEquals(Optional.of(queued), RevisionWindow.lapsed(before, outside),
                        "the revision lapsed with the phase"),
                () -> assertTrue(RevisionWindow.lapsed(before, applied).isEmpty(),
                        "a revision applied at its boundary did not lapse"),
                () -> assertEquals(Optional.of(queued), RevisionWindow.lapsed(before, inside),
                        "a lapse is told although the plan is back"),
                () -> assertEquals(Optional.of(known), RevisionWindow.lapsed(another, applied),
                        "the apply of another revision is not its own"),
                () -> assertTrue(RevisionWindow.lapsed(before, before).isEmpty(), "a kept revision did not lapse"),
                () -> assertTrue(RevisionWindow.lapsed(inside, outside).isEmpty(), "nothing was queued to lapse"));
    }
}
