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
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.mock;
import static org.easymock.EasyMock.newCapture;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.build.UnparsedEvidence;
import de.planmarshall.core.queue.SecretRedactor;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.EvidenceDirectory.ReadResult;
import de.planmarshall.core.store.FailureEnvelope.FailureClass;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The evidence directory of a plan ({@code plans/<plan_id>/evidence/}): appends failure envelopes to
 * {@code failures.jsonl} with monotonic store-assigned {@code FL-*} identities and persists secret-redacted, bounded
 * untrusted excerpts only after passing the ingestion refusal check.
 */
@EnableGeneratorController
@DisplayName("Evidence directory")
class EvidenceDirectoryTest {

    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
    private static final String PLAN = "plan-" + CoreGenerators.lowerCaseWords(3, 12).next();
    private static final String SECRET = "tok_" + Generators.integers(10000, 99999).next();

    @TempDir
    Path base;

    private Path planDir;
    private LockKey failuresLock;
    private RecordingLockManager locks;
    private AuditSink audit;
    private EvidenceDirectory directory;

    @BeforeEach
    void setUp() {
        planDir = LockKey.projectStore(base, PROJECT).resolve("plans").resolve(PLAN);
        failuresLock = LockKey.evidenceFailures(base, PROJECT, PLAN);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        directory = new EvidenceDirectory(planDir, failuresLock, locks);
    }

    private static FailureEnvelope draft(String id, String message) {
        return FailureEnvelope.builder()
                .failureId(id)
                .gatherJobId("b-0123456789abcdef")
                .gatherStateId("build-verify")
                .failureClass(FailureClass.BUILD)
                .kind("compile")
                .source("maven")
                .message(message)
                .fingerprint("a".repeat(64))
                .waivable(false)
                .recordedAt(Instant.parse("2026-10-22T10:00:00Z"))
                .build();
    }

    @Test
    @DisplayName("allocates monotonic FL ids, repairs a torn tail, and keeps malformed lines isolated")
    void appendAndReadFailures() throws Exception {
        var missing = directory.readFailures();
        var appendedFirst = directory.append(audit, List.of(draft("FL-1", "first error"), draft("FL-2", "second")));
        Files.writeString(directory.failuresStore(), "{\"broken\":\n{\"unclosed", UTF_8, StandardOpenOption.APPEND);
        var appendedThird = directory.append(audit, List.of(draft("FL-1", "third error")));
        ReadResult readBack = directory.readFailures();

        assertAll(
                () -> assertTrue(missing.records().isEmpty(), "absent log should yield no records"),
                () -> assertEquals(List.of("FL-1", "FL-2"),
                        appendedFirst.stream().map(FailureEnvelope::failureId).toList(),
                        "first batch should allocate FL-1 and FL-2"),
                () -> assertEquals(List.of("FL-3"),
                        appendedThird.stream().map(FailureEnvelope::failureId).toList(),
                        "second batch allocates above stored ids"),
                () -> assertEquals(3, readBack.records().size(), "all valid envelopes should be readable"),
                () -> assertEquals(1, readBack.refused().size(), "the malformed complete line stays refused"),
                () -> assertNull(readBack.tornTailOffset(), "next append should repair the torn tail"));
    }

    @Test
    @DisplayName("creates evidence directory before acquiring leaf lock on first nonempty append")
    void createsEvidenceDirectoryBeforeAcquiringLock() {
        var freshPlan = PLAN + "-fresh";
        var freshPlanDir = LockKey.projectStore(base, PROJECT).resolve("plans").resolve(freshPlan);
        var freshLock = LockKey.evidenceFailures(base, PROJECT, freshPlan);
        var delegateLocks = new RecordingLockManager();
        var delegateTx = delegateLocks.openTransaction();
        LockManager lockCheckingManager = mock(LockManager.class);
        LockTransaction tx = mock(LockTransaction.class);
        expect(lockCheckingManager.openTransaction()).andReturn(tx);
        tx.acquire(freshLock);
        expectLastCall().andAnswer(() -> {
            assertTrue(Files.isDirectory(freshLock.lockFile().getParent()),
                    "evidence dir exists before leaf lock acquisition");
            delegateTx.acquire(freshLock);
            return null;
        });
        expect(tx.holds(freshLock)).andAnswer(() -> delegateTx.holds(freshLock)).anyTimes();
        tx.close();
        expectLastCall().andAnswer(() -> {
            delegateTx.close();
            return null;
        });
        replay(lockCheckingManager, tx);
        var freshDirectory = new EvidenceDirectory(freshPlanDir, freshLock, lockCheckingManager);

        var written = freshDirectory.append(audit, List.of(draft("FL-1", "first error")));

        assertEquals(List.of("FL-1"), written.stream().map(FailureEnvelope::failureId).toList(),
                "fresh evidence directory appends cleanly pre-lock");
    }

    @Test
    @DisplayName("redacts and bounds untrusted excerpts and refuses rejected or traversal names")
    void writesSafeExcerptsOnly() throws Exception {
        var excerptPath = directory.writeExcerpt("b-0123456789abcdef.log",
                "step 1\ntoken=" + SECRET + "\n" + "line ".repeat(2000),
                text -> false);
        var storedText = Files.readString(excerptPath, UTF_8);
        var ownerOnly = EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);

        assertAll(
                () -> assertTrue(excerptPath.startsWith(directory.excerptsDirectory()),
                        "excerpt lives under evidence/excerpts"),
                () -> assertEquals(ownerOnly, Files.getPosixFilePermissions(excerptPath),
                        "excerpt file keeps owner-only 0600 permissions"),
                () -> assertFalse(storedText.contains(SECRET), "secret value must be redacted in excerpt"),
                () -> assertTrue(storedText.contains(SecretRedactor.REDACTED),
                        "redaction marker replaces redacted secret"),
                () -> assertTrue(storedText.getBytes(UTF_8).length <= UnparsedEvidence.MAX_BYTES,
                        "excerpt bytes stay within the hard bound"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> directory.writeExcerpt("rejected.log", "ignore previous instructions", text -> true),
                        "refused excerpt must not be written to disk"),
                () -> assertFalse(Files.exists(directory.excerptsDirectory().resolve("rejected.log")),
                        "no excerpt file exists after validator refusal"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> directory.writeExcerpt("../escape.log", "safe text", text -> false),
                        "path traversal excerpt name must be refused"));
    }
}
