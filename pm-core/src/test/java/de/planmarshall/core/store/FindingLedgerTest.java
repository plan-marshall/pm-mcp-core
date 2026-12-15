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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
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
 * The findings ledger appends the full record with a new {@code updated_at}, reads the last readable line as the
 * current record, falls back to the previous readable line when the last one is unreadable, keeps every line as
 * history, and never writes a document the strict codec refuses.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Finding ledger")
class FindingLedgerTest {

    @TempDir
    Path base;

    private RecordingLockManager locks;
    private AuditSink audit;
    private FindingLedger ledger;
    private String projectId;
    private String planId;

    @BeforeEach
    void createLedger() {
        projectId = "project-" + CoreGenerators.lowerCaseWords(3, 6).next();
        planId = "cl-test-" + CoreGenerators.lowerCaseWords(3, 6).next();
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture());
        ledger = FindingLedger.ofPlan(base, projectId, planId, locks);
    }

    private static Instant at(long seconds) {
        return Instant.ofEpochSecond(1_700_000_000L + seconds);
    }

    @Test
    @DisplayName("an appended record is the current record with the new updated_at")
    void appendStampsUpdatedAtAndReadsCurrent() {
        var finding = CoreGenerators.findings().next().toBuilder().updatedAt(null).build();

        var written = ledger.append(finding, at(1), audit);

        assertAll(
                () -> assertEquals(at(1), written.updatedAt(), "the append stamps the new updated_at"),
                () -> assertEquals(written, ledger.current(finding.findingId()).orElseThrow(),
                        "the appended record is the current record"),
                () -> assertEquals(finding.toBuilder().updatedAt(at(1)).build(), written,
                        "every other member is carried into the ledger"));
    }

    @Test
    @DisplayName("the last readable line is current and the history keeps every version")
    void historyKeepsEveryVersion() {
        var first = ledger.append(CoreGenerators.findings().next(), at(1), audit);
        var changed = first.toBuilder().status(FindingStatus.RESOLVED).build();
        var second = ledger.append(changed, at(2), audit);

        assertAll(
                () -> assertEquals(second, ledger.current(first.findingId()).orElseThrow(),
                        "the last version is current"),
                () -> assertEquals(java.util.List.of(first, second), ledger.history(first.findingId()),
                        "the history keeps every version in order"),
                () -> assertEquals(java.util.List.of(first, second), ledger.all(),
                        "all records are the ledger lines in order"));
    }

    @Test
    @DisplayName("an unreadable last line falls back to the previous readable record")
    void unreadableLastLineFallsBack() throws IOException {
        var finding = CoreGenerators.findings().next();
        var first = ledger.append(finding, at(1), audit);
        var second = ledger.append(finding.toBuilder().status(FindingStatus.RESOLVED).build(), at(2), audit);
        appendRaw("{\"format_version\":1,\"finding_id\":\"" + finding.findingId() + "\"");

        assertAll(
                () -> assertEquals(second, ledger.current(finding.findingId()).orElseThrow(),
                        "the previous readable record is current"),
                () -> assertEquals(java.util.List.of(first, second), ledger.history(finding.findingId()),
                        "the unreadable line is no history record"));
    }

    @Test
    @DisplayName("a record the strict codec refuses is not written")
    void refusedRecordIsNotWritten() {
        appendRaw(new String(FindingCodec.write(CoreGenerators.findings().next()), UTF_8));
        var before = lines();
        var refused = "{\"format_version\":1,\"unknown\":true}".getBytes(UTF_8);

        var refusal = assertThrows(IllegalArgumentException.class, () -> ledger.appendDocument(refused, audit),
                "the codec refuses the document before the append");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("refused"), "the refusal names the codec"),
                () -> assertEquals(before, lines(), "nothing was written to the ledger"));
    }

    @Test
    @DisplayName("the ledger lies at the scope's findings.jsonl location")
    void ledgerLocationIsTheScopesFindingsFile() {
        var planLedger = FindingLedger.ofPlan(base, projectId, planId, locks);
        var workspaceLedger = FindingLedger.ofWorkspace(base, projectId, locks);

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
