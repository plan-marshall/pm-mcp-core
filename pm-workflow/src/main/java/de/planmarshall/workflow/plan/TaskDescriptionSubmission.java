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
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.CostSize;
import de.planmarshall.core.store.PlanTaskRecord.PredictedCostBasis;
import de.planmarshall.core.store.TaskGraphValidator;
import de.planmarshall.workflow.envelope.SizeTokenTable;
import de.planmarshall.workflow.envelope.TaskCostEstimator;
import de.planmarshall.workflow.verify.DeclarationBounds;

/**
 * The pure logic of the Phase 4 states {@code plan.order-tasks} and {@code plan.describe-tasks} (State Catalogue §
 * {@code plan.order-tasks}, {@code plan.describe-tasks}; Phase Workflows § Deterministic Task Derivation).
 * <p>
 * {@link #orderTasks(List, String)} records the order of every deliverable's implementing and testing tasks in the
 * bound method variant and prunes the other variant with {@code plan_default}. {@link #describe} accepts the task
 * descriptions ({@code description}, {@code steps}, {@code target_files}, {@code depends_on}) only in the recorded
 * order and only for the tasks the derivation created, requires every derivation dependency (the method-order
 * predecessor and cross-deliverable prerequisite) to be kept while admitting additional task-owned dependencies, keeps
 * that derivation-owned set in {@code derivationDependsOn}, re-checks the graph through {@link TaskGraphValidator},
 * stamps the cost size, the predicted tokens and their basis from {@link TaskCostEstimator} into the task record and
 * answers the outcome {@code described}.
 * <p>
 * The seam where {@code PLAN-CL-44} Deliverable 3 adds the second {@code derive-verification} over the declared paths
 * plus the {@code target_files} and the envelope packing is the named step {@link #verifyAndPack(List)}; it is empty
 * here. The composition of the instance version of the event {@code plan} is <em>not built</em> here: the existing
 * {@link PlanInstanceComposer} takes a {@link CompositionRequest} without the task list, so the call is named as not
 * built until the composer takes the tasks.
 *
 * @since 0.1
 */
@UtilityClass
public final class TaskDescriptionSubmission {

    /** The outcome of an accepted description submission. */
    public static final String DESCRIBED = "described";

    /** The detail of a refused submission whose link arguments or task order do not fit. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    private static final String TASKS = "tasks";

    /**
     * One submitted task description of the {@code plan.describe-tasks} task.
     *
     * @param taskId      the id of a task the derivation created
     * @param description the task description, copied into the record's title
     * @param steps       the task's steps, at least one
     * @param targetFiles the task's target files
     * @param dependsOn   the task's dependencies, as submitted
     * @since 0.1
     */
    @Builder
    public record Submission(String taskId, String description, List<PlanTaskRecord.Step> steps,
    List<String> targetFiles, List<String> dependsOn) {

        /**
         * @throws NullPointerException     if a value is {@code null}
         * @throws IllegalArgumentException if the description is blank or the steps are empty
         */
        public Submission {
            Objects.requireNonNull(taskId, "taskId");
            Objects.requireNonNull(description, "description");
            Objects.requireNonNull(steps, "steps");
            Objects.requireNonNull(targetFiles, "targetFiles");
            Objects.requireNonNull(dependsOn, "dependsOn");
            if (description.isBlank()) {
                throw new IllegalArgumentException("The task description must not be blank");
            }
            steps = List.copyOf(steps);
            if (steps.isEmpty()) {
                throw new IllegalArgumentException("A task carries at least one step");
            }
            targetFiles = List.copyOf(targetFiles);
            dependsOn = List.copyOf(dependsOn);
        }
    }

