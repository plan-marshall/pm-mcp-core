/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The invariants of a coverage verdict.
 *
 * @since 0.1
 */
@EnableGeneratorController
@DisplayName("CoverageVerdict")
class CoverageVerdictTest {

    @Test
    @DisplayName("freezes the low-coverage list against later mutation")
    void freezesTheLowCoverageList() {
        List<CoverageItem> lowCoverage = new ArrayList<>(List.of(item(30)));
        CoverageVerdict verdict = CoverageVerdict.builder()
                .passed(false)
                .threshold(80)
                .overallLine(30)
                .lowCoverage(lowCoverage)
                .build();

        lowCoverage.clear();

        assertEquals(1, verdict.lowCoverage().size(), "The verdict keeps its own frozen list");
    }

    @Test
    @DisplayName("refuses a threshold outside the percentage range")
    void refusesAThresholdOutsideTheRange() {
        var thresholdAbove = CoverageVerdict.builder().threshold(101).overallLine(50).lowCoverage(List.of());
        var thresholdBelow = CoverageVerdict.builder().threshold(-1).overallLine(50).lowCoverage(List.of());

        assertThrows(IllegalArgumentException.class, thresholdAbove::build, "A threshold above 100 is refused");
        assertThrows(IllegalArgumentException.class, thresholdBelow::build, "A negative threshold is refused");
    }

    @Test
    @DisplayName("refuses an overall line percentage outside the range")
    void refusesAnOverallLineOutsideTheRange() {
        var lineAbove = CoverageVerdict.builder().threshold(80).overallLine(100.5).lowCoverage(List.of());

        assertThrows(IllegalArgumentException.class, lineAbove::build, "An overall line above 100 is refused");
    }

    @Test
    @DisplayName("refuses a passed flag that contradicts the line")
    void refusesAPassedFlagThatContradictsTheLine() {
        var inconsistent = CoverageVerdict.builder().passed(true).threshold(80).overallLine(50).lowCoverage(List.of());
        var atThreshold = CoverageVerdict.builder().passed(false).threshold(80).overallLine(80).lowCoverage(List.of());
        var aboveThreshold = CoverageVerdict.builder().passed(false).threshold(80).overallLine(90).lowCoverage(List.of());

        assertThrows(IllegalArgumentException.class, inconsistent::build,
                "A passed flag below the threshold is refused");
        assertThrows(IllegalArgumentException.class, atThreshold::build,
                "A failing flag at the threshold is refused");
        assertThrows(IllegalArgumentException.class, aboveThreshold::build,
                "A failing flag above the threshold is refused");
    }

    @Test
    @DisplayName("keeps a passing verdict without a low-coverage item")
    void keepsAPassingVerdict() {
        double overallLine = Generators.integers(80, 100).next().doubleValue();
        CoverageVerdict verdict = CoverageVerdict.builder()
                .passed(true)
                .threshold(80)
                .overallLine(overallLine)
                .lowCoverage(List.of())
                .build();

        assertTrue(verdict.passed(), "A line at or above the threshold passes");
    }

    @Test
    @DisplayName("the item helper draws only non-blank names over 10,000 draws")
    void itemHelperDrawsOnlyNonBlankNames() {
        for (var index = 0; index < 10_000; index++) {
            var item = item(Generators.integers(0, 100).next().doubleValue());
            assertFalse(item.name().isBlank(), "the item helper never draws a blank name");
        }
    }

    private static CoverageItem item(double line) {
        return CoverageItem.builder()
                .name(Generators.nonBlankStrings().next())
                .line(line)
                .missedMethods(List.of())
                .build();
    }
}
