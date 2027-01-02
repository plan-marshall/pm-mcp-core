/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.ReportChannel;
import de.planmarshall.core.store.ReportEvent;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportJournal;

/**
 * The read side of the report journal (PM-WF-21, Runtime &amp; Interaction Model § Reports to the Operator): the unread
 * list, the paged list of every state, the three ways of marking a report read, the taking back of a reading, the opening
 * of a detail, and the payloads of the events the read announces.
 * <p>
 * The service owns no state: every read folds the journal as it is at that moment and every marking goes through the
 * journal's one marking act, {@link ReportJournal#markRead}, which owns the semantics of the act — once per machine,
 * only the reports still unread, never one that arrived since. Its counterpart is {@link ReportJournal#markUnread}. What
 * is this service's is the paging, the grouping and the set a "mark all shown" names: the unread reports the list shows
 * at the moment of the call.
 * <p>
 * The journal is the machine's, so each marking opens a transaction of the lock seam and takes the journal's leaf lock
 * for the write; the reads take no lock and fold the journal as it is at the moment of the read.
 *
 * @since 0.1
 */
public final class ReportService {

    /** The most reports one page hands out. The journal is folded whole on every call; the bound is the answer's. */
    public static final int MAX_PAGE_SIZE = 200;

    private static final String REPORT_IDS_ARGUMENT = "reportIds";

    private static final String CHANNEL_ARGUMENT = "channel";

    /** The order of two reports: newest first, and by the identity where the instants are equal. */
    private static final Comparator<ReportJournal.Report> NEWEST_FIRST = Comparator
            .comparing(ReportJournal.Report::createdAt)
            .thenComparing(ReportJournal.Report::reportId)
            .reversed();

    private final ReportJournal journal;
    private final ReportMarking marking;
    private final LockManager locks;
    private final AuditSink auditSink;
    private final ReportLinks.Projects projects;

    /**
     * @param journal   the report journal of the machine
     * @param locks     the lock seam the marking's transaction is opened in
     * @param auditSink where the journal hands the record of a tail repair over
     * @param projects  where the projects of the machine are, for the state of a report's subject
     */
    public ReportService(ReportJournal journal, LockManager locks, AuditSink auditSink,
            ReportLinks.Projects projects) {
        this(journal, Objects.requireNonNull(journal, "journal")::markRead, locks, auditSink, projects);
    }

    /**
     * @param journal   the report journal of the machine
     * @param marking   the marking act of that journal
     * @param locks     the lock seam the marking's transaction is opened in
     * @param auditSink where the journal hands the record of a tail repair over
     * @param projects  where the projects of the machine are
     */
    ReportService(ReportJournal journal, ReportMarking marking, LockManager locks, AuditSink auditSink,
            ReportLinks.Projects projects) {
        this.journal = Objects.requireNonNull(journal, "journal");
        this.marking = Objects.requireNonNull(marking, "marking");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.projects = Objects.requireNonNull(projects, "projects");
    }

    /**
     * @return the unread reports, newest first, grouped by project, epic and plan, with their count
     */
    public ReportList unread() {
        return ReportList.of(links(journal.fold().unread()));
    }

    /**
     * One page of every report the journal holds, read or unread, newest first.
     *
     * @param cursor the identity of the last report of the previous page; {@code null} for the first page
     * @param limit  the most reports the page holds
     * @return the page, with the cursor of the next one and the count of the unread reports
     * @throws IllegalArgumentException if the limit is not between 1 and {@value #MAX_PAGE_SIZE}, or the cursor names no
     *                                  report of the journal
     */
    public Page page(@Nullable String cursor, int limit) {
        if (limit < 1 || limit > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("A page holds 1 to " + MAX_PAGE_SIZE + " reports, not " + limit);
        }
        var fold = journal.fold();
        var all = new ArrayList<ReportJournal.Report>(fold.reports());
        all.sort(NEWEST_FIRST);
        var start = 0;
        if (cursor != null) {
            var index = indexOf(all, cursor);
            if (index < 0) {
                throw new IllegalArgumentException("The cursor names no report of the journal: " + cursor);
            }
            start = index + 1;
        }
        var end = Math.min(start + limit, all.size());
        var shown = links(all.subList(start, end));
        var next = end < all.size() && !shown.isEmpty() ? shown.getLast().reportId().value() : null;
        return new Page(shown, next, fold.unread().size());
    }

