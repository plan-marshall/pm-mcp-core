/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The check read's completeness rule: an incomplete read is never green, however green the checks it did see.
 * <p>
 * The display names carry the contract's own words; the check names are the contract's wire shape and a literal stays
 * only there.
 */
@DisplayName("CheckRuns")
class CheckRunsTest {

    private static CheckRuns.Check passed(String name) {
        return new CheckRuns.Check(name, CheckRuns.State.COMPLETED, CheckRuns.Conclusion.SUCCESS);
    }

    @Test
    @DisplayName("a complete read of passing checks is green")
    void completeReadOfPassingChecksIsGreen() {
        CheckRuns runs = CheckRuns.complete(List.of(passed("build"), passed("test")));

        assertAll("the complete read",
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, runs.completeness(), "the read is complete"),
                () -> assertNull(runs.cause(), "a complete read carries no cause"),
                () -> assertTrue(runs.hasChecks(), "the passing read saw checks"),
                () -> assertTrue(runs.green(), "a complete passing read is green"));
    }

    @Test
    @DisplayName("a complete read with no checks is never green")
    void completeEmptyReadIsNeverGreen() {
        CheckRuns runs = CheckRuns.complete(List.of());

        assertAll("the complete empty check read",
                () -> assertEquals(CheckRuns.Completeness.COMPLETE, runs.completeness(),
                        "a complete empty check read is complete"),
                () -> assertFalse(runs.hasChecks(), "an empty check list reports no checks"),
                () -> assertFalse(runs.green(), "a complete empty check read is never green"));
    }

    @Test
    @DisplayName("an all-green but incomplete read is never green by the accessor")
    void allGreenIncompleteReadIsNeverGreen() {
        CheckRuns runs = CheckRuns.incomplete(List.of(passed("build"), passed("test")),
                "the credential cannot read the check runs");

        assertAll("the incomplete read",
                () -> assertEquals(CheckRuns.Completeness.INCOMPLETE, runs.completeness(), "the read is incomplete"),
                () -> assertEquals("the credential cannot read the check runs", runs.cause(),
                        "the cause is carried"),
                () -> assertFalse(runs.green(), "an incomplete read is never green"));
    }

    @Test
    @DisplayName("a complete read with a failed check is not green")
    void completeReadWithFailedCheckIsNotGreen() {
        CheckRuns runs = CheckRuns.complete(List.of(passed("build"),
                new CheckRuns.Check("test", CheckRuns.State.COMPLETED, CheckRuns.Conclusion.FAILURE)));

        assertFalse(runs.green(), "a failed check makes the read no green one");
    }

    @Test
    @DisplayName("a complete read with an unfinished check is not green")
    void completeReadWithUnfinishedCheckIsNotGreen() {
        CheckRuns runs = CheckRuns.complete(List.of(
                new CheckRuns.Check("test", CheckRuns.State.IN_PROGRESS, CheckRuns.Conclusion.NONE)));

        assertFalse(runs.green(), "an unfinished check is never green");
    }

    @Test
    @DisplayName("an incomplete read without its cause is refused")
    void incompleteReadWithoutCauseIsRefused() {
        assertAll("the refused shapes",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CheckRuns(List.of(), CheckRuns.Completeness.INCOMPLETE, " "),
                        "an incomplete read names its cause"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CheckRuns.Check(" ", CheckRuns.State.QUEUED, CheckRuns.Conclusion.NONE),
                        "a check names its name"));
    }
}
