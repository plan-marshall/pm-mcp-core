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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;

/**
 * The worker-end port's cancel kind and the request that names an epic (PM-WORK-2; Model Work § An Epic's Actions).
 */
@EnableGeneratorController
@DisplayName("Worker end port cancel")
class WorkerEndPortCancelTest {

    /** The cancel kind is the wire name the runtime's mapping table reads. */
    private static final String CANCEL = WorkerEndPort.CANCEL;

    @Test
    @DisplayName("the cancel kind is the wire name cancel")
    void cancelIsTheWireName() {
        assertEquals("cancel", CANCEL, "the cancel kind is the wire name");
    }

    @Test
    @DisplayName("an epic request names the epic, the kind and the scope")
    void epicRequestNamesTheEpic() {
        var epicId = Generators.letterStrings(4, 20).next();
        var at = Instant.ofEpochSecond(Generators.longs(0, 1_000_000).next());

        var request = WorkerEndPort.EndRequest.epic(epicId, CANCEL, at);

        assertAll("the epic request",
                () -> assertEquals(epicId, request.scopeId(), "the request names the epic"),
                () -> assertEquals(epicId, request.planId(), "the legacy plan accessor names the same scope"),
                () -> assertEquals(CANCEL, request.kind(), "the request names the cancel kind"),
                () -> assertEquals(at, request.at(), "the request names the instant"),
                () -> assertEquals(WorkerEndPort.EndRequest.Scope.EPIC, request.scope(),
                        "the request names the epic scope"));
    }

    @Test
    @DisplayName("a three-argument request keeps the plan scope")
    void planRequestKeepsPlanScope() {
        var planId = Generators.letterStrings(4, 20).next();
        var at = Instant.ofEpochSecond(Generators.longs(0, 1_000_000).next());

        var request = new WorkerEndPort.EndRequest(planId, WorkerEndPort.PAUSE_AT_ONCE, at);

        assertAll("the plan request",
                () -> assertEquals(planId, request.scopeId(), "the request names the plan"),
                () -> assertEquals(WorkerEndPort.EndRequest.Scope.PLAN, request.scope(),
                        "the three-argument request is a plan request"));
    }

    @Test
    @DisplayName("a request refuses a missing scope")
    void requestRefusesMissingScope() {
        var id = Generators.letterStrings(4, 20).next();
        var at = Instant.ofEpochSecond(Generators.longs(0, 1_000_000).next());

        assertThrows(NullPointerException.class,
                () -> new WorkerEndPort.EndRequest(id, CANCEL, at, null),
                "a request needs its scope");
    }
}
