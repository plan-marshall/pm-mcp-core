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

import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.MessageEvent.Event;
import de.planmarshall.core.store.MessageEvent.Kind;
import de.planmarshall.core.store.MessageEvent.Scope;
import de.planmarshall.core.store.MessageEvent.Sender;
import de.planmarshall.core.store.MessageLog.MessageState;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The epic inbox appends a message and its transitions under the epic lock, reads lock-free, and allocates a distinct
 * identity per message of one sender (the inbox half of PM-WATCH-STORE-32).
 */
@EnableGeneratorController
@DisplayName("Epic inbox")
class EpicInboxTest {

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    @TempDir
    Path base;

    private String epicId;
    private Path ledgerDirectory;
    private LockKey epicLock;
    private RecordingLockManager locks;
    private AuditSink audit;
    private EpicInbox inbox;

    @BeforeEach
    void createInbox() throws Exception {
        var project = "project-" + CoreGenerators.lowerCaseWords(4, 8).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 8).next();
        ledgerDirectory = base.resolve("epics").resolve(epicId);
        Files.createDirectories(ledgerDirectory);
        epicLock = LockKey.epic(base, project, epicId);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture());
        inbox = new EpicInbox(ledgerDirectory, epicLock, locks);
    }

    private static Sender plan() {
        return new Sender(Scope.PLAN, "plan-one");
    }

    @Test
    @DisplayName("a message is appended under the epic lock and folds to pending")
    void appendsUnderTheEpicLock() {
        var event = inbox.appendMessage(audit, AT, plan(), Kind.BLOCKER_REPORT, "The plan is blocked", null, null);

        assertAll("the append",
                () -> assertEquals(List.of(epicLock), locks.acquisitions(), "the append takes the epic lock"),
                () -> assertEquals(ledgerDirectory.resolve("inbox.jsonl"), inbox.store(),
                        "the inbox is the ledger directory's inbox.jsonl"),
                () -> assertEquals(MessageState.PENDING,
                        inbox.fold().message(event.messageId()).orElseThrow().state(), "the message is pending"));
    }

    @Test
    @DisplayName("a transition is appended under the epic lock and folds the state")
    void appendsATransition() {
        var created = inbox.appendMessage(audit, AT, plan(), Kind.BLOCKER_REPORT, "The plan is blocked", null, null);
        locks.reset();
        var claimed = MessageEvent.builder().formatVersion(1).event(Event.CLAIMED).messageId(created.messageId())
                .at(AT).by(epicId).build();

        inbox.appendTransition(audit, claimed);

        assertAll("the transition",
                () -> assertEquals(List.of(epicLock), locks.acquisitions(), "the transition takes the epic lock"),
                () -> assertEquals(MessageState.CLAIMED,
                        inbox.fold().message(created.messageId()).orElseThrow().state(), "the message is claimed"));
    }

    @Test
    @DisplayName("the read takes no lock")
    void readsLockFree() {
        inbox.appendMessage(audit, AT, plan(), Kind.ADVISORY, "A message", null, null);
        locks.reset();

        var fold = inbox.fold();

        assertAll("the lock-free read",
                () -> assertEquals(1, fold.messages().size(), "the message is read from the log"),
                () -> assertTrue(locks.acquisitions().isEmpty(), "no lock is taken for the read"));
    }

    @Test
    @DisplayName("two messages of one sender take distinct identities")
    void distinctIdentities() {
        var first = inbox.appendMessage(audit, AT, plan(), Kind.BLOCKER_REPORT, "The first", null, null);
        var second = inbox.appendMessage(audit, AT, plan(), Kind.PROCESS_FINDING, "The second", null, null);

        assertAll("the identities",
                () -> assertNotEquals(first.messageId(), second.messageId(), "the two messages differ"),
                () -> assertEquals(2, inbox.fold().messages().size(), "both messages are in the log"));
    }

    @Test
    @DisplayName("a key that is not the epic's is refused")
    void refusesAnotherKey() {
        var planLock = LockKey.plan(base, "project-" + CoreGenerators.lowerCaseWords(4, 8).next(), "plan-one");

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new EpicInbox(ledgerDirectory, planLock, locks), "a plan key is not the inbox's");

        assertTrue(refusal.getMessage().contains("epic lock"), "the refusal names the epic lock");
    }
}
