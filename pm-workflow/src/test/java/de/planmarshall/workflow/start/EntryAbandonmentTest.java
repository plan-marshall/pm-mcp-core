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
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.spi.EntryChatEndPort;
import de.planmarshall.core.spi.EntryChatEndPort.EndRequest;
import de.planmarshall.core.spi.EntryChatEndPort.EndResult;
import de.planmarshall.core.spi.EntryChatEndPort.Event;
import de.planmarshall.core.store.ChatRecordStore;
import de.planmarshall.core.store.ChatTranscriptStore;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.workflow.chat.ChatSubject;
import de.planmarshall.workflow.start.EntryAbandonment.Deleted;
import de.planmarshall.workflow.start.EntryAbandonment.Kept;

/**
 * The abandonment of a pending entry (PM-WF-24): the entry's chat is ended first through the port, and the transcript
 * goes with the deleted entry.
 */
@EnableGeneratorController
@DisplayName("The abandonment of a pending entry")
class EntryAbandonmentTest {

    // The role name is the contract: the planning role a plan's start routes to.
    private static final String REFINE = "refine";

    @TempDir
    Path directory;

    private CreateScopeFixture fixture;
    private EntryId entryId;
    private Path transcript;

    @BeforeEach
    void createAnEntryWithATranscript() throws IOException {
        fixture = new CreateScopeFixture(directory);
        entryId = fixture.newEntry(null);
        var root = fixture.workspace.pathBase();
        var subject = new ChatSubject.StartPlan(entryId.value());
        var open = new ChatRecordStore(root).open(subject.recordSubject(), subject.recordScope(), REFINE);
        var transcripts = new ChatTranscriptStore(root);
        transcripts.recordMessage(open.chatId(), open.subject(), open.scope(),
                Generators.letterStrings(5, 40).next(), null);
        transcript = transcripts.transcriptPath(open.chatId(), open.subject(), open.scope());
    }

    private EntryAbandonment abandonment(EntryChatEndPort port) {
        return new EntryAbandonment(fixture.workspace, fixture.locks, fixture.audit, fixture.clock, port);
    }

    @Test
    @DisplayName("ends the entry's chat first, then deletes the entry with its sources and its transcript")
    void endsTheChatThenDeletesTheEntry() {
        EntryChatEndPort port = createMock(EntryChatEndPort.class);
        expect(port.end(new EndRequest(entryId, Event.ABANDONMENT))).andAnswer(() -> {
            assertTrue(fixture.entries.read(entryId).isPresent(), "the entry should still be whole when asked");
            assertTrue(Files.isRegularFile(transcript), "the transcript should still be there when asked");
            return new EndResult.Ended(1);
        }).once();
        expect(port.end(new EndRequest(entryId, Event.ABANDONMENT))).andReturn(new EndResult.Ended(0)).once();
        replay(port);

        var outcome = abandonment(port).abandon(entryId);

        verify(port);
        assertAll(
                () -> assertEquals(new Deleted(true), outcome, "the entry should be deleted"),
                () -> assertTrue(fixture.entries.read(entryId).isEmpty(), "the entry's record should be gone"),
                () -> assertFalse(Files.exists(transcript), "the transcript should go with the entry"),
                () -> assertFalse(Files.exists(fixture.entries.entryDirectory(entryId)),
                        "the entry's directory should be gone"));
    }

    @Test
    @DisplayName("keeps the entry whole with its transcript when the chat cannot be ended")
    void keepsTheEntryWhenTheChatStaysOpen() throws Exception {
        var reason = Generators.letterStrings(5, 30).next();
        EntryChatEndPort port = createMock(EntryChatEndPort.class);
        expect(port.end(new EndRequest(entryId, Event.ABANDONMENT))).andReturn(new EndResult.Refused(reason)).once();
        replay(port);
        var before = CreateScopeFixture.snapshot(fixture.base);

        var outcome = abandonment(port).abandon(entryId);

        verify(port);
        var kept = assertInstanceOf(Kept.class, outcome, "the entry should be kept");
        assertAll(
                () -> assertEquals(reason, kept.reason(), "the outcome should carry the reason"),
                () -> assertEquals(before, CreateScopeFixture.snapshot(fixture.base), "no file should change"));
    }

    @Test
    @DisplayName("keeps the entry when a chat opened after the first end cannot be ended under the lock")
    void keepsTheEntryWhenAChatOpenedSinceStaysOpen() throws Exception {
        var reason = Generators.letterStrings(5, 30).next();
        EntryChatEndPort port = createMock(EntryChatEndPort.class);
        expect(port.end(new EndRequest(entryId, Event.ABANDONMENT))).andReturn(new EndResult.Ended(1)).once();
        expect(port.end(new EndRequest(entryId, Event.ABANDONMENT))).andReturn(new EndResult.Refused(reason)).once();
        replay(port);
        var before = CreateScopeFixture.snapshot(fixture.base);

        var outcome = abandonment(port).abandon(entryId);

        verify(port);
        assertAll(
                () -> assertEquals(new Kept(reason), outcome, "the entry should be kept with the reason"),
                () -> assertEquals(before, CreateScopeFixture.snapshot(fixture.base), "no file should change"));
    }

    @Test
    @DisplayName("keeps an entry whose record was edited outside a transaction, and deletes nothing of it")
    void keepsAnEntryThatDoesNotVerify() throws Exception {
        var store = fixture.entries.store(entryId);
        Files.write(store, Generators.letterStrings(5, 30).next().getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.APPEND);
        EntryChatEndPort port = createMock(EntryChatEndPort.class);
        expect(port.end(new EndRequest(entryId, Event.ABANDONMENT))).andReturn(new EndResult.Ended(0)).once();
        replay(port);
        var before = CreateScopeFixture.snapshot(fixture.base);

        var outcome = abandonment(port).abandon(entryId);

        verify(port);
        assertAll(
                () -> assertEquals(new Kept(EntryAbandonment.NOT_VERIFIED), outcome, "the entry should be kept"),
                () -> assertEquals(before, CreateScopeFixture.snapshot(fixture.base), "no file should change"));
    }

    @Test
    @DisplayName("an entry that does not exist is answered as not existing")
    void absentEntryIsAnswered() {
        var absent = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        EntryChatEndPort port = createMock(EntryChatEndPort.class);
        expect(port.end(new EndRequest(absent, Event.ABANDONMENT))).andReturn(new EndResult.Ended(0)).times(2);
        replay(port);

        var outcome = abandonment(port).abandon(absent);

        verify(port);
        assertEquals(new Deleted(false), outcome, "an absent entry should be answered as absent");
    }
}
