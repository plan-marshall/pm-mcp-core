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
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.FailureEnvelope.FailureClass;

/**
 * Reads and writes one {@link FailureEnvelope} line of {@code failures.jsonl} against
 * {@code failure-envelope.schema.json}.
 *
 * @since 0.1
 */
@UtilityClass
public class FailureEnvelopeCodec {

    private static final String RECORD = "failure envelope";

    private static final String FIELD_FAILURE_ID = "failure_id";
    private static final String FIELD_GATHER_JOB_ID = "gather_job_id";
    private static final String FIELD_GATHER_STATE_ID = "gather_state_id";
    private static final String FIELD_CLASS = "class";
    private static final String FIELD_KIND = "kind";
    private static final String FIELD_SOURCE = "source";
    private static final String FIELD_FILE = "file";
    private static final String FIELD_LINE = "line";
    private static final String FIELD_MESSAGE = "message";
    private static final String FIELD_FINGERPRINT = "fingerprint";
    private static final String FIELD_EXCERPT_URI = "excerpt_uri";
    private static final String FIELD_BASELINE = "baseline";
    private static final String FIELD_GATE = "gate";
    private static final String FIELD_WAIVABLE = "waivable";
    private static final String FIELD_RECORDED_AT = "recorded_at";

    /**
     * @param envelope a failure envelope
     * @return the record as one JSON object, UTF-8 encoded, without a trailing newline
     */
    public static byte[] write(FailureEnvelope envelope) {
        Objects.requireNonNull(envelope, "envelope");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            write(generator, envelope);
        } catch (IOException e) {
            throw new UncheckedIOException("Failure envelope cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the record was read from, named in any refusal
     * @param document one JSON record, UTF-8 encoded
     * @return the decoded envelope
     * @throws StoreRefusal if the record has another version or violates {@code failure-envelope.schema.json}
     */
    public static FailureEnvelope read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, FailureEnvelope.FORMAT_VERSION, FailureEnvelopeCodec::readObject);
    }

    private static void write(JsonGenerator generator, FailureEnvelope envelope) throws IOException {
        generator.writeStartObject();
        generator.writeNumberField(FIELD_FORMAT_VERSION, FailureEnvelope.FORMAT_VERSION);
        generator.writeStringField(FIELD_FAILURE_ID, envelope.failureId());
        writeNullableString(generator, FIELD_GATHER_JOB_ID, envelope.gatherJobId());
        generator.writeStringField(FIELD_GATHER_STATE_ID, envelope.gatherStateId());
        generator.writeStringField(FIELD_CLASS, envelope.failureClass().wireName());
        generator.writeStringField(FIELD_KIND, envelope.kind());
        generator.writeStringField(FIELD_SOURCE, envelope.source());
        writeIfPresent(generator, FIELD_FILE, envelope.file());
        if (envelope.line() != null) {
            generator.writeNumberField(FIELD_LINE, envelope.line());
        }
        generator.writeStringField(FIELD_MESSAGE, envelope.message());
        generator.writeStringField(FIELD_FINGERPRINT, envelope.fingerprint());
        writeIfPresent(generator, FIELD_EXCERPT_URI, envelope.excerptUri());
        generator.writeBooleanField(FIELD_BASELINE, envelope.baseline());
        writeIfPresent(generator, FIELD_GATE, envelope.gate());
        generator.writeBooleanField(FIELD_WAIVABLE, envelope.waivable());
        writeInstant(generator, FIELD_RECORDED_AT, envelope.recordedAt());
        generator.writeEndObject();
    }

    private static FailureEnvelope readObject(JsonParser parser) throws IOException {
        requireObject(parser, RECORD);
        var builder = FailureEnvelope.builder().baseline(false);
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> integer(parser, field);
                case FIELD_FAILURE_ID -> builder.failureId(string(parser, field));
                case FIELD_GATHER_JOB_ID -> builder.gatherJobId(nullableString(parser, field).orElse(null));
                case FIELD_GATHER_STATE_ID -> builder.gatherStateId(string(parser, field));
                case FIELD_CLASS -> builder.failureClass(WaiverRecordCodec.enumValue(string(parser, field),
                        FailureClass::fromWireName, field));
                case FIELD_KIND -> builder.kind(string(parser, field));
                case FIELD_SOURCE -> builder.source(string(parser, field));
                case FIELD_FILE -> builder.file(nullableString(parser, field).orElse(null));
                case FIELD_LINE -> builder.line(nullableInt(parser, field).orElse(null));
                case FIELD_MESSAGE -> builder.message(string(parser, field));
                case FIELD_FINGERPRINT -> builder.fingerprint(string(parser, field));
                case FIELD_EXCERPT_URI -> builder.excerptUri(nullableString(parser, field).orElse(null));
                case FIELD_BASELINE -> builder.baseline(bool(parser, field));
                case FIELD_GATE -> builder.gate(nullableString(parser, field).orElse(null));
                case FIELD_WAIVABLE -> builder.waivable(bool(parser, field));
                case FIELD_RECORDED_AT -> builder.recordedAt(instant(parser, field));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, RECORD, FIELD_FORMAT_VERSION, FIELD_FAILURE_ID, FIELD_GATHER_JOB_ID,
                FIELD_GATHER_STATE_ID, FIELD_CLASS, FIELD_KIND, FIELD_SOURCE, FIELD_MESSAGE, FIELD_FINGERPRINT,
                FIELD_WAIVABLE, FIELD_RECORDED_AT);
        try {
            return builder.build();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw unreadable("%s: %s".formatted(RECORD, e.getMessage()), e);
        }
    }

    private static Optional<Integer> nullableInt(JsonParser parser, String field) throws IOException {
        if (parser.currentToken() == JsonToken.VALUE_NULL) {
            return Optional.empty();
        }
        long value = integer(parser, field);
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw unreadable("'%s' is out of range: %d".formatted(field, value));
        }
        return Optional.of((int) value);
    }

    private static void writeNullableString(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeStringField(field, value);
        }
    }

    private static void writeIfPresent(JsonGenerator generator, String field, @Nullable String value)
            throws IOException {
        if (value != null) {
            generator.writeStringField(field, value);
        }
    }
}
