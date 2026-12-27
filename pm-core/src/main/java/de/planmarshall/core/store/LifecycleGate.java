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

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * The lifecycle gate of the release (PM-MIG-1): whether a project may create a plan or an epic.
 * <p>
 * The gate is a constant compiled into the release, never a setting: no configuration key, environment variable or
 * file opens it, and an edited enrolment is refused by its integrity check before the gate reads it. It stays closed
 * until the stage that opens it; while it is closed a plan or an epic is created only in a project enrolled as a
 * pilot ({@code pilot: true}), and every other project is refused with {@code lifecycle_closed}. Once it is open,
 * {@code pilot} has no effect and every enrolled project is admitted.
 * <p>
 * A released project ({@code released_at} set, PM-MIG-5) is refused with {@code lifecycle_closed} whatever the gate,
 * until it is enrolled again. The gate decides per creation: clearing {@code pilot} affects only later creations, and
 * the plans and epics that exist continue.
 * <p>
 * A release that runs holds its project <em>releasing</em> ({@link #startReleasing(String)}): from before it looks for
 * a running short landing until the release is recorded or refused, the project admits no start and no short landing.
 * The state lives in this process only and is never persisted, so a release that ends with the process before its
 * record leaves nothing behind and is asked for again.
 * <p>
 * A short landing asks {@link #decideLanding(String, Supplier)} and not {@link #decide(ProjectEnrolment)}: it is no
 * creation of the plan lifecycle, so a project that is no pilot lands its setup and its units while the gate of the
 * release is closed, and only the release of the project closes it for landings.
 *
 * @since 0.1
 */
public final class LifecycleGate {

    /** The position of the gate compiled into this release: closed. */
    private static final boolean OPEN_IN_THIS_RELEASE = false;

    /** The gate of this release. */
    public static final LifecycleGate RELEASE = new LifecycleGate(OPEN_IN_THIS_RELEASE);

    private final boolean open;

    /** The projects a running release holds, each with the number of its holders. */
    private final Map<String, Integer> releasing = new ConcurrentHashMap<>();

    /**
     * Only the release constant and the tests of the open position construct a gate.
     *
     * @param open whether the gate is open
     */
    LifecycleGate(boolean open) {
        this.open = open;
    }

    /**
     * What the gate decides for a project.
     *
     * @since 0.1
     */
    public enum Decision {
        /** A plan or an epic may be created in the project. */
        ADMITTED("admitted"),
        /** No plan and no epic may be created in the project. */
        LIFECYCLE_CLOSED("lifecycle_closed");

        private final String code;

        Decision(String code) {
            this.code = code;
        }

        /** @return the name of the decision in a representation */
        public String code() {
            return code;
        }
    }

    /**
     * The hold of one running release on the lifecycle of its project.
     *
     * @since 0.1
     */
    public interface Releasing extends AutoCloseable {

        /** Ends the hold; a second call does nothing. */
        @Override
        void close();
    }

    /** @return whether the gate is open */
    public boolean isOpen() {
        return open;
    }

    /**
     * @param enrolment the enrolment of the project, read and verified
     * @return whether a plan or an epic may be created in the project
     */
    public Decision decide(ProjectEnrolment enrolment) {
        Objects.requireNonNull(enrolment, "enrolment");
        if (enrolment.isReleased() || releasing.containsKey(enrolment.projectId())) {
            return Decision.LIFECYCLE_CLOSED;
        }
        return open || enrolment.pilot() ? Decision.ADMITTED : Decision.LIFECYCLE_CLOSED;
    }

    /**
     * Whether a short landing may start in the project: refused while the project is being released and once it is
     * released, whatever the position of the gate and {@code pilot}.
     * <p>
     * The running release is looked at first and the enrolment is read after it. An enrolment read earlier can be older
     * than a release that ended since: its hold is gone and its record is not in that copy, so the landing would be
     * admitted into a released project. Read behind the look, the enrolment shows every release whose hold the look
     * no longer found.
     *
     * @param projectId the project of the landing
     * @param enrolment the read of the project's enrolment, verified; asked at most once, and not while a release
     *                  holds the project
     * @return whether the landing may start
     * @throws NullPointerException     if an argument or the enrolment read is {@code null}
     * @throws IllegalArgumentException if the enrolment read is one of another project
     */
    public Decision decideLanding(String projectId, Supplier<ProjectEnrolment> enrolment) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(enrolment, "enrolment");
        if (releasing.containsKey(projectId)) {
            return Decision.LIFECYCLE_CLOSED;
        }
        var read = Objects.requireNonNull(enrolment.get(), "enrolment read");
        if (!projectId.equals(read.projectId())) {
            throw new IllegalArgumentException("The enrolment read is not the one of the project " + projectId);
        }
        return read.isReleased() ? Decision.LIFECYCLE_CLOSED : Decision.ADMITTED;
    }

    /**
     * Holds a project releasing until the returned hold is closed. A project held twice stays releasing until both
     * holds are closed.
     *
     * @param projectId the project whose release runs
     * @return the hold, closed when the release is recorded or refused
     */
    public Releasing startReleasing(String projectId) {
        Objects.requireNonNull(projectId, "projectId");
        releasing.merge(projectId, 1, Integer::sum);
        var held = new AtomicBoolean(true);
        return () -> {
            if (held.getAndSet(false)) {
                releasing.computeIfPresent(projectId, (_, holders) -> holders == 1 ? null : holders - 1);
            }
        };
    }
}
