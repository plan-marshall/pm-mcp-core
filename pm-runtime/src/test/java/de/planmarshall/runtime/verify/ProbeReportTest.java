/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import static de.planmarshall.runtime.testing.generators.RuntimeGenerators.words;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The compiled probe report of the stage tasks (PM-CLIENT-5, Harness Profiles § Profile Verification): the block, its
 * closed key vocabulary, the harness's own text around it that an evaluator never reads, and the shapes a malformed block
 * answers.
 * <p>
 * Contract literals that stay: the marker, the keys, the closed values of {@code sigterm}, {@code relay} and
 * {@code pointer}, the usage placeholders {@code missing} and {@code differs}, and the activity kinds. The environment
 * names and the figures' names are generated.
 */
@EnableGeneratorController
@DisplayName("The probe report")
class ProbeReportTest {

    @Test
    @DisplayName("a block carries every observable of the five stages")
    void blockCarriesEveryObservable() {
        var name = words().next();
        var report = ProbeReport.parse("""
                the harness's own answer
                [[pm-probe]]
                version=2.1.0
                event=text
                event=tool_call
                env=%s
                exit=0
                sigterm=exited
                relay=none
                pointer=resolved
                usage.input_tokens=12
                """.formatted(name));

        assertAll(
                () -> assertTrue(report.present(), "The marker is present"),
                () -> assertTrue(report.wellFormed(), "Every line is understood"),
                () -> assertEquals("2.1.0", report.version(), "The version line is read"),
                () -> assertEquals(Set.of("text", "tool_call"), report.eventKinds(), "Both activity kinds are read"),
                () -> assertEquals(Set.of(name), report.environmentNames(), "The environment name is read"),
                () -> assertEquals(0, report.exitCode(), "The worker's exit code is read"),
                () -> assertTrue(report.sigtermExited(), "The worker exited on SIGTERM"),
                () -> assertFalse(report.relayLeft(), "The worker left no relay"),
                () -> assertTrue(report.pointerResolved(), "The pointer resolved"),
                () -> assertEquals(Map.of("input_tokens", "12"), report.figures(), "The usage figure is read"));
    }

    @Test
    @DisplayName("the harness's own text around the block is ignored")
    void textAroundTheBlockIsIgnored() {
        var report = ProbeReport.parse("""
                version=9.9.9
                event=bogus
                [[pm-probe]]
                version=2.1.0
                exit=0
                """);

        assertAll(
                () -> assertTrue(report.wellFormed(), "Only the block is read"),
                () -> assertEquals("2.1.0", report.version(), "A text before the marker is not the version"),
                () -> assertEquals(Set.of(), report.eventKinds(), "A text before the marker is not a kind"),
                () -> assertEquals(0, report.exitCode(), "The block's exit code is read"));
    }

    @Test
    @DisplayName("an output without a marker carries no report")
    void withoutMarkerIsAbsent() {
        var report = ProbeReport.parse(words().next());

        assertAll(
                () -> assertFalse(report.present(), "No marker means no report"),
                () -> assertFalse(report.wellFormed(), "An absent report is not well formed"),
                () -> assertEquals(-1, report.exitCode(), "No exit code was read"));
    }

    @Test
    @DisplayName("an unknown key makes the report malformed")
    void unknownKeyIsMalformed() {
        var report = ProbeReport.parse("[[pm-probe]]\nunknown=value\n");

        assertAll(
                () -> assertTrue(report.present(), "The marker is present"),
                () -> assertFalse(report.wellFormed(), "The unknown key is not understood"));
    }

    @Test
    @DisplayName("a duplicated single-valued key makes the report malformed")
    void duplicateKeyIsMalformed() {
        var report = ProbeReport.parse("[[pm-probe]]\nexit=0\nexit=0\n");

        assertFalse(report.wellFormed(), "The duplicated key is not understood");
    }

    @Test
    @DisplayName("a value outside its closed set makes the report malformed")
    void unknownValueIsMalformed() {
        var report = ProbeReport.parse("[[pm-probe]]\nevent=bogus\nsigterm=maybe\n");

        assertFalse(report.wellFormed(), "An unknown value is not understood");
    }

    @Test
    @DisplayName("a usage figure reads its declared placeholders")
    void usagePlaceholdersAreRead() {
        var report = ProbeReport.parse("[[pm-probe]]\nusage.input_tokens=missing\nusage.output_tokens=differs\n");

        assertAll(
                () -> assertTrue(report.wellFormed(), "The placeholders are understood"),
                () -> assertEquals("missing", report.figures().get("input_tokens"), "A missing figure is read"),
                () -> assertEquals("differs", report.figures().get("output_tokens"), "A differing figure is read"));
    }

    @Test
    @DisplayName("the last block of the output is the task's own")
    void lastBlockWins() {
        var report = ProbeReport.parse("""
                [[pm-probe]]
                version=9.9.9
                [[pm-probe]]
                version=2.1.0
                """);

        assertAll(
                () -> assertTrue(report.wellFormed(), "The task's block is understood"),
                () -> assertEquals("2.1.0", report.version(), "The last block is the observation"),
                () -> assertTrue(report.readable(), "The last block is a measurement"));
    }

    @Test
    @DisplayName("a line after the block that carries no key makes it malformed")
    void lineAfterTheBlockIsMalformed() {
        var report = ProbeReport.parse("[[pm-probe]]\nversion=2.1.0\nelapsed=1234 ms\n");

        assertAll(
                () -> assertTrue(report.present(), "The marker is present"),
                () -> assertFalse(report.wellFormed(), "The trailing text is not understood"),
                () -> assertFalse(report.readable(), "A malformed block is no measurement"));
    }

    @Test
    @DisplayName("a value outside its bounds does not enter an observation set")
    void invalidValuesDoNotEnterTheSets() {
        var report = ProbeReport.parse("[[pm-probe]]\nenv=\nenv=" + "a".repeat(65) + "\nenv=a\u0001b\nevent=bogus\n");

        assertAll(
                () -> assertFalse(report.wellFormed(), "An invalid value makes the report malformed"),
                () -> assertEquals(Set.of(), report.environmentNames(), "No invalid name enters the set"),
                () -> assertEquals(Set.of(), report.eventKinds(), "No unknown kind enters the set"));
    }

    @Test
    @DisplayName("an exit code with too many digits makes the report malformed")
    void exitCodeWithTooManyDigitsIsMalformed() {
        var report = ProbeReport.parse("[[pm-probe]]\nexit=2147483648\n");

        assertAll(
                () -> assertFalse(report.wellFormed(), "The oversized exit code is not understood"),
                () -> assertEquals(-1, report.exitCode(), "No exit code was read"));
    }
}
