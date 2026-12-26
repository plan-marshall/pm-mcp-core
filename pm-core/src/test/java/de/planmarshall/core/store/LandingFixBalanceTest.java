/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.findings.FixBalance;
import de.planmarshall.core.findings.FixBalance.Size;
import de.planmarshall.core.findings.RemediationClass;
import de.planmarshall.core.findings.RemediationRound;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The balance of a plan's fixes as members of its landing envelope (PM-WF-7; Phase Workflows § Landing Envelope,
 * <em>Fix Balance</em>). The member names and {@code unknown} are the contract of the envelope.
 */
@EnableGeneratorController
@DisplayName("Fix balance in the landing envelope")
class LandingFixBalanceTest {

    private static final Path FILE = Path.of("landing-envelope.json");
    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";

    private final LandingEnvelope envelope = CoreGenerators.landingEnvelopes().next();

    private static FixBalance balance(FixBalance.Round round, Size landed) {
        return FixBalance.builder().rounds(List.of(round)).sizeBeforeFix(new Size(0, 0)).sizeAtLanding(landed)
                .binaryFiles(List.of("docs/shot.png")).complete(true).build();
    }

    @Test
    @DisplayName("states each round, both sizes and the binary files, and is read back by the strict codec")
    void writesTheBalance() {
        int cleared = Generators.integers(0, 50).next();
        int added = Generators.integers(1, 900).next();
        var round = FixBalance.Round.builder().remediation(new RemediationRound(RemediationClass.CI_FAILURE, 2))
                .commitSha(COMMIT).findingsCleared(cleared).findingsIntroduced(cleared + 1).size(new Size(added, 3))
                .build();

        var written = LandingFixBalance.withFixBalance(envelope, balance(round, new Size(added, 7)));
        var read = LandingEnvelopeCodec.read(FILE, LandingEnvelopeCodec.write(written));

        assertAll("the members of the balance",
                () -> assertEquals("[{\"remediation_class\":\"ci-failure\",\"round\":2,\"commit_sha\":\"" + COMMIT
                        + "\",\"findings_cleared\":" + cleared + ",\"findings_introduced\":" + (cleared + 1)
                        + ",\"net_worse\":true,\"lines_added\":" + added + ",\"lines_removed\":3}]",
                        read.member("fix_balance").orElseThrow(), "the row states the figures of the round"),
                () -> assertEquals("{\"lines_added\":0,\"lines_removed\":0}",
                        read.member("size_before_fix").orElseThrow(), "a measured empty change is 0"),
                () -> assertEquals("{\"lines_added\":" + added + ",\"lines_removed\":7}",
                        read.member("size_at_landing").orElseThrow(), "the size at the landing is stated"),
                () -> assertEquals("[\"docs/shot.png\"]", read.member("binary_files").orElseThrow(),
                        "the binary file is named"),
                () -> assertEquals(envelope.member("identity"), read.member("identity"),
                        "the other members are kept as they were"));
    }

    @Test
    @DisplayName("states a figure that could not be read as unknown and never as 0")
    void unknownFigures() {
        var round = FixBalance.Round.builder().remediation(new RemediationRound(RemediationClass.ANALYSIS, 1))
                .commitSha(COMMIT).findingsIntroduced(2).build();

        var written = LandingFixBalance.withFixBalance(envelope, balance(round, null));
        var row = written.member("fix_balance").orElseThrow();

        assertAll("the unknown figures",
                () -> assertTrue(row.contains("\"findings_cleared\":\"unknown\""), "the cleared count is unknown"),
                () -> assertTrue(row.contains("\"net_worse\":\"unknown\""), "no verdict rests on an unknown count"),
                () -> assertTrue(row.contains("\"lines_added\":\"unknown\",\"lines_removed\":\"unknown\""),
                        "the lines of the fix are unknown"),
                () -> assertEquals("\"unknown\"", written.member("size_at_landing").orElseThrow(),
                        "the unread size is unknown"),
                () -> assertEquals(written, LandingEnvelopeCodec.read(FILE, LandingEnvelopeCodec.write(written)),
                        "the strict codec accepts the unknown figures"));
    }

    @Test
    @DisplayName("of a plan without a fix is an explicit empty list")
    void planWithoutFix() {
        var size = new Size(Generators.integers(0, 90).next(), 1);

        var written = LandingFixBalance.withFixBalance(envelope, FixBalance.builder().rounds(List.of())
                .sizeBeforeFix(size).sizeAtLanding(size).binaryFiles(List.of()).complete(true).build());

        assertAll("a plan without a fix",
                () -> assertEquals("[]", written.member("fix_balance").orElseThrow(), "no fix is an empty list"),
                () -> assertEquals(written.member("size_before_fix"), written.member("size_at_landing"),
                        "both sizes of the plan are equal"));
    }

    @Test
    @DisplayName("is refused when net_worse disagrees with the counts of its row")
    void netWorseDisagrees() {
        var round = FixBalance.Round.builder().remediation(new RemediationRound(RemediationClass.SELF_REVIEW, 1))
                .commitSha(COMMIT).findingsCleared(3).findingsIntroduced(1).build();
        var document = new String(LandingEnvelopeCodec.write(
                LandingFixBalance.withFixBalance(envelope, balance(round, null))), UTF_8);
        var contradiction = document.replace("\"net_worse\":false", "\"net_worse\":true").getBytes(UTF_8);
        var unread = document.replace("\"net_worse\":false", "\"net_worse\":\"unknown\"").getBytes(UTF_8);

        assertAll("the contradicting verdict",
                () -> assertThrows(StoreRefusal.class, () -> LandingEnvelopeCodec.read(FILE, contradiction),
                        "a verdict against the counts is refused"),
                () -> assertThrows(StoreRefusal.class, () -> LandingEnvelopeCodec.read(FILE, unread),
                        "an unknown verdict over known counts is refused"));
    }
}
