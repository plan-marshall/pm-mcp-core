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
import static org.junit.jupiter.api.Assertions.assertThrows;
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
 * The write-location guard of the shared epic worktree: after the switch to the worktree resolution seam a write
 * through every in-repository epic-ledger store lands inside the worktree and none in the primary checkout's
 * {@code .marshall/epics/}. The matched control hands the stores the primary checkout's ledger directory directly
 * (the pre-switch layout) and shows they write there.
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
        ledger = new EpicLedgerResolver(worktree).ensureLedgerDirectory(epicId);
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

    private String writeEveryLedgerStore(Path target) {
        new EpicHeaderStore(target, epicLock, locks).create(header(epicId, now));
        var queueRow = new EpicQueueStore(target, epicLock, locks)
                .create(position -> CoreGenerators.epicQueueRows().next().withPosition(position, now));
        new EpicInbox(target, epicLock, locks).appendMessage(auditSink, now,
                new MessageEvent.Sender(MessageEvent.Scope.EPIC, epicId), MessageEvent.Kind.PROCESS_FINDING,
                Generators.letterStrings(5, 30).next(), Generators.letterStrings(5, 60).next(), null);
        new EpicRegisterStore(target, epicLock, locks).open(Register.FINDINGS,
                Generators.letterStrings(10, 40).next(), List.of(Generators.letterStrings(4, 20).next()),
                new Origin(OriginKind.OBSERVATION, null), null, now, auditSink);
        new LandingStore(target, epicLock, locks).append(auditSink,
                new LandingRecord(LandingRecord.FORMAT_VERSION, planId,
                        CoreGenerators.landingEnvelopes(planId).next()));
        return queueRow.planId();
    }

    @Test
    @DisplayName("every in-repository ledger store writes inside the worktree and none in the primary checkout")
    void everyLedgerStoreWritesInsideTheWorktree() throws Exception {
        var writtenPlanId = writeEveryLedgerStore(ledger);

        var expected = worktree.toRealPath().resolve(".marshall/epics").resolve(epicId);
        var primaryEpics = primary.resolve(".marshall/epics");
        assertAll("the ledger write locations",
                () -> assertTrue(Files.exists(expected.resolve("epic.json")), "the header lands in the worktree"),
                () -> assertTrue(Files.exists(expected.resolve("queue").resolve(writtenPlanId + ".json")),
                        "the queue row lands in the worktree"),
                () -> assertTrue(Files.exists(expected.resolve("inbox.jsonl")), "the inbox lands in the worktree"),
                () -> assertTrue(Files.exists(expected.resolve("register.jsonl")),
                        "the register lands in the worktree"),
                () -> assertTrue(Files.exists(expected.resolve("landings.jsonl")),
                        "the landing store lands in the worktree"),
                () -> assertFalse(Files.exists(primaryEpics), "the primary checkout holds no ledger write"));
    }

    @Test
    @DisplayName("the pre-switch layout handed the primary ledger directory writes there")
    void preSwitchLayoutWritesInPrimaryCheckout() throws Exception {
        var primaryLedger = primary.resolve(".marshall/epics").resolve(epicId);
        Files.createDirectories(primaryLedger);
        var writtenPlanId = writeEveryLedgerStore(primaryLedger);

        var primaryEpics = primary.resolve(".marshall/epics").resolve(epicId);
        var worktreeEpics = worktree.resolve(".marshall/epics").resolve(epicId);
        assertAll("the pre-switch control",
                () -> assertTrue(Files.exists(primaryEpics.resolve("epic.json")),
                        "the header control writes in the primary checkout"),
                () -> assertTrue(Files.exists(primaryEpics.resolve("queue").resolve(writtenPlanId + ".json")),
                        "the queue row control writes in the primary checkout"),
                () -> assertTrue(Files.exists(primaryEpics.resolve("inbox.jsonl")),
                        "the inbox control writes in the primary checkout"),
                () -> assertTrue(Files.exists(primaryEpics.resolve("register.jsonl")),
                        "the register control writes in the primary checkout"),
                () -> assertTrue(Files.exists(primaryEpics.resolve("landings.jsonl")),
                        "the landing control writes in the primary checkout"),
                () -> assertFalse(Files.exists(worktreeEpics.resolve("epic.json")),
                        "the pre-switch control writes no file in the worktree"));
    }

    @Test
    @DisplayName("the resolver refuses the primary checkout and accepts only the shared epic worktree")
    void resolverRefusesPrimaryCheckout() {
        var plainCheckout = temp.resolve("plain-checkout");
        var primaryRefusal = assertThrows(IllegalArgumentException.class, () -> new EpicLedgerResolver(primary),
                "the primary checkout is never handed to the resolver");
        var plainRefusal = assertThrows(IllegalArgumentException.class, () -> new EpicLedgerResolver(plainCheckout),
                "a plain checkout root is refused");

        assertAll("the resolver location guard",
                () -> assertTrue(primaryRefusal.getMessage().contains("shared epic worktree"),
                        "the primary checkout refusal names the worktree rule"),
                () -> assertTrue(plainRefusal.getMessage().contains("shared epic worktree"),
                        "the plain checkout refusal names the worktree rule"));
    }
}
