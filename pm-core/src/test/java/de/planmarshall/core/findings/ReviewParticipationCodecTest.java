/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.findings;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonToken;
import com.networknt.schema.Schema;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.findings.ReviewParticipationRecord.State;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The strict review participation codec and its schema pin (PM-IMPL-2, Store Schemas § Review Participation Record):
 * every document it writes validates against {@code review-participation.schema.json}, every strict refusal is a
 * document the schema refuses or a record rule it breaks, and the member list is the schema's properties in schema
 * order.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Review participation codec")
class ReviewParticipationCodecTest {

    // The class-path location of the schema file and its keywords are the contract.
    private static final String SCHEMA_PATH = "de/planmarshall/core/findings/review-participation.schema.json";

    private static Schema schema;

    @BeforeAll
    static void readSchema() {
        schema = SchemaValidation.compile(SchemaResource.text(SCHEMA_PATH));
    }

    private static List<String> violations(Schema compiled, String document) {
        return SchemaValidation.validate(compiled, document).stream()
                .map(violation -> violation + " in " + document).toList();
    }

    private static Map<?, ?> schemaProperties() {
        var schemaMap = SchemaResource.load(SCHEMA_PATH);
        return SchemaResource.object(schemaMap.get("properties"));
    }

    private static List<String> schemaRequired() {
        var schemaMap = SchemaResource.load(SCHEMA_PATH);
        return SchemaResource.array(schemaMap.get("required")).stream().map(String::valueOf).toList();
    }