    /**
     * The recorded order of the derived tasks and the pruned method variant.
     *
     * @param boundVariant the bound method variant
     * @param tasks        the derived tasks in the recorded order
     * @param order        the task ids in the recorded order
     * @param pruned       the other method variant, pruned with {@code plan_default}
     * @since 0.1
     */
    @Builder
    public record TaskOrder(String boundVariant, List<PlanTaskRecord> tasks, List<String> order,
    List<PrunedElement> pruned) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public TaskOrder {
            Objects.requireNonNull(boundVariant, "boundVariant");
            tasks = List.copyOf(Objects.requireNonNull(tasks, TASKS));
            order = List.copyOf(Objects.requireNonNull(order, "order"));
            pruned = List.copyOf(Objects.requireNonNull(pruned, "pruned"));
        }
    }

    /** The result of a description submission. */
    public sealed interface Result permits Described, Refused {
    }

    /**
     * The accepted submission with the stamped tasks, in the recorded order.
     *
     * @param tasks   the described tasks
     * @param outcome {@value #DESCRIBED}
     * @since 0.1
     */
    public record Described(List<PlanTaskRecord> tasks, String outcome) implements Result {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Described {
            tasks = List.copyOf(Objects.requireNonNull(tasks, TASKS));
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /**
     * A refused submission.
     *
     * @param detail  {@value #INVALID_LINK_ARGS} or the graph refusal detail
     * @param message the refusal sentence
     * @since 0.1
     */
    public record Refused(String detail, String message) implements Result {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Refused {
            Objects.requireNonNull(detail, "detail");
            Objects.requireNonNull(message, "message");
        }
    }

    /**
     * Records the order of each deliverable's tasks in the bound method variant and prunes the other variant.
     *
     * @param derivedTasks        the tasks the derivation created
     * @param boundMethodVariant  {@value DeclarationBounds#METHOD_TEST_FIRST} or
     *                            {@value DeclarationBounds#METHOD_TESTS_AFTER}
     * @return the recorded order
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the method variant is unknown
     */
    public static TaskOrder orderTasks(List<PlanTaskRecord> derivedTasks, String boundMethodVariant) {
        Objects.requireNonNull(derivedTasks, "derivedTasks");
        Objects.requireNonNull(boundMethodVariant, "boundMethodVariant");
        var testingFirst = switch (boundMethodVariant) {
            case DeclarationBounds.METHOD_TEST_FIRST -> true;
            case DeclarationBounds.METHOD_TESTS_AFTER -> false;
            default -> throw new IllegalArgumentException("Not a method variant: " + boundMethodVariant);
        };
        var byDeliverable = new LinkedHashMap<String, List<PlanTaskRecord>>();
        for (var task : derivedTasks) {
            byDeliverable.computeIfAbsent(task.deliverableId(), _ -> new ArrayList<>()).add(task);
        }
        var ordered = new ArrayList<PlanTaskRecord>();
        for (var tasks : byDeliverable.values()) {
            ordered.addAll(orderDeliverable(tasks, testingFirst));
        }
        var other = testingFirst ? DeclarationBounds.METHOD_TESTS_AFTER : DeclarationBounds.METHOD_TEST_FIRST;
        var pruned = List.of(PrunedElement.builder()
                .element(PrunedElement.Kind.CALL)
                .id("plan.order-tasks/" + other)
                .reason(PruneReason.PLAN_DEFAULT)
                .sourceFact("method")
                .build());
        return new TaskOrder(boundMethodVariant, ordered,
                ordered.stream().map(PlanTaskRecord::taskId).toList(), pruned);
    }

    private static List<PlanTaskRecord> orderDeliverable(List<PlanTaskRecord> tasks, boolean testingFirst) {
        var byProfile = new EnumMap<PlanTaskRecord.Profile, PlanTaskRecord>(PlanTaskRecord.Profile.class);
        for (var task : tasks) {
            byProfile.putIfAbsent(task.profile(), task);
        }
        var implementation = byProfile.get(PlanTaskRecord.Profile.IMPLEMENTATION);
        var moduleTesting = byProfile.get(PlanTaskRecord.Profile.MODULE_TESTING);
        var verification = byProfile.get(PlanTaskRecord.Profile.VERIFICATION);
        var ordered = new ArrayList<PlanTaskRecord>();
        ordered.addAll(testingOrder(implementation, moduleTesting, testingFirst));
        for (var task : tasks) {
            if (task != implementation && task != moduleTesting && task != verification) {
                ordered.add(task);
            }
        }
        if (verification != null) {
            ordered.add(verification);
        }
        return ordered;
    }

    private static List<PlanTaskRecord> testingOrder(@Nullable PlanTaskRecord implementation,
            @Nullable PlanTaskRecord moduleTesting, boolean testingFirst) {
        var ordered = new ArrayList<PlanTaskRecord>();
        if (testingFirst) {
            addIfPresent(ordered, moduleTesting);
            addIfPresent(ordered, implementation);
        } else {
            addIfPresent(ordered, implementation);
            addIfPresent(ordered, moduleTesting);
        }
        return ordered;
    }

    private static void addIfPresent(List<PlanTaskRecord> ordered, @Nullable PlanTaskRecord task) {
        if (task != null) {
            ordered.add(task);
        }
    }

    /**
     * Accepts the task descriptions in the recorded order, re-checks the graph and stamps the cost sizing.
     *
     * @param derivedTasks the tasks the derivation created
     * @param order        the recorded task order
     * @param submissions  the submitted descriptions, one per task in the recorded order
     * @param table        the size-to-token table
     * @return the described tasks or the refusal
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Result describe(List<PlanTaskRecord> derivedTasks, TaskOrder order, List<Submission> submissions,
            SizeTokenTable table) {
        Objects.requireNonNull(derivedTasks, "derivedTasks");
        Objects.requireNonNull(order, "order");
        Objects.requireNonNull(submissions, "submissions");
        Objects.requireNonNull(table, "table");
        var knownIds = new LinkedHashSet<String>();
        var taskFailure = collectKnownIds(derivedTasks, knownIds);
        if (taskFailure.isPresent()) {
            return taskFailure.get();
        }
        var submissionFailure = validateSubmissions(order, knownIds, submissions);
        if (submissionFailure.isPresent()) {
            return submissionFailure.get();
        }
        var byId = new LinkedHashMap<String, PlanTaskRecord>();
        derivedTasks.forEach(task -> byId.put(task.taskId(), task));
        var described = new ArrayList<PlanTaskRecord>();
        for (var submission : submissions) {
            var orderFailure = checkRequiredDependencies(byId, submission);
            if (orderFailure.isPresent()) {
                return orderFailure.get();
            }
            described.add(stamped(byId.get(submission.taskId()), submission, table));
        }
        var graph = TaskGraphValidator.validate(described);
        if (graph instanceof TaskGraphValidator.Refused refused) {
            return new Refused(refused.detail(), refused.message());
        }
        return new Described(verifyAndPack(described), DESCRIBED);
    }

    private static Optional<Result> collectKnownIds(List<PlanTaskRecord> derivedTasks,
            LinkedHashSet<String> knownIds) {
        for (var task : derivedTasks) {
            Objects.requireNonNull(task, "task");
            if (!knownIds.add(task.taskId())) {
                return Optional.of(new Refused(INVALID_LINK_ARGS,
                        "the derived tasks repeat task '%s'".formatted(task.taskId())));
            }
        }
        return Optional.empty();
    }

    private static Optional<Result> validateSubmissions(TaskOrder order, LinkedHashSet<String> knownIds,
            List<Submission> submissions) {
        var orderedIds = order.order();
        if (orderedIds.size() != knownIds.size() || !knownIds.equals(new LinkedHashSet<>(orderedIds))) {
            return Optional.of(new Refused(INVALID_LINK_ARGS,
                    "the task order does not name every derived task once"));
        }
        for (var submission : submissions) {
            Objects.requireNonNull(submission, "submission");
            if (!knownIds.contains(submission.taskId())) {
                return Optional.of(new Refused(INVALID_LINK_ARGS,
                        "task '%s' was not created by the derivation".formatted(submission.taskId())));
            }
            if (new LinkedHashSet<>(submission.dependsOn()).size() != submission.dependsOn().size()) {
                return Optional.of(new Refused(INVALID_LINK_ARGS,
                        "task '%s' repeats a dependency".formatted(submission.taskId())));
            }
        }
        if (submissions.size() != order.order().size()
                || !submissions.stream().map(Submission::taskId).toList().equals(order.order())) {
            return Optional.of(new Refused(INVALID_LINK_ARGS,
                    "the submission is not in the recorded task order " + order.order()));
        }
        return Optional.empty();
    }

    private static Optional<Result> checkRequiredDependencies(Map<String, PlanTaskRecord> byId,
            Submission submission) {
        var task = byId.get(submission.taskId());
        for (var dependency : task.derivationDependsOn()) {
            if (!submission.dependsOn().contains(dependency)) {
                var required = byId.get(dependency);
                var label = required != null && required.deliverableId().equals(task.deliverableId())
                        ? "method-order predecessor" : "derivation prerequisite";
                return Optional.of(new Refused(INVALID_LINK_ARGS,
                        "task '%s' omits its %s '%s'".formatted(task.taskId(), label, dependency)));
            }
        }
        return Optional.empty();
    }

    /**
     * Builds one task with the submission's values and its cost sizing. It is the shared step of
     * {@link #describe} and {@link TaskRevision#revise}.
     *
     * @param task       the derived task
     * @param submission the submitted values
     * @param table      the size-to-token table
     * @return the updated task
     */
    static PlanTaskRecord stamped(PlanTaskRecord task, Submission submission, SizeTokenTable table) {
        var signals = TaskCostEstimator.TaskSignals.builder()
                .steps(submission.steps().size())
                .profile(task.profile().wireName())
                .skills(task.skills().size())
                .files((int) submission.targetFiles().stream().distinct().count())
                .build();
        var estimate = TaskCostEstimator.estimate(signals, table);
        var basis = estimate.basis() == SizeTokenTable.Basis.CALIBRATED
                ? PredictedCostBasis.CALIBRATED : PredictedCostBasis.UNCALIBRATED;
        return PlanTaskRecord.builder()
                .taskId(task.taskId())
                .deliverableId(task.deliverableId())
                .title(submission.description())
                .profile(task.profile())
                .status(task.status())
                .dependsOn(submission.dependsOn())
                .derivationDependsOn(task.derivationDependsOn())
                .disposition(task.disposition())
                .costSize(CostSize.valueOf(estimate.costSize().name()))
                .predictedCostTokens(estimate.predictedCostTokens())
                .predictedCostBasis(basis)
                .envelopeId(task.envelopeId())
                .skills(task.skills())
                .targetFiles(submission.targetFiles())
                .verification(task.verification())
                .steps(submission.steps())
                .snapshot(task.snapshot())
                .build();
    }

    /**
     * The named seam of {@code PLAN-CL-44} Deliverable 3: the second {@code derive-verification} over the declared
     * paths plus the task's {@code target_files} and the envelope packing. It is empty here and returns the tasks as
     * they are.
     *
     * @param tasks the described tasks
     * @return the tasks, unchanged until the seam lands
     */
    static List<PlanTaskRecord> verifyAndPack(List<PlanTaskRecord> tasks) {
        return List.copyOf(Objects.requireNonNull(tasks, TASKS));
    }
}
