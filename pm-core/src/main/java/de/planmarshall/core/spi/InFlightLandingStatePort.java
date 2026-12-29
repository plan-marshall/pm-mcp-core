/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The in-flight landing state of the machine's short landings (PM-WF-16), shared between the short-landing
 * implementation ({@code pm-workflow}) and every reader of running work ({@code RunningWork}, the project release). A
 * landing is in flight from its prepare until it ends as {@code landed}, {@code left}, {@code failed},
 * {@code given-up} or {@code refused}, and not after: a failed landing waits for the operator as the hold
 * {@code landing_failed} and is no running work, and a refused one waits for nobody, so a project release never waits
 * for either.
 * <p>
 * The source is owed to the assembly: the short-landing instances hosted by the project's workspace scope, whose
 * current state and open pull request feed this port and survive a restart. This repository holds the port and an
 * in-memory view, which survives none.
 *
 * @since 0.1
 */
public interface InFlightLandingStatePort {

    /** The three kinds of a short landing: the states of the compiled sub-workflows {@code git.land-<kind>}. */
    Set<String> KINDS = Set.of("git.land-removal", "git.land-unit", "git.land-setup");

    /**
     * @return the short landings in flight at the moment of the read; empty when none is in flight
     */
    List<InFlightLanding> inFlight();

    /**
     * One short landing in flight.
     *
     * @param landingId   the identity of the landing, its own among the landings of every kind and project
     * @param projectId   the project whose workspace scope hosts the landing
     * @param kind        the kind, one of {@link #KINDS}
     * @param state       the current state of the landing instance
     * @param pullRequest the number of the open pull request; {@code null} where none is open
     * @param startedAt   when the landing started
     * @since 0.1
     */
    @Builder
    public record InFlightLanding(String landingId, String projectId, String kind, String state,
    @Nullable Integer pullRequest, Instant startedAt) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the identity, the project or the state is blank, or the kind is none of
         *                                  {@link #KINDS}
         */
        public InFlightLanding {
            Objects.requireNonNull(landingId, "landingId");
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(startedAt, "startedAt");
            if (landingId.isBlank() || projectId.isBlank() || state.isBlank()) {
                throw new IllegalArgumentException(
                        "A landing names its identity, its project and its state, never blank");
            }
            if (!KINDS.contains(kind)) {
                throw new IllegalArgumentException("Not a short-landing kind, one of %s: %s".formatted(KINDS, kind));
            }
        }
    }
}
