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
 * Verification; § Tokens, Not Money): one recorded output of the stage {@code usage}, read twice through the same window
 * and handed to {@link VerifiedUsage}. The fixture follows the format of {@code pm-core}'s {@code recorded/} directory
 * (see the {@code README.adoc} beside it) and is synthetic; the figures it declares are its contract, so they are
 * literals here.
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

    @Test
    @DisplayName("the recorded window and its accumulation are read from the document")
    void theRecordedWindowIsReadFromTheDocument() {
        var recorded = read();

        var row = UsageTurns.row(POINTERS, recorded.accumulation(), recorded.lines(), recorded.resultPointer());

        assertAll(
                () -> assertTrue(recorded.synthetic(), "the fixture says it is synthetic"),
                () -> assertEquals(Accumulation.PER_TURN, recorded.accumulation(), "the accumulation is the file's"),
                () -> assertEquals(new BigDecimal("770"), UsageTurns.figures(row).get("input_tokens"),
                        "the input figure sums the three turns"),
                () -> assertEquals(new BigDecimal("120"), UsageTurns.figures(row).get("output_tokens"),
                        "the output figure sums the three turns"));
    }

    private static UsageResult evaluation() {
        var recorded = read();
        var row = UsageTurns.row(POINTERS, recorded.accumulation(), recorded.lines(), recorded.resultPointer());
        var figures = new LinkedHashMap<String, UsageStatus>();
        figures.put("input_tokens", UsageStatus.REPORTED);
        figures.put("output_tokens", UsageStatus.REPORTED);
        for (var figure : ProfileStages.REPORT_FIGURES) {
            figures.putIfAbsent(figure, UsageStatus.MISSING);
        }
        return new UsageResult(figures, new LinkedHashMap<>(UsageTurns.figures(row)),
                List.of(new ProfileStages.StartContext("writer", MODEL, 120L)));
    }

    private static Recorded read() {
        try (InputStream in = RecordedUsageEvaluationTest.class.getResourceAsStream(FIXTURE)) {
            if (in == null) {
                throw new IllegalStateException("recorded output is absent: " + FIXTURE);
            }
            var root = JsonDocument.parse(in.readAllBytes(), "recorded/usage-acme-per-turn.json");
            var accumulation = Accumulation.fromWireName(
                    member(root, "accumulation").text().orElseThrow(() -> new IllegalStateException("no name")))
                    .orElseThrow(() -> new IllegalStateException("not an accumulation"));
            var resultPointer = member(root, "result_pointer");
            var synthetic = member(root, "synthetic").booleanValue()
                    .orElseThrow(() -> new IllegalStateException("no synthetic label"));
            var lines = member(root, "lines").elements();
            return new Recorded(accumulation, resultPointer.isNull() ? "" : resultPointer.text().orElse(""),
                    synthetic, lines);
        } catch (IOException e) {
            throw new IllegalStateException("recorded output could not be read: " + FIXTURE, e);
        }
    }

    private static JsonNode member(JsonNode root, String name) {
        var value = root.member(name);
        return value.orElseThrow(() -> new IllegalStateException("the fixture carries no '" + name + "'"));
    }

    /** The fixture's own format fields, so a change to the document is detected. */
    private record Recorded(Accumulation accumulation, String resultPointer, boolean synthetic, List<JsonNode> lines) {
    }
}
