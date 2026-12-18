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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.id.ChatId;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.store.ChatRecord.Scope;
import de.planmarshall.core.store.ChatRecord.ScopeType;
import de.planmarshall.core.store.ChatRecord.Subject;
import de.planmarshall.core.store.ChatRecord.SubjectKind;
import de.planmarshall.core.store.ChatTurn.Format;
import de.planmarshall.core.store.ChatTurn.Kind;
import de.planmarshall.core.store.ChatTurn.Ref;
import de.planmarshall.core.store.ChatTurn.Status;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The transcript store: the operator's message is its own turn before any reply, a repeated id records nothing, the
 * message stays plain, the pages and the cursor are exact, and the transcript lies beside the chat record of its
 * subject.
 */
@EnableGeneratorController
@DisplayName("Chat transcript store")
class ChatTranscriptStoreTest {

    @TempDir
    Path root;

    private String planId;
    private ChatId chatId;
    private Subject subject;
    private Scope scope;
    private ChatTranscriptStore store;

    @BeforeEach
    void setUp() throws Exception {
        planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        chatId = CoreGenerators.chatIds().next();
        subject = new Subject(SubjectKind.PLAN, planId);
        scope = new Scope(ScopeType.PLAN, planId);
        store = new ChatTranscriptStore(root);
    }

    @Test
    @DisplayName("the message is recorded as its own turn before the reply starts")
    void messageIsRecordedBeforeTheReply() {
        var message = store.recordMessage(chatId, subject, scope, "please revise", "client-1");
        var reply = store.startReply(chatId, subject, scope, false);
        var turns = store.turns(chatId, subject, scope);

        assertAll(
                () -> assertEquals(Kind.MESSAGE, message.kind(), "the message should be its own turn"),
                () -> assertEquals(Format.PLAIN, message.format(), "the operator message should be plain"),
                () -> assertEquals(Status.RECORDED, message.status(), "the message should be recorded"),
                () -> assertEquals(TurnId.of(1), message.turnId(), "the message should take the first turn id"),
                () -> assertEquals(TurnId.of(2), reply.turnId(), "the reply should come after the message turn"),
                () -> assertEquals(List.of(TurnId.of(1), TurnId.of(2)),
                        turns.stream().map(ChatTurn::turnId).toList(),
                        "the message turn should precede the reply turn"));
    }

    @Test
    @DisplayName("a repeated client_turn_id records nothing and answers the first turn")
    void repeatedClientTurnIdRecordsOneTurn() {
        var first = store.recordMessage(chatId, subject, scope, "first text", "same-id");
        var second = store.recordMessage(chatId, subject, scope, "other text", "same-id");
        var turns = store.turns(chatId, subject, scope);

        assertAll(
                () -> assertEquals(first, second, "the repeat should answer the first turn"),
                () -> assertEquals(1, turns.size(), "the repeat should record no second turn"),
                () -> assertEquals("first text", turns.getFirst().text(),
                        "the stored text should stay the first message"));
    }

    @Test
    @DisplayName("a markdown message of the operator is stored plain")
    void markdownOperatorMessageIsStoredPlain() {
        var message = store.recordMessage(chatId, subject, scope, "**bold** message", null);
        var markdown = ChatTurn.builder().turnId(TurnId.of(9)).kind(Kind.MESSAGE).status(Status.RECORDED)
                .format(Format.MARKDOWN).untrusted(false).model(null).text("**bold**").reason(null)
                .steps(List.of()).refs(List.of()).clientTurnId(null);

        assertAll(
                () -> assertEquals(Format.PLAIN, message.format(),
                        "a markdown operator message stays plain"),
                () -> assertThrows(IllegalArgumentException.class, markdown::build,
                        "the record should refuse a markdown message"));
    }

    @Test
    @DisplayName("the page boundary and the cursor are exact")
    void pageBoundaryAndCursorAreExact() {
        for (var index = 1; index <= 51; index++) {
            store.recordMessage(chatId, subject, scope, "message " + index, "c-" + index);
        }

        var newest = store.page(chatId, subject, scope, null);
        var older = store.page(chatId, subject, scope, newest.before());
        var end = store.page(chatId, subject, scope, TurnId.of(1));
        var small = store.page(chatId, subject, scope, null, 3);

        assertAll(
                () -> assertEquals(50, newest.turns().size(), "the newest page should hold fifty turns"),
                () -> assertEquals(TurnId.of(2), newest.turns().getFirst().turnId(),
                        "the newest page should start at turn two"),
                () -> assertEquals(TurnId.of(51), newest.turns().getLast().turnId(),
                        "the newest page should end at turn fifty-one"),
                () -> assertEquals(Optional.of(TurnId.of(2)), newest.beforeCursor(),
                        "the cursor should be the oldest turn of the page"),
                () -> assertEquals(1, older.turns().size(), "the older page should hold only turn one"),
                () -> assertEquals(TurnId.of(1), older.turns().getFirst().turnId(),
                        "the older page should be turn one"),
                () -> assertEquals(Optional.empty(), older.beforeCursor(),
                        "the last page should carry no cursor"),
                () -> assertEquals(0, end.turns().size(), "a cursor at the first turn should page nothing"),
                () -> assertEquals(3, small.turns().size(), "a smaller page should hold its limit"),
                () -> assertEquals(Optional.of(TurnId.of(49)), small.beforeCursor(),
                        "the smaller page should give its cursor"));
    }

