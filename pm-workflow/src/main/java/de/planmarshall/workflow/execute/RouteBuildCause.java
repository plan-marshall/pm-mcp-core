/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import java.util.Map;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The router {@code execute.route-build-cause}: where a build remediation that ended {@code resolved} continues. It
 * reads the persisted {@code remediation_cause} and clears it in the routing transaction. A deliverable's build lets
 * the envelopes continue, a sweep is run again. The other causes reach this state by no path of the specification;
 * one of them, and an absent cause, is refused and never defaulted.
 *
 * @since 0.1
 */
@UtilityClass
public class RouteBuildCause {

    /** The id of the state. */
    public static final String STATE_ID = "execute.route-build-cause";

    private static final Map<RemediationCause, String> ROUTES = Map.of(
            RemediationCause.DELIVERABLE, "execute.envelope-ready",
            RemediationCause.SWEEP, "execute.verify-sweep");

    /**
     * @param scope       the plan scope
     * @param transaction the scope transaction of the routing
     * @return the route
     * @throws NullPointerException  if an argument is {@code null}
     * @throws IllegalStateException if the plan has no status
     */
    public static RemediationRoute route(JournalScope scope, ScopeTransaction transaction) {
        return CauseRouter.route(scope, transaction, STATE_ID, ROUTES);
    }
}
