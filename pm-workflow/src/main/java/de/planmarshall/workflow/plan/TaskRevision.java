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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.Resolution;
import de.planmarshall.core.spi.VerificationDerivation;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.TaskGraphValidator;
import de.planmarshall.workflow.envelope.SizeTokenTable;

/**
 * The pure logic of the Phase 4 state {@code plan.revise-tasks} (State Catalogue § {@code plan.revise-tasks}; Phase
 * Workflows § Targeted Task Revision).
 * <p>
 * {@code revise:TASK-NNN} is offered only for a task that carries a blocking finding (a finding of the findings store
 * whose resolution is {@code pending}); the revision carries the same free parameters and the same validation as
 * {@link TaskDescriptionSubmission#describe}, keeps every edge of the task's derivation-owned dependency set while
 * letting a revision add or remove task-owned dependencies, and it changes only the named task, never adding or deleting
 * a task. The revision runs {@code derive-verification} again through the {@link VerificationDerivation} port, over the
 * task's paths before the revision plus the revised {@code target_files}, so a task revised after planning re-derives
 * its verification scope; a revised implementing or testing task without a criterion is refused.
 * {@code revalidate} is refused with {@value #FIX_UNCHANGED} while no task changed since the last verdict.
 * {@code loop_back_outline} carries a {@code reason} of 1 to 2000 characters and is guarded by the loop-back budget
 * read as a value.
 *
 * @since 0.1
 */
@UtilityClass
public final class TaskRevision {

    /** The refusal detail of a {@code revalidate} with no task change. */
    public static final String FIX_UNCHANGED = "fix_unchanged";

    /** The outcome of an accepted {@code loop_back_outline}. */
    public static final String LOOP_BACK_OUTLINE = "loop_back_outline";

    /** The detail of a {@code revise} on a task that carries no blocking finding. */
    public static final String REVISE_NOT_OFFERED = "revise_not_offered";

    /** The refusal detail of a loop-back whose budget is spent. */
    public static final String LOOP_BACK_BUDGET_EXHAUSTED = "loop_back_budget_exhausted";

    /** The detail of a malformed link argument. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** The compiled loop-back budget of the outline. */
    public static final int LOOP_BACK_BUDGET = 1;

    /** The bounds of the {@code loop_back_outline} reason. */
    public static final int REASON_MIN_LENGTH = 1;

    /** The upper bound of the {@code loop_back_outline} reason. */
    public static final int REASON_MAX_LENGTH = 2000;

