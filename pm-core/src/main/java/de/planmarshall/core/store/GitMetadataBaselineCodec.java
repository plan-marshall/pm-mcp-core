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
import static de.planmarshall.core.store.StrictJson.map;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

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
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.experimental.UtilityClass;

/**
 * Reads and writes {@code baseline.json} (Store Schemas § Git Metadata Baseline):
 * {@code {"format_version": 1, "withheld": false, "parts": {"<part name>": "<digest>"}}}.
 * <p>
 * The reader accepts exactly one shape: the current format version, only the declared members, each at most once,
 * every required member, and a part name and digest within their bounds. A withheld baseline names no part. Anything
 * else is unreadable, never an empty baseline, and the refusal names the file
 * ({@link GitMetadataBaselineStore} reports it as is; the guard reads a refusal as the fail-closed part).
 *
 * @since 0.1
 */
@UtilityClass
public class GitMetadataBaselineCodec {

    private static final String FIELD_WITHHELD = "withheld";
    private static final String FIELD_PARTS = "parts";

    /** The members of the document, in the order the schema declares them. */
    public static final List<String> MEMBERS = List.of(FIELD_FORMAT_VERSION, FIELD_WITHHELD, FIELD_PARTS);

    /**
     * @param baseline the baseline
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(GitMetadataBaseline baseline) {
        Objects.requireNonNull(baseline, "baseline");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, GitMetadataBaseline.FORMAT_VERSION);
            generator.writeBooleanField(FIELD_WITHHELD, baseline.withheld());
            generator.writeObjectFieldStart(FIELD_PARTS);
            for (var entry : baseline.parts().entrySet()) {
                generator.writeStringField(entry.getKey(), entry.getValue());
            }
            generator.writeEndObject();
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("Git-metadata baseline document cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document a baseline document, UTF-8 encoded
     * @return the baseline
     * @throws StoreRefusal if the document declares another format version or is unreadable
     */
    public static GitMetadataBaseline read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, GitMetadataBaseline.FORMAT_VERSION,
                GitMetadataBaselineCodec::readDocument);
    }

    private static GitMetadataBaseline readDocument(JsonParser parser) throws IOException {
        var withheld = false;
        SortedMap<String, String> parts = new TreeMap<>();
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> parser.skipChildren();
                case FIELD_WITHHELD -> withheld = bool(parser, field);
                case FIELD_PARTS -> parts.putAll(map(parser, field, StrictJson::string));
                default -> throw undeclared(field);
            }
        }
        requireFields(seen, "document", FIELD_WITHHELD, FIELD_PARTS);
        try {
            return new GitMetadataBaseline(withheld, parts);
        } catch (IllegalArgumentException e) {
            throw unreadable(e.getMessage(), e);
        }
    }
}
