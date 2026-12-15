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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.store.EpicIntent.SourceClaim;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic intent codec round-trips a block byte-stably, writes the members in the order of the schema and refuses a
 * block that is not the one shape of the {@code epic-intent} schema file, naming the member.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds its value under test in the assertion, by design
@DisplayName("Epic intent codec")
class EpicIntentCodecTest {

    /** A file name that a refusal names; the name is the contract of the refusal's message. */
    private static final Path FILE = Path.of("epic-intent.json");

    /** A valid block with every member; the literals are the wire format of the schema file. */
    private static String document() {
        return "{\"destination\":\"Where the epic ends\","
                + "\"done_when\":[\"The first check passes\",\"The second check passes\",\"The third check passes\"],"
                + "\"non_goals\":[\"No chat integration\"],"
                + "\"not_yet_specified\":[],"
                + "\"source_claims\":[{\"claim\":\"The source claims land somewhere\","
                + "\"landed_in\":\"dropped\",\"reason\":\"Carried by a later epic\"}]}";
    }

    private static StoreRefusal refused(String document) {
        return assertThrows(StoreRefusal.class,
                () -> EpicIntentCodec.read(FILE, document.getBytes(UTF_8)), "the block should be refused");
    }

    @Test
    @DisplayName("an intent with every member round-trips byte-stably")
    void roundTripsByteStably() {
        var intent = CoreGenerators.epicIntents().next();

        var first = EpicIntentCodec.write(intent);
        var second = EpicIntentCodec.write(EpicIntentCodec.read(FILE, first));

        assertAll("the round trip",
                () -> assertArrayEquals(first, second, "the second write is the first one byte for byte"),
                () -> assertEquals(intent, EpicIntentCodec.read(FILE, first), "the intent is the record written"),
                () -> assertEquals(intent.sourceClaims(), EpicIntentCodec.read(FILE, first).sourceClaims(),
                        "the source claims survive the round trip"));
    }

    @Test
    @DisplayName("the fixture block is the one shape the codec reads and writes")
    void fixtureIsTheOneShape() {
        var read = EpicIntentCodec.read(FILE, document().getBytes(UTF_8));

        assertAll("the fixture block",
                () -> assertEquals(document(), new String(EpicIntentCodec.write(read), UTF_8),
                        "the codec writes the fixture back byte for byte"),
                () -> assertEquals(List.of(new SourceClaim("The source claims land somewhere", "dropped",
                                "Carried by a later epic")), read.sourceClaims(),
                        "the fixture's source claim is read"));
    }

    @Test
    @DisplayName("every member is required")
    void everyMemberIsRequired() {
        assertAll("the required members",
                () -> assertTrue(refused(document().replace("\"destination\":\"Where the epic ends\",", ""))
                        .getMessage().contains("destination"), "the refusal names destination"),
                () -> assertTrue(refused(document().replace("\"done_when\":[\"The first check passes\","
                        + "\"The second check passes\",\"The third check passes\"],", ""))
                        .getMessage().contains("done_when"), "the refusal names done_when"),
                () -> assertTrue(refused(document().replace("\"non_goals\":[\"No chat integration\"],", ""))
                        .getMessage().contains("non_goals"), "the refusal names non_goals"),
                () -> assertTrue(refused(document().replace(",\"not_yet_specified\":[]", ""))
                        .getMessage().contains("not_yet_specified"), "the refusal names not_yet_specified"),
                () -> assertTrue(refused(document().replace(",\"source_claims\":[{\"claim\":"
                        + "\"The source claims land somewhere\",\"landed_in\":\"dropped\","
                        + "\"reason\":\"Carried by a later epic\"}]", ""))
                        .getMessage().contains("source_claims"), "the refusal names source_claims"));
    }

    @Test
    @DisplayName("an unknown member is refused with the member named")
    void unknownMember() {
        // The member is inserted into the outer object only, so the refusal is the block's own.
        var refusal = refused("{\"unknown\":1," + document().substring(1));

        assertTrue(refusal.getMessage().contains("unknown"), "the refusal names the member unknown");
    }

