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

import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.validation.OutlineValidator;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.OutlineStore;
import de.planmarshall.core.store.OutlineStore.DeliveryStatus;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.PlanTaskRecord.Disposition;
import de.planmarshall.core.store.PlanTaskRecord.DispositionBy;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.ReplanRecord.Action;
import de.planmarshall.core.store.ReplanRecord.Change;
import de.planmarshall.core.store.ReplanRecord.Reentry;
import de.planmarshall.core.store.TaskGraphValidator;
import de.planmarshall.workflow.engine.ReplanActions.NewTask;
import de.planmarshall.workflow.engine.ReplanActions.Revision;
import de.planmarshall.workflow.engine.ReplanActions.Submit;
import de.planmarshall.workflow.plan.PlanQGateVerdict;

/**
 * The guards a revision of a running plan passes before anything is applied (PM-WF-17): the guards of a first plan,
 * for a revision of the re-planning task and for one the operator accepted in a chat alike. A revision that fails one
 * is rejected {@value #INVALID_LINK_ARGS} naming the failed check, nothing is written, and the task continues.
 * <p>
 * The guards of the revision itself are built here:
 * <ul>
 * <li>{@value #CORRECTS_UNKNOWN}: a decision of {@code corrects} the plan does not hold;</li>
 * <li>{@value #DELIVERABLE_UNKNOWN} and {@value #DELIVERABLE_MISSING}: the revised outline names every deliverable of
 * the plan once, and no other except a new one;</li>
 * <li>{@value #DELIVERABLE_ID_REUSED}: a new deliverable takes a number the outline never held, in any state;</li>
 * <li>{@value #KEPT_DELIVERABLE_CHANGED}: a {@code kept} deliverable is the deliverable as it stands;</li>
 * <li>{@value #LAST_DELIVERABLE_REMOVED}: at least one deliverable stays;</li>
 * <li>{@value #NEW_TASK_DELIVERABLE}: a new task belongs to an {@code amended} or {@code new} deliverable;</li>
 * <li>{@value #REPLACED_TASK_INVALID}: a new task replaces an infeasible task of the plan, and each such task has
 * at most one replacement; the dependents of the replaced task that have not ended are pointed at the new task here,
 * before the graph is checked, so the apply writes what was checked;</li>
 * <li>{@value #INFEASIBLE_TASK_UNANSWERED}: a revision under the trigger {@code infeasible} does something about
 * every infeasible task the trigger names ({@link #unanswered}); the caller that knows the pending trigger asks
 * it;</li>
 * <li>{@link #waitsForUnanswered}: a re-entry at the outline leaves no pending task waiting for an infeasible task
 * that no re-planning has answered; the same caller asks it;</li>
 * <li>{@value #DERIVATION_DRY_RUN_UNWIRED}: a validator without the ports of the derivation dry-run is refused, never
 * taken as a dry-run that passed;</li>
 * <li>{@value #ACTION_SHAPE}: what the action itself fixes (the outline re-entry carries no new task, a split moves
 * at least one deliverable to its one follow-up, a deferred deliverable has its follow-up);</li>
 * <li>{@value #REVIEWED_CRITERION_CHANGED}: a revision of the task never rewrites a criterion the operator reviewed
 * unless it goes back to the outline, where the operator reviews it again.</li>
 * </ul>
 * The others are called: the outline validation rules with the {@code Satisfies} coverage against the intent record in
 * force (the revised one where the revision carries one) and the derivation dry-run through {@link OutlineValidator},
 * the plan-task graph over the existing and the new tasks through {@link TaskGraphValidator}, and the compiled
 * mechanical checks of the plan Q-Gate through {@link PlanQGateVerdict}. Their refusals keep their own names as the
 * failed check.
 *
 * @since 0.1
 */
@UtilityClass
public class RevisionGuards {

    /** The code every refused revision is rejected with. */
    public static final String INVALID_LINK_ARGS = "invalid_link_args";

    /** A decision of {@code corrects} is no decision of the plan. */
    public static final String CORRECTS_UNKNOWN = "corrects_unknown";

