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
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.nullableInstant;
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
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicHeader.CompletionReview;
import de.planmarshall.core.store.EpicHeader.Lifecycle;
import de.planmarshall.core.store.EpicHeader.Source;
import de.planmarshall.core.store.EpicHeader.SourceKind;
import de.planmarshall.core.store.EpicHeader.TerminalReason;
import de.planmarshall.core.store.EpicHeader.Verdict;
import de.planmarshall.core.store.EpicHeader.Workstream;

/**
 * Reads and writes the epic header {@code epic.json} (Store Schemas § Epic Header).
 * <p>
 * The reader checks the {@code format_version} first through {@link StrictJson#read}, then reads every member
 * strictly: each at most once, only the declared members, every required member, one JSON type per member, and the bounds and the invariant of {@link EpicHeader}. Whatever does not
 * parse is a {@link StoreRefusal} naming the file and the member. The writer writes every member in the order of the
 * schema and a JSON {@code null} for a member the record leaves unset.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicHeaderCodec {

    private static final String FIELD_EPIC_ID = "epic_id";
    private static final String FIELD_TITLE = "title";
    private static final String FIELD_CREATED_AT = "created_at";
    private static final String FIELD_SOURCES = "sources";
    private static final String FIELD_INTENT = "intent";
    private static final String FIELD_WORKSTREAMS = "workstreams";
    private static final String FIELD_PARALLELIZATION_SCOPE = "parallelization_scope";
    private static final String FIELD_AUTO_START = "auto_start";
    private static final String FIELD_OVERLAP_MAX_FILES = "overlap_max_files";
    private static final String FIELD_LIFECYCLE = "lifecycle";
    private static final String FIELD_TERMINAL_REASON = "terminal_reason";
    private static final String FIELD_ARCHIVED_AT = "archived_at";
    private static final String FIELD_COMPLETION_REVIEW = "completion_review";
    private static final String FIELD_AT = "at";
    private static final String FIELD_VERDICT = "verdict";
    private static final String FIELD_SOURCE_ID = "source_id";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_REFERENCE = "reference";
    private static final String FIELD_DIGEST = "digest";
    private static final String FIELD_WORKSTREAM_ID = "workstream_id";
    private static final String FIELD_ORDER = "order";

    /** The refusal of an enumeration value the file does not declare; the member and the value are its two holes. */
    private static final String UNDECLARED_VALUE = "'%s' has the undeclared value '%s'";

    /** The members of the header, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_EPIC_ID, FIELD_TITLE, FIELD_CREATED_AT,
            FIELD_SOURCES, FIELD_INTENT, FIELD_WORKSTREAMS, FIELD_PARALLELIZATION_SCOPE, FIELD_AUTO_START,
            FIELD_OVERLAP_MAX_FILES, FIELD_LIFECYCLE, FIELD_TERMINAL_REASON, FIELD_ARCHIVED_AT,
            FIELD_COMPLETION_REVIEW);

    /** The members of a completion review, in the order of the schema. */
    public static final List<String> COMPLETION_REVIEW_MEMBERS = List.of(FIELD_AT, FIELD_VERDICT);

    /** The members the header requires: every member. */
    public static final List<String> REQUIRED = MEMBERS;

    /** The members of one source, in the order of the schema. */
    public static final List<String> SOURCE_MEMBERS = List.of(FIELD_SOURCE_ID, FIELD_KIND, FIELD_REFERENCE,
            FIELD_DIGEST);

    /** The members of one workstream, in the order of the schema. */
    public static final List<String> WORKSTREAM_MEMBERS = List.of(FIELD_WORKSTREAM_ID, FIELD_TITLE, FIELD_ORDER);

    /**
     * @param header the header
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(EpicHeader header) {
        Objects.requireNonNull(header, "header");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, EpicHeader.FORMAT_VERSION);
            generator.writeStringField(FIELD_EPIC_ID, header.epicId());
            generator.writeStringField(FIELD_TITLE, header.title());
            writeInstant(generator, FIELD_CREATED_AT, header.createdAt());
            writeSources(generator, header.sources());
            writeIntent(generator, header.intent());
            writeWorkstreams(generator, header.workstreams());
            generator.writeNumberField(FIELD_PARALLELIZATION_SCOPE, header.parallelizationScope());
            generator.writeBooleanField(FIELD_AUTO_START, header.autoStart());
            generator.writeNumberField(FIELD_OVERLAP_MAX_FILES, header.overlapMaxFiles());
            generator.writeStringField(FIELD_LIFECYCLE, header.lifecycle().wireName());
            writeTerminalReason(generator, header.terminalReason());
            writeInstant(generator, FIELD_ARCHIVED_AT, header.archivedAt());
            writeCompletionReview(generator, header.completionReview());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Epic header cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the header file the document was read from, named by a refusal
     * @param document an epic header, UTF-8 encoded
     * @return the header
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of an epic
     *                      header
     */
    public static EpicHeader read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, EpicHeader.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(String.valueOf(e.getMessage()), e);
            }
        });
    }

    private static void writeSources(JsonGenerator generator, List<Source> sources) throws IOException {
        generator.writeArrayFieldStart(FIELD_SOURCES);
        for (var source : sources) {
            generator.writeStartObject();
            generator.writeStringField(FIELD_SOURCE_ID, source.sourceId());
            generator.writeStringField(FIELD_KIND, source.kind().wireName());
            writeNullable(generator, FIELD_REFERENCE, source.reference());
            generator.writeStringField(FIELD_DIGEST, source.digest());
            generator.writeEndObject();
        }
        generator.writeEndArray();
    }

    private static void writeIntent(JsonGenerator generator, @Nullable EpicIntent intent) throws IOException {
        if (intent == null) {
            generator.writeNullField(FIELD_INTENT);
            return;
        }
        generator.writeFieldName(FIELD_INTENT);
        EpicIntentCodec.write(generator, intent);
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

    private static void writeTerminalReason(JsonGenerator generator, @Nullable TerminalReason reason)
            throws IOException {
        if (reason == null) {
            generator.writeNullField(FIELD_TERMINAL_REASON);
        } else {
            generator.writeStringField(FIELD_TERMINAL_REASON, reason.wireName());
        }
    }

    private static void writeCompletionReview(JsonGenerator generator, @Nullable CompletionReview review)
            throws IOException {
        if (review == null) {
            generator.writeNullField(FIELD_COMPLETION_REVIEW);
            return;
        }
        generator.writeObjectFieldStart(FIELD_COMPLETION_REVIEW);
        writeInstant(generator, FIELD_AT, review.at());
        generator.writeStringField(FIELD_VERDICT, review.verdict().wireName());
        generator.writeEndObject();
    }

    private static EpicHeader readDocument(JsonParser parser) throws IOException {
        var header = EpicHeader.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> header.formatVersion(EpicHeader.FORMAT_VERSION);
                case FIELD_EPIC_ID -> header.epicId(string(parser, field));
                case FIELD_TITLE -> header.title(string(parser, field));
                case FIELD_CREATED_AT -> header.createdAt(StrictJson.instant(parser, field));
                case FIELD_SOURCES -> header.sources(array(parser, field, EpicHeaderCodec::readSource));
                case FIELD_INTENT -> header.intent(isNull(parser) ? null : EpicIntentCodec.read(parser));
                case FIELD_WORKSTREAMS -> header.workstreams(array(parser, field, EpicHeaderCodec::readWorkstream));
                case FIELD_PARALLELIZATION_SCOPE ->
                    header.parallelizationScope(integer(parser, field, 1, Integer.MAX_VALUE));
                case FIELD_AUTO_START -> header.autoStart(bool(parser, field));
                case FIELD_OVERLAP_MAX_FILES ->
                    header.overlapMaxFiles(integer(parser, field, 0, Integer.MAX_VALUE));
                case FIELD_LIFECYCLE -> header.lifecycle(lifecycle(string(parser, field)));
                case FIELD_TERMINAL_REASON -> header.terminalReason(
                        isNull(parser) ? null : terminalReason(string(parser, field)));
                case FIELD_ARCHIVED_AT -> header.archivedAt(nullableInstant(parser, field).orElse(null));
                case FIELD_COMPLETION_REVIEW -> header.completionReview(
                        isNull(parser) ? null : readCompletionReview(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "epic header", REQUIRED.toArray(String[]::new));
        return header.build();
    }

    private static Source readSource(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        var source = Source.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_SOURCE_ID -> source.sourceId(string(parser, field));
                case FIELD_KIND -> source.kind(sourceKind(string(parser, field)));
                case FIELD_REFERENCE -> source.reference(nullableString(parser, field).orElse(null));
                case FIELD_DIGEST -> source.digest(string(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, SOURCE_MEMBERS.toArray(String[]::new));
        return source.build();
    }

    private static Workstream readWorkstream(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        String workstreamId = null;
        String title = null;
        var order = 0;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_WORKSTREAM_ID -> workstreamId = string(parser, field);
                case FIELD_TITLE -> title = string(parser, field);
                case FIELD_ORDER -> order = integer(parser, field, 1, 999);
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, WORKSTREAM_MEMBERS.toArray(String[]::new));
        return new Workstream(workstreamId, title, order);
    }

    private static CompletionReview readCompletionReview(JsonParser parser, String name) throws IOException {
        requireObject(parser, name);
        Instant at = null;
        Verdict verdict = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_AT -> at = StrictJson.instant(parser, field);
                case FIELD_VERDICT -> verdict = verdict(string(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, name, COMPLETION_REVIEW_MEMBERS.toArray(String[]::new));
        return new CompletionReview(at, verdict);
    }

    private static Verdict verdict(String wireName) {
        for (var verdict : Verdict.values()) {
            if (verdict.wireName().equals(wireName)) {
                return verdict;
            }
        }
        throw unreadable(UNDECLARED_VALUE.formatted(FIELD_VERDICT, wireName));
    }

    private static SourceKind sourceKind(String wireName) {
        for (var kind : SourceKind.values()) {
            if (kind.wireName().equals(wireName)) {
                return kind;
            }
        }
        throw unreadable(UNDECLARED_VALUE.formatted(FIELD_KIND, wireName));
    }

    private static Lifecycle lifecycle(String wireName) {
        for (var lifecycle : Lifecycle.values()) {
            if (lifecycle.wireName().equals(wireName)) {
                return lifecycle;
            }
        }
        throw unreadable(UNDECLARED_VALUE.formatted(FIELD_LIFECYCLE, wireName));
    }

    private static TerminalReason terminalReason(String wireName) {
        for (var reason : TerminalReason.values()) {
            if (reason.wireName().equals(wireName)) {
                return reason;
            }
        }
        throw unreadable(UNDECLARED_VALUE.formatted(FIELD_TERMINAL_REASON, wireName));
    }

    private static boolean isNull(JsonParser parser) {
        return parser.currentToken() == JsonToken.VALUE_NULL;
    }

    /**
     * Reads an integer of a range; the record's own bound is the one the schema states, and this check gives the
     * refusal the member's name before the value reaches the record.
     */
    private static int integer(JsonParser parser, String field, int minimum, int maximum) throws IOException {
        var value = StrictJson.integer(parser, field);
        if (value < minimum || value > maximum) {
            throw unreadable("'%s' lies outside %d to %d: %d".formatted(field, minimum, maximum, value));
        }
        return (int) value;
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
