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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The record is closed data (PM-CLIENT-5, Harness Profiles § Profile Verification): {@code code} is a code of the stage
 * vocabulary, {@code figures} holds integers under the five keys, {@code results} hold the closed values of their stage,
 * and the stage list carries {@code settings}. The example codes are the specification's wire contract, so they are
 * literals here.
 */
@EnableGeneratorController
@DisplayName("Verification record closed data")
class VerificationRecordClosedTest {

    // static: only the sha256 shape is read; no assertion compares the digest value
    private static final String DIGEST = "sha256:" + "%064x".formatted(Generators.longs().next());
    // static: an arbitrary parsable instant carried in the record, never compared
    private static final String VERIFIED_AT = Instant.ofEpochSecond(
            Generators.longs(1_600_000_000L, 1_900_000_000L).next()).toString();
    // static: it is only carried into the record text, never compared; letters keep the JSON valid
    private static final String HARNESS_ID = Generators.letterStrings(3, 12).next();
    // static: it is only carried into the record text, never compared; letters keep the JSON valid
    private static final String EXECUTABLE = Generators.letterStrings(3, 12).next();
    private static final String MIN_MS = "50050";
    private static final String TRIALS = "10";

    private static final String RECORD = """
            {
              "format_version": 1,
              "harness_id": "%1$s",
              "profile_schema_version": 1,
              "profile_digest": "%2$s",
              "verified_at": "%3$s",
              "tool": { "version": "0.1.99", "commit": "1a2b3c4" },
              "harness": { "executable": "%4$s", "version": "1.5.0",
                           "executable_sha256": "%2$s", "models": [] },
              "platform": { "os": "linux", "arch": "x86_64", "confinement": "landlock" },
              "stages": {
                "identity":  { "status": "passed" },
                "events":    { "status": "passed", "results": { "text": "reported" } },
                "egress":    { "status": "passed", "results": { "enforcement": "unenforced" } },
                "settings":  { "status": "not_run" },
                "faults":    { "status": "passed", "trials": %5$s }
              },
              "values": [
                { "pointer": "/headless/classes/zero_tool", "status": "measured",
                  "code": "no_tool_call_observed" },
                { "pointer": "/worker/silence_grace_seconds", "status": "measured",
                  "code": "stall_detected",
                  "figures": { "min_ms": %6$s, "trials": %5$s } }
              ]
            }
            """.formatted(HARNESS_ID, DIGEST, VERIFIED_AT, EXECUTABLE, TRIALS, MIN_MS);

    @Test
    @DisplayName("a record with the stage settings is read")
    void theSettingsStageIsRead() {
        var parsed = VerificationRecord.read(RECORD.getBytes(UTF_8), "record");

        assertEquals("not_run", parsed.stages().get("settings").status(), "settings is read as not_run");
    }

    @Test
    @DisplayName("an unknown stage is refused")
    void unknownStageIsRefused() {
        var bytes = RECORD.replace("\"settings\":", "\"no-such-stage\":").getBytes(UTF_8);

        var refusal = assertThrows(ProfileRefusal.class, () -> VerificationRecord.read(bytes, "record"),
                "an unknown stage is refused");

        assertEquals("/stages/no-such-stage", refusal.pointer(), "the refusal names the stage");
    }

    @Test
    @DisplayName("an unknown code of a value is refused")
    void unknownCodeIsRefused() {
        var bytes = RECORD.replace("stall_detected", "made_up_code").getBytes(UTF_8);

        var refusal = assertThrows(ProfileRefusal.class, () -> VerificationRecord.read(bytes, "record"),
                "an unknown code is refused");

        assertEquals("/values/1/code", refusal.pointer(), "the refusal names the code");
    }

    @Test
    @DisplayName("an unknown figure key is refused")
    void unknownFigureKeyIsRefused() {
        var bytes = RECORD.replace("\"min_ms\"", "\"bogus_ms\"").getBytes(UTF_8);

        var refusal = assertThrows(ProfileRefusal.class, () -> VerificationRecord.read(bytes, "record"),
                "an unknown figure key is refused");

        assertEquals("/values/1/figures/bogus_ms", refusal.pointer(), "the refusal names the figure");
    }

    @Test
    @DisplayName("a figure that is not an integer is refused")
    void nonIntegerFigureIsRefused() {
        var bytes = RECORD.replace("\"min_ms\": " + MIN_MS, "\"min_ms\": 50.5").getBytes(UTF_8);

        var refusal = assertThrows(ProfileRefusal.class, () -> VerificationRecord.read(bytes, "record"),
                "a decimal figure is refused");

        assertEquals("/values/1/figures/min_ms", refusal.pointer(), "the refusal names the figure");
    }

    @Test
    @DisplayName("a result outside its closed set is refused")
    void aResultOutsideItsClosedSetIsRefused() {
        var bytes = RECORD.replace("\"text\": \"reported\"", "\"text\": \"maybe\"").getBytes(UTF_8);

        var refusal = assertThrows(ProfileRefusal.class, () -> VerificationRecord.read(bytes, "record"),
                "an unknown result value is refused");

        assertEquals("/stages/events/results/text", refusal.pointer(), "the refusal names the result");
    }

    @Test
    @DisplayName("a result of a stage that records none is refused")
    void aResultOfAStageWithoutResultsIsRefused() {
        var bytes = RECORD.replace("\"identity\":  { \"status\": \"passed\" }",
                "\"identity\":  { \"status\": \"passed\", \"results\": { \"text\": \"reported\" } }").getBytes(UTF_8);

        var refusal = assertThrows(ProfileRefusal.class, () -> VerificationRecord.read(bytes, "record"),
                "a foreign stage result is refused");

        assertEquals("/stages/identity/results/text", refusal.pointer(), "the refusal names the result");
    }

    @Test
    @DisplayName("the specification's example codes and figures are accepted")
    void exampleCodesAndFiguresAreAccepted() {
        assertDoesNotThrow(() -> VerificationRecord.read(RECORD.getBytes(UTF_8), "record"),
                "the example code and figures are accepted");
    }

    @Test
    @DisplayName("the unenforced egress recording is admitted")
    void unenforcedEgressIsAdmitted() {
        var parsed = VerificationRecord.read(RECORD.getBytes(UTF_8), "record");

        assertEquals("unenforced", parsed.stages().get("egress").results().get("enforcement"),
                "egress records its enforcement");
    }

    @Test
    @DisplayName("the closed statuses are still the three of the record")
    void closedStatusesAreStillThree() {
        assertAll(
                () -> assertEquals(3, VerificationRecord.Stage.STATUSES.size(), "three statuses are closed"),
                () -> assertEquals(13, VerificationRecord.STAGE_NAMES.size(), "thirteen stage names are closed"));
    }

    @Test
    @DisplayName("a code of another stage is accepted, because the record carries no stage per value")
    void aForeignStageCodeIsAccepted() {
        var bytes = RECORD.replace("no_tool_call_observed", "stall_detected").getBytes(UTF_8);

        assertDoesNotThrow(() -> VerificationRecord.read(bytes, "record"),
                "the record closes the code against the whole vocabulary");
    }
}
