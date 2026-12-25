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

import java.util.Objects;

import de.planmarshall.core.store.RemediationCause;

/**
 * What a router over the persisted {@code remediation_cause} answers ({@link RouteBuildCause},
 * {@link RouteCommitCause}).
 *
 * @since 0.1
 */
public sealed interface RemediationRoute {

    /** The condition a router raises on its state for a cause its row does not route. */
    String GUARD_INDETERMINATE = "guard_indeterminate";

    /**
     * The cause has a route; the routing transaction clears it.
     *
     * @param target the state the router continues at
     * @param cause  the cause that was read and is cleared
     */
    record Routed(String target, RemediationCause cause) implements RemediationRoute {

        /** @throws NullPointerException if a component is {@code null} */
        public Routed {
            Objects.requireNonNull(target, "target");
            Objects.requireNonNull(cause, "cause");
        }
    }

    /**
     * The status names no cause, or one the router's row does not route. No route is assumed and nothing is written:
     * the state raises the condition {@value RemediationRoute#GUARD_INDETERMINATE} with the detail.
     *
     * @param detail which router met which cause
     */
    record Unrouted(String detail) implements RemediationRoute {

        /** @throws NullPointerException if the detail is {@code null} */
        public Unrouted {
            Objects.requireNonNull(detail, "detail");
        }
    }
}
