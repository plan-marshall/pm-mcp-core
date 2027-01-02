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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.JsonlStoreFile.Accepted;
import de.planmarshall.core.store.JsonlStoreFile.Refused;

/**
 * The report journal {@code <PM_MCP_BASE>/state/reports.jsonl} (PM-WF-21, Store Schemas § Report Journal): one
 * append-only journal of the machine scope in which a report to the operator is a line and its state, unread or read,
 * the fold of its events.
 * <p>
 * The journal has its own leaf lock ({@link LockKey#reports(Path)}), whose OS lock is taken on the sidecar beside the
 * file, like the audit log's; no project lock is taken and the leaf lock is the last lock of any transaction
 * ({@link LockOrder}). It appends through {@link JsonlStoreFile}, so a torn tail is repaired by the next append and a
 * malformed complete line stays in place, reported with its line number while the other lines stay readable. The one
 * rewrite of the journal is the cleanup's journaled removal of read reports: {@link #removeRead} writes the surviving
 * events and the one {@code deleted} event to a new file, records the rewrite in a journal beside the journal, replaces
 * the journal atomically and removes the rewrite journal, and {@link #recoverRewrite} completes or rolls the rewrite
 * back.
 * <p>
 * <b>The identity.</b> The journal allocates {@code rep-NNNN} as the number above the highest id it has ever seen: the
 * highest id of a {@code report} event and the {@code last_report_id} of a {@code deleted} event, which keeps the id of
 * a report whose line is gone. A line the codec cannot read contributes no id, so an id is never reused from a line the
 * journal cannot read.
 * <p>
 * <b>Read and unread.</b> The last of a report's {@code read} and {@code unread} events decides: a {@code read} event
 * makes an unread report read, an {@code unread} event takes that back and leaves the report as it was sent, without the
 * instant, the channel and the device of its reading. A report read again after that is read from the later event, so
 * the cleanup counts its age from there.
 * <p>
 * <b>The owed report.</b> The durable window this class covers is a stop between the intent write and the journal
 * append. The writer writes the complete {@code report} event into the intent file beside the journal
 * ({@link ReportIntentFile}) before it appends the journal and removes the intent only after the append. A stop leaves
 * the intent, and {@link #recoverOwed(LockTransaction, AuditSink)} — which append, markRead and markUnread run first —
 * writes the owed reports once. A stop between the committed transition and the sink call writes no intent and is not
 * covered here; the caller-side durable record and the start hook that calls {@code recoverOwed} and
 * {@code recoverRewrite} are owed outside to {@code plan-marshall-mcp}. {@code created_at} is the sink-call instant
 * (the journal's clock at the append);
 * {@code sent_at} is the instant the journal appended the report, so a report recovered after a stop carries the later
 * {@code sent_at}. A caller that retries after a failed append gets two reports: the retry first recovers the report
 * the intent still holds and then appends its own new report.
 *
 * @since 0.1
 */
public final class ReportJournal {

    /** The name of the report identity in a refusal, and the reason of every null check of it. */
    private static final String REPORT_ID = "reportId";

    private static final String REPORT_IDS = "reportIds";

    private static final String TRANSACTION = "transaction";

    private static final String NULL_REPORT_ID = "A report id is not null";

    /** The suffix of the new journal written beside the journal during a rewrite. */
    static final String REWRITE_SUFFIX = ".rewrite";

    /** The suffix of the rewrite journal that marks a rewrite in progress. */
    static final String REWRITE_JOURNAL_SUFFIX = ".rewrite-journal";

    /** The marker content of a rewrite journal: its existence alone marks the rewrite in progress. */
    private static final byte[] REWRITE_MARKER = "rewrite-journal\n".getBytes(StandardCharsets.US_ASCII);

    /**
     * The result of removing read reports from the journal.
     *
     * @param reportIds    the reports removed, in the order requested
     * @param lastReportId the highest report id until then, which the {@code deleted} event carries; {@code null} when
     *                     no report was removed
     * @since 0.1
     */
    public record Removed(List<ReportId> reportIds, @Nullable ReportId lastReportId) {

