/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.decision;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecisionBlocks;
import de.planmarshall.core.store.DecisionLog;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.QuestionLog;
import de.planmarshall.core.store.QuestionRecord;
import de.planmarshall.workflow.chat.ChatRouting;

/**
 * The scopes in which a decision is asked (Model Work § Question Records &amp; Decisions; Domain Extensions § Setup
 * Questions; State Catalogue § {@code decision.announce}): a plan, an epic, the workspace scope of a project's setup and
 * the pending entry of a start. The setup and the entry share the plan path through the same states, the same question
 * record and the same decision log; only their subject, the stores they write, what they block and the chat they offer
 * differ:
 * <ul>
 * <li>the setup announces the project ({@code project}), holds its lines in the workspace's
 * {@code questions.jsonl} and {@code decision-log.jsonl} and blocks {@code setup}, never a plan;</li>
 * <li>the entry announces the entry ({@code entry}), holds its lines in the entry's {@code questions.jsonl} and
 * {@code decision-log.jsonl} and blocks {@code entry}, never a plan; its stores move into the new scope at
 * {@code start.create-scope};</li>
 * <li>a setup decision the workflow raised itself has no planning role, so its chat is offered disabled with the reason
 * {@code no_planning_role}; a decision a worker asked routes to the asking role, as a plan's does;</li>
 * <li>an answer changes the plan's intent, and records an intent amendment, only in a plan scope and only in phases 3
 * to 6 or for a task question.</li>
 * </ul>
 * The logic is pure: the caller supplies the scope, the asking role, the kind of a pending entry and the routed role's
 * {@link RoleState}.
 *
 * @since 0.1
 */
@UtilityClass
public class DecisionScopes {

    /** The chat is disabled because the subject has no planning role: a question the setup raised itself. */
    public static final String NO_PLANNING_ROLE = ChatRouting.DisabledReason.NO_PLANNING_ROLE.wireName();

    /** The chat is disabled because the routed role does not exist or is invalid. */
    public static final String ROLE_UNDEFINED = ChatRouting.DisabledReason.ROLE_UNDEFINED.wireName();

    /** The chat is disabled because no configuration of the routed role qualifies. */
    public static final String ROLE_UNQUALIFIED = ChatRouting.DisabledReason.ROLE_UNQUALIFIED.wireName();

    /** The reason of a chat whose routed harness takes its read-only tool set as advice on an unconfined platform. */
    public static final String TOOL_SET_ADVISORY = ChatRouting.DisabledReason.TOOL_SET_ADVISORY.wireName();

    /** The planning role of a plan's subject. */
    public static final String PLAN_PLANNING_ROLE = ChatRouting.REPLAN;

    /** The planning role of an epic's subject. */
    public static final String EPIC_PLANNING_ROLE = ChatRouting.DECOMPOSE;

    /** The planning role of a plan's start entry. */
    public static final String ENTRY_PLANNING_ROLE = ChatRouting.REFINE;

    private static final String PROJECT_ID = "projectId";

    private static final Set<String> INTENT_PHASES = Set.of("phase-3-outline", "phase-4-plan", "phase-5-execute",
            "phase-sanity-check", "phase-6-finalize");

    /** The kind of a start's pending entry, which decides the entry's planning role. */
    public enum EntryKind {

        /** A plan's entry, whose planning role is {@code refine}. */
        PLAN(ENTRY_PLANNING_ROLE),
        /** An epic's entry, whose planning role is {@code decompose}. */
        EPIC(EPIC_PLANNING_ROLE);

        private final String planningRole;

        EntryKind(String planningRole) {
            this.planningRole = planningRole;
        }

        /** @return the planning role of an entry of this kind */
        public String planningRole() {
            return planningRole;
        }
    }

    /** Whether the routed role exists and qualifies. */
    public enum RoleState {

        /** The routed role is defined and a configuration of it qualifies. */
        QUALIFIES,
        /** The routed role is defined but no configuration of it qualifies. */
        UNQUALIFIED,
        /** The routed role does not exist or is invalid. */
        UNDEFINED,
        /**
         * The routed role qualifies, but the platform confines no job and the routed harness takes the chat's
         * read-only tool set as advice only.
         */
        TOOL_SET_ADVISORY
    }

