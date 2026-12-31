/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.question;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.runtime.question.AnswerBodyReader.AnswerBody;
import de.planmarshall.runtime.question.AnswerBodyReader.AnswerBodyRefusal;

/**
 * {@code AnswerBodyReader} keeps parity with {@code question-answer.schema.json}: the root and part members in schema
 * order, the required and closed members, and the part-count, own-words and note bounds the reader enforces. The schema
 * is the file beside the reader, read from the class path through {@link SchemaResource}.
 * <p>
 * Every datum of this class is a contract: the schema file and the member names are the specification.
 */
@DisplayName("Question answer schema parity")
class QuestionAnswerSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/runtime/question/question-answer.schema.json";

    private static Map<?, ?> schema;
    private static Map<?, ?> properties;
    private static Map<?, ?> partProperties;

    @BeforeAll
    static void readSchema() {
        schema = SchemaResource.load(SCHEMA);
        properties = SchemaResource.object(schema.get("properties"));
        partProperties = SchemaResource.object(
                SchemaResource.object(SchemaResource.object(schema.get("$defs")).get("part")).get("properties"));
    }

    @Test
    @DisplayName("the root members and required members are the schema's, in its order")
    void rootMembersEqualSchema() {
        assertAll("the answer body root equals the schema",
                () -> assertEquals(AnswerBodyReader.rootMembers(), names(properties.keySet()),
                        "the root properties are the reader's, in schema order"),
                () -> assertEquals(List.of("revision"), names(SchemaResource.array(schema.get("required"))),
                        "the revision is required"),
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the root object stays closed"),
                () -> assertEquals(3, SchemaResource.array(schema.get("oneOf")).size(),
                        "the schema offers the parts, none_fits and later branches"));
    }

    @Test
    @DisplayName("the part members and required members are the schema's, in its order")
    void partMembersEqualSchema() {
        var part = SchemaResource.object(SchemaResource.object(schema.get("$defs")).get("part"));
        assertAll("the answer part equals the schema",
                () -> assertEquals(AnswerBodyReader.partMembers(), names(partProperties.keySet()),
                        "the part properties are the reader's, in schema order"),
                () -> assertEquals(List.of("question_id"), names(SchemaResource.array(part.get("required"))),
                        "the question id is required"),
                () -> assertEquals(Boolean.FALSE, part.get("additionalProperties"),
                        "the part object stays closed"),
                () -> assertEquals(3, SchemaResource.array(part.get("anyOf")).size(),
                        "a part answers by options, value or own words"));
    }

    @Test
    @DisplayName("the schema bounds match the reader's parts, own words and note limits")
    void boundsMatchTheReader() {
        var parts = SchemaResource.object(properties.get("parts"));
        var ownWords = number(SchemaResource.object(partProperties.get("own_words")).get("maxLength"));
        var note = number(SchemaResource.object(partProperties.get("note")).get("maxLength"));
        var maxParts = number(parts.get("maxItems"));
        var acceptedParts = partsBody(maxParts);
        var refusedParts = partsBody(maxParts + 1);
        var acceptedOwnWords = ownWordsBody(ownWords);
        var refusedOwnWords = ownWordsBody(ownWords + 1);
        var acceptedNote = noteBody(note);
        var refusedNote = noteBody(note + 1);

        assertAll("the schema bounds equal the reader's bounds",
                () -> assertEquals(AnswerBodyReader.MAX_PARTS, maxParts, "the part limit is the reader's bound"),
                () -> assertInstanceOf(AnswerBody.Parts.class, read(acceptedParts),
                        "the reader accepts the schema's part limit"),
                () -> assertThrows(AnswerBodyRefusal.class, () -> read(refusedParts),
                        "the reader refuses one part over the schema limit"),
                () -> assertEquals(ownWords, assertInstanceOf(AnswerBody.Parts.class, read(acceptedOwnWords),
                                "the reader accepts own words at the schema's bound").parts().get("Q-001").ownWords()
                                .length(),
                        "the own words bound is the schema's"),
                () -> assertThrows(AnswerBodyRefusal.class, () -> read(refusedOwnWords),
                        "the reader refuses own words over the schema's bound"),
                () -> assertEquals(note, assertInstanceOf(AnswerBody.Parts.class, read(acceptedNote),
                                "the reader accepts a note at the schema's bound").parts().get("Q-001").note().length(),
                        "the note bound is the schema's"),
                () -> assertThrows(AnswerBodyRefusal.class, () -> read(refusedNote),
                        "the reader refuses a note over the schema's bound"));
    }

    private static AnswerBody read(String body) {
        return AnswerBodyReader.read(body.getBytes(StandardCharsets.UTF_8));
    }

    private static String partsBody(int count) {
        var parts = new StringBuilder();
        for (var index = 1; index <= count; index++) {
            if (index > 1) {
                parts.append(',');
            }
            parts.append(String.format(Locale.ROOT,
                    "{\"question_id\":\"Q-%03d\",\"branch_keys\":[\"light\"]}", index));
        }
        return "{\"revision\":1,\"parts\":[" + parts + "]}";
    }

    private static String ownWordsBody(int length) {
        return "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"own_words\":\"" + "w".repeat(length) + "\"}]}";
    }

    private static String noteBody(int length) {
        return "{\"revision\":1,\"parts\":[{\"question_id\":\"Q-001\",\"branch_keys\":[\"light\"],\"note\":\""
                + "n".repeat(length) + "\"}]}";
    }

    private static int number(Object value) {
        return ((Number) value).intValue();
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }
}
