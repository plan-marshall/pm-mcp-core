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
import static de.planmarshall.workflow.engine.EngineFixtures.plan;
import static de.planmarshall.workflow.engine.EngineFixtures.planStatus;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.QueuedRevision;
import de.planmarshall.core.store.StepRecord;
import de.planmarshall.core.store.WorkflowStatus;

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
