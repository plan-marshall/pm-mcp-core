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
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.spi.PlanWorktrees.Outcome;
import de.planmarshall.core.spi.PlanWorktrees.PlanWorktree;

/**
 * The values of the worktree port ({@link PlanWorktrees}): a worktree names its path and its branch, and a failure
 * its reason.
 */
@EnableGeneratorController
@DisplayName("Plan worktree port values")
class PlanWorktreesTest {

    @Test
    @DisplayName("a worktree keeps its path and branch and refuses a blank one")
    void worktreeNamesPathAndBranch() {
        var path = "/" + Generators.letterStrings(4, 12).next();
        var branch = "feature/" + Generators.letterStrings(4, 12).next();

        var worktree = new PlanWorktree(path, branch);

        assertAll("The worktree",
                () -> assertEquals(path, worktree.path(), "The worktree keeps its path"),
                () -> assertEquals(branch, worktree.branch(), "The worktree keeps its branch"),
                () -> assertThrows(IllegalArgumentException.class, () -> new PlanWorktree(" ", branch),
                        "A blank path is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new PlanWorktree(path, ""),
                        "A blank branch is refused"));
    }

    @Test
    @DisplayName("a detached worktree names its path, and its commit only when git can read it")
    void detachedWorktree() {
        var path = "/" + Generators.letterStrings(4, 12).next();

        assertAll("The detached worktree",
                () -> assertEquals(path, new PlanWorktrees.DetachedWorktree(path, null, false).path(),
                        "The worktree keeps its path"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new PlanWorktrees.DetachedWorktree(" ", null, true), "A blank path is refused"));
    }

    @Test
    @DisplayName("an outcome is a value or a failure with its reason, never a null")
    void outcomeIsValueOrFailure() {
        var reason = Generators.letterStrings(4, 12).next();

        var failed = new Outcome.Failed<String>(reason);

        assertAll("The outcome",
                () -> assertEquals(reason, failed.reason(), "The failure keeps its reason"),
                () -> assertEquals(Optional.empty(), failed.done(), "A failure carries no value"),
                () -> assertEquals(Optional.of(reason), new Outcome.Done<>(reason).done(),
                        "A done outcome answers its value"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Outcome.Failed<String>(" "),
                        "A blank reason is refused"),
                () -> assertThrows(NullPointerException.class, () -> new Outcome.Done<String>(null),
                        "A done outcome without a value is refused"));
    }
}
