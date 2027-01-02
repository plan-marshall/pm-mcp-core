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

import static org.easymock.EasyMock.anyInt;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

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

        reply.text(pieceOne);
        reply.text(pieceTwo);
        reply.text(pieceThree);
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

        reply.text(first);
        reply.text(second);
        reply.text(tail);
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
    @DisplayName("text blocks keep a label at the start of the next block masked")
    void textBlocksMaskALabelAtTheBlockStart() {
        var deltas = new ArrayList<String>();
        var completed = new ArrayList<ChatTurn>();
        var events = capturingEvents(deltas, new ArrayList<>(), completed);
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var secret = CoreGenerators.lowerCaseWords(4, 8).next();
        reply.begin();

        reply.textBlocks(List.of("done", "password=" + secret + " "));

        var streamed = String.join("", deltas);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll("the blocks kept apart in the reply",
                () -> assertFalse(streamed.contains(secret), "no announcement carries the secret"),
                () -> assertTrue(streamed.contains(SecretRedactor.REDACTED),
                        "the announcement carries the mask"),
                () -> assertFalse(stored.text().contains(secret), "the stored turn carries no secret"),
                () -> assertTrue(stored.text().startsWith("done\npassword="),
                        "the stored turn keeps the line end at the block boundary"));
    }

    @Test
    @DisplayName("a credential continued after a multi-block line stays masked across events")
    void credentialAfterMultiBlockLineIsMaskedAcrossEvents() {
        var deltas = new ArrayList<String>();
        var completed = new ArrayList<ChatTurn>();
        var events = capturingEvents(deltas, new ArrayList<>(), completed);
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var secret = CoreGenerators.lowerCaseWords(4, 8).next();
        reply.begin();

        reply.textBlocks(List.of("done ", "password: --token "));
        reply.text(secret + " ");

        var streamed = String.join("", deltas);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll("the credential continued across the block boundary",
                () -> assertFalse(streamed.contains(secret), "no announcement carries the secret"),
                () -> assertTrue(streamed.contains(SecretRedactor.REDACTED),
                        "the announcement carries the mask"),
                () -> assertFalse(stored.text().contains(secret), "the stored turn carries no secret"));
    }

    @Test
    @DisplayName("a provider token split across a block boundary and events stays masked")
    void providerTokenAfterMultiBlockLineIsMaskedAcrossEvents() {
        var deltas = new ArrayList<String>();
        var completed = new ArrayList<ChatTurn>();
        var events = capturingEvents(deltas, new ArrayList<>(), completed);
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var token = "ghp_" + CoreGenerators.lowerCaseWords(6, 12).next().replace("-", "")
                + CoreGenerators.lowerCaseWords(6, 12).next().replace("-", "");
        var first = token.substring(0, 12);
        var second = token.substring(first.length());
        reply.begin();

        reply.textBlocks(List.of("done ", first));
        reply.text(second + " ");

        var streamed = String.join("", deltas);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll("the provider token split over the block and events",
                () -> assertFalse(streamed.contains(token), "no announcement carries the token"),
                () -> assertTrue(streamed.contains(SecretRedactor.REDACTED),
                        "the announcement carries the mask"),
                () -> assertFalse(stored.text().contains(token), "the stored turn carries no token"));
    }

    @Test
    @DisplayName("a credentialed URL longer than any window is held back and masked")
    void longUrlCredentialIsMaskedBeforeItIsAnnounced() {
        var deltas = new ArrayList<String>();
        var events = capturingEvents(deltas, new ArrayList<>(), new ArrayList<>());
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var password = "s".repeat(600);
        reply.begin();

        reply.text("see https://deploy:" + password.substring(0, 300));
        reply.text(password.substring(300) + "@registry.example/pkg ");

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

        reply.text("it's --password \"abc\n");
        reply.text("def ");
        reply.text("ghi\" ");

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

        reply.text(piece);

        assertEquals(List.of(piece), deltas, "an ordinary contraction should not hold the stream");
    }

    @Test
    @DisplayName("an incomplete ANSI escape sequence is held until it completes")
    void incompleteAnsiSequenceIsHeld() {
        var deltas = new ArrayList<String>();
        var events = capturingEvents(deltas, new ArrayList<>(), new ArrayList<>());
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();

        reply.text("https://deploy:secret\u001b]0;title ");
        reply.text("\u0007@registry.example/pkg ");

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

        reply.text("pass\u001b[0mword=hunter2 ");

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
        reply.begin();

        reply.step(ActivityEntry.Kind.TOOL_CALL);
        reply.step(ActivityEntry.Kind.TOOL_RESULT);
        reply.step(ActivityEntry.Kind.FILE_CHANGED);
        reply.step(ActivityEntry.Kind.TURN);
        reply.submitted("done", "model-a");

        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        var expected = List.of("chat.step.tool_call", "chat.step.tool_result", "chat.step.file_changed");
        assertAll(
                () -> assertEquals(expected, stored.steps(), "the steps should be the derived message keys"),
                () -> assertEquals(expected, progress, "the progress should announce the same message keys"),
                () -> assertTrue(stored.steps().stream().allMatch(
                                step -> ChatTurn.MESSAGE_KEY.matcher(step).matches()),
                        "every step should be a message key"));
    }

    @Test
    @DisplayName("stop ends the job through the stop port and keeps the text stopped")
    void stopEndsTheJobAndKeepsTheText() {
        var completed = new ArrayList<ChatTurn>();
        var events = capturingEvents(new ArrayList<>(), new ArrayList<>(), completed);
        ChatReplyStopPort stopPort = createMock(ChatReplyStopPort.class);
        var reply = new ChatReply(store, chat, events, stopPort, false, OFFERED);
        var turn = reply.begin();
        var piece = "word ".repeat(60);
        reply.text(piece);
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
        first.text(piece);
        first.failed("infeasible");

        var storedFirst = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        var second = new ChatReply(store, chat, capturingEvents(new ArrayList<>(), new ArrayList<>(),
                new ArrayList<>()), createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        second.begin();
        second.text(piece);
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
            reply.text("word ".repeat(400));
        }
        reply.text("ignored after the end");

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

    @ParameterizedTest(name = "after {0}")
    @EnumSource(value = Status.class, names = {"STOPPED", "FAILED", "ANSWERED"})
    @DisplayName("a reply that ended takes nothing more, however it ended")
    void anEndedReplyTakesNothingMore(Status end) {
        var deltas = new ArrayList<String>();
        var completed = new ArrayList<ChatTurn>();
        var progress = new ArrayList<String>();
        ChatReplyStopPort stopPort = createMock(ChatReplyStopPort.class);
        if (end == Status.STOPPED) {
            expect(stopPort.stop(anyObject())).andReturn(new StopResult.Stopped()).once();
        }
        replay(stopPort);
        var reply = new ChatReply(store, chat, capturingEvents(deltas, progress, completed), stopPort, false, OFFERED);
        reply.begin();
        reply.text("before the end ");
        switch (end) {
            case STOPPED -> reply.stop();
            case FAILED -> reply.failed("lost");
            default -> reply.submitted("the answer", null);
        }
        var ended = store.turns(chat.chatId(), chat.subject(), chat.scope());

        reply.text("after the end ");
        reply.step(ActivityEntry.Kind.TOOL_CALL);
        reply.referenced(new ChatTurn.Ref(ChatTurn.Ref.Kind.HOLD, null, null, "hold-1"));
        var late = reply.submit("too late", null, List.of());
        reply.failed("infeasible");
        reply.stop();

        verify(stopPort);
        assertAll("a reply after its end",
                () -> assertEquals(end, ended.getFirst().status(), "the reply ended as the case names"),
                () -> assertEquals(ended, store.turns(chat.chatId(), chat.subject(), chat.scope()),
                        "the stored turn is unchanged"),
                () -> assertEquals(new ChatActReference.Verdict.NotAnswered(
                        ChatActReference.Verdict.NotAnswered.TURN_ENDED), late, "a late submit names the ended turn"),
                () -> assertEquals(List.of("before the end "), deltas, "no further piece is announced"),
                () -> assertEquals(List.of(), progress, "no further step is announced"),
                () -> assertEquals(1, completed.size(), "the end is announced once"));
    }

    @Test
    @DisplayName("a refused stop leaves the turn streaming, and the reply goes on")
    void refusedStopLeavesTheTurnStreaming() {
        var deltas = new ArrayList<String>();
        var completed = new ArrayList<ChatTurn>();
        ChatReplyStopPort stopPort = createMock(ChatReplyStopPort.class);
        var reason = CoreGenerators.lowerCaseWords(4, 8).next();
        expect(stopPort.stop(anyObject())).andReturn(new StopResult.Refused(reason));
        replay(stopPort);
        var reply = new ChatReply(store, chat, capturingEvents(deltas, new ArrayList<>(), completed), stopPort, false,
                OFFERED);
        reply.begin();
        reply.text("before the stop ");

        var refusal = assertThrows(IllegalStateException.class, reply::stop, "a refused stop reaches the caller");
        var afterTheStop = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        reply.text("and after it ");

        assertAll("a refused stop",
                () -> assertTrue(refusal.getMessage().contains(reason), "the refusal names the reason of the port"),
                () -> assertEquals(Status.STREAMING, afterTheStop.status(), "the turn is still streaming"),
                () -> assertEquals("before the stop ", afterTheStop.text(), "the text of the turn is unchanged"),
                () -> assertEquals(List.of(), completed, "no end of the reply is announced"),
                () -> assertEquals(List.of("before the stop ", "and after it "), deltas, "the reply is written on"));
    }

    @Test
    @DisplayName("a reply over its bound whose stop is refused takes no further text and fails with the next stop")
    void refusedStopAtTheBoundTakesNoFurtherText() {
        var deltas = new ArrayList<String>();
        ChatReplyStopPort stopPort = createMock(ChatReplyStopPort.class);
        expect(stopPort.stop(anyObject()))
                .andReturn(new StopResult.Refused(CoreGenerators.lowerCaseWords(4, 8).next()));
        expect(stopPort.stop(anyObject())).andReturn(new StopResult.Stopped());
        replay(stopPort);
        var reply = new ChatReply(store, chat, capturingEvents(deltas, new ArrayList<>(), new ArrayList<>()), stopPort,
                false, OFFERED);
        reply.begin();
        reply.text("before the bound ");
        var overflow = "x".repeat(ChatReply.REPLY_BOUND_BYTES) + " password=\"";

        assertThrows(IllegalStateException.class, () -> reply.text(overflow), "the refused stop reaches the caller");
        reply.text("hunter2 behind the hole ");

        verify(stopPort);
        var stored = store.turns(chat.chatId(), chat.subject(), chat.scope()).getFirst();
        assertAll("a reply over its bound",
                () -> assertEquals(Reason.TOO_LONG, stored.reason(), "the second stop ends it too long"),
                () -> assertEquals("before the bound ", stored.text(), "the turn has no text behind a hole"),
                () -> assertEquals(List.of("before the bound "), deltas, "nothing behind it is announced"));
    }

    @Test
    @DisplayName("one piece longer than the activity's bound is kept whole")
    void aPieceIsNotCutAtTheActivityBound() {
        var deltas = new ArrayList<String>();
        var reply = new ChatReply(store, chat, capturingEvents(deltas, new ArrayList<>(), new ArrayList<>()),
                createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        var piece = "word ".repeat(ActivityEntry.TEXT_BOUND);
        reply.begin();

        reply.text(piece);

        assertEquals(List.of(piece), deltas, "the piece is announced whole");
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
        events.delta(anyObject(), anyObject(), anyString(), anyInt());
        expectLastCall().andAnswer(() -> null).anyTimes();
        events.progress(anyObject(), anyObject(), anyString());
        expectLastCall().andAnswer(() -> null).anyTimes();
        events.completed(anyObject(), anyObject(), anyObject());
        expectLastCall().andAnswer(() -> null).anyTimes();
        replay(events);
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();
        reply.text("first attempt ".repeat(30));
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

    @Test
    @DisplayName("a delta carries the offset of its piece in UTF-16 code units")
    void deltaCarriesOffset() {
        var pieces = new ArrayList<String>();
        var offsets = new ArrayList<Integer>();
        ChatReply.Events events = createNiceMock(ChatReply.Events.class);
        events.delta(anyObject(), anyObject(), anyString(), anyInt());
        expectLastCall().andAnswer(() -> {
            pieces.add((String) getCurrentArguments()[2]);
            offsets.add((Integer) getCurrentArguments()[3]);
            return null;
        }).anyTimes();
        replay(events);
        var reply = new ChatReply(store, chat, events, createNiceMock(ChatReplyStopPort.class), false, OFFERED);
        reply.begin();
        var first = "a\ud83d\ude00 ";
        var second = "b\ud83d\ude00 next ";

        reply.text(first);
        reply.text(second);
        var laid = new char[first.length() + second.length()];
        for (var index = pieces.size() - 1; index >= 0; index--) {
            var piece = pieces.get(index);
            System.arraycopy(piece.toCharArray(), 0, laid, offsets.get(index), piece.length());
        }

        var whole = new String(laid);
        assertAll("the deltas and their offsets",
                () -> assertEquals(List.of(first, second), pieces, "the pieces are announced in order"),
                () -> assertEquals(List.of(0, first.length()), offsets,
                        "offset is the UTF-16 length of the text before the piece"),
                () -> assertEquals(first + second, whole,
                        "pieces laid at their offsets in reverse give the whole"));
    }

    private static ChatReply.Events capturingEvents(List<String> deltas, List<String> progress,
            List<ChatTurn> completed) {
        ChatReply.Events events = createMock(ChatReply.Events.class);
        events.started(anyObject(), anyObject());
        expectLastCall().andAnswer(() -> null).anyTimes();
        events.delta(anyObject(), anyObject(), anyString(), anyInt());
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
