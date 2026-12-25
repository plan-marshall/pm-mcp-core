/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.planmarshall.core.store.ReplanRecord.Action;
import de.planmarshall.core.store.ReplanRecord.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Which re-planning records answer an infeasible plan task, and which hold its trigger back (PM-WF-17): the action
 * and the exit of the record decide, so a wait for a prerequisite answers nothing and is judged once more. The task
 * ids, actions and exits are the wire values of the status document.
 */
@EnableGeneratorController
@DisplayName("WorkflowStatus: the answer of a re-planning to an infeasible task")
class WorkflowStatusReplanAnswerTest {

    // The fixture clock and the task ids of the evidence keys.
    private static final Instant AT = Instant.parse("2026-12-23T09:00:00Z");

    private static final String FIRST = "TASK-001";

    private static final String SECOND = "TASK-004";

    private static ReplanRecord judged(String evidenceKey, Action action, @Nullable Outcome outcome) {
        var trigger = CoreGenerators.replanTriggers().next(ReplanTrigger.Kind.INFEASIBLE).toBuilder()
                .evidenceKey(evidenceKey).build();
        return CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.TASK).toBuilder().trigger(trigger)
                .action(action).outcome(outcome).build();
    }

    private static WorkflowStatus withReplans(ReplanRecord... replans) {
        var numbered = new ArrayList<ReplanRecord>();
        for (var replan : replans) {
            numbered.add(replan.toBuilder().replanId("RP-" + (numbered.size() + 1)).build());
        }
        return WorkflowStatus.builder().scopeType(JournalScopeType.PLAN)
                .scopeId("plan-" + CoreGenerators.lowerCaseWords(2, 10).next()).phase("phase-5-execute")
                .state("execute.replan").callStack(List.of()).policyCounters(Map.of()).waiverRequests(List.of())
                .retryCounters(RetryCounters.empty()).activeJobs(Map.of()).activeTasks(Map.of()).createdAt(AT)
                .phaseEnteredAt(AT).updatedAt(AT).retained(Map.of()).replans(List.copyOf(numbered)).build();
    }

    @Nested
    @DisplayName("the answered tasks")
    class Answered {

        @ParameterizedTest(name = "{0} that ended {1}")
        @CsvSource({"REINTEGRATE_IN_PLAN, DONE", "REINTEGRATE_IN_PLAN, REENTERED",
                "SPLIT_CHANGE, REENTERED", "DEFER_TO_FOLLOW_UP_PLAN, DONE"})
        @DisplayName("are the tasks of a revision that ended with the plan going on")
        void revisionAnswers(Action action, Outcome outcome) {
            var status = withReplans(judged(FIRST + "," + SECOND, action, outcome));

            assertEquals(Set.of(FIRST, SECOND), status.infeasibleAnswers().revised(),
                    "every task of the key is answered");
        }

        @Test
        @DisplayName("of a re-entry at the outline are owed a successor, unless another re-planning answered them")
        void reentryAtTheOutlineOwesSuccessors() {
            var status = withReplans(judged(FIRST + "," + SECOND, Action.REINTEGRATE_IN_PLAN, Outcome.REAUTHOR),
                    judged(SECOND, Action.REINTEGRATE_IN_PLAN, Outcome.REENTERED));

            assertEquals(new InfeasibleAnswers(Set.of(SECOND), Set.of(FIRST)), status.infeasibleAnswers(),
                    "only the unanswered task is owed a successor");
        }

        @ParameterizedTest(name = "{0} that ended {1}")
        @CsvSource({"WAIT_FOR_PREREQUISITE, DONE", "WAIT_FOR_PREREQUISITE, REENTERED",
                "WAIT_FOR_PREREQUISITE, HAND_BACK", "REINTEGRATE_IN_PLAN, HAND_BACK",
                "REINTEGRATE_IN_PLAN, STEPPED_OUT", "HAND_BACK, HAND_BACK", "CONTINUE, DONE"})
        @DisplayName("hold no task of a wait, of a hand-back, or of an action without a revision")
        void othersAnswerNothing(Action action, Outcome outcome) {
            var status = withReplans(judged(FIRST, action, outcome));

            assertTrue(status.infeasibleAnswers().equals(InfeasibleAnswers.none()), "no infeasible task is answered");
        }

        @Test
        @DisplayName("hold no task of a re-planning that is still open")
        void openAnswersNothing() {
            var status = withReplans(judged(FIRST, Action.REINTEGRATE_IN_PLAN, null));

            assertTrue(status.infeasibleAnswers().equals(InfeasibleAnswers.none()), "an open re-planning answers nothing");
        }

        @Test
        @DisplayName("are those of the answering record when a wait for the same task came first")
        void laterRevisionAnswersAfterAWait() {
            var status = withReplans(judged(FIRST, Action.WAIT_FOR_PREREQUISITE, Outcome.DONE),
                    judged(FIRST, Action.REINTEGRATE_IN_PLAN, Outcome.REENTERED));

            assertEquals(Set.of(FIRST), status.infeasibleAnswers().revised(), "the second judgment answers the task");
        }
    }

    @Nested
    @DisplayName("the judgment of an infeasible trigger")
    class Judged {

        @ParameterizedTest(name = "{0} that ended {1}")
        @CsvSource({"REINTEGRATE_IN_PLAN, REENTERED", "HAND_BACK, HAND_BACK",
                "WAIT_FOR_PREREQUISITE, HAND_BACK", "WAIT_FOR_PREREQUISITE, STEPPED_OUT"})
        @DisplayName("stands for a record that ended with an answer or a hand-back")
        void stands(Action action, Outcome outcome) {
            var status = withReplans(judged(FIRST, action, outcome));

            assertAll(() -> assertTrue(status.infeasibleJudged(FIRST), "the judgment of the key stands"),
                    () -> assertFalse(status.infeasibleJudged(SECOND), "another key is not judged"));
        }

        @ParameterizedTest(name = "a wait that ended {0}")
        @CsvSource({"DONE", "REENTERED"})
        @DisplayName("does not stand for a wait the plan went on from: the trigger is judged once more")
        void waitedOutIsJudgedAgain(Outcome outcome) {
            var status = withReplans(judged(FIRST, Action.WAIT_FOR_PREREQUISITE, outcome));

            assertAll(() -> assertFalse(status.infeasibleJudged(FIRST), "the key is judged once more"),
                    () -> assertTrue(status.replanJudged(ReplanTrigger.Kind.INFEASIBLE, FIRST),
                            "the record still carries the trigger"));
        }

        @Test
        @DisplayName("does not stand for a re-entry at the outline: a task without a successor is judged again")
        void reentryIsJudgedAgain() {
            var status = withReplans(judged(FIRST, Action.REINTEGRATE_IN_PLAN, Outcome.REAUTHOR));

            assertFalse(status.infeasibleJudged(FIRST), "the key is judged once more");
        }

        @Test
        @DisplayName("stands while the wait is still open, and for a record of another kind never")
        void openWaitStands() {
            var merge = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.TASK).toBuilder()
                    .trigger(CoreGenerators.replanTriggers().next(ReplanTrigger.Kind.MERGE_CONFLICT).toBuilder()
                            .evidenceKey(SECOND).build())
                    .build();
            var status = withReplans(judged(FIRST, Action.WAIT_FOR_PREREQUISITE, null), merge);

            assertAll(() -> assertTrue(status.infeasibleJudged(FIRST), "an open wait holds the trigger back"),
                    () -> assertFalse(status.infeasibleJudged(SECOND), "another kind judges no such key"));
        }

        @Test
        @DisplayName("refuses a null key")
        void refusesNull() {
            var status = withReplans();

            assertThrows(NullPointerException.class, () -> status.infeasibleJudged(null),
                    "a null evidence key is refused");
        }
    }
}
