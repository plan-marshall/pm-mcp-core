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

import static de.planmarshall.workflow.engine.ReplanFixtures.AT;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/** The router {@code execute.route-commit-cause} ({@link RouteCommitCause}) over a real status store. */
@EnableTestLogger
@DisplayName("Router execute.route-commit-cause")
class RouteCommitCauseTest {

    @TempDir
    Path base;

    private ReplanFixtures plan;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
    }

    private void entered(RemediationCause cause) {
        plan.committed(transaction -> {
            RemediationEntry.write(plan.scope(), transaction, cause);
            return null;
        });
    }

    private RemediationRoute route() {
        return plan.committed(transaction -> RouteCommitCause.route(plan.scope(), transaction));
    }

    @ParameterizedTest(name = "{0} continues at {1}")
    // the causes and the targets are the row execute.route-commit-cause of the state catalogue
    @CsvSource({"DELIVERABLE, execute.deliverable-build", "SWEEP, execute.verify-sweep",
            "FINALIZE, execute.verify-sweep", "EXIT_BARRIER, execute.verify-sweep"})
    @DisplayName("each cause of the row continues at its target and is cleared in the routing transaction")
    void causeContinuesAtItsTarget(RemediationCause cause, String target) {
        entered(cause);

        var route = route();

        assertAll("The routed cause",
                () -> assertEquals(new RemediationRoute.Routed(target, cause), route,
                        "The cause continues at the target of the row"),
                () -> assertNull(plan.status().remediationCause(), "The routing clears the cause"));
    }

    @Test
    @DisplayName("a stop between the commit and the router leaves the cause set, and the repeated router routes it exactly once")
    void stoppedRouterRoutesOnce() {
        entered(RemediationCause.DELIVERABLE);
        RouteCommitCause.route(plan.scope(), plan.open(AT));
        var afterTheStop = plan.status().remediationCause();

        var repeated = route();
        var again = route();

        assertAll("The router after a stop",
                () -> assertEquals(RemediationCause.DELIVERABLE, afterTheStop, "The stop leaves the cause set"),
                () -> assertInstanceOf(RemediationRoute.Routed.class, repeated, "The repeated router routes"),
                () -> assertInstanceOf(RemediationRoute.Unrouted.class, again, "The cause routes no second time"));
    }

    @ParameterizedTest(name = "{0} is refused")
    @EnumSource(value = RemediationCause.class, names = {"LAND_EXIT"})
    @DisplayName("a cause outside the row is refused, stays set and is logged")
    void causeOutsideTheRowIsRefused(RemediationCause cause) {
        entered(cause);

        var route = route();

        assertAll("The refused cause",
                () -> assertInstanceOf(RemediationRoute.Unrouted.class, route, "No target is assumed"),
                () -> assertEquals(cause, plan.status().remediationCause(), "The status keeps the cause"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.REMEDIATION_CAUSE_UNROUTED.resolveIdentifierString());
    }

    @Test
    @DisplayName("without a remediation in flight the router refuses and the status stays without a cause")
    void noRemediationInFlight() {
        var route = route();

        assertAll("The router without a cause",
                () -> assertInstanceOf(RemediationRoute.Unrouted.class, route, "An absent cause has no target"),
                () -> assertNull(plan.status().remediationCause(), "The status names no cause"));
    }
}
