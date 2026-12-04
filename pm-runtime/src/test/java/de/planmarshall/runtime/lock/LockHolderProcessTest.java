/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.lock;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The mode argument of the second process of the two-process test (PM-IMPL-7): no mode names the plan key, a mode is
 * named by its protocol argument, and an unknown argument is refused instead of being read as the plan key. This test
 * owns the {@code main} entry point's unknown-mode path as well: {@code main} reads its mode through
 * {@link LockHolderProcess#modeOf}, so the refusal asserted here is the one {@code main} raises; the process-level case
 * stays in {@link FileLockManagerTwoProcessIT}, which no longer holds an unknown-mode case.
 * <p>
 * The arguments are contract: the protocol argument of each mode is the contract of the starting process and the test
 * that names it.
 */
@DisplayName("Lock holder process mode")
class LockHolderProcessTest {

    @Test
    @DisplayName("the mode argument names a mode, and an unknown one is refused instead of read as the plan key")
    void modeOfNamesTheModeAndRefusesAnUnknownOne() {
        var unknown = new String[]{"base", "project", "plan", "typo"};

        var refusal = assertThrows(IllegalArgumentException.class, () -> LockHolderProcess.modeOf(unknown),
                "an unknown mode is refused");

        assertAll(
                () -> assertEquals(LockHolderProcess.Mode.PLAN,
                        LockHolderProcess.modeOf(new String[]{"base", "project", "plan"}),
                        "no mode argument is the plan key"),
                () -> assertEquals(LockHolderProcess.Mode.JOURNAL,
                        LockHolderProcess.modeOf(new String[]{"base", "project", "plan", "journal", "task"}),
                        "the journal mode is named by its argument"),
                () -> assertEquals("unknown mode: typo", refusal.getMessage(),
                        "the refusal names the unknown mode"));
    }
}
