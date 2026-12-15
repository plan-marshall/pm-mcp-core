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

import de.planmarshall.core.store.CleanupEvent.Channel;
import de.planmarshall.core.store.CleanupEvent.Decision;
import de.planmarshall.core.store.CleanupEvent.DurationSource;
import de.planmarshall.core.store.CleanupEvent.Event;
import de.planmarshall.core.store.CleanupEvent.Item;
import de.planmarshall.core.store.CleanupEvent.ItemRef;
import de.planmarshall.core.store.CleanupEvent.Kind;

/**
 * Reads and writes one {@link CleanupEvent} of the cleanup journal (PM-ARCH-10; Store Schemas § Cleanup Journal).
 * <p>
 * The reader accepts exactly one shape through {@link StrictJson}: the {@code format_version} first, then every member
 * at most once, only the declared members, one JSON type per member, the members its event requires, and the rules of
 * {@link CleanupEvent}. The members the schema requires while allowing a {@code null} — a device id on a decided
 * event, the title and outcome of an item, and the project of an item reference — must be present and may be
 * {@code null}. Whatever does not parse is a {@link StoreRefusal} naming the file.
 * <p>
 * The writer writes every member in the order of the schema: the members the event requires always, a required
 * {@code null} as {@code null}, and every other member only when the record holds it, so the same record always gives
 * the same bytes.
 *
 * @since 0.1
 */
@UtilityClass
public class CleanupEventCodec {

    private static final String RECORD = "cleanup event";
    private static final String REFUSED_VALUE = "%s: %s";

    private static final String FIELD_EVENT = "event";
    private static final String FIELD_JOB_ID = "job_id";
    private static final String FIELD_AT = "at";
    private static final String FIELD_ITEMS = "items";
    private static final String FIELD_DECISION = "decision";
    private static final String FIELD_UNCHECKED = "unchecked";
    private static final String FIELD_REMIND_AT = "remind_at";
    private static final String FIELD_CHANNEL = "channel";
    private static final String FIELD_DEVICE_ID = "device_id";
    private static final String FIELD_REF = "ref";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_ID = "id";
    private static final String FIELD_PROJECT_ID = "project_id";
    private static final String FIELD_TITLE = "title";
    private static final String FIELD_OUTCOME = "outcome";
    private static final String FIELD_ENDED_AT = "ended_at";
    private static final String FIELD_SIZE_BYTES = "size_bytes";
    private static final String FIELD_DURATION_DAYS = "duration_days";
    private static final String FIELD_DURATION_SOURCE = "duration_source";

    /** The members of a cleanup event, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_EVENT, FIELD_JOB_ID, FIELD_AT,
            FIELD_ITEMS, FIELD_DECISION, FIELD_UNCHECKED, FIELD_REMIND_AT, FIELD_CHANNEL, FIELD_DEVICE_ID, FIELD_REF,
            FIELD_REASON);

    /** The members every event requires, in the order of the schema. */
    public static final List<String> REQUIRED = List.of(FIELD_FORMAT_VERSION, FIELD_EVENT, FIELD_JOB_ID, FIELD_AT);

    /** The members each event requires beside the ones every event has, in the order of the schema's conditions. */
    public static final Map<Event, List<String>> REQUIRED_BY_EVENT = Map.of(
            Event.JOB, List.of(FIELD_ITEMS),
            Event.DECIDED, List.of(FIELD_DECISION, FIELD_CHANNEL, FIELD_DEVICE_ID),
            Event.DELETED, List.of(FIELD_REF),
            Event.DELETE_FAILED, List.of(FIELD_REF, FIELD_REASON),
            Event.KEPT, List.of(FIELD_REF),
            Event.RELEASED, List.of(FIELD_REF));

    /** The members of an item reference, in the order of the schema. */
    public static final List<String> ITEM_REF_MEMBERS = List.of(FIELD_KIND, FIELD_ID, FIELD_PROJECT_ID);

    /** The members every item reference requires, in the order of the schema. */
    public static final List<String> ITEM_REF_REQUIRED = ITEM_REF_MEMBERS;

    /** The members of a job's item, in the order of the schema. */
    public static final List<String> ITEM_MEMBERS = List.of(FIELD_REF, FIELD_TITLE, FIELD_OUTCOME, FIELD_ENDED_AT,
            FIELD_SIZE_BYTES, FIELD_DURATION_DAYS, FIELD_DURATION_SOURCE);

