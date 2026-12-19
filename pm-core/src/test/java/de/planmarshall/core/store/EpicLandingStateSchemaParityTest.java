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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.EpicLandingState.OpenPullRequest;
import de.planmarshall.core.store.EpicLandingState.Outcome;

/**
 * The epic landing-state record, its strict codec and its schema file are pinned to each other: the record's
 * members and required members are the file's in order, the enums and patterns are the file's, every document the
 * codec writes validates, and every refusal of the codec is a document the schema refuses — so a change to the
 * codec, the schema or this test alone fails here.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each refusal builds the document under test in the assertion, by design
@DisplayName("Epic landing state schema parity")
class EpicLandingStateSchemaParityTest {

    /** The class-path location of the record schema is the contract. */
    private static final String SCHEMA = "de/planmarshall/core/store/epic-landing-state.schema.json";

    private static final Path FILE = Path.of(EpicLandingStateStore.FILE_NAME);

    private static final String HEAD = "%040x".formatted(Generators.longs().next());

    private static final Instant AT = Instant.parse("2026-12-18T12:00:00Z");

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static Schema validator() {
        return SchemaValidation.compile(SchemaResource.text(SCHEMA));
    }

    private static EpicLandingState failedState() {
        return new EpicLandingState(EpicLandingState.FORMAT_VERSION, HEAD, Outcome.FAILED, "timed_out",
                new OpenPullRequest(42, HEAD, "pm-mcp/epics"), false, AT);
    }

    private static void assertBothRefuse(String document) {
        var validator = validator();
        assertAll("the joint refusal",
                () -> assertFalse(SchemaValidation.validate(validator, document).isEmpty(),
                        "the schema refuses the document the codec refuses"),
                () -> assertThrows(StoreRefusal.class, () -> EpicLandingStateCodec.read(FILE, document.getBytes(UTF_8)),
                        "the codec refuses the document"));
    }

    @Test
    @DisplayName("the record's members are the schema file's, in schema order")
    void members() {
        var schema = schema();

        assertAll("the record's members",
                () -> assertEquals(EpicLandingStateCodec.MEMBERS, SchemaParity.properties(schema),
                        "the record's members are the file's in order"),
                () -> assertEquals(EpicLandingStateCodec.REQUIRED, SchemaParity.required(schema),
                        "the record's required members are the file's"),
                () -> assertTrue(SchemaParity.withFileOnly(EpicLandingStateCodec.MEMBERS, schema, "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(EpicLandingStateCodec.MEMBERS, schema, "head")
                        .contains("record-only:head"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("the enum, the patterns and the bounds are the record's")
    void enumPatternsAndBounds() {
        var schema = schema();
        var outcome = SchemaParity.member(schema, "outcome");
        var open = SchemaParity.array(SchemaParity.member(schema, "open_pull_request").get("oneOf")).stream()
                .map(SchemaParity::object).filter(branch -> branch.containsKey("properties")).findFirst().orElseThrow();
        var openProperties = SchemaParity.object(open.get("properties"));

        assertAll("the schema shapes",
                () -> assertEquals(SchemaParity.wireNames(Outcome.values(), Outcome::wireName),
                        SchemaParity.values(outcome), "the outcome enum is the record's"),
                () -> assertEquals(EpicLandingState.HEAD_MAX_LENGTH,
                        SchemaParity.bound(SchemaParity.member(schema, "head"), "maxLength"),
                        "the head bound is the record's"),
                () -> assertEquals(EpicLandingState.CAUSE_MAX_LENGTH,
                        SchemaParity.bound(SchemaParity.member(schema, "cause"), "maxLength"),
                        "the cause bound is the record's"),
                () -> assertEquals(EpicLandingState.BRANCH_MAX_LENGTH,
                        SchemaParity.bound(SchemaParity.object(openProperties.get("branch")), "maxLength"),
                        "the branch bound is the record's"),
                () -> assertEquals(Integer.MAX_VALUE,
                        SchemaParity.bound(SchemaParity.object(openProperties.get("number")), "maximum"),
                        "the pull request number maximum is the int range"),
                () -> assertEquals(Pattern.compile(EpicLandingState.HEAD_PATTERN).pattern(),
                        String.valueOf(SchemaParity.member(schema, "head").get("pattern")),
                        "the head pattern is the record's"),
                () -> assertEquals(String.valueOf(SchemaParity.member(schema, "head").get("pattern")),
                        String.valueOf(SchemaParity.object(openProperties.get("head")).get("pattern")),
                        "the open pull-request head pattern is the head's"));
    }

    @Test
    @DisplayName("the pull request number accepts int max and refuses one past it in both schema and codec")
    void pullRequestNumberBounds() {
        var maximum = new String(EpicLandingStateCodec.write(new EpicLandingState(
                EpicLandingState.FORMAT_VERSION, HEAD, Outcome.FAILED, "timed_out",
                new OpenPullRequest(Integer.MAX_VALUE, HEAD, "pm-mcp/epics"), false, AT)), UTF_8);
        var validator = validator();

        assertAll("the pull request number bounds",
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, maximum),
                        "the schema accepts the max pull request number"),
                () -> assertEquals(Integer.MAX_VALUE, EpicLandingStateCodec.read(FILE, maximum.getBytes(UTF_8))
                        .openPullRequest().number(), "the codec reads the max pull request number"),
                () -> assertBothRefuse(maximum.replace("\"number\":" + Integer.MAX_VALUE,
                        "\"number\":2147483648")));
    }

    @Test
    @DisplayName("every document the codec writes validates")
    void writtenDocumentsValidate() {
        var validator = validator();
        var failed = new String(EpicLandingStateCodec.write(failedState()), UTF_8);
        var landed = new String(EpicLandingStateCodec.write(new EpicLandingState(
                EpicLandingState.FORMAT_VERSION, HEAD, Outcome.LANDED, null, null, false, AT)), UTF_8);

        assertAll("the written documents",
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, failed),
                        "the failed landing state validates"),
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, landed),
                        "the landed landing state validates"),
                () -> assertEquals(failedState(),
                        EpicLandingStateCodec.read(FILE, EpicLandingStateCodec.write(failedState())),
                        "the codec round-trips the state"));
    }

    @Test
    @DisplayName("an unknown or missing member, an invalid value and a wrong version are refused by both")
    void refusals() {
        var document = new String(EpicLandingStateCodec.write(failedState()), UTF_8);

        assertAll("the joint refusals",
                () -> assertBothRefuse(document.replaceFirst("\\{", "{\"surplus\":1,")),
                () -> assertBothRefuse(document.replace(",\"retried\":false", "")),
                () -> assertBothRefuse(document.replace("\"outcome\":\"failed\"", "\"outcome\":\"open\"")),
                () -> assertBothRefuse(document.replace(HEAD, "abc")),
                () -> assertBothRefuse(document.replace("\"number\":42", "\"number\":0")),
                () -> assertBothRefuse(document.replace("\"branch\":\"pm-mcp/epics\"", "\"branch\":\"\"")),
                () -> assertBothRefuse(document.replace("\"cause\":\"timed_out\"",
                        "\"cause\":\"" + "x".repeat(EpicLandingState.CAUSE_MAX_LENGTH + 1) + "\"")),
                () -> assertBothRefuse(document.replace("\"updated_at\":\"" + AT + "\"",
                        "\"updated_at\":\"2026-12-18T13:00:00+01:00\"")),
                () -> assertBothRefuse(document.replace("\"updated_at\":\"" + AT + "\"",
                        "\"updated_at\":\"2026-12-18T12:00:00.000Z\"")),
                () -> assertBothRefuse(document.replace("\"updated_at\":\"" + AT + "\"",
                        "\"updated_at\":\"2026-12-18T12:00:00.123000Z\"")),
                () -> assertBothRefuse(document.replace("\"updated_at\":\"" + AT + "\"",
                        "\"updated_at\":\"2026-12-18T24:00:00Z\"")),
                () -> assertBothRefuse(document.replace("\"updated_at\":\"" + AT + "\"",
                        "\"updated_at\":\"2026-12-18T12:60:00Z\"")),
                () -> assertBothRefuse(document.replace("\"updated_at\":\"" + AT + "\"",
                        "\"updated_at\":\"2026-13-01T00:00:00Z\"")),
                () -> assertBothRefuse(document.replace("\"updated_at\":\"" + AT + "\"",
                        "\"updated_at\":\"2026-12-32T00:00:00Z\"")),
                () -> assertBothRefuse(document.replace("\"updated_at\":\"" + AT + "\"",
                        "\"updated_at\":\"+2026-12-18T12:00:00Z\"")),
                () -> assertBothRefuse(document.replace("\"updated_at\":\"" + AT + "\"",
                        "\"updated_at\":\"+10000000000-12-18T12:00:00Z\"")),
                () -> assertBothRefuse(document.replace("\"format_version\":1", "\"format_version\":2")));
    }

    @Test
    @DisplayName("canonical fractional instants validate and round-trip, while offsets and redundant fractions refuse")
    void canonicalInstantFractions() {
        var instants = List.of(Instant.parse("2026-12-18T12:00:00.120Z"),
                Instant.parse("2026-12-18T12:00:00.123400Z"),
                Instant.parse("2026-12-18T12:00:00.123456780Z"),
                Instant.parse("2026-12-18T12:00:00.123456789Z"));
        var validator = validator();

        for (var instant : instants) {
            assertAll("the canonical instant " + instant,
                    () -> assertEquals(instant, EpicLandingStateCodec.read(FILE,
                                    EpicLandingStateCodec.write(stateAt(instant))).updatedAt(),
                            "the instant round-trips"),
                    () -> assertEquals(List.of(), SchemaValidation.validate(validator,
                                    new String(EpicLandingStateCodec.write(stateAt(instant)), UTF_8)),
                            "the instant validates"));
        }
    }

    private static EpicLandingState stateAt(Instant at) {
        return new EpicLandingState(EpicLandingState.FORMAT_VERSION, HEAD, Outcome.LANDED, null, null, false, at);
    }

    @Test
    @DisplayName("the record refuses what the schema refuses before it can be written")
    void recordRefusesInvalidValues() {
        assertAll("the record refusals",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicLandingState(EpicLandingState.FORMAT_VERSION, "abc", Outcome.LANDED, null,
                                null, false, AT), "a short head is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicLandingState(EpicLandingState.FORMAT_VERSION, HEAD, Outcome.LANDED,
                                "x".repeat(EpicLandingState.CAUSE_MAX_LENGTH + 1), null, false, AT),
                        "an over-long cause is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new OpenPullRequest(0, HEAD, "pm-mcp/epics"), "a pull request number below 1 is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new OpenPullRequest(1, HEAD, ""), "a blank branch is refused"));
    }
}
