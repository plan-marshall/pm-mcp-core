/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.workspace;

import static de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The seam through which a worktree removal is observed (PM-SVC-3): every listener is told the normalized path of a
 * reported removal, in order, and a listener's fault is logged and neither stops the others nor reaches the site that
 * removed the worktree.
 * <p>
 * The directory names and the fault text are generated; the {@code ..} segment is the contract of the normalization.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Worktree removals")
class WorktreeRemovalsTest {

    @TempDir
    Path temp;

    @Test
    @DisplayName("every listener is told the normalized absolute path of a removal, in order")
    void everyListenerIsToldTheNormalizedPath() {
        var name = Generators.letterStrings(4, 12).next();
        var told = new ArrayList<String>();
        var removals = new WorktreeRemovals(List.of(path -> told.add("first:" + path),
                path -> told.add("second:" + path)));
        var expected = temp.toAbsolutePath().normalize().resolve(name);

        removals.removed(temp.resolve(name).resolve("..").resolve(name));

        assertEquals(List.of("first:" + expected, "second:" + expected), told,
                "both listeners hear the normalized path");
    }

    @Test
    @DisplayName("a failing listener is logged and the next listener is still told")
    void aFailingListenerDoesNotStopTheOthers() {
        var worktree = temp.resolve(Generators.letterStrings(4, 12).next());
        var failure = Generators.letterStrings(8, 24).next();
        var told = new ArrayList<Path>();
        var removals = new WorktreeRemovals(List.of(_ -> {
            // Contract: any runtime exception of the assembly's listener stays inside the seam
            throw new IllegalStateException(failure);
        }, told::add));

        assertDoesNotThrow(() -> removals.removed(worktree), "a listener fault never reaches the caller");

        assertEquals(List.of(worktree.toAbsolutePath().normalize()), told, "the second listener is still told");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WARN.WORKTREE_REMOVAL_LISTENER_FAILED.resolveIdentifierString());
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN, failure);
    }

    @Test
    @DisplayName("a seam without a listener accepts a removal, and null arguments are refused")
    void theEmptySeamAcceptsARemovalAndNullsAreRefused() {
        var removals = WorktreeRemovals.none();
        var listeners = new ArrayList<WorktreeRemovalListener>();
        listeners.add(null);

        assertAll("The argument contract",
                () -> assertDoesNotThrow(() -> removals.removed(temp), "an unobserved removal is accepted"),
                () -> assertThrows(NullPointerException.class, () -> removals.removed(null),
                        "a null worktree is refused"),
                () -> assertThrows(NullPointerException.class, () -> new WorktreeRemovals(null),
                        "a null listener list is refused"),
                () -> assertThrows(NullPointerException.class, () -> new WorktreeRemovals(listeners),
                        "a null listener is refused"));
    }
}
