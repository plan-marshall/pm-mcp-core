/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.service;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.service.NeedsOperatorSource.Entry;
import de.planmarshall.core.service.NeedsOperatorSource.Kind;

/**
 * The needs-operator port declares the closed sixteen kinds in the specification's order and validates an entry's
 * count and address. Every datum of this test — the kind list, the address shape and the counts and nulls of the
 * contract checks — is contract data, not generated.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Needs operator source port")
class NeedsOperatorSourceTest {

    @Test
    @DisplayName("the kinds are the closed sixteen in the specification's order")
    void kindsAreTheClosedOrder() {
        // The closed list is specification contract data (Runtime Model § What Needs the Operator, at a Glance).
        var expected = List.of("decision", "waiver_request", "operator_wait", "integrity_hold", "stalled",
                "overdue", "condition", "held", "landing_failed", "findings", "setup", "credential",
                "bundle_drift", "cleanup_due", "disk_short", "kit_refused");

        var actual = Arrays.stream(Kind.values()).map(Kind::wireName).toList();

        assertEquals(expected, actual, "the kinds follow the specification order");
    }

    @Test
    @DisplayName("the oldest of the items is known only when every item tells since when it waits")
    void oldestOfTheItems() {
        var oldest = Instant.parse("2026-12-01T08:00:00Z");
        var younger = oldest.plusSeconds(1);

        assertAll("the oldest item",
                () -> assertEquals(Optional.of(oldest), NeedsOperatorSource.oldest(List.of(younger, oldest)),
                        "the oldest instant is the earliest"),
                () -> assertEquals(Optional.empty(), NeedsOperatorSource.oldest(Arrays.asList(younger, null)),
                        "an item that cannot tell hides the oldest"),
                () -> assertEquals(Optional.empty(), NeedsOperatorSource.oldest(List.of()),
                        "without an item there is no oldest"));
    }

    @Test
    @DisplayName("an entry carries a kind, a positive count and a non-blank address")
    void entryValidatesItsValues() {
        var address = "/api/v1/epics/epic-one/registers/findings/items/EI-1";
        var entry = new Entry(Kind.FINDINGS, 1, address, null);

        assertAll("the entry",
                () -> assertEquals(Kind.FINDINGS, entry.kind(), "the entry keeps its kind"),
                () -> assertEquals(1, entry.count(), "the entry keeps its count"),
                () -> assertEquals(address, entry.address(), "the entry keeps its address"),
                () -> assertTrue(entry.waitsSince().isEmpty(), "an entry may not know since when it waits"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Entry(Kind.FINDINGS, 0, address, null),
                        "a zero count is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Entry(Kind.FINDINGS, -1, address, null),
                        "a negative count is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Entry(Kind.FINDINGS, 1, " ", null),
                        "a blank address is refused"),
                () -> assertThrows(NullPointerException.class, () -> new Entry(null, 1, address, null),
                        "a null kind is refused"),
                () -> assertThrows(NullPointerException.class, () -> new Entry(Kind.FINDINGS, 1, null, null),
                        "a null address is refused"));
    }
}
