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

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.store.ChatRecord.ScopeType;
import de.planmarshall.core.store.ChatRecord.State;
import de.planmarshall.core.store.ChatRecord.SubjectKind;

/**
 * The codec of the chat record keeps parity with the schema of Store Schemas § Chat Records: the members of the record,
 * its subject and scope in schema order, every member required, the closed enumerations, the identifier patterns and
 * the format version.
 */
@DisplayName("Chat record schema parity")
// Every datum in this class is the schema contract: member names, enums and patterns.
class ChatRecordSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/chat-record.schema.json";

    private static Map<?, ?> schema;
    private static Map<?, ?> properties;
    private static Map<?, ?> subject;
    private static Map<?, ?> scope;

    @BeforeAll
    static void readSchema() {
        schema = SchemaResource.load(SCHEMA);
        properties = SchemaResource.object(schema.get("properties"));
        subject = SchemaResource.object(properties.get("subject"));
        scope = SchemaResource.object(properties.get("scope"));
    }

    @Test
    @DisplayName("the members of the record are the schema members in schema order, every one required")
    void membersEqualSchema() {
        var expected = names(properties.keySet());

        assertAll(
                () -> assertFalse(expected.isEmpty(), "the schema should declare its members"),
                () -> assertEquals(ChatRecordCodec.MEMBERS, expected,
                        "the codec members should be the schema members"),
                () -> assertEquals(ChatRecordCodec.MEMBERS, names(SchemaResource.array(schema.get("required"))),
                        "every codec member should be required"));
    }

    @Test
    @DisplayName("the subject and scope members match the schema in order and are all required")
    void nestedMembersEqualSchema() {
        var subjectProperties = SchemaResource.object(subject.get("properties"));
        var scopeProperties = SchemaResource.object(scope.get("properties"));

        assertAll(
                () -> assertEquals(ChatRecordCodec.SUBJECT_MEMBERS, names(subjectProperties.keySet()),
                        "the subject members should match the schema"),
                () -> assertEquals(ChatRecordCodec.SUBJECT_MEMBERS,
                        names(SchemaResource.array(subject.get("required"))),
                        "every subject member should be required"),
                () -> assertEquals(ChatRecordCodec.SCOPE_MEMBERS, names(scopeProperties.keySet()),
                        "the scope members should match the schema"),
                () -> assertEquals(ChatRecordCodec.SCOPE_MEMBERS,
                        names(SchemaResource.array(scope.get("required"))),
                        "every scope member should be required"));
    }

    @Test
    @DisplayName("the enumerations and patterns are those of the schema")
    void valuesEqualSchema() {
        var subjectKinds = enumValues(SchemaResource.object(subject.get("properties")).get("kind"));
        var scopeTypes = enumValues(SchemaResource.object(scope.get("properties")).get("type"));
        var states = enumValues(properties.get("state"));

        assertAll(
                () -> assertEquals(wireNames(SubjectKind.values(), SubjectKind::wireName), subjectKinds,
                        "the subject kinds should be the schema enum"),
                () -> assertEquals(wireNames(ScopeType.values(), ScopeType::wireName), scopeTypes,
                        "the scope types should be the schema enum"),
                () -> assertEquals(wireNames(State.values(), State::wireName), states,
                        "the chat states should be the schema enum"),
                () -> assertEquals(ChatRecord.FORMAT_VERSION,
                        ((Number) SchemaResource.object(properties.get("format_version")).get("const")).intValue(),
                        "the format version should be the schema const"),
                () -> assertEquals(ChatId.PATTERN.pattern(),
                        SchemaResource.object(properties.get("chat_id")).get("pattern"),
                        "the chat id pattern should match the schema"));
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }

    private static Set<String> enumValues(Object declaration) {
        return SchemaResource.array(SchemaResource.object(declaration).get("enum")).stream()
                .map(String::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    private static <E extends Enum<E>> Set<String> wireNames(E[] values,
            Function<E, String> name) {
        return Arrays.stream(values).map(name).collect(Collectors.toUnmodifiableSet());
    }
}
