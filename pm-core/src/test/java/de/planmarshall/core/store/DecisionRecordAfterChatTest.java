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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;

/**
 * The decision line's {@code after_chat} (State Catalogue, Origin; PM-WF-24): {@code null} for an answer no chat led
 * to, and the chat and the turn of the proposal for one a chat led to. The member's former boolean form is refused by
 * the codec and by the schema file: the format version stays 1 and there is no shim. Every document here is the wire
 * format of the schema file.
 */
@DisplayName("Decision record after_chat")
class DecisionRecordAfterChatTest {

    private static final Path FILE = Path.of("decision-log.jsonl");
    private static final String SCHEMA = "de/planmarshall/core/store/decision-record.schema.json";
    private static final Pattern AFTER_CHAT = Pattern.compile("\"after_chat\":(true|false|null|\\{[^}]*})");
    private static final String CHAT = "{\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":\"t-0001\"}";
    private static final String OWN_WORDS = "{\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":null}";

    /** An operator's decided line, as the codec writes it, with the given value as its {@code after_chat}. */
    private static String withAfterChat(String value) {
        var line = new String(DecisionRecordCodec.write(DecisionRecordCodecTest.decided(DeciderKind.OPERATOR)), UTF_8);
        var changed = AFTER_CHAT.matcher(line).replaceFirst(Matcher.quoteReplacement("\"after_chat\":" + value));
        assertTrue(changed.contains("\"after_chat\":" + value), "the fixture line carries the given after_chat");
        return changed;
    }

    private static String withoutChat() {
        return withAfterChat("null");
    }

    private static String rewritten(String document) {
        return new String(DecisionRecordCodec.write(DecisionRecordCodec.read(FILE, document.getBytes(UTF_8))), UTF_8);
    }

    @Test
    @DisplayName("an answer a chat led to names the chat and the turn, and round-trips")
    void chatAndTurnRoundTrip() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var afterChat = withAfterChat(CHAT);
        var ownWords = withAfterChat(OWN_WORDS);

        assertAll("the object form",
                () -> assertEquals(afterChat, rewritten(afterChat), "the chat and the turn round-trip"),
                () -> assertEquals(ownWords, rewritten(ownWords), "an answer in own words has no turn"),
                () -> assertEquals(withoutChat(), rewritten(withoutChat()), "no chat stays a null"),
                () -> assertTrue(SchemaValidation.validate(validator, afterChat).isEmpty(),
                        "the schema admits the chat and the turn"),
                () -> assertTrue(SchemaValidation.validate(validator, ownWords).isEmpty(),
                        "the schema admits a null turn"),
                () -> assertTrue(SchemaValidation.validate(validator, withoutChat()).isEmpty(),
                        "the schema admits a null after_chat"));
    }

    static Stream<Named<String>> refusedForms() {
        return Stream.of(
                Named.of("the former boolean true", "true"),
                Named.of("the former boolean false", "false"),
                Named.of("a missing turn member", "{\"chat_id\":\"chat-0123456789abcdef\"}"),
                Named.of("a missing chat", "{\"turn_id\":\"t-0001\"}"),
                Named.of("a malformed chat id", "{\"chat_id\":\"chat-1\",\"turn_id\":\"t-0001\"}"),
                Named.of("a malformed turn id", "{\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":\"turn-1\"}"),
                Named.of("an undeclared member",
                        "{\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":\"t-0001\",\"kind\":\"chat\"}"));
    }

    @ParameterizedTest
    @MethodSource("refusedForms")
    @DisplayName("a form other than null or the chat and turn is refused by the codec and the schema")
    void otherFormsAreRefused(String value) {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var document = withAfterChat(value);
        var bytes = document.getBytes(UTF_8);

        var refusal = assertThrows(StoreRefusal.class, () -> DecisionRecordCodec.read(FILE, bytes),
                "the codec refuses the form");

        assertAll("the strict form",
                () -> assertTrue(refusal.getMessage().contains("after_chat") || refusal.getMessage().contains("kind"),
                        "the refusal names the member"),
                () -> assertFalse(SchemaValidation.validate(validator, document).isEmpty(),
                        "the schema refuses the form"));
    }
}