    private static List<String> topLevelMembers(byte[] json) throws IOException {
        var members = new ArrayList<String>();
        try (var parser = new JsonFactory().createParser(json)) {
            var depth = 0;
            while (parser.nextToken() != null) {
                var token = parser.currentToken();
                if (token == JsonToken.FIELD_NAME && depth == 1) {
                    members.add(parser.currentName());
                } else if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY) {
                    depth++;
                } else if (token == JsonToken.END_OBJECT || token == JsonToken.END_ARRAY) {
                    depth--;
                }
            }
        }
        return members;
    }

    private static ReviewParticipationRecord sampleRecord() {
        return CoreGenerators.reviewParticipationRecords().next();
    }

    private static String document(ReviewParticipationRecord participation) {
        return new String(ReviewParticipationCodec.write(participation), UTF_8);
    }

    @Test
    @DisplayName("a record with every member round-trips through the codec")
    void roundTripOfEveryMember() {
        var sample = sampleRecord();

        var read = ReviewParticipationCodec.read(ReviewParticipationCodec.write(sample));

        assertEquals(sample, read, "the record round-trips with every member");
    }

    @Test
    @DisplayName("the codec member list is the schema's properties in schema order")
    void membersAreSchemaMembersInOrder() {
        var expected = schemaProperties().keySet().stream().map(String::valueOf).toList();

        assertAll(
                () -> assertEquals(ReviewParticipationCodec.MEMBERS, expected,
                        "the codec member list matches the schema properties in order"),
                () -> assertEquals(ReviewParticipationCodec.REQUIRED, schemaRequired(),
                        "the codec required list matches the schema required members"));
    }

    @Test
    @DisplayName("a written document is valid and writes every member in schema order")
    void writtenDocumentValidatesAndKeepsOrder() {
        var sample = sampleRecord();
        var written = document(sample);

        assertAll(
                () -> assertEquals(List.of(), violations(schema, written),
                        "the written document has no schema violation"),
                () -> assertEquals(ReviewParticipationCodec.MEMBERS, topLevelMembers(ReviewParticipationCodec.write(sample)),
                        "the written members are in schema order"));
    }

    @Test
    @DisplayName("a document carrying only the required members reads the optional ones as absent")
    void requiredOnlyDocumentReads() {
        var observed = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
        var sha = Generators.strings("0123456789abcdef", 40, 40).next();
        var bot = "b" + Generators.letterStrings(3, 8).next().toLowerCase(Locale.ROOT);
        var json = ("{\"format_version\":1,\"pr_number\":%d,\"round\":%d,\"bot_kind\":\"%s\",\"state\":\"%s\","
                + "\"roster_class\":\"required\",\"roster_provenance\":\"answered\","
                + "\"head_at_observation\":\"%s\",\"observed_at\":\"%s\"}")
                .formatted(Generators.integers(1, 999).next(), Generators.integers(1, 9).next(), bot,
                        State.PARTICIPATED.wireName(), sha, observed);

        var read = ReviewParticipationCodec.read(json.getBytes(UTF_8));

        assertAll("Required only document",
                () -> assertEquals(bot, read.botKind(), "the bot kind is read"),
                () -> assertEquals(State.PARTICIPATED, read.state(), "the participation state is read"),
                () -> assertNull(read.coveredCommitSha(), "the absent covered commit is null"),
                () -> assertNull(read.shaSource(), "the absent sha source is null"),
                () -> assertNull(read.reviewerLogin(), "the absent reviewer login is null"),
                () -> assertNull(read.evidence(), "the absent evidence is null"),
                () -> assertNull(read.refusal(), "the absent refusal is null"),
                () -> assertEquals(List.of(), violations(schema, json), "the minimal document validates"));
    }

    static List<Arguments> schemaRefusedDocuments() {
        var sample = sampleRecord();
        var json = document(sample);
        List<Arguments> variants = new ArrayList<>();
        variants.add(Arguments.of("unknown member", json.substring(0, json.length() - 1) + ",\"extra\":1}"));
        variants.add(Arguments.of("missing required observed_at",
                json.replace(",\"observed_at\":\"" + sample.observedAt() + "\"", "")));
        variants.add(Arguments.of("wrong type pr_number",
                json.replace("\"pr_number\":" + sample.prNumber(), "\"pr_number\":\"one\"")));
        variants.add(Arguments.of("undeclared state",
                json.replace("\"state\":\"" + sample.state().wireName() + "\"", "\"state\":\"dreaming\"")));
        variants.add(Arguments.of("malformed bot_kind",
                json.replace("\"bot_kind\":\"" + sample.botKind() + "\"", "\"bot_kind\":\"BAD_KIND\"")));
        variants.add(Arguments.of("malformed covered commit",
                json.replace("\"covered_commit_sha\":\"" + sample.coveredCommitSha() + "\"",
                        "\"covered_commit_sha\":\"short\"")));
        variants.add(Arguments.of("undeclared sha source",
                json.replace("\"sha_source\":\"" + sample.shaSource().wireName() + "\"", "\"sha_source\":\"guess\"")));
        return variants;
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("schemaRefusedDocuments")
    @DisplayName("a strict refusal is a document the schema refuses")
    void strictRefusalIsSchemaRefusal(String name, String json) {
        var refusals = assertThrows(IllegalArgumentException.class, () -> ReviewParticipationCodec.read(json.getBytes(UTF_8)),
                "the codec refuses " + name);

        assertAll(
                () -> assertFalse(refusals.getMessage().isBlank(), "the refusal names what is wrong"),
                () -> assertFalse(violations(schema, json).isEmpty(), "the schema refuses " + name));
    }

    @Test
    @DisplayName("a duplicate member, trailing content and malformed JSON are refused")
    void nonCanonicalContentIsRefused() {
        var sample = sampleRecord();
        var json = document(sample);
        var duplicate = json.replaceFirst("\\{", "{\"format_version\":1,");
        var malformedInstant = json.replace(sample.observedAt().toString(), "not-an-instant");
        var impossibleInstant = json.replace(sample.observedAt().toString(), "2026-13-45T99:99:99Z");

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReviewParticipationCodec.read(duplicate.getBytes(UTF_8)),
                        "a duplicate member should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReviewParticipationCodec.read((json + "{}").getBytes(UTF_8)),
                        "content after the object should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReviewParticipationCodec.read("{".getBytes(UTF_8)),
                        "malformed JSON should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReviewParticipationCodec.read(malformedInstant.getBytes(UTF_8)),
                        "a malformed instant should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReviewParticipationCodec.read(impossibleInstant.getBytes(UTF_8)),
                        "an impossible instant should be refused"));
    }

    @Test
    @DisplayName("the codec is stricter than the schema on empty nested objects")
    void emptyNestedObjectsAreRefused() {
        var sample = sampleRecord();
        var json = document(sample);
        var emptyEvidence = json.replaceFirst("\"evidence\":\\{[^}]*\\}", "\"evidence\":{}");
        var emptyRefusal = json.replaceFirst("\"refusal\":\\{[^}]*\\}", "\"refusal\":{}");

        assertAll("Nested strictness",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReviewParticipationCodec.read(emptyEvidence.getBytes(UTF_8)),
                        "an empty evidence object is refused by the codec"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> ReviewParticipationCodec.read(emptyRefusal.getBytes(UTF_8)),
                        "an empty refusal object is refused by the codec"),
                () -> assertTrue(violations(schema, emptyEvidence).isEmpty(),
                        "the schema accepts the empty evidence object"),
                () -> assertTrue(violations(schema, emptyRefusal).isEmpty(),
                        "the schema accepts the empty refusal object"));
    }

    @Test
    @DisplayName("the record refuses a sha source without a covered commit and the reverse")
    void shaSourceBindingIsRefused() {
        var base = sampleRecord();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().coveredCommitSha(null).build(),
                        "a sha source without a covered commit should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().shaSource(null).build(),
                        "a covered commit without a sha source should be refused"));
    }

    @Test
    @DisplayName("the record refuses values outside the schema grammar")
    void recordGrammarIsRefused() {
        var base = sampleRecord();

        assertAll("Record grammar",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().formatVersion(ReviewParticipationRecord.FORMAT_VERSION + 1).build(),
                        "another format version should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().prNumber(0).build(),
                        "a pull request number below one should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().round(0).build(),
                        "a round below one should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().botKind("Bad_Kind").build(),
                        "a malformed bot kind should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().headAtObservation("short").build(),
                        "a short observation head should be refused"));
    }

    @Test
    @DisplayName("two records with different members are not equal")
    void differentRecordsAreNotEqual() {
        var sample = sampleRecord();
        var changed = sample.toBuilder().round(sample.round() + 1).build();

        assertAll("Record equality",
                () -> assertEquals(sample, sample.toBuilder().build(), "an identical record should be equal"),
                () -> assertNotEquals(sample, changed, "a changed record should not be equal"),
                () -> assertEquals(sample.hashCode(), sample.toBuilder().build().hashCode(),
                        "an identical record should share its hash code"));
    }
}
