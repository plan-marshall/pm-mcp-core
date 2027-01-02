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

import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One event of the report journal {@code state/reports.jsonl} (PM-WF-21, Store Schemas § Report Journal): a report sent,
 * reports marked read, a reading taken back, or read reports the cleanup deleted. A report's state, unread or read, is
 * the fold of its events; the journal is never rewritten.
 * <p>
 * Every member is the member of the schema file {@code de/planmarshall/core/store/report-event.schema.json} in that
 * file's order; {@code ReportEventSchemaParityTest} holds the record and the file together. Which members belong to
 * which event, and which an event requires, is the schema's conditional {@code required} lists:
 * <ul>
 * <li>{@link Event#REPORT}: the id, the kind, the origin, the two texts, both instants and the detail, which is
 * {@code null} where the report has none;</li>
 * <li>{@link Event#READ}: the ids marked read, the channel, and the device, which is {@code null} outside the web
 * channel;</li>
 * <li>{@link Event#UNREAD}: the ids whose reading was taken back, with the channel and the device it was taken back in,
 * under the rules of {@link Event#READ};</li>
 * <li>{@link Event#DELETED}: the ids deleted, the cleanup job and the highest id the journal ever allocated.</li>
 * </ul>
 * A member is refused on every event it does not belong to, so a forged line cannot carry a state the catalogue does not
 * know. The two members the schema requires while allowing a {@code null} are the report's {@code detail} and the
 * {@code device_id} of a reading and of one taken back: they are written as {@code null} and are absent from every
 * record of the other events.
 *
 * @param formatVersion the format version of the document; 1
 * @param event         the event of the report journal
 * @param at            when the event was appended
 * @param reportId      the report's store-assigned identity; {@code report} events only
 * @param kind          the kind of the report; {@code report} events only
 * @param from          where the report came from; {@code report} events only
 * @param subject       the one-line text of the report; {@code report} events only
 * @param body          the longer text of the report; {@code report} events only
 * @param createdAt     the sink-call instant the journal stamped the report; {@code report} events only
 * @param sentAt        the instant the journal appended the report, when a client could first read it; {@code report}
 *                      events only
 * @param detail        the local-API path of the report's detail, {@code null} where it has none; {@code report} events
 *                      only
 * @param reportIds     the reports the event is about; {@code read}, {@code unread} and {@code deleted} events
 * @param channel       the channel the reports were marked in; {@code read} and {@code unread} events only
 * @param deviceId      the paired web device, {@code dev-} and 12 hex digits, {@code null} outside the web channel;
 *                      {@code read} and {@code unread} events only
 * @param jobId         the cleanup job that deleted the reports, {@code cln-} and digits; {@code deleted} events only
 * @param lastReportId  the highest id the journal ever allocated; {@code deleted} events only
 * @since 0.1
 */
@Builder(toBuilder = true)
public record ReportEvent(int formatVersion, Event event, Instant at, @Nullable ReportId reportId,
@Nullable ReportKind kind, @Nullable ReportFrom from, @Nullable ReportText subject, @Nullable ReportText body,
@Nullable Instant createdAt, @Nullable Instant sentAt, @Nullable String detail, @Nullable List<ReportId> reportIds,
@Nullable ReportChannel channel, @Nullable String deviceId, @Nullable String jobId, @Nullable ReportId lastReportId) {

    /** The one format version of the report-event document. */
    public static final int FORMAT_VERSION = 1;

    /** The grammar of a device id, the schema file's pattern character for character. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern DEVICE_ID = Pattern.compile("^dev-[0-9a-f]{12}$");

    /** The grammar of a cleanup job id, the schema file's pattern character for character. */
    @SuppressWarnings("java:S6353") // the schema file's pattern character for character; the parity test pins it
    static final Pattern JOB_ID = Pattern.compile("^cln-[0-9]{4,}$");

    private static final Set<Event> REPORT = Set.of(Event.REPORT);
    private static final Set<Event> MARKINGS = Set.of(Event.READ, Event.UNREAD);
    private static final Set<Event> DELETED = Set.of(Event.DELETED);
    private static final Set<Event> NAMES_REPORTS = Set.of(Event.READ, Event.UNREAD, Event.DELETED);

    /**
     * @throws NullPointerException     if the event or the instant is {@code null}
     * @throws IllegalArgumentException if the format version is another one, a member is present on an event it does
     *                                  not belong to, an event lacks a member it requires, an id list is empty or names
     *                                  a report twice, or a device or job id is outside its grammar
     */
    public ReportEvent {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException("'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        Objects.requireNonNull(event, "event");
        Objects.requireNonNull(at, "at");
        requiredOn(event, REPORT, reportId, "report_id");
        requiredOn(event, REPORT, kind, "kind");
        requiredOn(event, REPORT, from, "from");
        requiredOn(event, REPORT, subject, "subject");
        requiredOn(event, REPORT, body, "body");
        requiredOn(event, REPORT, createdAt, "created_at");
        requiredOn(event, REPORT, sentAt, "sent_at");
        onlyOn(event, REPORT, detail, "detail");
        requiredOn(event, NAMES_REPORTS, reportIds, "report_ids");
        requiredOn(event, MARKINGS, channel, "channel");
        onlyOn(event, MARKINGS, deviceId, "device_id");
        requiredOn(event, DELETED, jobId, "job_id");
        requiredOn(event, DELETED, lastReportId, "last_report_id");
        if (reportIds != null) {
            var copied = List.copyOf(reportIds);
            if (copied.isEmpty()) {
                throw new IllegalArgumentException("'report_ids' names at least one report");
            }
            if (new HashSet<>(copied).size() != copied.size()) {
                throw new IllegalArgumentException("'report_ids' names a report once");
            }
            reportIds = copied;
        }
        if (deviceId != null && (channel != ReportChannel.WEB || !DEVICE_ID.matcher(deviceId).matches())) {
            throw new IllegalArgumentException("A device id belongs to the web channel and carries its grammar: "
                    + deviceId);
        }
        if (jobId != null && !JOB_ID.matcher(jobId).matches()) {
            throw new IllegalArgumentException("Not a cleanup job id (cln- and 4 or more digits): " + jobId);
        }
    }

    /**
     * The event of a report journal.
     *
     * @since 0.1
     */
    public enum Event implements WireName {

        /** A report was sent. */
        REPORT,
        /** Reports were marked read. */
        READ,
        /** The reading of reports was taken back: they are unread again. */
        UNREAD,
        /** Read reports were deleted by the cleanup. */
        DELETED;

        @Override
        public String wireName() {
            return name().toLowerCase(Locale.ROOT);
        }

        /**
         * @param wireName a value of the schema file
         * @return the event; empty for an undeclared value
         */
        public static Optional<Event> of(String wireName) {
            return Arrays.stream(values()).filter(value -> value.wireName().equals(wireName)).findFirst();
        }
    }

    /**
     * A value of the document whose name is its constant name in lower case.
     *
     * @since 0.1
     */
    public interface WireName {

        /** @return the name of the value in the document */
        String wireName();
    }

    private static void onlyOn(Event event, Set<Event> events, @Nullable Object member, String name) {
        if (member != null && !events.contains(event)) {
            throw new IllegalArgumentException("'%s' does not belong to a %s event".formatted(name,
                    event.wireName()));
        }
    }

    private static void requiredOn(Event event, Set<Event> events, @Nullable Object member, String name) {
        onlyOn(event, events, member, name);
        if (member == null && events.contains(event) && !allowsNull(event, name)) {
            throw new IllegalArgumentException("A %s event has '%s'".formatted(event.wireName(), name));
        }
    }

    /** The two members the schema requires of their event while allowing a {@code null}: detail and device. */
    private static boolean allowsNull(Event event, String name) {
        return event == Event.REPORT && "detail".equals(name)
                || MARKINGS.contains(event) && "device_id".equals(name);
    }
}
