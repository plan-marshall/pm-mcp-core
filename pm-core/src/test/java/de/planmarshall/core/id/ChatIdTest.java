/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.id;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.HashSet;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The grammars of {@code chat_id} ({@code ^chat-[0-9a-f]{16}$}) and {@code turn_id} ({@code ^t-[0-9]{4,}$}, at most
 * 32 characters) from the identifier registry, the minting of unique chat ids and the monotonic turn ids.
 * <p>
 * The literals are the contract boundaries of the two grammars.
 */
@DisplayName("Chat and turn identifiers")
class ChatIdTest {

    @ParameterizedTest
    @ValueSource(strings = {"chat-0000000000000000", "chat-0123456789abcdef", "chat-ffffffffffffffff"})
    @DisplayName("a chat id of the grammar is accepted")
    void acceptedChatId(String value) {
        assertAll(
                () -> assertEquals(value, new ChatId(value).value(), "the chat id keeps its value"),
                () -> assertEquals(Optional.of(new ChatId(value)), ChatId.parse(value),
                        "parse should accept a valid chat id"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"chat-", "chat-0123456789abcde", "chat-0123456789abcdef0", "Chat-0123456789abcdef",
            "chat-0123456789ABCDEF", "chat_0123456789abcdef", "chat-0123456789abcdeg", "0123456789abcdef"})
    @DisplayName("a string outside the chat id grammar is refused")
    void refusedChatId(String value) {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new ChatId(value),
                        "the constructor should refuse a malformed chat id"),
                () -> assertTrue(ChatId.parse(value).isEmpty(), "parse should refuse a malformed chat id"));
    }

    @Test
    @DisplayName("chat ids are minted unique and in the grammar")
    void chatIdsAreMintedUnique() {
        var ids = new HashSet<String>();
        for (var index = 0; index < 1000; index++) {
            var id = ChatId.random();
            assertTrue(ChatId.PATTERN.matcher(id.value()).matches(), "a minted chat id should match the grammar");
            assertTrue(ids.add(id.value()), "a minted chat id should be unique");
        }
        assertAll(
                () -> assertEquals(1000, ids.size(), "all minted chat ids should be distinct"),
                () -> assertEquals("chat-0123456789abcdef", new ChatId("chat-0123456789abcdef").toString(),
                        "toString should return the written value"));
    }

    @Test
    @DisplayName("turn ids are accepted in their grammar and at their length boundary")
    void turnIdGrammar() {
        assertAll(
                () -> assertEquals("t-0001", new TurnId("t-0001").value(), "a four digit turn id is accepted"),
                () -> assertEquals("t-123456", new TurnId("t-123456").value(), "a longer turn id is accepted"),
                () -> assertEquals(Optional.of(new TurnId("t-9999")), TurnId.parse("t-9999"),
                        "parse should accept a valid turn id"),
                () -> assertEquals("t-0001", TurnId.of(1).value(), "one turns into a four digit id"),
                () -> assertEquals("t-0002", TurnId.of(1).next().value(), "the next turn id is monotonic"),
                () -> assertEquals(32, new TurnId("t-" + "1".repeat(30)).value().length(), "a 32 character turn id is accepted"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"t-", "t-123", "t-000a", "T-0001", "0001", " t-0001", "t-0001 "})
    @DisplayName("a string outside the turn id grammar is refused")
    void refusedTurnId(String value) {
        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new TurnId(value),
                        "the constructor should refuse a malformed turn id"),
                () -> assertTrue(TurnId.parse(value).isEmpty(), "parse should refuse a malformed turn id"));
    }

    @Test
    @DisplayName("a turn id longer than 32 characters is refused")
    void turnIdLengthBoundary() {
        var tooLong = "t-" + "1".repeat(31);
        var longer = "t-" + "1".repeat(40);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> new TurnId(tooLong),
                        "a 33 character turn id should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new TurnId(longer),
                        "a longer turn id should be refused"),
                () -> assertTrue(TurnId.parse(tooLong).isEmpty(),
                        "parse should refuse a turn id over the limit"));
    }

    @Test
    @DisplayName("a long turn id carries a monotonic BigInteger number")
    void longTurnIdNumber() {
        var digits = "1".repeat(20);
        var turn = new TurnId("t-" + digits);

        assertAll(
                () -> assertEquals(new BigInteger(digits), turn.number(),
                        "a long turn id should carry its number"),
                () -> assertEquals("t-" + "1".repeat(19) + "2", turn.next().value(),
                        "the next long turn id should be monotonic"));
    }

    @Test
    @DisplayName("a null value is refused by both identifiers")
    void nullValues() {
        assertAll(
                () -> assertThrows(NullPointerException.class, () -> new ChatId(null),
                        "a null chat id should be refused"),
                () -> assertThrows(NullPointerException.class, () -> new TurnId(null),
                        "a null turn id should be refused"),
                () -> assertFalse(ChatId.parse(null).isPresent(), "parse should refuse a null chat id"),
                () -> assertFalse(TurnId.parse(null).isPresent(), "parse should refuse a null turn id"));
    }
}
