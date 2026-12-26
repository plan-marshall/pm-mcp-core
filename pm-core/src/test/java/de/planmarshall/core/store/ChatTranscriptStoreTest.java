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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
import de.planmarshall.core.store.ChatTurn.ProposalOutcome;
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
                .steps(List.of()).refs(List.of()).clientTurnId(null).lines(List.of());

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

    @Nested
    @DisplayName("writes a notice")
    class Notices {

        private final Instant at = Instant.ofEpochSecond(Generators.integers(1_700_000_000, 1_800_000_000).next());

        private NarrativeLine line(int number) {
            return NarrativeLine.of(NarrativeLine.Key.TASK_ENDED, at.plusSeconds(number),
                    Map.of("task_id", "TASK-%03d".formatted(number), "outcome", "done"));
        }

        private ProposalOutcome rejected(int turn) {
            return new ProposalOutcome(TurnId.of(turn), ProposalOutcome.State.REJECTED, null, at);
        }

        @Test
        @DisplayName("of the lines that arose together as one turn, and of a told line none")
        void linesAreOneNotice() {
            var first = store.recordLines(chatId, subject, scope, List.of(line(1), line(2))).orElseThrow();
            var again = store.recordLines(chatId, subject, scope, List.of(line(1), line(2)));
            var second = store.recordLines(chatId, subject, scope, List.of(line(1), line(2), line(3))).orElseThrow();

            assertAll(
                    () -> assertEquals(Kind.NOTICE, first.kind(), "the lines should be a notice turn"),
                    () -> assertEquals(List.of(line(1), line(2)), first.lines(), "the notice should hold both lines"),
                    () -> assertEquals(Optional.empty(), again, "a told line should not be told again"),
                    () -> assertEquals(List.of(line(3)), second.lines(), "only the new line should be told"),
                    () -> assertEquals(List.of(first, second), store.turns(chatId, subject, scope),
                            "the transcript should hold both notices"));
        }

        @Test
        @DisplayName("only after the reply that is being written, whose turn it leaves as it is")
        void heldDuringAReply() {
            var reply = store.startReply(chatId, subject, scope, false);
            var lines = store.recordLines(chatId, subject, scope, List.of(line(1)));
            var told = store.recordProposal(chatId, subject, scope, rejected(1));
            var during = store.turns(chatId, subject, scope);
            store.writeTurn(chatId, subject, scope, reply.toBuilder().status(Status.ANSWERED).text("done").build());

            var after = store.recordLines(chatId, subject, scope, List.of(line(1), line(2))).orElseThrow();

            assertAll(
                    () -> assertEquals(Optional.empty(), lines, "no line should be told during a reply"),
                    () -> assertFalse(told, "no outcome should be told during a reply"),
                    () -> assertEquals(List.of(reply), during, "the transcript should hold the reply alone"),
                    () -> assertEquals(TurnId.of(2), after.turnId(), "the notice should follow the reply"),
                    () -> assertEquals(List.of(line(1), line(2)), after.lines(), "the held line should be told"));
        }

        @Test
        @DisplayName("after a later reply ended, also when an earlier one was abandoned while it was written")
        void abandonedReplyHoldsNothingBack() {
            store.startReply(chatId, subject, scope, false);
            var later = store.startReply(chatId, subject, scope, false);
            store.writeTurn(chatId, subject, scope, later.toBuilder().status(Status.ANSWERED).text("done").build());

            assertTrue(store.recordLines(chatId, subject, scope, List.of(line(1))).isPresent(),
                    "the line should be told after the later reply");
        }

        @Test
        @DisplayName("of a proposal's state once, as a turn of its own")
        void proposalIsToldOnce() {
            var told = store.recordProposal(chatId, subject, scope, rejected(1));
            var again = store.recordProposal(chatId, subject, scope, rejected(1));
            var turns = store.turns(chatId, subject, scope);

            assertAll(
                    () -> assertTrue(told, "the outcome should be told"),
                    () -> assertTrue(again, "a told outcome should answer as told"),
                    () -> assertEquals(1, turns.size(), "the outcome should be one turn"),
                    () -> assertEquals(rejected(1), turns.getFirst().proposal(), "the turn should hold the outcome"));
        }
    }

    @Test
    @DisplayName("turns out of the order of their ids are refused")
    void turnsOutOfOrderAreRefused() throws Exception {
        store.recordMessage(chatId, subject, scope, "first", null);
        store.recordMessage(chatId, subject, scope, "second", null);
        var path = store.transcriptPath(chatId, subject, scope);
        var lines = Files.readAllLines(path, UTF_8);
        Files.writeString(path, lines.getLast() + "\n" + lines.getFirst() + "\n", UTF_8);

        assertThrows(StoreRefusal.class, () -> store.turns(chatId, subject, scope),
                "turns out of order should be refused");
    }

    @Test
    @DisplayName("a new turn is written after the last one, and refused before it")
    void newTurnComesAfterTheLast() {
        var message = store.recordMessage(chatId, subject, scope, "first", null);
        var later = message.toBuilder().turnId(TurnId.of(7)).build();
        var between = message.toBuilder().turnId(TurnId.of(5)).build();
        store.writeTurn(chatId, subject, scope, later);

        assertThrows(IllegalStateException.class, () -> store.writeTurn(chatId, subject, scope, between),
                "a turn before the last should be refused");
        assertEquals(List.of(message, later), store.turns(chatId, subject, scope),
                "the transcript should stay as it was");
    }
}
