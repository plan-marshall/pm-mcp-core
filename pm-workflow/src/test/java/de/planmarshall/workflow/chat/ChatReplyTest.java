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

import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.getCurrentArguments;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.id.TurnId;
import de.planmarshall.core.queue.ActivityEntry;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.spi.ChatReplyStopPort;
import de.planmarshall.core.spi.ChatReplyStopPort.StopRequest;
import de.planmarshall.core.spi.ChatReplyStopPort.StopResult;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.store.ChatTurn.Format;
import de.planmarshall.core.store.ChatTurn.Reason;
import de.planmarshall.core.store.ChatTurn.Status;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The chat reply written into its turn: pieces append in order, a secret split across two pieces is masked in both the
 * stored turn and the announcement, steps are message keys and never the model's words, the turn is replaced by the
 * submitted reply, stop ends the job and keeps the text, infeasible and lost keep theirs with the reason and a reply
 * over the bound ends its job and fails the turn {@code too_long}.
 */
@EnableGeneratorController
@DisplayName("Chat reply")
class ChatReplyTest {

    private static final Instant AT = Instant.parse("2026-12-18T00:00:00Z");

    /** The acts the fixture subject offers; the act name is contract data. */
    private static final ChatActReference.OfferedActs OFFERED = offered();

    /** @return the acts every subject of these tests offers: the one act {@code pause} */
    private static ChatActReference.OfferedActs offered() {
        ChatActReference.OfferedActs mock = createNiceMock(ChatActReference.OfferedActs.class);
        expect(mock.of(anyString())).andReturn(Set.of("pause")).anyTimes();
        replay(mock);
        return mock;
    }

    @TempDir
    Path root;

    private ChatRecord chat;
    private ChatTranscriptStore store;

    @BeforeEach
    void setUp() throws Exception {
        var planId = "plan-" + CoreGenerators.lowerCaseWords(2, 8).next();
        Files.createDirectories(root.resolve("plans").resolve(planId));
        var subject = new ChatRecord.Subject(ChatRecord.SubjectKind.PLAN, planId);
        var scope = new ChatRecord.Scope(ChatRecord.ScopeType.PLAN, planId);
        chat = ChatRecord.builder().chatId(CoreGenerators.chatIds().next()).subject(subject).role("replan")
                .scope(scope).state(ChatRecord.State.OPEN).build();
        store = new ChatTranscriptStore(root);
    }

