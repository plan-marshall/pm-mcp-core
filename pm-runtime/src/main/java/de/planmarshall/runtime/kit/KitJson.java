/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static de.planmarshall.core.store.StrictJson.integer;
import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.requireFields;
import static de.planmarshall.core.store.StrictJson.requireObject;
import static de.planmarshall.core.store.StrictJson.stringList;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Supplier;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * What the codecs of the kit stores share beyond {@code StrictJson}: one closed object read member by member, a value
 * type's refusal turned into the document's, and arrays of strings.
 *
 * @since 0.1
 */
@UtilityClass
class KitJson {

    /** Reads one member, refusing one the object does not declare. */
    @FunctionalInterface
    interface MemberReader {

        /**
         * @param field the member's name; the parser is positioned on its value
         * @throws IOException if the document does not parse as JSON
         */
        void read(String field) throws IOException;
    }

    /**
     * @param parser   the parser, positioned on the object
     * @param name     the object's name in a refusal
     * @param members  reads each member
     * @param required the members the object must have
     * @throws IOException if the document does not parse as JSON
     */
    static void object(JsonParser parser, String name, MemberReader members, String... required) throws IOException {
        requireObject(parser, name);
        var seen = new HashSet<String>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            members.read(nextField(parser, seen));
        }
        requireFields(seen, name, required);
    }

    /**
     * @param name  the value's name in a refusal
     * @param value creates the value
     * @param <V>   the value
     * @return the value, its refusal turned into one of the document
     */
    static <V> V checked(String name, Supplier<V> value) {
        try {
            return value.get();
        } catch (IllegalArgumentException e) {
            throw unreadable("%s: %s".formatted(name, e.getMessage()), e);
        }
    }

    /**
     * @param parser the parser, positioned on the revision
     * @param field  the member's name
     * @return the revision
     * @throws IOException if the document does not parse as JSON
     */
    static long revision(JsonParser parser, String field) throws IOException {
        var revision = integer(parser, field);
        if (revision < 0) {
            throw unreadable("'%s' must not be negative: %d".formatted(field, revision));
        }
        return revision;
    }

    /**
     * @param parser the parser, positioned on the array
     * @param field  the member's name
     * @return the labels in their order
     * @throws IOException if the document does not parse as JSON
     */
    static Set<String> labels(JsonParser parser, String field) throws IOException {
        var names = stringList(parser, field);
        var unique = new LinkedHashSet<>(names);
        if (unique.size() != names.size()) {
            throw unreadable("'%s' names a label twice".formatted(field));
        }
        return unique;
    }

    static void writeStrings(JsonGenerator generator, String field, Collection<String> values) throws IOException {
        generator.writeArrayFieldStart(field);
        for (var value : values) {
            generator.writeString(value);
        }
        generator.writeEndArray();
    }

    /** Writes the number, or a JSON {@code null}. */
    static void writeInteger(JsonGenerator generator, String field, @Nullable Integer value) throws IOException {
        if (value == null) {
            generator.writeNullField(field);
        } else {
            generator.writeNumberField(field, value);
        }
    }
}
