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

import static java.nio.charset.StandardCharsets.UTF_8;

import java.util.LinkedHashMap;
import java.util.List;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.role.corpus.SchemaSubset;

/**
 * Checks a value against one definition of a kit schema with the engine's own {@link SchemaSubset}. This module's test
 * scope carries no JSON Schema validator and no dependency is added, so the local {@code $ref}s are resolved here; a
 * {@code oneOf} is not evaluated, and the tests name the branch they check.
 */
@UtilityClass
class KitSchemaCheck {

    private static final String LOCAL = "#/$defs/";

    /** @return the violations of the value against the document's root schema */
    static List<String> violations(String schema, JsonValue value) {
        var root = root(schema);
        return SchemaSubset.validate(value, resolve(root, root));
    }

    /** @return the violations of the value against the named definition of the schema */
    static List<String> violations(String schema, String definition, JsonValue value) {
        var root = root(schema);
        return SchemaSubset.validate(value, resolve(member(root, "$defs", definition), root));
    }

    /** @return the member at the path of object members */
    static JsonValue member(JsonValue value, String... path) {
        var current = value;
        for (var name : path) {
            current = ((JsonObject) current).get(name).orElseThrow();
        }
        return current;
    }

    /** @return the strings of the closed list at the path of the schema */
    static List<String> strings(String schema, String... path) {
        return ((JsonList) member(root(schema), path)).elements().stream()
                .map(element -> ((JsonString) element).value()).toList();
    }

    /** @return the member names of the object at the path of the schema, in order */
    static List<String> names(String schema, String... path) {
        return List.copyOf(((JsonObject) member(root(schema), path)).members().keySet());
    }

    private static JsonValue root(String schema) {
        return JsonValue.parse(SchemaResource.text(schema).getBytes(UTF_8));
    }

    private static JsonValue resolve(JsonValue value, JsonValue root) {
        return switch (value) {
            case JsonObject object when object.get("$ref").orElse(null) instanceof JsonString(var reference)
                    && reference.startsWith(LOCAL) ->
                    resolve(member(root, "$defs", reference.substring(LOCAL.length())), root);
            case JsonObject(var members) -> {
                var resolved = new LinkedHashMap<String, JsonValue>();
                members.forEach((name, member) -> resolved.put(name, resolve(member, root)));
                yield new JsonObject(resolved);
            }
            case JsonList(var elements) -> new JsonList(elements.stream()
                    .map(element -> resolve(element, root)).toList());
            default -> value;
        };
    }
}
