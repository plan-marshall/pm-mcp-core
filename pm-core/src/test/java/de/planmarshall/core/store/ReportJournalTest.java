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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.ReportEvent.Event;
import de.planmarshall.core.store.ReportJournal.State;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The report journal (PM-WF-21, Store Schemas § Report Journal): the fold of the three events, the identity above the
 * highest id the journal has ever carried — including the {@code last_report_id} of a {@code deleted} event — one
 * append path that repairs a torn tail, the ids two concurrent appends allocate, and the report a stopped writer leaves
 * owed in the intent beside the journal, which the next recovery writes once.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Report journal")
class ReportJournalTest {

    private static final Instant AT = Instant.parse("2026-12-12T09:00:00Z");

    @TempDir
    Path base;

    private SerializingLockManager locks;
    private AuditSink auditSink;
    private ReportJournal journal;
    private String project;
    private String plan;

    @BeforeEach
    void createJournal() {
        locks = new SerializingLockManager();
        auditSink = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        journal = new ReportJournal(base);
        project = "project-" + CoreGenerators.lowerCaseWords(4, 10).next();
        plan = "plan-" + CoreGenerators.lowerCaseWords(4, 10).next();
    }

    private ReportEvent append() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return journal.append(transaction, auditSink, ReportKind.PLAN_STARTED, ReportFrom.plan(project, plan),
                    Map.of("plan_id", plan), Map.of(), null);
        }
    }

    /** Appends one event through the journal's append path, as the cleanup and a reader write theirs. */
    private void appendEvent(ReportEvent event) {
        var block = new ByteArrayOutputStream();
        block.writeBytes(ReportEventCodec.write(event));
        block.write('\n');
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            new JsonlStoreFile(journal.file(), journal.lockKey()).append(transaction, block.toByteArray(),
                    auditSink);
        }
    }

    /** @return the report a stopped writer left in the intent: id 5, the hold-release kind, created at {@link #AT} */
    private ReportEvent owedReport() {
        return ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(Event.REPORT)
                .at(AT).reportId(ReportId.of(5)).kind(ReportKind.PLAN_HOLD_RELEASED)
                .from(ReportFrom.plan(project, plan))
                .subject(new ReportText(ReportKind.PLAN_HOLD_RELEASED.subjectKey(), Map.of()))
                .body(new ReportText(ReportKind.PLAN_HOLD_RELEASED.bodyKey(), Map.of()))
                .createdAt(AT).sentAt(AT).detail(null).build();
    }

    private static ReportEvent deleted(List<ReportId> deleted, ReportId lastReportId) {
        return ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(Event.DELETED).at(AT)
                .reportIds(deleted).jobId("cln-0001").lastReportId(lastReportId).build();
    }

    private static ReportEvent read(ReportId reportId) {
        return ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(Event.READ).at(AT)
                .reportIds(List.of(reportId)).channel(ReportChannel.CLI).deviceId(null).build();
    }

    @Nested
    @DisplayName("Fold")
    class Fold {

        @Test
        @DisplayName("no file and an empty file are distinct states")
        void emptyStates() {
            var absent = journal.fold();
            createEmptyJournal();

            assertAll("the empty states",
                    () -> assertEquals(State.NO_FILE, absent.state(), "an absent journal is no file"),
                    () -> assertEquals(State.EMPTY_FILE, journal.fold().state(), "an empty journal is a file"));
        }

        @Test
        @DisplayName("a report is unread until a read event marks it, and read afterwards")
        void unreadUntilRead() {
            var written = append();

            var unread = journal.fold();
            appendEvent(read(written.reportId()));
            var read = journal.fold();

            assertAll("the read state",
                    () -> assertEquals(State.REPORTS, unread.state(), "a report is unread when written"),
                    () -> assertTrue(unread.report(written.reportId()).orElseThrow().unread(),
                            "the written report is unread"),
                    () -> assertEquals(State.ALL_READ, read.state(), "a read report leaves every report read"),
                    () -> assertEquals(AT, read.report(written.reportId()).orElseThrow().readAt(),
                            "the read event stamps the instant it was appended"),
                    () -> assertEquals(ReportChannel.CLI, read.report(written.reportId()).orElseThrow().channel(),
                            "the read event stamps the channel"));
        }

        @Test
        @DisplayName("the fold after a reload equals the fold before")
        void foldSurvivesAReload() {
            append();
            append();
            var before = journal.fold();

            var after = new ReportJournal(base).fold();

            assertAll("the reloaded fold",
                    () -> assertEquals(before.state(), after.state(), "the state after a reload is the one before"),
                    () -> assertEquals(before.reports(), after.reports(),
                            "the reports after a reload are the ones before"));
        }

        @Test
        @DisplayName("a deleted event removes the reports it names from the fold")
        void deleteRemoves() {
            var first = append();
            var second = append();

            appendEvent(deleted(List.of(first.reportId()), second.reportId()));

            var fold = journal.fold();

            assertAll("the deleted report",
                    () -> assertTrue(fold.report(first.reportId()).isEmpty(), "the deleted report is gone"),
                    () -> assertTrue(fold.report(second.reportId()).isPresent(), "the kept report stays"));
        }
    }

    @Nested
    @DisplayName("Identity")
    class Identity {

        @Test
        @DisplayName("the journal allocates the next id above the highest one")
        void idsFollowTheHighest() {
            var first = append();
            var second = append();

            assertAll("the allocated ids",
                    () -> assertEquals(ReportId.of(1), first.reportId(), "the first report id is one"),
                    () -> assertEquals(ReportId.of(2), second.reportId(), "the second report id is two"));
        }

        @Test
        @DisplayName("the id after a deleted event follows last_report_id")
        void idAfterDeleteFollowsLastReportId() {
            var first = append();
            appendEvent(deleted(List.of(first.reportId()), ReportId.of(7)));

            var next = append();

            assertEquals(ReportId.of(8), next.reportId(), "the id follows the highest id ever allocated");
        }

        @Test
        @DisplayName("two concurrent appends allocate two ids")
        void concurrentAppendsAllocateTwoIds() throws Exception {
            try (var executor = Executors.newFixedThreadPool(2)) {
                List<Callable<ReportEvent>> appends =
                        List.of(ReportJournalTest.this::append, ReportJournalTest.this::append);
                var results = new ArrayList<ReportEvent>();
                for (var future : executor.invokeAll(appends)) {
                    results.add(future.get());
                }

                assertAll("the concurrent appends",
                        () -> assertNotEquals(results.get(0).reportId(), results.get(1).reportId(),
                                "two concurrent appends allocate two ids"),
                        () -> assertEquals(2, journal.fold().reports().size(),
                                "both reports are in the journal"));
            }
        }

        @Test
        @DisplayName("an append is refused while a line of the journal cannot be read")
        void appendIsRefusedWhileALineCannotBeRead() {
            append();
            var broken = "{\"format_version\":1,\"event\":\"report\",\"at\":\"2026-12-12T09:00:00Z\","
                    + "\"report_id\":\"rep-0002\",\"outside\":true}\n";
            try {
                Files.write(journal.file(), broken.getBytes(UTF_8), StandardOpenOption.APPEND);
            } catch (IOException e) {
                throw new UncheckedIOException("the broken line cannot be written", e);
            }

            var refusal = assertThrows(IllegalStateException.class, ReportJournalTest.this::append,
                    "an append over an unreadable line is refused");

            assertAll("the refused append",
                    () -> assertTrue(refusal.getMessage().contains("cannot be read"),
                            "the refusal names the unreadable line"),
                    () -> assertEquals(1, journal.fold().reports().size(), "no report was appended"));
        }

        @Test
        @DisplayName("a torn tail is repaired by the next append")
        void tornTailIsRepaired() {
            append();
            var torn = "{\"format_version\":1".getBytes(UTF_8);
            try {
                Files.write(journal.file(), torn, StandardOpenOption.APPEND);
            } catch (IOException e) {
                throw new UncheckedIOException("the torn tail cannot be written", e);
            }

            var written = append();

            assertAll("the torn tail",
                    () -> assertEquals(2, journal.fold().reports().size(),
                            "the repaired journal holds both reports"),
                    () -> assertTrue(journal.fold().report(written.reportId()).isPresent(),
                            "the report after the torn tail is readable"));
        }
    }

    @Nested
    @DisplayName("Owed report")
    class Owed {
        @Test
        @DisplayName("a report a stopped writer left owed is written once by the next recovery")
        void owedReportIsWrittenOnceByTheNextRecovery() {
            var owed = owedReport();
            var intent = ReportIntentFile.beside(journal.file(), journal.lockKey()).file();
            writeIntent(intent, owed);

            var restarted = new ReportJournal(base);
            List<ReportEvent> recovered;
            List<ReportEvent> again;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(restarted.lockKey());
                recovered = restarted.recoverOwed(transaction, auditSink);
                again = restarted.recoverOwed(transaction, auditSink);
            }

            assertAll("the owed report",
                    () -> assertEquals(1, recovered.size(), "the recovery writes the owed report once"),
                    () -> assertEquals(owed.reportId(), recovered.getFirst().reportId(),
                            "the recovered report keeps its identity"),
                    () -> assertEquals(AT, recovered.getFirst().createdAt(),
                            "the recovered report keeps the instant it happened"),
                    () -> assertTrue(recovered.getFirst().sentAt().isAfter(AT),
                            "the recovery stamps the later sent_at"),
                    () -> assertEquals(recovered.getFirst().sentAt(), recovered.getFirst().at(),
                            "the recovered event carries the instant it was appended"),
                    () -> assertTrue(again.isEmpty(), "a second recovery writes nothing"),
                    () -> assertEquals(1, restarted.fold().reports().size(), "the journal holds the report once"),
                    () -> assertFalse(Files.exists(intent), "the intent is removed once the report is written"));
        }

        @Test
        @DisplayName("an owed report the journal already holds is not written again")
        void owedReportTheJournalHoldsIsNotRewritten() {
            var owed = owedReport();
            appendEvent(owed);
            var intent = ReportIntentFile.beside(journal.file(), journal.lockKey()).file();
            writeIntent(intent, owed);

            List<ReportEvent> recovered;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                recovered = journal.recoverOwed(transaction, auditSink);
            }

            assertAll("the held owed report",
                    () -> assertTrue(recovered.isEmpty(), "a held report is not written again"),
                    () -> assertEquals(1L, linesOf(owed.reportId()), "the journal holds one line of the report"),
                    () -> assertFalse(Files.exists(intent), "the intent is removed either way"));
        }

        @Test
        @DisplayName("an intent line that is no report event is refused and the journal is untouched")
        void intentOfAnotherEventIsRefused() {
            var other = append();
            var intent = ReportIntentFile.beside(journal.file(), journal.lockKey()).file();
            writeIntent(intent, read(other.reportId()));

            var refusal = assertThrows(StoreRefusal.class, this::recover,
                    "an intent of a read event is refused");

            assertAll("the refused intent",
                    () -> assertTrue(refusal.getMessage().contains("read"), "the refusal names the event"),
                    () -> assertEquals(1, journal.fold().reports().size(), "the journal is untouched"),
                    () -> assertTrue(Files.exists(intent), "the intent stays for the operator"));
        }

        @Test
        @DisplayName("a stop between the committed transition and the sink call leaves no owed report")
        void stopBetweenCommittedTransitionAndSinkCallLeavesNoOwedReport() {
            var intent = ReportIntentFile.beside(journal.file(), journal.lockKey()).file();
            // the transition committed and the process stopped before it called the sink: no sink call, no intent
            var restarted = new ReportJournal(base);
            List<ReportEvent> recovered;
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(restarted.lockKey());
                recovered = restarted.recoverOwed(transaction, auditSink);
            }

            assertAll("the window before the sink call",
                    () -> assertTrue(recovered.isEmpty(), "no report is recovered without an intent"),
                    () -> assertFalse(Files.exists(intent), "no intent exists before the sink call"),
                    () -> assertTrue(restarted.fold().reports().isEmpty(), "no report is written for the window"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("the retry of a failed append writes the intent's report and a new report")
        void retryAfterFailedAppendGivesTwoReports() {
            append();
            try {
                Files.setPosixFilePermissions(journal.file(),
                        PosixFilePermissions.fromString("r--------"));
                assumeFalse(Files.isWritable(journal.file()), "the effective user can still write the journal");
                assertThrows(RuntimeException.class, () -> {
                    try (var transaction = locks.openTransaction()) {
                        transaction.acquire(journal.lockKey());
                        journal.append(transaction, auditSink, ReportKind.PLAN_STARTED,
                                ReportFrom.plan(project, plan), Map.of("plan_id", plan), Map.of(), null);
                    }
                }, "the failed append throws after writing its intent");
            } catch (IOException e) {
                throw new UncheckedIOException("the permissions cannot be set", e);
            } finally {
                try {
                    Files.setPosixFilePermissions(journal.file(),
                            PosixFilePermissions.fromString("rw-------"));
                } catch (IOException e) {
                    throw new UncheckedIOException("the permissions cannot be restored", e);
                }
            }

            var retried = append();
            var fold = journal.fold();

            assertAll("the retry",
                    () -> assertEquals(ReportId.of(3), retried.reportId(), "the retry gets the next id"),
                    () -> assertEquals(3, fold.reports().size(), "the failed append's report and the retry both exist"),
                    () -> assertEquals(List.of(ReportId.of(1), ReportId.of(2), ReportId.of(3)),
                            fold.reports().stream().map(ReportJournal.Report::reportId).toList(),
                            "the intent's report and the retry's report have their ids"));
        }

        private void recover() {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(journal.lockKey());
                journal.recoverOwed(transaction, auditSink);
            }
        }
    }

    @Nested
    @DisplayName("Read acts")
    class ReadActs {

        @Test
        @DisplayName("marking one report read sets read_at once, with the channel and the device")
        void markOneSetsReadAtOnce() {
            var first = append();
            var second = append();

            var appended = markRead(List.of(first.reportId()), ReportChannel.CLI, null);
            var repeated = markRead(List.of(first.reportId()), ReportChannel.CLI, null);

            var fold = journal.fold();

            assertAll("the one report marked read",
                    () -> assertTrue(appended.isPresent(), "the first mark appends a read event"),
                    () -> assertTrue(repeated.isEmpty(), "a second mark appends nothing"),
                    () -> assertFalse(fold.report(first.reportId()).orElseThrow().unread(),
                            "the marked report is read"),
                    () -> assertEquals(ReportChannel.CLI, fold.report(first.reportId()).orElseThrow().channel(),
                            "the read event carries the channel"),
                    () -> assertTrue(fold.report(second.reportId()).orElseThrow().unread(),
                            "a report not named stays unread"));
        }

        @Test
        @DisplayName("marking all shown marks exactly the reports still unread")
        void markAllShownMarksTheUnread() {
            var first = append();
            var second = append();
            markRead(List.of(first.reportId()), ReportChannel.CLI, null);

            var appended = markRead(List.of(first.reportId(), second.reportId()), ReportChannel.WEB,
                    "dev-0123456789ab");

            var fold = journal.fold();
            assertAll("the reports marked read",
                    () -> assertEquals(List.of(second.reportId()), appended.orElseThrow().reportIds(),
                            "only the report still unread is named"),
                    () -> assertTrue(fold.unread().isEmpty(), "every report is read"),
                    () -> assertEquals("dev-0123456789ab", fold.report(second.reportId()).orElseThrow().deviceId(),
                            "the read event carries the device"));
        }

        @Test
        @DisplayName("a report that is not in the journal is refused with its own type carrying the id")
        void unknownReportIsRefused() {
            var written = append();
            var unknown = ReportId.of(9_999);

            var refusal = assertThrows(UnknownReportException.class,
                    () -> markRead(List.of(unknown), ReportChannel.CLI, null),
                    "an unknown report is refused with its own type");

            assertAll("the refused read",
                    () -> assertEquals(unknown, refusal.reportId(), "the refusal carries the unknown report id"),
                    () -> assertTrue(refusal.getMessage().contains("rep-9999"), "the refusal names the report"),
                    () -> assertTrue(journal.fold().report(written.reportId()).orElseThrow().unread(),
                            "nothing was marked read"));
        }

        @Test
        @DisplayName("a bad argument is not the unknown report type")
        void badArgumentIsNotUnknownReport() {
            append();

            Throwable malformed = assertThrows(IllegalArgumentException.class, () -> ReportId.of(0),
                    "a malformed report id is refused as an argument");
            Throwable nullId = assertThrows(IllegalArgumentException.class,
                    () -> markRead(Arrays.asList((ReportId) null), ReportChannel.CLI, null),
                    "a null report id is refused as an argument");

            assertAll("the bad arguments",
                    () -> assertFalse(malformed instanceof UnknownReportException,
                            "the malformed id is not the unknown report type"),
                    () -> assertFalse(nullId instanceof UnknownReportException,
                            "the null id is not the unknown report type"));
        }

        @Test
        @DisplayName("the fold after a restart keeps the read state")
        void readStateSurvivesARestart() {
            var written = append();
            var marked = markRead(List.of(written.reportId()), ReportChannel.CLI, null).orElseThrow();

            var restarted = new ReportJournal(base).fold();

            assertAll("the read state after a restart",
                    () -> assertFalse(restarted.report(written.reportId()).orElseThrow().unread(),
                            "the report stays read after a restart"),
                    () -> assertEquals(marked.at(), restarted.report(written.reportId()).orElseThrow().readAt(),
                            "the read instant survives the restart"));
        }
    }

    private Optional<ReportEvent> markRead(List<ReportId> reportIds, ReportChannel channel,
            @Nullable String deviceId) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return journal.markRead(transaction, auditSink, reportIds, channel, deviceId);
        }
    }

    /** @return the number of journal lines that carry the report, which the fold's one-per-id answer cannot show */
    private long linesOf(ReportId reportId) {
        return new JsonlStoreFile(journal.file(), journal.lockKey()).snapshot()
                .decode(ReportEvent.FORMAT_VERSION, line -> ReportEventCodec.read(journal.file(), line)).stream()
                .filter(entry -> entry instanceof JsonlStoreFile.Accepted<ReportEvent> accepted
                        && reportId.equals(accepted.value().reportId()))
                .count();
    }

    private void createEmptyJournal() {
        try {
            Files.createDirectories(journal.file().getParent());
            Files.createFile(journal.file());
        } catch (IOException e) {
            throw new UncheckedIOException("the empty journal cannot be created", e);
        }
    }

    private static void writeIntent(Path intent, ReportEvent owed) {
        var out = new ByteArrayOutputStream();
        out.writeBytes(ReportEventCodec.write(owed));
        out.write('\n');
        try {
            Files.createDirectories(intent.getParent());
            Files.write(intent, out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException("the intent cannot be written", e);
        }
    }
}
