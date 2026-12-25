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
import de.planmarshall.core.store.EpicRegisterItem;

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
    ChatRecord.SubjectKind kind();

    /**
     * @return the subject's own identifier
     */
    String id();

    /**
     * @return the record view of the subject, for the chat record store
     */
    default ChatRecord.Subject recordSubject() {
        return new ChatRecord.Subject(kind(), id());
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
            case StartPlan start -> new ChatRecord.Scope(ChatRecord.ScopeType.ENTRY, start.entryId());
            case StartEpic start -> new ChatRecord.Scope(ChatRecord.ScopeType.ENTRY, start.entryId());
            case Decision _, EndedPlan _ -> new ChatRecord.Scope(ChatRecord.ScopeType.WORKSPACE, null);
        };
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
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.PLAN;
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
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.EPIC;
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
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.DECOMPOSITION_DRAFT;
        }

        @Override
        public String id() {
            return epicId;
        }
    }

    /**
     * One register of an epic: its findings or its watches. Each register holds one chat at a time, so the subject's
     * id names the register beside the epic.
     *
     * @param epicId   the epic id
     * @param register which register of the epic
     * @since 0.1
     */
    record Register(String epicId, EpicRegisterItem.Register register) implements ChatSubject {

        /** @throws NullPointerException if a component is {@code null} */
        public Register {
            Objects.requireNonNull(epicId, "epicId");
            Objects.requireNonNull(register, "register");
        }

        @Override
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.REGISTER;
        }

        /** @return the epic id and the register's name, {@code <epic_id>.<register>} */
        @Override
        public String id() {
            return epicId + "." + register.wireName();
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
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.REGISTER_ITEM;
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
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.DECISION;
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
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.START_PLAN;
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
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.START_EPIC;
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
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.ENDED_PLAN;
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
        public ChatRecord.SubjectKind kind() {
            return ChatRecord.SubjectKind.ENDED_EPIC;
        }

        @Override
        public String id() {
            return epicId;
        }
    }
}
