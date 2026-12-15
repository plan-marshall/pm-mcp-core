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
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.findings.Finding;
import de.planmarshall.core.findings.FindingCodec;
import de.planmarshall.core.findings.FindingStatus;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The findings ledger appends the full record with a new {@code updated_at} through the scope transaction, reads the
 * last readable line as the current record, falls back to the previous readable line when the last one is unreadable,
 * keeps every line as history, never writes a document the strict codec refuses, and refuses an archived plan without
 * recreating its active directory.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Finding ledger")
class FindingLedgerTest {

    // The clock of the scope transactions is a fixture; the test only needs a fixed instant.
    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");

    @TempDir
    Path base;

    private RecordingLockManager locks;
    private AuditSink audit;
    private Clock clock;
    private ProjectStore store;
    private JournalScope scope;
    private FindingLedger ledger;
    private String projectId;
    private String planId;

    @BeforeEach
    void createLedger() throws Exception {
        projectId = "project-" + CoreGenerators.lowerCaseWords(3, 6).next();
        planId = "cl-test-" + CoreGenerators.lowerCaseWords(3, 6).next();
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        clock = Clock.fixed(NOW, ZoneOffset.UTC);
        store = new ProjectStore(base, projectId);
        PlanArchiveFixtures.writeStatus(store, planId, "phase-5-execute", null);
        scope = store.planScope(planId);
        ledger = new FindingLedger(scope);
    }

    private static Instant at(long seconds) {
        return Instant.ofEpochSecond(1_700_000_000L + seconds);
    }

    private Finding append(Finding finding, Instant updatedAt) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, scope, audit, clock);
            var written = ledger.append(scopeTransaction, finding, updatedAt);
            scopeTransaction.commit();
            return written;
        }
    }

    @Test
    @DisplayName("an appended record is the current record with the new updated_at and the sidecar covers the ledger")
    void appendStampsUpdatedAtAndReadsCurrent() throws Exception {
        var finding = CoreGenerators.findings().next().toBuilder().updatedAt(null).build();

        var written = append(finding, at(1));

        assertAll(
                () -> assertEquals(at(1), written.updatedAt(), "the append stamps the new updated_at"),
                () -> assertEquals(written, ledger.current(finding.findingId()).orElseThrow(),
                        "the appended record is the current record"),
                () -> assertEquals(finding.toBuilder().updatedAt(at(1)).build(), written,
                        "every other member is carried into the ledger"),
                () -> assertEquals(Optional.of(StoreDigest.of(Files.readAllBytes(ledger.store()))),
                        DigestSidecar.load(scope.sidecarFile()).digest(ledger.storePath()),
                        "the scope sidecar covers the ledger"),
                () -> assertFalse(Files.exists(scope.journalFile()), "the transaction journal is closed"));
    }

    @Test
    @DisplayName("the last readable line is current and the history keeps every version")
    void historyKeepsEveryVersion() {
        var first = append(CoreGenerators.findings().next(), at(1));
        var changed = first.toBuilder().status(FindingStatus.RESOLVED).build();
        var second = append(changed, at(2));

        assertAll(
                () -> assertEquals(second, ledger.current(first.findingId()).orElseThrow(),
                        "the last version is current"),
                () -> assertEquals(List.of(first, second), ledger.history(first.findingId()),
                        "the history keeps every version in order"),
                () -> assertEquals(List.of(first, second), ledger.all(),
                        "all records are the ledger lines in order"));
    }

    @Test
    @DisplayName("an unreadable last line falls back to the previous readable record")
    void unreadableLastLineFallsBack() throws Exception {
        var finding = CoreGenerators.findings().next();
        var first = append(finding, at(1));
        var second = append(finding.toBuilder().status(FindingStatus.RESOLVED).build(), at(2));
        appendRaw("{\"format_version\":1,\"finding_id\":\"" + finding.findingId() + "\"");

        assertAll(
                () -> assertEquals(second, ledger.current(finding.findingId()).orElseThrow(),
                        "the previous readable record is current"),
                () -> assertEquals(List.of(first, second), ledger.history(finding.findingId()),
                        "the unreadable line is no history record"));
    }

    @Test
    @DisplayName("a record the strict codec refuses is not written")
    void refusedRecordIsNotWritten() {
        appendRaw(new String(FindingCodec.write(CoreGenerators.findings().next()), UTF_8));
        var before = lines();
        var refused = "{\"format_version\":1,\"unknown\":true}".getBytes(UTF_8);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, scope, audit, clock);
            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> ledger.appendDocument(scopeTransaction, refused),
                    "the codec refuses the document before the append");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("refused"), "the refusal names the codec"),
                    () -> assertEquals(before, lines(), "nothing was written to the ledger"));
        }
    }

    @Test
    @DisplayName("an archived plan is refused and its active directory is not recreated")
    void archivedPlanIsRefused() throws Exception {
        var archivedPlanId = "arch-" + CoreGenerators.lowerCaseWords(3, 6).next();
        PlanArchiveFixtures.writeStatus(store, archivedPlanId, "completed", "merged");
        var archivedScope = store.planScope(archivedPlanId);
        var archivedLedger = new FindingLedger(archivedScope);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(archivedScope.lockKey());
            assertInstanceOf(PlanArchive.Archived.class, PlanArchive.archive(transaction, store, archivedPlanId), "the ended plan is archived");
        }
        var finding = CoreGenerators.findings().next();
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(archivedScope.lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, archivedScope, audit, clock);
            var refusal = assertThrows(IllegalStateException.class,
                    () -> archivedLedger.append(scopeTransaction, finding, at(1)),
                    "an append to an archived plan is refused");

            assertAll(
                    () -> assertTrue(refusal.getMessage().contains("ended"),
                            "the refusal names the ended plan"),
                    () -> assertFalse(Files.exists(archivedScope.pathBase()),
                            "the active plan directory is not recreated"));
        }
    }

    @Test
    @DisplayName("the ledger lies at the scope's findings.jsonl location")
    void ledgerLocationIsTheScopesFindingsFile() {
        var planLedger = new FindingLedger(store.planScope(planId));
        var workspaceLedger = new FindingLedger(JournalScope.workspace(base, projectId));

        assertAll(
                () -> assertEquals(base.resolve("projects").resolve(projectId).resolve("plans").resolve(planId)
                                .resolve("findings.jsonl").toAbsolutePath().normalize(), planLedger.store(),
                        "the plan ledger is the plan's findings.jsonl"),
                () -> assertEquals(base.resolve("projects").resolve(projectId).resolve("workspace")
                                .resolve("findings.jsonl").toAbsolutePath().normalize(), workspaceLedger.store(),
                        "the workspace ledger is the workspace's findings.jsonl"));
    }

    private void appendRaw(String line) {
        try {
            Files.createDirectories(ledger.store().getParent());
            Files.write(ledger.store(), (line + "\n").getBytes(UTF_8), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private long lines() {
        try {
            if (Files.notExists(ledger.store())) {
                return 0;
            }
            return Files.readAllLines(ledger.store()).size();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