    /**
     * What the routing of a decision's chat found: the state of the routed role and, where it does not qualify, the
     * detail that names the cause, which the offer hands on.
     *
     * @param state  whether the routed role exists and qualifies
     * @param detail the routing's detail; {@code null} for {@link RoleState#QUALIFIES} alone
     * @since 0.1
     */
    public record RoutedRole(RoleState state, @Nullable String detail) {

        /**
         * @throws NullPointerException     if the state is {@code null}
         * @throws IllegalArgumentException if a role that qualifies has a detail or another one has none
         */
        public RoutedRole {
            Objects.requireNonNull(state, "state");
            if (state == RoleState.QUALIFIES ? detail != null : detail == null || detail.isBlank()) {
                throw new IllegalArgumentException("A role that does not qualify, and no other, has a detail");
            }
        }

        /** @return a routed role that exists and qualifies */
        public static RoutedRole qualifies() {
            return new RoutedRole(RoleState.QUALIFIES, null);
        }

        /**
         * The routed role of a chat: what {@link ChatRouting#route} answered for the decision's subject, so a
         * decision's chat is disabled for the reason the routing found and with its detail, a harness without resource
         * tools included.
         *
         * @param route the result of routing the decision's chat
         * @return the routed role the chat offer is built from
         * @throws NullPointerException     if the route is {@code null}
         * @throws IllegalArgumentException if the route is disabled for a subject without a planning role, which
         *                                  {@link Scope#chat} decides from the scope and not from a role state
         */
        public static RoutedRole of(ChatRouting.Route route) {
            Objects.requireNonNull(route, "route");
            return switch (route) {
                case ChatRouting.Route.Enabled _ -> qualifies();
                case ChatRouting.Route.Disabled disabled -> new RoutedRole(switch (disabled.reason()) {
                    case ROLE_UNQUALIFIED -> RoleState.UNQUALIFIED;
                    case ROLE_UNDEFINED -> RoleState.UNDEFINED;
                    case TOOL_SET_ADVISORY -> RoleState.TOOL_SET_ADVISORY;
                    case NO_PLANNING_ROLE -> throw new IllegalArgumentException(
                            "A subject without a planning role has no role state");
                }, disabled.detail());
            };
        }
    }

    /**
     * The kind of subject a decision is announced with.
     *
     * @since 0.1
     */
    public enum SubjectKind {

        /** A plan, addressed by its plan id. */
        PLAN("plan"),
        /** An epic, addressed by its epic id. */
        EPIC("epic"),
        /** A project's setup, addressed by its project id. */
        PROJECT("project"),
        /** A start's pending entry, addressed by its entry id. */
        ENTRY("entry");

        private final String wireName;

        SubjectKind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the subject kind in an announcement */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The subject a decision is announced with.
     *
     * @param kind the kind of subject
     * @param ref  the plan id, the epic id, the project id or the entry id
     * @since 0.1
     */
    public record Subject(SubjectKind kind, String ref) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Subject {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(ref, "ref");
        }
    }

    /**
     * Whether the decision offers a chat, with its routed role or with the closed reason it is disabled and its detail.
     *
     * @param offered        whether the chat is offered
     * @param role           the routed planning role when offered; {@code null} when disabled
     * @param disabledReason one of {@link #NO_PLANNING_ROLE}, {@link #ROLE_UNDEFINED}, {@link #ROLE_UNQUALIFIED}
     *                       (no qualification record, no {@code read_only} class or no resource tools on the routed
     *                       harness) or {@link #TOOL_SET_ADVISORY} when disabled; {@code null} when offered
     * @param disabledDetail the cause in words, which names the harness where the harness is the cause, when disabled;
     *                       {@code null} when offered
     * @since 0.1
     */
    @Builder
    public record ChatOffer(boolean offered, @Nullable String role, @Nullable String disabledReason,
    @Nullable String disabledDetail) {

        /**
         * @throws IllegalArgumentException if an offered chat names no role or a reason or a detail, or a disabled chat
         *                                  names no reason, no detail or a role
         */
        public ChatOffer {
            if (offered && (missing(role) || disabledReason != null || disabledDetail != null)) {
                throw new IllegalArgumentException("An offered chat names its role and no disabled reason or detail");
            }
            if (!offered && (missing(disabledReason) || missing(disabledDetail) || role != null)) {
                throw new IllegalArgumentException("A disabled chat names its reason, its detail and no role");
            }
        }

        /**
         * @param role the routed planning role
         * @return the offered chat
         */
        public static ChatOffer offered(String role) {
            return new ChatOffer(true, role, null, null);
        }

        /**
         * @param reason the closed reason the chat is disabled with
         * @param detail the detail that names the cause
         * @return the disabled chat
         */
        public static ChatOffer disabled(String reason, String detail) {
            return new ChatOffer(false, null, reason, detail);
        }

        private static boolean missing(@Nullable String text) {
            return text == null || text.isBlank();
        }
    }

