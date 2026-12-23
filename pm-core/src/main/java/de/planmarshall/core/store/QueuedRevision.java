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

import java.util.Objects;
import java.util.regex.Pattern;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The revision of a plan the operator accepted in a chat and that waits for the plan's next task boundary, the
 * {@code queued_revision} member of the workflow state store (PM-WF-24; Phase Workflows § Revision from a Chat, Next
 * Task Boundary; State Catalogue § Chatting with the Planning Role, Apply paths).
 * <p>
 * A plan holds at most one: the member is set when the accepted revision passed its guards, and cleared when the
 * revision is applied, refused at its boundary, or lapses. The record names the chat and the turn of the accepted
 * proposal, the subject of that chat (the plan's own chat or a decision's), and the point the revision applies at as
 * a message key. Whether the chat is still open is derived on read from the chat's state and is no member of the
 * record. The revision itself stays in the chat's turn; the record carries no part of it.
 *
 * @param chatId  the chat whose proposal the operator accepted
 * @param turnId  the turn of the accepted proposal
 * @param subject the subject of that chat
 * @param applies the point the revision applies at
 * @since 0.1
 */
@Builder
public record QueuedRevision(String chatId, String turnId, Subject subject, Applies applies) {

    /** The message key of a revision that applies after the task that runs. */
    public static final String AFTER_TASK = "chat.applies.after_task";

    /** The message key of a revision that applies when the paused plan is started. */
    public static final String ON_START = "chat.applies.on_start";

    private static final Pattern TASK_ID = Pattern.compile("TASK-\\d{3,}");

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the chat or the turn id is blank
     */
    public QueuedRevision {
        requireNonBlank(chatId, "queued_revision.chat_id");
        requireNonBlank(turnId, "queued_revision.turn_id");
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(applies, "applies");
    }

    /**
     * @param chatId a chat id
     * @param turnId a turn id
     * @return whether the record names that chat and that turn
     */
    public boolean names(String chatId, String turnId) {
        return this.chatId.equals(chatId) && this.turnId.equals(turnId);
    }

    /** The kind of the subject of the chat that proposed a revision of a plan. */
    public enum SubjectKind implements WireNamed {

        /** The plan's own chat. */
        PLAN("plan"),

        /** The chat of a decision of the plan. */
        DECISION("decision");

        private final String wireName;

        SubjectKind(String wireName) {
            this.wireName = wireName;
        }

        @Override
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The subject of the chat that proposed the revision.
     *
     * @param kind the kind of the subject
     * @param id   the plan id, or the id of the decision
     */
    public record Subject(SubjectKind kind, String id) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the id is blank
         */
        public Subject {
            Objects.requireNonNull(kind, "kind");
            requireNonBlank(id, "queued_revision.subject.id");
        }
    }

    /**
     * The point a queued revision applies at, as a message key with its argument.
     *
     * @param key    {@value QueuedRevision#AFTER_TASK} or {@value QueuedRevision#ON_START}
     * @param taskId the plan task after which the revision applies; {@code null} for {@value QueuedRevision#ON_START}
     */
    public record Applies(String key, @Nullable String taskId) {

        /**
         * @throws NullPointerException     if the key is {@code null}
         * @throws IllegalArgumentException if the key is neither of the two, or the task id is not named exactly for
         *                                  {@value QueuedRevision#AFTER_TASK}, or is no plan task id
         */
        public Applies {
            Objects.requireNonNull(key, "key");
            if (!AFTER_TASK.equals(key) && !ON_START.equals(key)) {
                throw new IllegalArgumentException("'queued_revision.applies.key' is %s or %s: %s"
                        .formatted(AFTER_TASK, ON_START, key));
            }
            if (AFTER_TASK.equals(key) != (taskId != null)) {
                throw new IllegalArgumentException(
                        "'queued_revision.applies' names its task exactly for the key " + AFTER_TASK);
            }
            if (taskId != null && !TASK_ID.matcher(taskId).matches()) {
                throw new IllegalArgumentException("'queued_revision.applies.args.task_id' is no plan task id: "
                        + taskId);
            }
        }

        /**
         * @param taskId the plan task that runs
         * @return the point after that task
         */
        public static Applies afterTask(String taskId) {
            return new Applies(AFTER_TASK, Objects.requireNonNull(taskId, "taskId"));
        }

        /** @return the point at which the paused plan is started */
        public static Applies onStart() {
            return new Applies(ON_START, null);
        }
    }

    private static void requireNonBlank(String value, String member) {
        Objects.requireNonNull(value, member);
        if (value.isBlank()) {
            throw new IllegalArgumentException("'%s' is not blank".formatted(member));
        }
    }
}
