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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.ReportEvent.Event;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The cleanup's journaled rewrite of read reports (Store Schemas § Report Journal): read reports are removed and unread
 * ones stay with their ids, the id after the rewrite follows the {@code deleted} event's {@code last_report_id}, a stop
 * at each step of the rewrite leaves a journal that the next recovery completes or rolls back with no report lost, and
 * a concurrent append waits on the journal's lock.
 */
@EnableGeneratorController
@DisplayName("Report journal rewrite")
class ReportJournalRewriteTest {

    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");

    @TempDir
    Path base;

    private SerializingLockManager locks;
    private final AuditSink auditSink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    private ReportJournal journal;
    private String project;
    private String plan;

    @BeforeEach
    void setUp() {
        locks = new SerializingLockManager();
        journal = new ReportJournal(base, Clock.fixed(NOW, ZoneOffset.UTC));
        project = "proj-" + CoreGenerators.lowerCaseWords(3, 8).next();
        plan = "plan-" + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    private ReportEvent append() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return journal.append(transaction, auditSink, ReportKind.PLAN_STARTED, ReportFrom.plan(project, plan),
                    Map.of("plan_id", plan), Map.of(), null);
        }
    }

    private void markRead(ReportId... ids) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            journal.markRead(transaction, auditSink, List.of(ids), ReportChannel.CLI, null);
        }
    }

    private void markUnread(ReportId... ids) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            journal.markUnread(transaction, auditSink, List.of(ids), ReportChannel.CLI, null);
        }
    }

    private ReportJournal.Removed removeRead(CleanupJobId job, ReportId... ids) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return journal.removeRead(transaction, auditSink, job, List.of(ids));
        }
    }

    private static byte[] encode(List<ReportEvent> events) {
        var out = new ByteArrayOutputStream();
        for (var event : events) {
            out.writeBytes(ReportEventCodec.write(event));
            out.write('\n');
        }
        return out.toByteArray();
    }

    private List<ReportEvent> readEvents() {
        List<JsonlStoreFile.Entry<ReportEvent>> entries = new JsonlStoreFile(journal.file(), journal.lockKey())
                .snapshot().decode(ReportEvent.FORMAT_VERSION, line -> ReportEventCodec.read(journal.file(), line));
        return entries.stream().filter(entry -> entry instanceof JsonlStoreFile.Accepted<ReportEvent>)
                .map(entry -> ((JsonlStoreFile.Accepted<ReportEvent>) entry).value()).toList();
    }

    private ReportEvent deleted(ReportId last, ReportId... ids) {
        return ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(Event.DELETED).at(NOW)
                .reportIds(List.of(ids)).jobId("cln-0001").lastReportId(last).build();
    }

    @Test
    @DisplayName("read reports are removed and unread ones stay with their ids; the next id follows last_report_id")
    void readReportsRemovedUnreadKept() {
        var first = append();
        var second = append();
        var third = append();
        markRead(first.reportId(), third.reportId());

        var removed = removeRead(CleanupJobId.of(1), first.reportId(), second.reportId(), third.reportId());
        var fold = journal.fold();
        var after = append();

        assertAll("the rewrite",
                () -> assertEquals(List.of(first.reportId(), third.reportId()), removed.reportIds(),
                        "only the read reports are removed"),
                () -> assertEquals(ReportId.of(3), removed.lastReportId(), "the highest id is carried"),
                () -> assertEquals(1, fold.reports().size(), "one report remains in the rewritten journal"),
                () -> assertEquals(second.reportId(), fold.reports().getFirst().reportId(), "the unread report stays"),
                () -> assertTrue(fold.reports().getFirst().unread(), "the unread report stays unread"),
                () -> assertEquals(ReportId.of(4), after.reportId(), "the next id follows last_report_id"),
                () -> assertFalse(Files.exists(ReportJournal.rewriteFile(journal.file())),
                        "no new journal stays beside the journal"),
                () -> assertFalse(Files.exists(ReportJournal.rewriteJournal(journal.file())),
                        "no rewrite journal stays beside the journal"),
                () -> {
                    var events = readEvents();
                    assertTrue(events.stream().noneMatch(event -> event.event() == Event.REPORT
                                    && (first.reportId().equals(event.reportId()) || third.reportId().equals(event.reportId()))),
                            "the removed reports' report events are gone");
                    assertTrue(events.stream().anyMatch(event -> event.event() == Event.DELETED
                            && ReportId.of(3).equals(event.lastReportId())), "the deleted event names the highest id");
                });
    }

    @Test
    @DisplayName("a report taken back is kept as never read, and its unread event loses the ids of removed reports")
    void takenBackIsKept() {
        var first = append();
        var second = append();
        var third = append();
        markRead(first.reportId(), second.reportId(), third.reportId());
        markUnread(first.reportId(), second.reportId());
        markUnread(third.reportId());
        markRead(first.reportId(), third.reportId());

        var removed = removeRead(CleanupJobId.of(1), first.reportId(), second.reportId(), third.reportId());

        var fold = journal.fold();
        var unread = readEvents().stream().filter(event -> event.event() == Event.UNREAD)
                .map(ReportEvent::reportIds).toList();
        assertAll("the rewrite over a report taken back",
                () -> assertEquals(List.of(first.reportId(), third.reportId()), removed.reportIds(),
                        "only the reports read again are removed"),
                () -> assertEquals(List.of(second.reportId()),
                        fold.reports().stream().map(ReportJournal.Report::reportId).toList(),
                        "the report taken back stays"),
                () -> assertTrue(fold.reports().getFirst().unread(), "the report taken back stays unread"),
                () -> assertEquals(List.of(List.of(second.reportId())), unread,
                        "the unread events name the surviving report alone"));
    }

    @Test
    @DisplayName("an unread report leaves no rewrite and nothing removed")
    void unreadReportLeavesNoRewrite() {
        var first = append();
        var before = readEvents();

        var removed = removeRead(CleanupJobId.of(1), first.reportId());

        assertAll("the unread removal",
                () -> assertTrue(removed.reportIds().isEmpty(), "no unread report is removed"),
                () -> assertNull(removed.lastReportId(), "no last id is returned without a removal"),
                () -> assertEquals(before, readEvents(), "the journal content is unchanged"),
                () -> assertFalse(Files.exists(ReportJournal.rewriteFile(journal.file())),
                        "no new journal file is left behind"));
    }

    @Test
    @DisplayName("a subsequent rewrite keeps an earlier read event and an earlier deleted event")
    void survivingReadAndEarlierDeletedEventsStay() {
        var first = append();
        var second = append();
        var third = append();
        markRead(first.reportId(), second.reportId());
        var firstRemoval = removeRead(CleanupJobId.of(1), first.reportId());
        markRead(third.reportId());
        var secondRemoval = removeRead(CleanupJobId.of(2), third.reportId());
        var events = readEvents();

        assertAll("the kept events",
                () -> assertEquals(List.of(first.reportId()), firstRemoval.reportIds(),
                        "the first removal removes the first report"),
                () -> assertEquals(List.of(third.reportId()), secondRemoval.reportIds(),
                        "the second removal removes the third report"),
                () -> assertTrue(events.stream().anyMatch(event -> event.event() == Event.READ
                                && event.reportIds().contains(second.reportId())),
                        "the surviving read event keeps the second report"),
                () -> assertEquals(2, events.stream().filter(event -> event.event() == Event.DELETED).count(),
                        "both deleted events are kept in the journal"),
                () -> assertTrue(journal.fold().report(second.reportId()).isPresent(),
                        "the second report stays in the fold"));
    }

    @Test
    @DisplayName("a rewrite without a marker rolls back and leaves the journal with every report")
    void orphanRewriteRollsBack() {
        var first = append();
        var second = append();
        var rewrite = ReportJournal.rewriteFile(journal.file());
        var target = deleted(ReportId.of(2), first.reportId());
        write(rewrite, encode(List.of(target)));

        recover();

        assertAll("the rollback",
                () -> assertFalse(Files.exists(rewrite), "the incomplete new file is discarded"),
                () -> assertEquals(2, journal.fold().reports().size(), "no report is lost by the rollback"),
                () -> assertTrue(journal.fold().report(second.reportId()).isPresent(), "the second report stays"));
    }

    @Test
    @DisplayName("a rewrite with its marker completes and leaves the read report gone and the unread one kept")
    void markedRewriteCompletes() {
        var first = append();
        var second = append();
        markRead(first.reportId());
        var reportEvent = readEvents().stream().filter(event -> event.event() == Event.REPORT
                && second.reportId().equals(event.reportId())).findFirst().orElseThrow();
        var newContent = encode(List.of(reportEvent, deleted(ReportId.of(2), first.reportId())));
        var rewrite = ReportJournal.rewriteFile(journal.file());
        var marker = ReportJournal.rewriteJournal(journal.file());
        write(rewrite, newContent);
        write(marker, "rewrite-journal\n".getBytes(UTF_8));

        recover();

        var fold = journal.fold();
        assertAll("the completed rewrite",
                () -> assertEquals(1, fold.reports().size(), "only the unread report remains"),
                () -> assertEquals(second.reportId(), fold.reports().getFirst().reportId(), "the unread report stays"),
                () -> assertFalse(Files.exists(rewrite), "the new file was moved onto the journal"),
                () -> assertFalse(Files.exists(marker), "the rewrite journal is removed"),
                () -> assertEquals(ReportId.of(3), append().reportId(),
                        "the id after the completed rewrite follows last_report_id"));
    }

    @Test
    @DisplayName("a rewrite whose new file was already moved completes by removing the marker only")
    void movedRewriteOnlyRemovesMarker() {
        var first = append();
        var second = append();
        markRead(first.reportId());
        var reportEvent = readEvents().stream().filter(event -> event.event() == Event.REPORT
                && second.reportId().equals(event.reportId())).findFirst().orElseThrow();
        write(journal.file(), encode(List.of(reportEvent, deleted(ReportId.of(2), first.reportId()))));
        var marker = ReportJournal.rewriteJournal(journal.file());
        write(marker, "rewrite-journal\n".getBytes(UTF_8));

        recover();

        assertAll("the marker-only recovery",
                () -> assertFalse(Files.exists(marker), "the marker is removed"),
                () -> assertEquals(1, journal.fold().reports().size(), "the rewritten journal stays"),
                () -> assertNotNull(journal.fold().report(second.reportId()).orElse(null),
                        "the unread report stays in the rewritten journal"));
    }

    @Test
    @DisplayName("a concurrent append waits on the journal's lock")
    void concurrentAppendWaitsOnTheLock() throws Exception {
        var first = append();
        markRead(first.reportId());
        try (var executor = Executors.newFixedThreadPool(2)) {
            try (var held = locks.openTransaction()) {
                held.acquire(journal.lockKey());
                var appendFuture = executor.submit(this::append);
                var rewriteFuture = executor.submit(() -> removeRead(CleanupJobId.of(1), first.reportId()));
                assertThrows(TimeoutException.class, () -> appendFuture.get(100, TimeUnit.MILLISECONDS),
                        "the append waits while the journal lock is held");
                assertThrows(TimeoutException.class, () -> rewriteFuture.get(100, TimeUnit.MILLISECONDS),
                        "the rewrite waits while the journal lock is held");
                held.close();
                assertNotNull(appendFuture.get(5, TimeUnit.SECONDS), "the append proceeds after the lock is released");
                assertNotNull(rewriteFuture.get(5, TimeUnit.SECONDS), "the rewrite proceeds after the lock is released");
            }
        }
    }

    private void recover() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            journal.recoverRewrite(transaction);
        }
    }

    private static void write(Path file, byte[] content) {
        try {
            Files.write(file, content);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
