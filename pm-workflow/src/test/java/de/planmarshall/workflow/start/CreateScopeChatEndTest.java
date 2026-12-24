/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.start;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createNiceMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.spi.EntryChatEndPort.EndRequest;
import de.planmarshall.core.spi.EntryChatEndPort.EndResult;
import de.planmarshall.core.spi.EntryChatEndPort.Event;
import de.planmarshall.core.spi.ReferencesCreatePort;
import de.planmarshall.core.store.ChatRecord;
import de.planmarshall.core.store.ChatRecordCodec;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.store.ChatTranscriptLocation;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.chat.EntryChatEnd;
import de.planmarshall.workflow.chat.EntryChatEnd.LiveChats;
import de.planmarshall.workflow.start.CreateScopeSequence.Created;

/**
 * The end-first step of {@code start.create} inside the creation sequence (PM-WF-24): a chat about the entry that is
 * still open is ended before the entry's state is read and before the first write, so the transcript moves complete
 * into the plan and the entry is deleted, not kept as one that changed after the move.
 */
@EnableGeneratorController
@DisplayName("The creation sequence ends the entry's chat first")
class CreateScopeChatEndTest {

    // The role name is the contract: the planning role a plan's start routes to.
    private static final String REFINE = "refine";

    @TempDir
    Path directory;

    private CreateScopeFixture fixture;
    private ReferencesCreatePort references;
    private ReportSink reports;
    private EntryId entryId;
    private String planId;
    private CreateScopeSequence.Request request;

    @BeforeEach
    void createAnEntry() throws IOException {
        fixture = new CreateScopeFixture(directory);
        references = createNiceMock(ReferencesCreatePort.class);
        reports = createNiceMock(ReportSink.class);
        replay(references, reports);
        planId = fixture.planId();
        entryId = fixture.newEntry(null);
        request = fixture.request(entryId, fixture.status(planId, fixture.createdAt(),
                CreateScopeFixture.RUNNING_PHASE, null), null).build();
    }

    private CreateScopeSequence sequence(EntryChatEndPort chatEnd) {
        return new CreateScopeSequence(fixture.stores(CreateScopeFixture.refsIn(new HashMap<>()), references,
                reports, chatEnd));
    }

    @Test
    @DisplayName("asks the port for the entry with the event creation before anything is written")
    void portIsAskedBeforeTheFirstWrite() {
        EntryChatEndPort port = createMock(EntryChatEndPort.class);
        expect(port.end(new EndRequest(entryId, Event.CREATION))).andAnswer(() -> {
            assertTrue(fixture.entries.read(entryId).isPresent(), "the entry should still be whole when asked");
            assertFalse(Files.exists(fixture.planDirectory(planId)), "no plan should be written when asked");
            return new EndResult.Ended(1);
        }).once();
        replay(port);

        var outcome = sequence(port).run(request);

        verify(port);
        var created = assertInstanceOf(Created.class, outcome, "the plan should be created");
        assertAll(
                () -> assertFalse(created.entryKept(), "the entry should not be kept"),
                () -> assertTrue(fixture.entries.read(entryId).isEmpty(), "the entry should be deleted"));
    }

    @Test
    @DisplayName("an open chat with a running turn is ended first: the transcript moves complete, the entry goes")
    void openChatIsEndedAndItsTranscriptMovesComplete() throws IOException {
        var root = fixture.workspace.pathBase();
        var subject = new ChatSubject.StartPlan(entryId.value());
        var chats = new ChatRecordStore(root);
        var transcripts = new ChatTranscriptStore(root);
        var open = chats.open(subject.recordSubject(), subject.recordScope(), REFINE);
        transcripts.recordMessage(open.chatId(), open.subject(), open.scope(),
                Generators.letterStrings(5, 40).next(), null);
        transcripts.startReply(open.chatId(), open.subject(), open.scope(), false);
        LiveChats live = createMock(LiveChats.class);
        expect(live.reply(open.chatId())).andReturn(Optional.empty()).once();
        live.dropProposal(open.chatId());
        expectLastCall().once();
        replay(live);

        var outcome = sequence(new EntryChatEnd(root, live)).run(request);

        verify(live);
        var created = assertInstanceOf(Created.class, outcome, "the plan should be created");
        var planChat = fixture.planDirectory(planId).resolve("chat");
        var movedRecord = planChat.resolve(ChatRecordStore.recordFileName(subject.recordSubject()));
        var movedTranscript = planChat.resolve(ChatTranscriptLocation.transcriptFileName(open.chatId()));
        assertAll(
                () -> assertFalse(created.entryKept(), "the entry should not be kept for its chat"),
                () -> assertTrue(created.moved().chatFiles() > 0, "the transcript should move with the entry"),
                () -> assertFalse(Files.exists(fixture.entries.chatDirectory(entryId)),
                        "the entry's transcript directory should be gone"),
                () -> assertEquals(ChatRecord.State.ENDED,
                        ChatRecordCodec.read(movedRecord, Files.readAllBytes(movedRecord)).state(),
                        "the moved chat record should be ended"),
                // The status name is the contract of the turn's wire format.
                () -> assertTrue(Files.readString(movedTranscript).contains("\"stopped\""),
                        "the moved transcript should hold the stopped turn"),
                () -> assertFalse(Files.readString(movedTranscript).contains("\"streaming\""),
                        "no turn of the moved transcript should still run"));
    }

    @Test
    @DisplayName("a chat that cannot be ended stops the creation before its first write")
    void refusedEndWritesNothing() throws IOException {
        var reason = Generators.letterStrings(5, 30).next();
        EntryChatEndPort port = createMock(EntryChatEndPort.class);
        expect(port.end(new EndRequest(entryId, Event.CREATION))).andReturn(new EndResult.Refused(reason)).once();
        replay(port);
        var before = CreateScopeFixture.snapshot(fixture.base);
        var sequence = sequence(port);

        var refusal = assertThrows(IllegalStateException.class, () -> sequence.run(request),
                "the creation should stop for the open chat");

        verify(port);
        assertAll(
                () -> assertTrue(refusal.getMessage().contains(reason), "the refusal should carry the reason"),
                () -> assertEquals(before, CreateScopeFixture.snapshot(fixture.base),
                        "no file should change when the chat stays open"));
    }
}
