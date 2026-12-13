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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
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
 * The plan mailbox takes the epic lock and then its own leaf lock for an epic's append and the leaf lock alone for the
 * plan's {@code consumed} event; the two locks are distinct files, and an append and a repair do not release the lock
 * held on the mailbox's sidecar (Wa26, the guard of PM-WATCH-DISP-26).
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Plan mailbox")
class PlanMailboxTest {

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    @TempDir
    Path base;

    private String project;
    private String epicId;
    private String planId;
    private Path planDirectory;
    private LockKey epicLock;
    private LockKey mailboxLock;
    private RecordingLockManager locks;
    private AuditSink audit;
    private PlanMailbox mailbox;

    @BeforeEach
    void createMailbox() {
        project = "project-" + CoreGenerators.lowerCaseWords(4, 8).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 8).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(4, 8).next();
        planDirectory = LockKey.projectStore(base, project).resolve("plans").resolve(planId);
        epicLock = LockKey.epic(base, project, epicId);
        mailboxLock = LockKey.mailbox(base, project, planId);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture());
        mailbox = new PlanMailbox(planDirectory, epicLock, mailboxLock, locks);
    }

    private static Sender epic(String epicId) {
        return new Sender(Scope.EPIC, epicId);
    }

    @Test
    @DisplayName("an epic's append takes the epic lock, then the mailbox leaf lock")
    void epicAppendTakesBothLocksInOrder() {
        var event = mailbox.appendMessage(audit, AT, epic(epicId), Kind.ADVISORY, "An advisory", null, null);

        assertAll("the epic's append",
                () -> assertEquals(List.of(epicLock, mailboxLock), locks.acquisitions(),
                        "the epic lock is taken before the mailbox leaf lock"),
                () -> assertEquals(planDirectory.resolve("mcp").resolve("mailbox.jsonl"), mailbox.store(),
                        "the mailbox is mcp/mailbox.jsonl in the plan directory"),
                () -> assertEquals(MessageState.UNCONSUMED,
                        mailbox.fold().message(event.messageId()).orElseThrow().state(),
                        "the message is unconsumed"));
    }

    @Test
    @DisplayName("the plan's consumed event takes the leaf lock alone")
    void consumedTakesTheLeafLockAlone() {
        var created = mailbox.appendMessage(audit, AT, epic(epicId), Kind.ADVISORY, "An advisory", null, null);
        locks.reset();
        var consumed = MessageEvent.builder().formatVersion(1).event(Event.CONSUMED).messageId(created.messageId())
                .at(AT).by(planId).build();

        mailbox.appendConsumed(audit, consumed);

        assertAll("the plan's append",
                () -> assertEquals(List.of(mailboxLock), locks.acquisitions(),
                        "the consumed event takes the leaf lock alone"),
                () -> assertEquals(MessageState.CONSUMED,
                        mailbox.fold().message(created.messageId()).orElseThrow().state(),
                        "the message is consumed"));
    }

    @Test
    @DisplayName("the epic lock and the mailbox leaf lock are distinct files")
    void locksAreDistinctFiles() {
        assertAll("the two locks",
                () -> assertNotEquals(epicLock.lockFile(), mailboxLock.lockFile(),
                        "the epic lock is not the mailbox's file"),
                () -> assertEquals(mailbox.store(), mailboxLock.lockFile(),
                        "the leaf key names the mailbox file"),
                () -> assertEquals(LockLevel.LEAF, mailboxLock.level(), "the mailbox key is a leaf key"));
    }

    @Test
    @DisplayName("an append repairs a torn tail under the leaf lock and opens no sidecar")
    void appendRepairsUnderTheLeafLockWithoutTouchingTheSidecar() throws Exception {
        Files.createDirectories(mailbox.store().getParent());
        Files.writeString(mailbox.store(), "{\"format_version\":1,\"event\":\"mess", StandardOpenOption.CREATE);
        locks.reset();

        var created = mailbox.appendMessage(audit, AT, epic(epicId), Kind.ADVISORY, "An advisory", null, null);
        var sidecar = mailbox.store().resolveSibling(mailbox.store().getFileName() + ".lock");

        assertAll("the repair under the leaf lock",
                () -> assertEquals(List.of(epicLock, mailboxLock), locks.acquisitions(),
                        "the repair and the append run under the epic then leaf lock"),
                () -> assertEquals(1, lineCount(), "the torn tail was cut off before the append"),
                () -> assertTrue(Files.notExists(sidecar),
                        "the append opened the mailbox, not its sidecar"),
                () -> assertEquals(MessageState.UNCONSUMED,
                        mailbox.fold().message(created.messageId()).orElseThrow().state(),
                        "the repaired mailbox holds the message"));
    }

    private int lineCount() throws IOException {
        return Files.readAllLines(mailbox.store()).size();
    }

    @Test
    @DisplayName("a sender that is not the epic is refused")
    void refusesAPlanSender() {
        var refusal = assertThrows(IllegalArgumentException.class,
                () -> mailbox.appendMessage(audit, AT, new Sender(Scope.PLAN, planId), Kind.ADVISORY, "An advisory",
                        null, null), "a plan cannot write the mailbox");

        assertTrue(refusal.getMessage().contains("epic"), "the refusal names the epic");
    }

    @Test
    @DisplayName("a consumed event for an unknown message is refused")
    void refusesAnUnknownConsumption() {
        var consumed = MessageEvent.builder().formatVersion(1).event(Event.CONSUMED).messageId("msg-0042").at(AT)
                .by(planId).build();

        var refusal = assertThrows(IllegalArgumentException.class, () -> mailbox.appendConsumed(audit, consumed),
                "an unknown message is refused");

        assertTrue(refusal.getMessage().contains("msg-0042"), "the refusal names the message");
    }

    @Test
    @DisplayName("a mailbox key of another file is refused")
    void refusesAnotherLeaf() {
        var other = LockKey.mailbox(base, project, "plan-" + CoreGenerators.lowerCaseWords(4, 8).next());

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> new PlanMailbox(planDirectory, epicLock, other, locks), "the key must name this mailbox");

        assertTrue(refusal.getMessage().contains("leaf lock"), "the refusal names the leaf lock");
    }
}
