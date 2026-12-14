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
import java.util.Optional;

import de.planmarshall.core.role.EffectiveRole;
import de.planmarshall.core.role.RoleForm;
import de.planmarshall.core.role.RoleResolution;
import de.planmarshall.core.role.RoleResolver;
import de.planmarshall.workflow.model.QualificationLookup;

/**
 * Routes a chat subject to its planning role and decides whether chat is offered or disabled with a reason
 * (state-catalogue.adoc § Chatting with the Planning Role, Routing; model-work/01-roles-and-configuration.adoc).
 * <p>
 * A subject's planning role is resolved through the project's {@link RoleResolver}, exactly as the model caller
 * resolves a role, and the effective configuration must hold a valid qualification record through the
 * {@link QualificationLookup}. A missing or invalid role disables chat with {@code role_undefined}; a role without a
 * valid record disables it with {@code role_unqualified}; a decision the setup's workflow raised has no planning role
 * and is disabled with {@code no_planning_role}.
 *
 * @since 0.1
 */
public final class ChatRouting {

    /** The planning role of a plan and of an ended plan. */
    public static final String REPLAN = "replan";

    /** The planning role of an epic, its decomposition, its review and an ended epic. */
    public static final String DECOMPOSE = "decompose";

    /** The planning role of a start's plan entry. */
    public static final String REFINE = "refine";

    private final RoleResolver roles;
    private final QualificationLookup qualifications;

    /**
     * @param roles          the resolver of the project's effective role set
     * @param qualifications the qualification lookup of the role records
     */
    public ChatRouting(RoleResolver roles, QualificationLookup qualifications) {
        this.roles = Objects.requireNonNull(roles, "roles");
        this.qualifications = Objects.requireNonNull(qualifications, "qualifications");
    }

    /**
     * @param subject the subject the chat is about
     * @return the routed role and its effective configuration, or the reason chat is disabled
     */
    public Route route(ChatSubject subject) {
        Objects.requireNonNull(subject, "subject");
        var roleName = planningRole(subject);
        if (roleName.isEmpty()) {
            return new Route.Disabled(DisabledReason.NO_PLANNING_ROLE,
                    "the workspace decision was raised by the setup workflow and has no planning role");
        }
        var role = roleName.get();
        var resolution = roles.resolve(role);
        if (resolution instanceof RoleResolution.Undefined undefined) {
            return new Route.Disabled(DisabledReason.ROLE_UNDEFINED, undefined.detail());
        }
        var effective = ((RoleResolution.Defined) resolution).role();
        var qualified = qualifications.qualifiedForm(role, effective.qualificationDigest(), effective.form());
        if (qualified.isEmpty()) {
            return new Route.Disabled(DisabledReason.ROLE_UNQUALIFIED,
                    "no valid qualification record covers the role's qualification digest");
        }
        return new Route.Enabled(role, effective, qualified.get());
    }

    private static Optional<String> planningRole(ChatSubject subject) {
        return switch (subject) {
            case ChatSubject.Plan _, ChatSubject.EndedPlan _ -> Optional.of(REPLAN);
            case ChatSubject.Epic _, ChatSubject.DecompositionDraft _, ChatSubject.Register _,
                ChatSubject.RegisterItem _, ChatSubject.EndedEpic _, ChatSubject.StartEpic _ ->
                Optional.of(DECOMPOSE);
            case ChatSubject.StartPlan _ -> Optional.of(REFINE);
            case ChatSubject.Decision decision -> decisionRole(decision);
        };
    }

    private static Optional<String> decisionRole(ChatSubject.Decision decision) {
        return switch (decision.raiser()) {
            case TASK -> Optional.ofNullable(decision.askingRole());
            case SETUP_WORKFLOW -> Optional.empty();
            case SERVER_RULE, QUORUM -> decision.subject() == null
                    ? Optional.empty()
                    : planningRole(decision.subject());
        };
    }

    /**
     * The result of routing a chat subject.
     *
     * @since 0.1
     */
    public sealed interface Route {

        /**
         * The chat is offered and routed to a qualified role.
         *
         * @param role            the routed role's name
         * @param configuration   the effective configuration that qualified
         * @param qualifiedForm   the form the qualification record qualifies (the artifact's, or {@code fresh} when a
         *                        warm artifact qualifies only fresh)
         * @since 0.1
         */
        record Enabled(String role, EffectiveRole configuration, RoleForm qualifiedForm) implements Route {
        }

        /**
         * The chat is offered disabled with the reason.
         *
         * @param reason the closed disabled reason
         * @param detail the detail that names the cause
         * @since 0.1
         */
        record Disabled(DisabledReason reason, String detail) implements Route {
        }
    }

    /**
     * Why chat is offered disabled.
     *
     * @since 0.1
     */
    public enum DisabledReason {
        /** The routed role does not exist or is invalid. */
        ROLE_UNDEFINED("role_undefined"),
        /** No valid qualification record covers the routed role. */
        ROLE_UNQUALIFIED("role_unqualified"),
        /** The subject has no planning role. */
        NO_PLANNING_ROLE("no_planning_role");

        private final String wireName;

        DisabledReason(String wireName) {
            this.wireName = wireName;
        }

        /** @return the reason code shown to the clients */
        public String wireName() {
            return wireName;
        }
    }
}
