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

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.FollowUpRecord;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.OutlineRecord.Deliverable;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.ReplanRecord.Action;
import de.planmarshall.core.store.ReplanRecord.Change;
import de.planmarshall.core.store.ReplanRecord.Reentry;

/**
 * The six actions of a re-planning and their parameters (PM-WF-17), as the closing links of the re-planning task and
 * a revision accepted in a chat carry them. Every action carries its {@link Judgment}: the rationale, the confidence
 * and the decisions of the plan it departs from.
 * <p>
 * The types hold what a submit says and check only its own form (lengths, bounds, a value named once); whether the
 * plan admits the revision is decided by {@link RevisionGuards} against the plan as it is.
 *
 * @since 0.1
 */
@UtilityClass
public class ReplanActions {

    private static final String TITLE = "title";

    private static final String JUDGMENT = "judgment";

    private static final String REVISION = "revision";

    /** The longest rationale, in code points. */
    public static final int MAX_RATIONALE = 2000;

    /** The most decisions one action may correct. */
    public static final int MAX_CORRECTS = 10;

    private static final Pattern DECISION_ID = Pattern.compile("D-\\d{4,7}");

    private static final Pattern PREREQUISITE = Pattern.compile("(pull_request:[1-9]\\d*|plan:\\S+|follow_up:[1-9]\\d*)");

