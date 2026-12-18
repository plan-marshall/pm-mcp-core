/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.workflow.finalize.SecurityHistory.Entry;

/**
 * Proves that the builder of {@link Entry} builds the value of its canonical constructor.
 */
// The file path fixture and finding id shape are contract literals of this test.
@EnableGeneratorController
@DisplayName("Security history entry builder")
class SecurityHistoryRecordsTest {

    @Test
    @DisplayName("the builder builds the entry the canonical constructor builds")
    void entryBuilderEqualsConstructor() {
        var summary = Generators.letterStrings(5, 30).next();
        var filePath = "src/" + Generators.letterStrings(3, 12).next() + ".java";
        var line = Generators.integers(1, 500).next();
        var planId = "plan-" + Generators.letterStrings(3, 12).next();
        var fixCommit = "%040x".formatted(Generators.longs().next());
        var constructed = new Entry(summary, filePath, line, planId, fixCommit);
        var built = Entry.builder().summary(summary).filePath(filePath).line(line).planId(planId)
                .fixCommit(fixCommit).build();

        assertEquals(constructed, built, "the builder builds the same history entry");
    }

    @Test
    @DisplayName("the builder refuses a missing summary like the constructor")
    void entryBuilderRefusesMissingSummary() {
        var builder = Entry.builder().filePath("src/App.java").planId("plan-one");

        var exception = assertThrows(NullPointerException.class, builder::build,
                "the builder refuses a missing summary");

        assertEquals("summary", exception.getMessage(), "the refusal names the missing summary");
    }
}