    /**
     * Marks exactly the reports the caller names read, in the channel and from the device it names.
     *
     * @param reportIds the reports to mark read
     * @param channel   the channel the operator marked them in
     * @param deviceId  the paired web device; {@code null} outside the web channel
     * @return the payload of the {@code report.read} event the marking appended; empty when every named report was
     *         read already, because the journal appends no event then
     * @throws IllegalArgumentException if the list is empty or a named report is not in the journal
     */
    public Optional<Announcement> mark(List<ReportId> reportIds, ReportChannel channel, @Nullable String deviceId) {
        Objects.requireNonNull(reportIds, REPORT_IDS_ARGUMENT);
        Objects.requireNonNull(channel, CHANNEL_ARGUMENT);
        if (reportIds.isEmpty()) {
            throw new IllegalArgumentException("A marking names at least one report");
        }
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return marking.markRead(transaction, auditSink, reportIds, channel, deviceId)
                    .map(Announcement::read);
        }
    }

    /**
     * Marks one report read.
     *
     * @param reportId the report
     * @param channel  the channel the operator marked it in
     * @param deviceId the paired web device; {@code null} outside the web channel
     * @return the payload of the {@code report.read} event; empty when the report was read already
     * @throws IllegalArgumentException if the report is not in the journal
     */
    public Optional<Announcement> mark(ReportId reportId, ReportChannel channel, @Nullable String deviceId) {
        Objects.requireNonNull(reportId, "reportId");
        return mark(List.of(reportId), channel, deviceId);
    }

    /**
     * Marks every report the unread list shows read: the unread reports of the journal at the moment of the call.
     *
     * @param channel  the channel the operator marked them in
     * @param deviceId the paired web device; {@code null} outside the web channel
     * @return the payload of the {@code report.read} event; empty when no report is unread
     */
    public Optional<Announcement> markAllShown(ReportChannel channel, @Nullable String deviceId) {
        var shown = journal.fold().unread();
        if (shown.isEmpty()) {
            return Optional.empty();
        }
        return mark(shown.stream().map(ReportJournal.Report::reportId).toList(), channel, deviceId);
    }

    /**
     * Takes the reading of the named reports back, in the channel and from the device it names: each of them is unread
     * again and counts as such. A named report the journal does not hold is passed over, unlike by {@link #mark}.
     *
     * @param reportIds the reports to mark unread
     * @param channel   the channel the operator took the reading back in
     * @param deviceId  the paired web device; {@code null} outside the web channel
     * @return the payload of the {@code report.unread} event the act appended, which names the reports that changed;
     *         empty when none of the named reports was read, because the journal appends no event then
     * @throws IllegalArgumentException if the list is empty
     */
    public Optional<Announcement> markUnread(List<ReportId> reportIds, ReportChannel channel,
            @Nullable String deviceId) {
        Objects.requireNonNull(reportIds, REPORT_IDS_ARGUMENT);
        Objects.requireNonNull(channel, CHANNEL_ARGUMENT);
        if (reportIds.isEmpty()) {
            throw new IllegalArgumentException("Taking a reading back names at least one report");
        }
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return journal.markUnread(transaction, auditSink, reportIds, channel, deviceId)
                    .map(Announcement::unread);
        }
    }

    /**
     * Opens the detail of one report and marks it read through the same marking act: the report the operator looked at
     * is read afterwards, whichever way the detail was reached.
     *
     * @param reportId the report
     * @param channel  the channel the operator opened the detail in
     * @param deviceId the paired web device; {@code null} outside the web channel
     * @return the representation of the report; empty when the journal holds no report of that identity
     */
    public Optional<ReportLinks> open(ReportId reportId, ReportChannel channel, @Nullable String deviceId) {
        Objects.requireNonNull(reportId, "reportId");
        Objects.requireNonNull(channel, CHANNEL_ARGUMENT);
        var report = journal.fold().report(reportId);
        if (report.isEmpty()) {
            return Optional.empty();
        }
        var links = ReportLinks.of(report.get(), projects);
        mark(reportId, channel, deviceId);
        return journal.fold().report(reportId).map(read -> ReportLinks.of(read, projects))
                .or(() -> Optional.of(links));
    }

    /**
     * @param reports the reports, in the order of the journal
     * @return their representation, in that order
     */
    private List<ReportLinks> links(List<ReportJournal.Report> reports) {
        return reports.stream().map(report -> ReportLinks.of(report, projects)).toList();
    }

    /**
     * @param reports the reports, newest first
     * @param cursor  the identity of one of them
     * @return its index, or -1 when no report of the page carries the identity
     */
    private static int indexOf(List<ReportJournal.Report> reports, String cursor) {
        for (var index = 0; index < reports.size(); index++) {
            if (reports.get(index).reportId().value().equals(cursor)) {
                return index;
            }
        }
        return -1;
    }

    /**
     * One page of the paged list.
     *
     * @param reports     the reports of the page, newest first
     * @param nextCursor  the cursor of the next page; {@code null} on the last page
     * @param unreadCount the number of unread reports the journal holds
     * @since 0.1
     */
    public record Page(List<ReportLinks> reports, @Nullable String nextCursor, int unreadCount) {

        /** @throws NullPointerException if the reports are {@code null} */
        public Page {
            reports = List.copyOf(Objects.requireNonNull(reports, "reports"));
        }
    }

    /**
     * The payload of an event of the read, carrying the reports the event names: the one identity of a
     * {@code report.sent} event, and the identities a {@code report.read} or a {@code report.unread} event marked.
     *
     * @param event the wire name of the event
     * @param ids   the reports the event names
     * @since 0.1
     */
    public record Announcement(String event, List<ReportId> ids) {

        /** The event that announces one report the journal appended. */
        public static final String SENT_EVENT = "report.sent";

        /** The event that announces the reports a marking marked read. */
        public static final String READ_EVENT = "report.read";

        /** The event that announces the reports whose read was taken back. */
        public static final String UNREAD_EVENT = "report.unread";

        /** The name of the event in every null check of the payload. */
        private static final String PARAMETER_EVENT = "event";

        /** @throws NullPointerException if a value is {@code null} */
        public Announcement {
            Objects.requireNonNull(event, PARAMETER_EVENT);
            ids = List.copyOf(Objects.requireNonNull(ids, "ids"));
        }

        /**
         * @param event a {@code report} event the journal appended
         * @return the payload of the {@code report.sent} event for it
         * @throws IllegalArgumentException if the event is no {@code report} event
         */
        public static Announcement sent(ReportEvent event) {
            Objects.requireNonNull(event, PARAMETER_EVENT);
            if (event.event() != ReportEvent.Event.REPORT || event.reportId() == null) {
                throw new IllegalArgumentException("Only a report event announces a sent report");
            }
            return new Announcement(SENT_EVENT, List.of(event.reportId()));
        }

        /**
         * @param event a {@code read} event the journal appended
         * @return the payload of the {@code report.read} event for it
         * @throws IllegalArgumentException if the event is no {@code read} event
         */
        public static Announcement read(ReportEvent event) {
            Objects.requireNonNull(event, PARAMETER_EVENT);
            if (event.event() != ReportEvent.Event.READ) {
                throw new IllegalArgumentException("Only a read event announces a marking");
            }
            return new Announcement(READ_EVENT, Objects.requireNonNull(event.reportIds(), REPORT_IDS_ARGUMENT));
        }

        /**
         * @param event an {@code unread} event the journal appended
         * @return the payload of the {@code report.unread} event for it
         * @throws IllegalArgumentException if the event is no {@code unread} event
         */
        public static Announcement unread(ReportEvent event) {
            Objects.requireNonNull(event, PARAMETER_EVENT);
            if (event.event() != ReportEvent.Event.UNREAD) {
                throw new IllegalArgumentException("Only an unread event announces a reading taken back");
            }
            return new Announcement(UNREAD_EVENT, Objects.requireNonNull(event.reportIds(), REPORT_IDS_ARGUMENT));
        }
    }
}
