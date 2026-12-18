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
import static de.planmarshall.core.store.StrictJson.string;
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
import java.util.Objects;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads and writes the epic's machine-side identity record {@code epics/<epic_id>/identity.json} (Store Schemas § Epic
 * &amp; Change Ledger Records, Epic Identity). The record has format version 1 and a closed schema: the optional
 * {@code letters} and {@code colour} members are both present or both absent, so a record written before the mark
 * existed reads as carrying no mark and writes back byte for byte.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicIdentityCodec {

    private static final String FIELD_LETTERS = "letters";
    private static final String FIELD_COLOUR = "colour";

    /**
     * @param identity the epic identity record
     * @return the document, UTF-8 encoded
     */
    public static byte[] write(EpicIdentity identity) {
        Objects.requireNonNull(identity, "identity");
        var out = new ByteArrayOutputStream();
        try (var generator = StrictJson.factory().createGenerator(out, JsonEncoding.UTF8)) {
            generator.writeStartObject();
            generator.writeNumberField(FIELD_FORMAT_VERSION, EpicIdentity.FORMAT_VERSION);
            if (identity.mark() != null) {
                generator.writeStringField(FIELD_LETTERS, identity.mark().letters());
                generator.writeStringField(FIELD_COLOUR, identity.mark().colour().wireName());
            }
            generator.writeEndObject();
        } catch (IOException e) {
            throw new UncheckedIOException("The epic identity cannot be written", e);
        }
        return out.toByteArray();
    }

    /**
     * @param file     the file the document was read from, named by a refusal
     * @param document an epic identity document, UTF-8 encoded
     * @return the epic identity record
     * @throws StoreRefusal if the document declares another format version or does not have the one shape of an epic
     *                      identity record
     */
    public static EpicIdentity read(Path file, byte[] document) {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(document, "document");
        return StrictJson.read(file, document, EpicIdentity.FORMAT_VERSION, parser -> {
            try {
                return readDocument(parser);
            } catch (IllegalArgumentException e) {
                throw unreadable(String.valueOf(e.getMessage()), e);
            }
        });
    }

    private static EpicIdentity readDocument(JsonParser parser) throws IOException {
        @Nullable String letters = null;
        @Nullable EpicColour colour = null;
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var field = nextField(parser, seen);
            switch (field) {
                case FIELD_FORMAT_VERSION -> parser.skipChildren();
                case FIELD_LETTERS -> letters = string(parser, field);
                case FIELD_COLOUR -> colour = colour(string(parser, field), field);
                default -> throw undeclared(field);
            }
        }
        if ((letters == null) != (colour == null)) {
            throw unreadable("the identity mark requires both 'letters' and 'colour'");
        }
        return new EpicIdentity(letters == null ? null : new EpicMark(letters, colour));
    }

    private static EpicColour colour(String text, String field) {
        return EpicColour.fromWireName(text)
                .orElseThrow(() -> unreadable("'%s' has the undeclared value '%s'".formatted(field, text)));
    }
}
