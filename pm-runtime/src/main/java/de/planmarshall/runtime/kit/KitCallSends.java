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

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonBoolean;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;

/**
 * What a call to a remote server sends (Kits § What a Call Sends): the host of its URL and, per recorded tool, the
 * names of the parameters of its input schema, the required ones marked, derived from {@link KitTool#inputSchema()}
 * and from no statement of the server.
 * <p>
 * Only top-level members of the schema's {@code properties} count as call parameters; a nested object contributes its
 * own name and not its children's names. A schema that carries {@code $ref}, {@code patternProperties}, conditional
 * keywords ({@code dependentRequired}, {@code dependentSchemas}, {@code dependencies}, {@code if}/{@code then}/
 * {@code else}) or a composed keyword ({@code allOf}, {@code anyOf}, {@code oneOf}), declares malformed
 * {@code properties}/{@code required}/{@code type} members, or does not declare {@code additionalProperties: false},
 * admits members it does not name: {@link ToolSends#admitsUnnamed()} is {@code true} and the tool is shown as such,
 * never as an empty parameter list. A scalar schema lists no parameters.
 *
 * @since 0.1
 */
@UtilityClass
public final class KitCallSends {

    private static final String TYPE = "type";
    private static final String PROPERTIES = "properties";
    private static final String REQUIRED = "required";
    private static final String OBJECT = "object";
    private static final Set<String> SCHEMA_TYPES = Set.of("null", "boolean", OBJECT, "array", "number", "string",
            "integer");

    /**
     * One parameter of a tool's input schema at the top level.
     *
     * @param name     the member name of the schema's {@code properties}
     * @param required whether the schema's {@code required} list names it
     * @since 0.1
     */
    public record Parameter(String name, boolean required) {

        /**
         * @throws NullPointerException if the name is {@code null}
         */
        public Parameter {
            Objects.requireNonNull(name, "name");
        }
    }

