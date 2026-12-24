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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;

/**
 * One entry of {@code replans[]} in a plan's status document (PM-WF-17, PM-WF-24): the record of one judged
 * re-planning trigger, or of one revision the operator accepted in a chat with the planning role.
 * <p>
 * Who decided fixes the form: a record of the task or of the server fallback carries the trigger it judged, and a
 * record of the operator carries the chat whose proposal was accepted and no trigger, because a chat raises none. The
 * outcome is {@code null} while the re-planning unit runs and names the unit's exit once it returned. The record is
 * charged against the re-planning budget when the task decided it or a task ran for it ({@link #charged()}).
 *
 * @param replanId        the re-planning, {@code RP-} and digits
 * @param trigger         the judged trigger; {@code null} for a revision of the operator's chat
 * @param decidedBy       who decided
 * @param chat            the chat whose proposal the operator accepted; {@code null} unless the operator decided
 * @param queueTaskId     the re-planning task, {@code qt-} and 16 hex digits; {@code null} for a fallback taken
 *                        without a task and for the operator's revision
 * @param fallbackReason  why the fallback was taken; {@code null} otherwise, and for a fallback the closed reasons do
 *                        not name
 * @param action          the action taken
 * @param reentry         where a re-integration re-enters; {@code null} for every other action
 * @param rationale       the rationale of the task or the chat, at most 2000 characters; {@code null} for a fallback
 * @param deliverables    the deliverable changes of the revision, in its order; empty without a revision
 * @param newTaskIds      the plan tasks the revision created, in their order; empty when it created none
 * @param followUpIds     the follow-up plans the re-planning recorded, in their order; empty when it recorded none
 * @param prerequisite    the prerequisite the plan waits for; {@code null} unless the action waits for one
 * @param splitRef        the preserved ref of a split change; {@code null} for every other action
 * @param instanceVersion the plan instance version the revision composed, at least 1; {@code null} when it composed
 *                        none
 * @param outcome         the exit of the re-planning unit; {@code null} while it runs
 * @param recordedAt      when the record was written
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ReplanRecord(String replanId, @Nullable ReplanTrigger trigger, DecidedBy decidedBy,
@Nullable Chat chat, @Nullable String queueTaskId, @Nullable FallbackReason fallbackReason, Action action,
@Nullable Reentry reentry, @Nullable String rationale, List<DeliverableChange> deliverables,
List<String> newTaskIds, List<String> followUpIds, @Nullable Prerequisite prerequisite, @Nullable String splitRef,
@Nullable Integer instanceVersion, @Nullable Outcome outcome, Instant recordedAt) {

    /** The longest rationale the schema admits, in characters. */
    public static final int MAX_RATIONALE = 2000;

    static final Pattern REPLAN_ID = Pattern.compile("RP-\\d+");
    static final Pattern FOLLOW_UP_ID = Pattern.compile("FU-\\d+");
    static final Pattern DELIVERABLE_ID = Pattern.compile("D\\d+");
    private static final Pattern QUEUE_TASK_ID = Pattern.compile("qt-[0-9a-f]{16}");
    private static final Pattern TASK_ID = Pattern.compile("TASK-\\d{3,}");
    private static final Pattern DEVICE_ID = Pattern.compile("dev-[0-9a-f]{12}");

    /**
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if an identifier lies outside its grammar, the rationale is too long, the
     *                                  instance version is below 1, a record of the operator carries a trigger or
     *                                  no chat, or a record of the task or the fallback carries no trigger
     */
    public ReplanRecord {
        requireMatch(REPLAN_ID, replanId, "replan_id");
        Objects.requireNonNull(decidedBy, "decidedBy");
        Objects.requireNonNull(action, "action");
        if (decidedBy == DecidedBy.OPERATOR) {
            if (trigger != null) {
                throw new IllegalArgumentException("'trigger' is null for a revision the operator decided");
            }
            if (chat == null) {
                throw new IllegalArgumentException("'chat' is required for a revision the operator decided");
            }
        } else if (trigger == null) {
            throw new IllegalArgumentException(
                    "'trigger' is required for a re-planning the %s decided".formatted(decidedBy.wireName()));
        }
        if (queueTaskId != null) {
            requireMatch(QUEUE_TASK_ID, queueTaskId, "queue_task_id");
        }
        if (rationale != null && rationale.codePointCount(0, rationale.length()) > MAX_RATIONALE) {
            throw new IllegalArgumentException("'rationale' is longer than %d characters".formatted(MAX_RATIONALE));
        }
        deliverables = deliverables == null ? List.of() : List.copyOf(deliverables);
        newTaskIds = newTaskIds == null ? List.of() : List.copyOf(newTaskIds);
        newTaskIds.forEach(taskId -> requireMatch(TASK_ID, taskId, "new_task_ids"));
        followUpIds = followUpIds == null ? List.of() : List.copyOf(followUpIds);
        followUpIds.forEach(followUpId -> requireMatch(FOLLOW_UP_ID, followUpId, "follow_up_ids"));
        if (instanceVersion != null && instanceVersion < 1) {
            throw new IllegalArgumentException("'instance_version' is at least 1: " + instanceVersion);
        }
        Objects.requireNonNull(recordedAt, "recordedAt");
    }

    /**
     * Whether the record is charged against the re-planning budget: the task decided it, or a task ran for it and
     * closed without a valid submit. A fallback taken without a task and a revision of the operator's chat are not.
     *
     * @return whether the record counts against {@code replan_budget}
     */
    public boolean charged() {
        return decidedBy == DecidedBy.TASK || queueTaskId != null;
    }

    /**
     * @param kind        a trigger kind
     * @param evidenceKey an evidence key of that kind
     * @return whether the record judged a trigger of that kind and key
     * @throws NullPointerException if an argument is {@code null}
     */
    public boolean judged(ReplanTrigger.Kind kind, String evidenceKey) {
        return trigger != null && trigger.names(kind, evidenceKey);
    }

    /** @return the judged trigger; empty for a revision of the operator's chat */
    public Optional<ReplanTrigger> judgedTrigger() {
        return Optional.ofNullable(trigger);
    }

    /** @return the exit of the re-planning unit; empty while it runs */
    public Optional<Outcome> exit() {
        return Optional.ofNullable(outcome);
    }

    static void requireMatch(Pattern pattern, String value, String member) {
        Objects.requireNonNull(value, member);
        if (!pattern.matcher(value).matches()) {
            throw new IllegalArgumentException("'%s' does not match %s: %s".formatted(member, pattern, value));
        }
    }

    /**
     * Who decided a re-planning.
     *
     * @since 0.1
     */
    public enum DecidedBy implements WireNamed {

        /** The submit of the re-planning task. */
        TASK("task"),

        /** The trigger's conservative fallback, taken without a task or after the task closed without a submit. */
        FALLBACK("fallback"),

        /** A revision the operator accepted in a chat. */
        OPERATOR("operator");

        private final String wireName;

        DecidedBy(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Why the conservative fallback was taken.
     *
     * @since 0.1
     */
    public enum FallbackReason implements WireNamed {

        /** The re-planning budget of the plan is spent. */
        BUDGET_SPENT("budget_spent"),

        /** The plan's lane has no outline to revise. */
        NO_OUTLINE("no_outline"),

        /** The re-planning role has no valid qualification record. */
        ROLE_UNQUALIFIED("role_unqualified"),

        /** The re-planning role is not defined. */
        ROLE_UNDEFINED("role_undefined"),

        /** The role's class does not fit the task. */
        CLASS_MISMATCH("class_mismatch"),

        /** The start-failure guard of the role holds. */
        ROLE_UNAVAILABLE("role_unavailable"),

        /** The task spent its attempts. */
        ATTEMPTS_SPENT("attempts_spent"),

        /** The task closed infeasible. */
        INFEASIBLE("infeasible");

        private final String wireName;

        FallbackReason(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The action a re-planning took.
     *
     * @since 0.1
     */
    public enum Action implements WireNamed {

        /** The change is brought into this plan. */
        REINTEGRATE_IN_PLAN("reintegrate_in_plan"),

        /** The plan is delivered as two pull requests. */
        SPLIT_CHANGE("split_change"),

        /** The affected part is dropped from this plan. */
        DEFER_TO_FOLLOW_UP_PLAN("defer_to_follow_up_plan"),

        /** The plan holds until a prerequisite lands. */
        WAIT_FOR_PREREQUISITE("wait_for_prerequisite"),

        /** The base is integrated and the outline and tasks are kept. */
        REBASE_AND_REVERIFY_ONLY("rebase_and_reverify_only"),

        /** The plan is handed back. */
        HAND_BACK("hand_back"),

        /** A fallback that continued the plan where it stood. */
        CONTINUE("continue");

        private final String wireName;

        Action(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Where a re-integration re-enters the plan.
     *
     * @since 0.1
     */
    public enum Reentry implements WireNamed {

        /** Phase 5, at the next envelope. */
        EXECUTE("execute"),

        /** The outline, through the loop-back to it. */
        OUTLINE("outline");

        private final String wireName;

        Reentry(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * What a revision does with a deliverable.
     *
     * @since 0.1
     */
    public enum Change implements WireNamed {

        /** The deliverable stays as it is. */
        KEPT("kept"),

        /** The deliverable stays with changed outline fields. */
        AMENDED("amended"),

        /** The deliverable is new. */
        NEW("new"),

        /** The deliverable moves to a follow-up plan. */
        DEFERRED("deferred"),

        /** The deliverable is dropped. */
        REMOVED("removed");

        private final String wireName;

        Change(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }

        /** @return whether the change takes the deliverable out of the plan */
        public boolean moves() {
            return this == DEFERRED || this == REMOVED;
        }

        /** @return whether the change carries the outline fields of a first outline */
        public boolean revises() {
            return this == AMENDED || this == NEW;
        }
    }

    /**
     * The exit of the re-planning unit.
     *
     * @since 0.1
     */
    public enum Outcome implements WireNamed {

        /** The plan continues where it stood. */
        DONE("done"),

        /** The plan re-enters Phase 5 with new plan tasks. */
        REENTERED("reentered"),

        /** The plan takes the loop-back to the outline. */
        REAUTHOR("reauthor"),

        /** The plan is handed back. */
        HAND_BACK("hand_back"),

        /** A sub-workflow stepped out. */
        STEPPED_OUT("stepped_out");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The origin of a revision the operator accepted in a chat (PM-WF-24): the chat's task, the operator's channel
     * and device, and the chat and the turn of the accepted proposal.
     *
     * @param queueTaskId the chat task whose proposal was accepted, {@code qt-} and 16 hex digits
     * @param channel     the operator's channel
     * @param deviceId    the paired device of a web operator, {@code dev-} and 12 hex digits; {@code null} otherwise
     * @param chatId      the chat the revision was proposed in
     * @param turnId      the turn of the accepted proposal
     * @since 0.1
     */
    @Builder
    public record Chat(String queueTaskId, Channel channel, @Nullable String deviceId, ChatId chatId,
    TurnId turnId) {

        /**
         * @throws NullPointerException     if the task, the channel, the chat or the turn is {@code null}
         * @throws IllegalArgumentException if an identifier lies outside its grammar
         */
        public Chat {
            requireMatch(QUEUE_TASK_ID, queueTaskId, "chat.queue_task_id");
            Objects.requireNonNull(channel, "channel");
            if (deviceId != null) {
                requireMatch(DEVICE_ID, deviceId, "chat.device_id");
            }
            Objects.requireNonNull(chatId, "chatId");
            Objects.requireNonNull(turnId, "turnId");
        }

        /**
         * The operator's channel of a chat.
         *
         * @since 0.1
         */
        public enum Channel implements WireNamed {

            /** The command line client. */
            CLI("cli"),

            /** The web client. */
            WEB("web");

            private final String wireName;

            Channel(String wireName) {
                this.wireName = wireName;
            }

            @Override
            public String wireName() {
                return wireName;
            }
        }
    }

    /**
     * What a revision does with one deliverable.
     *
     * @param deliverableId the deliverable, {@code D} and digits
     * @param change        what the revision does with it
     * @since 0.1
     */
    public record DeliverableChange(String deliverableId, Change change) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the id lies outside its grammar
         */
        public DeliverableChange {
            requireMatch(DELIVERABLE_ID, deliverableId, "deliverable_id");
            Objects.requireNonNull(change, "change");
        }
    }

    /**
     * The prerequisite a plan waits for and the bound of the wait. The deadline is the persisted start plus the
     * declared wait, so a restart never extends it.
     *
     * @param kind          what the prerequisite is
     * @param ref           the pull request number, the plan id or the follow-up id; never blank
     * @param waitStartedAt when the wait began
     * @param deadlineAt    when the wait expires
     * @param outcome       how the wait ended; {@code null} while the plan waits
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Prerequisite(Kind kind, String ref, Instant waitStartedAt, Instant deadlineAt,
    @Nullable WaitOutcome outcome) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the ref is blank or the deadline lies before the start
         */
        public Prerequisite {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(ref, "ref");
            if (ref.isBlank()) {
                throw new IllegalArgumentException("'prerequisite.ref' must not be blank");
            }
            Objects.requireNonNull(waitStartedAt, "waitStartedAt");
            Objects.requireNonNull(deadlineAt, "deadlineAt");
            if (deadlineAt.isBefore(waitStartedAt)) {
                throw new IllegalArgumentException("'prerequisite.deadline_at' lies before 'wait_started_at'");
            }
        }

        /**
         * What a prerequisite is.
         *
         * @since 0.1
         */
        public enum Kind implements WireNamed {

            /** An open pull request of the repository. */
            PULL_REQUEST("pull_request"),

            /** A running plan of the project. */
            PLAN("plan"),

            /** A follow-up of the same submit, staged as a row of the plan's epic. */
            FOLLOW_UP("follow_up");

            private final String wireName;

            Kind(String wireName) {
                this.wireName = wireName;
            }

            @Override
            public String wireName() {
                return wireName;
            }
        }

        /**
         * How the wait for a prerequisite ended.
         *
         * @since 0.1
         */
        public enum WaitOutcome implements WireNamed {

            /** The prerequisite merged, or its plan ended merged. */
            LANDED("landed"),

            /** The prerequisite closed unmerged, or its plan ended otherwise. */
            CLOSED("closed"),

            /** The declared wait passed. */
            EXPIRED("expired");

            private final String wireName;

            WaitOutcome(String wireName) {
                this.wireName = wireName;
            }

            @Override
            public String wireName() {
                return wireName;
            }
        }
    }
}
