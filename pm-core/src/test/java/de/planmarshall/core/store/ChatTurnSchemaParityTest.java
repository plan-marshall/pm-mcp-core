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
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatTurn.Format;
import de.planmarshall.core.store.ChatTurn.Kind;
import de.planmarshall.core.store.ChatTurn.Reason;
import de.planmarshall.core.store.ChatTurn.Ref;
import de.planmarshall.core.store.ChatTurn.Status;

/**
 * The codec of a chat turn keeps parity with the schema of Store Schemas § Chat Records, Chat Turn: the members in
 * schema order, every one required, the closed enumerations, the identifier patterns, the format version and the
 * conditionals of a message and of a reply.
 */
@EnableGeneratorController
@DisplayName("Chat turn schema parity")
class ChatTurnSchemaParityTest {

    private static final String SCHEMA = "de/planmarshall/core/store/chat-turn.schema.json";

    private static Map<?, ?> schema;
    private static Map<?, ?> properties;
    private static Map<?, ?> refSchema;
    private static Map<?, ?> refProperties;

    @BeforeAll
    static void readSchema() {
        schema = SchemaResource.load(SCHEMA);
        properties = SchemaResource.object(schema.get("properties"));
        refSchema = SchemaResource.object(SchemaResource.object(properties.get("refs")).get("items"));
        refProperties = SchemaResource.object(refSchema.get("properties"));
    }

    @Test
    @DisplayName("the members of the turn are the schema members in order and every one is required")
    void membersEqualSchema() {
        var expected = names(properties.keySet());

        assertAll(
                () -> assertFalse(expected.isEmpty(), "the schema should declare its members"),
                () -> assertEquals(ChatTurnCodec.MEMBERS, expected,
                        "the codec members should be the schema members"),
                () -> assertEquals(ChatTurnCodec.MEMBERS, names(SchemaResource.array(schema.get("required"))),
                        "every codec member should be required"));
    }

    @Test
    @DisplayName("the reference members match the schema in order and are all required")
    void refMembersEqualSchema() {
        assertAll(
                () -> assertEquals(ChatTurnCodec.REF_MEMBERS, names(refProperties.keySet()),
                        "the ref members should match the schema"),
                () -> assertEquals(ChatTurnCodec.REF_MEMBERS,
                        names(SchemaResource.array(refSchema.get("required"))),
                        "every ref member should be required"),
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the turn object should be closed"),
                () -> assertEquals(Boolean.FALSE, refSchema.get("additionalProperties"),
                        "the ref object should be closed"));
    }

    @Test
    @DisplayName("the enumerations and patterns are those of the schema")
    void valuesEqualSchema() {
        var kinds = enumValues(properties.get("kind"));
        var statuses = enumValues(properties.get("status"));
        var formats = enumValues(properties.get("format"));
        var reasons = enumValues(properties.get("reason")).stream().filter(value -> !"null".equals(value))
                .collect(Collectors.toUnmodifiableSet());
        var refKinds = enumValues(refProperties.get("kind"));
        var schemaKeyPattern = Pattern.compile(
                (String) SchemaResource.object(SchemaResource.object(properties.get("steps")).get("items"))
                        .get("pattern"));

        assertAll(
                () -> assertEquals(wireNames(Kind.values(), Kind::wireName), kinds,
                        "the kinds should be the schema enum"),
                () -> assertEquals(wireNames(Status.values(), Status::wireName), statuses,
                        "the statuses should be the schema enum"),
                () -> assertEquals(wireNames(Format.values(), Format::wireName), formats,
                        "the formats should be the schema enum"),
                () -> assertEquals(wireNames(Reason.values(), Reason::wireName), reasons,
                        "the reasons should be the schema enum"),
                () -> assertEquals(wireNames(Ref.Kind.values(), Ref.Kind::wireName), refKinds,
                        "the ref kinds should be the schema enum"),
                () -> assertEquals(ChatTurn.FORMAT_VERSION,
                        ((Number) SchemaResource.object(properties.get("format_version")).get("const")).intValue(),
                        "the format version should be the schema const"),
                () -> assertEquals(TurnId.MAX_LENGTH,
                        ((Number) SchemaResource.object(properties.get("turn_id")).get("maxLength")).intValue(),
                        "the turn id maximum length should match the schema"),
                () -> assertEquals("^t-[0-9]{4,}(?![\\s\\S])",
                        SchemaResource.object(properties.get("turn_id")).get("pattern"),
                        "the turn id pattern should match the schema"),
                () -> assertEquals("^[a-z][a-z0-9_-]*(\\.[a-z0-9_:-]+)+(?![\\s\\S])", schemaKeyPattern.pattern(),
                        "the step pattern should be the contract grammar"),
                () -> assertTrue(Stream
                                .of("chat.step.tool_call", "a.b.c", "onboard.link.change:language")
                                .allMatch(key -> ChatTurn.MESSAGE_KEY.matcher(key).matches()
                                        && schemaKeyPattern.matcher(key).matches()),
                        "the step patterns should accept the same keys"),
                () -> assertTrue(Stream.of("not a key", "a", "A.b")
                                .noneMatch(key -> ChatTurn.MESSAGE_KEY.matcher(key).matches()
                                        || schemaKeyPattern.matcher(key).matches()),
                        "the step patterns should refuse the same keys"),
                () -> assertFalse(schemaKeyPattern.matcher("chat.step.tool_call\n").matches(),
                        "the schema step pattern should refuse a trailing newline"),
                () -> assertFalse(Pattern.compile("^t-[0-9]{4,}(?![\\s\\S])").matcher("t-0001\n").matches(),
                        "the schema turn pattern should refuse a trailing newline"));
    }

