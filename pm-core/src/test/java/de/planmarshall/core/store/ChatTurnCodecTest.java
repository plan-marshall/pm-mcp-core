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
import static org.junit.jupiter.api.Assertions.assertThrows;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatTurn.Format;
import de.planmarshall.core.store.ChatTurn.Kind;
import de.planmarshall.core.store.ChatTurn.Reason;
import de.planmarshall.core.store.ChatTurn.Ref;
import de.planmarshall.core.store.ChatTurn.Status;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The codec and the record rules of a chat turn: every member round-trips, the writer emits the schema's order and
 * the reader refuses anything outside the closed shape.
 */
@EnableGeneratorController
@DisplayName("Chat turn codec")
class ChatTurnCodecTest {

    private final Path file = Path.of("chat", "turns-chat-0123456789abcdef.jsonl");

    private String text() {
        return CoreGenerators.lowerCaseWords(2, 5).next() + " " + CoreGenerators.lowerCaseWords(2, 5).next();
    }

    @Test
    @DisplayName("a message turn with every member round-trips through the codec")
    void messageTurnRoundTrips() {
        var clientTurnId = Generators.letterStrings(8, 20).next();
        var turn = ChatTurn.builder().turnId(TurnId.of(1)).kind(Kind.MESSAGE).status(Status.RECORDED)
                .format(Format.PLAIN).untrusted(false).model(null).text(text()).reason(null)
                .steps(List.of("chat.step.tool_call")).refs(List.of()).clientTurnId(clientTurnId).build();

        var read = ChatTurnCodec.read(file, ChatTurnCodec.write(turn));

        assertEquals(turn, read, "the message turn should round-trip unchanged");
    }

    @Test
    @DisplayName("a reply turn with steps, refs and a model round-trips through the codec")
    void replyTurnRoundTrips() {
        var model = CoreGenerators.lowerCaseWords(2, 6).next();
        var turn = ChatTurn.builder().turnId(TurnId.of(12)).kind(Kind.REPLY).status(Status.ANSWERED)
                .format(Format.MARKDOWN).untrusted(false).model(model).text(text()).reason(null)
                .steps(List.of("chat.step.tool_call", "chat.step.file_changed"))
                .refs(List.of(new Ref(Ref.Kind.ACT, "pause", "plan-x", null),
                        new Ref(Ref.Kind.HOLD, null, null, "hold-1")))
                .clientTurnId(null).build();

        var read = ChatTurnCodec.read(file, ChatTurnCodec.write(turn));

        assertEquals(turn, read, "the reply turn should round-trip unchanged");
    }

    @Test
    @DisplayName("a failed untrusted reply keeps its reason and plain text through the codec")
    void failedTurnRoundTrips() {
        var turn = ChatTurn.builder().turnId(TurnId.of(3)).kind(Kind.REPLY).status(Status.FAILED)
                .format(Format.PLAIN).untrusted(true).model(null).text(text()).reason(Reason.TOO_LONG)
                .steps(List.of()).refs(List.of()).clientTurnId(null).build();

        var read = ChatTurnCodec.read(file, ChatTurnCodec.write(turn));

        assertAll(
                () -> assertEquals(turn, read, "the failed turn should round-trip unchanged"),
                () -> assertEquals(Reason.TOO_LONG, read.reason(), "the failed turn should keep its reason"));
    }

