/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.setup;

import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.store.ProjectMark;

/**
 * The start of a project's onboarding: it asks the machine onboarding's guard before anything of the requested checkout
 * is read (State Catalogue § Project Onboarding; Credentials &amp; Enrolment § Onboarding a Project as One Process,
 * PM-EXT-8, PM-WF-26). While the machine's first onboarding has not reached {@code onboard.completed}, the request is
 * refused with {@value SetupGate#MACHINE_NOT_ONBOARDED}, the HTTP status {@value SetupGate#CONFLICT}, the missing step
 * and the operator's two clients, and the checkout is never inspected.
 * <p>
 * The guard is {@link SetupGate#decide(SetupGate.Act, MachineOnboarding)}; this type adds no second gate. It wires the
 * call into the start and keeps the order the specification requires: the machine's state is decided first, so a
 * refusal cannot be masked by anything the checkout would have answered.
 *
 * @since 0.1
 */
@UtilityClass
public final class ProjectOnboardingStart {

    /**
     * The decision of one start request.
     *
     * @since 0.1
     */
    public sealed interface Decision permits Admitted, MachineNotOnboarded, CheckoutRefused {
    }

    /** The onboarding may open its entry for the checkout. */
    public record Admitted() implements Decision {
    }

    /**
     * The machine's first onboarding has not completed, so no project onboarding starts.
     *
     * @param reason      {@value SetupGate#MACHINE_NOT_ONBOARDED}
     * @param httpStatus  the status of the refusal over the local API
     * @param missingStep the step of the machine's onboarding that has not completed
     * @param clients     the operator's clients, where the onboarding goes on
     * @since 0.1
     */
    @Builder
    public record MachineNotOnboarded(String reason, int httpStatus, String missingStep, List<String> clients)
            implements Decision {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public MachineNotOnboarded {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(missingStep, "missingStep");
            clients = List.copyOf(clients);
        }
    }

    /**
     * The checkout itself cannot be onboarded, as the inspection of the checkout found it.
     *
     * @param reason the refusal's reason code, for example {@code enrolment_root_conflict}
     * @param detail what the inspection saw, for the operator
     * @since 0.1
     */
    public record CheckoutRefused(String reason, String detail) implements Decision {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public CheckoutRefused {
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(detail, "detail");
        }
    }

    /**
     * The inspection of the requested checkout, run only after the machine's guard admitted the start.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface CheckoutInspection {

        /**
         * @return the refusal of the checkout, or empty when the checkout may be onboarded
         */
        Optional<CheckoutRefused> inspect();
    }

    /**
     * Decides the start of a project's onboarding: the machine's guard first, the checkout after it.
     *
     * @param onboarding the machine's onboarding, read from the machine scope's status
     * @param checkout   the inspection of the requested checkout
     * @return the decision
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Decision start(MachineOnboarding onboarding, CheckoutInspection checkout) {
        Objects.requireNonNull(onboarding, "onboarding");
        Objects.requireNonNull(checkout, "checkout");
        return switch (gate(onboarding)) {
            case SetupGate.Refused(var reason, var httpStatus, var missingStep, var clients) ->
                new MachineNotOnboarded(reason, httpStatus, missingStep, clients);
            case SetupGate.Admitted _ -> checkout.inspect().map(Decision.class::cast).orElseGet(Admitted::new);
        };
    }

    /**
     * The onboarding's identity mark read at {@code project.identity}, delegating to {@link ProjectMarkActs#propose}:
     * the letters by the proposal rule over the id and the active projects, the least-used colour and no glyph. The
     * form calls this read before the operator confirms or changes the mark.
     *
     * @param projectId      the project id being onboarded
     * @param activeProjects the active projects of the machine, excluding the project being onboarded
     * @return the proposed mark
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static ProjectMark proposeIdentityMark(String projectId, List<ProjectMarkActs.ActiveProject> activeProjects) {
        return ProjectMarkActs.propose(projectId, activeProjects);
    }

    /**
     * The onboarding's identity mark act at {@code project.identity}, delegating to
     * {@link ProjectMarkActs#setAtIdentity}: it refuses a pair in use with the free alternatives and announces
     * {@code project.mark_changed} for an accepted mark; the onboarding writes the returned mark to the enrolment at
     * {@code project.enrol}.
     *
     * @param projectId      the project id being onboarded
     * @param requested      the mark the operator confirmed or chose
     * @param activeProjects the active projects of the machine, excluding the project being onboarded
     * @param events         where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static ProjectMarkActs.Result setIdentityMark(String projectId, ProjectMark requested,
            List<ProjectMarkActs.ActiveProject> activeProjects, IdentityMarkAnnouncer events) {
        return ProjectMarkActs.setAtIdentity(projectId, requested, activeProjects, events);
    }

    /**
     * Restores an archived project's identity mark, delegating to {@link ProjectMarkActs#restoreArchived} with the
     * same refusal as {@link #setIdentityMark} and no stored previous mark.
     *
     * @param projectId      the archived project being restored
     * @param requested      the mark to restore
     * @param activeProjects the currently active projects of the machine
     * @param events         where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static ProjectMarkActs.Result restoreIdentityMark(String projectId, ProjectMark requested,
            List<ProjectMarkActs.ActiveProject> activeProjects, IdentityMarkAnnouncer events) {
        return restoreIdentityMark(projectId, requested, null, activeProjects, events);
    }

    /**
     * Restores an archived project's identity mark with the mark its record carried before archival, delegating to
     * {@link ProjectMarkActs#restoreArchived} with the same refusal as {@link #setIdentityMark}.
     *
     * @param projectId      the archived project being restored
     * @param requested      the mark to restore
     * @param previous       the mark the archived record carried; {@code null} when it carried none
     * @param activeProjects the currently active projects of the machine
     * @param events         where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument other than {@code previous} or an element is {@code null}
     */
    public static ProjectMarkActs.Result restoreIdentityMark(String projectId, ProjectMark requested,
            @Nullable ProjectMark previous, List<ProjectMarkActs.ActiveProject> activeProjects,
            IdentityMarkAnnouncer events) {
        return ProjectMarkActs.restoreArchived(projectId, requested, previous, activeProjects, events);
    }

    /** Asks the machine onboarding's one guard; the start builds no second gate. */
    private static SetupGate.Decision gate(MachineOnboarding onboarding) {
        return SetupGate.decide(SetupGate.Act.START_PROJECT_ONBOARDING, onboarding);
    }
}
