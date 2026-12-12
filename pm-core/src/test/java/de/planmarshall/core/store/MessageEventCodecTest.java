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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.MessageEvent.Event;
import de.planmarshall.core.store.MessageEvent.Kind;
import de.planmarshall.core.store.MessageEvent.Scope;
import de.planmarshall.core.store.MessageEvent.Sender;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The message-event codec round-trips an event of every kind byte-stably, writes the members in the order of the schema
 * and omits an unset optional member, and refuses the documents that are not the one shape of an event, naming the
 * member.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Message event codec")
class MessageEventCodecTest {

    /** A file name a refusal names; the name is the contract of the refusal's message. */
    private static final Path FILE = Path.of("inbox.jsonl");

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    private static MessageEvent read(String document) {
        return MessageEventCodec.read(FILE, document.getBytes(UTF_8));
    }

    private static StoreRefusal refused(String document) {
        return assertThrows(StoreRefusal.class, () -> read(document), "the document should be refused");
    }

    private static MessageEvent event(Event event) {
        return MessageEvent.builder()
                .formatVersion(MessageEvent.FORMAT_VERSION)
                .event(event)
                .messageId("msg-0001")
                .at(AT)
                .by(event == Event.MESSAGE ? null : "epic-one")
                .build();
    }

    private static String minimal(Event event) {
        var by = event == Event.MESSAGE ? "" : ",\"by\":\"epic-one\"";
        return "{\"format_version\":1,\"event\":\"%s\",\"message_id\":\"msg-0001\","
                .formatted(event.wireName()) + "\"at\":\"2026-12-11T09:00:00Z\"" + by + "}";
    }

    @Test
    @DisplayName("an event of every kind round-trips with and without each optional member")
    void roundTripsEveryEventWithAndWithoutOptionals() {
        var full = CoreGenerators.messageEvents().next();
        var claimed = MessageEvent.builder().formatVersion(1).event(Event.CLAIMED).messageId("msg-0002").at(AT)
                .by("epic-one").build();
        var claimedWithoutBy = MessageEvent.builder().formatVersion(1).event(Event.CLAIMED).messageId("msg-0002")
                .at(AT).build();
        var processed = MessageEvent.builder().formatVersion(1).event(Event.PROCESSED).messageId("msg-0003").at(AT)
                .by("epic-one").outcome("landing recorded").build();
        var processedWithout = MessageEvent.builder().formatVersion(1).event(Event.PROCESSED).messageId("msg-0003")
                .at(AT).build();
        var consumed = MessageEvent.builder().formatVersion(1).event(Event.CONSUMED).messageId("msg-0004").at(AT)
                .by("plan-one").build();
        var consumedWithout = MessageEvent.builder().formatVersion(1).event(Event.CONSUMED).messageId("msg-0004")
                .at(AT).build();
        var annotation = MessageEvent.builder().formatVersion(1).event(Event.ANNOTATION).messageId("msg-0005").at(AT)
                .by("epic-one").note("a correction").build();
        var annotationWithout = MessageEvent.builder().formatVersion(1).event(Event.ANNOTATION).messageId("msg-0005")
                .at(AT).build();
        var messageWithoutOptionals = MessageEvent.builder().formatVersion(1).event(Event.MESSAGE)
                .messageId("msg-0006").at(AT).build();

        assertAll("the round trips",
                () -> assertAll("every event",
                        () -> assertRoundTrip(full),
                        () -> assertRoundTrip(messageWithoutOptionals),
                        () -> assertRoundTrip(claimed),
                        () -> assertRoundTrip(claimedWithoutBy),
                        () -> assertRoundTrip(processed),
                        () -> assertRoundTrip(processedWithout),
                        () -> assertRoundTrip(consumed),
                        () -> assertRoundTrip(consumedWithout),
                        () -> assertRoundTrip(annotation),
                        () -> assertRoundTrip(annotationWithout)),
                () -> assertEquals(full, read(new String(MessageEventCodec.write(full), UTF_8)),
                        "an event with every optional member is the record written"));
    }

    private static void assertRoundTrip(MessageEvent event) {
        var first = MessageEventCodec.write(event);
        var second = MessageEventCodec.write(MessageEventCodec.read(FILE, first));
        assertArrayEquals(first, second, "the second write is the first one byte for byte");
    }

