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

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.TransactionId;

/**
 * The comparison of a registered server's tools with the tools it offers now (Kits § The Machine Registry; MCP Tools
 * Specification, Only the Checked Tools): each recorded tool is compared by its name; a missing tool, or another
 * description, input schema, output schema or annotation, is a change. A tool the server adds is none, and the order of
 * a schema's members is none either, so the values are compared and not their text. A change refuses the server with
 * {@code tools_changed} through {@link KitRegistryStore#refuse} and writes one audit record naming the changed tools.
 *
 * @since 0.1
 */
public final class KitToolComparison {

    /** Why a registered server whose recorded tools changed is refused. */
    public static final String TOOLS_CHANGED = "tools_changed";

    /**
     * What the comparison found and did.
     *
     * @param changedTools the changed tool names, in the recorded order
     * @param refused      whether the refusal was written now
     * @since 0.1
     */
    public record Result(List<String> changedTools, boolean refused) {

        /** @throws NullPointerException if the changed tools are {@code null} */
        public Result {
            changedTools = List.copyOf(Objects.requireNonNull(changedTools, "changedTools"));
        }

        /** @return whether a recorded tool changed */
        public boolean changed() {
            return !changedTools.isEmpty();
        }
    }

    private final KitRegistryStore registry;
    private final AuditSink audit;
    private final Clock clock;

    /**
     * @param registry the machine's kit registry
     * @param audit    the audit sink of the refusal record
     * @param clock    the clock of the record's transaction id
     */
    public KitToolComparison(KitRegistryStore registry, AuditSink audit, Clock clock) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Compares a registered server's recorded tools with those it offers now and refuses the server on a change.
     *
     * @param server  the registered server
     * @param offered the tools the server offers now
     * @return the changed tools and whether the refusal was written
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if the item is no server
     */
    public Result compare(KitItemRecord server, List<KitTool> offered) {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(offered, "offered");
        if (server.kind() != KitItemKind.SERVER || server.server() == null) {
            throw new IllegalArgumentException("only a registered server's tools are compared");
        }
        var byName = new LinkedHashMap<String, KitTool>();
        var duplicates = new HashSet<String>();
        offered.forEach(tool -> {
            if (byName.put(tool.name(), tool) != null) {
                duplicates.add(tool.name());
            }
        });
        var changed = new ArrayList<String>();
        for (var recorded : server.server().tools()) {
            var now = byName.get(recorded.name());
            if (duplicates.contains(recorded.name()) || now == null || !same(recorded, now)) {
                changed.add(recorded.name());
            }
        }
        registry.deliverOwedAudit(audit);
        if (changed.isEmpty()) {
            return new Result(List.of(), false);
        }
        Predicate<KitItemRecord> checked = entry -> entry.kind() == KitItemKind.SERVER
                && entry.digests().equals(server.digests()) && Objects.equals(entry.server(), server.server())
                && entry.source().equals(server.source());
        var event = AuditEvent.kitToolsChanged(server.id(), changed, TransactionId.generate(clock).value());
        var written = registry.refuse(server.id(), TOOLS_CHANGED, checked, event);
        registry.deliverOwedAudit(audit);
        return new Result(changed, written);
    }

    private static boolean same(KitTool recorded, KitTool now) {
        return Objects.equals(recorded.description(), now.description())
                && jsonEquals(recorded.inputSchema(), now.inputSchema())
                && jsonEquals(recorded.outputSchema(), now.outputSchema())
                && jsonEquals(recorded.annotations(), now.annotations());
    }

    private static boolean jsonEquals(@Nullable JsonValue left,
            @Nullable JsonValue right) {
        if (left == null || right == null) {
            return left == right;
        }
        if (left instanceof JsonValue.JsonObject(var leftMembers)
                && right instanceof JsonValue.JsonObject(var rightMembers)) {
            return membersEqual(leftMembers, rightMembers);
        }
        if (left instanceof JsonValue.JsonList(var leftElements)
                && right instanceof JsonValue.JsonList(var rightElements)) {
            return elementsEqual(leftElements, rightElements);
        }
        if (left instanceof JsonValue.JsonNumber(var leftNumber, _)
                && right instanceof JsonValue.JsonNumber(var rightNumber, _)) {
            return leftNumber.compareTo(rightNumber) == 0;
        }
        return left.equals(right);
    }

    private static boolean membersEqual(Map<String, JsonValue> left, Map<String, JsonValue> right) {
        return left.keySet().equals(right.keySet()) && left.entrySet().stream()
                .allMatch(entry -> jsonEquals(entry.getValue(), right.get(entry.getKey())));
    }

    private static boolean elementsEqual(List<JsonValue> left, List<JsonValue> right) {
        if (left.size() != right.size()) {
            return false;
        }
        for (var index = 0; index < left.size(); index++) {
            if (!jsonEquals(left.get(index), right.get(index))) {
                return false;
            }
        }
        return true;
    }
}
