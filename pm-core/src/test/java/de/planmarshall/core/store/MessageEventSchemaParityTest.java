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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.MessageEvent.Event;
import de.planmarshall.core.store.MessageEvent.Kind;
import de.planmarshall.core.store.MessageEvent.Scope;
import de.planmarshall.core.store.MessageEvent.Sender;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The message event's record and codec keep parity with the schema file {@code message-event.schema.json}: the codec's
 * members and required members are the file's in order, every enumeration is the file's closed set, the two patterns are
 * the file's character for character, every length bound is asserted in both directions, the payload is the free object
 * the file declares, and every document the codec writes validates.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Message event schema parity")
class MessageEventSchemaParityTest {

    /** The class-path location of the schema file is the contract. */
    private static final String SCHEMA = "de/planmarshall/core/store/message-event.schema.json";

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static Pattern pattern(String member) {
        return Pattern.compile(String.valueOf(SchemaParity.member(schema(), member).get("pattern")));
    }

    private static MessageEvent event() {
        return CoreGenerators.messageEvents().next();
    }

    private static MessageEvent.MessageEventBuilder copyOf(MessageEvent event) {
        return MessageEvent.builder()
                .formatVersion(event.formatVersion())
                .event(event.event())
                .messageId(event.messageId())
                .at(event.at())
                .sender(event.sender())
                .kind(event.kind())
                .summary(event.summary())
                .body(event.body())
                .payload(event.payload())
                .by(event.by())
                .outcome(event.outcome())
                .note(event.note());
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        var schema = schema();

        assertAll("the members",
                () -> assertEquals(MessageEventCodec.MEMBERS, SchemaParity.properties(schema),
                        "the codec members are the file's in order"),
                () -> assertEquals(MessageEventCodec.REQUIRED, SchemaParity.required(schema),
                        "the required members are the file's in order"),
                () -> assertEquals(MessageEventCodec.SENDER_MEMBERS,
                        SchemaParity.properties(SchemaParity.object(SchemaParity.member(schema, "sender"))),
                        "the sender members are the file's in order"));
    }

    @Test
    @DisplayName("the schema is closed and the sender object with it")
    void closed() {
        var schema = schema();

        assertAll("the closed schema",
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the event object is closed"),
                () -> assertEquals(Boolean.FALSE,
                        SchemaParity.object(SchemaParity.member(schema, "sender")).get("additionalProperties"),
                        "the sender object is closed"));
    }

