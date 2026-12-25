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
 * The router {@code execute.route-commit-cause}: where the plan continues after a remediation commit. It reads the
 * persisted {@code remediation_cause} of the commit and clears it in the routing transaction. A fix for a deliverable
 * is built as that deliverable is; a fix for the sweep, a finalize loop-back and the changes of a dirty exit barrier
 * are covered by the sweep. An absent cause and {@code land_exit}, which is the land lane's, are refused and never
 * defaulted. The router reads the status alone and no lane.
 *
 * @since 0.1
 */
@UtilityClass
public class RouteCommitCause {

    /** The id of the state. */
    public static final String STATE_ID = "execute.route-commit-cause";

    private static final String VERIFY_SWEEP = "execute.verify-sweep";

    private static final Map<RemediationCause, String> ROUTES = Map.of(
            RemediationCause.DELIVERABLE, "execute.deliverable-build",
            RemediationCause.SWEEP, VERIFY_SWEEP,
            RemediationCause.FINALIZE, VERIFY_SWEEP,
            RemediationCause.EXIT_BARRIER, VERIFY_SWEEP);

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
