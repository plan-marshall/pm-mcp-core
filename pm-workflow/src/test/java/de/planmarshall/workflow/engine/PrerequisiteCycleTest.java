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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.engine.PrerequisiteCycle.RunningPlan;

/**
 * The guard that keeps a wait for a prerequisite from closing a cycle (PM-WF-17): a two-plan, a three-plan and a
 * pull-request cycle found with their plans, and the chain without a cycle let through. The prerequisite forms
 * {@code plan:<id>} and {@code pull_request:<number>} are the contract of the action.
 */
@EnableGeneratorController
@DisplayName("PrerequisiteCycle")
class PrerequisiteCycleTest {

    private static String plan(String name) {
        return name + "-" + Generators.letterStrings(4, 8).next().toLowerCase(Locale.ROOT);
    }

    private static RunningPlan submitting(String planId) {
        return new RunningPlan(planId, null, List.of());
    }

    @Test
    @DisplayName("finds the cycle of two plans waiting on each other")
    void twoPlanCycle() {
        var first = plan("first");
        var second = plan("second");

        var cycle = PrerequisiteCycle.find(submitting(first), "plan:" + second,
                List.of(new RunningPlan(first, null, List.of()),
                        new RunningPlan(second, null, List.of("plan:" + first))));

        assertEquals(List.of(first, second), cycle.orElseThrow().plans(), "both plans of the cycle are named");
    }

    @Test
    @DisplayName("finds the cycle through a third plan's prerequisite")
    void threePlanCycle() {
        var first = plan("first");
        var second = plan("second");
        var third = plan("third");

        var cycle = PrerequisiteCycle.find(submitting(first), "plan:" + second,
                List.of(new RunningPlan(second, null, List.of("plan:" + third)),
                        new RunningPlan(third, null, List.of("plan:" + first))));

        assertAll(
                () -> assertEquals(List.of(first, second, third), cycle.orElseThrow().plans(),
                        "the three plans of the cycle are named in order"),
                () -> assertEquals("%s -> %s -> %s -> %s".formatted(first, second, third, first),
                        cycle.orElseThrow().detail(), "the detail closes the cycle"));
    }

    @Test
    @DisplayName("counts a pull request that is the recorded pull request of a running plan as that plan")
    void pullRequestCycle() {
        var first = plan("first");
        var second = plan("second");
        var number = Generators.integers(1, 9999).next();

        var cycle = PrerequisiteCycle.find(submitting(first), "pull_request:" + number,
                List.of(new RunningPlan(second, number, List.of("plan:" + first))));

        assertEquals(List.of(first, second), cycle.orElseThrow().plans(),
                "the plan behind the pull request is named");
    }

    @Test
    @DisplayName("finds the cycle when the waiting plan is reached by its own recorded pull request")
    void cycleThroughOwnPullRequest() {
        var first = plan("first");
        var second = plan("second");
        var number = Generators.integers(1, 9999).next();

        var cycle = PrerequisiteCycle.find(submitting(first), "plan:" + second,
                List.of(new RunningPlan(first, number, List.of()),
                        new RunningPlan(second, null, List.of("pull_request:" + number))));

        assertEquals(List.of(first, second), cycle.orElseThrow().plans(), "the cycle through its pull request");
    }

    @Test
    @DisplayName("finds the cycle through the submitting plan's own pull request when the list does not hold the plan")
    void cycleThroughOwnPullRequestOfAnUnlistedPlan() {
        var first = plan("first");
        var second = plan("second");
        var own = Generators.integers(1, 4999).next();
        var other = Generators.integers(5000, 9999).next();

        var cycle = PrerequisiteCycle.find(new RunningPlan(first, own, List.of()), "pull_request:" + other,
                List.of(new RunningPlan(second, other, List.of("pull_request:" + own))));

        assertEquals(List.of(first, second), cycle.orElseThrow().plans(), "the cycle closes at its pull request");
    }

    @Test
    @DisplayName("matched control: a wait on a pull request that is not the submitting plan's own closes no cycle")
    void foreignPullRequestIsNoCycle() {
        var first = plan("first");
        var second = plan("second");
        var own = Generators.integers(1, 2999).next();
        var other = Generators.integers(3000, 5999).next();
        var foreign = Generators.integers(6000, 9999).next();

        var cycle = PrerequisiteCycle.find(new RunningPlan(first, own, List.of()), "pull_request:" + other,
                List.of(new RunningPlan(second, other, List.of("pull_request:" + foreign))));

        assertTrue(cycle.isEmpty(), "a foreign pull request closes no cycle");
    }

    @Test
    @DisplayName("lets a chain without a cycle through: each plan waits on the next, the last on nothing")
    void chainWithoutCycle() {
        var first = plan("first");
        var second = plan("second");
        var third = plan("third");
        var number = Generators.integers(1, 9999).next();
        var running = List.of(new RunningPlan(second, null, List.of("plan:" + third)),
                new RunningPlan(third, null, List.of("pull_request:" + number)));

        assertAll(
                () -> assertTrue(PrerequisiteCycle.find(submitting(first), "plan:" + second, running).isEmpty(),
                        "a chain that ends is no cycle"),
                () -> assertTrue(PrerequisiteCycle.find(submitting(first), "pull_request:" + number, running).isEmpty(),
                        "a pull request of no running plan waits on nothing"),
                () -> assertTrue(PrerequisiteCycle.find(submitting(first), "follow_up:1", running).isEmpty(),
                        "a follow-up of the submit waits on nothing"));
    }

    @Test
    @DisplayName("is not misled by a cycle among other plans that does not reach the submitting plan")
    void foreignCycleIsNotThisPlans() {
        var first = plan("first");
        var second = plan("second");
        var third = plan("third");

        var cycle = PrerequisiteCycle.find(submitting(first), "plan:" + second,
                List.of(new RunningPlan(second, null, List.of("plan:" + third)),
                        new RunningPlan(third, null, List.of("plan:" + second))));

        assertTrue(cycle.isEmpty(), "a foreign cycle does not name the submitting plan");
    }
}
