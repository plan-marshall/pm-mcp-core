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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.workflow.finalize.BodySection;

/**
 * The Fix Balance section of a plan's completion report (PM-WF-7, PM-WF-13; Store Schemas § Fix Attribution and § Fix
 * Size): what each remediation round with a landed fix commit cleared, introduced and changed, the rounds that ended
 * net worse, the size of the plan's change before its first fix and at the landing, and the binary files, which count
 * no lines.
 * <p>
 * The renderer is a pure function over the {@link FixBalance} the report holds, so an archived plan shows the same
 * section. A plan without a fix has the section with a sentence that says so. A figure that could not be read is shown
 * as {@value FixBalance#UNKNOWN}.
 *
 * @since 0.1
 */
@UtilityClass
public class FixBalanceSection {

    /** The heading of the section. */
    public static final String HEADING = "## Fix Balance";

    /** The text of a plan whose ledger holds no fix commit. */
    public static final String NO_FIX = "No fix of a remediation round landed.";

    /**
     * @param balance the balance of the plan's fixes
     * @return the section; refused when the path of a binary file holds a hidden character, naming the field as
     *         {@code binary_files[<index>]}
     * @throws NullPointerException if the balance is {@code null}
     */
    public static BodySection render(FixBalance balance) {
        Objects.requireNonNull(balance, "balance");
        for (var index = 0; index < balance.binaryFiles().size(); index++) {
            var refused = BodySection.check("binary_files[%d]".formatted(index), balance.binaryFiles().get(index));
            if (refused.isPresent()) {
                return refused.get();
            }
        }
        var lines = new ArrayList<String>();
        lines.add(HEADING);
        lines.add("");
        addRounds(lines, balance);
        lines.add("");
        lines.add("Size before the first fix: %s; at the landing: %s.".formatted(FixBalance.text(balance.sizeBeforeFix()),
                FixBalance.text(balance.sizeAtLanding())));
        if (!balance.binaryFiles().isEmpty()) {
            lines.add("Binary files, which count no lines: " + balance.binaryFiles().stream().map(BodySection::code)
                    .collect(Collectors.joining(", ")) + ".");
        }
        if (!balance.complete()) {
            lines.add("The change ledger could not be read whole: a round may be missing.");
        }
        return new BodySection.Rendered(HEADING, String.join("\n", lines));
    }

    private static void addRounds(List<String> lines, FixBalance balance) {
        if (balance.rounds().isEmpty()) {
            if (balance.complete()) {
                lines.add(NO_FIX);
            } else {
                lines.add("No fix of a remediation round could be read.");
            }
            return;
        }
        lines.add("| Fix | Commit | Cleared | Introduced | Net worse | Size |");
        lines.add("|---|---|---|---|---|---|");
        for (var round : balance.rounds()) {
            lines.add("| %s | `%s` | %s | %s | %s | %s |".formatted(name(round.remediation()), round.commitSha(),
                    FixBalance.text(round.findingsCleared()), FixBalance.text(round.findingsIntroduced()),
                    round.netWorse().map(worse -> worse.booleanValue() ? "yes" : "no").orElse(FixBalance.UNKNOWN),
                    FixBalance.text(round.size())));
        }
        var netWorse = balance.netWorseRounds();
        if (!netWorse.isEmpty()) {
            lines.add("");
            lines.add("Net worse, more findings introduced than cleared: " + netWorse.stream()
                    .map(round -> name(round.remediation())).collect(Collectors.joining(", ")) + ".");
        }
        lines.add("");
        lines.add(FixBalance.ATTRIBUTION_NOTE);
    }

    private static String name(RemediationRound round) {
        return "`%s` round %d".formatted(round.remediationClass().wireName(), round.round());
    }
}