    @Test
    @DisplayName("pieces append in order and the turn is replaced by the submitted reply")
    void piecesAppendInOrderAndSubmittedReplacesThem() {
        var deltas = new ArrayList<String>();
        var completed = new ArrayList<ChatTurn>();
        var events = capturingEvents(deltas, new ArrayList<>(), completed);
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var pieceOne = "alpha ".repeat(50);
        var pieceTwo = "beta ".repeat(50);
        var pieceThree = "gamma ".repeat(50);
        var submitted = pieceOne + pieceTwo + pieceThree;
        var turn = reply.begin();

        reply.accept(text(1, pieceOne));
        reply.accept(text(2, pieceTwo));
        reply.accept(text(3, pieceThree));
        reply.submitted(submitted, "model-a");

        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope());
        assertAll(
                () -> assertEquals(List.of(pieceOne, pieceTwo, pieceThree), deltas,
                        "the deltas should be the pieces in the fed order"),
                () -> assertEquals(submitted, completed.getLast().text(),
                        "the completed turn should carry the submitted reply"),
                () -> assertEquals(Status.ANSWERED, completed.getLast().status(),
                        "the completed turn should be answered"),
                () -> assertEquals(1, stored.size(), "the reply should be one stored turn"),
                () -> assertEquals(submitted, stored.getFirst().text(),
                        "the stored turn should be replaced by the submitted reply"),
                () -> assertEquals("model-a", stored.getFirst().model(),
                        "the stored turn should carry the submitted model"),
                () -> assertEquals(turn.turnId(), stored.getFirst().turnId(),
                        "the reply should keep its turn id"));
    }

    @Test
    @DisplayName("a secret split across two pieces is masked in the turn and the announcement")
    void secretSplitAcrossTwoPiecesIsMasked() {
        var deltas = new ArrayList<String>();
        var completed = new ArrayList<ChatTurn>();
        var events = capturingEvents(deltas, new ArrayList<>(), completed);
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var secret = "Authorization: Bearer abcdefghijklmnop";
        var first = secret.substring(0, 24);
        var second = secret.substring(24) + " ";
        var tail = "z ".repeat(200);
        var joined = first + second + tail;
        reply.begin();

        reply.accept(text(1, first));
        reply.accept(text(2, second));
        reply.accept(text(3, tail));
        reply.submitted(joined, "model-a");

        var streamed = String.join("", deltas);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        var maskedJoined = SecretRedactor.redactText(joined).orElseThrow();
        assertAll(
                () -> assertFalse(streamed.contains("abcdefghijklmnop"),
                        "no announcement should carry the raw secret"),
                () -> assertTrue(streamed.contains(SecretRedactor.REDACTED),
                        "the announcement should carry the masked secret"),
                () -> assertFalse(stored.text().contains("abcdefghijklmnop"),
                        "the stored turn should not carry the raw secret"),
                () -> assertTrue(stored.text().contains(SecretRedactor.REDACTED),
                        "the stored turn should carry the masked secret"),
                () -> assertEquals(maskedJoined, stored.text(),
                        "the stored turn should be the masked joined reply"),
                () -> assertEquals(maskedJoined, completed.getLast().text(),
                        "the completed turn should carry the masked reply"));
    }

    @Test
    @DisplayName("a credentialed URL longer than any window is held back and masked")
    void longUrlCredentialIsMaskedBeforeItIsAnnounced() {
        var deltas = new ArrayList<String>();
        var events = capturingEvents(deltas, new ArrayList<>(), new ArrayList<>());
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var password = "s".repeat(600);
        reply.begin();

        reply.accept(text(1, "see https://deploy:" + password.substring(0, 300)));
        reply.accept(text(2, password.substring(300) + "@registry.example/pkg "));

        var streamed = String.join("", deltas);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll(
                () -> assertFalse(streamed.contains(password),
                        "no announcement should carry the raw password"),
                () -> assertFalse(stored.text().contains(password),
                        "the stored turn should not carry the raw password"),
                () -> assertTrue(stored.text().contains(SecretRedactor.REDACTED),
                        "the stored turn should carry the masked URL"));
    }

    @Test
    @DisplayName("a multiline quoted credential is held until its quote closes and masked")
    void multilineQuotedCredentialIsMasked() {
        var deltas = new ArrayList<String>();
        var events = capturingEvents(deltas, new ArrayList<>(), new ArrayList<>());
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();

        reply.accept(text(1, "it's --password \"abc\n"));
        reply.accept(text(2, "def "));
        reply.accept(text(3, "ghi\" "));

        var streamed = String.join("", deltas);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll(
                () -> assertFalse(streamed.contains("def"),
                        "the unclosed quoted credential should stay held"),
                () -> assertFalse(stored.text().contains("abc"),
                        "the stored turn should not carry the quoted secret"),
                () -> assertTrue(stored.text().contains(SecretRedactor.REDACTED),
                        "the stored turn should mask the quoted credential"));
    }

    @Test
    @DisplayName("prose contractions stream without holding the reply")
    void proseContractionDoesNotHoldTheReply() {
        var deltas = new ArrayList<String>();
        var events = capturingEvents(deltas, new ArrayList<>(), new ArrayList<>());
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var piece = "It's ready. ";
        reply.begin();

        reply.accept(text(1, piece));

        assertEquals(List.of(piece), deltas, "an ordinary contraction should not hold the stream");
    }

    @Test
    @DisplayName("an incomplete ANSI escape sequence is held until it completes")
    void incompleteAnsiSequenceIsHeld() {
        var deltas = new ArrayList<String>();
        var events = capturingEvents(deltas, new ArrayList<>(), new ArrayList<>());
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();

        reply.accept(text(1, "https://deploy:secret\u001b]0;title "));
        reply.accept(text(2, "\u0007@registry.example/pkg "));

        var streamed = String.join("", deltas);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll(
                () -> assertFalse(streamed.contains("secret"),
                        "no delta should expose the incomplete escape credential"),
                () -> assertFalse(stored.text().contains("secret"),
                        "the stored turn should not carry the URL password"),
                () -> assertTrue(stored.text().contains(SecretRedactor.REDACTED),
                        "the stored turn should mask the completed URL"));
    }

    @Test
    @DisplayName("an ANSI-split credential is normalized before masking")
    void ansiSplitCredentialIsMasked() {
        var events = capturingEvents(new ArrayList<>(), new ArrayList<>(), new ArrayList<>());
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();

        reply.accept(text(1, "pass\u001b[0mword=hunter2 "));

        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll(
                () -> assertFalse(stored.text().contains("hunter2"),
                        "the stored turn should not carry the ANSI-split secret"),
                () -> assertTrue(stored.text().contains(SecretRedactor.REDACTED),
                        "the stored turn should mask the ANSI-split secret"));
    }

    @Test
    @DisplayName("steps derived from the activity are message keys and never the model's words")
    void stepsAreMessageKeys() {
        var progress = new ArrayList<String>();
        var events = capturingEvents(new ArrayList<>(), progress, new ArrayList<>());
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var toolName = "tool-" + Generators.letterStrings(4, 8).next();
        var toolTarget = "/some/path/" + Generators.letterStrings(4, 8).next();
        reply.begin();

        reply.accept(ActivityEntry.builder().seq(1).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TOOL_CALL).text(null).truncated(false)
                .tool(new ActivityEntry.Tool(toolName, toolTarget)).result(null).path(null).stopReason(null)
                .usage(null).at(AT).build());
        reply.accept(ActivityEntry.builder().seq(2).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TOOL_RESULT).text(null).truncated(false).tool(null)
                .result(new ActivityEntry.Result(128, false)).path(null).stopReason(null).usage(null).at(AT)
                .build());
        reply.accept(ActivityEntry.builder().seq(3).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.FILE_CHANGED).text(null).truncated(false).tool(null).result(null)
                .path("src/Main.java").stopReason(null).usage(null).at(AT).build());
        reply.submitted("done", "model-a");

        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        var expected = List.of("chat.step.tool_call", "chat.step.tool_result", "chat.step.file_changed");
        assertAll(
                () -> assertEquals(expected, stored.steps(), "the steps should be the derived message keys"),
                () -> assertEquals(expected, progress, "the progress should announce the same message keys"),
                () -> assertTrue(stored.steps().stream().allMatch(
                                step -> ChatTurn.MESSAGE_KEY.matcher(step).matches()),
                        "every step should be a message key"),
                () -> assertTrue(stored.steps().stream().noneMatch(
                                step -> step.contains(toolName) || step.contains(toolTarget)),
                        "no step should carry the model or tool words"));
    }

    @Test
    @DisplayName("stop ends the job through the stop port and keeps the text stopped")
    void stopEndsTheJobAndKeepsTheText() {
        var completed = new ArrayList<ChatTurn>();
        var events = capturingEvents(new ArrayList<>(), new ArrayList<>(), completed);
        ChatReplyStopPort stopPort = createMock(ChatReplyStopPort.class);
        var reply = new ChatReply(store, chat, events, stopPort, false, OFFERED);
        var turn = reply.begin();
        var piece = "x".repeat(300);
        reply.accept(text(1, piece));
        expect(stopPort.stop(new StopRequest(chat.chatId(), chat.role(), turn.turnId())))
                .andReturn(new StopResult.Stopped());
        replay(stopPort);

        reply.stop();

        verify(stopPort);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll(
                () -> assertEquals(Status.STOPPED, completed.getLast().status(),
                        "the completed turn should be stopped"),
                () -> assertEquals(piece, completed.getLast().text(),
                        "the stopped turn should keep the text so far"),
                () -> assertEquals(Status.STOPPED, stored.status(), "the stored turn should be stopped"),
                () -> assertEquals(piece, stored.text(), "the stored turn should keep the text so far"));
    }

    @Test
    @DisplayName("infeasible and lost keep the text so far with their reason")
    void infeasibleAndLostKeepTheTextWithTheReason() {
        var first = new ChatReply(store, chat, capturingEvents(new ArrayList<>(), new ArrayList<>(),
                new ArrayList<>()), createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        first.begin();
        var piece = "partial answer ".repeat(20);
        first.accept(text(1, piece));
        first.failed("infeasible");

        var storedFirst = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        var second = new ChatReply(store, chat, capturingEvents(new ArrayList<>(), new ArrayList<>(),
                new ArrayList<>()), createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        second.begin();
        second.accept(text(2, piece));
        second.failed("lost");
        var storedSecond = store.turns(chat.chatId(), chat.subject(), chat.scope()).getLast();

        assertAll(
                () -> assertEquals(Status.FAILED, storedFirst.status(), "an infeasible reply should fail"),
                () -> assertEquals(Reason.INFEASIBLE, storedFirst.reason(),
                        "an infeasible reply should keep its reason"),
                () -> assertEquals(piece, storedFirst.text(), "an infeasible reply should keep text so far"),
                () -> assertEquals(Status.FAILED, storedSecond.status(), "a lost reply should fail"),
                () -> assertEquals(Reason.LOST, storedSecond.reason(),
                        "a lost reply should keep its reason"),
                () -> assertEquals(piece, storedSecond.text(), "a lost reply should keep text so far"));
    }

    @Test
    @DisplayName("an unknown failure reason is refused")
    void unknownFailureReasonIsRefused() {
        var reply = new ChatReply(store, chat, createNiceMock(ChatReply.Events.class),
                createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();

        assertThrows(IllegalArgumentException.class, () -> reply.failed("bogus"),
                "an unknown failure reason should be refused");
    }

    @Test
    @DisplayName("a reply over the bound ends the job and fails the turn too long")
    void replyOverTheBoundFailsTooLong() {
        var completed = new ArrayList<ChatTurn>();
        var events = capturingEvents(new ArrayList<>(), new ArrayList<>(), completed);
        ChatReplyStopPort stopPort = createMock(ChatReplyStopPort.class);
        var reply = new ChatReply(store, chat, events, stopPort, false, OFFERED);
        var turn = reply.begin();
        expect(stopPort.stop(new StopRequest(chat.chatId(), chat.role(), turn.turnId())))
                .andReturn(new StopResult.Stopped());
        replay(stopPort);
        for (var index = 0; index < 33; index++) {
            reply.accept(text(index + 1, "x".repeat(2000)));
        }
        reply.accept(text(40, "ignored after the end"));

        verify(stopPort);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll(
                () -> assertEquals(Status.FAILED, stored.status(), "the too long reply should fail"),
                () -> assertEquals(Reason.TOO_LONG, stored.reason(), "the too long reply should say too_long"),
                () -> assertEquals(32 * 2000, stored.text().length(),
                        "the failed turn should keep the text before the overflow"),
                () -> assertEquals(Reason.TOO_LONG, completed.getLast().reason(),
                        "the completed announcement should say too_long"));
    }

    @Test
    @DisplayName("a submitted reply over the bound ends the job and fails the turn too long")
    void submittedOverTheBoundFailsTooLong() {
        ChatReplyStopPort stopPort = createMock(ChatReplyStopPort.class);
        var reply = new ChatReply(store, chat, createNiceMock(ChatReply.Events.class), stopPort, false, OFFERED);
        var turn = reply.begin();
        expect(stopPort.stop(new StopRequest(chat.chatId(), chat.role(), turn.turnId())))
                .andReturn(new StopResult.Stopped());
        replay(stopPort);

        reply.submitted("y".repeat(64 * 1024 + 1), "model-a");

        verify(stopPort);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll(
                () -> assertEquals(ChatReply.REPLY_BOUND_BYTES, 64 * 1024,
                        "the reply bound should be the contract sixty-four KiB"),
                () -> assertEquals(Status.FAILED, stored.status(), "the oversized reply should fail"),
                () -> assertEquals(Reason.TOO_LONG, stored.reason(), "the oversized reply should say too_long"));
    }

    @Test
    @DisplayName("a submitted reply exactly at the bound is accepted")
    void submittedAtTheBoundIsAccepted() {
        var reply = new ChatReply(store, chat, createNiceMock(ChatReply.Events.class),
                createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();
        var exact = "z".repeat(64 * 1024);

        reply.submitted(exact, "model-a");

        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll(
                () -> assertEquals(Status.ANSWERED, stored.status(), "the exact bound should be answered"),
                () -> assertEquals(exact, stored.text(), "the exact bound should keep the whole reply"));
    }

    @Test
    @DisplayName("a reference the role names is recorded on the reply turn")
    void referenceIsRecordedOnTheTurn() {
        ChatReply.Events events = createNiceMock(ChatReply.Events.class);
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();
        var ref = new ChatTurn.Ref(ChatTurn.Ref.Kind.ACT, "pause", chat.subject().id(), null);

        reply.referenced(ref);
        reply.submitted("done", "model-a");

        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertEquals(List.of(ref), stored.refs(), "the stored reply should carry the named reference");
    }

    @Test
    @DisplayName("a restarted reply clears the text so far and announces started again")
    void restartedReplyClearsTheText() {
        var started = new ArrayList<TurnId>();
        ChatReply.Events events = createMock(ChatReply.Events.class);
        events.started(anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            started.add((TurnId) getCurrentArguments()[1]);
            return null;
        }).anyTimes();
        events.delta(anyObject(), anyObject(), anyString());
        expectLastCall().andAnswer(() -> null).anyTimes();
        events.progress(anyObject(), anyObject(), anyString());
        expectLastCall().andAnswer(() -> null).anyTimes();
        events.completed(anyObject(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> null).anyTimes();
        replay(events);
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();
        reply.accept(text(1, "first attempt ".repeat(30)));
        var beforeRestart = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst().text();
        reply.begin();

        var afterRestart = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll(
                () -> assertFalse(beforeRestart.isEmpty(), "the first attempt should write some text"),
                () -> assertEquals("", afterRestart.text(), "the restarted attempt should clear the text"),
                () -> assertEquals(2, started.size(), "the restart should announce started again"),
                () -> assertEquals(started.getFirst(), started.getLast(),
                        "the restart should announce the same turn id"));
    }

    @Test
    @DisplayName("an untrusted reply stays plain and is marked untrusted")
    void untrustedReplyStaysPlain() {
        var reply = new ChatReply(store, chat, createNiceMock(ChatReply.Events.class),
                createNiceMock(ChatReplyStopPort.class), true, OFFERED);
        var turn = reply.begin();

        assertEquals(Format.PLAIN, turn.format(), "an untrusted reply should stay plain");
        assertTrue(turn.untrusted(), "an untrusted reply should be marked untrusted");
    }

    private static ActivityEntry text(int seq, String text) {
        return ActivityEntry.builder().seq(seq).attempt(1).source(ActivityEntry.Source.HARNESS)
                .kind(ActivityEntry.Kind.TEXT).text(text).truncated(false).tool(null).result(null).path(null)
                .stopReason(null).usage(null).at(AT).build();
    }

    private static ChatReply.Events capturingEvents(List<String> deltas, List<String> progress,
            List<ChatTurn> completed) {
        ChatReply.Events events = createMock(ChatReply.Events.class);
        events.started(anyObject(), anyObject());
        expectLastCall().andAnswer(() -> null).anyTimes();
        events.delta(anyObject(), anyObject(), anyString());
        expectLastCall().andAnswer(() -> {
            deltas.add((String) getCurrentArguments()[2]);
            return null;
        }).anyTimes();
        events.progress(anyObject(), anyObject(), anyString());
        expectLastCall().andAnswer(() -> {
            progress.add((String) getCurrentArguments()[2]);
            return null;
        }).anyTimes();
        events.completed(anyObject(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> {
            completed.add((ChatTurn) getCurrentArguments()[2]);
            return null;
        }).anyTimes();
        replay(events);
        return events;
    }
}