    /** The revised outline names a deliverable the plan does not hold, or one twice. */
    public static final String DELIVERABLE_UNKNOWN = "deliverable_unknown";

    /** The revised outline leaves out a deliverable of the plan. */
    public static final String DELIVERABLE_MISSING = "deliverable_missing";

    /** A new deliverable takes a number the outline holds or held. */
    public static final String DELIVERABLE_ID_REUSED = "deliverable_id_reused";

    /** A {@code kept} deliverable differs from the deliverable as it stands. */
    public static final String KEPT_DELIVERABLE_CHANGED = "kept_deliverable_changed";

    /** The revision removes or defers the last remaining deliverable. */
    public static final String LAST_DELIVERABLE_REMOVED = "last_deliverable_removed";

    /** A new task belongs to no {@code amended} or {@code new} deliverable. */
    public static final String NEW_TASK_DELIVERABLE = "new_task_deliverable";

    /** The revision breaks what its action fixes. */
    public static final String ACTION_SHAPE = "action_shape";

    /** A new task breaks the form of a plan task, or names a dependency the submit does not hold. */
    public static final String NEW_TASK_INVALID = "new_task_invalid";

    /**
     * A new task replaces a task that is not an infeasible task of the plan, or one that another new task of the
     * submit replaces already.
     */
    public static final String REPLACED_TASK_INVALID = "replaced_task_invalid";

    /** A revision under the trigger {@code infeasible} leaves an infeasible task of the trigger untouched. */
    public static final String INFEASIBLE_TASK_UNANSWERED = "infeasible_task_unanswered";

    /** The outline validator was handed in without the ports of the derivation dry-run. */
    public static final String DERIVATION_DRY_RUN_UNWIRED = "derivation_dry_run_unwired";

    /** The revised outline breaks the form of an outline record. */
    public static final String OUTLINE_INVALID = "outline_invalid";

    /** A revision of the task changes, removes or defers a criterion the operator reviewed. */
    public static final String REVIEWED_CRITERION_CHANGED = "reviewed_criterion_changed";

    private static final String INPUT_ARGUMENT = "input";

