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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The guard that keeps a wait for a prerequisite from closing a cycle (PM-WF-17): a plan may wait for a prerequisite
 * only when that prerequisite does not wait, directly or through its own prerequisites, on the plan itself, so no two
 * plans hold each other until both waits expire.
 * <p>
 * The check is a pure walk over the waits of the project's running plans, handed in as values: a plan waits on
 * {@code plan:<plan_id>} or on {@code pull_request:<number>}, and a pull request that is the recorded pull request of
 * a running plan counts as that plan, and the recorded pull request of the submitting plan as the submitting plan,
 * whether or not the list holds it. A prerequisite no running plan stands behind (a pull request of nobody, a
 * follow-up of the submit) waits on nothing and closes no cycle.
 *
 * @since 0.1
 */
@UtilityClass
public class PrerequisiteCycle {

    /** The reason a submit is rejected with when its prerequisite closes a cycle. */
    public static final String PREREQUISITE_CYCLE = "prerequisite_cycle";

    private static final String PLAN = "plan:";

    private static final String PULL_REQUEST = "pull_request:";

    /**
     * One running plan of the project as the check reads it.
     *
     * @param planId      the plan
     * @param pullRequest the number of its recorded pull request; may be {@code null}
     * @param waitsOn     the prerequisites it waits for now, each {@code plan:<plan_id>} or
     *                    {@code pull_request:<number>}
     */
    public record RunningPlan(String planId, @Nullable Integer pullRequest, List<String> waitsOn) {

        /**
         * @throws NullPointerException if the plan id or the list is {@code null}
         */
        public RunningPlan {
            Objects.requireNonNull(planId, "planId");
            waitsOn = List.copyOf(waitsOn);
        }
    }

    /**
     * A cycle of waits.
     *
     * @param plans the plans of the cycle in the order of their waits, starting with the submitting plan
     */
    public record Cycle(List<String> plans) {

        /**
         * Copies the plans.
         */
        public Cycle {
            plans = List.copyOf(plans);
        }

        /** @return the plans of the cycle as the detail of the rejection names them */
        public String detail() {
            return String.join(" -> ", plans) + " -> " + plans.getFirst();
        }
    }

    /**
     * Finds the cycle a wait of the submitting plan would close.
     *
     * @param submitting   the plan that submits the wait, with its recorded pull request: the walk counts a wait on
     *                     that pull request as a wait on the submitting plan, also when the list of running plans
     *                     does not hold the plan; its own waits are not read
     * @param prerequisite the prerequisite it wants to wait for
     * @param running      the running plans of the project with their waits
     * @return the cycle, empty when the wait closes none
     */
    public static Optional<Cycle> find(RunningPlan submitting, String prerequisite, List<RunningPlan> running) {
        Objects.requireNonNull(submitting, "submitting");
        Objects.requireNonNull(prerequisite, "prerequisite");
        Objects.requireNonNull(running, "running");
        var path = new ArrayList<String>();
        path.add(submitting.planId());
        return walk(submitting, prerequisite, running, path, new HashSet<>()) ? Optional.of(new Cycle(path))
                : Optional.empty();
    }

    private static boolean walk(RunningPlan submitting, String prerequisite, List<RunningPlan> running,
            List<String> path, Set<String> visited) {
        if (prerequisite.equals(PLAN + submitting.planId())
                || submitting.pullRequest() != null && prerequisite.equals(PULL_REQUEST + submitting.pullRequest())) {
            return true;
        }
        var behind = planBehind(prerequisite, running);
        if (behind.isEmpty()) {
            return false;
        }
        var plan = behind.get();
        if (plan.planId().equals(submitting.planId())) {
            return true;
        }
        if (!visited.add(plan.planId())) {
            return false;
        }
        path.add(plan.planId());
        for (var next : plan.waitsOn()) {
            if (walk(submitting, next, running, path, visited)) {
                return true;
            }
        }
        path.removeLast();
        return false;
    }

    private static Optional<RunningPlan> planBehind(String prerequisite, List<RunningPlan> running) {
        if (prerequisite.startsWith(PLAN)) {
            var planId = prerequisite.substring(PLAN.length());
            return running.stream().filter(plan -> plan.planId().equals(planId)).findFirst();
        }
        if (prerequisite.startsWith(PULL_REQUEST)) {
            var number = prerequisite.substring(PULL_REQUEST.length());
            return running.stream()
                    .filter(plan -> plan.pullRequest() != null && number.equals(plan.pullRequest().toString()))
                    .findFirst();
        }
        return Optional.empty();
    }
}
