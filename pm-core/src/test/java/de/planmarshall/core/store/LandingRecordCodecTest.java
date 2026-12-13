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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The strict landing-record codec of deliverable 1: {@code format_version}, {@code plan_id} and the envelope read and
 * written as one document, with the closed top level of the record.
 */
@DisplayName("Landing record codec")
@SuppressWarnings("java:S5778")
// each refusal builds the document under test in the assertion, by design
class LandingRecordCodecTest {

    private static final Path FILE = Path.of("landings.jsonl");

    private static LandingRecord landing() {
        return new LandingRecord(LandingRecord.FORMAT_VERSION, "plan-81",
                LandingEnvelopeCodecTest.read(LandingEnvelopeCodecTest.MERGED));
    }

    @Test
    @DisplayName("a record is written and read back unchanged")
    void roundTrip() {
        var landing = landing();
        var written = LandingRecordCodec.write(landing);
        var read = LandingRecordCodec.read(FILE, written);

        assertAll("the round trip",
                () -> assertEquals(landing, read, "the read record is the written one"),
                () -> assertEquals(landing.envelope(), read.envelope(), "the envelope survives the round trip"),
                () -> assertEquals(LandingRecord.MEMBERS, LandingRecordCodec.MEMBERS,
                        "the record and its codec declare the same members"));
    }

    @Test
    @DisplayName("an unknown member of the record is refused")
    void unknownMember() {
        var document = new String(LandingRecordCodec.write(landing()), UTF_8)
                .replaceFirst("\\{", "{\"surplus\":1,");
        var refusal = assertThrows(StoreRefusal.class,
                () -> LandingRecordCodec.read(FILE, document.getBytes(UTF_8)), "an unknown member is refused");

        assertTrue(refusal.getMessage().contains("surplus"), "the refusal names the unknown member");
    }

    @Test
    @DisplayName("a record without its envelope is refused")
    void missingEnvelope() {
        var document = "{\"format_version\":1,\"plan_id\":\"plan-81\"}";
        var refusal = assertThrows(StoreRefusal.class,
                () -> LandingRecordCodec.read(FILE, document.getBytes(UTF_8)), "a missing envelope is refused");

        assertTrue(refusal.getMessage().contains("envelope"), "the refusal names the envelope");
    }

    @Test
    @DisplayName("a plan id outside the grammar is refused")
    void invalidPlanId() {
        var document = new String(LandingRecordCodec.write(landing()), UTF_8)
                .replace("\"plan_id\":\"plan-81\"", "\"plan_id\":\"Plan 81\"");
        var refusal = assertThrows(StoreRefusal.class,
                () -> LandingRecordCodec.read(FILE, document.getBytes(UTF_8)), "another plan id is refused");

        assertTrue(refusal.getMessage().contains("plan_id"), "the refusal names plan_id");
    }

    @Test
    @DisplayName("another format version is refused before any member")
    void formatVersion() {
        var document = new String(LandingRecordCodec.write(landing()), UTF_8)
                .replace("\"format_version\":1", "\"format_version\":2");
        var refusal = assertThrows(StoreRefusal.class,
                () -> LandingRecordCodec.read(FILE, document.getBytes(UTF_8)), "another version is refused");

        assertEquals(StoreRefusal.Outcome.FORMAT_NEWER, refusal.outcome(),
                "another version is a version refusal");
    }

    @Test
    @DisplayName("the record refuses an envelope the strict codec refuses")
    void envelopeRefusalPropagates() {
        var document = new String(LandingRecordCodec.write(landing()), UTF_8)
                .replace("\"complete\":true", "\"complete\":false");
        var refusal = assertThrows(StoreRefusal.class,
                () -> LandingRecordCodec.read(FILE, document.getBytes(UTF_8)), "the codec refuses the envelope");

        assertTrue(refusal.getMessage().contains("missing_facts"), "the refusal says which rule broke");
    }
}
