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
import java.util.Optional;
import java.util.function.Consumer;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.ActiveIdentity;
import de.planmarshall.core.config.IdentityMarkRules;
import de.planmarshall.core.config.ProjectMarkProposal;
import de.planmarshall.core.service.AnnouncedMark;
import de.planmarshall.core.service.IdentityMarkAnnouncer;
import de.planmarshall.core.service.IdentityMarkEvent;
import de.planmarshall.core.store.IdentityColour;
import de.planmarshall.core.store.IdentityMarkRefusal;
import de.planmarshall.core.store.ProjectEnrolment;
import de.planmarshall.core.store.ProjectMark;

/**
 * The acts that set a project's identity mark (Provenance items 4 to 7; deliverable 3(c) for the event): the read the
 * form calls for the proposal, the act {@value #ACT_NAME} at {@code project.identity} and in the project's settings,
 * and the event {@code project.mark_changed} each accepted change announces.
 * <p>
 * The mark is kept on the enrolment record. An act decides the uniqueness rule, calls the owning write the caller hands
 * in, and announces the change only after that write returned; a refused pair is neither written nor announced. The
 * pair of the letters is unique among the active projects of the machine. The acts are given the machine's enrolments,
 * released ones included, and read from each record whether it is active: the pair of an archived project is free again
 * whatever list a caller hands in, and a released project that is onboarded again meets the same refusal. The enrolment
 * write checks the pair once
 * more under its locks ({@code Enrolments.enrol} of {@code pm-runtime}), because another project can take it between
 * an act and that write.
 *
 * @since 0.1
 */
@UtilityClass
public final class ProjectMarkActs {

    /** The wire name of the act that sets a project's identity mark. */
    public static final String ACT_NAME = "set_identity_mark";

    private static final String PROJECT_ID = "projectId";
    private static final String ENROLMENTS = "enrolments";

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
     * and the least-used colour among them. This is a read the form calls before the act; it announces nothing.
     *
     * @param projectId  the project id to propose the letters for
     * @param enrolments the enrolments of the machine; released ones and the project's own do not count
     * @return the proposed mark, naming no glyph
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static ProjectMark propose(String projectId, List<ProjectEnrolment> enrolments) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        var colours = new ArrayList<IdentityColour>();
        var others = otherActive(projectId, enrolments);
        for (var other : others) {
            var mark = other.mark();
            if (mark != null) {
                colours.add(mark.colour());
            }
        }
        return ProjectMarkProposal.propose(projectId, identities(others), colours);
    }

    /**
     * Sets the project's mark at {@code project.identity}. The accepted change announces {@code project.mark_changed}
     * with no old mark, or with the one its earlier enrolment carries when a released project is onboarded again.
     *
     * @param projectId  the project id being onboarded
     * @param requested  the mark the operator confirmed or chose
     * @param enrolments the enrolments of the machine, released ones included
     * @param write      the owning write of the accepted mark; what it throws ends the act unannounced
     * @param events     where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Result setAtIdentity(String projectId, ProjectMark requested, List<ProjectEnrolment> enrolments,
            Consumer<ProjectMark> write, IdentityMarkAnnouncer events) {
        var previous = own(projectId, enrolments).map(ProjectEnrolment::mark).orElse(null);
        return apply(projectId, requested, enrolments, previous, write, events);
    }

    /**
     * Changes the project's mark in its settings. The project's own pair is not a conflict with itself; another
     * active project's pair is refused with the free alternatives. The accepted change announces
     * {@code project.mark_changed} with the old and the new mark.
     *
     * @param projectId  the project whose mark changes
     * @param requested  the new mark
     * @param enrolments the enrolments of the machine, the project's own among them
     * @param write      the owning write of the accepted mark; what it throws ends the act unannounced
     * @param events     where the change is announced
     * @return the applied mark or the refusal
     * @throws NullPointerException     if an argument or an element is {@code null}
     * @throws IllegalArgumentException if the project is not among the active projects
     */
    public static Result changeInSettings(String projectId, ProjectMark requested, List<ProjectEnrolment> enrolments,
            Consumer<ProjectMark> write, IdentityMarkAnnouncer events) {
        var own = own(projectId, enrolments).filter(enrolment -> !enrolment.isReleased())
                .orElseThrow(() -> new IllegalArgumentException(
                        "The project whose mark changes is not among the active projects: " + projectId));
        return apply(projectId, requested, enrolments, own.mark(), write, events);
    }

    private static Result apply(String projectId, ProjectMark requested, List<ProjectEnrolment> enrolments,
            @Nullable ProjectMark previous, Consumer<ProjectMark> write, IdentityMarkAnnouncer events) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        Objects.requireNonNull(requested, "requested");
        Objects.requireNonNull(write, "write");
        Objects.requireNonNull(events, "events");
        var refusal = IdentityMarkRules.pairInUse(projectId, requested.letters(),
                identities(otherActive(projectId, enrolments)));
        if (refusal.isPresent()) {
            return new Refused(refusal.get());
        }
        write.accept(requested);
        events.announce(IdentityMarkEvent.PROJECT_MARK_CHANGED, projectId,
                previous == null ? null : AnnouncedMark.of(previous), AnnouncedMark.of(requested));
        return new Applied(requested, previous);
    }

    /** @return the active projects of the machine other than the one named, by the state their record holds */
    private static List<ProjectEnrolment> otherActive(String projectId, List<ProjectEnrolment> enrolments) {
        return List.copyOf(Objects.requireNonNull(enrolments, ENROLMENTS)).stream()
                .filter(enrolment -> !enrolment.isReleased() && !enrolment.projectId().equals(projectId)).toList();
    }

    private static Optional<ProjectEnrolment> own(String projectId, List<ProjectEnrolment> enrolments) {
        Objects.requireNonNull(projectId, PROJECT_ID);
        return List.copyOf(Objects.requireNonNull(enrolments, ENROLMENTS)).stream()
                .filter(enrolment -> enrolment.projectId().equals(projectId)).findFirst();
    }

    private static List<ActiveIdentity> identities(List<ProjectEnrolment> active) {
        return active.stream().map(enrolment -> {
            var mark = enrolment.mark();
            return new ActiveIdentity(enrolment.projectId(), mark == null ? null : mark.letters());
        }).toList();
    }
}
