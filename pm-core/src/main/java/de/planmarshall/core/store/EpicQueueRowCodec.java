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
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableInstant;
import static de.planmarshall.core.store.StrictJson.nullableString;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.stringList;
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
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;
import de.planmarshall.core.store.EpicQueueRow.Disposition;
import de.planmarshall.core.store.EpicQueueRow.FollowUp;
import de.planmarshall.core.store.EpicQueueRow.Held;
import de.planmarshall.core.store.EpicQueueRow.Intake;
import de.planmarshall.core.store.EpicQueueRow.PromotedFrom;
import de.planmarshall.core.store.EpicQueueRow.Status;

/**
 * Reads and writes the queue row {@code queue/<plan_id>.json} (Store Schemas § Queue Row).
 * <p>
 * The reader checks the {@code format_version} first through {@link StrictJson#read}, then reads every member
 * strictly: each at most once, only the declared members, every required member, one JSON type per member, and the
 * bounds and the invariants of {@link EpicQueueRow} — a member the schema file does not declare, such as
 * {@code regrounded_at_sha}, is refused with the member named. The writer writes every member in the order of the
 * schema, a JSON {@code null} for a nullable required member ({@code workstream_id}, {@code held} and
 * {@code started_at}) and nothing for an absent optional member ({@code intake}, {@code follow_up},
 * {@code disposition}), because the file declares those as objects, which a {@code null} is not.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicQueueRowCodec {

    private static final String FIELD_PLAN_ID = "plan_id";
    private static final String FIELD_ORDINAL = "ordinal";
    private static final String FIELD_POSITION = "position";
    private static final String FIELD_WORKSTREAM_ID = "workstream_id";
    private static final String FIELD_STATUS = "status";
    private static final String FIELD_HELD = "held";
    private static final String FIELD_REASON = "reason";
    private static final String FIELD_AT = "at";
    private static final String FIELD_PREREQUISITES = "prerequisites";
    private static final String FIELD_DECLARED_SURFACE = "declared_surface";
    private static final String FIELD_PATHS = "paths";
    private static final String FIELD_MODULES = "modules";
    private static final String FIELD_SPEC_SECTION = "spec_section";
    private static final String FIELD_DONE_WHEN = "done_when";
    private static final String FIELD_INTAKE = "intake";
    private static final String FIELD_SOURCE_EPIC = "source_epic";
    private static final String FIELD_SOURCE_PLAN_ID = "source_plan_id";
    private static final String FIELD_SOURCE_LOCATION = "source_location";
    private static final String FIELD_MESSAGE_ID = "message_id";
    private static final String FIELD_FOLLOW_UP = "follow_up";
    private static final String FIELD_FOLLOW_UP_ID = "follow_up_id";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_SPLIT_REF = "split_ref";
    private static final String FIELD_DISPOSITION = "disposition";
    private static final String FIELD_ORIGIN = "origin";
    private static final String FIELD_PROMOTED_FROM = "promoted_from";
    private static final String FIELD_ITEM_ID = "item_id";
    private static final String FIELD_DRAFT_UPDATED_AT = "draft_updated_at";
    private static final String FIELD_STAGED_AT = "staged_at";
    private static final String FIELD_STARTED_AT = "started_at";
    private static final String FIELD_UPDATED_AT = "updated_at";

    /** The refusal of an enumeration value the file does not declare; the member and the value are its two holes. */
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /** The members of the row, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_PLAN_ID, FIELD_ORDINAL,
            FIELD_POSITION, FIELD_WORKSTREAM_ID, FIELD_STATUS, FIELD_HELD, FIELD_PREREQUISITES,
            FIELD_DECLARED_SURFACE, FIELD_SPEC_SECTION, FIELD_DONE_WHEN, FIELD_INTAKE, FIELD_FOLLOW_UP,
            FIELD_DISPOSITION, FIELD_ORIGIN, FIELD_PROMOTED_FROM, FIELD_STAGED_AT, FIELD_STARTED_AT,
            FIELD_UPDATED_AT);

    /**
     * The members the row requires: every member but {@code intake}, {@code follow_up}, {@code disposition},
     * {@code origin} and {@code promoted_from}.
     */
    public static final List<String> REQUIRED = List.of(FIELD_FORMAT_VERSION, FIELD_PLAN_ID, FIELD_ORDINAL,
            FIELD_POSITION, FIELD_WORKSTREAM_ID, FIELD_STATUS, FIELD_HELD, FIELD_PREREQUISITES,
            FIELD_DECLARED_SURFACE, FIELD_SPEC_SECTION, FIELD_DONE_WHEN, FIELD_STAGED_AT, FIELD_STARTED_AT,
            FIELD_UPDATED_AT);

    /** The members of a hold, in the order of the schema. */
    public static final List<String> HELD_MEMBERS = List.of(FIELD_REASON, FIELD_AT);

    /** The members of a declared surface, in the order of the schema. */
    public static final List<String> DECLARED_SURFACE_MEMBERS = List.of(FIELD_PATHS, FIELD_MODULES);

    /** The members of an intake, in the order of the schema. */
    public static final List<String> INTAKE_MEMBERS = List.of(FIELD_SOURCE_EPIC, FIELD_SOURCE_PLAN_ID,
            FIELD_SOURCE_LOCATION, FIELD_MESSAGE_ID);

    /** The members of a follow-up, in the order of the schema. */
    public static final List<String> FOLLOW_UP_MEMBERS = List.of(FIELD_SOURCE_PLAN_ID, FIELD_FOLLOW_UP_ID,
            FIELD_KIND, FIELD_SPLIT_REF);

    /** The members of a disposition, in the order of the schema. */
    public static final List<String> DISPOSITION_MEMBERS = List.of(FIELD_KIND, FIELD_MESSAGE_ID, FIELD_AT);

    /** The members of {@code origin}; all are required. */
    public static final List<String> ORIGIN_MEMBERS = ChatOriginJson.MEMBERS;

    /** The members of {@code promoted_from}; both are required. */
    public static final List<String> PROMOTED_FROM_MEMBERS = List.of(FIELD_ITEM_ID, FIELD_DRAFT_UPDATED_AT);

    /**
     * @param row the row
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(EpicQueueRow row) {
        Objects.requireNonNull(row, "row");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, EpicQueueRow.FORMAT_VERSION);
            generator.writeStringField(FIELD_PLAN_ID, row.planId());
            generator.writeStringField(FIELD_ORDINAL, row.ordinal());
            generator.writeNumberField(FIELD_POSITION, row.position());
            writeNullable(generator, FIELD_WORKSTREAM_ID, row.workstreamId());
            generator.writeStringField(FIELD_STATUS, row.status().wireName());
            writeHeld(generator, row.held());
            generator.writeArrayFieldStart(FIELD_PREREQUISITES);
            for (var prerequisite : row.prerequisites()) {
                generator.writeString(prerequisite);
            }
            generator.writeEndArray();
            writeDeclaredSurface(generator, row.declaredSurface());
            generator.writeStringField(FIELD_SPEC_SECTION, row.specSection());
            generator.writeStringField(FIELD_DONE_WHEN, row.doneWhen());
            writeIntake(generator, row.intake());
            writeFollowUp(generator, row.followUp());
            writeDisposition(generator, row.disposition());
            if (row.origin() != null) {
                ChatOriginJson.write(generator, FIELD_ORIGIN, row.origin());
            }
            writePromotedFrom(generator, row.promotedFrom());
            writeInstant(generator, FIELD_STAGED_AT, row.stagedAt());
            writeInstant(generator, FIELD_STARTED_AT, row.startedAt());
            writeInstant(generator, FIELD_UPDATED_AT, row.updatedAt());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Queue row cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the row file the document was read from, named by a refusal
     * @param document a queue row, UTF-8 encoded
     * @return the row
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a queue
     *                      row
     */
    public static EpicQueueRow read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, EpicQueueRow.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(String.valueOf(e.getMessage()), e);
            }
        });
    }

    private static EpicQueueRow readDocument(JsonParser parser) throws IOException {
        var row = EpicQueueRow.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> row.formatVersion(EpicQueueRow.FORMAT_VERSION);
                case FIELD_PLAN_ID -> row.planId(string(parser, field));
                case FIELD_ORDINAL -> row.ordinal(string(parser, field));
                case FIELD_POSITION -> row.position(intValue(parser, field));
                case FIELD_WORKSTREAM_ID -> row.workstreamId(nullableString(parser, field).orElse(null));
                case FIELD_STATUS -> row.status(status(string(parser, field)));
                case FIELD_HELD -> row.held(isNull(parser) ? null : readHeld(parser, field));
                case FIELD_PREREQUISITES -> row.prerequisites(stringList(parser, field));
                case FIELD_DECLARED_SURFACE -> row.declaredSurface(readDeclaredSurface(parser, field));
                case FIELD_SPEC_SECTION -> row.specSection(string(parser, field));
                case FIELD_DONE_WHEN -> row.doneWhen(string(parser, field));
                case FIELD_INTAKE -> row.intake(readIntake(parser, field));
                case FIELD_FOLLOW_UP -> row.followUp(readFollowUp(parser, field));
                case FIELD_DISPOSITION -> row.disposition(readDisposition(parser, field));
                case FIELD_ORIGIN -> row.origin(ChatOriginJson.read(parser, field));
                case FIELD_PROMOTED_FROM -> row.promotedFrom(readPromotedFrom(parser, field));
                case FIELD_STAGED_AT -> row.stagedAt(StrictJson.instant(parser, field));
                case FIELD_STARTED_AT -> row.startedAt(nullableInstant(parser, field).orElse(null));
                case FIELD_UPDATED_AT -> row.updatedAt(StrictJson.instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "queue row", REQUIRED.toArray(String[]::new));
        return row.build();
    }

    private static Held readHeld(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        String reason = null;
        Instant at = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_REASON -> reason = string(parser, field);
                case FIELD_AT -> at = StrictJson.instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, HELD_MEMBERS.toArray(String[]::new));
        return new Held(reason, at);
    }

    private static DeclaredSurface readDeclaredSurface(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        List<String> paths = null;
        List<String> modules = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PATHS -> paths = stringList(parser, field);
                case FIELD_MODULES -> modules = stringList(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, DECLARED_SURFACE_MEMBERS.toArray(String[]::new));
        return new DeclaredSurface(paths, modules);
    }

    private static Intake readIntake(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var intake = Intake.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_SOURCE_EPIC -> intake.sourceEpic(string(parser, field));
                case FIELD_SOURCE_PLAN_ID -> intake.sourcePlanId(string(parser, field));
                case FIELD_SOURCE_LOCATION -> intake.sourceLocation(string(parser, field));
                case FIELD_MESSAGE_ID -> intake.messageId(string(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, INTAKE_MEMBERS.toArray(String[]::new));
        return intake.build();
    }

    private static FollowUp readFollowUp(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var followUp = FollowUp.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_SOURCE_PLAN_ID -> followUp.sourcePlanId(string(parser, field));
                case FIELD_FOLLOW_UP_ID -> followUp.followUpId(string(parser, field));
                case FIELD_KIND -> followUp.kind(followUpKind(string(parser, field)));
                case FIELD_SPLIT_REF -> followUp.splitRef(nullableString(parser, field).orElse(null));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, FOLLOW_UP_MEMBERS.toArray(String[]::new));
        return followUp.build();
    }

    private static Disposition readDisposition(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        Disposition.Kind kind = null;
        String messageId = null;
        Instant at = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_KIND -> kind = dispositionKind(string(parser, field));
                case FIELD_MESSAGE_ID -> messageId = string(parser, field);
                case FIELD_AT -> at = StrictJson.instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, DISPOSITION_MEMBERS.toArray(String[]::new));
        return new Disposition(kind, messageId, at);
    }

    private static void writePromotedFrom(JsonGenerator generator, @Nullable PromotedFrom promotedFrom)
            throws IOException {
        if (promotedFrom == null) {
            return;
        }
        generator.writeObjectFieldStart(FIELD_PROMOTED_FROM);
        generator.writeStringField(FIELD_ITEM_ID, promotedFrom.itemId());
        writeInstant(generator, FIELD_DRAFT_UPDATED_AT, promotedFrom.draftUpdatedAt());
        generator.writeEndObject();
    }

    private static PromotedFrom readPromotedFrom(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        String itemId = null;
        Instant draftUpdatedAt = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_ITEM_ID -> itemId = string(parser, field);
                case FIELD_DRAFT_UPDATED_AT -> draftUpdatedAt = StrictJson.instant(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, PROMOTED_FROM_MEMBERS.toArray(String[]::new));
        return new PromotedFrom(itemId, draftUpdatedAt);
    }

    private static Status status(String wireName) {
        for (var status : Status.values()) {
            if (status.wireName().equals(wireName)) {
                return status;
            }
        }
        throw unreadable(UNDECLARED_VALUE.formatted(FIELD_STATUS, wireName));
    }

    private static FollowUp.Kind followUpKind(String wireName) {
        for (var kind : FollowUp.Kind.values()) {
            if (kind.wireName().equals(wireName)) {
                return kind;
            }
        }
        throw unreadable(UNDECLARED_VALUE.formatted(FIELD_KIND, wireName));
    }

    private static Disposition.Kind dispositionKind(String wireName) {
        for (var kind : Disposition.Kind.values()) {
            if (kind.wireName().equals(wireName)) {
                return kind;
            }
        }
        throw unreadable(UNDECLARED_VALUE.formatted(FIELD_KIND, wireName));
    }

    private static boolean isNull(JsonParser parser) {
        return parser.currentToken() == JsonToken.VALUE_NULL;
    }

    private static int intValue(JsonParser parser, String field) throws IOException {
        var value = StrictJson.integer(parser, field);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw unreadable("'%s' exceeds an integer: %d".formatted(field, value));
        }
        return (int) value;
    }

    private static void writeHeld(JsonGenerator generator, @Nullable Held held) throws IOException {
        if (held == null) {
            generator.writeNullField(FIELD_HELD);
            return;
        }
        generator.writeFieldName(FIELD_HELD);
        generator.writeStartObject();
        generator.writeStringField(FIELD_REASON, held.reason());
        writeInstant(generator, FIELD_AT, held.at());
        generator.writeEndObject();
    }

    private static void writeDeclaredSurface(JsonGenerator generator, DeclaredSurface surface) throws IOException {
        generator.writeFieldName(FIELD_DECLARED_SURFACE);
        generator.writeStartObject();
        writeStrings(generator, FIELD_PATHS, surface.paths());
        writeStrings(generator, FIELD_MODULES, surface.modules());
        generator.writeEndObject();
    }

    private static void writeIntake(JsonGenerator generator, @Nullable Intake intake) throws IOException {
        if (intake == null) {
            return;
        }
        generator.writeFieldName(FIELD_INTAKE);
        generator.writeStartObject();
        generator.writeStringField(FIELD_SOURCE_EPIC, intake.sourceEpic());
        generator.writeStringField(FIELD_SOURCE_PLAN_ID, intake.sourcePlanId());
        generator.writeStringField(FIELD_SOURCE_LOCATION, intake.sourceLocation());
        generator.writeStringField(FIELD_MESSAGE_ID, intake.messageId());
        generator.writeEndObject();
    }

    private static void writeFollowUp(JsonGenerator generator, @Nullable FollowUp followUp) throws IOException {
        if (followUp == null) {
            return;
        }
        generator.writeFieldName(FIELD_FOLLOW_UP);
        generator.writeStartObject();
        generator.writeStringField(FIELD_SOURCE_PLAN_ID, followUp.sourcePlanId());
        generator.writeStringField(FIELD_FOLLOW_UP_ID, followUp.followUpId());
        generator.writeStringField(FIELD_KIND, followUp.kind().wireName());
        writeNullable(generator, FIELD_SPLIT_REF, followUp.splitRef());
        generator.writeEndObject();
    }

    private static void writeDisposition(JsonGenerator generator, @Nullable Disposition disposition)
            throws IOException {
        if (disposition == null) {
            return;
        }
        generator.writeFieldName(FIELD_DISPOSITION);
        generator.writeStartObject();
        generator.writeStringField(FIELD_KIND, disposition.kind().wireName());
        generator.writeStringField(FIELD_MESSAGE_ID, disposition.messageId());
        writeInstant(generator, FIELD_AT, disposition.at());
        generator.writeEndObject();
    }

    private static void writeStrings(JsonGenerator generator, String field, List<String> values) throws IOException {
        generator.writeArrayFieldStart(field);
        for (var value : values) {
            generator.writeString(value);
        }
        generator.writeEndArray();
    }

    private static void writeNullable(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }
}
