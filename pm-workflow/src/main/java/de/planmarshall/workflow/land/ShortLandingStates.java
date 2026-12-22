/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.land;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import de.planmarshall.core.spi.InFlightLandingStatePort;

/**
 * The in-flight landing state of a project's short landings (State Catalogue § Short Landings): exposes the landing
 * while it is in flight, before its terminal {@code landed}, {@code left} or {@code given-up} state; a
 * {@code failed} landing stays visible as the hold {@code landing_failed} until the operator retries or gives up. In
 * production the source is the short-landing instances hosted by the project's workspace scope; that hosting and the
 * callers that report a landing's state are owed outside to {@code plan-marshall-mcp}. Until they are wired this
 * holder is the framework-free view the tests drive and the assembly binds; it is not a durable record and does not
 * survive a restart on its own.
 *
 * @since 0.1
 */
public final class ShortLandingStates implements InFlightLandingStatePort {

    private final ConcurrentMap<String, InFlightLanding> landings = new ConcurrentHashMap<>();

    private static String key(String projectId, String kind) {
        return projectId + "|" + kind;
    }

    /**
     * Records a short landing in flight from its prepare.
     *
     * @param landing the landing
     */
    public void started(InFlightLanding landing) {
        Objects.requireNonNull(landing, "landing");
        landings.put(key(landing.projectId(), landing.kind()), landing);
    }

    /**
     * Records the pull request of a landing in flight.
     *
     * @param projectId   the project
     * @param kind        the kind
     * @param pullRequest the open pull request number
     * @param state       the current state
     */
    public void pullRequest(String projectId, String kind, int pullRequest, String state) {
        var current = landings.get(key(projectId, kind));
        if (current != null) {
            landings.put(key(projectId, kind), InFlightLanding.builder()
                    .projectId(current.projectId())
                    .kind(current.kind())
                    .state(state)
                    .pullRequest(pullRequest)
                    .startedAt(current.startedAt())
                    .build());
        }
    }

    /**
     * Records a landing as terminal: it leaves the in-flight state.
     *
     * @param projectId the project
     * @param kind      the kind
     */
    public void ended(String projectId, String kind) {
        landings.remove(key(Objects.requireNonNull(projectId, "projectId"), Objects.requireNonNull(kind, "kind")));
    }

    @Override
    public List<InFlightLanding> inFlight() {
        var listed = new ArrayList<>(landings.values());
        listed.sort(Comparator.comparing(InFlightLanding::projectId).thenComparing(InFlightLanding::kind));
        return List.copyOf(listed);
    }
}
