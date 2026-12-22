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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonBoolean;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonNumber;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;
import de.planmarshall.core.role.corpus.SchemaSubset;

/**
 * Checks a value against one definition of a kit schema with the engine's own {@link SchemaSubset}. This module's test
 * scope carries no JSON Schema validator and no dependency is added, so the local {@code $ref}s are resolved here, and
 * the keywords of the kit schemas that the subset leaves out are evaluated here: {@code minLength}, {@code uniqueItems},
 * {@code minProperties}, {@code propertyNames}, a schema as {@code additionalProperties} and {@code oneOf}.
 */
@UtilityClass
class KitSchemaCheck {

    private static final String LOCAL = "#/$defs/";

    /** @return the violations of the value against the document's root schema */
    static List<String> violations(String schema, JsonValue value) {
        var root = root(schema);
        return check(value, resolve(root, root));
    }

    /** @return the violations of the value against the named definition of the schema */
    static List<String> violations(String schema, String definition, JsonValue value) {
        var root = root(schema);
        return check(value, resolve(member(root, "$defs", definition), root));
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

    static JsonValue root(String schema) {
        return JsonValue.parse(SchemaResource.text(schema).getBytes(UTF_8));
    }

    private static List<String> check(JsonValue value, JsonValue schema) {
        var violations = new ArrayList<>(SchemaSubset.validate(value, schema));
        if (schema instanceof JsonObject keywords) {
            checkRest(value, keywords, violations);
        }
        return List.copyOf(violations);
    }

    /** Checks what the subset leaves out; it has checked the declared members and the items of the value itself. */
    private static void checkRest(JsonValue value, JsonObject schema, List<String> violations) {
        if (schema.get("oneOf").orElse(null) instanceof JsonList(var branches)
                && branches.stream().filter(branch -> check(value, branch).isEmpty()).count() != 1) {
            violations.add("not exactly one branch of oneOf holds: " + value.toJson());
        }
        switch (value) {
            case JsonString(var text) when text.codePointCount(0, text.length()) < minimum(schema, "minLength") ->
                violations.add("shorter than minLength: " + value.toJson());
            case JsonList(var elements) -> checkElements(elements, schema, violations);
            case JsonObject(var members) -> checkMembers(members, schema, violations);
            default -> {
                // the subset checks every keyword of the other values
            }
        }
    }

    private static void checkElements(List<JsonValue> elements, JsonObject schema, List<String> violations) {
        if (schema.get("uniqueItems").orElse(null) instanceof JsonBoolean(var unique) && unique
                && Set.copyOf(elements).size() < elements.size()) {
            violations.add("an element is listed twice");
        }
        if (schema.get("items").orElse(null) instanceof JsonObject items) {
            elements.forEach(element -> checkRest(element, items, violations));
        }
    }

    private static void checkMembers(Map<String, JsonValue> members, JsonObject schema, List<String> violations) {
        if (members.size() < minimum(schema, "minProperties")) {
            violations.add("fewer members than minProperties");
        }
        var declared = schema.get("properties").orElse(null) instanceof JsonObject(var properties) ? properties
                : Map.<String, JsonValue>of();
        members.forEach((name, member) -> {
            schema.get("propertyNames").ifPresent(names -> violations.addAll(check(new JsonString(name), names)));
            if (declared.get(name) instanceof JsonObject property) {
                checkRest(member, property, violations);
            } else if (schema.get("additionalProperties").orElse(null) instanceof JsonObject additional) {
                violations.addAll(check(member, additional));
            }
        });
    }

    private static int minimum(JsonObject schema, String keyword) {
        return schema.get(keyword).orElse(null) instanceof JsonNumber number ? number.value().intValueExact() : 0;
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
