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

import static de.planmarshall.workflow.engine.ReplanFixtures.judgment;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ReplanRecord.Action;
import de.planmarshall.core.store.ReplanRecord.Change;
import de.planmarshall.core.store.ReplanRecord.Reentry;
import de.planmarshall.workflow.engine.ReplanActions.Defer;
import de.planmarshall.workflow.engine.ReplanActions.FollowUpPlan;
import de.planmarshall.workflow.engine.ReplanActions.HandBack;
import de.planmarshall.workflow.engine.ReplanActions.Judgment;
import de.planmarshall.workflow.engine.ReplanActions.Rebase;
import de.planmarshall.workflow.engine.ReplanActions.Reintegrate;
import de.planmarshall.workflow.engine.ReplanActions.RevisedDeliverable;
import de.planmarshall.workflow.engine.ReplanActions.Revision;
import de.planmarshall.workflow.engine.ReplanActions.Split;
import de.planmarshall.workflow.engine.ReplanActions.Submit;
import de.planmarshall.workflow.engine.ReplanActions.Wait;

/**
 * The six actions of a re-planning as values (PM-WF-17): what each carries, and the bounds of its rationale,
 * confidence and corrected decisions. The action names, the bounds and the prerequisite forms are the contract of
 * the closing link.
 */
@EnableGeneratorController
@DisplayName("ReplanActions")
class ReplanActionsTest {

    private static Revision revision() {
        var outline = ReplanFixtures.outline();
        return new Revision(List.of(ReplanFixtures.kept(outline, 1), ReplanFixtures.kept(outline, 2),
                ReplanFixtures.changed(outline, 3, Change.AMENDED)), List.of(), null);
    }

    private static List<FollowUpPlan> oneFollowUp() {
        return List.of(new FollowUpPlan("A follow-up plan", "What the follow-up delivers"));
    }

    @Nested
    @DisplayName("the six actions")
    class Actions {

        @Test
        @DisplayName("each names its action, and only the three with a revised outline carry a revision")
        void actionsAndRevisions() {
            List<Submit> submits = List.of(new Reintegrate(judgment(), revision(), Reentry.EXECUTE),
                    new Split(judgment(), revision(), oneFollowUp()), new Defer(judgment(), revision(), List.of()),
                    new Wait(judgment(), "pull_request:7", List.of()), new Rebase(judgment()),
                    new HandBack(judgment()));

            assertAll(
                    () -> assertEquals(List.of(Action.REINTEGRATE_IN_PLAN, Action.SPLIT_CHANGE,
                                    Action.DEFER_TO_FOLLOW_UP_PLAN, Action.WAIT_FOR_PREREQUISITE,
                                    Action.REBASE_AND_REVERIFY_ONLY, Action.HAND_BACK),
                            submits.stream().map(Submit::action).toList(), "each submit names its action"),
                    () -> assertEquals(List.of(true, true, true, false, false, false),
                            submits.stream().map(submit -> submit.revised().isPresent()).toList(),
                            "three actions carry a revision"),
                    () -> assertEquals(1, submits.get(1).followUps().size(), "a split names its follow-up"),
                    () -> assertTrue(submits.get(4).followUps().isEmpty(), "a rebase names no follow-up"));
        }

