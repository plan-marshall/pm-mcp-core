/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.recorded;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.profile.Accumulation;
import de.planmarshall.core.profile.ProfileRefusal;
import de.planmarshall.core.profile.UsageTurns;
import de.planmarshall.core.store.UsagePointers;

/**
 * The parsing fixtures of the recorded outputs (PM-CLIENT-5, Harness Profiles § Profile Verification): every fixture is
 * synthetic, and the stage {@code usage} reads the same row from it twice (the repeated evaluation a harness version's
 * figures are trusted after, {@code VerifiedUsage}). The figures the fixtures declare are the fixture's contract, so they
 * are literals here.
 */
@DisplayName("Recorded output fixtures")
class RecordedOutputsTest {

    private static final UsagePointers POINTERS = UsagePointers.builder()
            .inputTokens("/usage/input_tokens")
            .outputTokens("/usage/output_tokens")
            .build();

    private static final List<String> FIXTURES = fixtures();

    /** The fixtures are the directory's own set, so a new document is guarded without editing this test. */
    private static List<String> fixtures() {
        var resource = RecordedOutputsTest.class.getResource("/" + RecordedOutput.DIRECTORY);
        if (resource == null) {
            throw new IllegalStateException("the recorded-output directory is absent");
        }
        try (var files = Files.list(Path.of(resource.toURI()))) {
            return files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".json"))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new IllegalStateException("the recorded-output directory cannot be listed", e);
        } catch (URISyntaxException e) {
            throw new IllegalStateException("the recorded-output directory is not a file", e);
        }
    }

    @Test
    @DisplayName("every fixture that is present is labelled synthetic")
    void everyFixtureIsSynthetic() {
        assertAll(FIXTURES.stream().map(name -> () -> assertTrue(RecordedOutput.read(name).synthetic(),
                "the listed fixture is labelled synthetic")));
    }

    @Test
    @DisplayName("a fixture without the label is refused")
    void aFixtureWithoutTheLabelIsRefused() {
        var document = """
                {
                  "format_version": 1,
                  "harness": "acme-cli",
                  "harness_version": "1.0.0",
                  "stage": "usage",
                  "accumulation": "per_turn",
                  "result_pointer": null,
                  "lines": []
                }
                """.getBytes(StandardCharsets.UTF_8);

        assertThrows(ProfileRefusal.class, () -> RecordedOutput.parse(document, "unlabelled.json"),
                "a fixture without the label is refused");
    }

    @Test
    @DisplayName("a fixture of another stage declares no accumulation")
    void aForeignStageFixtureIsRepresentable() {
        var fixture = RecordedOutput.read("events-acme-null-accumulation.json");

        assertAll(
                () -> assertEquals("events", fixture.stage(), "the fixture's stage is read"),
                () -> assertEquals(Accumulation.PER_TURN, fixture.accumulation(),
                        "a foreign stage reads the default"),
                () -> assertTrue(fixture.synthetic(), "the fixture is labelled synthetic"));
    }

    @Test
    @DisplayName("a recorded fixture may state that it is not synthetic")
    void aRecordedFixtureMayBeReal() {
        var document = """
                {
                  "format_version": 1,
                  "synthetic": false,
                  "harness": "acme-cli",
                  "harness_version": "1.0.0",
                  "stage": "usage",
                  "accumulation": "per_turn",
                  "result_pointer": null,
                  "lines": []
                }
                """.getBytes(StandardCharsets.UTF_8);

        assertFalse(RecordedOutput.parse(document, "recorded.json").synthetic(),
                "a real recording is not labelled synthetic");
    }

    @Test
    @DisplayName("a per_turn fixture hands the turns' own figures to the stage")
    void perTurnFixtureSumsTheOwnFigures() {
        var fixture = RecordedOutput.read("usage-acme-per-turn.json");

        var figures = UsageTurns.figures(UsageTurns.row(POINTERS, fixture.accumulation(), fixture.lines(),
                fixture.resultPointer()));

        assertAll(
                () -> assertEquals(Map.of("input_tokens", new BigDecimal("770"),
                        "output_tokens", new BigDecimal("120")), figures, "the turns' figures are summed"),
                () -> assertTrue(figures.get("input_tokens").compareTo(new BigDecimal("9999")) < 0,
                        "the final result line is excluded"));
    }

    @Test
    @DisplayName("a running_total fixture hands each turn's own figures to the stage")
    void runningTotalFixtureTurnsTotalsIntoOwnFigures() {
        var fixture = RecordedOutput.read("usage-acme-running-total.json");

        var figures = UsageTurns.figures(UsageTurns.row(POINTERS, fixture.accumulation(), fixture.lines(),
                fixture.resultPointer()));

        assertAll(
                () -> assertEquals(new BigDecimal("480"), figures.get("input_tokens"),
                        "the running totals are turned into turns"),
                () -> assertEquals(new BigDecimal("90"), figures.get("output_tokens"),
                        "the restarted total counts zero"));
    }

    @Test
    @DisplayName("the recorded window of a fixture is the parser's own figures")
    void theRecordedWindowIsTheParsersFigures() {
        var fixture = RecordedOutput.read("usage-acme-per-turn.json");

        var own = UsageTurns.ownFigures(POINTERS, fixture.accumulation(), fixture.lines(), fixture.resultPointer());

        assertEquals(3, own.size(), "the result line is excluded from the window");
    }
}
