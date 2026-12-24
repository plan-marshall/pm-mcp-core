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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.ChatReplySink;
import de.planmarshall.core.spi.EntryChatEndPort.EndRequest;
import de.planmarshall.core.spi.EntryChatEndPort.EndResult;
import de.planmarshall.core.spi.EntryChatEndPort.Event;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.ChatTurn;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.workflow.chat.EntryChatEnd.LiveChats;

/**
 * The end-first step of a pending entry's chat (PM-WF-24): for each event that moves or deletes the entry, the
 * creation of a plan or an epic, the abandonment and the release of the project, an open chat about the entry is
 * ended before the caller goes on. A running turn is stopped, an unaccepted proposal dropped and the record closed.
 */
@EnableGeneratorController
@DisplayName("The end of an entry's chat before the entry moves or is deleted")
class EntryChatEndTest {

    // The role names are the contract: the planning roles of the two starts.
    private static final String REFINE = "refine";
    private static final String DECOMPOSE = "decompose";

    @TempDir
    Path root;

    private EntryId entryId;
    private ChatRecordStore chats;
    private ChatTranscriptStore transcripts;

    @BeforeEach
    void createStores() throws IOException {
        entryId = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        // The path is the one of the filesystem layout: a pending entry's directory.
        Files.createDirectories(root.resolve("pending").resolve(entryId.value()));
        chats = new ChatRecordStore(root);
        transcripts = new ChatTranscriptStore(root);
    }

