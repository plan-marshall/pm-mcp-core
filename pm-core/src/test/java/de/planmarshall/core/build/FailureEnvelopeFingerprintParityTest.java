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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.store.FailureEnvelopeCodec;
import de.planmarshall.core.store.JobId;

/**
 * Verifies end-to-end parity between {@link FailureFingerprint#of(Diagnostic)} and the serialized
 * {@link de.planmarshall.core.store.FailureEnvelope} emitted through real {@link FailureGathering} and round-tripped via
 * {@link FailureEnvelopeCodec} across all 15 {@link Category} values, plus the cut-then-normalise rule measured in
 * Unicode code points.
 */
@DisplayName("FailureEnvelope and FailureFingerprint end-to-end parity")
class FailureEnvelopeFingerprintParityTest {

    private static Stream<Category> allCategories() {
        return Stream.of(Category.values());
    }

    private static FailureGathering.Context context() {
        return new FailureGathering.Context("plan-ar-09", new JobId("b-0123456789abcdef"), "verify",
                "quality-gate", "maven", false, false, Instant.parse("2026-10-22T10:00:00Z"));
    }

    @Test
    @DisplayName("all 15 Category constants map across the closed build kind distribution")
    void mappingCoversEveryCategory() {
        var counts = Arrays.stream(Category.values())
                .collect(Collectors.groupingBy(FailureFingerprint::kindOf, Collectors.counting()));
        assertAll(
                () -> assertEquals(15, Category.values().length, "category enum still declares 15 values"),
                () -> assertEquals(5L, counts.getOrDefault("compile", 0L), "compile holds five parser categories"),
                () -> assertEquals(1L, counts.getOrDefault("test", 0L), "test holds one parser category"),
                () -> assertEquals(7L, counts.getOrDefault("quality_gate", 0L),
                        "quality_gate holds seven categories"),
                () -> assertEquals(2L, counts.getOrDefault("unparsed", 0L), "unparsed holds two categories"),
                () -> assertEquals(0L, counts.getOrDefault("arch_gate", 0L),
                        "arch_gate maps zero parser categories"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allCategories")
    @DisplayName("FailureGathering + FailureEnvelopeCodec preserves exact fingerprint and kind per Category")
    void realPipelinePreservesFingerprintAndKind(Category category) {
        var severity = category.name().endsWith("WARNING") || category == Category.OPENREWRITE_INFO
                ? Severity.WARNING
                : Severity.ERROR;
        var diagnostic = new Diagnostic("src/Sample.java", 17, 3,
                "failure\tmessage  for " + category.name(), category, severity, null);
        var build = new ParsedBuild(List.of(diagnostic), BuildStatus.FAILURE, false, null, false);

        var gathered = FailureGathering.fromBuild(context(), build, null, excerpt -> false);
        var bytes = FailureEnvelopeCodec.write(gathered.envelopes().getFirst());
        var reloaded = FailureEnvelopeCodec.read(Path.of("failures.jsonl"), bytes);
        var fromReloadedFields = FailureFingerprint.of(reloaded.failureClass().wireName(), reloaded.kind(),
                reloaded.file(), reloaded.message());

        assertAll(
                () -> assertEquals(FailureFingerprint.kindOf(category), reloaded.kind(),
                        "codec round-trip keeps verdict kind"),
                () -> assertEquals(FailureFingerprint.of(diagnostic), reloaded.fingerprint(),
                        "reloaded envelope fingerprint matches Diagnostic"),
                () -> assertEquals(FailureFingerprint.of(diagnostic), fromReloadedFields,
                        "reloaded envelope fields compute same digest"));
    }

    @Test
    @DisplayName("cuts at 400 Unicode code points before normalizing whitespace Runs and surrogate boundaries")
    void cutThenNormaliseInCodePoints() {
        var supplementary = "\uD83D\uDE00"; // 1 code point, 2 UTF-16 chars
        var rawMessage = "x".repeat(399) + supplementary + "   trailing  after  400\n";
        var diagnostic = new Diagnostic("src/Uni.java", 4, null, rawMessage, Category.COMPILATION_ERROR,
                Severity.ERROR, null);
        var build = new ParsedBuild(List.of(diagnostic), BuildStatus.FAILURE, false, null, false);

        var gathered = FailureGathering.fromBuild(context(), build, null, excerpt -> false);
        var reloaded = FailureEnvelopeCodec.read(Path.of("failures.jsonl"),
                FailureEnvelopeCodec.write(gathered.envelopes().getFirst()));

        assertAll(
                () -> assertEquals(400, reloaded.message().codePointCount(0, reloaded.message().length()),
                        "cut leaves 400 code points without splitting pair"),
                () -> assertTrue(reloaded.message().endsWith(supplementary),
                        "surrogate pair at code point 400 stays intact"),
                () -> assertEquals(FailureFingerprint.of(diagnostic), reloaded.fingerprint(),
                        "cut-then-normalise agrees across diagnostic and envelope"));
    }

    @Test
    @DisplayName("keeps fingerprint parity when message has >=400 leading spaces and envelope falls back")
    void blankPrefixBeyondBoundKeepsFingerprintParity() {
        var diagnostic = new Diagnostic("src/Blank.java", 1, null, " ".repeat(400) + "x",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var build = new ParsedBuild(List.of(diagnostic), BuildStatus.FAILURE, false, null, false);

        var gathered = FailureGathering.fromBuild(context(), build, null, excerpt -> false);
        var reloaded = FailureEnvelopeCodec.read(Path.of("failures.jsonl"),
                FailureEnvelopeCodec.write(gathered.envelopes().getFirst()));

        assertAll(
                () -> assertEquals("see build log", reloaded.message(),
                        "blank bounded prefix falls back to nonblank envelope message"),
                () -> assertEquals(FailureFingerprint.of(diagnostic), reloaded.fingerprint(),
                        "400-space prefix keeps fingerprint parity"));
    }

}