    /**
     * What one tool accepts at the top level of its input schema.
     *
     * @param tool          the tool's name
     * @param parameters    the named top-level parameters, in the order of the schema
     * @param admitsUnnamed whether the schema admits members it does not name (a {@code $ref} or no
     *                      {@code additionalProperties: false})
     * @since 0.1
     */
    public record ToolSends(String tool, List<Parameter> parameters, boolean admitsUnnamed) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public ToolSends {
            Objects.requireNonNull(tool, "tool");
            parameters = List.copyOf(parameters);
        }
    }

    /**
     * What a call to a remote server sends.
     *
     * @param host  the host of the server's URL
     * @param tools the tools with their parameters, in the order of the tool list
     * @since 0.1
     */
    public record CallSends(String host, List<ToolSends> tools) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public CallSends {
            Objects.requireNonNull(host, "host");
            tools = List.copyOf(tools);
        }
    }

    /**
     * Derives what a call to a remote server sends from its URL and recorded tool list.
     *
     * @param location the remote server's HTTPS URL
     * @param tools    the recorded tools
     * @return the host and the tools' parameter names
     */
    public static CallSends of(String location, List<KitTool> tools) {
        Objects.requireNonNull(location, "location");
        Objects.requireNonNull(tools, "tools");
        var host = URI.create(location).getHost();
        if (host == null) {
            host = location;
        }
        var derived = new ArrayList<ToolSends>();
        for (var tool : tools) {
            derived.add(derived(tool));
        }
        return new CallSends(host, derived);
    }

    /**
     * The pure rule of an unattended update: the parameter names of every recorded tool are unchanged. The same tools
     * with the same parameter name sets pass; a changed description or member order does not matter. A tool that
     * admits unnamed members on either side fails closed, because its names cannot be proven unchanged.
     *
     * @param recorded the recorded tools
     * @param offered  the tools the server offers now
     * @return whether the parameter names of every recorded tool are unchanged
     */
    public static boolean namesUnchanged(List<KitTool> recorded, List<KitTool> offered) {
        Objects.requireNonNull(recorded, "recorded");
        Objects.requireNonNull(offered, "offered");
        var before = byTool(recorded);
        var after = byTool(offered);
        if (!before.keySet().equals(after.keySet())) {
            return false;
        }
        for (var entry : before.entrySet()) {
            var now = after.get(entry.getKey());
            if (entry.getValue().admitsUnnamed() || now.admitsUnnamed()
                    || !names(entry.getValue()).equals(names(now))) {
                return false;
            }
        }
        return true;
    }

    private static Map<String, ToolSends> byTool(List<KitTool> tools) {
        var byName = new LinkedHashMap<String, ToolSends>();
        for (var tool : tools) {
            byName.put(tool.name(), derived(tool));
        }
        return byName;
    }

    private static LinkedHashSet<String> names(ToolSends sends) {
        var names = new LinkedHashSet<String>();
        sends.parameters().forEach(parameter -> names.add(parameter.name()));
        return names;
    }

    private static ToolSends derived(KitTool tool) {
        var schema = tool.inputSchema();
        if (!appliesToObject(schema) && !malformedType(schema)) {
            return new ToolSends(tool.name(), List.of(), false);
        }
        var propertiesMember = schema.get(PROPERTIES);
        var malformedProperties = propertiesMember.isPresent() && !(propertiesMember.get() instanceof JsonObject);
        var requiredMember = schema.get(REQUIRED);
        var malformedRequired = requiredMember.isPresent() && !isStringList(requiredMember.get());
        var properties = propertiesMember.filter(JsonObject.class::isInstance).map(JsonObject.class::cast);
        var required = malformedRequired ? List.<String>of() : requiredNames(schema);
        var parameters = new ArrayList<Parameter>();
        properties.ifPresent(object -> object.members().keySet()
                .forEach(name -> parameters.add(new Parameter(name, required.contains(name)))));
        var admitsUnnamed = malformedType(schema) || malformedProperties || malformedRequired
                || !explicitlyClosed(schema)
                || schema.get("$ref").isPresent()
                || schema.get("patternProperties").isPresent()
                || schema.get("allOf").isPresent()
                || schema.get("anyOf").isPresent()
                || schema.get("oneOf").isPresent()
                || schema.get("dependentRequired").isPresent()
                || schema.get("dependentSchemas").isPresent()
                || schema.get("dependencies").isPresent()
                || schema.get("if").isPresent()
                || schema.get("then").isPresent()
                || schema.get("else").isPresent();
        return new ToolSends(tool.name(), parameters, admitsUnnamed);
    }

    private static boolean appliesToObject(JsonObject schema) {
        var type = schema.get(TYPE);
        if (type.isEmpty()) {
            return true;
        }
        return objectType(type.get());
    }

    private static boolean malformedType(JsonObject schema) {
        var type = schema.get(TYPE);
        if (type.isEmpty()) {
            return false;
        }
        if (type.get() instanceof JsonValue.JsonString(String value)) {
            return !SCHEMA_TYPES.contains(value);
        }
        if (type.get() instanceof JsonValue.JsonList(var elements)) {
            return elements.isEmpty() || elements.stream()
                    .anyMatch(element -> !(element instanceof JsonValue.JsonString(String value))
                            || !SCHEMA_TYPES.contains(value));
        }
        return true;
    }

    private static boolean objectType(JsonValue type) {
        if (type instanceof JsonValue.JsonString(String value)) {
            return OBJECT.equals(value);
        }
        if (type instanceof JsonValue.JsonList(var elements)) {
            return elements.stream()
                    .anyMatch(element -> element instanceof JsonValue.JsonString(String value)
                            && OBJECT.equals(value));
        }
        return false;
    }

    private static boolean explicitlyClosed(JsonObject schema) {
        var additional = schema.get("additionalProperties");
        if (additional.isEmpty()) {
            return false;
        }
        return additional.get() instanceof JsonBoolean(boolean value) && !value;
    }

    private static boolean isStringList(JsonValue value) {
        if (!(value instanceof JsonValue.JsonList(var elements))) {
            return false;
        }
        return elements.stream().allMatch(JsonValue.JsonString.class::isInstance);
    }

    private static List<String> requiredNames(JsonObject schema) {
        return schema.get(REQUIRED)
                .filter(JsonValue.JsonList.class::isInstance)
                .map(JsonValue.JsonList.class::cast)
                .map(list -> list.elements().stream()
                        .filter(JsonValue.JsonString.class::isInstance)
                        .map(JsonValue.JsonString.class::cast)
                        .map(JsonValue.JsonString::value)
                        .toList())
                .orElse(List.of());
    }
}
