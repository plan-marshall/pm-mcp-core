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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The decision record and its codec keep parity with the schema file {@code decision-record.schema.json}: the members
 * of both forms are the schema's properties in schema order, the members and required members each form carries are
 * the schema's conditional requirements, and the members of the nested decider, subject, evidence, measurement and vote
 * are the schema's.
 */
@SuppressWarnings("java:S5778")
// the builder chains inside the assertions are the values under test
@DisplayName("Decision record schema parity")
class DecisionRecordSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/decision-record.schema.json";

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static byte[] decidedDocument() {
        return DecisionRecordCodec.write(DecisionRecordCodecTest.decided(DeciderKind.QUORUM));
    }

    private static byte[] correctedDocument() {
        return DecisionRecordCodec.write(DecisionRecordCodecTest.corrected());
    }

    private static List<String> schemaMembers() {
        return SchemaParity.properties(schema());
    }

    private static Set<String> expectedRequired(String event) {
        var expected = new TreeSet<>(SchemaParity.required(schema()));
        for (var clause : SchemaParity.array(schema().get("allOf"))) {
            var entry = SchemaParity.object(clause);
            var condition = SchemaParity.object(entry.get("if"));
            var properties = SchemaParity.object(condition.get("properties"));
            var eventProperty = SchemaParity.object(properties.get("event"));
            if (event.equals(eventProperty.get("const"))) {
                var then = SchemaParity.object(entry.get("then"));
                expected.addAll(SchemaParity.array(then.get("required")).stream().map(String::valueOf).toList());
            }
        }
        return expected;
    }

    @Test
    @DisplayName("the members of both forms together are the schema's members")
    void writtenMembersEqualSchema() {
        var decided = SchemaParity.members(decidedDocument());
        var corrected = SchemaParity.members(correctedDocument());
        var union = new LinkedHashSet<String>(decided);
        union.addAll(corrected);
        var expected = schemaMembers();

        assertAll(
                () -> assertFalse(expected.isEmpty(), "the schema should declare members"),
                () -> assertEquals(Set.copyOf(expected), union,
                        "the written members should equal the schema members"),
                () -> assertEquals(decided, expected.stream().filter(decided::contains).toList(),
                        "decided form should follow schema member order"),
                () -> assertEquals(corrected, expected.stream().filter(corrected::contains).toList(),
                        "corrected form should follow schema member order"));
    }

    @Test
    @DisplayName("the required members of each form are the schema's base and conditional required members")
    void requiredMembersEqualSchema() {
        var decidedRequired = SchemaParity.requiredByCodec(decidedDocument(), DecisionRecordCodec::read);
        var correctedRequired = SchemaParity.requiredByCodec(correctedDocument(), DecisionRecordCodec::read);

        assertAll(
                () -> assertEquals(expectedRequired("decided"), decidedRequired,
                        "the decided required members should equal the schema"),
                () -> assertEquals(expectedRequired("corrected"), correctedRequired,
                        "the corrected required members should equal the schema"));
    }

    @Test
    @DisplayName("the nested members of the decider, subject, evidence, measurement and vote are the schema's")
    void nestedMembersEqualSchema() {
        var schema = schema();
        var definitions = SchemaParity.object(schema.get("$defs"));
        var deciderSchema = SchemaParity.object(definitions.get("decider"));
        var voteSchema = SchemaParity.object(definitions.get("vote"));
        var subjectSchema = SchemaParity.object(SchemaParity.member(schema, "subject"));
        var evidenceSchema = SchemaParity.object(SchemaParity.member(schema, "evidence"));
        var measurementSchema = SchemaParity.object(SchemaParity.member(schema, "measurements"))
                .get("items");
        var document = SchemaParity.document(decidedDocument());
        var decider = SchemaParity.object(document.get("decider"));
        var subject = SchemaParity.object(document.get("subject"));
        var evidence = SchemaParity.object(document.get("evidence"));
        var measurement = SchemaParity.object(SchemaParity.array(document.get("measurements")).getFirst());
        var vote = SchemaParity.object(SchemaParity.array(decider.get("votes")).getFirst());

        assertAll(
                () -> assertEquals(SchemaParity.properties(deciderSchema), SchemaParity.members(decider),
                        "the decider members should equal the schema"),
                () -> assertEquals(DecisionRecordCodec.AFTER_CHAT_MEMBERS, SchemaParity.properties(
                                SchemaParity.object(SchemaParity.member(deciderSchema, "after_chat"))),
                        "the after_chat members should equal the schema"),
                () -> assertEquals(DecisionRecordCodec.AFTER_CHAT_MEMBERS, SchemaParity.required(
                                SchemaParity.object(SchemaParity.member(deciderSchema, "after_chat"))),
                        "both after_chat members should be required"),
                () -> assertEquals(SchemaParity.properties(voteSchema), SchemaParity.members(vote),
                        "the vote members should equal the schema"),
                () -> assertEquals(SchemaParity.properties(subjectSchema), SchemaParity.members(subject),
                        "the subject members should equal the schema"),
                () -> assertEquals(SchemaParity.properties(evidenceSchema), SchemaParity.members(evidence),
                        "the evidence members should equal the schema"),
                () -> assertEquals(SchemaParity.properties(SchemaParity.object(measurementSchema)),
                        SchemaParity.members(measurement), "the measurement members should equal the schema"));
    }

    @Test
    @DisplayName("the schema file keeps its format version 1 and a byte-stable id")
    void schemaFormatVersionStaysOne() {
        var schema = schema();

        assertAll(
                () -> assertEquals("DecisionRecord", schema.get("title"), "the schema title should stay"),
                () -> assertEquals("https://cuioss.de/plan-marshall-mcp/schemas/decision-record.json",
                        schema.get("$id"), "the schema id should stay"),
                () -> assertEquals(1, schemaMember("format_version").get("const"), "the schema format version stays 1"));
    }

    @Test
    @DisplayName("the schema's bounds on the decided members are the record's bounds")
    void decidedMemberBoundsEqualSchema() {
        var properties = SchemaParity.object(schema().get("properties"));
        var definitions = SchemaParity.object(schema().get("$defs"));
        var decisionIdPattern = pattern(SchemaParity.object(definitions.get("decision_id")));
        var confidence = SchemaParity.object(properties.get("confidence"));
        var minConfidence = ((Number) confidence.get("minimum")).intValue();
        var maxConfidence = ((Number) confidence.get("maximum")).intValue();
        var choiceMax = ((Number) SchemaParity.object(properties.get("choice")).get("maxLength")).intValue();
        var rationaleMax = ((Number) SchemaParity.object(properties.get("rationale")).get("maxLength")).intValue();
        var deciderProperties = SchemaParity.object(SchemaParity.object(definitions.get("decider"))
                .get("properties"));
        var voteMax = ((Number) SchemaParity.object(deciderProperties.get("votes")).get("maxItems")).intValue();
        var evidenceProperties = SchemaParity.object(SchemaParity.object(properties.get("evidence"))
                .get("properties"));
        var urisMax = ((Number) SchemaParity.object(evidenceProperties.get("uris")).get("maxItems")).intValue();
        var base = DecisionRecordCodecTest.decided(DeciderKind.QUORUM);
        var oneVote = base.decider().votes().getFirst();
        var maxVotes = Collections.nCopies(voteMax, oneVote);
        var tooManyVotes = Collections.nCopies(voteMax + 1, oneVote);

        assertAll(
                () -> assertTrue(decisionIdPattern.matcher("D-0001").matches(),
                        "the schema decision id pattern should admit D-0001"),
                () -> assertFalse(decisionIdPattern.matcher("D-1").matches(),
                        "the schema decision id pattern should refuse D-1"),
                () -> assertFalse(decisionIdPattern.matcher("D-12345678").matches(),
                        "the schema decision id pattern should refuse eight digits"),
                () -> assertEquals("D-0001", base.decisionId(),
                        "the fixture decision id should stay in the pattern"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().decisionId("D-1").build(),
                        "the record should refuse the short decision id"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().decisionId("D-12345678").build(),
                        "the record should refuse the long decision id"),
                () -> assertEquals(0, minConfidence, "the schema confidence minimum stays 0"),
                () -> assertEquals(100, maxConfidence, "the schema confidence maximum stays 100"),
                () -> assertEquals(minConfidence,
                        base.toBuilder().confidence(minConfidence).build().confidence(),
                        "the record should accept the schema minimum confidence"),
                () -> assertEquals(maxConfidence,
                        base.toBuilder().confidence(maxConfidence).build().confidence(),
                        "the record should accept the schema maximum confidence"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().confidence(minConfidence - 1).build(),
                        "the record should refuse below the schema confidence minimum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().confidence(maxConfidence + 1).build(),
                        "the record should refuse above the schema confidence maximum"),
                () -> assertEquals(choiceMax,
                        base.toBuilder().choice("x".repeat(choiceMax)).build().choice().length(),
                        "the record should accept the schema choice maximum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().choice("x".repeat(choiceMax + 1)).build(),
                        "the record should refuse the choice above maximum"),
                () -> assertEquals(rationaleMax,
                        base.toBuilder().rationale("x".repeat(rationaleMax)).build().rationale().length(),
                        "the record should accept the schema rationale maximum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().rationale("x".repeat(rationaleMax + 1)).build(),
                        "the record should refuse the rationale above maximum"),
                () -> assertEquals(voteMax,
                        base.toBuilder().decider(DecisionRecord.Decider.builder().kind(DeciderKind.QUORUM)
                                .votes(maxVotes).build()).build().decider().votes().size(),
                        "the record should accept the schema votes maximum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().decider(DecisionRecord.Decider.builder().kind(DeciderKind.QUORUM)
                                .votes(tooManyVotes).build()).build(),
                        "the record should refuse votes above the schema maximum"),
                () -> assertEquals(urisMax,
                        base.toBuilder().evidence(new DecisionRecord.Evidence(null,
                                IntStream.range(0, urisMax)
                                        .mapToObj(index -> "pm://plan/p/" + index).toList())).build()
                                .evidence().uris().size(),
                        "the record should accept the schema uris maximum"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> base.toBuilder().evidence(new DecisionRecord.Evidence(null,
                                IntStream.range(0, urisMax + 1)
                                        .mapToObj(index -> "pm://plan/p/" + index).toList())).build(),
                        "the record should refuse the uris above maximum"));
    }

    private static Pattern pattern(Map<?, ?> declaration) {
        return Pattern.compile(String.valueOf(declaration.get("pattern")));
    }

    private static Map<?, ?> schemaMember(String name) {
        return SchemaParity.object(SchemaParity.object(schema().get("properties")).get(name));
    }
}
