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

import static de.planmarshall.core.store.StrictJson.FIELD_FORMAT_VERSION;
import static de.planmarshall.core.store.StrictJson.instant;
import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.map;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;
import static de.planmarshall.core.store.StrictJson.writeInstant;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ReportEvent.Event;

/**
 * Reads and writes one {@link ReportEvent} of the report journal (PM-WF-21, Store Schemas § Report Journal).
 * <p>
 * The reader accepts exactly one shape through {@link StrictJson}: the {@code format_version} first, then every member
 * at most once, only the declared members, one JSON type per member, the members its event requires, and the rules of
 * {@link ReportEvent}. The two members the schema requires while allowing a {@code null} — the report's {@code detail}
 * and the {@code device_id} of a reading and of one taken back — must be present and may be {@code null}. Whatever does
 * not parse is a {@link StoreRefusal} naming the file.
 * <p>
 * The writer writes every member in the order of the schema: the members the event requires always, a required
 * {@code null} as {@code null}, and every other member only when the record holds it, so the same record always gives
 * the same bytes.
 *
 * @since 0.1
 */
@UtilityClass
public class ReportEventCodec {

    private static final String RECORD = "report event";

    /** The message of a refused value: what was read, and why its record refused it. */
    private static final String REFUSED_VALUE = "%s: %s";

    private static final String FIELD_EVENT = "event";
    private static final String FIELD_AT = "at";
    private static final String FIELD_REPORT_ID = "report_id";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_FROM = "from";
    private static final String FIELD_SUBJECT = "subject";
    private static final String FIELD_BODY = "body";
    private static final String FIELD_CREATED_AT = "created_at";
    private static final String FIELD_SENT_AT = "sent_at";
    private static final String FIELD_DETAIL = "detail";
    private static final String FIELD_REPORT_IDS = "report_ids";
    private static final String FIELD_CHANNEL = "channel";
    private static final String FIELD_DEVICE_ID = "device_id";
    private static final String FIELD_JOB_ID = "job_id";
    private static final String FIELD_LAST_REPORT_ID = "last_report_id";
    private static final String FIELD_PROJECT_ID = "project_id";
    private static final String FIELD_EPIC_ID = "epic_id";
    private static final String FIELD_PLAN_ID = "plan_id";
    private static final String FIELD_KEY = "key";
    private static final String FIELD_ARGS = "args";

    /** The members of a report event, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_EVENT, FIELD_AT, FIELD_REPORT_ID,
            FIELD_KIND, FIELD_FROM, FIELD_SUBJECT, FIELD_BODY, FIELD_CREATED_AT, FIELD_SENT_AT, FIELD_DETAIL,
            FIELD_REPORT_IDS, FIELD_CHANNEL, FIELD_DEVICE_ID, FIELD_JOB_ID, FIELD_LAST_REPORT_ID);

    /** The members every event requires, in the order of the schema. */
    public static final List<String> REQUIRED = List.of(FIELD_FORMAT_VERSION, FIELD_EVENT, FIELD_AT);

    /** The members each event requires beside the ones every event has, in the order of its condition. */
    public static final Map<Event, List<String>> REQUIRED_BY_EVENT = Map.of(
            Event.REPORT, List.of(FIELD_REPORT_ID, FIELD_KIND, FIELD_FROM, FIELD_SUBJECT, FIELD_BODY, FIELD_CREATED_AT,
                    FIELD_SENT_AT, FIELD_DETAIL),
            Event.READ, List.of(FIELD_REPORT_IDS, FIELD_CHANNEL, FIELD_DEVICE_ID),
            Event.UNREAD, List.of(FIELD_REPORT_IDS, FIELD_CHANNEL, FIELD_DEVICE_ID),
            Event.DELETED, List.of(FIELD_REPORT_IDS, FIELD_JOB_ID, FIELD_LAST_REPORT_ID));

    /** The members of the origin object, in the order of the schema. */
    public static final List<String> FROM_MEMBERS = List.of(FIELD_PROJECT_ID, FIELD_EPIC_ID, FIELD_PLAN_ID);

