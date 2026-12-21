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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ActiveIdentity;
import de.planmarshall.core.config.IdentityMarkRules;
import de.planmarshall.core.config.ProjectMarkProposal;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.store.IdentityColour;
import de.planmarshall.core.store.IdentityMarkRefusal;
import de.planmarshall.core.store.ProjectMark;

/**
 * The acts that set a project's identity mark (Provenance items 4 to 7; deliverable 3(c) for the event): the read the
 * form calls for the proposal, the act {@value #ACT_NAME} at {@code project.identity}, in the project's settings and
 * on the restore of an archived project, and the event {@code project.mark_changed} each accepted change announces.
 * <p>
 * The mark is kept on the enrolment record; the acts decide the uniqueness rule and announce the change, and the
 * caller writes the returned mark to the record. The pair of the letters is unique among the active projects of the
 * machine; a used pair is refused with the free alternatives and announces nothing. The restore of an archived
 * project uses the same refusal, and the pair of an archived project is free again because only active projects are
 * handed in.
 *
 * @since 0.1
 */
@UtilityClass
public final class ProjectMarkActs {

    /** The wire name of the act that sets a project's identity mark. */
    public static final String ACT_NAME = "set_identity_mark";

    private static final String PROJECT_ID = "projectId";
    private static final String ACTIVE_PROJECTS = "activeProjects";
    private static final String ACTIVE_PROJECTS_ELEMENT = "activeProjects element";
    private static final String REQUESTED = "requested";
    private static final String EVENTS = "events";

    /**
     * One active project of the machine as the acts read it.
     *
     * @param projectId the project id
     * @param mark      the project's current mark; {@code null} when it carries none
     * @since 0.1
     */
    public record ActiveProject(String projectId, @Nullable ProjectMark mark) {

        /** @throws NullPointerException if the project id is {@code null} */
        public ActiveProject {
            Objects.requireNonNull(projectId, PROJECT_ID);
        }
    }

    /** The result of an identity mark act: the applied mark or the refusal. */
    public sealed interface Result permits Applied, Refused {
    }

    /**
     * The mark was applied.
     *
     * @param mark     the applied mark
     * @param previous the mark before the change; {@code null} when the project carried none
     * @since 0.1
     */
    public record Applied(ProjectMark mark, @Nullable ProjectMark previous) implements Result {

        /** @throws NullPointerException if the mark is {@code null} */
        public Applied {
            Objects.requireNonNull(mark, "mark");
        }
    }

    /**
     * The mark was refused because its letters pair is in use.
     *
     * @param refusal the refusal naming the holder and the free alternatives
     * @since 0.1
     */
    public record Refused(IdentityMarkRefusal refusal) implements Result {

