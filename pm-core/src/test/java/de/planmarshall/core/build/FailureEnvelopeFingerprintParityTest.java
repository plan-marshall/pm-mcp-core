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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.store.FailureEnvelopeCodec;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * Verifies end-to-end parity between {@link FailureFingerprint#of(Diagnostic)} and the serialized
 * {@link de.planmarshall.core.store.FailureEnvelope} emitted through real {@link FailureGathering} and round-tripped via
 * {@link FailureEnvelopeCodec} across all 15 {@link Category} values, plus the cut-then-normalise rule measured in
 * Unicode code points.
 */
@EnableGeneratorController
@DisplayName("FailureEnvelope and FailureFingerprint end-to-end parity")
class FailureEnvelopeFingerprintParityTest {

    private static Stream<Category> allCategories() {
        return Stream.of(Category.values());
    }

    private static String randomHex16() {
        var alphabet = "0123456789abcdef";
        var builder = new StringBuilder(16);
        for (int i = 0; i < 16; i++) {
            builder.append(alphabet.charAt(Generators.integers(0, 15).next()));
        }
        return builder.toString();
    }

    private static FailureGathering.Context context() {
        return new FailureGathering.Context(
                "plan-" + CoreGenerators.lowerCaseWords(3, 10).next(),
                new JobId("b-" + randomHex16()),
                "state-" + CoreGenerators.lowerCaseWords(3, 10).next(),
                "gate-" + CoreGenerators.lowerCaseWords(3, 8).next(),
                CoreGenerators.lowerCaseWords(3, 8).next(),
                false,
                false,
                Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()));
    }

    private static final Path SPECIFICATION =
            Path.of("../doc/specification/job-runtime/03-parsers-and-gates.adoc");

    private static Map<String, String> categoryToKindFromSpecification() throws IOException {
        var lines = Files.readAllLines(SPECIFICATION);
        int start = lines.indexOf("|Build Kind |Count |Parser `Category` values");
        if (start < 0) {
            throw new IllegalStateException("category-to-kind table not found in the specification");
        }
        var table = new LinkedHashMap<String, String>();
        var backtick = Pattern.compile("`([^`]+)`");
        int index = start + 1;
        while (index < lines.size()) {
            while (index < lines.size() && lines.get(index).isBlank()) {
                index++;
            }
            if (index + 2 >= lines.size() || lines.get(index).startsWith("|===")) {
                break;
            }
            if (!lines.get(index).startsWith("|")) {
                break;
            }
            var kindLine = lines.get(index);
            var countLine = lines.get(index + 1);
            var categoriesLine = lines.get(index + 2);
            var kindMatcher = backtick.matcher(kindLine);
            if (!kindMatcher.find() || !countLine.startsWith("|")) {
                throw new IllegalStateException("malformed table row at line " + (index + 1));
            }
            String kind = kindMatcher.group(1);
            var categoryMatcher = Pattern.compile("`([A-Z][A-Z_]*)`").matcher(categoriesLine);
            int count = 0;
            while (categoryMatcher.find()) {
                table.put(categoryMatcher.group(1), kind);
                count++;
            }
            if (count != Integer.parseInt(countLine.substring(1).strip())) {
                throw new IllegalStateException("count mismatch for " + kind);
            }
            index += 3;
        }
        return table;
    }

    @Test
    @DisplayName("the category-to-kind table of the specification is read as a fixture and compared entry by entry")
    void specificationCategoryTableMatchesKindOf() throws Exception {
        var expected = categoryToKindFromSpecification();

        assertAll("specification table",
                () -> assertEquals(Category.values().length, expected.size(),
                        "the table names every category once"),
                () -> {
                    for (Category category : Category.values()) {
                        assertEquals(expected.get(category.name()), FailureFingerprint.kindOf(category),
                                "category " + category + " matches the specification table");
                    }
                });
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
        var fromReloadedFields = FailureFingerprint.of(reloaded.failureClass().wireName(), reloaded.kind(),
                reloaded.file(), reloaded.message());

        assertAll(
                () -> assertEquals("see build log", reloaded.message(),
                        "blank bounded prefix falls back to nonblank envelope message"),
                () -> assertEquals(FailureFingerprint.of(diagnostic), reloaded.fingerprint(),
                        "400-space prefix keeps fingerprint parity"),
                () -> assertEquals(FailureFingerprint.of(diagnostic), fromReloadedFields,
                        "reloaded envelope fields compute same digest"));
    }

    @Test
    @DisplayName("applies secret redaction identically across Diagnostic, gathered envelope, and reloaded fields")
    void redactsSecretsConsistentlyInBothFingerprintPaths() {
        var secretValue = "sec" + Generators.integers(10000, 99999).next();
        var diagnostic = new Diagnostic("src/Secret.java", 7, null, "failed with password=" + secretValue,
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var build = new ParsedBuild(List.of(diagnostic), BuildStatus.FAILURE, false, null, false);

        var gathered = FailureGathering.fromBuild(context(), build, null, excerpt -> false);
        var reloaded = FailureEnvelopeCodec.read(Path.of("failures.jsonl"),
                FailureEnvelopeCodec.write(gathered.envelopes().getFirst()));
        var fromReloadedFields = FailureFingerprint.of(reloaded.failureClass().wireName(), reloaded.kind(),
                reloaded.file(), reloaded.message());

        assertAll(
                () -> assertEquals("failed with password=" + SecretRedactor.REDACTED, reloaded.message(),
                        "stored message is redacted before persistence"),
                () -> assertEquals(FailureFingerprint.of(diagnostic), reloaded.fingerprint(),
                        "Diagnostic fingerprint matches envelope after redaction"),
                () -> assertEquals(FailureFingerprint.of(diagnostic), fromReloadedFields,
                        "reloaded redacted envelope fields reproduce fingerprint"));
    }

    // Contract: the lines Maven and Gradle print with a run time, recorded in maven-failure-epilogue.log and
    // gradle-test-failure-real.log, and the same line as a second run prints it.
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', textBlock = """
            probe.b.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE! | probe.b.BTest.fails -- Time elapsed: 3.4 s  <<< FAILURE!
            BUILD FAILED in 15s | BUILD FAILED in 2m 7s
            """)
    @DisplayName("an envelope of a line with a run time keeps the run time in its message and shares the fingerprint")
    void timedLineKeepsItsRunTimeInTheStoredMessage(String line, String secondRun) {
        var diagnostic = new Diagnostic(null, null, null, line, Category.TEST_FAILURE, Severity.ERROR, null);
        var later = new Diagnostic(null, null, null, secondRun, Category.TEST_FAILURE, Severity.ERROR, null);
        var build = new ParsedBuild(List.of(diagnostic), BuildStatus.FAILURE, false, null, false);

        var gathered = FailureGathering.fromBuild(context(), build, null, excerpt -> false);
        var reloaded = FailureEnvelopeCodec.read(Path.of("failures.jsonl"),
                FailureEnvelopeCodec.write(gathered.envelopes().getFirst()));

        assertAll("the envelope of a timed line",
                () -> assertEquals(line, reloaded.message(), "the stored message keeps its run time"),
                () -> assertEquals(FailureFingerprint.of(diagnostic), reloaded.fingerprint(),
                        "the envelope and its diagnostic share one value"),
                () -> assertEquals(reloaded.fingerprint(), FailureFingerprint.of(reloaded.failureClass().wireName(),
                                reloaded.kind(), reloaded.file(), reloaded.message()),
                        "the stored fields give the stored fingerprint"),
                () -> assertEquals(FailureFingerprint.of(later), reloaded.fingerprint(),
                        "a second run of the line has the same value"));
    }
}
