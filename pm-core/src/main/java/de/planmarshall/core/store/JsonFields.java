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

import static de.planmarshall.core.store.StrictJson.nextField;
import static de.planmarshall.core.store.StrictJson.undeclared;
import static de.planmarshall.core.store.StrictJson.unreadable;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The members of one JSON object of a deep document, read by name: every member that is asked for has to be there, and
 * every member that is there has to be asked for. A document of many small objects is read and written this way without
 * a loop over tokens for each of them.
 *
 * @since 0.1
 */
final class JsonFields {

    private static final String OUT_OF_RANGE = "'%s' is out of range: %d";

    private final String name;
    private final Map<?, ?> members;
    private final Set<String> asked = new HashSet<>();

    private JsonFields(String name, Map<?, ?> members) {
        this.name = name;
        this.members = members;
    }

    /**
     * Reads the object the parser stands at.
     *
     * @param parser the parser, at the start of an object
     * @param name   what the object is, named by a refusal
     * @param reader reads its members
     * @param <T>    what the object holds
     * @return what the reader made of it
     * @throws IOException if the document cannot be parsed
     */
    static <T> T read(JsonParser parser, String name, Function<JsonFields, T> reader) throws IOException {
        return object(name, value(parser), reader);
    }

    private static <T> T object(String name, Object value, Function<JsonFields, T> reader) {
        if (!(value instanceof Map<?, ?> members)) {
            throw unreadable("'%s' must be an object".formatted(name));
        }
        var fields = new JsonFields(name, members);
        T read;
        try {
            read = reader.apply(fields);
        } catch (IllegalArgumentException e) {
            throw unreadable("%s: %s".formatted(name, e.getMessage()), e);
        }
        for (var member : members.keySet()) {
            if (!fields.asked.contains(member)) {
                throw undeclared("%s.%s".formatted(name, member));
            }
        }
        return read;
    }

    /** The value the parser stands at; an empty {@link Optional} for a JSON {@code null}. */
    private static Object value(JsonParser parser) throws IOException {
        return switch (parser.currentToken()) {
            case START_OBJECT -> {
                var read = new LinkedHashMap<String, Object>();
                var seen = new HashSet<String>();
                while (parser.nextToken() == JsonToken.FIELD_NAME) {
                    var field = nextField(parser, seen);
                    read.put(field, value(parser));
                }
                yield read;
            }
            case START_ARRAY -> {
                var read = new ArrayList<>();
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    read.add(value(parser));
                }
                yield read;
            }
            case VALUE_STRING -> parser.getText();
            case VALUE_NUMBER_INT -> parser.getLongValue();
            case VALUE_TRUE -> true;
            case VALUE_FALSE -> false;
            case VALUE_NULL -> Optional.empty();
            case null, default -> throw unreadable("a value of a kind the document does not have");
        };
    }

    private Object value(String field) {
        asked.add(field);
        var value = members.get(field);
        if (value == null) {
            throw unreadable("field '%s' of the %s is missing".formatted(field, name));
        }
        return value;
    }

    private static <T> T typed(String field, Object value, Class<T> type) {
        if (!type.isInstance(value)) {
            throw unreadable("'%s' must be a %s".formatted(field, type.getSimpleName()));
        }
        return type.cast(value);
    }

    /** @return the text of a member */
    String text(String field) {
        return typed(field, value(field), String.class);
    }

    /** @return the text of a member; empty for a JSON {@code null} */
    Optional<String> textOrNull(String field) {
        return orNull(field, value -> typed(field, value, String.class));
    }

    /** @return the number of a member, not negative */
    int number(String field) {
        return intNumber(field, value(field));
    }

    /** @return the number of a member that can be larger than an {@code int}, not negative */
    long longNumber(String field) {
        return longNumber(field, value(field));
    }

    /** @return the number of a member as an {@code int}, not negative; empty for a JSON {@code null} */
    Optional<Integer> intOrNull(String field) {
        return orNull(field, value -> intNumber(field, value));
    }

    /** @return the number of a member, not negative; empty for a JSON {@code null} */
    Optional<Long> numberOrNull(String field) {
        return orNull(field, value -> longNumber(field, value));
    }

    private static int intNumber(String field, Object value) {
        var number = longNumber(field, value);
        if (number > Integer.MAX_VALUE) {
            throw unreadable(OUT_OF_RANGE.formatted(field, number));
        }
        return (int) number;
    }

    private static long longNumber(String field, Object value) {
        long number = typed(field, value, Long.class);
        if (number < 0 || number > Long.MAX_VALUE / 2) {
            throw unreadable(OUT_OF_RANGE.formatted(field, number));
        }
        return number;
    }

    /** @return the truth value of a member */
    boolean bool(String field) {
        return typed(field, value(field), Boolean.class);
    }

    /** @return the instant of a member, in the one shape the writer gives it */
    Instant instant(String field) {
        var text = text(field);
        try {
            var instant = Instant.parse(text);
            if (instant.toString().equals(text)) {
                return instant;
            }
        } catch (DateTimeException e) {
            throw unreadable("'%s' is not an instant: %s".formatted(field, text), e);
        }
        throw unreadable("'%s' is not in the one shape of an instant: %s".formatted(field, text));
    }

    /** @return the texts of a list */
    List<String> texts(String field) {
        return elements(field, element -> typed(field, element, String.class));
    }

    /** @return the numbers of a list, not negative */
    List<Integer> numbers(String field) {
        return elements(field, element -> intNumber(field, element));
    }

    /** @return the objects of a list */
    <T> List<T> objects(String field, Function<JsonFields, T> reader) {
        return elements(field, element -> object(field, element, reader));
    }

    private <T> List<T> elements(String field, Function<Object, T> reader) {
        if (!(value(field) instanceof List<?> elements)) {
            throw unreadable("'%s' must be a list".formatted(field));
        }
        var read = new ArrayList<T>();
        for (Object element : elements) {
            read.add(reader.apply(element));
        }
        return List.copyOf(read);
    }

    /** @return the object of a member */
    <T> T object(String field, Function<JsonFields, T> reader) {
        return object(field, value(field), reader);
    }

    /** @return the object of a member; empty for a JSON {@code null} */
    <T> Optional<T> objectOrNull(String field, Function<JsonFields, T> reader) {
        return orNull(field, value -> object(field, value, reader));
    }

    private <T> Optional<T> orNull(String field, Function<Object, T> reader) {
        var value = value(field);
        return Optional.empty().equals(value) ? Optional.empty() : Optional.of(reader.apply(value));
    }

    /**
     * Writes a value made of maps, lists, texts, numbers, truth values, instants and {@code null}.
     *
     * @param generator the generator
     * @param value     the value
     * @throws IOException if the generator cannot write
     */
    static void write(JsonGenerator generator, @Nullable Object value) throws IOException {
        switch (value) {
            case Map<?, ?> object -> {
                generator.writeStartObject();
                for (var member : object.entrySet()) {
                    generator.writeFieldName(String.valueOf(member.getKey()));
                    write(generator, member.getValue());
                }
                generator.writeEndObject();
            }
            case List<?> list -> {
                generator.writeStartArray();
                for (var element : list) {
                    write(generator, element);
                }
                generator.writeEndArray();
            }
            case Number number -> generator.writeNumber(number.longValue());
            case Boolean truth -> generator.writeBoolean(truth);
            case null -> generator.writeNull();
            default -> generator.writeString(value.toString());
        }
    }
}