    static Stream<Arguments> starts() {
        return Stream.of(Arguments.of("start.create", false), Arguments.of("start-epic.create", true));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("starts")
    @DisplayName("at the creation, an open chat's running turn is stopped, its proposal dropped and it is ended")
    void creationEndsTheOpenChat(String state, boolean epic) {
        var subject = subject(epic);
        var open = chats.open(subject.recordSubject(), subject.recordScope(), epic ? DECOMPOSE : REFINE);
        transcripts.recordMessage(open.chatId(), open.subject(), open.scope(),
                Generators.letterStrings(5, 40).next(), null);
        var running = transcripts.startReply(open.chatId(), open.subject(), open.scope(), false);
        ChatReplySink reply = createStrictMock(ChatReplySink.class);
        reply.stop();
        expectLastCall().once();
        LiveChats live = createStrictMock(LiveChats.class);
        expect(live.reply(open.chatId())).andReturn(Optional.of(reply)).once();
        live.dropProposal(open.chatId());
        expectLastCall().once();
        replay(reply, live);

        var result = new EntryChatEnd(root, live).end(new EndRequest(entryId, Event.CREATION));

        verify(reply, live);
        var stored = chats.current(subject.recordSubject(), subject.recordScope()).orElseThrow();
        var turns = transcripts.turns(open.chatId(), open.subject(), open.scope());
        assertAll(
                () -> assertEquals(new EndResult.Ended(1), result, "the step should end the one open chat"),
                () -> assertEquals(ChatRecord.State.ENDED, stored.state(), "the chat's record should be ended"),
                () -> assertEquals(open.chatId(), stored.chatId(), "the ended chat should be the open one"),
                () -> assertEquals(ChatTurn.Status.STOPPED, turns.getLast().status(),
                        "the running turn should be written stopped"),
                () -> assertEquals(running.turnId(), turns.getLast().turnId(), "the stopped turn is the running one"),
                () -> assertTrue(transcripts.streamingReply(open.chatId(), open.subject(), open.scope()).isEmpty(),
                        "no turn of the transcript should still run"));
    }

    @ParameterizedTest
    @EnumSource(value = Event.class, names = {"ABANDONMENT", "RELEASE"})
    @DisplayName("at the abandonment and at the release of the project, the open chat is ended the same way")
    void abandonmentAndReleaseEndTheOpenChat(Event event) {
        var subject = subject(false);
        var open = chats.open(subject.recordSubject(), subject.recordScope(), REFINE);
        LiveChats live = createStrictMock(LiveChats.class);
        expect(live.reply(open.chatId())).andReturn(Optional.empty()).once();
        live.dropProposal(open.chatId());
        expectLastCall().once();
        replay(live);

        var result = new EntryChatEnd(root, live).end(new EndRequest(entryId, event));

        verify(live);
        assertAll(
                () -> assertEquals(new EndResult.Ended(1), result, "the step should end the open chat"),
                () -> assertEquals(ChatRecord.State.ENDED, chats.current(subject.recordSubject(),
                        subject.recordScope()).orElseThrow().state(), "the chat's record should be ended"));
    }

    @Test
    @DisplayName("a turn left running by a stopped daemon, with no live reply, is written stopped from the store")
    void orphanedRunningTurnIsStopped() {
        var subject = subject(false);
        var open = chats.open(subject.recordSubject(), subject.recordScope(), REFINE);
        transcripts.startReply(open.chatId(), open.subject(), open.scope(), true);
        LiveChats live = createMock(LiveChats.class);
        expect(live.reply(open.chatId())).andReturn(Optional.empty()).once();
        live.dropProposal(open.chatId());
        expectLastCall().once();
        replay(live);

        new EntryChatEnd(root, live).end(new EndRequest(entryId, Event.CREATION));

        verify(live);
        var turn = transcripts.turns(open.chatId(), open.subject(), open.scope()).getLast();
        assertAll(
                () -> assertEquals(ChatTurn.Status.STOPPED, turn.status(), "the orphaned turn should be stopped"),
                () -> assertTrue(turn.untrusted(), "the stopped turn should keep its untrusted mark"));
    }

    @Test
    @DisplayName("a reply whose stop is refused leaves the chat open and the proposal, and the step is refused")
    void refusedStopKeepsTheChatOpen() {
        var subject = subject(false);
        var open = chats.open(subject.recordSubject(), subject.recordScope(), REFINE);
        var reason = Generators.letterStrings(5, 30).next();
        ChatReplySink reply = createMock(ChatReplySink.class);
        reply.stop();
        expectLastCall().andThrow(new IllegalStateException(reason)).once();
        LiveChats live = createStrictMock(LiveChats.class);
        expect(live.reply(open.chatId())).andReturn(Optional.of(reply)).once();
        replay(reply, live);

        var result = new EntryChatEnd(root, live).end(new EndRequest(entryId, Event.CREATION));

        verify(reply, live);
        var refused = assertInstanceOf(EndResult.Refused.class, result, "the step should be refused");
        assertAll(
                () -> assertEquals(reason, refused.reason(), "the refusal should carry the stop's reason"),
                () -> assertTrue(chats.current(subject.recordSubject(), subject.recordScope()).orElseThrow().isOpen(),
                        "the chat should stay open"));
    }

    @Test
    @DisplayName("an entry without a chat, and one whose chat is closed already, end no chat and ask nothing")
    void entryWithoutAnOpenChatEndsNone() {
        LiveChats live = createStrictMock(LiveChats.class);
        replay(live);
        var step = new EntryChatEnd(root, live);

        var none = step.end(new EndRequest(entryId, Event.CREATION));
        var subject = subject(false);
        chats.open(subject.recordSubject(), subject.recordScope(), REFINE);
        chats.close(subject.recordSubject(), subject.recordScope(), ChatRecord.State.PROPOSED);
        var closed = step.end(new EndRequest(entryId, Event.ABANDONMENT));

        verify(live);
        assertAll(
                () -> assertEquals(new EndResult.Ended(0), none, "an entry without a chat should end none"),
                () -> assertEquals(new EndResult.Ended(0), closed, "a closed chat should be left as it is"),
                () -> assertEquals(ChatRecord.State.PROPOSED, chats.current(subject.recordSubject(),
                        subject.recordScope()).orElseThrow().state(), "the closed chat should keep its state"));
    }

    @Test
    @DisplayName("a chat inside a decision of the entry is ended with the entry, beside the chat about its start")
    void decisionChatOfTheEntryIsEndedToo() {
        var start = subject(false);
        // The decision id is the contract's form: D- and a number.
        var decision = new ChatSubject.Decision("D-%04d".formatted(Generators.integers(1, 9999).next()), start,
                ChatSubject.Raiser.SERVER_RULE, null);
        var ofStart = chats.open(start.recordSubject(), start.recordScope(), REFINE);
        var ofDecision = chats.open(decision.recordSubject(), decision.recordScope(), REFINE);
        LiveChats live = createMock(LiveChats.class);
        expect(live.reply(ofStart.chatId())).andReturn(Optional.empty()).once();
        expect(live.reply(ofDecision.chatId())).andReturn(Optional.empty()).once();
        live.dropProposal(ofStart.chatId());
        expectLastCall().once();
        live.dropProposal(ofDecision.chatId());
        expectLastCall().once();
        replay(live);

        var result = new EntryChatEnd(root, live).end(new EndRequest(entryId, Event.ABANDONMENT));

        verify(live);
        assertAll(
                () -> assertEquals(new EndResult.Ended(2), result, "both chats of the entry should be ended"),
                () -> assertEquals(ChatRecord.State.ENDED, chats.current(decision.recordSubject(),
                        decision.recordScope()).orElseThrow().state(), "the decision's chat should be ended"),
                () -> assertEquals(ChatRecord.State.ENDED, chats.current(start.recordSubject(),
                        start.recordScope()).orElseThrow().state(), "the start's chat should be ended"));
    }

    @Test
    @DisplayName("a chat record that cannot be read is answered as a refusal with the reason, never thrown")
    void unreadableRecordIsARefusal() throws IOException {
        var start = subject(false);
        var path = chats.recordPath(start.recordSubject(), start.recordScope());
        Files.createDirectories(path.getParent());
        Files.writeString(path, Generators.letterStrings(5, 30).next());
        LiveChats live = createStrictMock(LiveChats.class);
        replay(live);

        var result = new EntryChatEnd(root, live).end(new EndRequest(entryId, Event.RELEASE));

        verify(live);
        var refused = assertInstanceOf(EndResult.Refused.class, result, "the step should answer a refusal");
        assertFalse(refused.reason().isBlank(), "the refusal should carry its reason");
    }

    private ChatSubject subject(boolean epic) {
        return epic ? new ChatSubject.StartEpic(entryId.value()) : new ChatSubject.StartPlan(entryId.value());
    }
}
