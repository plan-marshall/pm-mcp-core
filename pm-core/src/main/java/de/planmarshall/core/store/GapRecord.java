/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One entry of {@code gaps[]} in a plan's status document (Store Schemas § Gap Record): why the plan did not deliver
 * all of its outline, or did not end merged.
 *
 * @param cause         why the gap exists
 * @param gate          the gate or failure class the gap is about
 * @param policy        the remediation policy of a spent budget
 * @param budget        the budget that was spent; {@link Cause#EXHAUSTED} only
 * @param replanId      the re-planning whose decision or fallback recorded the gap, {@code RP-} and digits
 * @param followUpId    the follow-up plan a deferred deliverable moved to, {@code FU-} and digits;
 *                      {@link Cause#DELIVERABLE_REMOVED} only
 * @param queueTaskId   the task whose fallback the gap records
 * @param taskReason    why that task ended lost; only beside {@code queueTaskId}
 * @param condition     the condition whose retry budget was spent
 * @param stepOutCause  the cause of the server step-out; {@link Cause#STEPPED_OUT} only
 * @param questionId    the question record the gap belongs to
 * @param deliverableId the deliverable the gap is about, {@code D} and digits
 * @param requestId     a declined waiver request of the same gate
 * @param evidenceUri   the evidence of the gap
 * @param phase         the phase of the state that recorded the gap
 * @param stateId       the state that recorded it
 * @param recordedAt    when it was recorded
 * @since 0.1
 */
@Builder(toBuilder = true)
public record GapRecord(Cause cause, @Nullable String gate, @Nullable String policy, @Nullable String budget,
@Nullable String replanId, @Nullable String followUpId, @Nullable String queueTaskId,
@Nullable TaskReason taskReason, @Nullable String condition, @Nullable String stepOutCause,
@Nullable String questionId, @Nullable String deliverableId, @Nullable String requestId,
@Nullable String evidenceUri, String phase, String stateId, Instant recordedAt) {

    private static final Pattern QUEUE_TASK_ID = Pattern.compile("qt-[0-9a-f]{16}");
    private static final Pattern STEP_OUT_CAUSE = Pattern.compile("[a-z][a-z0-9_]*");
    private static final Pattern QUESTION_ID = Pattern.compile("Q-\\d{3,6}");
    private static final Pattern REQUEST_ID = Pattern.compile("WR-\\d+");

    /**
     * @throws NullPointerException     if the cause, the phase, the state or the instant is {@code null}
     * @throws IllegalArgumentException if an identifier lies outside its grammar, or a member stands beside a cause it
     *                                  does not belong to
     */
    public GapRecord {
        Objects.requireNonNull(cause, "cause");
        requireMatchIfPresent(ReplanRecord.REPLAN_ID, replanId, "replan_id");
        requireMatchIfPresent(ReplanRecord.FOLLOW_UP_ID, followUpId, "follow_up_id");
        requireMatchIfPresent(QUEUE_TASK_ID, queueTaskId, "queue_task_id");
        requireMatchIfPresent(STEP_OUT_CAUSE, stepOutCause, "step_out_cause");
        requireMatchIfPresent(QUESTION_ID, questionId, "question_id");
        requireMatchIfPresent(ReplanRecord.DELIVERABLE_ID, deliverableId, "deliverable_id");
        requireMatchIfPresent(REQUEST_ID, requestId, "request_id");
        requireOnlyWith(Cause.EXHAUSTED, cause, budget, "budget");
        requireOnlyWith(Cause.STEPPED_OUT, cause, stepOutCause, "step_out_cause");
        requireOnlyWith(Cause.DELIVERABLE_REMOVED, cause, followUpId, "follow_up_id");
        if (taskReason != null && queueTaskId == null) {
            throw new IllegalArgumentException("'task_reason' is given only with 'queue_task_id'");
        }
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(stateId, "stateId");
        Objects.requireNonNull(recordedAt, "recordedAt");
    }

    private static void requireMatchIfPresent(Pattern pattern, @Nullable String value, String member) {
        if (value != null) {
            ReplanRecord.requireMatch(pattern, value, member);
        }
    }

    private static void requireOnlyWith(Cause owner, Cause cause, @Nullable String value, String member) {
        if (value != null && cause != owner) {
            throw new IllegalArgumentException("'%s' is given only with the cause '%s', not with '%s'"
                    .formatted(member, owner.wireName(), cause.wireName()));
        }
    }

    /**
     * Why a gap exists: the closed list of Store Schemas § Gap Record.
     *
     * @since 0.1
     */
    public enum Cause implements WireNamed {

        /** A budget was spent, or a task ended without its required submission. */
        EXHAUSTED("exhausted"),

        /** A sub-workflow or the server stepped out. */
        STEPPED_OUT("stepped_out"),

        /** A closed decision a task submitted selected the fallback. */
        DECIDED("decided"),

        /** A task closed infeasible and its state took the fallback. */
        INFEASIBLE("infeasible"),

        /** The retry budget of a condition was spent. */
        CONDITION("condition"),

        /** The provider refused the merge action. */
        PROVIDER_REFUSED("provider_refused"),

        /** The asking variant leaves the merge to the operator; not a failure. */
        MERGE_BY_OPERATOR("merge_by_operator"),

        /** The change touches an operator path; not a failure. */
        OPERATOR_PATH("operator_path"),

        /** The plan ended on a local branch, because no push remote exists; not a failure. */
        LOCAL_ONLY("local_only"),

        /** The changed files could not be written to the main checkout. */
        FILES_NOT_APPLICABLE("files_not_applicable"),

        /** A re-planning removed or deferred a deliverable. */
        DELIVERABLE_REMOVED("deliverable_removed"),

        /** Every red required check is red at the base too. */
        BASELINE_RED("baseline_red"),

        /** The pull request was observed closed. */
        PR_CLOSED("pr_closed"),

        /** The pull request was observed merged without the plan's head. */
        PR_MERGED("pr_merged");

        private final String wireName;

        Cause(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of a record
         * @return the constant of that name; empty when the closed set has none
         */
        public static Optional<Cause> ofWireName(String wireName) {
            return WireNamed.of(values(), wireName);
        }
    }

    /**
     * Why the task a gap names ended lost.
     *
     * @since 0.1
     */
    public enum TaskReason implements WireNamed {

        /** Its attempts were spent. */
        ATTEMPTS_SPENT("attempts_spent"),

        /** Its role is not defined. */
        ROLE_UNDEFINED("role_undefined"),

        /** Its role has another model class. */
        CLASS_MISMATCH("class_mismatch"),

        /** Its role has no valid qualification record. */
        ROLE_UNQUALIFIED("role_unqualified"),

        /** The start-failure guard of its role holds. */
        ROLE_UNAVAILABLE("role_unavailable");

        private final String wireName;

        TaskReason(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName a value of a record
         * @return the constant of that name; empty when the closed set has none
         */
        public static Optional<TaskReason> ofWireName(String wireName) {
            return WireNamed.of(values(), wireName);
        }
    }
}