        /** @throws NullPointerException if the refusal is {@code null} */
        public Refused {
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    /**
     * Proposes the mark for a project id: the letters by the proposal rule over the id and the other active projects,
     * and the least-used colour among the active projects of the machine. This is a read the form calls before the
     * act; it announces nothing.
     *
     * @param projectId      the project id to propose the letters for
     * @param activeProjects the active projects other than the one proposed
     * @return the proposed mark, naming no glyph
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static ProjectMark propose(String projectId, List<ActiveProject> activeProjects) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        Objects.requireNonNull(activeProjects, ACTIVE_PROJECTS);
        var identities = new ArrayList<ActiveIdentity>();
        var colours = new ArrayList<IdentityColour>();
        for (var active : activeProjects) {
            Objects.requireNonNull(active, ACTIVE_PROJECTS_ELEMENT);
            identities.add(new ActiveIdentity(active.projectId(),
                    active.mark() == null ? null : active.mark().letters()));
            if (active.mark() != null) {
                colours.add(active.mark().colour());
            }
        }
        return ProjectMarkProposal.propose(projectId, identities, colours);
    }

    /**
     * Sets the project's mark at {@code project.identity}. The project is not active yet, so the other active
     * projects are the ones of the machine; the accepted change announces {@code project.mark_changed} with no old
     * pair.
     *
     * @param projectId      the project id being onboarded
     * @param requested      the mark the operator confirmed or chose
     * @param activeProjects the active projects of the machine, excluding the project being onboarded
     * @param events         where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result setAtIdentity(String projectId, ProjectMark requested, List<ActiveProject> activeProjects,
            IdentityMarkAnnouncer events) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        Objects.requireNonNull(requested, REQUESTED);
        Objects.requireNonNull(activeProjects, ACTIVE_PROJECTS);
        Objects.requireNonNull(events, EVENTS);
        return apply(projectId, requested, activeProjects, null, events);
    }

    /**
     * Restores the mark of an archived project: it uses the same refusal as {@link #setAtIdentity}, and the pair of
     * the archived project is free again because it is not among the active projects. The accepted change announces
     * {@code project.mark_changed} with no old pair.
     *
     * @param projectId      the archived project being restored
     * @param requested      the mark to restore
     * @param activeProjects the currently active projects of the machine
     * @param events         where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result restoreArchived(String projectId, ProjectMark requested, List<ActiveProject> activeProjects,
            IdentityMarkAnnouncer events) {
        return restoreArchived(projectId, requested, null, activeProjects, events);
    }

    /**
     * Restores the mark of an archived project that carried a stored mark before it was archived: it uses the same
     * refusal as {@link #setAtIdentity}, and the accepted change announces {@code project.mark_changed} with the
     * stored mark's letters as the old pair (or no old pair when {@code previous} is {@code null}).
     *
     * @param projectId      the archived project being restored
     * @param requested      the mark to restore
     * @param previous       the mark the archived record carried; {@code null} when it carried none
     * @param activeProjects the currently active projects of the machine
     * @param events         where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument other than {@code previous} or an element is {@code null}
     */
    public static Result restoreArchived(String projectId, ProjectMark requested, @Nullable ProjectMark previous,
            List<ActiveProject> activeProjects, IdentityMarkAnnouncer events) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        Objects.requireNonNull(requested, REQUESTED);
        Objects.requireNonNull(activeProjects, ACTIVE_PROJECTS);
        Objects.requireNonNull(events, EVENTS);
        return apply(projectId, requested, activeProjects, previous, events);
    }

    /**
     * Changes the project's mark in its settings. The project's own pair is not a conflict with itself; another
     * active project's pair is refused with the free alternatives. The accepted change announces
     * {@code project.mark_changed} with the old and the new pair.
     *
     * @param projectId      the project whose mark changes
     * @param requested      the new mark
     * @param activeProjects the active projects of the machine, including the project when it is active
     * @param events         where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result changeInSettings(String projectId, ProjectMark requested,
            List<ActiveProject> activeProjects, IdentityMarkAnnouncer events) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        Objects.requireNonNull(requested, REQUESTED);
        Objects.requireNonNull(activeProjects, ACTIVE_PROJECTS);
        Objects.requireNonNull(events, EVENTS);
        var others = new ArrayList<ActiveProject>();
        @Nullable ProjectMark previous = null;
        var found = false;
        for (var active : activeProjects) {
            Objects.requireNonNull(active, ACTIVE_PROJECTS_ELEMENT);
            if (projectId.equals(active.projectId())) {
                previous = active.mark();
                found = true;
            } else {
                others.add(active);
            }
        }
        if (!found) {
            throw new IllegalArgumentException(
                    "The project whose mark changes is not among the active projects: " + projectId);
        }
        return apply(projectId, requested, others, previous, events);
    }

    private static Result apply(String projectId, ProjectMark requested, List<ActiveProject> otherActive,
            @Nullable ProjectMark previous, IdentityMarkAnnouncer events) {
        var identities = new ArrayList<ActiveIdentity>();
        for (var active : otherActive) {
            Objects.requireNonNull(active, ACTIVE_PROJECTS_ELEMENT);
            identities.add(new ActiveIdentity(active.projectId(),
                    active.mark() == null ? null : active.mark().letters()));
        }
        var refusal = IdentityMarkRules.pairInUse(projectId, requested.letters(), identities);
        if (refusal.isPresent()) {
            return new Refused(refusal.get());
        }
        events.announce(IdentityMarkEvent.PROJECT_MARK_CHANGED, projectId,
                previous == null ? null : previous.letters(), requested.letters());
        return new Applied(requested, previous);
    }
}
