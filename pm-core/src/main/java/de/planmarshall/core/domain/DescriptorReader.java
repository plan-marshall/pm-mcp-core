/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.profile.JsonNode;

/**
 * Reads an untrusted JSON document of this package — a domain descriptor ({@link DomainDescriptorValidator}) or the team
 * file {@code domains.json} ({@link DomainOverridesReader}) — as the bounded tree of a {@link JsonNode} (Domain Extensions
 * § Declarative Domain Descriptor Schema).
 * <p>
 * A document is untrusted content of a deployment, so the reader is bounded before any value of it is used: a
 * document of at most {@value #MAX_BYTES} bytes, values nested at most {@value #MAX_DEPTH} deep, strings of at most
 * {@value #MAX_STRING} characters, and no member twice. Whatever it refuses, it refuses as a
 * {@link DomainDescriptorRefusal} naming the file and the JSON Pointer of the value that broke the bound. The tree type
 * is the module's one bounded JSON tree, {@link JsonNode}; its refusals are this reader's, not the profile package's.
 *
 * @since 0.1
 */
@UtilityClass
final class DescriptorReader {

    /** The largest document the reader accepts, in bytes. */
    static final int MAX_BYTES = 64 * 1024;

    /** The largest nesting depth of a value. */
    static final int MAX_DEPTH = 16;

    /** The longest string of a document. */
    static final int MAX_STRING = 64 * 1024;

    private static final JsonFactory JSON = new JsonFactory();

    /**
     * @param document the document, UTF-8 encoded
     * @param fileName the descriptor file, as a refusal names it
     * @return the tree of the document
     * @throws DomainDescriptorRefusal if the document is too large, is not JSON, or breaks a bound of the reader
     */
    static JsonNode parse(byte[] document, String fileName) {
        if (document.length > MAX_BYTES) {
            throw DomainDescriptorRefusal.unreadable(fileName,
                    "the document has %d bytes, more than the %d the reader allows".formatted(document.length,
                            MAX_BYTES));
        }
        try (var parser = JSON.createParser(document)) {
            if (parser.nextToken() == null) {
                throw DomainDescriptorRefusal.unreadable(fileName, "", "the document is empty");
            }
            var root = readValue(parser, "", 0, fileName);
            if (parser.nextToken() != null) {
                throw DomainDescriptorRefusal.invalid(fileName, "", "content after the document");
            }
            return root;
        } catch (JsonProcessingException e) {
            var location = e.getLocation();
            var where = location == null ? ""
                    : " (line %d, column %d)".formatted(location.getLineNr(), location.getColumnNr());
            throw DomainDescriptorRefusal.unreadable(fileName, "not JSON: %s%s".formatted(e.getOriginalMessage(), where));
        } catch (IOException e) {
            throw DomainDescriptorRefusal.unreadable(fileName, "not readable: %s".formatted(e.getMessage()));
        }
    }

    private static JsonNode readValue(JsonParser parser, String pointer, int depth, String fileName) throws IOException {
        if (depth > MAX_DEPTH) {
            throw DomainDescriptorRefusal.unreadable(fileName, pointer,
                    "nested deeper than the %d levels the reader allows".formatted(MAX_DEPTH));
        }
        return switch (parser.currentToken()) {
            case START_OBJECT -> readObject(parser, pointer, depth, fileName);
            case START_ARRAY -> readArray(parser, pointer, depth, fileName);
            case VALUE_STRING -> JsonNode.string(readString(parser, pointer, fileName));
            case VALUE_NUMBER_INT -> JsonNode.integer(readInteger(parser, pointer, fileName));
            case VALUE_NUMBER_FLOAT -> JsonNode.decimal(readDecimal(parser, pointer, fileName));
            case VALUE_TRUE -> JsonNode.bool(true);
            case VALUE_FALSE -> JsonNode.bool(false);
            case VALUE_NULL -> JsonNode.nullValue();
            case null, default -> throw DomainDescriptorRefusal.invalid(fileName, pointer, "not a JSON value");
        };
    }

    private static JsonNode readObject(JsonParser parser, String pointer, int depth, String fileName)
            throws IOException {
        var members = new LinkedHashMap<String, JsonNode>();
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var name = parser.currentName();
            var memberPointer = DomainDescriptorRefusal.pointer(pointer, name);
            if (members.containsKey(name)) {
                throw DomainDescriptorRefusal.invalid(fileName, memberPointer, "member '%s' occurs twice"
                        .formatted(name));
            }
            parser.nextToken();
            members.put(name, readValue(parser, memberPointer, depth + 1, fileName));
        }
        return JsonNode.object(members);
    }

    private static JsonNode readArray(JsonParser parser, String pointer, int depth, String fileName) throws IOException {
        var elements = new ArrayList<JsonNode>();
        while (parser.nextToken() != JsonToken.END_ARRAY) {
            elements.add(readValue(parser, pointer + "/" + elements.size(), depth + 1, fileName));
        }
        return JsonNode.array(elements);
    }

    private static String readString(JsonParser parser, String pointer, String fileName) throws IOException {
        var text = parser.getText();
        if (text.length() > MAX_STRING) {
            throw DomainDescriptorRefusal.unreadable(fileName, pointer,
                    "a string of %d characters, longer than the %d the reader allows".formatted(text.length(),
                            MAX_STRING));
        }
        return text;
    }

    private static long readInteger(JsonParser parser, String pointer, String fileName) throws IOException {
        try {
            return parser.getLongValue();
        } catch (JsonProcessingException _) {
            throw DomainDescriptorRefusal.unreadable(fileName, pointer, "an integer outside the range of a long");
        }
    }

    private static BigDecimal readDecimal(JsonParser parser, String pointer, String fileName) throws IOException {
        try {
            var value = parser.getDecimalValue();
            if (value.precision() > 1000 || Math.abs((long) value.scale()) > 1000) {
                throw DomainDescriptorRefusal.unreadable(fileName, pointer,
                        "a number outside the range the reader allows");
            }
            return value;
        } catch (JsonProcessingException e) {
            throw DomainDescriptorRefusal.unreadable(fileName, pointer,
                    "a number that is not readable: " + e.getOriginalMessage());
        }
    }
}