    @Test
    @DisplayName("a source claim's bounds are the schema file's")
    void sourceClaimBounds() {
        var tooMany = "[" + String.join(",", Collections.nCopies(61,
                "{\"claim\":\"The claim text\",\"landed_in\":\"dropped\",\"reason\":\"Reason\"}")) + "]";

        assertAll("the source-claim bounds",
                () -> assertTrue(refused(document().replace("The source claims land somewhere", "abcd"))
                        .getMessage().contains("source_claims"), "a claim below 5 characters is refused"),
                () -> assertTrue(refused(document().replace("Carried by a later epic",
                                "x".repeat(501))).getMessage().contains("source_claims"),
                        "a reason above 500 characters is refused"),
                () -> assertTrue(refused(document().replace(
                        "[{\"claim\":\"The source claims land somewhere\",\"landed_in\":\"dropped\","
                                + "\"reason\":\"Carried by a later epic\"}]", tooMany))
                        .getMessage().contains("source_claims"), "more than 60 claims are refused"));
    }

    @Test
    @DisplayName("the destination's bounds are the schema file's")
    void destinationBounds() {
        assertAll("the destination's bounds",
                () -> assertTrue(refused(document().replace("Where the epic ends", "123456789"))
                        .getMessage().contains("destination"), "the destination is 10 to 300 chars"),
                () -> assertTrue(refused(document().replace("Where the epic ends",
                        Generators.letterStrings(301, 310).next()))
                        .getMessage().contains("destination"), "the destination is 10 to 300 chars"));
    }

    @Test
    @DisplayName("the non-goal bounds and item counts are the schema file's")
    void nonGoalBounds() {
        var tooMany = "[\"" + String.join("\",\"", Collections.nCopies(21, "no chat")) + "\"]";

        assertAll("the non-goal bounds",
                () -> assertTrue(refused(document().replace("[\"No chat integration\"]", "[]"))
                        .getMessage().contains("non_goals"), "an empty non_goals is refused"),
                () -> assertTrue(refused(document().replace("[\"No chat integration\"]", tooMany))
                        .getMessage().contains("non_goals"), "21 non-goals are refused"),
                () -> assertTrue(refused(document().replace("No chat integration", "abcd"))
                        .getMessage().contains("non_goals"), "a non-goal below 5 characters is refused"));
    }

    @Test
    @DisplayName("the done-when item bounds are the schema file's")
    void doneWhenBounds() {
        assertAll("the done-when bounds",
                () -> assertTrue(refused(document().replace(
                        "[\"The first check passes\",\"The second check passes\","
                                + "\"The third check passes\"]",
                        "[\"The first check passes\",\"The second check passes\"]"))
                        .getMessage().contains("done_when"), "two done-when checks are refused"),
                () -> assertTrue(refused(document().replace("The first check passes", "123456789"))
                        .getMessage().contains("done_when"), "a check below 10 characters is refused"));
    }

    @Test
    @DisplayName("a supplementary character counts as one character of a bound")
    void supplementaryCharactersCountAsOneCharacter() {
        var supplementary = "\uD83D\uDE00";
        var intent = CoreGenerators.epicIntents().next();

        assertAll("supplementary characters",
                () -> assertDoesNotThrow(() -> new EpicIntent(supplementary.repeat(10), intent.doneWhen(),
                                intent.nonGoals(), intent.notYetSpecified(), intent.sourceClaims()),
                        "ten supplementary characters are a destination"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new EpicIntent(supplementary.repeat(9), intent.doneWhen(), intent.nonGoals(),
                                intent.notYetSpecified(), intent.sourceClaims()),
                        "nine supplementary characters are refused"),
                () -> assertDoesNotThrow(() -> new EpicIntent(intent.destination(), intent.doneWhen(),
                                List.of(supplementary.repeat(500)), intent.notYetSpecified(), intent.sourceClaims()),
                        "500 supplementary characters are a non-goal"));
    }

    @Test
    @DisplayName("content after the block is refused")
    void contentAfterTheBlock() {
        var refusal = refused(document() + "{}");

        assertTrue(refusal.getMessage().contains("content after the epic intent"),
                "the refusal names the trailing content");
    }
}
