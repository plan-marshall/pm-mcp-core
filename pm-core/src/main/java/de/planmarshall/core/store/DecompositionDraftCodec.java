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
import static de.planmarshall.core.store.StrictJson.array;
import static de.planmarshall.core.store.StrictJson.bool;
import static de.planmarshall.core.store.StrictJson.map;
import static de.planmarshall.core.store.StrictJson.nextField;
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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.store.EpicQueueRow.DeclaredSurface;

/**
 * Reads and writes the decomposition draft {@code epics/<epic_id>/decomposition.json} (Store Schemas § Decomposition
 * Draft).
 * <p>
 * The reader checks the {@code format_version} first through {@link StrictJson#read}, then reads every member strictly:
 * each at most once, only the declared members, every required member, one JSON type per member, and the bounds of
 * {@link DecompositionDraft}. The writer writes every member in the order of the schema, a JSON {@code null} for
 * {@code instruction} and {@code intent} while absent, the intent through {@link EpicIntentCodec}, and a row's
 * {@code origin} as the closed chat form or a JSON {@code null} for a row no chat led to.
 *
 * @since 0.1
 */
@UtilityClass
public class DecompositionDraftCodec {

    private static final String FIELD_REVISION = "revision";
    private static final String FIELD_RUN = "run";
    private static final String FIELD_INSTRUCTION = "instruction";
    private static final String FIELD_INTENT = "intent";
    private static final String FIELD_ROWS = "rows";
    private static final String FIELD_SECTIONS = "sections";
    private static final String FIELD_WORKSTREAMS = "workstreams";
    private static final String FIELD_DROPPED = "dropped";
    private static final String FIELD_OPERATOR_DROPPED = "operator_dropped";
    private static final String FIELD_UPDATED_AT = "updated_at";
    private static final String FIELD_PLAN_ID = "plan_id";
    private static final String FIELD_REPLACES = "replaces";
    private static final String FIELD_WORKSTREAM_ID = "workstream_id";
    private static final String FIELD_PREREQUISITES = "prerequisites";
    private static final String FIELD_DECLARED_SURFACE = "declared_surface";
    private static final String FIELD_PATHS = "paths";
    private static final String FIELD_MODULES = "modules";
    private static final String FIELD_SPEC_SECTION = "spec_section";
    private static final String FIELD_DONE_WHEN = "done_when";
    private static final String FIELD_EDITED_BY_OPERATOR = "edited_by_operator";
    private static final String FIELD_ORIGIN = "origin";
    private static final String FIELD_TITLE = "title";
    private static final String FIELD_ORDER = "order";
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /** The members of the draft, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_REVISION, FIELD_RUN, FIELD_INSTRUCTION,
            FIELD_INTENT, FIELD_ROWS, FIELD_SECTIONS, FIELD_WORKSTREAMS, FIELD_DROPPED, FIELD_OPERATOR_DROPPED,
            FIELD_UPDATED_AT);

    /** The members the draft requires: every member. */
    public static final List<String> REQUIRED = MEMBERS;

    /** The members of one row, in the order of the schema. */
    public static final List<String> ROW_MEMBERS = List.of(FIELD_PLAN_ID, FIELD_REPLACES, FIELD_WORKSTREAM_ID,
            FIELD_PREREQUISITES, FIELD_DECLARED_SURFACE, FIELD_SPEC_SECTION, FIELD_DONE_WHEN, FIELD_EDITED_BY_OPERATOR,
            FIELD_ORIGIN);

    /** The members of one workstream, in the order of the schema. */
    public static final List<String> WORKSTREAM_MEMBERS = List.of(FIELD_WORKSTREAM_ID, FIELD_TITLE, FIELD_ORDER);

    /** The members of a declared surface, in the order of the schema. */
    public static final List<String> DECLARED_SURFACE_MEMBERS = List.of(FIELD_PATHS, FIELD_MODULES);

