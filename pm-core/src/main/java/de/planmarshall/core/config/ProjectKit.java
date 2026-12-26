/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonNode;

/**
 * The project's whitelist of the kit, {@code kit} of {@code local-config.json} (Store Schemas § Operator Local
 * Configuration; Kits Specification § The Levels): the ids of the registry items the project switched on, per server
 * the tools it allows, the shipped items it switched off and the replacement of each shipped item it replaced.
 * <p>
 * {@link #from(JsonNode)} reads a closed {@code kit} object: an undeclared member, an item id or tool name outside
 * its grammar, a duplicate id, a replacement that names no switched-on item, a replacement of an item by itself or in a
 * circle, a server entry for an item that is not switched on, an item both switched on and switched off and an item both
 * switched off and replaced are refused. The canonical constructor copies the given collections without applying those
 * document rules; {@code from} is the validating entry point. An absent
 * {@code kit} is not an empty whitelist: the first is answered by {@code Optional.empty()} from
 * {@link ConfigFileReader#projectKit(ConfigFileReader.Reading)} and means the default of the onboarding's proposal,
 * while a present {@code kit} with an empty {@code items} list is the operator's choice of no item.
 * <p>
 * The project's own source of truth for the item and tool grammars is Identifiers § The Identifier Registry,
 * {@code id-kit-item} and {@code id-tool-name}. The project's write of the value is the operator's act, through
 * {@link de.planmarshall.core.store.ProjectKitStore}.
 *
 * @param items        the ids of the registry items the project switched on
 * @param tools        per server item id the tool names the project allows
 * @param switchedOff  the shipped item ids the project switched off
 * @param replacements per replaced item id the id of the item that replaces it in the project's whitelist
 * @since 0.1
 */