    /** The members every job item requires, in the order of the schema. */
    public static final List<String> ITEM_REQUIRED = ITEM_MEMBERS;

    /**
     * @param event a cleanup event
     * @return the event as one JSON object, UTF-8 encoded, without a newline
     */
    public static byte[] write(CleanupEvent event) {
        Objects.requireNonNull(event, FIELD_EVENT);
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, CleanupEvent.FORMAT_VERSION);
            generator.writeStringField(FIELD_EVENT, event.event().wireName());
            generator.writeStringField(FIELD_JOB_ID, event.jobId().value());
            writeInstant(generator, FIELD_AT, event.at());
            if (event.items() != null) {
                generator.writeArrayFieldStart(FIELD_ITEMS);
                for (var item : event.items()) {
                    writeItem(generator, item);
                }
                generator.writeEndArray();
            }
            if (event.decision() != null) {
                generator.writeStringField(FIELD_DECISION, event.decision().wireName());
            }
            if (event.unchecked() != null) {
                generator.writeArrayFieldStart(FIELD_UNCHECKED);
                for (var ref : event.unchecked()) {
                    writeRef(generator, ref);
                }
                generator.writeEndArray();
            }
            if (event.remindAt() != null) {
                writeInstant(generator, FIELD_REMIND_AT, event.remindAt());
            }
            if (event.channel() != null) {
                generator.writeStringField(FIELD_CHANNEL, event.channel().wireName());
            }
            if (event.deviceId() != null) {
                generator.writeStringField(FIELD_DEVICE_ID, event.deviceId());
            } else if (event.event() == Event.DECIDED) {
                generator.writeNullField(FIELD_DEVICE_ID);
            }
            if (event.ref() != null) {
                generator.writeFieldName(FIELD_REF);
                writeRef(generator, event.ref());
            }
            if (event.reason() != null) {
                generator.writeStringField(FIELD_REASON, event.reason());
            }
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("A cleanup event cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document one event, UTF-8 encoded
     * @return the event
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a cleanup
     *                      event
     */
    public static CleanupEvent read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, CleanupEvent.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(REFUSED_VALUE.formatted(RECORD, e.getMessage()), e);
            }
        });
    }

    private static void writeItem(JsonGenerator generator, Item item) throws IOException {
        generator.writeStartObject();
        generator.writeFieldName(FIELD_REF);
        writeRef(generator, item.ref());
        if (item.title() == null) {
            generator.writeNullField(FIELD_TITLE);
        } else {
            generator.writeStringField(FIELD_TITLE, item.title());
        }
        if (item.outcome() == null) {
            generator.writeNullField(FIELD_OUTCOME);
        } else {
            generator.writeStringField(FIELD_OUTCOME, item.outcome());
        }
        writeInstant(generator, FIELD_ENDED_AT, item.endedAt());
        generator.writeNumberField(FIELD_SIZE_BYTES, item.sizeBytes());
        generator.writeNumberField(FIELD_DURATION_DAYS, item.durationDays());
        generator.writeStringField(FIELD_DURATION_SOURCE, item.durationSource().wireName());
        generator.writeEndObject();
    }

    private static void writeRef(JsonGenerator generator, ItemRef ref) throws IOException {
        generator.writeStartObject();
        generator.writeStringField(FIELD_KIND, ref.kind().wireName());
        generator.writeStringField(FIELD_ID, ref.id());
        if (ref.projectId() == null) {
            generator.writeNullField(FIELD_PROJECT_ID);
        } else {
            generator.writeStringField(FIELD_PROJECT_ID, ref.projectId());
        }
        generator.writeEndObject();
    }

    private static CleanupEvent readDocument(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        var builder = CleanupEvent.builder();
        var seen = new HashSet<String>();
        @Nullable Event event = null;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> builder.formatVersion(intValue(parser, field));
                case FIELD_EVENT -> {
                    event = declared(Event.of(string(parser, field)), field);
                    builder.event(event);
                }
                case FIELD_JOB_ID -> builder.jobId(new CleanupJobId(string(parser, field)));
                case FIELD_AT -> builder.at(instant(parser, field));
                case FIELD_ITEMS -> builder.items(readItems(parser, field));
                case FIELD_DECISION -> builder.decision(declared(Decision.of(string(parser, field)), field));
                case FIELD_UNCHECKED -> builder.unchecked(readRefs(parser, field));
                case FIELD_REMIND_AT -> builder.remindAt(instant(parser, field));
                case FIELD_CHANNEL -> builder.channel(declared(Channel.of(string(parser, field)), field));
                case FIELD_DEVICE_ID -> builder.deviceId(nullableString(parser, field).orElse(null));
                case FIELD_REF -> builder.ref(readRef(parser, field));
                case FIELD_REASON -> builder.reason(string(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, REQUIRED.toArray(String[]::new));
        var declaredEvent = Objects.requireNonNull(event, FIELD_EVENT);
        requireFields(seen, "%s event".formatted(declaredEvent.wireName()),
                REQUIRED_BY_EVENT.get(declaredEvent).toArray(String[]::new));
        requireOnlyOf(seen, declaredEvent);
        return builder.build();
    }

    /** Refuses a member present on an event it does not belong to, including one whose value is {@code null}. */
    private static void requireOnlyOf(Set<String> seen, Event event) {
        onlyOf(seen, event, FIELD_ITEMS, Set.of(Event.JOB));
        onlyOf(seen, event, FIELD_DECISION, Set.of(Event.DECIDED));
        onlyOf(seen, event, FIELD_UNCHECKED, Set.of(Event.DECIDED));
        onlyOf(seen, event, FIELD_REMIND_AT, Set.of(Event.DECIDED));
        onlyOf(seen, event, FIELD_CHANNEL, Set.of(Event.DECIDED, Event.KEPT, Event.RELEASED));
        onlyOf(seen, event, FIELD_DEVICE_ID, Set.of(Event.DECIDED, Event.KEPT, Event.RELEASED));
        onlyOf(seen, event, FIELD_REF, Set.of(Event.DELETED, Event.DELETE_FAILED, Event.KEPT, Event.RELEASED));
        onlyOf(seen, event, FIELD_REASON, Set.of(Event.DELETED, Event.DELETE_FAILED));
    }

    private static void onlyOf(Set<String> seen, Event event, String member, Set<Event> owners) {
        if (seen.contains(member) && !owners.contains(event)) {
            throw unreadable("'%s' does not belong to a %s event".formatted(member, event.wireName()));
        }
    }

    private static List<Item> readItems(JsonParser parser, String field) throws IOException {
        return StrictJson.array(parser, field, (values, name) -> readItem(values));
    }

    private static Item readItem(JsonParser parser) throws IOException {
        requireObject(parser, FIELD_ITEMS);
        var builder = Item.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_REF -> builder.ref(readRef(parser, field));
                case FIELD_TITLE -> builder.title(nullableString(parser, field).orElse(null));
                case FIELD_OUTCOME -> builder.outcome(nullableString(parser, field).orElse(null));
                case FIELD_ENDED_AT -> builder.endedAt(instant(parser, field));
                case FIELD_SIZE_BYTES -> builder.sizeBytes(integer(parser, field));
                case FIELD_DURATION_DAYS -> builder.durationDays(intValue(parser, field));
                case FIELD_DURATION_SOURCE -> builder.durationSource(declared(DurationSource.of(string(parser, field)),
                        field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "item", ITEM_REQUIRED.toArray(String[]::new));
        return builder.build();
    }

    private static List<ItemRef> readRefs(JsonParser parser, String field) throws IOException {
        return StrictJson.array(parser, field, CleanupEventCodec::readRef);
    }

    private static ItemRef readRef(JsonParser parser, String field) throws IOException {
        requireObject(parser, field);
        @Nullable Kind kind = null;
        @Nullable String id = null;
        @Nullable String projectId = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var name = nextField(parser, seen);
            switch (name) {
                case FIELD_KIND -> kind = declared(Kind.of(string(parser, name)), name);
                case FIELD_ID -> id = string(parser, name);
                case FIELD_PROJECT_ID -> projectId = nullableString(parser, name).orElse(null);
                default -> throw undeclared(name);
            }
        }
        requireFields(seen, "item reference", ITEM_REF_REQUIRED.toArray(String[]::new));
        return new ItemRef(Objects.requireNonNull(kind, FIELD_KIND), Objects.requireNonNull(id, FIELD_ID), projectId);
    }

    private static int intValue(JsonParser parser, String field) throws IOException {
        var value = integer(parser, field);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("'%s' is out of the integer range: %d".formatted(field, value));
        }
        return (int) value;
    }

    private static <T> T declared(Optional<T> value, String field) {
        return value.orElseThrow(() -> unreadable("'%s' has an undeclared value".formatted(field)));
    }
}
