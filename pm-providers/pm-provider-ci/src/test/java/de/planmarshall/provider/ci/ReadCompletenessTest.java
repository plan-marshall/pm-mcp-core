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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The completeness of a read of the contract: the type PLAN-PV-04 introduced for the check read, generalised in place
 * with the three bounds the granted reads answer with, so a cut read is a value of the type and never a whole one.
 * <p>
 * The type is PLAN-PV-04's, not a second one: {@link CheckRuns.Completeness} carries {@code COMPLETE},
 * {@code INCOMPLETE} (the cause in the record's own {@code cause}) and the three bounds {@code PAGE_CAP},
 * {@code PROVIDER_RESULT_CAP} and {@code NOT_VISIBLE}. {@code PullRequest.PathCompleteness} stays untouched, because it
 * answers the changed-path list alone (module ADR {@code provider-ci/023}).
 */
@DisplayName("The completeness of a read")
class ReadCompletenessTest {

    @Test
    @DisplayName("only complete is a complete read")
    void onlyCompleteIsACompleteRead() {
        assertAll("the completeness of a read",
                () -> assertTrue(CheckRuns.Completeness.COMPLETE.complete(), "complete is a complete read"),
                () -> assertFalse(CheckRuns.Completeness.INCOMPLETE.complete(), "incomplete is never complete"),
                () -> assertFalse(CheckRuns.Completeness.PAGE_CAP.complete(), "a page cap is never complete"),
                () -> assertFalse(CheckRuns.Completeness.PROVIDER_RESULT_CAP.complete(),
                        "a provider result cap is never complete"),
                () -> assertFalse(CheckRuns.Completeness.NOT_VISIBLE.complete(),
                        "an invisible target is never complete"));
    }

    @Test
    @DisplayName("the three bounds are the closed causes of a cut read")
    void theThreeBoundsAreTheClosedCauses() {
        // contract: the closed set, so a new value has to be added here deliberately
        assertEquals(List.of("COMPLETE", "INCOMPLETE", "PAGE_CAP", "PROVIDER_RESULT_CAP", "NOT_VISIBLE"),
                Arrays.stream(CheckRuns.Completeness.values()).map(Enum::name).toList(),
                "the type carries the three bounds beside complete");
    }
}
