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
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.string;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonEncoding;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * Reads and writes the landing record {@code landings.jsonl} (Store Schemas § Landing Record).
 * <p>
 * The reader checks the {@code format_version} first through {@link StrictJson#read}, then reads the record strictly:
 * the closed top level ({@code format_version}, {@code plan_id}, {@code envelope}), every member once, the plan-id
 * grammar and the envelope through {@link LandingEnvelopeCodec}. No production class validates a landing document
 * against a JSON schema: this codec is the strict reader, and the schema files are pinned to it by
 * {@code LandingRecordSchemaParityTest}.
 *
 * @since 0.1
 */
@UtilityClass
public class LandingRecordCodec {

    private static final String FIELD_PLAN_ID = "plan_id";
    private static final String FIELD_ENVELOPE = "envelope";

    /** The members of the record, in the order of the schema file. */
    public static final List<String> MEMBERS = List.copyOf(LandingRecord.MEMBERS);

    /** The members the record requires: every one of them. */
    public static final List<String> REQUIRED = List.copyOf(LandingRecord.REQUIRED);

    /**
     * @param record the record
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(LandingRecord landing) {
        Objects.requireNonNull(landing, "landing");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, LandingRecord.FORMAT_VERSION);
            generator.writeStringField(FIELD_PLAN_ID, landing.planId());
            generator.writeFieldName(FIELD_ENVELOPE);
            LandingEnvelopeCodec.write(generator, landing.envelope());
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The landing record cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document a landing record, UTF-8 encoded
     * @return the record
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of a landing
     *                      record
     */
    public static LandingRecord read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, LandingRecord.FORMAT_VERSION,
                LandingRecordCodec::readDocument);
    }

    private static LandingRecord readDocument(JsonParser parser)
            throws IOException {
        var builder = LandingRecord.builder();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> builder.formatVersion(LandingRecord.FORMAT_VERSION);
                case FIELD_PLAN_ID -> builder.planId(planId(string(parser, field)));
                case FIELD_ENVELOPE -> builder.envelope(LandingEnvelopeCodec.read(parser));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "landing record", REQUIRED.toArray(String[]::new));
        try {
            return builder.build();
        } catch (IllegalArgumentException e) {
            throw unreadable(String.valueOf(e.getMessage()), e);
        }
    }

    private static String planId(String value) {
        if (!LandingRecord.PLAN_ID.matcher(value).matches()) {
            throw unreadable("'plan_id' is not a plan id: %s".formatted(value));
        }
        return value;
    }
}