    /**
     * What every action carries.
     *
     * @param rationale  why, citing the evidence; 1 to {@value ReplanActions#MAX_RATIONALE} code points
     * @param confidence the confidence of the decider, 0 to 100
     * @param corrects   the decisions of the plan the action departs from, at most {@value ReplanActions#MAX_CORRECTS}
     */
    public record Judgment(String rationale, int confidence, List<String> corrects) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if a component is out of its bounds, a decision id has not the form of one,
         *                                  or a decision is named twice
         */
        public Judgment {
            Objects.requireNonNull(rationale, "rationale");
            var length = rationale.codePointCount(0, rationale.length());
            if (rationale.isBlank() || length > MAX_RATIONALE) {
                throw new IllegalArgumentException("'rationale' is 1 to %d characters: %d".formatted(MAX_RATIONALE,
                        length));
            }
            if (confidence < 0 || confidence > 100) {
                throw new IllegalArgumentException("'confidence' lies between 0 and 100: " + confidence);
            }
            corrects = List.copyOf(corrects);
            if (corrects.size() > MAX_CORRECTS || new HashSet<>(corrects).size() != corrects.size()) {
                throw new IllegalArgumentException(
                        "'corrects' names at most %d decisions once each".formatted(MAX_CORRECTS));
            }
            for (var decisionId : corrects) {
                if (!DECISION_ID.matcher(decisionId).matches()) {
                    throw new IllegalArgumentException("'corrects' names no decision id: " + decisionId);
                }
            }
        }
    }

    /**
     * One deliverable of a revised outline.
     *
     * @param number the deliverable number; a {@code new} one takes a number the outline never held
     * @param change what the revision does with it
     * @param title  its title
     * @param fields for {@code amended} and {@code new}: the outline fields as a first outline carries them; for
     *               the others {@code null}, or the deliverable unchanged
     */
    @Builder
    public record RevisedDeliverable(int number, Change change, String title, @Nullable Deliverable fields) {

        /**
         * @throws NullPointerException     if the change or the title is {@code null}
         * @throws IllegalArgumentException if an amended or new deliverable carries no fields, or the fields name
         *                                  another number
         */
        public RevisedDeliverable {
            Objects.requireNonNull(change, "change");
            Objects.requireNonNull(title, TITLE);
            if (change.revises() && fields == null) {
                throw new IllegalArgumentException(
                        "the %s deliverable %d carries its outline fields".formatted(change.wireName(), number));
            }
            if (fields != null && fields.number() != number) {
                throw new IllegalArgumentException(
                        "the fields of the deliverable %d name the number %d".formatted(number, fields.number()));
            }
        }

        /** @return the deliverable id of the number, as a plan task and a re-planning record name it */
        public String deliverableId() {
            return "D" + number;
        }
    }

    /**
     * One new plan task of a revision. The server gives it a new task id; within the submit it is named by its key.
     * A task that stands in for an infeasible one names it in {@code replaces}, which is how a revision brings a
     * deliverable with an infeasible task back into the plan: no task that has not ended may depend on an infeasible
     * one, and a revision changes no dependency of an existing task in another way.
     *
     * @param key          the name of the task within the submit, unique among its new tasks
     * @param title        the title
     * @param deliverable  the number of its deliverable, an {@code amended} or {@code new} one
     * @param profile      the profile
     * @param dependsOn    the tasks it depends on: ids of existing plan tasks, or keys of new tasks of the submit
     * @param steps        the steps, at least one
     * @param skills       the skills of the task
     * @param targetFiles  the files it touches
     * @param verification its verification
     * @param replaces     the id of the infeasible plan task this one replaces: the server points the dependents of
     *                     that task that have not ended at this one; {@code null} for a task that replaces none
     */
    @Builder(toBuilder = true)
    public record NewTask(String key, String title, int deliverable, PlanTaskRecord.Profile profile,
    List<String> dependsOn, List<String> steps, List<String> skills, List<String> targetFiles,
    PlanTaskRecord.@Nullable Verification verification, @Nullable String replaces) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the key is blank, the task has no step, or it names a blank task or
         *                                  itself as the one it replaces
         */
        public NewTask {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(title, TITLE);
            Objects.requireNonNull(profile, "profile");
            dependsOn = List.copyOf(dependsOn);
            steps = List.copyOf(steps);
            skills = List.copyOf(skills);
            targetFiles = List.copyOf(targetFiles);
            if (key.isBlank()) {
                throw new IllegalArgumentException("a new task names its key");
            }
            if (steps.isEmpty()) {
                throw new IllegalArgumentException("the new task '%s' carries at least one step".formatted(key));
            }
            if (replaces != null && (replaces.isBlank() || dependsOn.contains(replaces))) {
                throw new IllegalArgumentException(
                        "the new task '%s' names the infeasible task it replaces, and does not depend on it"
                                .formatted(key));
            }
        }
    }

    /**
     * One follow-up plan of a submit.
     *
     * @param title the title of the follow-up
     * @param scope what it is to deliver
     */
    public record FollowUpPlan(String title, String scope) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the title or the scope is blank or longer than the follow-up record
         *                                  takes
         */
        public FollowUpPlan {
            requireText(title, TITLE, FollowUpRecord.MAX_TITLE);
            requireText(scope, "scope", FollowUpRecord.MAX_SCOPE);
        }

        private static void requireText(String value, String name, int max) {
            Objects.requireNonNull(value, name);
            var length = value.codePointCount(0, value.length());
            if (value.isBlank() || length > max) {
                throw new IllegalArgumentException("'follow_up_plans[].%s' is 1 to %d characters: %d".formatted(name,
                        max, length));
            }
        }
    }

    /**
     * A revision: the parameter set {@code revised_outline}, {@code new_tasks} and {@code revised_intent}.
     *
     * @param outline       every deliverable of the plan with its change, and every new one
     * @param newTasks      the new plan tasks
     * @param revisedIntent a new revision of the plan's intent record; may be {@code null}
     */
    public record Revision(List<RevisedDeliverable> outline, List<NewTask> newTasks,
    @Nullable IntentRecord revisedIntent) {

        /**
         * Copies the lists.
         */
        public Revision {
            outline = List.copyOf(outline);
            newTasks = List.copyOf(newTasks);
        }

        /** @return the revised intent record, empty when the revision keeps the plan's intent */
        public Optional<IntentRecord> intent() {
            return Optional.ofNullable(revisedIntent);
        }
    }

    /** One action as a submit carries it. */
    public sealed interface Submit permits Reintegrate, Split, Defer, Wait, Rebase, HandBack {

        /** @return the action */
        Action action();

        /** @return what every action carries */
        Judgment judgment();

        /** @return the revision of an action that revises the plan, else empty */
        default Optional<Revision> revised() {
            return Optional.empty();
        }

        /** @return the follow-up plans of the submit */
        default List<FollowUpPlan> followUps() {
            return List.of();
        }
    }

    /**
     * {@code reintegrate_in_plan}: brings the change into this plan.
     *
     * @param judgment what every action carries
     * @param revision the revision
     * @param reentry  where the plan re-enters
     */
    public record Reintegrate(Judgment judgment, Revision revision, Reentry reentry) implements Submit {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Reintegrate {
            Objects.requireNonNull(judgment, JUDGMENT);
            Objects.requireNonNull(revision, REVISION);
            Objects.requireNonNull(reentry, "reentry");
        }

        @Override
        public Action action() {
            return Action.REINTEGRATE_IN_PLAN;
        }

        @Override
        public Optional<Revision> revised() {
            return Optional.of(revision);
        }
    }

    /**
     * {@code split_change}: delivers the plan as two pull requests.
     *
     * @param judgment  what every action carries
     * @param revision  the revision
     * @param followUps the follow-up plans; the one of kind {@code split} takes the deferred deliverables
     */
    public record Split(Judgment judgment, Revision revision, List<FollowUpPlan> followUps) implements Submit {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Split {
            Objects.requireNonNull(judgment, JUDGMENT);
            Objects.requireNonNull(revision, REVISION);
            followUps = List.copyOf(followUps);
        }

        @Override
        public Action action() {
            return Action.SPLIT_CHANGE;
        }

        @Override
        public Optional<Revision> revised() {
            return Optional.of(revision);
        }
    }

    /**
     * {@code defer_to_follow_up_plan}: drops the affected part from this plan.
     *
     * @param judgment  what every action carries
     * @param revision  the revision
     * @param followUps the follow-up plans; the one of kind {@code deferred} takes the deferred deliverables
     */
    public record Defer(Judgment judgment, Revision revision, List<FollowUpPlan> followUps) implements Submit {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Defer {
            Objects.requireNonNull(judgment, JUDGMENT);
            Objects.requireNonNull(revision, REVISION);
            followUps = List.copyOf(followUps);
        }

        @Override
        public Action action() {
            return Action.DEFER_TO_FOLLOW_UP_PLAN;
        }

        @Override
        public Optional<Revision> revised() {
            return Optional.of(revision);
        }
    }

    /**
     * {@code wait_for_prerequisite}: holds the plan until a named prerequisite lands.
     *
     * @param judgment     what every action carries
     * @param prerequisite {@code pull_request:<number>}, {@code plan:<plan_id>} or {@code follow_up:<index>}
     * @param followUps    the follow-up plans; a {@code follow_up:<index>} prerequisite names one by its position
     */
    public record Wait(Judgment judgment, String prerequisite, List<FollowUpPlan> followUps) implements Submit {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the prerequisite has none of the three forms or names no follow-up of
         *                                  the submit
         */
        public Wait {
            Objects.requireNonNull(judgment, JUDGMENT);
            Objects.requireNonNull(prerequisite, "prerequisite");
            followUps = List.copyOf(followUps);
            if (!PREREQUISITE.matcher(prerequisite).matches()) {
                throw new IllegalArgumentException("'prerequisite' is pull_request:<number>, plan:<plan_id> or "
                        + "follow_up:<index>: " + prerequisite);
            }
            if (prerequisite.startsWith("follow_up:") && Integer.parseInt(reference(prerequisite)) > followUps.size()) {
                throw new IllegalArgumentException("'prerequisite' names no follow-up of the submit: " + prerequisite);
            }
        }

        @Override
        public Action action() {
            return Action.WAIT_FOR_PREREQUISITE;
        }

        /** @return the kind of the prerequisite: {@code pull_request}, {@code plan} or {@code follow_up} */
        public String kind() {
            return prerequisite.substring(0, prerequisite.indexOf(':'));
        }

        /** @return what the prerequisite names: the number, the plan id or the index */
        public String reference() {
            return reference(prerequisite);
        }

        private static String reference(String prerequisite) {
            return prerequisite.substring(prerequisite.indexOf(':') + 1);
        }
    }

    /**
     * {@code rebase_and_reverify_only}: keeps the outline and the tasks and integrates the base.
     *
     * @param judgment what every action carries
     */
    public record Rebase(Judgment judgment) implements Submit {

        /**
         * @throws NullPointerException if the judgment is {@code null}
         */
        public Rebase {
            Objects.requireNonNull(judgment, JUDGMENT);
        }

        @Override
        public Action action() {
            return Action.REBASE_AND_REVERIFY_ONLY;
        }
    }

    /**
     * {@code hand_back}: the plan ends handed back.
     *
     * @param judgment what every action carries
     */
    public record HandBack(Judgment judgment) implements Submit {

        /**
         * @throws NullPointerException if the judgment is {@code null}
         */
        public HandBack {
            Objects.requireNonNull(judgment, JUDGMENT);
        }

        @Override
        public Action action() {
            return Action.HAND_BACK;
        }
    }
}
