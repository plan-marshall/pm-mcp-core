/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.FixBalance.Round;
import de.planmarshall.core.findings.FixBalance.Size;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.workflow.finalize.BodySection;

/**
 * The Fix Balance section of the completion report (PM-WF-7, PM-WF-13). The texts of the section and {@code unknown}
 * are its contract; the counts are generated.
 */
@EnableGeneratorController
@DisplayName("Fix balance section")
class FixBalanceSectionTest {

    private static final String FIRST = "1".repeat(40);
    private static final String SECOND = "2".repeat(40);

    private static String text(FixBalance balance) {
        return assertInstanceOf(BodySection.Rendered.class, FixBalanceSection.render(balance),
                "the section is rendered").text();
    }

    @Test
    @DisplayName("lists two rounds, names the one that is net worse and states both sizes and the binary file")
    void twoRounds() {
        int cleared = Generators.integers(2, 60).next();
        var better = Round.builder().remediation(new RemediationRound(RemediationClass.CI_FAILURE, 1))
                .commitSha(FIRST).findingsCleared(cleared).findingsIntroduced(1).size(new Size(12, 3)).build();
        var worse = Round.builder().remediation(new RemediationRound(RemediationClass.ANALYSIS, 1)).commitSha(SECOND)
                .findingsCleared(cleared).findingsIntroduced(cleared + 1).size(new Size(90, 0)).build();

        var text = text(FixBalance.builder().rounds(List.of(better, worse)).sizeBeforeFix(new Size(40, 5))
                .sizeAtLanding(new Size(140, 8)).binaryFiles(List.of("docs/shot.png")).complete(true).build());

        assertAll("the section of two rounds",
                () -> assertTrue(text.contains("| `ci-failure` round 1 | `%s` | %d | 1 | no | +12 -3 |"
                        .formatted(FIRST, cleared)), "the first round has its row"),
                () -> assertTrue(text.contains("| `analysis` round 1 | `%s` | %d | %d | yes | +90 -0 |"
                        .formatted(SECOND, cleared, cleared + 1)), "the second round has its row"),
                () -> assertTrue(text.contains("introduced than cleared: `analysis` round 1."),
                        "only the net worse round is named"),
                () -> assertTrue(text.contains("before the first fix: +40 -5; at the landing: +140 -8."),
                        "both sizes are stated"),
                () -> assertTrue(text.contains("`docs/shot.png`"), "the binary file is named"),
                () -> assertTrue(text.contains("states a location, not a cause"),
                        "the counts carry what an attribution means"));
    }

    @Test
    @DisplayName("of a plan without a fix says so")
    void withoutFix() {
        var size = new Size(Generators.integers(0, 60).next(), 2);

        var text = text(FixBalance.builder().rounds(List.of()).sizeBeforeFix(size).sizeAtLanding(size)
                .binaryFiles(List.of()).complete(true).build());

        assertEquals("## Fix Balance\n\nNo fix of a remediation round landed.\n\nSize before the first fix: "
                + size + "; at the landing: " + size + ".", text, "the empty section is explicit");
    }

    @Test
    @DisplayName("shows a figure that could not be read as unknown, and says when a round may be missing")
    void unknownFigures() {
        var round = Round.builder().remediation(new RemediationRound(RemediationClass.LOOP_BACK, 2)).commitSha(FIRST)
                .build();

        var text = text(FixBalance.builder().rounds(List.of(round)).binaryFiles(List.of()).complete(false).build());
        var unreadable = text(FixBalance.builder().rounds(List.of()).binaryFiles(List.of()).complete(false).build());

        assertAll("the unknown figures",
                () -> assertTrue(text.contains("| unknown | unknown | unknown | unknown |"),
                        "every figure of the round is unknown"),
                () -> assertTrue(text.contains("before the first fix: unknown; at the landing: unknown."),
                        "both sizes are unknown"),
                () -> assertTrue(text.contains("a round may be missing"), "the unread ledger is stated"),
                () -> assertFalse(text.contains("Net worse, more"), "an unknown count makes no round net worse"),
                () -> assertFalse(unreadable.contains(FixBalanceSection.NO_FIX),
                        "an unread ledger is no plan without a fix"));
    }

    @Test
    @DisplayName("is refused when the path of a binary file holds a hidden character")
    void hiddenCharacterIsRefused() {
        var refused = assertInstanceOf(BodySection.Refused.class, FixBalanceSection.render(FixBalance.builder()
                        .rounds(List.of()).binaryFiles(List.of("a.png", "b\u202E.png")).complete(true).build()),
                "the hidden character is refused");

        assertEquals("binary_files[1]", refused.field(), "the refusal names the file");
    }
}