    @Test
    @DisplayName("a written message, reply and failed reply validate against the schema")
    void writtenDocumentsValidate() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var message = ChatTurn.builder().turnId(TurnId.of(1)).kind(Kind.MESSAGE).status(Status.RECORDED)
                .format(Format.PLAIN).untrusted(false).model(null).text("hello").reason(null)
                .steps(List.of()).refs(List.of()).clientTurnId("client-1").build();
        var reply = ChatTurn.builder().turnId(TurnId.of(2)).kind(Kind.REPLY).status(Status.ANSWERED)
                .format(Format.MARKDOWN).untrusted(false).model("model-a").text("the reply").reason(null)
                .steps(List.of("chat.step.tool_call"))
                .refs(List.of(new Ref(Ref.Kind.ACT, "pause", "plan-x", null))).clientTurnId(null).build();
        var failed = ChatTurn.builder().turnId(TurnId.of(3)).kind(Kind.REPLY).status(Status.FAILED)
                .format(Format.PLAIN).untrusted(true).model("model-a").text("so far").reason(Reason.TOO_LONG)
                .steps(List.of()).refs(List.of(new Ref(Ref.Kind.HOLD, null, null, "hold-1")))
                .clientTurnId(null).build();

        assertAll(
                () -> assertEquals(List.of(), violations(validator, message),
                        "the written message should validate"),
                () -> assertEquals(List.of(), violations(validator, reply), "the written reply should validate"),
                () -> assertEquals(List.of(), violations(validator, failed),
                        "the written failed reply should validate"));
    }

    @Test
    @DisplayName("the schema refuses a non-plain message, an untrusted markdown reply and misplaced members")
    void conditionalsAreEnforced() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var message = new String(ChatTurnCodec.write(ChatTurn.builder().turnId(TurnId.of(1)).kind(Kind.MESSAGE)
                .status(Status.RECORDED).format(Format.PLAIN).untrusted(false).model(null).text("hello")
                .reason(null).steps(List.of()).refs(List.of()).clientTurnId(null).build()), UTF_8);
        var reply = new String(ChatTurnCodec.write(ChatTurn.builder().turnId(TurnId.of(2)).kind(Kind.REPLY)
                .status(Status.ANSWERED).format(Format.MARKDOWN).untrusted(false).model("model-a").text("a reply")
                .reason(null).steps(List.of()).refs(List.of()).clientTurnId(null).build()), UTF_8);
        var failed = new String(ChatTurnCodec.write(ChatTurn.builder().turnId(TurnId.of(3)).kind(Kind.REPLY)
                .status(Status.FAILED).format(Format.MARKDOWN).untrusted(false).model("model-a").text("a reply")
                .reason(Reason.LOST).steps(List.of()).refs(List.of()).clientTurnId(null).build()), UTF_8);
        var messageMarkdown = message.replace("\"format\":\"plain\"", "\"format\":\"markdown\"");
        var untrustedMarkdown = reply.replace("\"untrusted\":false", "\"untrusted\":true");
        var replyWithClient = reply.replace("\"client_turn_id\":null", "\"client_turn_id\":\"client-1\"");
        var failedWithoutReason = failed.replace("\"reason\":\"lost\"", "\"reason\":null");
        var trustedPlain = reply.replace("\"format\":\"markdown\"", "\"format\":\"plain\"");

        assertAll(
                () -> assertFalse(SchemaValidation.validate(validator, messageMarkdown).isEmpty(),
                        "a markdown message should be refused by the schema"),
                () -> assertFalse(SchemaValidation.validate(validator, untrustedMarkdown).isEmpty(),
                        "an untrusted markdown reply should be refused"),
                () -> assertFalse(SchemaValidation.validate(validator, replyWithClient).isEmpty(),
                        "a reply with a client turn id should be refused"),
                () -> assertFalse(SchemaValidation.validate(validator, failedWithoutReason).isEmpty(),
                        "a failed reply without a reason should be refused"),
                () -> assertFalse(SchemaValidation.validate(validator, trustedPlain).isEmpty(),
                        "a trusted plain reply should be refused by the schema"));
    }

    private static List<String> violations(Schema validator, ChatTurn turn) {
        var written = new String(ChatTurnCodec.write(turn), UTF_8);
        return SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();
    }

    private static List<String> names(Collection<?> values) {
        return values.stream().map(String::valueOf).toList();
    }

    private static Set<String> enumValues(Object declaration) {
        return SchemaResource.array(SchemaResource.object(declaration).get("enum")).stream()
                .map(String::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    private static <E extends Enum<E>> Set<String> wireNames(E[] values, Function<E, String> name) {
        return Arrays.stream(values).map(name).collect(Collectors.toUnmodifiableSet());
    }
}