    @Test
    @DisplayName("the reader refuses another version, an undeclared field, a duplicate and a bad value")
    void readerRefusesMalformedDocuments() {
        var valid = new String(ChatTurnCodec.write(messageTurn()), UTF_8);
        var otherVersion = valid.replace("\"format_version\":1", "\"format_version\":2").getBytes(UTF_8);
        var unknownField = valid.replace("\"kind\":", "\"extra\":1,\"kind\":").getBytes(UTF_8);
        var duplicateField = valid.replace("\"kind\":\"message\",", "\"kind\":\"message\",\"kind\":\"reply\",")
                .getBytes(UTF_8);
        var badStatus = valid.replace("\"status\":\"recorded\"", "\"status\":\"weird\"").getBytes(UTF_8);
        var missing = "{\"format_version\":1,\"turn_id\":\"t-0001\",\"kind\":\"message\"}".getBytes(UTF_8);

        assertAll(
                () -> assertThrows(StoreRefusal.class, () -> ChatTurnCodec.read(file, otherVersion),
                        "another format version should be refused"),
                () -> assertThrows(StoreRefusal.class, () -> ChatTurnCodec.read(file, unknownField),
                        "an undeclared field should be refused"),
                () -> assertThrows(StoreRefusal.class, () -> ChatTurnCodec.read(file, duplicateField),
                        "a duplicate field should be refused"),
                () -> assertThrows(StoreRefusal.class, () -> ChatTurnCodec.read(file, badStatus),
                        "a status outside the schema should be refused"),
                () -> assertThrows(StoreRefusal.class, () -> ChatTurnCodec.read(file, missing),
                        "a missing required member should be refused"));
    }

    @Test
    @DisplayName("the record refuses a message that is not plain and an untrusted markdown turn")
    void recordRefusesWrongFormats() {
        var turnId = TurnId.of(1);
        var text = text();
        List<String> steps = List.of();
        List<Ref> refs = List.of();

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatTurn(turnId, Kind.MESSAGE, Status.RECORDED, Format.MARKDOWN, false,
                                null, text, null, steps, refs, null),
                        "a markdown message should be refused by the record"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatTurn(turnId, Kind.REPLY, Status.ANSWERED, Format.MARKDOWN, true,
                                "model-x", text, null, steps, refs, null),
                        "an untrusted markdown reply should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatTurn(turnId, Kind.MESSAGE, Status.RECORDED, Format.PLAIN, true,
                                null, text, null, steps, refs, null),
                        "an untrusted operator message should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatTurn(turnId, Kind.REPLY, Status.ANSWERED, Format.PLAIN, false,
                                null, text, null, steps, refs, null),
                        "a trusted plain reply should be refused"));
    }

    @Test
    @DisplayName("the record refuses an unknown field value, a bad step and the misplaced members")
    void recordRefusesBadValues() {
        var turnId = TurnId.of(1);
        var text = text();
        List<String> steps = List.of();
        List<Ref> refs = List.of();
        List<String> badSteps = List.of("not a key");

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatTurn(turnId, Kind.REPLY, Status.ANSWERED, Format.MARKDOWN, false,
                                null, text, null, badSteps, refs, null),
                        "a step that is no message key should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatTurn(turnId, Kind.REPLY, Status.FAILED, Format.MARKDOWN, false,
                                null, text, null, steps, refs, null),
                        "a failed turn without a reason should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatTurn(turnId, Kind.REPLY, Status.ANSWERED, Format.MARKDOWN, false,
                                null, text, Reason.LOST, steps, refs, null),
                        "a reason on an answered turn should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatTurn(turnId, Kind.MESSAGE, Status.RECORDED, Format.PLAIN, false,
                                "model-x", text, null, steps, refs, null),
                        "a model on an operator message should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new ChatTurn(turnId, Kind.REPLY, Status.ANSWERED, Format.MARKDOWN, false,
                                "model-x", text, null, steps, refs, "client-1"),
                        "a client turn id on a reply should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Ref(Ref.Kind.ACT, "pause", "plan-x", "hold-1"),
                        "an act ref carrying a hold id should be refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Ref(Ref.Kind.HOLD, null, null, null),
                        "a hold ref without its id should be refused"));
    }

    private ChatTurn messageTurn() {
        return ChatTurn.builder().turnId(TurnId.of(1)).kind(Kind.MESSAGE).status(Status.RECORDED)
                .format(Format.PLAIN).untrusted(false).model(null).text(text()).reason(null)
                .steps(List.of()).refs(List.of()).clientTurnId(null).build();
    }
}