    /**
     * One targeted task revision.
     *
     * @param taskId      the task to revise
     * @param description the new description, copied into the record's title
     * @param steps       the new steps, at least one
     * @param targetFiles the new target files
     * @param dependsOn   the new dependencies
     * @since 0.1
     */
    @Builder
    public record Revision(String taskId, String description, List<PlanTaskRecord.Step> steps,
    List<String> targetFiles, List<String> dependsOn) {

        /**
         * @throws NullPointerException     if a value is {@code null}
         * @throws IllegalArgumentException if the description is blank or the steps are empty
         */
        public Revision {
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

    /** The result of a revision, a revalidation or a loop-back. */
    public sealed interface Result permits Done, Refused {
    }

    /**
     * An accepted transition.
     *
     * @param outcome    {@code revised}, {@code revalidated} or {@value #LOOP_BACK_OUTLINE}
     * @param tasks      the tasks after the transition; empty for a revalidation or a loop-back
     * @param unverified the target files of the revised task that the second derivation returned unverified; empty
     *                   for a revalidation or a loop-back
     * @since 0.1
     */
    public record Done(String outcome, List<PlanTaskRecord> tasks, List<String> unverified) implements Result {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public Done {
            Objects.requireNonNull(outcome, "outcome");
            tasks = List.copyOf(Objects.requireNonNull(tasks, "tasks"));
            unverified = List.copyOf(Objects.requireNonNull(unverified, "unverified"));
        }
    }

    /**
     * A refused transition.
     *
     * @param detail  the refusal detail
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
     * @param findings the findings attributed to a task
     * @return whether the task carries a pending blocking finding and {@code revise:TASK-NNN} is offered
     * @throws NullPointerException if the list or an element is {@code null}
     */
    public static boolean reviseOffered(List<Finding> findings) {
        Objects.requireNonNull(findings, "findings");
        return findings.stream().anyMatch(TaskRevision::blockingPending);
    }

    private static boolean blockingPending(Finding finding) {
        return Objects.requireNonNull(finding, "finding").blocking()
                && finding.resolution() == Resolution.PENDING;
    }

    /**
     * Applies a targeted revision to one task.
     *
     * @param tasks        the plan's tasks
     * @param revision     the revision
     * @param taskFindings the findings attributed to the revised task
     * @param table        the size-to-token table
     * @param verification the port of {@code derive-verification}
     * @return the revised tasks or the refusal
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Result revise(List<PlanTaskRecord> tasks, Revision revision, List<Finding> taskFindings,
            SizeTokenTable table, VerificationDerivation verification) {
        Objects.requireNonNull(verification, "verification");
        Objects.requireNonNull(tasks, "tasks");
        Objects.requireNonNull(revision, "revision");
        Objects.requireNonNull(taskFindings, "taskFindings");
        Objects.requireNonNull(table, "table");
        PlanTaskRecord target = null;
        var index = -1;
        for (var position = 0; position < tasks.size(); position++) {
            if (tasks.get(position).taskId().equals(revision.taskId())) {
                target = tasks.get(position);
                index = position;
                break;
            }
        }
        if (target == null) {
            return new Refused(INVALID_LINK_ARGS, "task '%s' is not a task of the plan".formatted(revision.taskId()));
        }
        if (!reviseOffered(taskFindings)) {
            return new Refused(REVISE_NOT_OFFERED,
                    "task '%s' carries no blocking finding, so revise is not offered".formatted(revision.taskId()));
        }
        if (new LinkedHashSet<>(revision.dependsOn()).size() != revision.dependsOn().size()) {
            return new Refused(INVALID_LINK_ARGS,
                    "the revision of task '%s' repeats a dependency".formatted(revision.taskId()));
        }
        for (var dependency : target.derivationDependsOn()) {
            if (!revision.dependsOn().contains(dependency)) {
                var match = taskById(tasks, dependency);
                var label = match.isPresent() && match.get().deliverableId().equals(target.deliverableId())
                        ? "method-order predecessor" : "derivation prerequisite";
                return new Refused(INVALID_LINK_ARGS,
                        "the revision of task '%s' omits its %s '%s'"
                                .formatted(target.taskId(), label, dependency));
            }
        }
        var submission = new TaskDescriptionSubmission.Submission(revision.taskId(), revision.description(),
                revision.steps(), revision.targetFiles(), revision.dependsOn());
        return rederived(tasks, index, TaskDescriptionSubmission.rederive(target,
                TaskDescriptionSubmission.stamped(target, submission, table), verification));
    }

    private static Result rederived(List<PlanTaskRecord> tasks, int index,
            TaskDescriptionSubmission.Rederivation rederivation) {
        if (rederivation instanceof TaskDescriptionSubmission.DerivationRefused(var reason)) {
            return new Refused(TaskDescriptionSubmission.PRECONDITION_UNMET,
                    "the build map refuses derive-verification: " + reason);
        }
        var rederived = (TaskDescriptionSubmission.Rederived) rederivation;
        var revised = rederived.task();
        if (revised.lacksRequiredCriterion()) {
            return new Refused(PlanTaskRecord.VERIFICATION_CRITERION_MISSING,
                    "the revision of task '%s' of profile %s carries no criterion"
                            .formatted(revised.taskId(), revised.profile().wireName()));
        }
        var updated = new ArrayList<>(tasks);
        updated.set(index, revised);
        var graph = TaskGraphValidator.validate(updated);
        if (graph instanceof TaskGraphValidator.Refused refused) {
            return new Refused(refused.detail(), refused.message());
        }
        return new Done("revised", updated, rederived.unverified());
    }

    private static Optional<PlanTaskRecord> taskById(List<PlanTaskRecord> tasks, String taskId) {
        return tasks.stream().filter(task -> task.taskId().equals(taskId)).findFirst();
    }

    /**
     * Evaluates the closing {@code revalidate} submit.
     *
     * @param taskChangedSinceLastVerdict whether a task changed since the last verdict
     * @return the accepted revalidation or the {@value #FIX_UNCHANGED} refusal
     */
    public static Result revalidate(boolean taskChangedSinceLastVerdict) {
        if (!taskChangedSinceLastVerdict) {
            return new Refused(FIX_UNCHANGED, "no task changed since the last verdict");
        }
        return new Done("revalidated", List.of(), List.of());
    }

    /**
     * Evaluates a {@code loop_back_outline} submit against the loop-back budget read as a value.
     *
     * @param reason             the reason, 1 to 2000 characters
     * @param consumedLoopBacks  the loop-backs consumed so far
     * @param loopBackBudget     the effective loop-back budget
     * @return the accepted loop-back or the refusal
     * @throws IllegalArgumentException if a count is negative
     */
    public static Result loopBackOutline(String reason, int consumedLoopBacks, int loopBackBudget) {
        Objects.requireNonNull(reason, "reason");
        if (consumedLoopBacks < 0 || loopBackBudget < 0) {
            throw new IllegalArgumentException("The loop-back counts must not be negative");
        }
        if (reason.length() < REASON_MIN_LENGTH || reason.length() > REASON_MAX_LENGTH) {
            return new Refused(INVALID_LINK_ARGS,
                    "the loop_back_outline reason is 1 to 2000 characters: " + reason.length());
        }
        if (consumedLoopBacks >= loopBackBudget) {
            return new Refused(LOOP_BACK_BUDGET_EXHAUSTED,
                    "the loop-back budget %d is spent".formatted(loopBackBudget));
        }
        return new Done(LOOP_BACK_OUTLINE, List.of(), List.of());
    }
}
