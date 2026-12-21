/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.TaskGraphValidator;

/**
 * The pure logic of the Phase 4 Q-Gate {@code plan.qgate} (State Catalogue § {@code plan.qgate}; Phase Workflows §
 * Q-Gate Validation Loop, the validator table's row "Task bundle checks (verification-command coverage, dependency
 * graph)", mechanical, blocking).
 * <p>
 * The mechanical checks over the persisted task bundle are the verification-command coverage (a task of an
 * implementing or testing profile carries at least one verification command and at least one criterion) and the
 * dependency graph ({@link TaskGraphValidator}). The verdict is {@value #BLOCKING} when a blocking finding of the
 * findings store is still pending or a mechanical check returned a finding, else {@value #CLEAN}. A mechanical
 * finding is returned as a value; its filing goes through {@code PLAN-CL-51}'s findings write seam where that has
 * landed, and is named {@value #NOT_FILED} here because the seam has not landed.
 *
 * @since 0.1
 */
@UtilityClass
public final class PlanQGateVerdict {

    /** The clean verdict of the Q-Gate. */
    public static final String CLEAN = "clean";

    /** The blocking verdict of the Q-Gate. */
    public static final String BLOCKING = "blocking";

    /** The rule id of the verification-command coverage check. */
    public static final String RULE_VERIFICATION_COVERAGE = "qgate.verification-coverage";

    /** The rule id of the dependency-graph check. */
    public static final String RULE_DEPENDENCY_GRAPH = "qgate.dependency-graph";

    /** The filing state while the {@code PLAN-CL-51} seam has not landed. */
    public static final String NOT_FILED = "not_filed";

    /**
     * A mechanical finding returned as a value.
     *
     * @param ruleId   the rule id of the mechanical check
     * @param taskId   the task it names, or {@code null} for the bundle-wide graph check
     * @param detail   what the check found
     * @param blocking whether the finding blocks the gate
     * @since 0.1
     */
    @Builder
    public record MechanicalFinding(String ruleId, @Nullable String taskId, String detail, boolean blocking) {

        /**
         * @throws NullPointerException if a required value is {@code null}
         */
        public MechanicalFinding {
            Objects.requireNonNull(ruleId, "ruleId");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * The Q-Gate result.
     *
     * @param verdict            {@value #CLEAN} or {@value #BLOCKING}
     * @param mechanicalFindings the findings of the mechanical checks, returned as values
     * @param filing             {@value #NOT_FILED} until the filing seam lands
     * @since 0.1
     */
    public record Result(String verdict, List<MechanicalFinding> mechanicalFindings, String filing) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Result {
            Objects.requireNonNull(verdict, "verdict");
            mechanicalFindings = List.copyOf(Objects.requireNonNull(mechanicalFindings, "mechanicalFindings"));
            Objects.requireNonNull(filing, "filing");
        }
    }

    /**
     * Runs the mechanical task-bundle checks and decides the verdict from the persisted findings alone (and the
     * mechanical findings, which block until filed).
     *
     * @param tasks    the persisted plan tasks
     * @param findings the persisted findings of the findings store
     * @return the verdict and the mechanical findings
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result evaluate(List<PlanTaskRecord> tasks, List<Finding> findings) {
        Objects.requireNonNull(tasks, "tasks");
        Objects.requireNonNull(findings, "findings");
        var mechanical = new ArrayList<MechanicalFinding>();
        for (var task : tasks) {
            Objects.requireNonNull(task, "task");
            if (requiresVerification(task) && !hasVerificationCoverage(task)) {
                mechanical.add(new MechanicalFinding(RULE_VERIFICATION_COVERAGE, task.taskId(),
                        "the task carries no verification command or no criterion", true));
            }
        }
        var graph = TaskGraphValidator.validate(tasks);
        if (graph instanceof TaskGraphValidator.Refused refused) {
            mechanical.add(new MechanicalFinding(RULE_DEPENDENCY_GRAPH, null, refused.message(), true));
        }
        var blocking = !mechanical.isEmpty() || findings.stream()
                .map(finding -> Objects.requireNonNull(finding, "finding"))
                .anyMatch(finding -> finding.blocking() && finding.resolution() == Resolution.PENDING);
        return new Result(blocking ? BLOCKING : CLEAN, mechanical, NOT_FILED);
    }

    private static boolean requiresVerification(PlanTaskRecord task) {
        return task.profile() == PlanTaskRecord.Profile.IMPLEMENTATION
                || task.profile() == PlanTaskRecord.Profile.MODULE_TESTING
                || task.profile() == PlanTaskRecord.Profile.INTEGRATION_TESTING;
    }

    private static boolean hasVerificationCoverage(PlanTaskRecord task) {
        var verification = task.verification();
        return verification != null && !verification.commands().isEmpty() && !verification.criteria().isEmpty();
    }
}
