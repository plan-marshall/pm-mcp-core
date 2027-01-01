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
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The report file of a plan (PM-WF-30, PM-IMPL-2, PM-IMPL-7): written whole by every firing of its step and covered by
 * the digest sidecar of the plan. The file name is the layout contract.
 */
@EnableGeneratorController
@DisplayName("The store of the quality report")
class QualityReportStoreTest {

    // static: only the directory name; every expected path is derived from this same value.
    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 12).next();
    // static: only passed to the transactions; no assertion reads the clock's instant back.
    private static final Clock CLOCK = Clock.fixed(Instant.ofEpochSecond(Generators.longs(0, 4_000_000_000L).next()),
            ZoneOffset.UTC);

    @TempDir
    Path base;

    private QualityReportRecord report;
    private JournalScope scope;
    private QualityReportStore store;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createScope() throws IOException {
        report = CoreGenerators.qualityReportRecords().next();
        scope = JournalScope.plan(base, PROJECT, report.plans().getFirst());
        Files.createDirectories(scope.journalFile().getParent());
        store = new QualityReportStore(scope);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private void replace(QualityReportRecord next) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            store.replace(write, next);
            write.commit();
        }
    }

    @Test
    @DisplayName("the next firing replaces the report as a whole")
    void replaced() throws Exception {
        assertEquals(Optional.empty(), store.read(), "a plan starts without a report");
        replace(report);
        assertEquals(Optional.of(report), store.read(), "the first report is read back");
        var next = report.toBuilder().engineVersion("0.2").build();

        replace(next);

        assertArrayEquals(QualityReportCodec.write(next), Files.readAllBytes(store.store()),
                "nothing of the first report is left");
    }

    @Test
    @DisplayName("the digest sidecar of the plan names the report")
    void sidecar() throws Exception {
        replace(report);

        assertTrue(DigestSidecar.load(scope.sidecarFile()).digest("quality-report.json").orElseThrow()
                .matches(Files.readAllBytes(store.store())), "the sidecar's digest is that of the file");
    }

    @Test
    @DisplayName("a report of a corpus, of another plan or under another scope's lock is not written")
    void refusals() throws Exception {
        var corpus = CoreGenerators.qualityReportRecords().corpus();
        var foreign = CoreGenerators.qualityReportRecords().next();
        var other = JournalScope.plan(base, PROJECT, foreign.plans().getFirst() + "-other");
        Files.createDirectories(other.journalFile().getParent());
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(other.lockKey());
            var write = ScopeTransaction.open(transaction, other, audit, CLOCK);

            assertThrows(IllegalArgumentException.class, () -> store.replace(write, report),
                    "a write of another scope is refused");
        }
        var workspace = JournalScope.workspace(base, PROJECT);
        assertAll(() -> assertThrows(IllegalArgumentException.class, () -> replace(corpus),
                        "a corpus is no single plan"),
                () -> assertThrows(IllegalArgumentException.class, () -> replace(foreign),
                        "the report of another plan is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new QualityReportStore(workspace),
                        "the workspace has no report"),
                () -> assertFalse(Files.exists(store.store()), "nothing was written there"),
                () -> assertEquals(scope.pathBase().resolve("quality-report.json"), store.store(),
                        "the report lies at the path base"));
    }

    @Test
    @DisplayName("a file that does not have the shape of a report is refused")
    void unreadable() throws Exception {
        Files.write(store.store(), "{\"format_version\":1}".getBytes(UTF_8));

        assertThrows(StoreRefusal.class, store::read, "the file has no member of a report");
    }

    @Test
    @DisplayName("reading refuses the report of another plan or of a corpus, as replacing does")
    void readRefusals() throws Exception {
        var corpus = CoreGenerators.qualityReportRecords().corpus();
        var foreign = CoreGenerators.qualityReportRecords().next();
        while (foreign.plans().contains(scope.scopeId())) {
            foreign = CoreGenerators.qualityReportRecords().next();
        }
        var foreignReport = foreign;
        var corpusWrite = QualityReportCodec.write(corpus);
        var foreignWrite = QualityReportCodec.write(foreignReport);

        assertAll(() -> {
            Files.write(store.store(), corpusWrite);
            assertThrows(StoreRefusal.class, store::read, "a corpus is no single plan's report");
        }, () -> {
            Files.write(store.store(), foreignWrite);
            assertThrows(StoreRefusal.class, store::read, "the report of another plan is refused on read");
        });
    }
}