    /**
     * One scope of a decision: its journal scope, the pending entry when it is an entry, and its project.
     *
     * @param scope     the journal scope whose stores the decision writes
     * @param entryId   the pending entry whose stores the decision writes; {@code null} for a plan, an epic or the
     *                  workspace's setup
     * @param projectId the project the scope belongs to
     * @since 0.1
     */
    public record Scope(JournalScope scope, @Nullable EntryId entryId, String projectId) {

        /**
         * @throws NullPointerException     if the scope or the project id is {@code null}
         * @throws IllegalArgumentException if the journal scope takes no operator decision, or a pending entry is named
         *                                  for another scope than the workspace
         */
        public Scope {
            Objects.requireNonNull(scope, "scope");
            Objects.requireNonNull(projectId, PROJECT_ID);
            if (projectId.isBlank()) {
                throw new IllegalArgumentException("The project id is not blank");
            }
            if (entryId != null && scope.type() != JournalScopeType.WORKSPACE) {
                throw new IllegalArgumentException(
                        "The pending entry belongs to the workspace scope, not to " + scope.type().wireName());
            }
            if (scope.type() == JournalScopeType.MACHINE || scope.type() == JournalScopeType.LESSONS) {
                throw new IllegalArgumentException(
                        "The " + scope.type().wireName() + " scope takes no operator decision");
            }
        }

        /** @return the kind of scope the decision belongs to */
        public DecisionBlocks.ScopeKind kind() {
            if (entryId != null) {
                return DecisionBlocks.ScopeKind.ENTRY;
            }
            return switch (scope.type()) {
                case PLAN -> DecisionBlocks.ScopeKind.PLAN;
                case EPIC -> DecisionBlocks.ScopeKind.EPIC;
                case WORKSPACE -> DecisionBlocks.ScopeKind.SETUP;
                case MACHINE, LESSONS -> throw new IllegalStateException("no operator decision scope");
            };
        }

        /** @return the question log of the scope: the workspace's, the entry's or the plan's or epic's */
        public QuestionLog questionLog() {
            return entryId == null ? new QuestionLog(scope) : QuestionLog.ofEntry(scope, entryId);
        }

        /** @return the decision log of the scope: the workspace's, the entry's or the plan's or epic's */
        public DecisionLog decisionLog() {
            return entryId == null ? new DecisionLog(scope) : DecisionLog.ofEntry(scope, entryId);
        }

        /**
         * @return the subject the decision is announced with: the project for the setup, the entry for an entry, the
         *         plan or the epic by its id
         */
        public Subject announcement() {
            return switch (kind()) {
                case PLAN -> new Subject(SubjectKind.PLAN, Objects.requireNonNull(scope.scopeId(), "plan id"));
                case EPIC -> new Subject(SubjectKind.EPIC, Objects.requireNonNull(scope.scopeId(), "epic id"));
                case SETUP -> new Subject(SubjectKind.PROJECT, projectId);
                case ENTRY -> new Subject(SubjectKind.ENTRY, Objects.requireNonNull(entryId, "entry id").value());
            };
        }

        /**
         * Derives what a decision of this scope blocks on every read. A setup or an entry decision holds its own
         * scope only; a declaration that would make it hold a plan or an epic is refused.
         *
         * @param otherRunnableWork whether the scope has runnable work beside the decision
         * @param askingTaskWaits   whether the asking task waits for the answer
         * @param declared          the value a server-raised class declares; {@code null} for a worker's question
         * @return the value the decision shows
         * @throws IllegalArgumentException if a setup or entry declaration would hold a plan or an epic
         */
        public DecisionBlocks blocks(boolean otherRunnableWork, boolean askingTaskWaits,
                @Nullable DecisionBlocks declared) {
            var blocks = DecisionBlocks.derive(kind(), otherRunnableWork, askingTaskWaits, declared);
            if ((kind() == DecisionBlocks.ScopeKind.SETUP || kind() == DecisionBlocks.ScopeKind.ENTRY)
                    && (blocks == DecisionBlocks.PLAN || blocks == DecisionBlocks.EPIC)) {
                throw new IllegalArgumentException(
                        "a " + kind().name().toLowerCase(Locale.ROOT) + " decision never holds a plan");
            }
            return blocks;
        }

