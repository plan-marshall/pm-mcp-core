/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The writer of the verification record (PM-CLIENT-5, Harness Profiles § Profile Verification): the record round-trips
 * through {@link VerificationRecord#read}, and the writer refuses what the record must not hold — a path, an environment
 * assignment, a control character, a long free text and an id outside its pattern.
 */
@EnableGeneratorController
// The refusals are the writer's constructor's, so a lambda that provokes one necessarily invokes more than one method.
@SuppressWarnings("java:S5778")
@DisplayName("Verification record writer")
class VerificationRecordWriterTest {

    // static: 'acme-' plus lowercase letters matches the id grammar for every draw, and it round-trips
    private static final String HARNESS_ID = "acme-" + CoreGenerators.lowerCaseWords(3, 8).next();
    // static: letters only, so it is never read as a path; the value round-trips to itself
    private static final String EXECUTABLE = Generators.letterStrings(3, 10).next();
    // static: a well-formed sha256 the writer only checks by shape, never by value
    private static final String DIGEST = "sha256:" + "%064x".formatted(Generators.longs().next());
    // static: three single digits make a valid version for every draw, and it round-trips to itself
    private static final String VERSION = "%d.%d.%d".formatted(Generators.integers(1, 9).next(),
            Generators.integers(1, 9).next(), Generators.integers(1, 9).next());
    // static: a positive count that round-trips to itself
    private static final int TOKENS = Generators.integers(1, 100_000).next();

    @Test
    @DisplayName("the written record round-trips through the reader")
    void theRecordRoundTrips() {
        var bytes = writer().write();

        var parsedRecord = VerificationRecord.read(bytes, "record");

        assertAll(
                () -> assertEquals(HARNESS_ID, parsedRecord.harnessId(), "the harness id round-trips"),
                () -> assertEquals(DIGEST, parsedRecord.profileDigest(), "the digest round-trips"),
                () -> assertEquals(VerificationRecord.FORMAT_VERSION, parsedRecord.formatVersion(),
                        "the format version stays 1"),
                () -> assertEquals("not_run", parsedRecord.stages().get("settings").status(), "the settings status round-trips"),
                () -> assertEquals(Long.valueOf(TOKENS),
                        parsedRecord.stages().get("usage").startContext().get(0).tokens(),
                        "the start context round-trips"));
    }

    @Test
    @DisplayName("a path is refused where the record expects a name")
    void aPathIsRefused() {
        var refusal = assertThrows(IllegalArgumentException.class,
                () -> writer().toBuilder().harness(harness("/opt/acme/bin/" + EXECUTABLE)).build().write(),
                "a path in a name is refused");

        assertEquals("'harness.executable' must carry no path", refusal.getMessage(), "the refusal names the member");
    }

    @Test
    @DisplayName("an environment assignment is refused")
    void anEnvironmentAssignmentIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> writer().toBuilder().tool(new VerificationRecord.Tool(VERSION, "API_TOKEN=abc123")).build()
                        .write(), "an environment value is refused");
    }

    @Test
    @DisplayName("a control character is refused")
    void aControlCharacterIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> writer().toBuilder()
                        .platform(new VerificationRecord.Platform("linux", "x86_64\nboot", "landlock")).build()
                        .write(), "a control character is refused");
    }

    @Test
    @DisplayName("a long free text is refused where the record keeps a token")
    void aModelOutputIsRefused() {
        var output = Generators.letterStrings(300, 400).next();

        assertThrows(IllegalArgumentException.class,
                () -> writer().toBuilder().tool(new VerificationRecord.Tool(output, "1a2b3c4")).build().write(),
                "a free text is refused");
    }

    @Test
    @DisplayName("an id outside its pattern is refused")
    void anIdOutsideItsPatternIsRefused() {
        assertThrows(IllegalArgumentException.class,
                () -> writer().toBuilder().harnessId("Acme_CLI").build().write(),
                "an id outside the pattern is refused");
    }

    private static VerificationRecordWriter writer() {
        var stages = Map.of(
                "identity", new VerificationRecord.Stage("passed", Map.of(), null),
                "settings", new VerificationRecord.Stage("not_run", Map.of(), null),
                "faults", new VerificationRecord.Stage("passed", Map.of(), 10),
                "usage", new VerificationRecord.Stage("passed", Map.of("input_tokens", "reported"), null,
                        List.of(new ProfileStages.StartContext("writer", "a-model", (long) TOKENS))));
        return VerificationRecordWriter.builder()
                .harnessId(HARNESS_ID)
                .profileDigest(DIGEST)
                .verifiedAt(Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next()))
                .tool(new VerificationRecord.Tool(VERSION, "1a2b3c4"))
                .harness(harness(EXECUTABLE))
                .platform(new VerificationRecord.Platform("linux", "x86_64", "landlock"))
                .stages(stages)
                .values(List.of(CandidateValue.builder().pointer("/worker/eligible")
                        .status(ValueStatus.MEASURED).code("stall_detected").figures(Map.of("trials", 10L)).build()))
                .build();
    }

    private static VerificationRecord.HarnessBuild harness(String executable) {
        return new VerificationRecord.HarnessBuild(executable, VERSION, DIGEST, List.of("a-model"));
    }

    @Test
    @DisplayName("the record is written as UTF-8 JSON of the reader's shape")
    void theRecordIsJson() {
        var bytes = writer().write();

        assertEquals('{', new String(bytes, UTF_8).charAt(0), "the document is a JSON object");
    }

    @Test
    @DisplayName("a provider-qualified model id is written, not refused as a path")
    void aQualifiedModelIdIsWritten() {
        var bytes = writer().toBuilder().harness(new VerificationRecord.HarnessBuild(EXECUTABLE, VERSION, DIGEST,
                List.of("a-model", "openai/gpt-5"))).build().write();

        var parsedRecord = VerificationRecord.read(bytes, "record");

        assertEquals(List.of("a-model", "openai/gpt-5"), parsedRecord.harness().models(), "the model id round-trips");
    }

    @Test
    @DisplayName("a start context on another stage than usage is refused")
    void aForeignStartContextIsRefused() {
        var stages = Map.of("faults", new VerificationRecord.Stage("passed", Map.of(), 10,
                List.of(new ProfileStages.StartContext("writer", "a-model", 1L))));

        assertThrows(IllegalArgumentException.class,
                () -> writer().toBuilder().stages(stages).build().write(),
                "a foreign start context is refused");
    }

    @Test
    @DisplayName("a start-context model absent from harness.models is refused")
    void anUnlistedStartContextModelIsRefused() {
        var stages = Map.of("usage", new VerificationRecord.Stage("passed", Map.of(), null,
                List.of(new ProfileStages.StartContext("writer", "another-model", 1L))));

        assertThrows(IllegalArgumentException.class,
                () -> writer().toBuilder().stages(stages).build().write(),
                "an unlisted start-context model is refused");
    }

    /**
     * The five kinds the specification keeps out of the record ("no path, no host name, no user name, no environment
     * value, and no model output"), each fed into a token member and decided by its shape: what a shape can tell is
     * refused, what it cannot tell is written.
     */
    static Stream<Arguments> theFiveKinds() {
        var word = Generators.letterStrings(3, 10);
        return Stream.of(
                Arguments.of("path", "/home/" + word.next() + "/" + word.next(), true),
                Arguments.of("environment assignment", word.next().toUpperCase(Locale.ROOT) + "=" + word.next(), true),
                Arguments.of("model output over the bound", Generators.letterStrings(300, 400).next(), true),
                Arguments.of("model output on two lines", word.next() + "\n" + word.next(), true),
                Arguments.of("host name", word.next() + "." + word.next() + ".example", false),
                Arguments.of("user name", word.next().toLowerCase(Locale.ROOT), false),
                Arguments.of("environment value without its name", word.next() + "-" + word.next(), false));
    }

    @ParameterizedTest(name = "{0}: refused by its shape = {2}")
    @MethodSource("theFiveKinds")
    @DisplayName("each of the five kinds is decided by what its shape can tell")
    void eachKindIsDecidedByItsShape(String kind, String value, boolean refused) {
        var builder = writer().toBuilder().tool(new VerificationRecord.Tool(VERSION, value));

        if (refused) {
            assertThrows(IllegalArgumentException.class, () -> builder.build().write(),
                    "a shape that tells the kind is refused");
        } else {
            var parsedRecord = VerificationRecord.read(builder.build().write(), "record");
            assertEquals(value, parsedRecord.tool().commit(), "a shape that cannot tell it is written");
        }
    }

    @Test
    @DisplayName("negative trials of the stage faults are refused")
    void negativeTrialsAreRefused() {
        var stages = Map.of("faults", new VerificationRecord.Stage("passed", Map.of(),
                -Generators.integers(1, 100).next()));

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> writer().toBuilder().stages(stages).build().write(), "negative trials are refused");

        assertEquals("The trials of the stage 'faults' are not negative", refusal.getMessage(),
                "the refusal names the negative trials");
    }

    @Test
    @DisplayName("a negative start-context token count is refused")
    void aNegativeTokenCountIsRefused() {
        var stages = Map.of("usage", new VerificationRecord.Stage("passed", Map.of(), null,
                List.of(new ProfileStages.StartContext("writer", "a-model", -1L))));

        assertThrows(IllegalArgumentException.class,
                () -> writer().toBuilder().stages(stages).build().write(),
                "a negative token count is refused");
    }
}
