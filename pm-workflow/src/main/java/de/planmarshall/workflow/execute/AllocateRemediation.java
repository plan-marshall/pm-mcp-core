/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.store.FailureEnvelope;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskWriter;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.TaskGraphValidator;
import de.planmarshall.workflow.engine.RemediationAction;
import de.planmarshall.workflow.engine.RemediationChoice;
import de.planmarshall.workflow.envelope.EnvelopeAllocator;
import de.planmarshall.workflow.envelope.EnvelopeReturn;
import de.planmarshall.workflow.envelope.SizeTokenTable;
import de.planmarshall.workflow.envelope.TaskCostEstimator;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/**
 * The primitive {@value #PRIMITIVE_ID} of {@code execute.allocate-remediation}: the fix tasks of a build remediation
 * and the one fresh envelope they run in, written in the caller's locked transaction (Workflow DSL § Budget-Bounded
 * Iterations).
 * <p>
 * The gathered failures and the remedy are values of the remediation unit; nothing is gathered or decided here. The
 * failures are grouped by class and kind, in the order they were gathered, and each group is one task. The tasks form
 * one chain of one deliverable, because the plan commits at the end of each deliverable's chain: a second chain would
 * commit after the first commit's router has cleared the cause. A step names a failure by its id and place and never
 * repeats its message, which is untrusted text the worker reads as evidence and not as an instruction.
 * <p>
 * Completed tasks are read and never written. The status is not touched, so {@code remediation_cause} stays set and
 * {@link RouteCommitCause} routes the fix commit by it. The primitive knows no phase; the finalize state of the same
 * name calls it too.
 *
 * @since 0.1
 */
@UtilityClass
public class AllocateRemediation {

    /** The id of the Phase 5 state. */
    public static final String STATE_ID = "execute.allocate-remediation";

    /** The id of the primitive. */
    public static final String PRIMITIVE_ID = "plan.allocate-remediation-tasks";

    /** The outcome of an allocation; it continues at {@code execute.envelope-ready}. */
    public static final String ALLOCATED = "allocated";

    private static final CuiLogger LOGGER = new CuiLogger(AllocateRemediation.class);

