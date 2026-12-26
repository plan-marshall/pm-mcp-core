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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.store.NarrativeLine.Key;
import de.planmarshall.core.store.NarrativeLine.Ref;

/**
 * The shape of a narrative line: the arguments of its key, closed values and identifiers only, so that no words fit
 * into one. The keys and argument names are the catalogue's contract.
 */
@EnableGeneratorController
@DisplayName("Narrative line")
class NarrativeLineTest {

    private final Instant at = Instant.ofEpochSecond(Generators.integers(1_700_000_000, 1_800_000_000).next());

    /** The arguments of a line of the key, each with a value it accepts. */
    private static Map<String, String> arguments(Key key) {
        var args = new TreeMap<String, String>();
        key.arguments().forEach(argument -> args.put(argument.name(),
                argument.values().isEmpty() ? "id-1" : argument.values().iterator().next()));
        return args;
    }

    @ParameterizedTest
    @EnumSource(Key.class)
    @DisplayName("takes the arguments of its key, and refuses another, a missing one and words in any of them")
    void takesTheArgumentsOfItsKey(Key key) {
        var args = arguments(key);
        var foreign = new TreeMap<>(args);
        foreign.put("text", "id-1");

        assertAll(key.wireName(),
                () -> assertEquals(args, NarrativeLine.of(key, at, args).args(), "the arguments should be kept"),
                () -> assertThrows(IllegalArgumentException.class, () -> NarrativeLine.of(key, at, foreign),
                        "an argument of no key should be refused"));
        for (var argument : key.arguments()) {
            var without = new TreeMap<>(args);
            without.remove(argument.name());
            var worded = new TreeMap<>(args);
            worded.put(argument.name(), "some words of a model");
            if (argument.required()) {
                assertThrows(IllegalArgumentException.class, () -> NarrativeLine.of(key, at, without),
                        "a missing argument should be refused");
            } else {
                assertDoesNotThrow(() -> NarrativeLine.of(key, at, without), "an optional one may be missing");
            }
            assertThrows(IllegalArgumentException.class, () -> NarrativeLine.of(key, at, worded),
                    "words should be refused as an argument");
        }
    }

    static Stream<Arguments> foreignValues() {
        return Stream.of(Key.values()).flatMap(key -> key.arguments().stream()
                .filter(argument -> !argument.values().isEmpty())
                .map(argument -> Arguments.of(key, argument.name())));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("foreignValues")
    @DisplayName("refuses a value outside the closed set of an argument")
    void refusesAForeignValue(Key key, String name) {
        var args = new TreeMap<>(arguments(key));
        args.put(name, "elsewhere");

        assertThrows(IllegalArgumentException.class, () -> NarrativeLine.of(key, at, args),
                "a value outside the set should be refused");
    }

    @ParameterizedTest
    @ValueSource(strings = {"TASK-001", "phase:plan", "a/b", "v1.2", "9", "user@host"})
    @DisplayName("carries an identifier")
    void acceptsIdentifiers(String value) {
        assertTrue(NarrativeLine.isValue(value), "an identifier should be a value");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "two words", "a\nb", "a\n", "-lead", "<b>", "a\u0000", "\u202Eabc"})
    @DisplayName("carries no words, no white space and no control character")
    void refusesText(String value) {
        assertAll(
                () -> assertFalse(NarrativeLine.isValue(value), "a text should be no value"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Ref(Ref.Kind.PLAN, value),
                        "a text should be no reference"));
    }

    @Test
    @DisplayName("carries a value up to its bound and none beyond")
    void boundsTheValue() {
        assertAll(
                () -> assertTrue(NarrativeLine.isValue("x".repeat(128)), "128 characters should be a value"),
                () -> assertFalse(NarrativeLine.isValue("x".repeat(129)), "129 characters should be none"));
    }

    @ParameterizedTest
    @EnumSource(Key.class)
    @DisplayName("finds its key by the message key")
    void keyByWireName(Key key) {
        assertAll(
                () -> assertTrue(key.wireName().startsWith("chat.line."), "the key should be of the catalogue"),
                () -> assertEquals(key, Key.fromWireName(key.wireName()).orElseThrow(),
                        "the message key should find the key"));
    }
}
