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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The one closed set of decider kinds and the subsets the records admit (Store Schemas § Decision Log, Decider Kind):
 * five kinds, and a record refuses a kind outside its own subset naming the value.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the builder chains inside the assertions are the values under test
@DisplayName("Decider kind")
class DeciderKindTest {

    @Test
    @DisplayName("server_rule is a kind of the one closed set")
    void serverRuleIsAKind() {
        var kind = DeciderKind.fromWireName("server_rule");

        assertAll(
                () -> assertEquals(Optional.of(DeciderKind.SERVER_RULE), kind, "server_rule should be a kind"),
                () -> assertEquals("server_rule", DeciderKind.SERVER_RULE.wireName(),
                        "the wire name should be server_rule"));
    }

    @Test
    @DisplayName("the subsets split the five kinds: the decision log refuses fact, an intent choice refuses server_rule")
    void subsetsRefuseTheKindOutsideThem() {
        var factRefusal = assertThrows(IllegalArgumentException.class,
                () -> DeciderKind.FACT.requireIn(DeciderKind.DECISION_LOG_SUBSET, "the decision log"),
                "the decision log should refuse fact");
        var serverRuleRefusal = assertThrows(IllegalArgumentException.class,
                () -> DeciderKind.SERVER_RULE.requireIn(DeciderKind.INTENT_SUBSET, "an intent choice"),
                "an intent choice should refuse server_rule");

        assertAll(
                () -> assertTrue(factRefusal.getMessage().contains("fact"),
                        "the refusal should name the refused kind"),
                () -> assertTrue(serverRuleRefusal.getMessage().contains("server_rule"),
                        "the refusal should name the refused kind"),
                () -> assertEquals(DeciderKind.DECISION_LOG_SUBSET, Set.of(DeciderKind.OPERATOR, DeciderKind.QUORUM, DeciderKind.ROLE,
                                DeciderKind.SERVER_RULE),
                        "the decision log admits every kind but fact"),
                () -> assertEquals(DeciderKind.INTENT_SUBSET, Set.of(DeciderKind.OPERATOR, DeciderKind.ROLE, DeciderKind.QUORUM,
                                DeciderKind.FACT),
                        "an intent choice admits operator, role, quorum and fact"));
    }

    @Test
    @DisplayName("the two subsets together hold every kind of the closed set")
    void subsetsCoverTheClosedSet() {
        var union = Arrays.stream(DeciderKind.values()).collect(Collectors.toUnmodifiableSet());

        assertEquals(union, Stream.concat(DeciderKind.DECISION_LOG_SUBSET.stream(),
                        DeciderKind.INTENT_SUBSET.stream()).collect(Collectors.toUnmodifiableSet()),
                "the subsets together should cover every kind");
    }

    @Test
    @DisplayName("the old stored names user, model and refutation are refused with the value named")
    void oldNamesAreRefusedNamingTheValue() {
        for (var old : new String[]{"user", "model", "refutation"}) {
            assertTrue(DeciderKind.fromWireName(old).isEmpty(), "the old name should be no kind: " + old);
        }
        var decision = IntentFixtures.operatorDecision("DC-1", "Q-001");
        var intentRecord = IntentFixtures.withDecisions(List.of(decision));
        var store = IntentStore.first(IntentFixtures.revision(1, intentRecord));
        var written = new String(IntentCodec.write(store), StandardCharsets.UTF_8);
        // wire contract: the decider field of a choice is spelled "operator" in the written document
        var old = "user";
        var document = written.replace("\"decider\":\"operator\"", "\"decider\":\"" + old + "\"");
        var refusal = assertThrows(StoreRefusal.class,
                () -> IntentCodec.read(Path.of("intent.json"), document.getBytes(StandardCharsets.UTF_8)),
                "an old stored decider name should be refused");

        assertAll(
                () -> assertTrue(document.contains("\"decider\":\"" + old + "\""),
                        "the fixture should carry the old name"),
                () -> assertTrue(refusal.getMessage().contains(old),
                        "the refusal should name the refused value"));
    }

    @Test
    @DisplayName("a stored intent choice naming server_rule is refused by the codec, the value named")
    void storedServerRuleChoiceIsRefusedByTheCodec() {
        var decision = new IntentRecord.Decision("DC-1", Generators.letterStrings(10, 40).next(), List.of("option"),
                DeciderKind.ROLE, null, null, null);
        var store = IntentStore.first(IntentFixtures.revision(1, IntentFixtures.withDecisions(List.of(decision))));
        var written = new String(IntentCodec.write(store), StandardCharsets.UTF_8);
        // wire contract: the decider field of a choice and the wire names of the kinds
        var document = written.replace("\"decider\":\"role\"", "\"decider\":\"server_rule\"");

        var refusal = assertThrows(StoreRefusal.class,
                () -> IntentCodec.read(Path.of("intent.json"), document.getBytes(StandardCharsets.UTF_8)),
                "a stored server_rule choice should be refused");

        assertAll(
                () -> assertTrue(document.contains("\"decider\":\"server_rule\""),
                        "the fixture should carry server_rule"),
                () -> assertTrue(refusal.getMessage().contains("server_rule"),
                        "the refusal should name the refused value"),
                () -> assertEquals(store,
                        IntentCodec.read(Path.of("intent.json"), written.getBytes(StandardCharsets.UTF_8)),
                        "matched control: the role choice is read"));
    }

    @Test
    @DisplayName("an intent choice refuses the server_rule decider naming it")
    void intentChoiceRefusesServerRule() {
        var text = Generators.letterStrings(10, 40).next();
        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new IntentRecord.Decision("DC-1", text, List.of("option"),
                        DeciderKind.SERVER_RULE, null, null, null),
                "an intent choice should refuse server_rule");

        assertTrue(refusal.getMessage().contains("server_rule"),
                "the refusal should name the refused kind");
    }
}
