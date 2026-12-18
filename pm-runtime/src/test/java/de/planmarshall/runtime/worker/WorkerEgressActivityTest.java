/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.queue.ActivityEntry;

/**
 * The producer of egress activity entries (Job Runtime § Worker Egress Proxy): the destination is shaped before the
 * entry is built, and one entry is written per distinct destination per generation.
 */
@EnableGeneratorController
@DisplayName("Worker egress activity")
class WorkerEgressActivityTest {

    @Test
    @DisplayName("an over-long destination and a line break are shaped into a valid egress entry")
    void shapesDestination() {
        var longDestination = Generators.letterStrings(8 * 1024, 8 * 1024).next();
        var lineBreak = Generators.letterStrings(1, 10).next() + "\r\n" + Generators.letterStrings(1, 10).next();

        var shapedLong = WorkerEgressActivity.shape(longDestination);
        var shapedBreak = WorkerEgressActivity.shape(lineBreak);

        assertAll("a shaped destination is bounded and one line",
                () -> assertTrue(shapedLong.length() <= 259, "an over-long destination is cut to the bound"),
                () -> assertFalse(shapedBreak.contains("\r") || shapedBreak.contains("\n"),
                        "a line break is removed from the destination"),
                () -> assertTrue(shapedBreak.length() >= 3, "a shaped destination keeps the minimum length"),
                () -> assertTrue(WorkerEgressActivity.shape("\r\n").length() >= 3,
                        "a control-only token is padded to the minimum"));
    }

    @Test
    @DisplayName("a repeated refused destination writes one entry per generation")
    void repeatedDestinationWritesOneEntry() {
        var entries = new CopyOnWriteArrayList<ActivityEntry.Egress>();
        var generationId = Generators.letterStrings(4, 16).next();
        var activity = new WorkerEgressActivity(generationId, entries::add);
        var first = "refused.example:443";
        var second = "other.example:443";

        activity.accept(first);
        activity.accept(first);
        activity.accept(second);

        assertAll("one entry per distinct destination",
                () -> assertEquals(2, entries.size(), "the repeated destination writes one entry"),
                () -> assertEquals(first, entries.getFirst().destination(), "the first entry names the destination"),
                () -> assertEquals(second, entries.getLast().destination(), "the second entry names its destination"),
                () -> assertEquals(generationId, activity.generationId(), "the producer names its generation"));
    }

    @Test
    @DisplayName("a destination whose sink throws stays eligible for a later entry")
    void failingSinkDoesNotConsumeDestination() {
        var generationId = Generators.letterStrings(4, 16).next();
        var entries = new CopyOnWriteArrayList<ActivityEntry.Egress>();
        var calls = new AtomicInteger();
        var activity = new WorkerEgressActivity(generationId, entry -> {
            if (calls.getAndIncrement() == 0) {
                throw new IllegalStateException("the sink is unavailable");
            }
            entries.add(entry);
        });
        var destination = "refused.example:443";

        assertThrows(IllegalStateException.class,
                () -> activity.accept(destination), "the sink failure propagates");
        activity.accept(destination);

        assertEquals(1, entries.size(), "the retried destination writes one entry");
    }
}
