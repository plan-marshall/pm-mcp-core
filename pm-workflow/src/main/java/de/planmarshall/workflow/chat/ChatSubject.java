/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import java.util.Objects;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChatRecord;

/**
 * The closed set of subjects a chat can be about (state-catalogue.adoc § Chatting with the Planning Role).
 * <p>
 * A subject names its kind and id: a plan, an epic, the decomposition's draft, an epic's register or one of its items,
 * a decision, a start's entry of a plan or of an epic, an ended plan or an ended epic. A decision also names who raised
 * it and, for a task-raised decision, the role of the asking task, because its routing differs by raiser.
 *
 * @since 0.1
 */
public sealed interface ChatSubject
        permits ChatSubject.Plan, ChatSubject.Epic, ChatSubject.DecompositionDraft, ChatSubject.Register,
        ChatSubject.RegisterItem, ChatSubject.Decision, ChatSubject.StartPlan, ChatSubject.StartEpic,
        ChatSubject.EndedPlan, ChatSubject.EndedEpic {

    /**
     * @return the kind of the subject
     */
    Kind kind();

    /**
     * @return the subject's own identifier
     */
    String id();

    /**
     * @return the record view of the subject, for the chat record store
     */
    default ChatRecord.Subject recordSubject() {
        var recordKind = ChatRecord.SubjectKind.fromWireName(kind().wireName()).orElseThrow();
        return new ChatRecord.Subject(recordKind, id());
    }

    /**
     * @return the record view of the subject's scope, which locates its chat directory
     */
    default ChatRecord.Scope recordScope() {
        return switch (this) {
            case Plan plan -> new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, plan.planId());
            case Epic epic -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, epic.epicId());
            case DecompositionDraft draft -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, draft.epicId());
            case Register register -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, register.epicId());
            case RegisterItem item -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, item.epicId());
            case Decision decision -> decisionScope(decision.subject());
            case StartPlan _, StartEpic _, EndedPlan _, EndedEpic _ ->
                new ChatRecord.Scope(ChatRecord.ScopeType.WORKSPACE, null);
        };
    }

    private static ChatRecord.Scope decisionScope(@Nullable ChatSubject subject) {
        if (subject == null) {
            return new ChatRecord.Scope(ChatRecord.ScopeType.WORKSPACE, null);
        }
        return switch (subject) {
            case Plan plan -> new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, plan.planId());
            case Epic epic -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, epic.epicId());
            case DecompositionDraft draft -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, draft.epicId());
            case Register register -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, register.epicId());
            case RegisterItem item -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, item.epicId());
            case EndedEpic epic -> new ChatRecord.Scope(ChatRecord.ScopeType.EPIC, epic.epicId());
            case Decision _, StartPlan _, StartEpic _, EndedPlan _ ->
                new ChatRecord.Scope(ChatRecord.ScopeType.WORKSPACE, null);
        };
    }

    /**
     * The closed kind of a chat subject.
     *
     * @since 0.1
     */
    enum Kind {
        /** A live plan. */
        PLAN("plan"),
        /** A live epic. */
        EPIC("epic"),
        /** An epic's decomposition draft. */
        DECOMPOSITION_DRAFT("decomposition_draft"),
        /** An epic's register. */
        REGISTER("register"),
        /** One item of an epic's register. */
        REGISTER_ITEM("register_item"),
        /** A decision. */
        DECISION("decision"),
        /** A plan's start entry. */
        START_PLAN("start_plan"),
        /** An epic's start entry. */
        START_EPIC("start_epic"),
        /** An ended plan. */
        ENDED_PLAN("ended_plan"),
        /** An ended epic. */
        ENDED_EPIC("ended_epic");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in the chat record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Who raised a decision, which decides a decision's planning role.
     *
     * @since 0.1
     */
    enum Raiser {
        /** A worker task asked. */
        TASK("task"),
        /** A server rule raised it. */
        SERVER_RULE("server_rule"),
        /** A quorum escalated it. */
        QUORUM("quorum"),
        /** The setup workflow raised a workspace decision. */
        SETUP_WORKFLOW("setup_workflow");

        private final String wireName;

        Raiser(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the raiser in the record */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * A plan.
     *
     * @param planId the plan id
     * @since 0.1
     */
    record Plan(String planId) implements ChatSubject {

        /** @throws NullPointerException if the id is {@code null} */
        public Plan {
            Objects.requireNonNull(planId, "planId");
        }

        @Override
        public Kind kind() {
            return Kind.PLAN;
        }

        @Override
        public String id() {
            return planId;
        }
    }

    /**
     * An epic.
     *
     * @param epicId the epic id
     * @since 0.1
     */
    record Epic(String epicId) implements ChatSubject {

        /** @throws NullPointerException if the id is {@code null} */
        public Epic {
            Objects.requireNonNull(epicId, "epicId");
        }

        @Override
        public Kind kind() {
            return Kind.EPIC;
        }

        @Override
        public String id() {
            return epicId;
        }
    }

    /**
     * An epic's decomposition draft.
     *
     * @param epicId the epic id
     * @since 0.1
     */
    record DecompositionDraft(String epicId) implements ChatSubject {

        /** @throws NullPointerException if the id is {@code null} */
        public DecompositionDraft {
            Objects.requireNonNull(epicId, "epicId");
        }

        @Override
        public Kind kind() {
            return Kind.DECOMPOSITION_DRAFT;
        }

        @Override
        public String id() {
            return epicId;
        }
    }

    /**
     * An epic's register.
     *
     * @param epicId the epic id
     * @since 0.1
     */
    record Register(String epicId) implements ChatSubject {

        /** @throws NullPointerException if the id is {@code null} */
        public Register {
            Objects.requireNonNull(epicId, "epicId");
        }

        @Override
        public Kind kind() {
            return Kind.REGISTER;
        }

        @Override
        public String id() {
            return epicId;
        }
    }

    /**
     * One item of an epic's register.
     *
     * @param epicId the epic id, which locates the register
     * @param itemId the register item id
     * @since 0.1
     */
    record RegisterItem(String epicId, String itemId) implements ChatSubject {

        /**
         * @throws NullPointerException if the epic or item id is {@code null}
         */
        public RegisterItem {
            Objects.requireNonNull(epicId, "epicId");
            Objects.requireNonNull(itemId, "itemId");
        }

        @Override
        public Kind kind() {
            return Kind.REGISTER_ITEM;
        }

        @Override
        public String id() {
            return itemId;
        }
    }

    /**
     * A decision. A task-raised decision routes to the role of the asking task; a server-rule or quorum decision
     * routes to its subject's planning role; a workspace decision the setup's workflow raised has no planning role.
     *
     * @param decisionId the decision id
     * @param subject    the decision's subject; {@code null} for a workspace decision
     * @param raiser     who raised the decision
     * @param askingRole the role of the asking task for a task-raised decision; {@code null} for every other raiser
     * @since 0.1
     */
    @Builder
    record Decision(String decisionId, @Nullable ChatSubject subject, Raiser raiser,
    @Nullable String askingRole) implements ChatSubject {

        /**
         * @throws NullPointerException     if the decision id or raiser is {@code null}
         * @throws IllegalArgumentException if a task-raised decision names no asking role, or another raiser names one
         */
        public Decision {
            Objects.requireNonNull(decisionId, "decisionId");
            Objects.requireNonNull(raiser, "raiser");
            if ((raiser == Raiser.TASK) != (askingRole != null)) {
                throw new IllegalArgumentException(
                        "A decision names its asking role exactly when a task raised it: " + decisionId);
            }
        }

        @Override
        public Kind kind() {
            return Kind.DECISION;
        }

        @Override
        public String id() {
            return decisionId;
        }
    }

    /**
     * A start's entry of a plan.
     *
     * @param entryId the entry id
     * @since 0.1
     */
    record StartPlan(String entryId) implements ChatSubject {

        /** @throws NullPointerException if the id is {@code null} */
        public StartPlan {
            Objects.requireNonNull(entryId, "entryId");
        }

        @Override
        public Kind kind() {
            return Kind.START_PLAN;
        }

        @Override
        public String id() {
            return entryId;
        }
    }

    /**
     * A start's entry of an epic.
     *
     * @param entryId the entry id
     * @since 0.1
     */
    record StartEpic(String entryId) implements ChatSubject {

        /** @throws NullPointerException if the id is {@code null} */
        public StartEpic {
            Objects.requireNonNull(entryId, "entryId");
        }

        @Override
        public Kind kind() {
            return Kind.START_EPIC;
        }

        @Override
        public String id() {
            return entryId;
        }
    }

    /**
     * An ended plan.
     *
     * @param planId the plan id
     * @since 0.1
     */
    record EndedPlan(String planId) implements ChatSubject {

        /** @throws NullPointerException if the id is {@code null} */
        public EndedPlan {
            Objects.requireNonNull(planId, "planId");
        }

        @Override
        public Kind kind() {
            return Kind.ENDED_PLAN;
        }

        @Override
        public String id() {
            return planId;
        }
    }

    /**
     * An ended epic.
     *
     * @param epicId the epic id
     * @since 0.1
     */
    record EndedEpic(String epicId) implements ChatSubject {

        /** @throws NullPointerException if the id is {@code null} */
        public EndedEpic {
            Objects.requireNonNull(epicId, "epicId");
        }

        @Override
        public Kind kind() {
            return Kind.ENDED_EPIC;
        }

        @Override
        public String id() {
            return epicId;
        }
    }
}