@Builder
public record ProjectKit(Set<String> items, Map<String, Set<String>> tools, Set<String> switchedOff,
Map<String, String> replacements) {

    /** The kit item id grammar of the identifier registry ({@code id-kit-item}). */
    public static final String ITEM_ID_PATTERN = "^[a-z][a-z0-9-]{1,47}$";

    /** The tool name grammar of the identifier registry ({@code id-tool-name}). */
    public static final String TOOL_NAME_PATTERN = "^[A-Za-z][A-Za-z0-9_.-]{0,63}$";

    private static final Pattern ITEM_ID = Pattern.compile(ITEM_ID_PATTERN);
    private static final Pattern TOOL_NAME = Pattern.compile(TOOL_NAME_PATTERN);

    private static final String MEMBER_ITEMS = "items";
    private static final String MEMBER_TOOLS = "tools";
    private static final String MEMBER_SWITCHED_OFF = "switched_off";
    private static final String MEMBER_REPLACEMENTS = "replacements";

    private static final Set<String> MEMBERS = Set.of(MEMBER_ITEMS, MEMBER_TOOLS, MEMBER_SWITCHED_OFF,
            MEMBER_REPLACEMENTS);

    /**
     * @throws NullPointerException if the items, tools, switched off set or replacements are {@code null}
     */
    public ProjectKit {
        items = Collections.unmodifiableSet(new LinkedHashSet<>(Objects.requireNonNull(items, MEMBER_ITEMS)));
        var toolsCopy = new LinkedHashMap<String, Set<String>>();
        Objects.requireNonNull(tools, MEMBER_TOOLS).forEach(
                (server, names) -> toolsCopy.put(server, Collections.unmodifiableSet(new LinkedHashSet<>(names))));
        tools = Collections.unmodifiableMap(toolsCopy);
        switchedOff = Collections.unmodifiableSet(
                new LinkedHashSet<>(Objects.requireNonNull(switchedOff, "switchedOff")));
        replacements = Collections.unmodifiableMap(
                new LinkedHashMap<>(Objects.requireNonNull(replacements, MEMBER_REPLACEMENTS)));
    }

    /**
     * @param items the ids of the items that are switched on
     * @return the kit with these items and no other decision
     */
    public static ProjectKit ofItems(Collection<String> items) {
        return new ProjectKit(new LinkedHashSet<>(items), Map.of(), Set.of(), Map.of());
    }

    /**
     * @param name a tool name of a server
     * @return whether the name is within the grammar of a kit's tool names
     */
    public static boolean isToolName(String name) {
        return TOOL_NAME.matcher(name).matches();
    }

    /** @return the {@code kit} member of {@code local-config.json}, which {@link #from(JsonNode)} reads back */
    public JsonNode toNode() {
        var toolMembers = new LinkedHashMap<String, JsonNode>();
        tools.forEach((server, names) -> toolMembers.put(server, strings(names)));
        var replacementMembers = new LinkedHashMap<String, JsonNode>();
        replacements.forEach((replaced, by) -> replacementMembers.put(replaced, JsonNode.string(by)));
        return JsonNode.object(Map.of(MEMBER_ITEMS, strings(items), MEMBER_TOOLS, JsonNode.object(toolMembers),
                MEMBER_SWITCHED_OFF, strings(switchedOff), MEMBER_REPLACEMENTS, JsonNode.object(replacementMembers)));
    }

    private static JsonNode strings(Collection<String> values) {
        return JsonNode.array(values.stream().map(JsonNode::string).toList());
    }

    /**
     * @return the closed member names of a {@code kit} object
     */
    static Set<String> members() {
        return MEMBERS;
    }

    /**
     * Reads one {@code kit} member of {@code local-config.json} into the typed value, applying the closed schema's
     * shape and the cross-member rules the schema cannot express.
     *
     * @param node the parsed {@code kit} value
     * @return the typed kit
     * @throws NullPointerException     if the node is {@code null}
     * @throws IllegalArgumentException if the node is not an object, carries a member outside the closed set, or
     *                                  breaks a grammar, uniqueness, membership or replacement rule
     */
    public static ProjectKit from(JsonNode node) {
        return read(node, false);
    }

    /**
     * @param node a parsed {@code kit} value
     * @return the rule of the typed value the known members of the node break, in words; empty when they break none. An
     *         undeclared member is left to the configuration reader's key table, which reports it at its own pointer
     * @throws NullPointerException if the node is {@code null}
     */
    static Optional<String> refusal(JsonNode node) {
        Objects.requireNonNull(node, "node");
        try {
            read(node, true);
            return Optional.empty();
        } catch (IllegalArgumentException e) {
            return Optional.of(e.getMessage());
        }
    }

    private static ProjectKit read(JsonNode node, boolean unknownMembersAllowed) {
        Objects.requireNonNull(node, "node");
        if (!node.isObject()) {
            throw new IllegalArgumentException("'kit' must be an object");
        }
        if (!unknownMembersAllowed) {
            for (var member : node.members().keySet()) {
                if (!MEMBERS.contains(member)) {
                    throw new IllegalArgumentException("'kit' carries no member '%s'".formatted(member));
                }
            }
        }
        var items = strings(node.member(MEMBER_ITEMS).orElse(null), MEMBER_ITEMS, "kit item id");
        var switchedOff = strings(node.member(MEMBER_SWITCHED_OFF).orElse(null), MEMBER_SWITCHED_OFF,
                "kit item id");
        for (var item : items) {
            if (switchedOff.contains(item)) {
                throw new IllegalArgumentException("'kit' switches on and switches off '%s'".formatted(item));
            }
        }
        return new ProjectKit(items, tools(node.member(MEMBER_TOOLS).orElse(null), items), switchedOff,
                replacements(node.member(MEMBER_REPLACEMENTS).orElse(null), items, switchedOff));
    }

    private static Set<String> strings(@Nullable JsonNode node, String member, String what) {
        if (node == null) {
            return Set.of();
        }
        if (!node.isArray()) {
            throw new IllegalArgumentException("'kit.%s' must be an array".formatted(member));
        }
        var values = new LinkedHashSet<String>();
        for (var element : node.elements()) {
            var value = element.text().orElse(null);
            if (value == null || !ITEM_ID.matcher(value).matches()) {
                throw new IllegalArgumentException(
                        "'kit.%s' entry is no %s: %s".formatted(member, what, element));
            }
            if (!values.add(value)) {
                throw new IllegalArgumentException(
                        "'kit.%s' lists '%s' more than once".formatted(member, value));
            }
        }
        return values;
    }

    private static Map<String, Set<String>> tools(@Nullable JsonNode node, Set<String> items) {
        if (node == null) {
            return Map.of();
        }
        if (!node.isObject()) {
            throw new IllegalArgumentException("'kit.tools' must be an object");
        }
        var tools = new LinkedHashMap<String, Set<String>>();
        for (var entry : node.members().entrySet()) {
            tools.put(entry.getKey(), toolNames(entry.getKey(), entry.getValue(), items));
        }
        return tools;
    }

    private static Set<String> toolNames(String server, JsonNode node, Set<String> items) {
        if (!ITEM_ID.matcher(server).matches()) {
            throw new IllegalArgumentException("'kit.tools' names no kit item id: " + server);
        }
        if (!items.contains(server)) {
            throw new IllegalArgumentException(
                    "'kit.tools' names item '%s' that the project did not switch on".formatted(server));
        }
        if (!node.isArray()) {
            throw new IllegalArgumentException("'kit.tools.%s' must be an array".formatted(server));
        }
        var allowed = new LinkedHashSet<String>();
        for (var element : node.elements()) {
            var name = element.text().orElse(null);
            if (name == null || !TOOL_NAME.matcher(name).matches()) {
                throw new IllegalArgumentException(
                        "'kit.tools.%s' entry is no tool name: %s".formatted(server, element));
            }
            if (!allowed.add(name)) {
                throw new IllegalArgumentException(
                        "'kit.tools.%s' lists '%s' more than once".formatted(server, name));
            }
        }
        return allowed;
    }

    private static Map<String, String> replacements(@Nullable JsonNode node, Set<String> items,
            Set<String> switchedOff) {
        if (node == null) {
            return Map.of();
        }
        if (!node.isObject()) {
            throw new IllegalArgumentException("'kit.replacements' must be an object");
        }
        var replacements = new LinkedHashMap<String, String>();
        for (var entry : node.members().entrySet()) {
            var shipped = entry.getKey();
            if (!ITEM_ID.matcher(shipped).matches()) {
                throw new IllegalArgumentException("'kit.replacements' names no kit item id: " + shipped);
            }
            if (switchedOff.contains(shipped)) {
                throw new IllegalArgumentException(
                        "'kit' switches off and replaces '%s'".formatted(shipped));
            }
            var replacement = entry.getValue().text().orElse(null);
            if (replacement == null || !ITEM_ID.matcher(replacement).matches()) {
                throw new IllegalArgumentException(
                        "'kit.replacements.%s' names no kit item id: %s".formatted(shipped, entry.getValue()));
            }
            if (replacement.equals(shipped)) {
                throw new IllegalArgumentException("'kit.replacements' replaces '%s' by itself".formatted(shipped));
            }
            if (!items.contains(replacement)) {
                throw new IllegalArgumentException(
                        "'kit.replacements.%s' names no switched-on item: %s".formatted(shipped, replacement));
            }
            replacements.put(shipped, replacement);
        }
        refuseCircle(replacements);
        return replacements;
    }

    /** Items that replace each other in a circle leave none of them, so the circle is refused; a chain ends in one. */
    private static void refuseCircle(Map<String, String> replacements) {
        var settled = new HashSet<String>();
        for (var start : replacements.keySet()) {
            var path = new LinkedHashSet<String>();
            var current = start;
            while (current != null && !settled.contains(current) && path.add(current)) {
                current = replacements.get(current);
            }
            if (current != null && path.contains(current)) {
                var entry = current;
                throw new IllegalArgumentException("'kit.replacements' replaces in a circle: "
                        + path.stream().dropWhile(id -> !id.equals(entry)).collect(Collectors.joining(", ")));
            }
            settled.addAll(path);
        }
    }
}
