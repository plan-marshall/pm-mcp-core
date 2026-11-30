/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.launch;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.Accumulation;
import de.planmarshall.core.profile.JsonDocument;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.profile.ProfileStages;
import de.planmarshall.core.profile.ProfileStages.UsageResult;
import de.planmarshall.core.profile.ProfileStages.UsageStatus;
import de.planmarshall.core.profile.UsageTurns;
import de.planmarshall.core.store.UsagePointers;

/**
 * The repeated evaluation a harness version's figures are trusted after (PM-CLIENT-5, Harness Profiles § Profile
 * Verification; § Tokens, Not Money): one recorded output of the stage {@code usage}, parsed twice through the same
 * window and handed to {@link VerifiedUsage}. The fixture is synthetic — it is written for the test — and the two figures
 * it declares are its contract, so they are literals here.
 * <p>
 * The fixture follows the format of {@code pm-core}'s {@code recorded/} directory (its {@code README.adoc} states it); it
 * lives in this module's own test resources because a test resource does not travel with the {@code pm-core:tests}
 * artifact.
 */
@EnableGeneratorController
@DisplayName("A recorded usage evaluation trusted after repetition")
class RecordedUsageEvaluationTest {

    private static final String FIXTURE = "/de/planmarshall/runtime/launch/recorded/usage-acme-per-turn.json";
    private static final String MODEL = "a-model";
    private static final UsagePointers POINTERS = UsagePointers.builder()
            .inputTokens("/usage/input_tokens")
            .outputTokens("/usage/output_tokens")
            .build();

    @Test
    @DisplayName("two evaluations of the recorded output are trusted and agree")
    void twoEvaluationsOfTheRecordedOutputAgree() {
        var first = evaluation();
        var second = evaluation();

        assertAll(
                () -> assertTrue(VerifiedUsage.trusted(List.of(first, second)), "the repeated read is trusted"),
                () -> assertEquals(List.of(new HarnessEnrolment.UsageReport.StartContext("writer", MODEL, 120L)),
                        VerifiedUsage.install(List.of(first, second)).startContext(),
                        "the start context crosses the seam"),
                () -> assertEquals("reported", VerifiedUsage.install(List.of(first, second)).figures().get("input"),
                        "the recorded input figure is reported"));
    }

    private static UsageResult evaluation() {
        var lines = lines();
        var row = UsageTurns.row(POINTERS, Accumulation.PER_TURN, lines, "/result");
        var figures = new LinkedHashMap<String, UsageStatus>();
        figures.put("input_tokens", UsageStatus.REPORTED);
        figures.put("output_tokens", UsageStatus.REPORTED);
        for (var figure : ProfileStages.REPORT_FIGURES) {
            figures.putIfAbsent(figure, UsageStatus.MISSING);
        }
        var parsed = new LinkedHashMap<>(UsageTurns.figures(row));
        return new UsageResult(figures, parsed,
                List.of(new ProfileStages.StartContext("writer", MODEL, 120L)));
    }

    private static List<JsonNode> lines() {
        try (InputStream in = RecordedUsageEvaluationTest.class.getResourceAsStream(FIXTURE)) {
            if (in == null) {
                throw new IllegalStateException("recorded output is absent: " + FIXTURE);
            }
            var root = JsonDocument.parse(in.readAllBytes(), "recorded/usage-acme-per-turn.json");
            return root.member("lines")
                    .orElseThrow(() -> new IllegalStateException("the fixture carries no lines"))
                    .elements();
        } catch (IOException e) {
            throw new IllegalStateException("recorded output could not be read: " + FIXTURE, e);
        }
    }

    @Test
    @DisplayName("the recorded window is the sum of the turns' own figures")
    void theRecordedWindowIsTheTurnsSum() {
        var row = UsageTurns.row(POINTERS, Accumulation.PER_TURN, lines(), "/result");

        assertAll(
                () -> assertEquals(new BigDecimal("370"), UsageTurns.figures(row).get("input_tokens"),
                        "the input figure sums the two turns"),
                () -> assertEquals(new BigDecimal("70"), UsageTurns.figures(row).get("output_tokens"),
                        "the output figure sums the two turns"));
    }
}
