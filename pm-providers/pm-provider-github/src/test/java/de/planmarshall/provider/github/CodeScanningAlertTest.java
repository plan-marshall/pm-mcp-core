/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.github;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The code scanning read model: the alert, instance and analysis records refuse a missing or blank member.
 */
@EnableGeneratorController
@DisplayName("CodeScanningAlert records")
class CodeScanningAlertTest {

    private static String word() {
        return Generators.letterStrings(3, 10).next();
    }

    private static CodeScanningAlert alert(int number, int line, String tool, String ruleId, String path,
            String message) {
        return CodeScanningAlert.builder().number(number).tool(tool).ruleId(ruleId).path(path).line(line)
                .message(message).build();
    }

    @Test
    @DisplayName("refuses an alert number or line below one")
    void refusesNonPositiveNumbers() {
        var zeroNumber = assertThrows(IllegalArgumentException.class,
                () -> alert(0, 1, word(), word(), word(), word()), "a zero alert number is refused");
        var zeroLine = assertThrows(IllegalArgumentException.class,
                () -> alert(1, 0, word(), word(), word(), word()), "a zero alert line is refused");

        assertEquals("the alert number is at least 1", zeroNumber.getMessage(),
                "the refusal names the alert number rule");
        assertEquals("the alert line is at least 1", zeroLine.getMessage(),
                "the refusal names the alert line rule");
    }

    @Test
    @DisplayName("refuses a blank alert tool, rule id, path or message")
    void refusesBlankAlertTexts() {
        var tool = assertThrows(IllegalArgumentException.class,
                () -> alert(1, 1, " ", word(), word(), word()), "a blank tool is refused");
        var rule = assertThrows(IllegalArgumentException.class,
                () -> alert(1, 1, word(), " ", word(), word()), "a blank rule id is refused");
        var path = assertThrows(IllegalArgumentException.class,
                () -> alert(1, 1, word(), word(), " ", word()), "a blank path is refused");
        var message = assertThrows(IllegalArgumentException.class,
                () -> alert(1, 1, word(), word(), word(), " "), "a blank message is refused");

        assertEquals("the alert tool, rule id, path and message are never blank", tool.getMessage(),
                "the blank text refusal names the rule");
        assertEquals(tool.getMessage(), rule.getMessage(), "the rule id refusal shares the rule text");
        assertEquals(tool.getMessage(), path.getMessage(), "the path refusal shares the rule text");
        assertEquals(tool.getMessage(), message.getMessage(), "the message refusal shares the rule text");
    }

    @Test
    @DisplayName("refuses an instance without a ref or commit and an analysis without tool or commit")
    void refusesBlankInstanceAndAnalysisMembers() {
        var instanceRef = assertThrows(IllegalArgumentException.class,
                () -> new CodeScanningAlert.Instance(" ", word()), "a blank instance ref is refused");
        var instanceCommit = assertThrows(IllegalArgumentException.class,
                () -> new CodeScanningAlert.Instance(word(), " "), "a blank instance commit is refused");
        var analysisTool = assertThrows(IllegalArgumentException.class,
                () -> new CodeScanningAlert.Analysis(" ", word(), false), "a blank analysis tool is refused");
        var analysisCommit = assertThrows(IllegalArgumentException.class,
                () -> new CodeScanningAlert.Analysis(word(), " ", false), "a blank analysis commit is refused");

        assertEquals("an alert instance carries a ref and a commit", instanceRef.getMessage(),
                "the instance refusal names the rule");
        assertEquals(instanceRef.getMessage(), instanceCommit.getMessage(),
                "both instance refusals share the rule text");
        assertEquals("an analysis carries a tool and a commit", analysisTool.getMessage(),
                "the analysis refusal names the rule");
        assertEquals(analysisTool.getMessage(), analysisCommit.getMessage(),
                "both analysis refusals share the rule text");
    }
}