    /**
     * @param draft the draft
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(DecompositionDraft draft) {
        Objects.requireNonNull(draft, "draft");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, DecompositionDraft.FORMAT_VERSION);
            generator.writeNumberField(FIELD_REVISION, draft.revision());
            generator.writeStringField(FIELD_RUN, draft.run().wireName());
            writeNullable(generator, FIELD_INSTRUCTION, draft.instruction());
            if (draft.intent() == null) {
                generator.writeNullField(FIELD_INTENT);
            } else {
                generator.writeFieldName(FIELD_INTENT);
                EpicIntentCodec.write(generator, draft.intent());
            }
            writeRows(generator, draft.rows());
            writeSections(generator, draft.sections());
            writeWorkstreams(generator, draft.workstreams());
            writeStrings(generator, FIELD_DROPPED, draft.dropped());
            writeStrings(generator, FIELD_OPERATOR_DROPPED, draft.operatorDropped());
            writeInstant(generator, FIELD_UPDATED_AT, draft.updatedAt());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Decomposition draft cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document a decomposition draft, UTF-8 encoded
     * @return the draft
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a draft
     */
    public static DecompositionDraft read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, DecompositionDraft.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(String.valueOf(e.getMessage()), e);
            }
        });
    }

    private static DecompositionDraft readDocument(JsonParser parser) throws IOException {
        var draft = DecompositionDraft.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> draft.formatVersion(DecompositionDraft.FORMAT_VERSION);
                case FIELD_REVISION -> draft.revision(StrictJson.integer(parser, field));
                case FIELD_RUN -> draft.run(run(string(parser, field)));
                case FIELD_INSTRUCTION -> draft.instruction(nullableString(parser, field).orElse(null));
                case FIELD_INTENT -> draft.intent(parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : EpicIntentCodec.read(parser));
                case FIELD_ROWS -> draft.rows(array(parser, field, DecompositionDraftCodec::readRow));
                case FIELD_SECTIONS -> draft.sections(map(parser, field, StrictJson::string));
                case FIELD_WORKSTREAMS -> draft.workstreams(array(parser, field, DecompositionDraftCodec::readWorkstream));
                case FIELD_DROPPED -> draft.dropped(stringList(parser, field));
                case FIELD_OPERATOR_DROPPED -> draft.operatorDropped(stringList(parser, field));
                case FIELD_UPDATED_AT -> draft.updatedAt(StrictJson.instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "decomposition draft", REQUIRED.toArray(String[]::new));
        return draft.build();
    }

    private static DecompositionDraft.Row readRow(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var row = DecompositionDraft.Row.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_PLAN_ID -> row.planId(string(parser, field));
                case FIELD_REPLACES -> row.replaces(nullableString(parser, field).orElse(null));
                case FIELD_WORKSTREAM_ID -> row.workstreamId(nullableString(parser, field).orElse(null));
                case FIELD_PREREQUISITES -> row.prerequisites(stringList(parser, field));
                case FIELD_DECLARED_SURFACE -> row.declaredSurface(readDeclaredSurface(parser, field));
                case FIELD_SPEC_SECTION -> row.specSection(string(parser, field));
                case FIELD_DONE_WHEN -> row.doneWhen(string(parser, field));
                case FIELD_EDITED_BY_OPERATOR -> row.editedByOperator(bool(parser, field));
                case FIELD_ORIGIN -> row.origin(parser.currentToken() == JsonToken.VALUE_NULL ? null
                        : ChatOriginJson.read(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, ROW_MEMBERS.toArray(String[]::new));
        return row.build();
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

    private static Workstream readWorkstream(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        String workstreamId = null;
        String title = null;
        int order = 0;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_WORKSTREAM_ID -> workstreamId = string(parser, field);
                case FIELD_TITLE -> title = string(parser, field);
                case FIELD_ORDER -> order = integer(parser, field);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, WORKSTREAM_MEMBERS.toArray(String[]::new));
        return new Workstream(workstreamId, title, order);
    }

    private static int integer(JsonParser parser, String field) throws IOException {
        var value = StrictJson.integer(parser, field);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw unreadable("'%s' exceeds an integer: %d".formatted(field, value));
        }
        return (int) value;
    }

    private static Run run(String wireName) {
        return Run.of(wireName).orElseThrow(() -> unreadable(UNDECLARED_VALUE.formatted(FIELD_RUN, wireName)));
    }

    private static void writeRows(JsonGenerator generator, List<DecompositionDraft.Row> rows) throws IOException {
        generator.writeArrayFieldStart(FIELD_ROWS);
        for (var row : rows) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_PLAN_ID, row.planId());
            writeNullable(generator, FIELD_REPLACES, row.replaces());
            writeNullable(generator, FIELD_WORKSTREAM_ID, row.workstreamId());
            writeStrings(generator, FIELD_PREREQUISITES, row.prerequisites());
            writeDeclaredSurface(generator, row.declaredSurface());
            generator.writeStringField(FIELD_SPEC_SECTION, row.specSection());
            generator.writeStringField(FIELD_DONE_WHEN, row.doneWhen());
            generator.writeBooleanField(FIELD_EDITED_BY_OPERATOR, row.editedByOperator());
            if (row.origin() == null) {
                generator.writeNullField(FIELD_ORIGIN);
            } else {
                ChatOriginJson.write(generator, FIELD_ORIGIN, row.origin());
            }
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeDeclaredSurface(JsonGenerator generator, DeclaredSurface surface) throws IOException {
        generator.writeFieldName(FIELD_DECLARED_SURFACE);
        generator.writeStartObject();
        writeStrings(generator, FIELD_PATHS, surface.paths());
        writeStrings(generator, FIELD_MODULES, surface.modules());
        generator.writeEndObject();
    }

    private static void writeSections(JsonGenerator generator, Map<String, String> sections) throws IOException {
        generator.writeFieldName(FIELD_SECTIONS);
        generator.writeStartObject();
        for (var entry : sections.entrySet()) {
            generator.writeStringField(entry.getKey(), entry.getValue());
        }
        generator.writeEndObject();
    }

    private static void writeWorkstreams(JsonGenerator generator, List<Workstream> workstreams) throws IOException {
        generator.writeArrayFieldStart(FIELD_WORKSTREAMS);
        for (var workstream : workstreams) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_WORKSTREAM_ID, workstream.workstreamId());
            generator.writeStringField(FIELD_TITLE, workstream.title());
            generator.writeNumberField(FIELD_ORDER, workstream.order());
            generator.writeEndObject();
        }
        generator.writeEndArray();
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
