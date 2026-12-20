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
import static de.planmarshall.core.store.StrictJson.bool;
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
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes one {@link UsageAggregateRow} of the machine's usage aggregate (Store Schemas § Machine Stores, Usage
 * aggregate). The reader is strict: exactly the current format version, only the declared members, each at most once,
 * every required member, the token figures as an integer or the word {@code unmeasured}, and the row's own rules through
 * its record constructor. The writer emits the members in the order of the schema file, so the same row always gives
 * the same bytes.
 *
 * @since 0.1
 */
@UtilityClass
public class UsageAggregateRowCodec {

    private static final String RECORD = "usage aggregate row";
    private static final String REFUSED_VALUE = "%s: %s";
    private static final String UNMEASURED = "unmeasured";

    private static final String FIELD_DAY = "day";
    private static final String FIELD_PROJECT_ID = "project_id";
    private static final String FIELD_MODEL = "model";
    private static final String FIELD_ROLE = "role";
    private static final String FIELD_CALLS = "calls";
    private static final String FIELD_TOKENS_IN = "tokens_in";
    private static final String FIELD_TOKENS_OUT = "tokens_out";
    private static final String FIELD_TOTAL_TOKENS = "total_tokens";
    private static final String FIELD_TASKS = "tasks";
    private static final String FIELD_TASKS_UNMEASURED = "tasks_unmeasured";
    private static final String FIELD_TOTAL_IS_FLOOR = "total_is_floor";
    private static final String FIELD_PLAN_ID = "plan_id";
    private static final String FIELD_EPIC_ID = "epic_id";
    private static final String FIELD_ADDED_AT = "added_at";

    /** The members of a usage-aggregate row, in the order of the schema. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_DAY, FIELD_PROJECT_ID, FIELD_MODEL,
            FIELD_ROLE, FIELD_CALLS, FIELD_TOKENS_IN, FIELD_TOKENS_OUT, FIELD_TOTAL_TOKENS, FIELD_TASKS,
            FIELD_TASKS_UNMEASURED, FIELD_TOTAL_IS_FLOOR, FIELD_PLAN_ID, FIELD_EPIC_ID, FIELD_ADDED_AT);

    /** The members every row requires, in the order of the schema. */
    public static final List<String> REQUIRED = MEMBERS;

    /**
     * @param row a usage-aggregate row
     * @return the row as one JSON object, UTF-8 encoded, without a newline
     */
    public static byte[] write(UsageAggregateRow row) {
        Objects.requireNonNull(row, "row");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, UsageAggregateRow.FORMAT_VERSION);
            generator.writeStringField(FIELD_DAY, row.day().toString());
            generator.writeStringField(FIELD_PROJECT_ID, row.projectId());
            generator.writeStringField(FIELD_MODEL, row.model());
            generator.writeStringField(FIELD_ROLE, row.role());
            generator.writeNumberField(FIELD_CALLS, row.calls());
            writeTokens(generator, FIELD_TOKENS_IN, row.tokensIn());
            writeTokens(generator, FIELD_TOKENS_OUT, row.tokensOut());
            writeTokens(generator, FIELD_TOTAL_TOKENS, row.totalTokens());
            generator.writeNumberField(FIELD_TASKS, row.tasks());
            generator.writeNumberField(FIELD_TASKS_UNMEASURED, row.tasksUnmeasured());
            generator.writeBooleanField(FIELD_TOTAL_IS_FLOOR, row.totalIsFloor());
            writeNullableText(generator, FIELD_PLAN_ID, row.planId());
            writeNullableText(generator, FIELD_EPIC_ID, row.epicId());
            writeInstant(generator, FIELD_ADDED_AT, row.addedAt());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("A usage aggregate row cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document one row, UTF-8 encoded
     * @return the row
     * @throws StoreRefusal if the document declares another format version or does not have the row's one shape
     */
    public static UsageAggregateRow read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, UsageAggregateRow.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(REFUSED_VALUE.formatted(RECORD, e.getMessage()), e);
            }
        });
    }

    private static UsageAggregateRow readDocument(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        var builder = UsageAggregateRow.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> builder.formatVersion(intValue(parser, field));
                case FIELD_DAY -> builder.day(day(parser, field));
                case FIELD_PROJECT_ID -> builder.projectId(string(parser, field));
                case FIELD_MODEL -> builder.model(string(parser, field));
                case FIELD_ROLE -> builder.role(string(parser, field));
                case FIELD_CALLS -> builder.calls(integer(parser, field));
                case FIELD_TOKENS_IN -> builder.tokensIn(tokens(parser, field));
                case FIELD_TOKENS_OUT -> builder.tokensOut(tokens(parser, field));
                case FIELD_TOTAL_TOKENS -> builder.totalTokens(tokens(parser, field));
                case FIELD_TASKS -> builder.tasks(integer(parser, field));
                case FIELD_TASKS_UNMEASURED -> builder.tasksUnmeasured(integer(parser, field));
                case FIELD_TOTAL_IS_FLOOR -> builder.totalIsFloor(bool(parser, field));
                case FIELD_PLAN_ID -> builder.planId(nullableString(parser, field).orElse(null));
                case FIELD_EPIC_ID -> builder.epicId(nullableString(parser, field).orElse(null));
                case FIELD_ADDED_AT -> builder.addedAt(instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, REQUIRED.toArray(String[]::new));
        builder.formatVersion(UsageAggregateRow.FORMAT_VERSION);
        return builder.build();
    }

    private static int intValue(JsonParser parser, String field) throws IOException {
        var value = integer(parser, field);
        if (value != (int) value) {
            throw unreadable("'%s' exceeds an integer".formatted(field));
        }
        return (int) value;
    }

    private static LocalDate day(JsonParser parser, String field) throws IOException {
        var text = string(parser, field);
        try {
            var day = LocalDate.parse(text);
            if (day.toString().equals(text)) {
                return day;
            }
        } catch (DateTimeException e) {
            throw unreadable("'%s' is not a date: %s".formatted(field, text), e);
        }
        throw unreadable("'%s' is not in the one shape of a date: %s".formatted(field, text));
    }

    private static @Nullable Long tokens(JsonParser parser, String field) throws IOException {
        return switch (parser.currentToken()) {
            case VALUE_NUMBER_INT -> Long.valueOf(parser.getLongValue());
            case VALUE_STRING -> {
                var text = string(parser, field);
                if (!UNMEASURED.equals(text)) {
                    throw unreadable("'%s' is an integer or '%s': %s".formatted(field, UNMEASURED, text));
                }
                yield null;
            }
            case null, default -> throw unreadable("'%s' must be an integer or '%s'".formatted(field, UNMEASURED));
        };
    }

    private static void writeTokens(JsonGenerator generator, String field, @Nullable Long value) throws IOException {
        if (value == null) {
            generator.writeStringField(field, UNMEASURED);
        } else {
            generator.writeNumberField(field, value);
        }
    }

    private static void writeNullableText(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }
}
