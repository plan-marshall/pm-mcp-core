/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("EffortValue: the order of the effort levels")
class EffortValueTest {

    @ParameterizedTest(name = "{0} over [{1}] gives {2}")
    @CsvSource({
            "max,    low medium high,   high",
            "xhigh,  low medium high,   high",
            "xhigh,  low high max,      high",
            "max,    high xhigh,        xhigh",
            "high,   low medium,        medium",
            "medium, low high,          low",
            "low,    high max,          ",
            "turbo,  low medium,        "
    })
    @DisplayName("takes the highest accepted level below the declared one, by level and not by name")
    void highestBelow(String declared, String accepted, String expected) {
        var levels = List.of(accepted.split(" "));

        assertEquals(Optional.ofNullable(expected), EffortValue.highestBelow(levels, declared),
                "the level below '%s' among %s".formatted(declared, levels));
    }
}
