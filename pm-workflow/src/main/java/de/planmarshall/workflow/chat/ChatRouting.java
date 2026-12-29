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
import de.planmarshall.core.role.HarnessProfile.ToolSet;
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
 * valid record disables it with {@code role_unqualified}, and so does a configuration whose harness runs no
 * {@code read_only} class or declares no resource tools, the detail naming the harness; a decision the setup's
 * workflow raised has no planning role and is disabled with {@code no_planning_role}. The resource tools are asked
 * last, after the {@code read_only} class and the tool set, so an earlier reason is not hidden.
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

    /** The detail of {@link DisabledReason#NO_PLANNING_ROLE}, which no role and no harness explains further. */
    public static final String NO_PLANNING_ROLE_DETAIL =
            "the workspace decision was raised by the setup workflow and has no planning role";

    private final RoleResolver roles;
    private final QualificationLookup qualifications;
    private final ReadOnlyContract contract;

    /**
     * @param roles          the resolver of the project's effective role set
     * @param qualifications the qualification lookup of the role records
     * @param contract       what holds a chat's worker read-only on this platform
     */
    public ChatRouting(RoleResolver roles, QualificationLookup qualifications, ReadOnlyContract contract) {
        this.contract = Objects.requireNonNull(contract, "contract");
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
            return new Route.Disabled(DisabledReason.NO_PLANNING_ROLE, NO_PLANNING_ROLE_DETAIL);
        }
        var role = roleName.get();
        var resolution = roles.resolve(role);
        if (resolution instanceof RoleResolution.Undefined undefined) {
            return new Route.Disabled(DisabledReason.ROLE_UNDEFINED, undefined.detail());
        }
        var effective = ((RoleResolution.Defined) resolution).role();
        var asked = subject instanceof ChatSubject.EndedPlan || subject instanceof ChatSubject.EndedEpic
                ? RoleForm.FRESH
                : RoleForm.WARM;
        var qualified = qualifications.qualifiedForm(role, effective.qualificationDigest(), asked);
        if (qualified.isEmpty()) {
            return new Route.Disabled(DisabledReason.ROLE_UNQUALIFIED,
                    "no valid qualification record covers the role's qualification digest");
        }
        var toolSet = contract.readOnlyToolSet(effective.harness()).orElse(null);
        if (toolSet == null) {
            // narrowed or not, a chat's worker is launched in the read_only class, which this harness does not run
            return new Route.Disabled(DisabledReason.ROLE_UNQUALIFIED,
                    "the harness '%s' runs no read_only class, which a chat's worker is launched in"
                            .formatted(effective.harness()));
        }
        if (!contract.confines() && toolSet != ToolSet.ENFORCED) {
            return new Route.Disabled(DisabledReason.TOOL_SET_ADVISORY,
                    "the platform confines no job and the read_only tool set of '%s' is not enforced"
                            .formatted(effective.harness()));
        }
        if (!contract.declaresResourceTools(effective.harness())) {
            // asked last, so no earlier reason is hidden: the worker is primed with URIs it could not read
            return new Route.Disabled(DisabledReason.ROLE_UNQUALIFIED,
                    "the harness '%s' declares no resource tools, which a chat's worker reads its subject with"
                            .formatted(effective.harness()));
        }
        return new Route.Enabled(role, effective, qualified.get());
    }

    /**
     * What holds a chat's worker to reading (State Catalogue, The Chat Worker; Model Work § Tool Sets): the platform's
     * confinement, which grants the worker no write, and where the platform confines no job the harness's
     * {@code read_only} tool set with the daemon's binding. The assembly implements it from the platform's
     * {@code confinement} and the harness profiles.
     *
     * @since 0.1
     */
    public interface ReadOnlyContract {

        /** @return whether the platform confines a job; {@code false} for {@code confinement: unavailable} */
        boolean confines();

        /**
         * @param harness the routed role's effective harness
         * @return how far the harness holds a {@code read_only} worker to its tools; empty when the harness runs no
         *         {@code read_only} class
         */
        Optional<ToolSet> readOnlyToolSet(String harness);

        /**
         * Whether the harness gives a headless worker the tools that read a {@code pm://} resource: a chat's worker
         * is primed with the URIs of what its core does not hold, and one that cannot read them answers from its
         * core alone (State Catalogue, Chatting with the Planning Role, <i>Pulled by URI</i>).
         *
         * @param harness the routed role's effective harness
         * @return whether the harness's profile declares at least one {@code headless.resource_tools} entry
         */
        boolean declaresResourceTools(String harness);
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
         * @param qualifiedForm   the form the chat is served in: {@code warm}, the chat's own generation, whatever
         *                        the form of the role's artifact; {@code fresh}, a worker per turn, where only the
         *                        fresh form qualifies and for a chat about ended work
         * @since 0.1
         */
        record Enabled(String role, EffectiveRole configuration, RoleForm qualifiedForm) implements Route {
        }

        /**
         * The chat is offered disabled with the reason.
         *
         * @param reason the closed disabled reason
         * @param detail the detail that names the cause, the harness where the harness is it; every offer of the chat
         *               carries it beside the reason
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
        /**
         * No configuration of the routed role qualifies for a chat: no valid qualification record covers it, or its
         * harness runs no {@code read_only} class or declares no resource tools.
         */
        ROLE_UNQUALIFIED("role_unqualified"),
        /** The subject has no planning role. */
        NO_PLANNING_ROLE("no_planning_role"),
        /** The platform confines no job and the harness's {@code read_only} tool set is only advisory. */
        TOOL_SET_ADVISORY("tool_set_advisory");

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
