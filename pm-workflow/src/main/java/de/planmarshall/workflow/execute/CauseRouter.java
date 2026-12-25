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
import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/**
 * The one step both routers of Phase 5 take: read the persisted cause, look its target up in the router's row and
 * clear the cause in the same transaction. A transaction that is not committed leaves the cause set, so the retry
 * routes it again; once it is committed the cause is gone and cannot route a second time.
 *
 * @since 0.1
 */
@UtilityClass
class CauseRouter {

    private static final CuiLogger LOGGER = new CuiLogger(CauseRouter.class);

    /**
     * @param scope       the plan scope
     * @param transaction the scope transaction of the routing
     * @param router      the id of the router state
     * @param routes      the target of each cause the router's row routes
     * @return the route; {@link RemediationRoute.Unrouted} for a cause without a target, and then nothing is written
     * @throws NullPointerException  if an argument is {@code null}
     * @throws IllegalStateException if the plan has no status
     */
    static RemediationRoute route(JournalScope scope, ScopeTransaction transaction, String router,
            Map<RemediationCause, String> routes) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        var store = new WorkflowStatusStore(scope);
        var status = store.read(transaction).orElseThrow(() -> new IllegalStateException(
                "The router %s has no status to read".formatted(router)));
        var cause = status.remediationCause();
        var target = cause == null ? null : routes.get(cause);
        if (cause == null || target == null) {
            var named = cause == null ? "none" : cause.wireName();
            LOGGER.warn(WorkflowLogMessages.WARN.REMEDIATION_CAUSE_UNROUTED, router, scope.scopeId(), named);
            return new RemediationRoute.Unrouted(
                    "%s routes no remediation with the cause '%s'".formatted(router, named));
        }
        store.update(transaction, current -> current.withRemediationCause(null));
        return new RemediationRoute.Routed(target, cause);
    }
}