        @Test
        @DisplayName("a wait names its prerequisite's kind and reference")
        void waitKindAndReference() {
            var planId = "plan-" + Generators.letterStrings(4, 8).next();

            var wait = new Wait(judgment(), "plan:" + planId, List.of());

            assertAll(
                    () -> assertEquals("plan", wait.kind(), "the kind is the prefix"),
                    () -> assertEquals(planId, wait.reference(), "the reference is the plan id"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"pull_request:0", "pull_request:abc", "plan:", "follow_up:0", "branch:main",
                "pull_request"})
        @DisplayName("a wait refuses a prerequisite of no known form")
        void waitRefusesUnknownForm(String prerequisite) {
            var judgment = judgment();
            var followUps = List.<FollowUpPlan>of();

            assertThrows(IllegalArgumentException.class, () -> new Wait(judgment, prerequisite, followUps),
                    "the prerequisite form is refused");
        }

        @Test
        @DisplayName("a wait refuses a follow-up index its submit does not carry; the carried one is taken")
        void waitRefusesMissingFollowUp() {
            var judgment = judgment();
            var followUps = oneFollowUp();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Wait(judgment, "follow_up:2", followUps),
                            "an index beyond the follow-ups is refused"),
                    () -> assertEquals("1", new Wait(judgment, "follow_up:1", followUps).reference(),
                            "the carried follow-up is taken"));
        }
    }

    @Nested
    @DisplayName("a follow-up plan")
    class FollowUps {

        @Test
        @DisplayName("takes a title of 1 to 200 and a scope of 1 to 2000 characters, as the follow-up record does")
        void bounds() {
            var title = "t".repeat(200);
            var scope = "s".repeat(2000);

            assertAll(
                    () -> assertEquals(title, new FollowUpPlan(title, scope).title(), "the longest values are taken"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new FollowUpPlan(title + "t", scope),
                            "a longer title is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new FollowUpPlan(title, scope + "s"),
                            "a longer scope is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new FollowUpPlan(" ", scope),
                            "a blank title is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new FollowUpPlan(title, ""),
                            "an empty scope is refused"));
        }
    }

    @Nested
    @DisplayName("the judgment of an action")
    class Judgments {

        @Test
        @DisplayName("takes a rationale of 1 to 2000 characters and refuses a blank or longer one")
        void rationaleBounds() {
            var longest = "r".repeat(ReplanActions.MAX_RATIONALE);
            var corrects = List.<String>of();

            assertAll(
                    () -> assertEquals(longest, new Judgment(longest, 50, corrects).rationale(),
                            "the longest rationale is taken"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Judgment(longest + "r", 50, corrects), "a longer rationale is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Judgment("  ", 50, corrects),
                            "a blank rationale is refused"));
        }

        @ParameterizedTest(name = "confidence {0}")
        @ValueSource(ints = {-1, 101})
        @DisplayName("refuses a confidence outside 0 to 100")
        void confidenceBounds(int confidence) {
            var corrects = List.<String>of();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Judgment("a rationale", confidence, corrects),
                            "a confidence beyond the bounds is refused"),
                    () -> assertEquals(100, new Judgment("a rationale", 100, corrects).confidence(),
                            "the upper bound is taken"),
                    () -> assertEquals(0, new Judgment("a rationale", 0, corrects).confidence(),
                            "the lower bound is taken"));
        }

        @Test
        @DisplayName("takes at most ten corrected decisions, each a decision id named once")
        void correctsBounds() {
            var ten = new ArrayList<String>();
            for (var number = 1; number <= ReplanActions.MAX_CORRECTS; number++) {
                ten.add("D-%04d".formatted(number));
            }
            var eleven = new ArrayList<>(ten);
            eleven.add("D-0011");
            var twice = List.of("D-0001", "D-0001");
            var otherKind = List.of("RP-1");

            assertAll(
                    () -> assertEquals(ten, new Judgment("a rationale", 50, ten).corrects(),
                            "ten corrected decisions are taken"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Judgment("a rationale", 50, eleven), "an eleventh decision is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Judgment("a rationale", 50, twice),
                            "a decision named twice is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Judgment("a rationale", 50, otherKind),
                            "an id of another kind is refused"));
        }
    }

    @Nested
    @DisplayName("a new task that replaces an infeasible one")
    class Replacement {

        @Test
        @DisplayName("names the task it replaces and does not depend on it")
        void replacesNamesATaskItDoesNotDependOn() {
            var blank = ReplanFixtures.newTask("again", 1).toBuilder().replaces(" ");
            // The task id has the grammar of the task record.
            var dependent = ReplanFixtures.newTask("again", 1, "TASK-001").toBuilder().replaces("TASK-001");

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, blank::build,
                            "a blank replaced task is refused"),
                    () -> assertThrows(IllegalArgumentException.class, dependent::build,
                            "a task cannot depend on what it replaces"),
                    () -> assertEquals("TASK-001", ReplanFixtures.newTask("again", 1).toBuilder()
                            .replaces("TASK-001").build().replaces(), "the replaced task is carried"));
        }
    }

    @Nested
    @DisplayName("a revised deliverable")
    class Deliverables {

        @Test
        @DisplayName("an amended or new deliverable carries its outline fields under its own number")
        void revisedCarriesFields() {
            var fields = ReplanFixtures.deliverable(4, List.of(), "AC-3");

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new RevisedDeliverable(4, Change.NEW, "Deliverable four", null),
                            "a new deliverable needs its fields"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new RevisedDeliverable(5, Change.AMENDED, "Deliverable five", fields),
                            "fields of another number are refused"),
                    () -> assertEquals("D4", new RevisedDeliverable(4, Change.NEW, "Deliverable four", fields)
                            .deliverableId(), "the id is the number with its prefix"));
        }
    }
}