    @Test
    @DisplayName("the transcript lies in the chat directory of the chat record store")
    void transcriptLiesBesideTheChatRecord() {
        var chatRecords = new ChatRecordStore(root);
        var chat = chatRecords.open(subject, scope, "replan");
        store.recordMessage(chat.chatId(), subject, scope, "hello", null);
        var path = store.transcriptPath(chat.chatId(), subject, scope);
        var recordPath = chatRecords.recordPath(subject, scope);

        assertAll(
                () -> assertEquals(recordPath.getParent(), path.getParent(),
                        "the transcript should share the chat record directory"),
                () -> assertEquals("turns-" + chat.chatId().value() + ".jsonl", path.getFileName().toString(),
                        "the transcript file should be named by the chat id"),
                () -> assertTrue(Files.isRegularFile(path), "the transcript file should exist on disk"));
    }

    @Test
    @DisplayName("every written member round-trips through the store")
    void roundTripsEveryMember() {
        var message = store.recordMessage(chatId, subject, scope, "hello", "client-9");
        var reply = store.startReply(chatId, subject, scope, false);
        var answered = reply.toBuilder().status(Status.ANSWERED).model("model-a").text("the reply")
                .steps(List.of("chat.step.tool_call"))
                .refs(List.of(new Ref(Ref.Kind.ACT, "pause", planId, null))).build();
        store.writeTurn(chatId, subject, scope, answered);
        var turns = store.turns(chatId, subject, scope);

        assertAll(
                () -> assertEquals(List.of(message, answered), turns,
                        "every written turn should round-trip through the store"),
                () -> assertEquals(answered, turns.get(1), "the reply should keep all its written members"));
    }

    @Test
    @DisplayName("restarting a streaming reply clears the text and steps so far and keeps the turn")
    void restartsStreamingReplyClearingText() {
        var first = store.startReply(chatId, subject, scope, false);
        store.writeTurn(chatId, subject, scope, first.toBuilder().text("partial text")
                .steps(List.of("chat.step.tool_call"))
                .refs(List.of(new Ref(Ref.Kind.ACT, "pause", planId, null))).build());
        var restarted = store.restartReply(chatId, subject, scope, first.turnId());

        assertAll(
                () -> assertEquals(first.turnId(), restarted.turnId(),
                        "the restarted reply should keep its turn id"),
                () -> assertEquals("", restarted.text(), "the restarted reply should clear its text"),
                () -> assertTrue(restarted.steps().isEmpty(),
                        "the restarted reply should clear its steps"),
                () -> assertTrue(restarted.refs().isEmpty(),
                        "the restarted reply should clear its references"),
                () -> assertEquals(Status.STREAMING, restarted.status(),
                        "the restarted reply should keep streaming"),
                () -> assertEquals(1, store.turns(chatId, subject, scope).size(),
                        "the restart should add no new turn"));
    }

    @Test
    @DisplayName("a new reply starts its own turn and never reuses an abandoned streaming one")
    void newReplyStartsItsOwnTurn() {
        var abandoned = store.startReply(chatId, subject, scope, false);
        var next = store.startReply(chatId, subject, scope, false);

        assertAll(
                () -> assertNotEquals(abandoned.turnId(), next.turnId(),
                        "a new reply should take a new turn id"),
                () -> assertEquals(2, store.turns(chatId, subject, scope).size(),
                        "both reply turns should stay in the transcript"));
    }

    @Test
    @DisplayName("an untrusted reply is stored plain and marked untrusted")
    void untrustedReplyStaysPlain() {
        var reply = store.startReply(chatId, subject, scope, true);

        assertAll(
                () -> assertEquals(Format.PLAIN, reply.format(), "an untrusted reply should stay plain"),
                () -> assertTrue(reply.untrusted(), "an untrusted reply should be marked untrusted"));
    }

    @Test
    @DisplayName("the store refuses a transcript of another version or with a blank line")
    void storeRefusesCorruptTranscript() throws Exception {
        var path = store.transcriptPath(chatId, subject, scope);
        Files.createDirectories(path.getParent());
        Files.writeString(path, "{\"format_version\":2}\n", UTF_8);

        assertThrows(StoreRefusal.class, () -> store.turns(chatId, subject, scope),
                "another transcript format version should be refused");

        Files.delete(path);
        store.recordMessage(chatId, subject, scope, "hello", null);
        Files.writeString(path, Files.readString(path, UTF_8) + "\n", UTF_8);
        assertThrows(StoreRefusal.class, () -> store.turns(chatId, subject, scope),
                "a blank transcript line should be refused");
    }
}