        /** @throws NullPointerException if the report id list is {@code null} */
        public Removed {
            reportIds = List.copyOf(Objects.requireNonNull(reportIds, REPORT_IDS));
        }
    }

    private final JsonlStoreFile store;
    private final ReportIntentFile intent;
    private final Clock clock;

    /**
     * @param base the base directory of the runtime
     */
    public ReportJournal(Path base) {
        this(base, Clock.systemUTC());
    }

    /**
     * @param base  the base directory of the runtime
     * @param clock the clock of the instants the journal stamps
     */
    public ReportJournal(Path base, Clock clock) {
        Objects.requireNonNull(base, "base");
        var key = LockKey.reports(base);
        this.store = new JsonlStoreFile(key.lockFile(), key);
        this.intent = ReportIntentFile.beside(store.store(), key);
        this.clock = Objects.requireNonNull(clock, "clock");
        createDirectory(store.store());
    }

    /** The journal and its intent lie in the machine's {@code state/} directory, which this type creates. */
    private static void createDirectory(Path journalFile) {
        try {
            Files.createDirectories(journalFile.getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The report journal's directory cannot be created: " + journalFile, e);
        }
    }

    /** @return the journal file {@code state/reports.jsonl}, absolute and normalized */
    public Path file() {
        return store.store();
    }

    /** @return the key of the leaf lock that guards the journal */
    public LockKey lockKey() {
        return store.lockKey();
    }

    /**
     * Reads the journal without a lock, as it is at the moment of the read. An append in progress shows as a torn tail
     * and never as a line; nothing is repaired.
     *
     * @return the fold of the readable lines, the refused lines and the journal's state
     */
    public Fold fold() {
        if (!Files.exists(store.store(), LinkOption.NOFOLLOW_LINKS)) {
            return new Fold(State.NO_FILE, List.of(), List.of(), null);
        }
        return fold(store.snapshot());
    }

    /**
     * Reads the journal under its lock. Nothing is repaired; a torn tail is reported, never a line.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @return the fold of the readable lines, the refused lines and the journal's state
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the lock
     */
    public Fold fold(LockTransaction transaction) {
        if (!Files.exists(store.store(), LinkOption.NOFOLLOW_LINKS)) {
            return new Fold(State.NO_FILE, List.of(), List.of(), null);
        }
        return fold(store.read(transaction));
    }

    /**
     * The reports of one source, for an act that is repeated and must not report twice. A report a stopped writer left
     * owed is written first, so it is among them.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param kind        the kind of the reports
     * @param from        where the reports came from
     * @return the readable reports of that kind and source, in their order
     */
    public List<Report> recorded(LockTransaction transaction, AuditSink auditSink, ReportKind kind, ReportFrom from) {
        recoverRewrite(transaction);
        recoverOwed(transaction, auditSink);
        return fold(transaction).reports().stream()
                .filter(report -> report.kind() == kind && report.from().equals(from)).toList();
    }

    /**
     * Writes the reports whose transitions committed while the journal could not be appended, and removes the intent.
     * Append, markRead and markUnread run this first, so a report a stopped writer left owed lands before the next report
     * act.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @return the reports that were written, in their order; empty if none was owed
     */
    public List<ReportEvent> recoverOwed(LockTransaction transaction, AuditSink auditSink) {
        var owed = intent.read();
        if (owed.isEmpty()) {
            return List.of();
        }
        var held = new HashSet<ReportId>();
        for (var event : events(store.read(transaction))) {
            if (event.reportId() != null) {
                held.add(event.reportId());
            }
            if (event.event() == ReportEvent.Event.DELETED) {
                held.addAll(event.reportIds());
            }
        }
        var writtenAt = clock.instant();
        var written = owed.stream().filter(event -> !held.contains(event.reportId()))
                .map(event -> event.toBuilder().at(writtenAt).sentAt(writtenAt).build())
                .toList();
        if (!written.isEmpty()) {
            appendAll(transaction, auditSink, written);
        }
        clearIntent(transaction);
        return written;
    }

    /**
     * Completes or rolls back a journaled rewrite left by a stop: a rewrite journal beside the journal with the new
     * file beside it completes the atomic replacement and removes the journal; a rewrite journal whose new file is
     * gone only removes the journal; a new file without a rewrite journal is an incomplete write before the marker and
     * is discarded. The report journal and its new file lie in the journal's directory and the rewrite journal is
     * written after the new file is forced to disk.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the lock
     * @throws UncheckedIOException if the rewrite cannot be completed or rolled back
     */
    public void recoverRewrite(LockTransaction transaction) {
        Objects.requireNonNull(transaction, TRANSACTION);
        StoreLockGuard.requireHeld(transaction, store.store(), store.lockKey());
        var target = rewriteFile(store.store());
        var marker = rewriteJournal(store.store());
        if (!Files.exists(marker, LinkOption.NOFOLLOW_LINKS)
                && !Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try {
            if (Files.exists(marker, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    Files.move(target, store.store(), StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                    SyncedFiles.forceDirectory(store.store().getParent());
                }
                Files.deleteIfExists(marker);
            } else {
                Files.deleteIfExists(target);
            }
            SyncedFiles.forceDirectory(store.store().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The report journal rewrite cannot be recovered: " + store.store(), e);
        }
    }

    /**
     * Removes read reports from the journal by a journaled rewrite under the journal's leaf lock: the surviving events
     * — every report not named and every read and unread event filtered to the surviving ids — are written to a new
     * file, one {@code deleted} event carrying the cleanup job and {@code last_report_id} is appended to the new content,
     * the rewrite journal marks the operation, the journal is replaced atomically and the rewrite journal is removed. An
     * unread report is never removed: a requested id that is absent or still unread is skipped and no rewrite happens
     * when no report remains to remove.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param job         the cleanup job that deletes the reports
     * @param reportIds   the reports to remove
     * @return the reports removed and the highest id until then
     * @throws IllegalArgumentException if a report id is {@code null}
     * @throws IllegalStateException    if the journal holds a line it cannot read
     */
    // java:S3776 and java:S6916 do not apply: the single pass filters the event kinds in the journal's order,
    // and a `when` guard on a constant switch label is not expressible.
    @SuppressWarnings({"java:S3776", "java:S6916"})
    public Removed removeRead(LockTransaction transaction, AuditSink auditSink, CleanupJobId job,
            List<ReportId> reportIds) {
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(auditSink, "auditSink");
        Objects.requireNonNull(job, "job");
        Objects.requireNonNull(reportIds, REPORT_IDS);
        recoverRewrite(transaction);
        store.repairTail(transaction, auditSink);
        var content = store.read(transaction);
        var fold = fold(content);
        requireReadable(fold);
        var removed = new LinkedHashSet<ReportId>();
        for (var id : reportIds) {
            Objects.requireNonNull(id, REPORT_ID);
            var report = fold.report(id);
            if (report.isPresent() && !report.get().unread()) {
                removed.add(id);
            }
        }
        if (removed.isEmpty()) {
            return new Removed(List.of(), null);
        }
        var lastReportId = ReportId.of(Math.max(1L, nextNumber(content)));
        var events = new ArrayList<ReportEvent>();
        for (var entry : content.decode(ReportEvent.FORMAT_VERSION, line -> ReportEventCodec.read(store.store(), line))) {
            if (entry instanceof Refused<ReportEvent>) {
                throw new IllegalStateException("The report journal holds a line that cannot be read");
            }
            var event = ((Accepted<ReportEvent>) entry).value();
            switch (event.event()) {
                case REPORT -> {
                    if (!removed.contains(event.reportId())) {
                        events.add(event);
                    }
                }
                case READ, UNREAD -> {
                    var surviving = event.reportIds().stream().filter(id -> !removed.contains(id)).toList();
                    if (!surviving.isEmpty()) {
                        events.add(surviving.equals(event.reportIds()) ? event
                                : event.toBuilder().reportIds(surviving).build());
                    }
                }
                case DELETED -> events.add(event);
            }
        }
        var deleted = ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION)
                .event(ReportEvent.Event.DELETED).at(clock.instant()).reportIds(List.copyOf(removed))
                .jobId(job.value()).lastReportId(lastReportId).build();
        events.add(deleted);
        writeRewrite(transaction, encode(events));
        return new Removed(List.copyOf(removed), lastReportId);
    }

    private void writeRewrite(LockTransaction transaction, byte[] content) {
        StoreLockGuard.requireHeld(transaction, store.store(), store.lockKey());
        var target = rewriteFile(store.store());
        var marker = rewriteJournal(store.store());
        try {
            Files.deleteIfExists(target);
            Files.deleteIfExists(marker);
            SyncedFiles.writeNew(target, content);
            SyncedFiles.writeNew(marker, REWRITE_MARKER);
            Files.move(target, store.store(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            SyncedFiles.forceDirectory(store.store().getParent());
            Files.deleteIfExists(marker);
            SyncedFiles.forceDirectory(store.store().getParent());
        } catch (IOException e) {
            throw new UncheckedIOException("The report journal cannot be rewritten: " + store.store(), e);
        }
    }

    private static byte[] encode(List<ReportEvent> events) {
        var block = new ByteArrayOutputStream();
        for (var event : events) {
            block.writeBytes(ReportEventCodec.write(event));
            block.write('\n');
        }
        return block.toByteArray();
    }

    static Path rewriteFile(Path journal) {
        return journal.resolveSibling(journal.getFileName() + REWRITE_SUFFIX);
    }

    static Path rewriteJournal(Path journal) {
        return journal.resolveSibling(journal.getFileName() + REWRITE_JOURNAL_SUFFIX);
    }

    /**
     * Appends one report and answers it as it was written: the id the journal allocated, {@code created_at} the
     * sink-call instant (the journal's clock) and {@code sent_at} the instant the journal appended it. A retry after a
     * failed append writes two reports — the one the intent still holds, recovered first, and the retry's own.
     * The recovery runs {@code recoverRewrite} and {@code recoverOwed} first.
     *
     * @param transaction  a transaction that holds the lock of the journal
     * @param auditSink    where the record of a tail repair is handed over
     * @param kind         the kind of the report
     * @param from         where the report came from
     * @param subjectArgs  the arguments of the subject text
     * @param bodyArgs     the arguments of the body text
     * @param detailPath   the local-API path of the record the report is about; {@code null} where there is none
     * @return the report as it was appended
     * @throws de.planmarshall.core.service.InternalFaultException if the transaction does not hold the lock
     */
    public ReportEvent append(LockTransaction transaction, AuditSink auditSink, ReportKind kind, ReportFrom from,
            Map<String, String> subjectArgs, Map<String, String> bodyArgs, @Nullable String detailPath) {
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(from, "from");
        recoverRewrite(transaction);
        recoverOwed(transaction, auditSink);
        var content = store.read(transaction);
        requireReadable(fold(content));
        var now = clock.instant();
        var report = ReportEvent.builder()
                .formatVersion(ReportEvent.FORMAT_VERSION)
                .event(ReportEvent.Event.REPORT)
                .at(now)
                .reportId(ReportId.of(nextNumber(content) + 1))
                .kind(kind)
                .from(from)
                .subject(new ReportText(kind.subjectKey(), subjectArgs))
                .body(new ReportText(kind.bodyKey(), bodyArgs))
                .createdAt(now)
                .sentAt(now)
                .detail(kind.detailPath(detailPath))
                .build();
        intent.write(transaction, List.of(report));
        appendAll(transaction, auditSink, List.of(report));
        clearIntent(transaction);
        return report;
    }

    /**
     * Refuses an append or a read act while a complete line of the journal cannot be read: the identity of a report is
     * allocated from the journal, and a line whose id the codec cannot establish must not let the next report take that
     * id.
     */
    private static void requireReadable(Fold fold) {
        if (fold.state() == State.UNREADABLE) {
            throw new IllegalStateException("The report journal holds a line that cannot be read: "
                    + fold.failingLine());
        }
    }

    /**
     * Removes the intent once the journal holds the reports it owed. A failure to remove it leaves it in place, and the
     * next append writes the same events again — the fold keeps one report per id — so a report is never written twice
     * and never lost; the report the caller asked for is already in the journal and is not reported as failed.
     */
    private void clearIntent(LockTransaction transaction) {
        try {
            intent.clear(transaction);
        } catch (UncheckedIOException _) {
            // the intent stays owed; the next append rewrites the same events, and the fold keeps one report per id
        }
    }

    /**
     * Marks reports read: one report, the ids named and all shown are the same act with another list. Each call
     * appends one {@code read} event, and only for the reports still unread, so marking a report twice changes nothing
     * and appends nothing. The state is the machine's: a report read on one device is read on every device.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param reportIds   the reports to mark read
     * @param channel     the channel the operator marked them in
     * @param deviceId    the paired web device, {@code null} outside the web channel
     * @return the {@code read} event that was appended; empty when every named report was read already
     * @throws UnknownReportException  if a named report is not in the journal; the exception carries its id
     * @throws IllegalArgumentException if a report id is {@code null} or the channel is not the contract's
     * @throws IllegalStateException   if the journal holds a line it cannot read
     */
    public Optional<ReportEvent> markRead(LockTransaction transaction, AuditSink auditSink, List<ReportId> reportIds,
            ReportChannel channel, @Nullable String deviceId) {
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(reportIds, REPORT_IDS);
        Objects.requireNonNull(channel, "channel");
        recoverRewrite(transaction);
        recoverOwed(transaction, auditSink);
        var fold = fold(store.read(transaction));
        requireReadable(fold);
        var unread = new LinkedHashSet<ReportId>();
        for (var reportId : reportIds) {
            if (reportId == null) {
                throw new IllegalArgumentException(NULL_REPORT_ID);
            }
            var report = fold.report(reportId)
                    .orElseThrow(() -> new UnknownReportException(reportId));
            if (report.unread()) {
                unread.add(reportId);
            }
        }
        return appendMark(transaction, auditSink, ReportEvent.Event.READ, unread, channel, deviceId);
    }

    /**
     * Takes the reading of reports back: each of them is unread again, as it was sent. One call appends one
     * {@code unread} event, and only for the reports that are read, so taking a report back twice changes nothing and
     * appends nothing. A named report the journal does not hold, one the cleanup deleted among them, is passed over: an
     * operator who takes back what the cleanup removed meanwhile gets the others back and no refusal.
     *
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param reportIds   the reports to mark unread
     * @param channel     the channel the operator took the reading back in
     * @param deviceId    the paired web device, {@code null} outside the web channel
     * @return the {@code unread} event that was appended; empty when none of the named reports is read
     * @throws IllegalArgumentException if a report id is {@code null}
     * @throws IllegalStateException    if the journal holds a line it cannot read
     */
    public Optional<ReportEvent> markUnread(LockTransaction transaction, AuditSink auditSink,
            List<ReportId> reportIds, ReportChannel channel, @Nullable String deviceId) {
        Objects.requireNonNull(transaction, TRANSACTION);
        Objects.requireNonNull(reportIds, REPORT_IDS);
        Objects.requireNonNull(channel, "channel");
        recoverRewrite(transaction);
        recoverOwed(transaction, auditSink);
        var fold = fold(store.read(transaction));
        requireReadable(fold);
        var read = new LinkedHashSet<ReportId>();
        for (var reportId : reportIds) {
            if (reportId == null) {
                throw new IllegalArgumentException(NULL_REPORT_ID);
            }
            if (fold.report(reportId).filter(report -> !report.unread()).isPresent()) {
                read.add(reportId);
            }
        }
        return appendMark(transaction, auditSink, ReportEvent.Event.UNREAD, read, channel, deviceId);
    }

    /**
     * Appends the one event of a marking.
     *
     * @return the event; empty, and nothing appended, when the marking changes no report
     */
    private Optional<ReportEvent> appendMark(LockTransaction transaction, AuditSink auditSink,
            ReportEvent.Event marking, Set<ReportId> changed, ReportChannel channel, @Nullable String deviceId) {
        if (changed.isEmpty()) {
            return Optional.empty();
        }
        var event = ReportEvent.builder()
                .formatVersion(ReportEvent.FORMAT_VERSION)
                .event(marking)
                .at(clock.instant())
                .reportIds(List.copyOf(changed))
                .channel(channel)
                .deviceId(deviceId)
                .build();
        appendAll(transaction, auditSink, List.of(event));
        return Optional.of(event);
    }

    /**
     * @param content a read of the journal
     * @return the fold of the readable lines, the refused lines and the journal's state
     */
    private Fold fold(JsonlStoreFile.Content content) {
        var refused = new ArrayList<Refused<ReportEvent>>();
        var reports = new LinkedHashMap<ReportId, Report>();
        @Nullable Long failingLine = null;
        for (var entry : content.decode(ReportEvent.FORMAT_VERSION,
                line -> ReportEventCodec.read(store.store(), line))) {
            if (entry instanceof Refused<ReportEvent> refusedLine) {
                refused.add(refusedLine);
                failingLine = failingLine == null ? refusedLine.line() : failingLine;
                continue;
            }
            var event = ((Accepted<ReportEvent>) entry).value();
            switch (event.event()) {
                case REPORT -> reports.putIfAbsent(Objects.requireNonNull(event.reportId()),
                        Report.of(event));
                case READ -> event.reportIds().forEach(reportId -> {
                    var report = reports.get(reportId);
                    if (report != null) {
                        reports.put(reportId, report.read(event));
                    }
                });
                case UNREAD -> event.reportIds()
                        .forEach(reportId -> reports.computeIfPresent(reportId, (_, report) -> report.takenBack()));
                case DELETED -> event.reportIds().forEach(reports::remove);
            }
        }
        var folded = List.copyOf(reports.values());
        if (failingLine != null) {
            return new Fold(State.UNREADABLE, folded, refused, failingLine);
        }
        if (folded.isEmpty()) {
            return new Fold(State.EMPTY_FILE, folded, refused, null);
        }
        var allRead = folded.stream().noneMatch(Report::unread);
        return new Fold(allRead ? State.ALL_READ : State.REPORTS, folded, refused, null);
    }

    /** @return the highest report number the journal and its intent have ever carried; 0 if it holds none */
    private long nextNumber(JsonlStoreFile.Content content) {
        var highest = 0L;
        for (var event : events(content)) {
            if (event.reportId() != null) {
                highest = Math.max(highest, event.reportId().number());
            }
            if (event.lastReportId() != null) {
                highest = Math.max(highest, event.lastReportId().number());
            }
        }
        for (var owed : intent.read()) {
            if (owed.reportId() != null) {
                highest = Math.max(highest, owed.reportId().number());
            }
        }
        return highest;
    }

    private List<ReportEvent> events(JsonlStoreFile.Content content) {
        var events = new ArrayList<ReportEvent>();
        for (var entry : content.decode(ReportEvent.FORMAT_VERSION,
                line -> ReportEventCodec.read(store.store(), line))) {
            if (entry instanceof Accepted<ReportEvent> accepted) {
                events.add(accepted.value());
            }
        }
        return events;
    }

    private void appendAll(LockTransaction transaction, AuditSink auditSink, List<ReportEvent> events) {
        var block = new ByteArrayOutputStream();
        for (var event : events) {
            block.writeBytes(ReportEventCodec.write(event));
            block.write('\n');
        }
        store.append(transaction, block.toByteArray(), auditSink);
    }

    /**
     * The state of the whole journal (Store Schemas § Report Journal): the empty states and the unreadable one are
     * distinct results and are never read as each other.
     *
     * @since 0.1
     */
    public enum State {
        /** The journal file does not exist. */
        NO_FILE,
        /** The journal exists and holds no report. */
        EMPTY_FILE,
        /** The journal holds at least one unread report. */
        REPORTS,
        /** The journal holds reports and every one of them is read. */
        ALL_READ,
        /** At least one complete line cannot be read. */
        UNREADABLE
    }

    /**
     * One report as the fold establishes it: the members of its {@code report} event and, while it is read, the
     * {@code read_at}, the channel and the device of the {@code read} event that marked it.
     *
     * @param reportId  the store-assigned identity
     * @param kind      the kind of the report
     * @param from      where the report came from
     * @param subject   the one-line text of the report
     * @param body      the longer text of the report
     * @param createdAt the sink-call instant the journal stamped the report
     * @param sentAt    the instant the journal appended the report
     * @param detail    the local-API path of the report's detail; {@code null} where it has none
     * @param readAt    the instant the report was marked read; {@code null} while it is unread
     * @param channel   the channel the report was marked read in; {@code null} while it is unread
     * @param deviceId  the paired web device of a web read; {@code null} otherwise
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Report(ReportId reportId, ReportKind kind, ReportFrom from, ReportText subject, ReportText body,
    Instant createdAt, Instant sentAt, @Nullable String detail, @Nullable Instant readAt,
    @Nullable ReportChannel channel, @Nullable String deviceId) {

        /**
         * @throws NullPointerException if a member that every report carries is {@code null}
         */
        public Report {
            Objects.requireNonNull(reportId, REPORT_ID);
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(subject, "subject");
            Objects.requireNonNull(body, "body");
            Objects.requireNonNull(createdAt, "createdAt");
            Objects.requireNonNull(sentAt, "sentAt");
        }

        /**
         * @param event a {@code report} event
         * @return the report it establishes, unread
         */
        static Report of(ReportEvent event) {
            return Report.builder()
                    .reportId(Objects.requireNonNull(event.reportId(), REPORT_ID))
                    .kind(Objects.requireNonNull(event.kind(), "kind"))
                    .from(Objects.requireNonNull(event.from(), "from"))
                    .subject(Objects.requireNonNull(event.subject(), "subject"))
                    .body(Objects.requireNonNull(event.body(), "body"))
                    .createdAt(Objects.requireNonNull(event.createdAt(), "createdAt"))
                    .sentAt(Objects.requireNonNull(event.sentAt(), "sentAt"))
                    .detail(event.detail())
                    .build();
        }

        Report read(ReportEvent event) {
            return toBuilder()
                    .readAt(readAt == null ? event.at() : readAt)
                    .channel(channel == null ? event.channel() : channel)
                    .deviceId(deviceId == null ? event.deviceId() : deviceId)
                    .build();
        }

        /** @return the report as it was sent, without what its reading recorded */
        Report takenBack() {
            return toBuilder().readAt(null).channel(null).deviceId(null).build();
        }

        /** @return whether the report is still unread */
        public boolean unread() {
            return readAt == null;
        }
    }

    /**
     * What a fold found.
     *
     * @param state       the state of the whole journal
     * @param reports     every reported report, in the order of its {@code report} event
     * @param refused     the refused lines, in the order of the journal
     * @param failingLine the first line that makes the journal unreadable; {@code null} when it is readable
     * @since 0.1
     */
    @Builder
    public record Fold(State state, List<Report> reports, List<Refused<ReportEvent>> refused,
    @Nullable Long failingLine) {

        /** @throws NullPointerException if a value is {@code null} */
        public Fold {
            Objects.requireNonNull(state, "state");
            reports = List.copyOf(Objects.requireNonNull(reports, "reports"));
            refused = List.copyOf(Objects.requireNonNull(refused, "refused"));
        }

        /**
         * @param reportId a report
         * @return the report; empty if the fold establishes none of that id
         */
        public Optional<Report> report(ReportId reportId) {
            Objects.requireNonNull(reportId, REPORT_ID);
            return reports.stream().filter(report -> report.reportId().equals(reportId)).findFirst();
        }

        /** @return the unread reports, in the order of the journal */
        public List<Report> unread() {
            return reports.stream().filter(Report::unread).toList();
        }
    }
}
