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
 * The in-flight landing state of the machine's short landings, shared between the short-landing implementation
 * ({@code pm-workflow}) and every reader of running work ({@code RunningWork}, the project release). The source is the
 * short-landing instances hosted by the project's workspace scope; their current state and the pull request where one
 * is open is exposed here so no second record is kept and the state survives a restart.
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
     * @param projectId   the project whose workspace scope hosts the landing
     * @param kind        the kind, one of {@link #KINDS}
     * @param state       the current state of the landing instance
     * @param pullRequest the number of the open pull request; {@code null} where none is open
     * @param startedAt   when the landing started
     * @since 0.1
     */
    @Builder
    public record InFlightLanding(String projectId, String kind, String state, @Nullable Integer pullRequest,
    Instant startedAt) {

        /**
         * @throws NullPointerException if a required component is {@code null}; blank project or state fails
         */
        public InFlightLanding {
            Objects.requireNonNull(projectId, "projectId");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(startedAt, "startedAt");
            if (projectId.isBlank() || state.isBlank()) {
                throw new IllegalArgumentException("A landing names its project and its state, never blank");
            }
            if (!KINDS.contains(kind)) {
                throw new IllegalArgumentException("Not a short-landing kind, one of %s: %s".formatted(KINDS, kind));
            }
        }
    }
}