    /** The members of a text object, in the order of the schema. */
    public static final List<String> TEXT_MEMBERS = List.of(FIELD_KEY, FIELD_ARGS);

    /**
     * @param event a report event
     * @return the event as one JSON object, UTF-8 encoded, without a newline
     */
    public static byte[] write(ReportEvent event) {
        Objects.requireNonNull(event, FIELD_EVENT);
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            write(generator, event);
        } catch (IOException e) {
            throw new UncheckedIOException("A report event cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document one event, UTF-8 encoded
     * @return the event
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a report
     *                      event
     */
    public static ReportEvent read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, ReportEvent.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(REFUSED_VALUE.formatted(RECORD, e.getMessage()), e);
            }
        });
    }

    private static void write(JsonGenerator generator, ReportEvent event) throws IOException {
        var required = Set.copyOf(REQUIRED_BY_EVENT.get(event.event()));
        generator.writeStartObject();
        generator.writeNumberField(FIELD_FORMAT_VERSION, ReportEvent.FORMAT_VERSION);
        generator.writeStringField(FIELD_EVENT, event.event().wireName());
        writeInstant(generator, FIELD_AT, event.at());
        writeText(generator, required, FIELD_REPORT_ID, event.reportId() == null ? null : event.reportId().value());
        writeText(generator, required, FIELD_KIND, event.kind() == null ? null : event.kind().wireName());
        if (event.from() != null) {
            writeFrom(generator, event.from());
        }
        if (event.subject() != null) {
            generator.writeObjectFieldStart(FIELD_SUBJECT);
            writeTextObject(generator, event.subject());
            generator.writeEndObject();
        }
        if (event.body() != null) {
            generator.writeObjectFieldStart(FIELD_BODY);
            writeTextObject(generator, event.body());
            generator.writeEndObject();
        }
        if (event.createdAt() != null) {
            writeInstant(generator, FIELD_CREATED_AT, event.createdAt());
        }
        if (event.sentAt() != null) {
            writeInstant(generator, FIELD_SENT_AT, event.sentAt());
        }
        writeText(generator, required, FIELD_DETAIL, event.detail());
        if (event.reportIds() != null) {
            generator.writeArrayFieldStart(FIELD_REPORT_IDS);
            for (var id : event.reportIds()) {
                generator.writeString(id.value());
            }
            generator.writeEndArray();
        }
        if (event.channel() != null) {
            generator.writeStringField(FIELD_CHANNEL, event.channel().wireName());
        }
        writeText(generator, required, FIELD_DEVICE_ID, event.deviceId());
        if (event.jobId() != null) {
            generator.writeStringField(FIELD_JOB_ID, event.jobId());
        }
        if (event.lastReportId() != null) {
            generator.writeStringField(FIELD_LAST_REPORT_ID, event.lastReportId().value());
        }
        generator.writeEndObject();
    }

    private static void writeFrom(JsonGenerator generator, ReportFrom from) throws IOException {
        generator.writeObjectFieldStart(FIELD_FROM);
        if (from.projectId() == null) {
            generator.writeNullField(FIELD_PROJECT_ID);
        } else {
            generator.writeStringField(FIELD_PROJECT_ID, from.projectId());
        }
        if (from.epicId() != null) {
            generator.writeStringField(FIELD_EPIC_ID, from.epicId());
        }
        if (from.planId() != null) {
            generator.writeStringField(FIELD_PLAN_ID, from.planId());
        }
        generator.writeEndObject();
    }

    /** Writes the members of a text object; the caller writes the field name and the object's ends. */
    private static void writeTextObject(JsonGenerator generator, ReportText text) throws IOException {
        generator.writeStringField(FIELD_KEY, text.key());
        generator.writeObjectFieldStart(FIELD_ARGS);
        for (var argument : text.args().entrySet()) {
            generator.writeStringField(argument.getKey(), argument.getValue());
        }
        generator.writeEndObject();
    }

    /** Writes a member: always when the event requires it, a {@code null} as {@code null}; else only if held. */
    private static void writeText(JsonGenerator generator, Set<String> required, String field, @Nullable String value)
            throws IOException {
        if (value != null) {
            generator.writeStringField(field, value);
        } else if (required.contains(field)) {
            generator.writeNullField(field);
        }
    }

    private static ReportEvent readDocument(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        var builder = ReportEvent.builder();
        var seen = new HashSet<String>();
        @Nullable Event event = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> builder.formatVersion((int) integer(parser, field));
                case FIELD_EVENT -> {
                    event = declared(Event.of(string(parser, field)), field);
                    builder.event(event);
                }
                case FIELD_AT -> builder.at(instant(parser, field));
                case FIELD_REPORT_ID -> builder.reportId(new ReportId(string(parser, field)));
                case FIELD_KIND -> builder.kind(declared(ReportKind.of(string(parser, field)), field));
                case FIELD_FROM -> builder.from(readFrom(parser));
                case FIELD_SUBJECT -> builder.subject(readText(parser, field));
                case FIELD_BODY -> builder.body(readText(parser, field));
                case FIELD_CREATED_AT -> builder.createdAt(instant(parser, field));
                case FIELD_SENT_AT -> builder.sentAt(instant(parser, field));
                case FIELD_DETAIL -> builder.detail(nullableString(parser, field).orElse(null));
                case FIELD_REPORT_IDS -> builder.reportIds(readIds(parser, field));
                case FIELD_CHANNEL -> builder.channel(declared(ReportChannel.of(string(parser, field)), field));
                case FIELD_DEVICE_ID -> builder.deviceId(nullableString(parser, field).orElse(null));
                case FIELD_JOB_ID -> builder.jobId(string(parser, field));
                case FIELD_LAST_REPORT_ID -> builder.lastReportId(new ReportId(string(parser, field)));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, REQUIRED.toArray(String[]::new));
        var declaredEvent = Objects.requireNonNull(event, FIELD_EVENT);
        requireFields(seen, "%s event".formatted(declaredEvent.wireName()),
                REQUIRED_BY_EVENT.get(declaredEvent).toArray(String[]::new));
        onlyOf(seen, declaredEvent, FIELD_DETAIL);
        onlyOf(seen, declaredEvent, FIELD_DEVICE_ID);
        return builder.build();
    }

    /**
     * Refuses a member whose value is {@code null} on an event that does not require it: the two members the schema
     * requires while allowing a {@code null} are present exactly on the events that require them.
     */
    private static void onlyOf(Set<String> seen, Event event, String member) {
        if (seen.contains(member) && !REQUIRED_BY_EVENT.get(event).contains(member)) {
            throw unreadable("'%s' does not belong to a %s event".formatted(member, event.wireName()));
        }
    }

    private static ReportFrom readFrom(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_FROM);
        @Nullable String projectId = null;
        @Nullable String epicId = null;
        @Nullable String planId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PROJECT_ID -> projectId = nullableString(parser, field).orElse(null);
                case FIELD_EPIC_ID -> epicId = string(parser, field);
                case FIELD_PLAN_ID -> planId = string(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, FIELD_FROM, FIELD_PROJECT_ID);
        return new ReportFrom(projectId, epicId, planId);
    }

    private static ReportText readText(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        @Nullable String key = null;
        @Nullable Map<String, String> args = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_KEY -> key = string(parser, field);
                case FIELD_ARGS -> args = map(parser, field, StrictJson::string);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, TEXT_MEMBERS.toArray(String[]::new));
        return new ReportText(key, args);
    }

    private static List<ReportId> readIds(JsonParser parser, String field) throws IOException {
        return StrictJson.array(parser, field, (values, name) -> new ReportId(string(values, name)));
    }

    private static <T> T declared(Optional<T> value, String field) {
        return value.orElseThrow(() -> unreadable("'%s' has an undeclared value".formatted(field)));
    }
}
