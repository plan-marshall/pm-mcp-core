/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.chat;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The context summary of a chat, {@code context: {knows: [{key, args}], as_of}} (State Catalogue, What a Chat Knows):
 * its message keys and its form as a primitive's fact.
 */
@EnableGeneratorController
@DisplayName("Chat context summary")
class ChatContextSummaryTest {

    @ParameterizedTest(name = "{0}")
    @MethodSource("entries")
    @DisplayName("every entry carries its message key and its argument of the specification")
    void entriesCarryTheirKeyAndArgument(String key, Map<String, String> args, ChatContextSummary.Knows entry) {
        assertAll(
                () -> assertEquals(key, entry.key(), "the entry should carry its message key"),
                () -> assertEquals(args, entry.args(), "the entry should carry its argument"));
    }

    @Test
    @DisplayName("the facts are the map {knows: [{key, args}], as_of} with an ISO-8601 instant")
    void factsAreThePlainMap() {
        var asOf = Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next());
        var count = Generators.integers(0, 500).next();
        var summary = new ChatContextSummary(
                List.of(ChatContextSummary.Knows.description(), ChatContextSummary.Knows.tasks(count)), asOf);

        var facts = summary.toFacts();

        assertEquals(Map.of("knows", List.of(
                        Map.of("key", "chat.knows.description", "args", Map.of()),
                        Map.of("key", "chat.knows.tasks", "args", Map.of("count", Integer.toString(count)))),
                "as_of", asOf.toString()), facts, "the facts should be the specified map");
    }

    @Test
    @DisplayName("an entry refuses a key outside chat.knows.*")
    void entryRefusesAnUnknownKey() {
        var key = "chat.knows." + CoreGenerators.lowerCaseWords(12, 16).next();
        Map<String, String> args = Map.of();

        assertThrows(IllegalArgumentException.class, () -> new ChatContextSummary.Knows(key, args),
                "an unknown message key should be refused");
    }

    static Stream<Arguments> entries() {
        var count = Generators.integers(0, 500).next();
        var text = CoreGenerators.lowerCaseWords(4, 12).next();
        var counted = Map.of("count", Integer.toString(count));
        // The keys and the argument names are the contract of the specification's context summary.
        return Stream.of(
                Arguments.of("chat.knows.description", Map.of(), ChatContextSummary.Knows.description()),
                Arguments.of("chat.knows.tasks", counted, ChatContextSummary.Knows.tasks(count)),
                Arguments.of("chat.knows.phase", Map.of("phase", text), ChatContextSummary.Knows.phase(text)),
                Arguments.of("chat.knows.version", Map.of("version", Integer.toString(count)),
                        ChatContextSummary.Knows.version(count)),
                Arguments.of("chat.knows.sources", counted, ChatContextSummary.Knows.sources(count)),
                Arguments.of("chat.knows.rows", counted, ChatContextSummary.Knows.rows(count)),
                Arguments.of("chat.knows.items", counted, ChatContextSummary.Knows.items(count)),
                Arguments.of("chat.knows.decision", Map.of("id", text), ChatContextSummary.Knows.decision(text)),
                Arguments.of("chat.knows.record", Map.of("outcome", text),
                        ChatContextSummary.Knows.archived(text)));
    }
}
