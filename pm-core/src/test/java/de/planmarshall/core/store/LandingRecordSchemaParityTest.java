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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.findings.RemediationClass;

/**
 * The landing record, the strict envelope codec and the two schema files are pinned to each other: the record's members
 * and required members are the file's in order, the envelope's are its file's, every document the codecs write
 * validates, and every refusal of the codecs is a document the schema files refuse — so a change to the codec, the
 * schema or the parity test alone fails here.
 */
@DisplayName("Landing record schema parity")
@SuppressWarnings("java:S5778")
// each refusal builds the document under test in the assertion, by design
class LandingRecordSchemaParityTest {

    /** The class-path location of the record schema is the contract. */
    private static final String RECORD = "de/planmarshall/core/store/landing-record.schema.json";

    /** The class-path location of the envelope schema is the contract. */
    private static final String ENVELOPE = "de/planmarshall/core/store/landing-envelope.schema.json";

    /** The location the record's reference names. */
    private static final String ENVELOPE_ID = "https://cuioss.de/plan-marshall-mcp/schemas/landing-envelope.json";

    private static final Path FILE = Path.of("landings.jsonl");

    /** A row of the fix balance in which the fix introduced more than it cleared. */
    private static final String FIX_ROUND = "{\"remediation_class\":\"ci-failure\",\"round\":2,"
            + "\"commit_sha\":\"0123456789abcdef0123456789abcdef01234567\",\"findings_cleared\":1,"
            + "\"findings_introduced\":2,\"net_worse\":true,\"lines_added\":12,\"lines_removed\":3}";

    private static final String SIZE = "{\"lines_added\":9,\"lines_removed\":0}";

    private static Map<?, ?> recordSchema() {
        return SchemaParity.load(RECORD);
    }

    private static Map<?, ?> envelopeSchema() {
        return SchemaParity.load(ENVELOPE);
    }

    private static Schema validator() {
        return SchemaValidation.compileResolving(Map.of(ENVELOPE_ID, SchemaResource.text(ENVELOPE)),
                SchemaResource.text(RECORD));
    }

    private static String recordDocument(String envelope) {
        return "{\"format_version\":1,\"plan_id\":\"plan-81\",\"envelope\":" + envelope + "}";
    }

    private static LandingRecord landing() {
        return new LandingRecord(LandingRecord.FORMAT_VERSION, "plan-81",
                LandingEnvelopeCodecTest.read(LandingEnvelopeCodecTest.MERGED));
    }

    private static String withFixBalance(String rows, String size, String binaryFiles) {
        return LandingEnvelopeCodecTest.MERGED.replace("\"fix_balance\": []", "\"fix_balance\": [" + rows + "]")
                .replace("\"size_at_landing\": {\"lines_added\": 4, \"lines_removed\": 1}",
                        "\"size_at_landing\": " + size)
                .replace("\"binary_files\": []", "\"binary_files\": [" + binaryFiles + "]");
    }

    private static void assertBothAccept(String document) {
        assertAll("the joint acceptance",
                () -> assertEquals(List.of(), SchemaValidation.validate(validator(), document),
                        "the document validates against the schema"),
                () -> assertDoesNotThrow(() -> LandingRecordCodec.read(FILE, document.getBytes(UTF_8)),
                        "the codec accepts the document"));
    }

    private static void assertBothRefuse(String document) {
        var validator = validator();
        assertAll("the joint refusal",
                () -> assertFalse(SchemaValidation.validate(validator, document).isEmpty(),
                        "the schema refuses the document the codec refuses"),
                () -> assertThrows(StoreRefusal.class,
                        () -> LandingRecordCodec.read(FILE, document.getBytes(UTF_8)),
                        "the codec refuses the document"));
    }

