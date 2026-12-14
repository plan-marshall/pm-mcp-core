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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The engine port that ends a plan's workers (PM-WORK-2): the kind the pause at once asks for, the request it carries
 * and the sealed answer — what ended, or the named refusal of a kind the implementation maps onto no end cause. The
 * kind's wire name and the count's bound are the contract; the plan id and the instant are generated.
 */
@EnableGeneratorController
@DisplayName("Worker end port")
class WorkerEndPortTest {

    /**
     * The kind of the operator's pause at once. The wire name is the contract the runtime's mapping table reads, not a
     * fixture value.
     */
    private static final String PAUSE_AT_ONCE = WorkerEndPort.PAUSE_AT_ONCE;

    @Test
    @DisplayName("the pause at once is the kind pause_at_once")
    void pauseAtOnceIsTheWireName() {
        assertEquals("pause_at_once", PAUSE_AT_ONCE, "the kind the pause asks for is the wire name");
    }

    @Test
    @DisplayName("a request names the plan, the kind and the instant")
    void requestNamesTheEnd() {
        var planId = Generators.letterStrings(4, 20).next();
        var at = Instant.ofEpochSecond(Generators.longs(0, 1_000_000).next());

        var request = new WorkerEndPort.EndRequest(planId, PAUSE_AT_ONCE, at);

        assertAll(
                () -> assertEquals(planId, request.planId(), "the request names the plan"),
                () -> assertEquals(PAUSE_AT_ONCE, request.kind(), "the request names the kind"),
                () -> assertEquals(at, request.at(), "the request names the instant"));
    }

    @Test
    @DisplayName("a request refuses a missing plan, kind or instant, and a blank plan or kind")
    void requestRefusesMissingValues() {
        var at = Instant.ofEpochSecond(Generators.longs(0, 1_000_000).next());

        assertAll(
                () -> assertThrows(NullPointerException.class,
                        () -> new WorkerEndPort.EndRequest(null, PAUSE_AT_ONCE, at),
                        "a request needs the plan whose workers end"),
                () -> assertThrows(NullPointerException.class,
                        () -> new WorkerEndPort.EndRequest("a-plan", null, at),
                        "a request needs the kind of end"),
                () -> assertThrows(NullPointerException.class,
                        () -> new WorkerEndPort.EndRequest("a-plan", PAUSE_AT_ONCE, null),
                        "a request needs the instant of the act"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new WorkerEndPort.EndRequest(" ", PAUSE_AT_ONCE, at),
                        "a blank plan is no plan"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new WorkerEndPort.EndRequest("a-plan", " ", at),
                        "a blank kind is no kind"));
    }

    @Test
    @DisplayName("an end counts the cancelled jobs and refuses a negative count")
    void endedCountsTheCancelledJobs() {
        assertAll(
                () -> assertEquals(0, new WorkerEndPort.EndResult.Ended(0).jobsCancelled(),
                        "a plan with no job ends nothing"),
                () -> assertEquals(3, new WorkerEndPort.EndResult.Ended(3).jobsCancelled(),
                        "the end counts the cancelled jobs"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new WorkerEndPort.EndResult.Ended(-1),
                        "a negative count is no count of jobs"));
    }

    @Test
    @DisplayName("a refusal names its reason and refuses a blank one")
    void refusedNamesItsReason() {
        var refused = new WorkerEndPort.EndResult.Refused("kind_unmapped");

        assertAll(
                () -> assertEquals("kind_unmapped", refused.reason(), "the refusal names why nothing ended"),
                () -> assertThrows(NullPointerException.class,
                        () -> new WorkerEndPort.EndResult.Refused(null),
                        "a refusal needs its reason"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new WorkerEndPort.EndResult.Refused(" "),
                        "a blank reason is no reason"));
    }
}