    /**
     * What the guards read.
     *
     * @param outline          the plan's outline store
     * @param intent           the plan's intent record in force
     * @param tasks            the plan tasks as they stand
     * @param submit           the action with its revision
     * @param knownDecisions   the decision ids of the plan's decision log
     * @param reviewedCriteria the criteria of the intent revision current when the operator approved the outline;
     *                         {@code null} when nobody reviewed the outline
     * @param operatorRevision whether the operator accepted the revision in a chat
     * @param validator        the outline validator, wired with the ports of the derivation dry-run
     * @param at               the instant of the transaction
     */
    @Builder(toBuilder = true)
    public record Input(OutlineStore outline, IntentRecord intent, List<PlanTaskRecord> tasks, Submit submit,
    Set<String> knownDecisions, @Nullable List<Criterion> reviewedCriteria, boolean operatorRevision,
    OutlineValidator validator, Instant at) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public Input {
            Objects.requireNonNull(outline, "outline");
            Objects.requireNonNull(intent, "intent");
            tasks = List.copyOf(tasks);
            Objects.requireNonNull(submit, "submit");
            knownDecisions = Set.copyOf(knownDecisions);
            reviewedCriteria = reviewedCriteria == null ? null : List.copyOf(reviewedCriteria);
            Objects.requireNonNull(validator, "validator");
            Objects.requireNonNull(at, "at");
        }
    }

    /** What the guards gave. */
    public sealed interface Checked permits Passed, Rejected {
    }

    /**
     * The revision passed; the values are what the apply writes.
     *
     * @param outline   the revised outline record, every deliverable of the plan and every new one
     * @param active    the deliverables that stay in the plan, which the declared footprint is derived from
     * @param moved     the state of every deliverable the revision deferred or removed
     * @param changes   the change of every deliverable, in the order of the revised outline
     * @param removed   the plan tasks the revision sets {@code removed}, already in that status
     * @param created   the new plan tasks with their new ids
     * @param repointed the plan tasks that depended on a replaced infeasible task, already depending on the new task
     *                  that replaces it
     * @param intent    the intent record the revision carries; {@code null} when it keeps the plan's
     */
    @Builder
    public record Passed(OutlineRecord outline, OutlineRecord active, Map<Integer, DeliveryStatus> moved, Map<Integer, Change> changes,
    List<PlanTaskRecord> removed, List<PlanTaskRecord> created, List<PlanTaskRecord> repointed,
    @Nullable IntentRecord intent) implements Checked {

        /**
         * Copies the collections, keeping their order.
         *
         * @throws NullPointerException if the outline or a collection is {@code null}
         */
        public Passed {
            Objects.requireNonNull(outline, "outline");
            Objects.requireNonNull(active, "active");
            moved = Map.copyOf(moved);
            changes = Collections.unmodifiableMap(new LinkedHashMap<>(changes));
            removed = List.copyOf(removed);
            created = List.copyOf(created);
            repointed = List.copyOf(repointed);
        }
    }

    /**
     * The revision was refused.
     *
     * @param code   {@value RevisionGuards#INVALID_LINK_ARGS}
     * @param check  the failed check
     * @param detail what it refused
     */
    public record Rejected(String code, String check, String detail) implements Checked {

        static Rejected of(String check, String detail) {
            return new Rejected(INVALID_LINK_ARGS, check, detail);
        }
    }

    /**
     * Checks the decisions an action corrects against the decisions of the plan.
     *
     * @param submit         the action
     * @param knownDecisions the decision ids of the plan's decision log
     * @return the rejection naming the first unknown id, empty when every id is a decision of the plan
     */
    public static Optional<Rejected> corrects(Submit submit, Set<String> knownDecisions) {
        return submit.judgment().corrects().stream().filter(decisionId -> !knownDecisions.contains(decisionId))
                .findFirst().map(decisionId -> Rejected.of(CORRECTS_UNKNOWN,
                "the plan holds no decision '%s' to correct".formatted(decisionId)));
    }

    /**
     * Holds a revision under the trigger {@code infeasible} to its task: it is taken only when it does something
     * about every infeasible task the trigger names. A new task replaces the task, or the task's deliverable is
     * {@code amended}, {@code deferred} or {@code removed}. A revision that leaves a named task untouched would end
     * the re-planning with the task unanswered and nothing done about it. A named task whose deliverable an earlier
     * revision deferred or removed is settled by that, so no revision has to name it.
     *
     * @param input  what the guards read
     * @param passed what the guards gave for the revision
     * @param named  the ids of the infeasible plan tasks the pending trigger names
     * @return the rejection naming every task left out, empty when the revision answers each
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Optional<Rejected> unanswered(Input input, Passed passed, Set<String> named) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        Objects.requireNonNull(passed, "passed");
        Objects.requireNonNull(named, "named");
        var replaced = input.submit().revised().stream().flatMap(revision -> revision.newTasks().stream())
                .map(NewTask::replaces).filter(Objects::nonNull).collect(Collectors.toSet());
        var leftOut = input.tasks().stream()
                .filter(task -> named.contains(task.taskId()) && task.status() == Status.INFEASIBLE)
                .filter(task -> input.outline().active(task.deliverableNumber()))
                .filter(task -> !replaced.contains(task.taskId()))
                .filter(task -> !answered(input, passed, task.deliverableNumber()))
                .map(PlanTaskRecord::taskId).sorted().toList();
        return leftOut.isEmpty() ? Optional.empty()
                : Optional.of(Rejected.of(INFEASIBLE_TASK_UNANSWERED,
                "the revision does nothing about the infeasible tasks %s: replace each by a new task, or amend, "
                        .formatted(leftOut) + "defer or remove its deliverable"));
    }

    /**
     * Holds a re-entry at the outline to what the derivation after it can link. An infeasible task that no re-planning
     * has answered gets no successor, and the derivation links no task to it anew, but a pending task that waits for it
     * already keeps waiting, which the graph check refuses. The derivation would find that when the loop-back budget is
     * spent, so it is refused here.
     *
     * @param input    what the guards read
     * @param passed   what the guards gave for the revision
     * @param released the infeasible tasks that leave the chain: the ones a re-planning has answered and the ones the
     *                 pending trigger names, which this re-entry answers
     * @return the rejection naming the first pending task and the task it waits for; empty when none waits, and for
     *         every submit that is no re-entry at the outline
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Optional<Rejected> waitsForUnanswered(Input input, Passed passed, Set<String> released) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        Objects.requireNonNull(passed, "passed");
        Objects.requireNonNull(released, "released");
        if (!outlineReentry(input.submit())) {
            return Optional.empty();
        }
        var dropped = passed.moved().keySet();
        var held = input.tasks().stream().filter(task -> task.status() == Status.INFEASIBLE)
                .filter(task -> input.outline().active(task.deliverableNumber())
                        && !dropped.contains(task.deliverableNumber()) && !released.contains(task.taskId()))
                .map(PlanTaskRecord::taskId).collect(Collectors.toSet());
        return input.tasks().stream()
                .filter(task -> !task.status().terminal() && !dropped.contains(task.deliverableNumber()))
                .flatMap(task -> task.dependsOn().stream().filter(held::contains)
                        .map(dependency -> Rejected.of(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED,
                                "the task %s waits for the infeasible task %s, which no re-planning has answered: defer or "
                                        .formatted(task.taskId(), dependency) + "remove its deliverable, or do not re-enter "
                                        + "at the outline")))
                .findFirst();
    }

    /**
     * Whether the revision does something about the deliverable: it defers or removes it, or it amends it to something
     * else than it is. An amendment that repeats the fields of the deliverable as it stands leaves its infeasible task
     * untouched, whatever title stands beside them: the fields are what the outline keeps.
     */
    private static boolean answered(Input input, Passed passed, int number) {
        var change = passed.changes().get(number);
        if (change == Change.DEFERRED || change == Change.REMOVED) {
            return true;
        }
        if (change != Change.AMENDED) {
            return false;
        }
        var known = input.outline().current().outlineRecord().deliverable(number);
        return input.submit().revised().stream().flatMap(revision -> revision.outline().stream())
                .filter(revised -> revised.number() == number)
                .anyMatch(revised -> known.isEmpty() || otherFields(revised, known.get()));
    }

    private static boolean otherFields(ReplanActions.RevisedDeliverable revised, Deliverable known) {
        return revised.fields() != null && !revised.fields().equals(known);
    }

    /**
     * Runs every guard over a revision, writing nothing.
     *
     * @param input what the guards read
     * @return the values to apply, or the rejection naming the first failed check
     * @throws IllegalArgumentException if the action carries no revision
     */
    public static Checked check(Input input) {
        Objects.requireNonNull(input, INPUT_ARGUMENT);
        var revision = input.submit().revised().orElseThrow(() -> new IllegalArgumentException(
                "the action '%s' carries no revision".formatted(input.submit().action().wireName())));
        var unknown = corrects(input.submit(), input.knownDecisions());
        if (unknown.isPresent()) {
            return unknown.get();
        }
        var changes = new LinkedHashMap<Integer, Change>();
        var deliverables = new LinkedHashMap<Integer, Deliverable>();
        var structure = structure(input, revision, changes, deliverables);
        if (structure.isPresent()) {
            return structure.get();
        }
        var shape = shape(input.submit(), revision, changes);
        if (shape.isPresent()) {
            return shape.get();
        }
        var reviewed = reviewedCriteria(input, revision);
        if (reviewed.isPresent()) {
            return reviewed.get();
        }
        var intent = revision.intent().orElse(input.intent());
        OutlineRecord stored;
        OutlineRecord active;
        try {
            var current = input.outline().current().outlineRecord();
            stored = new OutlineRecord(current.summary(), current.overview(), List.copyOf(deliverables.values()));
            active = new OutlineRecord(current.summary(), current.overview(), deliverables.values().stream()
                    .filter(deliverable -> stays(input.outline(), changes, deliverable.number())).toList());
        } catch (IllegalArgumentException refused) {
            return Rejected.of(OUTLINE_INVALID, refused.getMessage());
        }
        if (!input.validator().derivationWired()) {
            return Rejected.of(DERIVATION_DRY_RUN_UNWIRED,
                    "the outline validator carries no ports of the derivation dry-run, so the revision is not checked");
        }
        var violations = input.validator().validate(active, intent);
        if (!violations.isEmpty()) {
            return Rejected.of(violations.getFirst().ruleKey(), violations.getFirst().message());
        }
        return tasks(input, revision, changes, stored, active, revision.revisedIntent());
    }

    private static boolean stays(OutlineStore outline, Map<Integer, Change> changes, int number) {
        var change = changes.get(number);
        return change != null ? !change.moves() : outline.active(number);
    }

    private static Optional<Rejected> reused(ReplanActions.RevisedDeliverable revised, boolean named) {
        return named ? Optional.of(Rejected.of(DELIVERABLE_ID_REUSED,
                "the new deliverable takes the number %d, which the outline holds or held"
                        .formatted(revised.number()))) : Optional.empty();
    }

    private static Optional<Rejected> unknownOrChanged(Input input, ReplanActions.RevisedDeliverable revised,
            Optional<Deliverable> known, boolean namedBefore) {
        if (known.isEmpty() || !input.outline().active(revised.number()) || namedBefore) {
            return Optional.of(Rejected.of(DELIVERABLE_UNKNOWN,
                    "the deliverable %d is no active deliverable of the plan named once"
                            .formatted(revised.number())));
        }
        var differs = !revised.title().equals(known.get().title()) || otherFields(revised, known.get());
        if (revised.change() == Change.KEPT && differs) {
            return Optional.of(Rejected.of(KEPT_DELIVERABLE_CHANGED,
                    "the kept deliverable %d differs from the deliverable as it stands"
                            .formatted(revised.number())));
        }
        return Optional.empty();
    }

    private static Optional<Rejected> structure(Input input, Revision revision, Map<Integer, Change> changes,
            Map<Integer, Deliverable> deliverables) {
        var current = input.outline().current().outlineRecord();
        var held = heldNumbers(input.outline());
        current.deliverables().forEach(deliverable -> deliverables.put(deliverable.number(), deliverable));
        for (var revised : revision.outline()) {
            var named = held.contains(revised.number()) || changes.containsKey(revised.number());
            var refusal = revised.change() == Change.NEW ? reused(revised, named)
                    : unknownOrChanged(input, revised, current.deliverable(revised.number()),
                    changes.containsKey(revised.number()));
            if (refusal.isPresent()) {
                return refusal;
            }
            changes.put(revised.number(), revised.change());
            if (revised.change().revises()) {
                deliverables.put(revised.number(), Objects.requireNonNull(revised.fields(), "fields"));
            }
        }
        for (var deliverable : current.deliverables()) {
            if (input.outline().active(deliverable.number()) && !changes.containsKey(deliverable.number())) {
                return Optional.of(Rejected.of(DELIVERABLE_MISSING,
                        "the revised outline leaves out the deliverable %d".formatted(deliverable.number())));
            }
        }
        if (changes.values().stream().allMatch(Change::moves)) {
            return Optional.of(Rejected.of(LAST_DELIVERABLE_REMOVED,
                    "the revision removes or defers the last remaining deliverable"));
        }
        return Optional.empty();
    }

    private static Set<Integer> heldNumbers(OutlineStore outline) {
        var held = new TreeSet<Integer>(outline.deliverableStatus().keySet());
        outline.current().outlineRecord().deliverables().forEach(deliverable -> held.add(deliverable.number()));
        outline.history().forEach(revision -> revision.outlineRecord().deliverables()
                .forEach(deliverable -> held.add(deliverable.number())));
        return held;
    }

    private static Optional<Rejected> shape(Submit submit, Revision revision, Map<Integer, Change> changes) {
        var deferred = changes.values().stream().filter(change -> change == Change.DEFERRED).count();
        var moved = changes.values().stream().filter(Change::moves).count();
        if (submit instanceof ReplanActions.Reintegrate reintegrate) {
            if (reintegrate.reentry() == Reentry.OUTLINE && !revision.newTasks().isEmpty()) {
                return Optional.of(Rejected.of(ACTION_SHAPE,
                        "a re-entry at the outline carries no new task: the outline's own derivation makes them"));
            }
            if (deferred > 0) {
                return Optional.of(Rejected.of(ACTION_SHAPE,
                        "reintegrate_in_plan defers no deliverable: it names no follow-up plan to take one"));
            }
        }
        if (submit.action() == Action.SPLIT_CHANGE && (deferred == 0 || moved != deferred
                || submit.followUps().size() != 1)) {
            return Optional.of(Rejected.of(ACTION_SHAPE,
                    "split_change defers at least one deliverable to its one follow-up plan and removes none"));
        }
        if (submit.action() == Action.DEFER_TO_FOLLOW_UP_PLAN && (moved == 0
                || submit.followUps().size() != (deferred > 0 ? 1 : 0))) {
            return Optional.of(Rejected.of(ACTION_SHAPE,
                    "defer_to_follow_up_plan moves at least one deliverable, the deferred ones to one follow-up plan"));
        }
        return Optional.empty();
    }

    private static Optional<Rejected> reviewedCriteria(Input input, Revision revision) {
        var reviewed = input.reviewedCriteria();
        var revised = revision.revisedIntent();
        if (reviewed == null || revised == null || input.operatorRevision()
                || input.submit() instanceof ReplanActions.Reintegrate reintegrate
                && reintegrate.reentry() == Reentry.OUTLINE) {
            return Optional.empty();
        }
        var changed = reviewed.stream().filter(criterion -> !revised.criterion(criterion.id())
                .filter(criterion::equals).isPresent()).map(Criterion::id).toList();
        return changed.isEmpty() ? Optional.empty()
                : Optional.of(Rejected.of(REVIEWED_CRITERION_CHANGED,
                "the revision changes, removes or defers the reviewed criteria " + changed));
    }

    /** Gives every new task its id and builds it into {@code created}; the refusal of the first task that fails. */
    private static Optional<Rejected> createTasks(Input input, Revision revision, Map<Integer, Change> changes,
            List<PlanTaskRecord> created) {
        var keys = new HashMap<String, String>();
        var next = PlanTaskRecord.highestTaskNumber(input.tasks());
        for (var task : revision.newTasks()) {
            next = next.add(BigInteger.ONE);
            if (keys.put(task.key(), PlanTaskRecord.taskIdOf(next)) != null) {
                return Optional.of(Rejected.of(NEW_TASK_INVALID,
                        "the new task key '%s' is used twice".formatted(task.key())));
            }
        }
        for (var task : revision.newTasks()) {
            var change = changes.get(task.deliverable());
            if (change == null || !change.revises()) {
                return Optional.of(Rejected.of(NEW_TASK_DELIVERABLE,
                        "the new task '%s' belongs to the deliverable %d, which is neither amended nor new"
                                .formatted(task.key(), task.deliverable())));
            }
            try {
                created.add(created(task, keys));
            } catch (IllegalArgumentException refused) {
                return Optional.of(Rejected.of(NEW_TASK_INVALID, refused.getMessage()));
            }
        }
        return Optional.empty();
    }

    private static Checked tasks(Input input, Revision revision, Map<Integer, Change> changes, OutlineRecord stored,
            OutlineRecord active,
            @Nullable IntentRecord intent) {
        var moved = new HashMap<Integer, DeliveryStatus>();
        changes.forEach((number, change) -> {
            if (change.moves()) {
                moved.put(number, change == Change.DEFERRED ? DeliveryStatus.DEFERRED : DeliveryStatus.REMOVED);
            }
        });
        var removed = removed(input, moved.keySet());
        var removedIds = removed.stream().map(PlanTaskRecord::taskId).toList();
        var existing = new ArrayList<PlanTaskRecord>();
        for (var task : input.tasks()) {
            var index = removedIds.indexOf(task.taskId());
            existing.add(index < 0 ? task : removed.get(index));
        }
        var created = new ArrayList<PlanTaskRecord>();
        var refusal = createTasks(input, revision, changes, created);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        var replacements = new LinkedHashMap<String, String>();
        var replaced = replacements(input, revision, created, replacements);
        if (replaced.isPresent()) {
            return replaced.get();
        }
        var repointed = new ArrayList<PlanTaskRecord>();
        existing.replaceAll(task -> {
            var pointed = repointed(task, replacements);
            pointed.ifPresent(repointed::add);
            return pointed.orElse(task);
        });
        created.replaceAll(task -> repointed(task, replacements).orElse(task));
        var combined = new ArrayList<>(existing);
        combined.addAll(created);
        if (outlineReentry(input.submit())) {
            var unrepaired = unrepairedAtTheOutline(input.tasks(), moved.keySet());
            if (unrepaired.isPresent()) {
                return unrepaired.get();
            }
        } else if (TaskGraphValidator.validate(combined) instanceof TaskGraphValidator.Refused refused) {
            return Rejected.of(refused.detail(), refused.message());
        }
        var blocking = PlanQGateVerdict.evaluate(created, List.of()).mechanicalFindings().stream()
                .filter(PlanQGateVerdict.MechanicalFinding::blocking)
                .filter(finding -> !PlanQGateVerdict.RULE_DEPENDENCY_GRAPH.equals(finding.ruleId())).findFirst();
        if (blocking.isPresent()) {
            return Rejected.of(blocking.get().ruleId(), "%s: %s".formatted(blocking.get().taskId(),
                    blocking.get().detail()));
        }
        return new Passed(stored, active, moved, changes, removed, created, repointed, intent);
    }

    /**
     * Holds a re-entry at the outline to what the derivation after it repairs. The re-entry writes no task, so the
     * tasks read are the stored ones. The derivation removes the tasks of a dropped deliverable and no task that
     * waits for them, points an edge of its own from a task that is gone to the successor, and keeps an edge the task
     * owns as it is. A task that stays and depends by an edge of its own on a task that is infeasible, removed or
     * about to be dropped would be refused by the graph check after the loop-back, when the budget is spent, so it is
     * refused here.
     */
    private static Optional<Rejected> unrepairedAtTheOutline(List<PlanTaskRecord> tasks, Set<Integer> dropped) {
        var gone = tasks.stream()
                .filter(task -> task.status() == Status.INFEASIBLE || task.status() == Status.REMOVED
                        || dropped.contains(task.deliverableNumber()))
                .map(PlanTaskRecord::taskId).collect(Collectors.toSet());
        for (var task : tasks) {
            if (task.status().terminal() || dropped.contains(task.deliverableNumber())) {
                continue;
            }
            var owned = task.dependsOn().stream().filter(dependency -> gone.contains(dependency)
                    && !task.derivationDependsOn().contains(dependency)).findFirst();
            if (owned.isPresent()) {
                return Optional.of(Rejected.of(TaskGraphValidator.TASK_DEPENDENCY_UNRESOLVED,
                        "the task %s depends on %s by an edge of its own, which the derivation after the loop-back "
                                .formatted(task.taskId(), owned.get()) + "does not point to a successor"));
            }
        }
        return Optional.empty();
    }

    /**
     * Whether the submit takes the loop-back to the outline. Such a revision writes no plan task: the plan phase
     * derives the graph anew from the re-authored outline, where a pending task that waited for an infeasible one is
     * pointed at its successor. The graph as it stands is therefore not held against it, apart
     * from the edges a task owns ({@link #unrepairedAtTheOutline(List)}).
     */
    private static boolean outlineReentry(Submit submit) {
        return submit instanceof ReplanActions.Reintegrate reintegrate && reintegrate.reentry() == Reentry.OUTLINE;
    }

    /**
     * Reads which infeasible task every new task replaces, into {@code replacements} by the id of the replaced task.
     * The replaced task is an infeasible task of the plan, and one infeasible task has at most one replacement.
     */
    private static Optional<Rejected> replacements(Input input, Revision revision, List<PlanTaskRecord> created,
            Map<String, String> replacements) {
        for (var index = 0; index < revision.newTasks().size(); index++) {
            var replaces = revision.newTasks().get(index).replaces();
            if (replaces == null) {
                continue;
            }
            var infeasible = input.tasks().stream()
                    .anyMatch(task -> task.taskId().equals(replaces) && task.status() == Status.INFEASIBLE);
            if (!infeasible) {
                return Optional.of(Rejected.of(REPLACED_TASK_INVALID,
                        "the new task '%s' replaces %s, which is no infeasible task of the plan"
                                .formatted(revision.newTasks().get(index).key(), replaces)));
            }
            if (replacements.put(replaces, created.get(index).taskId()) != null) {
                return Optional.of(Rejected.of(REPLACED_TASK_INVALID,
                        "the infeasible task %s is replaced by more than one new task".formatted(replaces)));
            }
        }
        return Optional.empty();
    }

    /**
     * The task with its dependencies on replaced infeasible tasks pointed at their replacements; empty for a task
     * that ended, which keeps its dependencies as history, and for one that depends on no replaced task.
     */
    private static Optional<PlanTaskRecord> repointed(PlanTaskRecord task, Map<String, String> replacements) {
        if (task.status().terminal() || task.dependsOn().stream().noneMatch(replacements::containsKey)) {
            return Optional.empty();
        }
        return Optional.of(task.toBuilder().dependsOn(pointed(task.dependsOn(), replacements))
                .derivationDependsOn(pointed(task.derivationDependsOn(), replacements)).build());
    }

    private static List<String> pointed(List<String> dependencies, Map<String, String> replacements) {
        return dependencies.stream().map(dependency -> replacements.getOrDefault(dependency, dependency)).distinct()
                .toList();
    }

    private static PlanTaskRecord created(NewTask task, Map<String, String> keys) {
        var steps = new ArrayList<PlanTaskRecord.Step>();
        for (var description : task.steps()) {
            steps.add(PlanTaskRecord.Step.builder().stepNumber(steps.size() + 1).description(description)
                    .status(PlanTaskRecord.StepStatus.PENDING).build());
        }
        return PlanTaskRecord.builder().taskId(keys.get(task.key())).deliverableId("D" + task.deliverable())
                .title(task.title()).profile(task.profile()).status(Status.PENDING)
                .dependsOn(task.dependsOn().stream().map(dependency -> keys.getOrDefault(dependency, dependency))
                        .toList())
                .derivationDependsOn(List.of()).replaces(task.replaces()).skills(task.skills())
                .targetFiles(task.targetFiles())
                .verification(task.verification()).steps(steps).build();
    }

    /**
     * The plan tasks a revision sets {@code removed}: the tasks of the moved deliverables and of their dependents,
     * computed by the server. A task that ended keeps its status: a completed task is never reopened or withdrawn, and
     * an infeasible task keeps its evidence.
     */
    private static List<PlanTaskRecord> removed(Input input, Set<Integer> movedNumbers) {
        var ids = new TreeSet<String>();
        for (var task : input.tasks()) {
            if (movedNumbers.contains(task.deliverableNumber())) {
                ids.add(task.taskId());
                ids.addAll(ReplanUnit.dependents(task.taskId(), input.tasks()));
            }
        }
        var disposition = Disposition.builder()
                .by(input.operatorRevision() ? DispositionBy.OPERATOR : DispositionBy.MODEL)
                .reason(input.submit().judgment().rationale()).recordedAt(input.at()).build();
        return input.tasks().stream().filter(task -> ids.contains(task.taskId()) && !task.status().terminal())
                .map(task -> task.removed(disposition)).toList();
    }
}
