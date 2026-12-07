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
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The in-memory awake-clock stamps of the scopes a runtime watches (Runtime Lifecycle Specification, Clock Gap): the
 * workflow engine records a stamp at each progress and the stalled-scope detection reads it, keyed by project, scope
 * type and scope id.
 */
@EnableGeneratorController
@DisplayName("Progress awake stamps")
class ProgressAwakeStampsTest {

    private final ProgressAwakeStamps stamps = new ProgressAwakeStamps();

    private static String project() {
        return RuntimeGenerators.projectIds().next();
    }

    private static String scope() {
        return RuntimeGenerators.planIds().next();
    }

    @Test
    @DisplayName("a recorded stamp is read back for its project and scope")
    void recordsAndReads() {
        var project = project();
        var id = scope();
        var awake = Generators.longs(1, 1_000_000).next();

        stamps.progressed(project, JournalScopeType.PLAN, id, awake);

        assertEquals(OptionalLong.of(awake), stamps.lastAwake(project, JournalScopeType.PLAN, id),
                "the recorded stamp must be read back");
    }

    @Test
    @DisplayName("a scope without a stamp answers an empty reading")
    void absentScopeHasNoStamp() {
        assertTrue(stamps.lastAwake(project(), JournalScopeType.PLAN, scope()).isEmpty(),
                "an unrecorded scope must have no stamp");
    }

    @Test
    @DisplayName("a second progress replaces the stamp of its scope")
    void secondProgressReplacesTheStamp() {
        var project = project();
        var id = scope();
        var first = Generators.longs(1, 1_000).next();
        var second = first + Generators.longs(1, 1_000).next();

        stamps.progressed(project, JournalScopeType.PLAN, id, first);
        stamps.progressed(project, JournalScopeType.PLAN, id, second);

        assertEquals(OptionalLong.of(second), stamps.lastAwake(project, JournalScopeType.PLAN, id),
                "the newest progress must win");
    }

    @Test
    @DisplayName("the project and the scope type are part of the key")
    void projectAndScopeTypeArePartOfTheKey() {
        var project = project();
        var id = scope();
        var awake = Generators.longs(1, 1_000).next();

        stamps.progressed(project, JournalScopeType.PLAN, id, awake);

        assertAll(
                () -> assertEquals(OptionalLong.of(awake), stamps.lastAwake(project, JournalScopeType.PLAN, id),
                        "the plan scope must carry the stamp"),
                () -> assertTrue(stamps.lastAwake(project, JournalScopeType.EPIC, id).isEmpty(),
                        "the epic scope must have no stamp"),
                () -> assertTrue(stamps.lastAwake(project(), JournalScopeType.PLAN, id).isEmpty(),
                        "another project with the same id must have no stamp"));
    }
}