    @Test
    @DisplayName("the writer omits every unset optional member")
    void writerOmitsUnsetOptionals() {
        var written = MessageEventCodec.write(event(Event.MESSAGE));

        assertEquals(List.of("format_version", "event", "message_id", "at"),
                SchemaParity.members(written), "the writer writes only the required members");
    }

    @Test
    @DisplayName("a message with every optional member writes the members in schema order")
    void writerOrdersTheMembers() {
        var written = MessageEventCodec.write(CoreGenerators.messageEvents().next());

        assertEquals(List.of("format_version", "event", "message_id", "at", "sender", "kind", "summary", "body",
                "payload"), SchemaParity.members(written), "the set members are the schema's in order");
    }

    @Test
    @DisplayName("a kind on a claimed event is refused with the member named")
    void kindOnClaimed() {
        var refusal = refused("{\"format_version\":1,\"event\":\"claimed\",\"message_id\":\"msg-0001\","
                + "\"at\":\"2026-12-11T09:00:00Z\",\"kind\":\"advisory\",\"by\":\"epic-one\"}");

        assertTrue(refusal.getMessage().contains("kind"), "the refusal names the member kind");
    }

    @Test
    @DisplayName("an outcome on an annotation and a note on a message are refused")
    void membersOfTheOtherEvents() {
        var outcome = refused("{\"format_version\":1,\"event\":\"annotation\",\"message_id\":\"msg-0001\","
                + "\"at\":\"2026-12-11T09:00:00Z\",\"outcome\":\"done\"}");
        var note = refused("{\"format_version\":1,\"event\":\"message\",\"message_id\":\"msg-0001\","
                + "\"at\":\"2026-12-11T09:00:00Z\",\"note\":\"a correction\"}");

        assertAll("the event coupling",
                () -> assertTrue(outcome.getMessage().contains("outcome"), "the refusal names outcome"),
                () -> assertTrue(note.getMessage().contains("note"), "the refusal names note"));
    }

    @Nested
    @DisplayName("Bounds")
    class Bounds {

        private static final String SUMMARY_201 = "x".repeat(201);
        private static final String BODY_16385 = "x".repeat(16385);
        private static final String NOTE_2001 = "x".repeat(2001);

        @Test
        @DisplayName("a summary above 200 characters is refused")
        void summaryCeiling() {
            var refusal = refused(message("\"summary\":\"" + SUMMARY_201 + "\""));

            assertTrue(refusal.getMessage().contains("summary"), "the refusal names the summary");
        }

        @Test
        @DisplayName("an empty summary is refused")
        void summaryFloor() {
            var refusal = refused(message("\"summary\":\"\""));

            assertTrue(refusal.getMessage().contains("summary"), "the refusal names the summary");
        }

        @Test
        @DisplayName("a body above 16384 characters is refused")
        void bodyCeiling() {
            var refusal = refused(message("\"body\":\"" + BODY_16385 + "\""));

            assertTrue(refusal.getMessage().contains("body"), "the refusal names the body");
        }

        @Test
        @DisplayName("a note above 2000 characters is refused")
        void noteCeiling() {
            var refusal = refused("{\"format_version\":1,\"event\":\"annotation\",\"message_id\":\"msg-0001\","
                    + "\"at\":\"2026-12-11T09:00:00Z\",\"note\":\"" + NOTE_2001 + "\"}");

            assertTrue(refusal.getMessage().contains("note"), "the refusal names the note");
        }

        @Test
        @DisplayName("a summary at the file's ceiling is accepted")
        void summaryAtCeiling() {
            var event = read(message("\"summary\":\"" + "x".repeat(200) + "\""));

            assertEquals(200, event.summary().length(), "the summary at the ceiling is read");
        }

        private static String message(String extra) {
            return "{\"format_version\":1,\"event\":\"message\",\"message_id\":\"msg-0001\","
                    + "\"at\":\"2026-12-11T09:00:00Z\"," + extra + "}";
        }
    }

    @Nested
    @DisplayName("Refusals")
    class Refusals {

        @Test
        @DisplayName("an unknown member is refused with the member named")
        void unknownMember() {
            var refusal = refused(minimal(Event.MESSAGE).replace("{", "{\"unknown\":1,"));

            assertTrue(refusal.getMessage().contains("unknown"), "the refusal names the member unknown");
        }

