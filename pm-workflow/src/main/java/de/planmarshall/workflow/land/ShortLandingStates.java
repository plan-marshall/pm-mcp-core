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
 * The in-flight landing state of a project's short landings (PM-WF-16; State Catalogue § Short Landings): a landing
 * is listed from its prepare until it ends as {@code landed}, {@code left}, {@code failed}, {@code given-up} or
 * {@code refused}, and not after. A failed landing waits for the operator as the hold {@code landing_failed} and is no
 * running work: the release of a project waits for the landings in this view and never for one that waits for the
 * operator. A refused landing has ended and waits for nobody; left in the view it would hold up that release. A retry
 * starts the landing again and lists it again.
 * <p>
 * Each landing has its own identity, so two landings of one kind in one project stand side by side and the end of
 * one leaves the other. Every change is one atomic step on the landing's entry: a pull request reported for a landing
 * that ended in between changes nothing and brings nothing back.
 * <p>
 * This holder is the framework-free view the tests drive. It keeps its state in memory and survives no restart; the
 * workspace-scope instances that feed the view and make it survive one are owed to the assembly.
 *
 * @since 0.1
 */
public final class ShortLandingStates implements InFlightLandingStatePort {

    private final ConcurrentMap<String, InFlightLanding> landings = new ConcurrentHashMap<>();

    /**
     * Records a short landing in flight from its prepare; a retry of a landing that ended lists it again.
     *
     * @param landing the landing
     */
    public void started(InFlightLanding landing) {
        Objects.requireNonNull(landing, "landing");
        landings.put(landing.landingId(), landing);
    }

    /**
     * Records the pull request of a landing in flight. A landing that is not in flight, because it ended or never
     * started, is not brought back.
     *
     * @param landingId   the identity of the landing
     * @param pullRequest the open pull request number
     * @param state       the current state
     */
    public void pullRequest(String landingId, int pullRequest, String state) {
        Objects.requireNonNull(landingId, "landingId");
        Objects.requireNonNull(state, "state");
        landings.computeIfPresent(landingId, (_, current) -> InFlightLanding.builder()
                .landingId(current.landingId())
                .projectId(current.projectId())
                .kind(current.kind())
                .state(state)
                .pullRequest(pullRequest)
                .startedAt(current.startedAt())
                .build());
    }

    /**
     * Records the end of a landing: with each of the five exits it leaves the in-flight state. The call is what takes
     * the landing out; the exit names the end at the call site and is neither kept nor read here.
     *
     * @param landingId the identity of the landing
     * @param exit      how the landing ended, as {@link ShortLandingWait#exitOf(ShortLandingWait.Result)} or
     *                  {@link ShortLandingWait#exitOf(ShortLanding.Refused)} names it; for a {@link ShortLanding.Left}
     *                  or a {@link ShortLanding.Landed} the caller names {@code LEFT} or {@code LANDED} itself
     */
    public void ended(String landingId, ShortLandingWait.Exit exit) {
        Objects.requireNonNull(exit, "exit");
        landings.remove(Objects.requireNonNull(landingId, "landingId"));
    }

    @Override
    public List<InFlightLanding> inFlight() {
        var listed = new ArrayList<>(landings.values());
        listed.sort(Comparator.comparing(InFlightLanding::projectId).thenComparing(InFlightLanding::kind)
                .thenComparing(InFlightLanding::startedAt).thenComparing(InFlightLanding::landingId));
        return List.copyOf(listed);
    }
}
