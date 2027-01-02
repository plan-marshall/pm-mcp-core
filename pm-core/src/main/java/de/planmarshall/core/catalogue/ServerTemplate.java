/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.kit.LicenceReadFrom;
import de.planmarshall.core.profile.JsonNode;
import de.planmarshall.core.role.RoleClass;

/**
 * One effective record of the local MCP server template catalogue (Domain Extensions § Local MCP Server Templates): the
 * template id, the server version, the pin of what is started, the launch arguments, the environment allowlist, the
 * fixed environment values, the egress hosts, the lifetime state, the allowed tools per role class, the licence of the
 * server and the switch.
 *
 * @param templateId        the key of the record, the template_id
 * @param version           the version of the server the record starts
 * @param packagePin        the pin of what is started: a package with its version and digest, or an executable with its
 *                          digest
 * @param argv              the launch arguments
 * @param env               the allowlist of environment variable names
 * @param envValues         the variables the record fixes for the server, each with its value
 * @param egressHosts       the hosts the server may reach
 * @param state             the lifetime state of a started server
 * @param toolsByRoleClass  the tools allowed per role class
 * @param licence           the licence of the server, or {@code null} when the record does not state it
 * @param enabled           whether the record is switched on
 * @since 0.1
 */
@Builder
@SuppressWarnings({"java:S6213", "java:S107", "java:S1192"})
// the specification calls every catalogue entry a record; the typed projection carries the record's member names
public record ServerTemplate(String templateId, String version, PackagePin packagePin, List<String> argv,
List<String> env, List<EnvValue> envValues, List<String> egressHosts, State state,
Map<RoleClass, List<String>> toolsByRoleClass, @Nullable TemplateLicence licence, boolean enabled) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public ServerTemplate {
        Objects.requireNonNull(templateId, "templateId");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(packagePin, "packagePin");
        argv = List.copyOf(Objects.requireNonNull(argv, "argv"));
        env = List.copyOf(Objects.requireNonNull(env, "env"));
        envValues = List.copyOf(Objects.requireNonNull(envValues, "envValues"));
        egressHosts = List.copyOf(Objects.requireNonNull(egressHosts, "egressHosts"));
        Objects.requireNonNull(state, "state");
        var copy = new LinkedHashMap<RoleClass, List<String>>();
        Objects.requireNonNull(toolsByRoleClass, "toolsByRoleClass").forEach((roleClass, tools) -> copy.put(
                Objects.requireNonNull(roleClass, "roleClass"), List.copyOf(Objects.requireNonNull(tools, "tools"))));
        toolsByRoleClass = Collections.unmodifiableMap(copy);
    }

    /**
     * The pin of what is started: a package with its version and SHA-256 digest, or an executable with its SHA-256
     * digest.
     *
     * @param kind    {@code package} or {@code executable}
     * @param name    the package name or the executable name
     * @param version the package version, absent for an executable
     * @param sha256  the lowercase hexadecimal SHA-256 digest
     * @since 0.1
     */
    @Builder
    public record PackagePin(String kind, String name, @Nullable String version, String sha256) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public PackagePin {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(sha256, "sha256");
        }
    }

    /**
     * One variable the record fixes for the server. The name is none the runtime composes, none of a credential and none
     * that loads code, and the value holds no secret; the validator of the catalogue refuses every other entry.
     *
     * @param name  the variable name
     * @param value the value the server gets
     * @since 0.1
     */
    public record EnvValue(String name, String value) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public EnvValue {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(value, "value");
        }
    }

    /** The lifetime state of a started local server. */
    public enum State {

        /** The server ends with the worker it serves. */
        PER_WORKER("per_worker"),

        /** The server ends when the worktree it serves is removed or after its idle timeout. */
        SHARED("shared");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the state in the specification and the record */
        public String wireName() {
            return wireName;
        }

        /**
         * @param wireName the name of a state in a record
         * @return the state, or empty for a name the schema does not declare
         */
        public static Optional<State> fromWireName(String wireName) {
            for (var value : values()) {
                if (value.wireName.equals(wireName)) {
                    return Optional.of(value);
                }
            }
            return Optional.empty();
        }
    }

    /**
     * @param record an effective server-template record
     * @return the typed server template
     * @throws IllegalArgumentException if the record is not a valid server-template record
     */
    public static ServerTemplate from(EffectiveRecord record) {
        Objects.requireNonNull(record, "record");
        var packageNode = record.members().get("package");
        if (packageNode == null || !packageNode.isObject()) {
            throw new IllegalArgumentException("the record carries no package object");
        }
        var kind = text(packageNode, "kind");
        var name = text(packageNode, "name");
        var packageVersion = packageNode.member("version").flatMap(JsonNode::text).orElse(null);
        if (packageNode.member("version").isPresent() && !packageNode.member("version").get().isNull()
                && packageVersion == null) {
            throw new IllegalArgumentException("the member version is not a string");
        }
        var sha256 = text(packageNode, "sha256");
        var state = State.fromWireName(text(record.members().get("state")))
                .orElseThrow(() -> new IllegalArgumentException("unknown server-template state"));
        var toolsNode = record.members().get("tools_by_role_class");
        if (toolsNode == null || !toolsNode.isObject()) {
            throw new IllegalArgumentException("the record carries no tools_by_role_class object");
        }
        var tools = new LinkedHashMap<RoleClass, List<String>>();
        for (var entry : toolsNode.members().entrySet()) {
            var roleClass = RoleClass.fromWireName(entry.getKey())
                    .orElseThrow(() -> new IllegalArgumentException("unknown role class: " + entry.getKey()));
            tools.put(roleClass, texts(entry.getValue()));
        }
        return new ServerTemplate(record.key(), text(record.members().get("version")),
                new PackagePin(kind, name, packageVersion, sha256), texts(record.members().get("argv")),
                texts(record.members().get("env")), envValues(record.members().get("env_values")),
                texts(record.members().get("egress_hosts")), state, Collections.unmodifiableMap(tools),
                licence(record.members().get("licence")).orElse(null), record.enabled());
    }

    private static List<EnvValue> envValues(@Nullable JsonNode array) {
        if (array == null || !array.isArray()) {
            throw new IllegalArgumentException("the record carries no env_values array");
        }
        return array.elements().stream().map(entry -> new EnvValue(text(entry, "name"), text(entry, "value"))).toList();
    }

    private static Optional<TemplateLicence> licence(@Nullable JsonNode node) {
        if (node == null) {
            throw new IllegalArgumentException("the record carries no licence member");
        }
        if (node.isNull()) {
            return Optional.empty();
        }
        var readFrom = LicenceReadFrom.of(text(node, "read_from"))
                .orElseThrow(() -> new IllegalArgumentException("unknown read_from of the licence"));
        return Optional.of(new TemplateLicence(text(node, "name"),
                node.member("notice").flatMap(JsonNode::text).orElse(null),
                node.member("reserved_name").flatMap(JsonNode::text).orElse(null), readFrom));
    }

    // javabugs:S6416 does not apply: the typed projection refuses a malformed effective record with
    // IllegalArgumentException by contract, and the test covers the missing-member path.
    @SuppressWarnings("javabugs:S6416")
    private static String text(@Nullable JsonNode node) {
        if (node == null) {
            throw new IllegalArgumentException("the record carries no string value");
        }
        return node.text().orElseThrow(() -> new IllegalArgumentException("the value is not a string"));
    }

    private static String text(@Nullable JsonNode object, String member) {
        if (object == null) {
            throw new IllegalArgumentException("the record carries no " + member);
        }
        return text(object.member(member).orElse(null));
    }

    private static List<String> texts(@Nullable JsonNode array) {
        if (array == null || !array.isArray()) {
            throw new IllegalArgumentException("the record carries no array");
        }
        return array.elements().stream().map(element -> element.text()
                .orElseThrow(() -> new IllegalArgumentException("an array entry is not a string"))).toList();
    }
}
