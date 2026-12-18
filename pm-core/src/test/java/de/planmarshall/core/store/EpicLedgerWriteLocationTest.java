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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The write-location guard of PM-WATCH-FS-4: after the switch to the shared epic worktree a write through every
 * in-repository epic-ledger store lands inside the worktree and none in the primary checkout's
 * {@code .marshall/epics/}.
 */
@EnableGeneratorController
@DisplayName("Epic ledger write location")
class EpicLedgerWriteLocationTest {

    @TempDir
    Path temp;

    private String projectId;
    private String epicId;
    private String planId;
    private Path primary;
    private Path worktree;
    private Instant now;
    private RecordingLockManager locks;
    private LockKey epicLock;
    private AuditSink auditSink;
    private Path ledger;

    @BeforeEach
    void switchToTheWorktree() throws IOException {
        projectId = "project-" + CoreGenerators.lowerCaseWords(4, 12).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(4, 12).next();
        planId = "plan-" + CoreGenerators.lowerCaseWords(4, 12).next();
        primary = temp.resolve("primary");
        worktree = primary.resolve(".marshall/local/worktrees/_epics");
        Files.createDirectories(worktree);
        now = Instant.parse("2026-12-18T12:00:00Z");
        locks = new RecordingLockManager();
        epicLock = LockKey.epic(temp.resolve("base"), projectId, epicId);
        auditSink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        ledger = new EpicLedgerResolver(worktree).ledgerDirectory(epicId);
    }

    private static EpicHeader header(String epicId, Instant at) {
        return EpicHeader.builder()
                .formatVersion(EpicHeader.FORMAT_VERSION)
                .epicId(epicId)
                .title(Generators.letterStrings(3, 30).next())
                .createdAt(at)
                .sources(List.of())
                .workstreams(List.of())
                .parallelizationScope(1)
                .autoStart(false)
                .overlapMaxFiles(0)
                .lifecycle(EpicHeader.Lifecycle.DECOMPOSING)
                .build();
    }

    @Test
    @DisplayName("every in-repository ledger store writes inside the worktree and none in the primary checkout")
    void everyLedgerStoreWritesInsideTheWorktree() throws Exception {
        new EpicHeaderStore(ledger, epicLock, locks).create(header(epicId, now));
        var queueRow = new EpicQueueStore(ledger, epicLock, locks)
                .create(position -> CoreGenerators.epicQueueRows().next().withPosition(position, now));
        new EpicInbox(ledger, epicLock, locks).appendMessage(auditSink, now,
                new MessageEvent.Sender(MessageEvent.Scope.EPIC, epicId), MessageEvent.Kind.PROCESS_FINDING,
                Generators.letterStrings(5, 30).next(), Generators.letterStrings(5, 60).next(), null);
        new EpicRegisterStore(ledger, epicLock, locks).open(Register.FINDINGS,
                Generators.letterStrings(10, 40).next(), List.of(Generators.letterStrings(4, 20).next()),
                new Origin(OriginKind.OBSERVATION, null), null, now, auditSink);
        new LandingStore(ledger, epicLock, locks).append(auditSink,
                new LandingRecord(LandingRecord.FORMAT_VERSION, planId,
                        CoreGenerators.landingEnvelopes(planId).next()));

        var expected = worktree.toRealPath().resolve(".marshall/epics").resolve(epicId);
        var primaryEpics = primary.resolve(".marshall/epics");
        assertAll("the ledger write locations",
                () -> assertTrue(Files.exists(expected.resolve("epic.json")), "the header lands in the worktree"),
                () -> assertTrue(Files.exists(expected.resolve("queue").resolve(queueRow.planId() + ".json")),
                        "the queue row lands in the worktree"),
                () -> assertTrue(Files.exists(expected.resolve("inbox.jsonl")), "the inbox lands in the worktree"),
                () -> assertTrue(Files.exists(expected.resolve("register.jsonl")),
                        "the register lands in the worktree"),
                () -> assertTrue(Files.exists(expected.resolve("landings.jsonl")),
                        "the landing store lands in the worktree"),
                () -> assertFalse(Files.exists(primaryEpics), "the primary checkout holds no ledger write"));
    }
}
