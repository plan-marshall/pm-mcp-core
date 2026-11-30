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
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.OptionalLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.JournalScopeType;

/**
 * The in-memory awake-clock stamps of the scopes a runtime watches (Runtime Lifecycle Specification, Clock Gap): the
 * workflow engine records a stamp at each progress and the stalled-scope detection reads it, keyed by scope type and
 * scope id.
 */
@EnableGeneratorController
@DisplayName("Progress awake stamps")
class ProgressAwakeStampsTest {

    private final ProgressAwakeStamps stamps = new ProgressAwakeStamps();

    private static String scope() {
        return "plan-" + Generators.letterStrings(3, 12).next();
    }

    @Test
    @DisplayName("a recorded stamp is read back for its scope")
    void recordsAndReads() {
        var id = scope();
        var awake = Generators.longs(1, 1_000_000).next();

        stamps.progressed(JournalScopeType.PLAN, id, awake);

        assertEquals(OptionalLong.of(awake), stamps.lastAwake(JournalScopeType.PLAN, id),
                "the recorded stamp must be read back");
    }

    @Test
    @DisplayName("a scope without a stamp answers an empty reading")
    void absentScopeHasNoStamp() {
        assertTrue(stamps.lastAwake(JournalScopeType.PLAN, scope()).isEmpty(),
                "an unrecorded scope must have no stamp");
    }

    @Test
    @DisplayName("a second progress replaces the stamp of its scope")
    void secondProgressReplacesTheStamp() {
        var id = scope();
        var first = Generators.longs(1, 1_000).next();
        var second = first + Generators.longs(1, 1_000).next();

        stamps.progressed(JournalScopeType.PLAN, id, first);
        stamps.progressed(JournalScopeType.PLAN, id, second);

        assertEquals(OptionalLong.of(second), stamps.lastAwake(JournalScopeType.PLAN, id),
                "the newest progress must win");
    }

    @Test
    @DisplayName("the scope type is part of the key")
    void scopeTypeIsPartOfTheKey() {
        var id = scope();
        var awake = Generators.longs(1, 1_000).next();

        stamps.progressed(JournalScopeType.PLAN, id, awake);

        assertAll(
                () -> assertEquals(OptionalLong.of(awake), stamps.lastAwake(JournalScopeType.PLAN, id),
                        "the plan scope must carry the stamp"),
                () -> assertTrue(stamps.lastAwake(JournalScopeType.EPIC, id).isEmpty(),
                        "the epic scope must have no stamp"));
    }
}
