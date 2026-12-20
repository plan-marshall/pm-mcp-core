/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import de.planmarshall.core.store.CleanupEvent;

/**
 * The closed list of runtime cleanup kinds and their mapping to the cleanup journal's kinds.
 */
@DisplayName("Cleanup item kind")
class CleanupItemKindTest {

    @Test
    @DisplayName("every runtime kind maps to its journal kind")
    void everyKindMapsBothWays() {
        var kinds = CleanupItemKind.values();

        assertAll("the cleanup item kinds",
                Arrays.stream(kinds).map(kind -> (Executable) () -> assertEquals(kind.kind(),
                        CleanupItemKind.of(kind.kind()).orElseThrow().kind(),
                        "each runtime kind maps to its journal kind")).toArray(Executable[]::new));
    }

    @Test
    @DisplayName("every journal kind has one runtime kind")
    void everyJournalKindHasARuntimeKind() {
        var journalKinds = CleanupEvent.Kind.values();

        assertTrue(Arrays.stream(journalKinds).allMatch(kind -> CleanupItemKind.of(kind).isPresent()),
                "every cleanup journal kind has a runtime kind");
    }

    @Test
    @DisplayName("a null journal kind is refused")
    void nullJournalKindIsRefused() {
        assertThrows(NullPointerException.class, () -> CleanupItemKind.of(null),
                "a null journal kind is refused");
    }
}