        /**
         * The chat offer of a decision of this scope. A decision a worker asked routes to the asking role; a decision
         * a server raised routes to the subject's planning role (the entry's kind names its role: {@code refine} for a
         * plan's entry, {@code decompose} for an epic's). The setup's workflow-raised question has no planning role
         * and offers the chat disabled with {@link #NO_PLANNING_ROLE}.
         *
         * @param askingRole  the role of the task that asked; {@code null} for a server-raised question
         * @param entryKind   the kind of a pending entry; {@code null} for every other scope and ignored for a
         *                    worker-asked decision
         * @param routedRole  whether the routed role exists and qualifies, with the detail where it does not
         * @return the chat offer
         * @throws IllegalArgumentException if a server-raised entry decision names no entry kind
         */
        public ChatOffer chat(@Nullable String askingRole, @Nullable EntryKind entryKind, RoutedRole routedRole) {
            Objects.requireNonNull(routedRole, "routedRole");
            var role = askingRole != null ? askingRole : planningRole(entryKind);
            if (role == null) {
                return ChatOffer.disabled(NO_PLANNING_ROLE, ChatRouting.NO_PLANNING_ROLE_DETAIL);
            }
            var detail = routedRole.detail();
            if (detail == null) {
                return ChatOffer.offered(role);
            }
            return ChatOffer.disabled(switch (routedRole.state()) {
                case UNQUALIFIED -> ROLE_UNQUALIFIED;
                case UNDEFINED -> ROLE_UNDEFINED;
                case TOOL_SET_ADVISORY -> TOOL_SET_ADVISORY;
                case QUALIFIES -> throw new IllegalStateException("A role that qualifies has no detail");
            }, detail);
        }

        private @Nullable String planningRole(@Nullable EntryKind entryKind) {
            return switch (kind()) {
                case PLAN -> PLAN_PLANNING_ROLE;
                case EPIC -> EPIC_PLANNING_ROLE;
                case ENTRY -> {
                    if (entryKind == null) {
                        throw new IllegalArgumentException("A server-raised entry decision names its entry kind");
                    }
                    yield entryKind.planningRole();
                }
                case SETUP -> null;
            };
        }

        /**
         * Whether an answer to the given asked line changes the plan's intent and records an intent amendment: only
         * in a plan scope, and there in phases 3 to 6 or for a task question.
         *
         * @param asked the asked line of the decision's first question
         * @return whether the answer records an amendment
         */
        public boolean changesPlanIntent(QuestionRecord asked) {
            Objects.requireNonNull(asked, "asked");
            if (kind() != DecisionBlocks.ScopeKind.PLAN) {
                return false;
            }
            return asked.questionClass() == QuestionRecord.QuestionClass.TASK
                    || (asked.phase() != null && INTENT_PHASES.contains(asked.phase()));
        }
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param planId    the plan
     * @return the plan scope
     */
    public static Scope plan(Path base, String projectId, String planId) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        return new Scope(JournalScope.plan(base, projectId, planId), null, projectId);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param epicId    the epic
     * @return the epic scope
     */
    public static Scope epic(Path base, String projectId, String epicId) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        return new Scope(JournalScope.epic(base, projectId, epicId), null, projectId);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @return the workspace scope of the project's setup
     */
    public static Scope setup(Path base, String projectId) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        return new Scope(JournalScope.workspace(base, projectId), null, projectId);
    }

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param entryId   the pending entry of a start
     * @return the entry scope
     */
    public static Scope entry(Path base, String projectId, EntryId entryId) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        Objects.requireNonNull(entryId, "entryId");
        return new Scope(JournalScope.workspace(base, projectId), entryId, projectId);
    }

    /**
     * Resolves the scope kind of a journal scope and an optional entry, as the question endpoint resolves it.
     *
     * @param base      the base directory of the runtime
     * @param projectId the project
     * @param scope     the journal scope
     * @param entryId   the pending entry; {@code null} for the scope's own decisions
     * @return the scope
     */
    public static Scope of(Path base, String projectId, JournalScope scope, @Nullable EntryId entryId) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(projectId, PROJECT_ID);
        return new Scope(scope, entryId, projectId);
    }
}