    @Test
    @DisplayName("the codec's members are reported against a changed file, and the reverse")
    void memberNegativeControls() {
        var document = MessageEventCodec.MEMBERS;

        assertAll("the member comparison",
                () -> assertTrue(SchemaParity.withFileOnly(document, schema(), "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(document, schema(), "summary")
                        .contains("record-only:summary"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("every enumeration is the file's closed set")
    void enumerations() {
        var schema = schema();
        var sender = SchemaParity.object(SchemaParity.member(schema, "sender"));

        assertAll("the enumerations",
                () -> assertEquals(SchemaParity.wireNames(Event.values(), Event::wireName),
                        SchemaParity.enumOf(schema, "event"), "the events are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Kind.values(), Kind::wireName),
                        SchemaParity.enumOf(schema, "kind"), "the kinds are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Scope.values(), Scope::wireName),
                        SchemaParity.enumOf(sender, "scope"), "the sender scopes are the file's"));
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersion() {
        assertEquals(MessageEvent.FORMAT_VERSION,
                SchemaParity.bound(SchemaParity.member(schema(), "format_version"), "const"),
                "the record's format version is the file's");
    }

    @Test
    @DisplayName("the identifier patterns are the file's, character for character")
    void patterns() {
        var sender = SchemaParity.object(SchemaParity.member(schema(), "sender"));
        var message = event();

        assertAll("the patterns",
                () -> assertEquals(pattern("message_id").pattern(), MessageEvent.MESSAGE_ID.pattern(),
                        "the record's message_id pattern is the file's"),
                () -> assertEquals(Pattern.compile(String.valueOf(SchemaParity.member(sender, "id").get("pattern")))
                                .pattern(), MessageEvent.SCOPE_ID.pattern(),
                        "the record's sender-id pattern is the file's"),
                () -> assertTrue(MessageEvent.MESSAGE_ID.matcher(message.messageId()).matches(),
                        "the generated message_id matches the record's pattern"));
    }

    @Test
    @DisplayName("the length bounds are the file's")
    void bounds() {
        var message = event();
        var summary = SchemaParity.member(schema(), "summary");
        var body = SchemaParity.member(schema(), "body");
        var note = SchemaParity.member(schema(), "note");

        assertAll("the bounds",
                () -> assertDoesNotThrow(() -> copyOf(message)
                                .summary("x".repeat(SchemaParity.bound(summary, "maxLength"))).build(),
                        "a summary at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(message).summary("x".repeat(SchemaParity.bound(summary, "maxLength") + 1)).build(),
                        "a summary above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(message).summary("x".repeat(SchemaParity.bound(summary, "minLength") - 1)).build(),
                        "a summary below the file's floor is refused"),
                () -> assertDoesNotThrow(() -> copyOf(message)
                                .body("x".repeat(SchemaParity.bound(body, "maxLength"))).build(),
                        "a body at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(message).body("x".repeat(SchemaParity.bound(body, "maxLength") + 1)).build(),
                        "a body above the file's ceiling is refused"),
                () -> assertDoesNotThrow(() -> copyOf(message).event(Event.ANNOTATION).kind(null).summary(null)
                                .body(null).payload(null).sender(null).by("epic-one")
                                .note("x".repeat(SchemaParity.bound(note, "maxLength"))).build(),
                        "a note at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(message).event(Event.ANNOTATION).kind(null).summary(null).body(null).payload(null)
                                .sender(null).by("epic-one")
                                .note("x".repeat(SchemaParity.bound(note, "maxLength") + 1)).build(),
                        "a note above the file's ceiling is refused"));
    }

    @Test
    @DisplayName("every document the codec writes validates")
    void writtenDocumentsAreValid() {
        var message = event();
        var minimal = copyOf(message).sender(null).kind(null).summary(null).body(null).payload(null).build();
        var claimed = MessageEvent.builder().formatVersion(1).event(Event.CLAIMED).messageId("msg-0002").at(AT)
                .by("epic-one").build();
        var processed = MessageEvent.builder().formatVersion(1).event(Event.PROCESSED).messageId("msg-0003").at(AT)
                .by("epic-one").outcome("recorded").build();
        var consumed = MessageEvent.builder().formatVersion(1).event(Event.CONSUMED).messageId("msg-0004").at(AT)
                .by("plan-one").build();
        var annotation = MessageEvent.builder().formatVersion(1).event(Event.ANNOTATION).messageId("msg-0005").at(AT)
                .by("epic-one").note("a correction").build();
        var epicSender = copyOf(message).sender(new Sender(Scope.EPIC, "epic-one")).build();
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));

        assertAll("the written documents",
                () -> assertValid(validator, MessageEventCodec.write(message)),
                () -> assertValid(validator, MessageEventCodec.write(minimal)),
                () -> assertValid(validator, MessageEventCodec.write(claimed)),
                () -> assertValid(validator, MessageEventCodec.write(processed)),
                () -> assertValid(validator, MessageEventCodec.write(consumed)),
                () -> assertValid(validator, MessageEventCodec.write(annotation)),
                () -> assertValid(validator, MessageEventCodec.write(epicSender)));
    }

    @Test
    @DisplayName("the payload is the free object the file declares")
    void payloadIsAFreeObject() {
        var payload = SchemaParity.member(schema(), "payload");

        assertAll("the payload",
                () -> assertEquals("object", payload.get("type"), "the payload is an object"),
                () -> assertFalse(payload.containsKey("properties"), "the payload declares no fixed member"),
                () -> assertFalse(payload.containsKey("additionalProperties"),
                        "the payload stays an open object"));
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        List<String> violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }
}
