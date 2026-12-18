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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The decision record and its codec keep parity with the schema file {@code decision-record.schema.json}: the members
 * of both forms are the schema's properties in schema order, the members and required members each form carries are
 * the schema's conditional requirements, and the members of the nested decider, subject, evidence, measurement and vote
 * are the schema's.
 */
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
                        "the decided form should be a subsequence of the schema in schema order"),
                () -> assertEquals(corrected, expected.stream().filter(corrected::contains).toList(),
                        "the corrected form should be a subsequence of the schema in schema order"));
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
                () -> assertTrue(schemaMember("format_version").get("const").equals(1),
                        "the schema format version stays 1"));
    }

    private static Map<?, ?> schemaMember(String name) {
        return SchemaParity.object(SchemaParity.object(schema().get("properties")).get(name));
    }
}
