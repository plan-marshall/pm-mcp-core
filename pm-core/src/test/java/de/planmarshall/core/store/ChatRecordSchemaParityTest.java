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

import de.cuioss.test.generator.junit.EnableGeneratorController;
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
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.RoleName;
import de.planmarshall.core.store.ChatRecord.ScopeType;
import de.planmarshall.core.store.ChatRecord.State;
import de.planmarshall.core.store.ChatRecord.SubjectKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The codec of the chat record keeps parity with the schema of Store Schemas § Chat Records: the members of the record,
 * its subject and scope in schema order, every member required, the closed enumerations, the identifier patterns and
 * the format version.
 */
@EnableGeneratorController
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
                        "the chat id pattern should match the schema"),
                () -> assertEquals(RoleName.PATTERN.pattern(),
                        SchemaResource.object(properties.get("role")).get("pattern"),
                        "the role pattern should match the schema"),
                () -> assertEquals(ChatRecord.Subject.ID_PATTERN.pattern(),
                        SchemaResource.object(SchemaResource.object(subject.get("properties")).get("id"))
                                .get("pattern"),
                        "the subject id pattern should match the schema"),
                () -> assertEquals(ChatRecord.Scope.ID_PATTERN.pattern(),
                        SchemaResource.object(SchemaResource.object(scope.get("properties")).get("id"))
                                .get("pattern"),
                        "the scope id pattern should match the schema"));
    }

    @Test
    @DisplayName("the record and its nested objects are closed")
    void objectsAreClosed() {
        assertAll(
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the record object should be closed"),
                () -> assertEquals(Boolean.FALSE, subject.get("additionalProperties"),
                        "the subject object should be closed"),
                () -> assertEquals(Boolean.FALSE, scope.get("additionalProperties"),
                        "the scope object should be closed"));
    }

    @Test
    @DisplayName("a written chat record validates against the schema")
    void writtenDocumentValidates() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var role = CoreGenerators.lowerCaseWords(2, 8).next();
        var chatRecord = ChatRecord.builder().chatId(CoreGenerators.chatIds().next())
                .subject(new ChatRecord.Subject(SubjectKind.PLAN, planId)).role(role)
                .scope(new ChatRecord.Scope(ScopeType.PLAN, planId)).state(State.OPEN).build();
        var written = new String(ChatRecordCodec.write(chatRecord), UTF_8);
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        List<String> violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document should have no schema violation");
    }

    @Test
    @DisplayName("the schema enforces the scope type and id relationship")
    void scopeTypeAndIdRelationshipIsEnforced() {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        var role = CoreGenerators.lowerCaseWords(2, 8).next();
        var chatRecord = ChatRecord.builder().chatId(CoreGenerators.chatIds().next())
                .subject(new ChatRecord.Subject(SubjectKind.PLAN, planId)).role(role)
                .scope(new ChatRecord.Scope(ScopeType.PLAN, planId)).state(State.OPEN).build();
        var valid = new String(ChatRecordCodec.write(chatRecord), UTF_8);
        var planScope = "\"scope\":{\"type\":\"plan\",\"id\":\"" + planId + "\"}";
        var planWithoutId = valid.replace(planScope, "\"scope\":{\"type\":\"plan\",\"id\":null}");
        var workspaceWithId = valid.replace(planScope, "\"scope\":{\"type\":\"workspace\",\"id\":\"" + planId + "\"}");
        var workspaceWithoutId = valid.replace(planScope, "\"scope\":{\"type\":\"workspace\",\"id\":null}");
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));

        assertAll(
                () -> assertEquals(List.of(), SchemaValidation.validate(validator, workspaceWithoutId),
                        "a workspace scope without an id should be accepted"),
                () -> assertFalse(SchemaValidation.validate(validator, planWithoutId).isEmpty(),
                        "a named scope without an id should be refused"),
                () -> assertFalse(SchemaValidation.validate(validator, workspaceWithId).isEmpty(),
                        "a workspace scope with an id should be refused"));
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
