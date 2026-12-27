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

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.workflow.ast.StateBehavior;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.plan.StateWaits.StateWait;

/**
 * The wait of a state by its behaviour, with the states of the state catalogue whose behaviour alone does not tell what
 * they wait for: a job that watches a pull request, a queue or another plan, or that runs several builds.
 *
 * @since 0.1
 */
@UtilityClass
class CatalogueWaits {

    /** The job states of the state catalogue whose wait has a reason the behaviour does not show. */
    static final Map<String, WaitReason> STATES = Map.ofEntries(
            Map.entry("finalize.concurrent-wait", WaitReason.CI),
            Map.entry("finalize.merge-evidence-wait", WaitReason.CI),
            Map.entry("remediation-ci.await-ci", WaitReason.CI),
            Map.entry("remediation-analysis.await-analysis", WaitReason.CI),
            Map.entry("remediation-review.await-review", WaitReason.REVIEW_BOT_WINDOW),
            Map.entry("finalize.review-window-wait", WaitReason.REVIEW_BOT_WINDOW),
            Map.entry("finalize.merge-queue-wait", WaitReason.MERGE_QUEUE),
            Map.entry("finalize.merge-lease", WaitReason.MERGE_MUTEX),
            Map.entry("replan.await-prerequisite", WaitReason.PREREQUISITE),
            Map.entry("execute.verify-sweep", WaitReason.BUILD),
            Map.entry("land.verify-sweep", WaitReason.BUILD),
            Map.entry("finalize.pre-push-quality-gate", WaitReason.BUILD));

    private static final Map<String, WaitReason> PRIMITIVE_GROUPS = Map.of(
            "build", WaitReason.BUILD,
            "git", WaitReason.GIT,
            "ci", WaitReason.CI);

    static StateWaits over(InstanceUnits units, Function<String, Optional<AwaitedEvent>> awaited) {
        Objects.requireNonNull(units, "units");
        Objects.requireNonNull(awaited, "awaited");
        var read = new HashMap<UnitKey, Optional<WorkflowDefinition>>();
        return entered -> {
            var unit = entered.callPath().isEmpty() ? null : entered.callPath().getLast();
            var node = entered.node();
            return read.computeIfAbsent(new UnitKey(entered.instanceVersion(), unit), wanted -> wanted.read(units))
                    .flatMap(definition -> Optional.ofNullable(definition.states().get(node)))
                    .map(state -> of(node, state.behavior(), awaited))
                    .orElse(StateWait.UNKNOWN);
        };
    }

    static StateWait of(String stateId, StateBehavior behavior, Function<String, Optional<AwaitedEvent>> awaited) {
        return switch (behavior) {
            case StateBehavior.InteractiveLinks _, StateBehavior.QuestionWait _ ->
                StateWait.forReason(WaitReason.OPERATOR_WAIT);
            case StateBehavior.ModelJob _ -> StateWait.forReason(WaitReason.MODEL_JOB);
            case StateBehavior.JobStep job -> ofJob(stateId, job, awaited);
            case StateBehavior.AutoStep _, StateBehavior.SubWorkflowCall _, StateBehavior.TerminalState _ ->
                StateWait.NONE;
        };
    }

    private static StateWait ofJob(String stateId, StateBehavior.JobStep job,
            Function<String, Optional<AwaitedEvent>> awaited) {
        var named = STATES.get(stateId);
        if (named != null) {
            // The catalogue names a build only for the composite states that run several of them.
            return named == WaitReason.BUILD ? StateWait.ofSeveralJobs(named) : StateWait.forReason(named);
        }
        if (job.composite()) {
            return awaited.apply(job.primitiveId()).map(CatalogueWaits::ofComposite).orElse(StateWait.UNKNOWN);
        }
        var group = PRIMITIVE_GROUPS.get(job.primitiveId().split("\\.", 2)[0]);
        return group == null ? StateWait.UNKNOWN : StateWait.forReason(group);
    }

    private static StateWait ofComposite(AwaitedEvent event) {
        return switch (event) {
            case NONE -> StateWait.NONE;
            case TIME -> StateWait.forReason(WaitReason.SERVER_RETRY);
            case OPERATOR_WAIVER, OPERATOR_ACT, QUESTION_ANSWER -> StateWait.forReason(WaitReason.OPERATOR_WAIT);
            case TASK_SETTLED, MODEL_SUBMIT -> StateWait.forReason(WaitReason.MODEL_JOB);
            case JOB_SETTLED -> StateWait.ofSeveralJobs(null);
            case EXTERNAL_STATE -> StateWait.UNKNOWN;
        };
    }

    /**
     * The unit a history line was written in.
     *
     * @param version the instance version
     * @param unit    the id of the called unit; {@code null} for the plan unit
     */
    private record UnitKey(int version, @Nullable String unit) {

        private Optional<WorkflowDefinition> read(InstanceUnits units) {
            var called = unit;
            return called == null ? units.planUnit(version)
                    : units.composedUnit(version, called).or(() -> units.subUnit(version, called));
        }
    }
}
