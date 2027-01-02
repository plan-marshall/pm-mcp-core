/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * Reads an untrusted JSON document into the bounded tree of maps, lists and scalars the discovery parsers extract from
 * (Domain Extensions § Per-Descriptor Failure Isolation).
 * <p>
 * The document is at most {@value #MAX_BYTES} bytes and nested at most {@value #MAX_DEPTH} deep; a member declared
 * twice, a number too large to read, a value outside these bounds or a document that is not JSON is a
 * {@link DescriptorParseException} for the descriptor, never a partial tree.
 *
 * @since 0.1
 */
@UtilityClass
final class JsonTreeReader {

    /** The largest descriptor document, in bytes. */
    static final int MAX_BYTES = 1024 * 1024;

    /** The largest nesting depth of a value. */
    static final int MAX_DEPTH = 32;

    /** A name is bounded by the document, so the length of a number is the one limit of the parser a document meets. */
    private static final JsonFactory JSON = JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNameLength(MAX_BYTES).build()).build();

    /**
     * @param content  the UTF-8 bytes of the document
     * @param fileName the file, as a refusal names it
     * @return the tree: a {@link Map} for an object, a {@link List} for an array, a {@link String}, {@link Long},
     *         {@link BigDecimal}, {@link Boolean} or {@code null} for a scalar
     * @throws DescriptorParseException if the document is too large, is not JSON, or breaks a bound of the reader
     */
    static @Nullable Object read(byte[] content, String fileName) {
        if (content.length > MAX_BYTES) {
            throw new DescriptorParseException("%s: the document has %d bytes, more than the %d of a descriptor"
                    .formatted(fileName, content.length, MAX_BYTES));
        }
        try (var parser = JSON.createParser(content)) {
            if (parser.nextToken() == null) {
                throw new DescriptorParseException("%s: the document is empty".formatted(fileName));
            }
            var root = readValue(parser, 0, fileName);
            if (parser.nextToken() != null) {
                throw new DescriptorParseException("%s: content after the document".formatted(fileName));
            }
            return root;
        } catch (StreamConstraintsException e) {
            throw numberTooLarge(fileName, e);
        } catch (JsonProcessingException e) {
            throw new DescriptorParseException("%s: not JSON: %s".formatted(fileName, e.getOriginalMessage()), e);
        } catch (IOException e) {
            throw new DescriptorParseException("%s: not readable: %s".formatted(fileName, e.getMessage()), e);
        }
    }

    private static @Nullable Object readValue(JsonParser parser, int depth, String fileName) throws IOException {
        if (depth > MAX_DEPTH) {
            throw new DescriptorParseException("%s: nested deeper than the %d of a descriptor"
                    .formatted(fileName, MAX_DEPTH));
        }
        return switch (parser.currentToken()) {
            case START_OBJECT -> readObject(parser, depth, fileName);
            case START_ARRAY -> readArray(parser, depth, fileName);
            case VALUE_STRING -> parser.getText();
            case VALUE_NUMBER_INT, VALUE_NUMBER_FLOAT -> readNumber(parser, fileName);
            case VALUE_TRUE -> Boolean.TRUE;
            case VALUE_FALSE -> Boolean.FALSE;
            case VALUE_NULL -> null;
            case null, default -> throw new DescriptorParseException("%s: not a JSON value".formatted(fileName));
        };
    }

    /** The parser has accepted the token as a number of JSON, so what fails here is its size. */
    private static Number readNumber(JsonParser parser, String fileName) throws IOException {
        try {
            if (parser.currentToken() == JsonToken.VALUE_NUMBER_INT) {
                return parser.getLongValue();
            }
            return parser.getDecimalValue();
        } catch (JsonProcessingException | NumberFormatException e) {
            throw numberTooLarge(fileName, e);
        }
    }

    private static DescriptorParseException numberTooLarge(String fileName, Exception cause) {
        return new DescriptorParseException("%s: a number is too large to read".formatted(fileName), cause);
    }

    private static Map<String, Object> readObject(JsonParser parser, int depth, String fileName) throws IOException {
        var members = new LinkedHashMap<String, Object>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var name = parser.currentName();
            if (members.containsKey(name)) {
                throw new DescriptorParseException("%s: member '%s' occurs twice".formatted(fileName, name));
            }
            parser.nextToken();
            members.put(name, readValue(parser, depth + 1, fileName));
        }
        return members;
    }

    private static List<Object> readArray(JsonParser parser, int depth, String fileName) throws IOException {
        var elements = new ArrayList<>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            elements.add(readValue(parser, depth + 1, fileName));
        }
        return elements;
    }
}