        @Test
        @DisplayName("a duplicate member is refused with the member named")
        void duplicateMember() {
            var refusal = refused("{\"format_version\":1,\"format_version\":1,\"event\":\"message\","
                    + "\"message_id\":\"msg-0001\",\"at\":\"2026-12-11T09:00:00Z\"}");

            assertTrue(refusal.getMessage().contains("format_version"), "the refusal names format_version");
        }

        @Test
        @DisplayName("a missing required member is refused with the member named")
        void missingMember() {
            var refusal = refused("{\"format_version\":1,\"event\":\"message\",\"at\":\"2026-12-11T09:00:00Z\"}");

            assertTrue(refusal.getMessage().contains("message_id"), "the refusal names message_id");
        }

        @Test
        @DisplayName("an undeclared event value is refused with the member named")
        void undeclaredEvent() {
            var refusal = refused("{\"format_version\":1,\"event\":\"deleted\",\"message_id\":\"msg-0001\","
                    + "\"at\":\"2026-12-11T09:00:00Z\"}");

            assertTrue(refusal.getMessage().contains("event"), "the refusal names the event");
        }

        @Test
        @DisplayName("an undeclared kind value is refused with the member named")
        void undeclaredKind() {
            var refusal = refused("{\"format_version\":1,\"event\":\"message\",\"message_id\":\"msg-0001\","
                    + "\"at\":\"2026-12-11T09:00:00Z\",\"kind\":\"overlap_found\"}");

            assertTrue(refusal.getMessage().contains("kind"), "the refusal names the kind");
        }

        @Test
        @DisplayName("a malformed message id is refused with the member named")
        void malformedMessageId() {
            var refusal = refused("{\"format_version\":1,\"event\":\"message\",\"message_id\":\"msg-1\","
                    + "\"at\":\"2026-12-11T09:00:00Z\"}");

            assertTrue(refusal.getMessage().contains("message_id"), "the refusal names the message id");
        }

        @Test
        @DisplayName("a malformed instant is refused with the member named")
        void malformedInstant() {
            var refusal = refused("{\"format_version\":1,\"event\":\"message\",\"message_id\":\"msg-0001\","
                    + "\"at\":\"2026-12-11 09:00\"}");

            assertTrue(refusal.getMessage().contains("at"), "the refusal names the instant");
        }

        @Test
        @DisplayName("a payload that is no object is refused with the member named")
        void payloadNotAnObject() {
            var refusal = refused("{\"format_version\":1,\"event\":\"message\",\"message_id\":\"msg-0001\","
                    + "\"at\":\"2026-12-11T09:00:00Z\",\"payload\":\"text\"}");

            assertTrue(refusal.getMessage().contains("payload"), "the refusal names the payload");
        }

        @Test
        @DisplayName("a sender without its id is refused with the member named")
        void senderWithoutId() {
            var refusal = refused("{\"format_version\":1,\"event\":\"message\",\"message_id\":\"msg-0001\","
                    + "\"at\":\"2026-12-11T09:00:00Z\",\"sender\":{\"scope\":\"plan\"}}");

            assertTrue(refusal.getMessage().contains("id"), "the refusal names the sender's id");
        }

        @Test
        @DisplayName("another format version is refused before the members are read")
        void otherVersion() {
            var refusal = refused(minimal(Event.MESSAGE).replace("\"format_version\":1", "\"format_version\":2"));

            assertTrue(refusal.getMessage().contains("format_version"), "the refusal names format_version");
        }
    }

    @Test
    @DisplayName("a sender id outside the identifier grammar is refused")
    void senderIdGrammar() {
        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new Sender(Scope.PLAN, "Plan One"), "the sender refuses another id grammar");

        assertTrue(refusal.getMessage().contains("scope id"), "the refusal names the scope id");
    }

    @Test
    @DisplayName("the event and kind enumerations answer their wire names and refuse others")
    void enumerations() {
        assertAll("the enumerations",
                () -> assertEquals(5, Event.values().length, "the five events the file declares"),
                () -> assertEquals(15, Kind.values().length, "the fifteen kinds the file declares"),
                () -> assertEquals(Event.MESSAGE, Event.of("message").orElseThrow(),
                        "an event resolves by its wire name"),
                () -> assertTrue(Event.of("deleted").isEmpty(), "an undeclared event is empty"),
                () -> assertTrue(Kind.of("overlap_found").isEmpty(), "an undeclared kind is empty"));
    }
}