    @Test
    @DisplayName("the record's members are the schema file's, in schema order")
    void recordMembers() {
        var schema = recordSchema();

        assertAll("the record's members",
                () -> assertEquals(LandingRecordCodec.MEMBERS, SchemaParity.properties(schema),
                        "the record's members are the file's in order"),
                () -> assertEquals(LandingRecordCodec.REQUIRED, SchemaParity.required(schema),
                        "the record's required members are the file's"),
                () -> assertTrue(SchemaParity.withFileOnly(LandingRecordCodec.MEMBERS, schema, "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(LandingRecordCodec.MEMBERS, schema, "plan_id")
                        .contains("record-only:plan_id"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("the envelope's members are its schema file's, in schema order")
    void envelopeMembers() {
        var schema = envelopeSchema();

        assertAll("the envelope's members",
                () -> assertEquals(LandingEnvelopeCodec.MEMBERS, SchemaParity.properties(schema),
                        "the envelope's members are the file's in order"),
                () -> assertEquals(LandingEnvelopeCodec.REQUIRED, SchemaParity.required(schema),
                        "the envelope's required members are the file's"),
                () -> assertEquals(LandingEnvelopeCodec.MEMBERS.size(), SchemaParity.properties(schema).size(),
                        "the file declares every member the codec has"));
    }

    @Test
    @DisplayName("every document the codecs write validates")
    void writtenDocumentsAreValid() {
        var validator = validator();
        var merged = new String(LandingRecordCodec.write(landing()), UTF_8);
        var notMerged = new String(LandingRecordCodec.write(new LandingRecord(LandingRecord.FORMAT_VERSION,
                "plan-81", LandingEnvelopeCodecTest.read(LandingEnvelopeCodecTest.NOT_MERGED))), UTF_8);

        assertAll("the written documents",
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, merged),
                        "the merged landing validates"),
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, notMerged),
                        "the landing that did not merge validates"),
                () -> assertEquals(List.of(), SchemaValidation.validate(
                                SchemaValidation.compile(SchemaResource.text(ENVELOPE)),
                                new String(LandingEnvelopeCodec.write(landing().envelope()), UTF_8)),
                        "the envelope alone validates against its own file"));
    }

    @Test
    @DisplayName("an envelope that lists the unplanned changes with their provenance passes the codec and validates")
    void unplannedChangesAreValid() {
        var gaps = "\"waivers_and_gaps\": {\"unplanned_changes\":["
                + "{\"path\":\"pkg/__init__.py\",\"provenance\":\"task\",\"task_id\":\"TASK-001\",\"deliverable_id\":\"D2\"},"
                + "{\"path\":\"doc/a.adoc\",\"provenance\":\"loop_back\",\"loop_back_iteration\":2}]}";
        var envelope = LandingEnvelopeCodecTest.read(
                LandingEnvelopeCodecTest.MERGED.replace("\"waivers_and_gaps\": {}", gaps));

        var written = new String(LandingEnvelopeCodec.write(envelope), UTF_8);

        assertAll("the listed changes",
                () -> assertTrue(written.contains("\"loop_back_iteration\":2"), "the codec keeps both changes"),
                () -> assertEquals(List.of(), SchemaValidation.validate(
                                SchemaValidation.compile(SchemaResource.text(ENVELOPE)), written),
                        "the envelope validates against its file"));
    }

    @Test
    @DisplayName("a fix balance with its rows, sizes and binary files passes the codec and validates")
    void fixBalanceIsValid() {
        var measured = withFixBalance(FIX_ROUND, SIZE, "\"docs/shot.png\"");
        var unknown = withFixBalance(FIX_ROUND.replace("\"findings_cleared\":1", "\"findings_cleared\":\"unknown\"")
                .replace("\"net_worse\":true", "\"net_worse\":\"unknown\"")
                .replace("\"lines_added\":12", "\"lines_added\":\"unknown\"")
                .replace("\"lines_removed\":3", "\"lines_removed\":\"unknown\""), "\"unknown\"", "");

        assertAll("the fix balance of a landing",
                () -> assertBothAccept(recordDocument(measured)),
                () -> assertBothAccept(recordDocument(unknown)));
    }

    // The members and values of a row are the contract of the envelope's schema file.
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            "remediation_class":"ci-failure" | "remediation_class":"deploy"
            "remediation_class":"ci-failure" | "class":"ci-failure"
            "round":2                        | "round":0
            "round":2                        | "round":"unknown"
            "commit_sha":"0123               | "commit_sha":"xyz3
            "findings_cleared":1             | "findings_cleared":-1
            "findings_cleared":1             | "findings_cleared":null
            "findings_introduced":2          | "findings_introduced":"none"
            "net_worse":true                 | "net_worse":"yes"
            "net_worse":true                 | "net_worse":1
            "lines_added":12                 | "lines_added":2147483648
            ,"lines_removed":3               | ``
            "lines_removed":3                | "lines_removed":3,"cause":"model"
            """)
    @DisplayName("a malformed row of the fix balance is refused by both")
    void malformedRowIsRefused(String valid, String malformed) {
        var row = FIX_ROUND.replace(valid, malformed);

        assertAll("the malformed row",
                () -> assertNotEquals(FIX_ROUND, row, "the row under test is changed"),
                () -> assertBothRefuse(recordDocument(withFixBalance(row, SIZE, ""))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "\"n/a\"", "null", "[]", "{\"lines_added\":1}",
            "{\"lines_added\":\"unknown\",\"lines_removed\":1}",
            "{\"lines_added\":1,\"lines_removed\":1,\"files\":1}"})
    @DisplayName("a size that is neither both line counts nor unknown is refused by both")
    void malformedSizeIsRefused(String size) {
        assertBothRefuse(recordDocument(withFixBalance(FIX_ROUND, size, "")));
    }

    @Test
    @DisplayName("a fix balance that is no array and an empty binary file are refused by both")
    void malformedListsAreRefused() {
        var noArray = LandingEnvelopeCodecTest.MERGED.replace("\"fix_balance\": []", "\"fix_balance\": \"open\"");

        assertAll("the malformed lists",
                () -> assertBothRefuse(recordDocument(noArray)),
                () -> assertBothRefuse(recordDocument(withFixBalance(FIX_ROUND, SIZE, "\"\""))));
    }

    @Test
    @DisplayName("the row and size members and the classes of the fix balance are the schema file's")
    void fixBalanceShapeIsTheFiles() {
        var definitions = SchemaParity.object(envelopeSchema().get("$defs"));
        var row = SchemaParity.object(definitions.get("fixRound"));
        var size = SchemaParity.object(((List<?>) SchemaParity.object(definitions.get("changeSize")).get("oneOf"))
                .getFirst());
        var classes = SchemaParity.object(SchemaParity.object(row.get("properties")).get("remediation_class"));

        assertAll("the shape of the fix balance",
                () -> assertEquals(LandingFixBalance.ROW_MEMBERS, SchemaParity.properties(row),
                        "the row's members are the file's in order"),
                () -> assertEquals(LandingFixBalance.ROW_MEMBERS, SchemaParity.required(row),
                        "the file requires every member of a row"),
                () -> assertEquals(LandingFixBalance.SIZE_MEMBERS, SchemaParity.required(size),
                        "the file requires both counts of a size"),
                () -> assertEquals(SchemaParity.wireNames(RemediationClass.values(), RemediationClass::wireName),
                        SchemaParity.values(classes), "the classes are the remediation classes"));
    }

    @Test
    @DisplayName("an empty narrative or measured_until is refused by both")
    void emptyTextsRefused() {
        var emptyNarrative = recordDocument(
                LandingEnvelopeCodecTest.MERGED.replace("\"narrative\": \"the landing of the plan\"",
                        "\"narrative\": \"\""));
        var emptyMeasuredUntil = recordDocument(
                LandingEnvelopeCodecTest.MERGED.replace(
                        "\"realized_footprint\": {\"value\": [\"pm-core/src/main\"], \"provenance\": \"derived\"}",
                        "\"realized_footprint\": {\"value\": [\"pm-core/src/main\"], \"provenance\": \"derived\"}, "
                                + "\"measured_until\": \"\""));

        assertAll("the empty texts",
                () -> assertBothRefuse(emptyNarrative),
                () -> assertBothRefuse(emptyMeasuredUntil));
    }

    @Test
    @DisplayName("the unknown top-level member of the record is refused by both")
    void unknownRecordMember() {
        var document = new String(LandingRecordCodec.write(landing()), UTF_8)
                .replaceFirst("\\{", "{\"surplus\":1,");

        assertBothRefuse(document);
    }

    @Test
    @DisplayName("an unknown envelope member, complete false and a guessed provenance are refused by both")
    void envelopeRefusals() {
        var unknown = recordDocument(LandingEnvelopeCodecTest.MERGED.replaceFirst("\\{", "{\"surplus\":1,"));
        var complete = recordDocument(
                LandingEnvelopeCodecTest.MERGED.replace("\"complete\": true", "\"complete\": false"));
        var provenance = recordDocument(LandingEnvelopeCodecTest.MERGED
                .replace("\"provenance\": \"derived\"", "\"provenance\": \"guessed\""));

        assertAll("the envelope refusals",
                () -> assertBothRefuse(unknown),
                () -> assertBothRefuse(complete),
                () -> assertBothRefuse(provenance));
    }

    @Test
    @DisplayName("a hand-recovered fact without a verifier is refused by both")
    void recoveredWithoutVerifier() {
        var document = recordDocument(LandingEnvelopeCodecTest.MERGED.replace(
                "{\"value\": \"0123456789abcdef\", \"provenance\": \"derived\"}",
                "{\"value\": \"0123456789abcdef\", \"provenance\": \"recovered_by_hand\"}"));

        assertBothRefuse(document);
    }

    @Test
    @DisplayName("a merge fact present as n/a when nothing merged is refused by both")
    void mergeFactOnAnUnmergedPlan() {
        var document = recordDocument(LandingEnvelopeCodecTest.NOT_MERGED.replace(
                "\"owed\": []",
                "\"merge_commit_sha\": {\"value\": \"n/a\", \"provenance\": \"derived\"}, \"owed\": []"));

        assertBothRefuse(document);
    }

    @Test
    @DisplayName("the plan_sources enum is the source manifest's kinds")
    void planSourcesAreTheManifestKinds() {
        var definitions = SchemaParity.object(envelopeSchema().get("$defs"));
        var identity = SchemaParity.object(SchemaParity.object(definitions.get("identity")).get("properties"));
        var items = SchemaParity.object(SchemaParity.object(identity.get("plan_sources")).get("items"));

        assertEquals(SchemaParity.wireNames(SourceManifest.Kind.values(), SourceManifest.Kind::wireName),
                SchemaParity.values(items), "the plan_sources enum is the manifest's kinds");
    }

    @Test
    @DisplayName("the envelope schema holds the closed top level and the fact definition")
    void closedShape() {
        var schema = envelopeSchema();
        var properties = SchemaParity.object(schema.get("properties"));

        assertAll("the closed shape",
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the envelope's top level is closed"),
                () -> assertTrue(properties.containsKey("identity"), "the envelope holds its identity"),
                () -> assertFalse(properties.containsKey("completeness"),
                        "completeness is carried by its two own members"),
                () -> assertTrue(SchemaParity.object(schema.get("$defs")).containsKey("fact"),
                        "the envelope's fact shape is one definition"));
    }
}