    /**
     * What the allocation reads beside the plan's tasks.
     *
     * @param deliverableId the deliverable whose chain the fix tasks extend; for a failure that belongs to none, as a
     *                      red sweep, the one the caller names to carry the fix
     * @param failures      the gathered failures, at least one
     * @param choice        the accepted remedy of the unit, a {@code fix} or a {@code loop_back} with its summary
     * @param skills        the skills the fix tasks require
     * @param commands      the verification commands of the fix tasks
     * @param costs         the size-to-token table that stamps their cost
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Input(String deliverableId, List<FailureEnvelope> failures, RemediationChoice.Accepted choice,
    List<String> skills, List<String> commands, SizeTokenTable costs) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if no failure is given or the remedy asks for no fix
         */
        public Input {
            Objects.requireNonNull(deliverableId, "deliverableId");
            failures = List.copyOf(Objects.requireNonNull(failures, "failures"));
            Objects.requireNonNull(choice, "choice");
            skills = List.copyOf(Objects.requireNonNull(skills, "skills"));
            commands = List.copyOf(Objects.requireNonNull(commands, "commands"));
            Objects.requireNonNull(costs, "costs");
            if (failures.isEmpty()) {
                throw new IllegalArgumentException("A remediation is allocated from at least one gathered failure");
            }
            if (choice.action() != RemediationAction.FIX && choice.action() != RemediationAction.LOOP_BACK) {
                throw new IllegalArgumentException(
                        "The remedy asks for no fix: " + choice.action().wireName());
            }
        }
    }

    /** The end of the primitive. */
    public sealed interface Result {
    }

    /**
     * The tasks were staged; the outcome is {@value AllocateRemediation#ALLOCATED}.
     *
     * @param tasks      the fix tasks, in the order they run
     * @param envelopeId the fresh envelope every one of them is in
     */
    public record Allocated(List<PlanTaskRecord> tasks, String envelopeId) implements Result {

        /** @throws NullPointerException if a component is {@code null} */
        public Allocated {
            tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
            Objects.requireNonNull(envelopeId, "envelopeId");
        }
    }

    /**
     * The graph check refused the plan with the fix tasks in it, and nothing was staged.
     *
     * @param detail  the code of the graph check
     * @param message what it found
     */
    public record Refused(String detail, String message) implements Result {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(detail, "detail");
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * Allocates the fix tasks and their envelope in the transaction of the caller.
     *
     * @param scope       the plan scope
     * @param transaction the open transaction of the plan scope
     * @param existing    every task of the plan, as read under the scope lock the transaction holds
     * @param input       the failures and the remedy
     * @return the allocation, or the refusal of the graph check
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if a value breaks the grammar of a task record
     */
    public static Result allocate(JournalScope scope, ScopeTransaction transaction, List<PlanTaskRecord> existing,
            Input input) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(existing, "existing");
        Objects.requireNonNull(input, "input");
        if (TaskGraphValidator.validate(existing) instanceof TaskGraphValidator.Refused refused) {
            return new Refused(refused.detail(), refused.message());
        }
        var envelopeId = EnvelopeAllocator.nextEnvelopeId(existing);
        var tasks = tasks(existing, input, envelopeId);
        if (PlanTaskWriter.writeBatch(transaction, existing, tasks) instanceof TaskGraphValidator.Refused refused) {
            return new Refused(refused.detail(), refused.message());
        }
        LOGGER.info(WorkflowLogMessages.INFO.REMEDIATION_ALLOCATED, tasks.size(), envelopeId,
                scope.scopeId());
        return new Allocated(tasks, envelopeId);
    }

    private static List<PlanTaskRecord> tasks(List<PlanTaskRecord> existing, Input input, String envelopeId) {
        var groups = new LinkedHashMap<String, List<FailureEnvelope>>();
        for (var failure : input.failures()) {
            groups.computeIfAbsent(failure.failureClass().wireName() + "/" + failure.kind(), _ -> new ArrayList<>())
                    .add(failure);
        }
        var number = existing.stream().mapToInt(task -> Integer.parseInt(task.taskId().substring("TASK-".length())))
                .max().orElse(0);
        var previous = completedTail(existing, input.deliverableId());
        var tasks = new ArrayList<PlanTaskRecord>();
        for (var group : groups.values()) {
            var task = task("TASK-%03d".formatted(++number), previous, group, input, envelopeId);
            tasks.add(task);
            previous = List.of(task.taskId());
        }
        return tasks;
    }

    /** The completed last task of the deliverable's chain, which the first fix task follows; empty when it has none. */
    private static List<String> completedTail(List<PlanTaskRecord> existing, String deliverableId) {
        var tails = EnvelopeReturn.chainTails(PlanTaskRecord.topologicalOrder(existing));
        return existing.stream().filter(task -> task.deliverableId().equals(deliverableId))
                .filter(task -> task.status() == Status.COMPLETED && tails.contains(task.taskId()))
                .map(PlanTaskRecord::taskId).toList();
    }

    private static PlanTaskRecord task(String taskId, List<String> dependsOn, List<FailureEnvelope> failures,
            Input input, String envelopeId) {
        var profile = PlanTaskRecord.Profile.IMPLEMENTATION;
        var files = failures.stream().map(FailureEnvelope::file).filter(Objects::nonNull).distinct().toList();
        var steps = new ArrayList<PlanTaskRecord.Step>();
        for (var failure : failures) {
            steps.add(PlanTaskRecord.Step.builder().stepNumber(steps.size() + 1).description(step(failure))
                    .status(PlanTaskRecord.StepStatus.PENDING).build());
        }
        var estimate = TaskCostEstimator.estimate(TaskCostEstimator.TaskSignals.builder().steps(steps.size())
                .profile(profile.wireName()).skills(input.skills().size()).files(files.size()).build(), input.costs());
        var criterion = "The failures %s are not reported again".formatted(
                String.join(", ", failures.stream().map(FailureEnvelope::failureId).toList()));
        return PlanTaskRecord.builder().taskId(taskId).deliverableId(input.deliverableId())
                .title(input.choice().detail()).profile(profile).status(Status.PENDING).dependsOn(dependsOn)
                .derivationDependsOn(List.of()).skills(input.skills()).targetFiles(files)
                .costSize(PlanTaskRecord.CostSize.valueOf(estimate.costSize().name()))
                .predictedCostTokens(estimate.predictedCostTokens())
                .predictedCostBasis(estimate.basis() == SizeTokenTable.Basis.CALIBRATED
                        ? PlanTaskRecord.PredictedCostBasis.CALIBRATED : PlanTaskRecord.PredictedCostBasis.UNCALIBRATED)
                .verification(new PlanTaskRecord.Verification(input.commands(), List.of(criterion), false))
                .steps(steps).envelopeId(envelopeId).build();
    }

    private static String step(FailureEnvelope failure) {
        var file = failure.file();
        if (file == null) {
            return "Fix the failure %s (%s)".formatted(failure.failureId(), failure.kind());
        }
        var place = failure.line() == null ? file : file + ":" + failure.line();
        return "Fix the failure %s (%s) at %s".formatted(failure.failureId(), failure.kind(), place);
    }
}
