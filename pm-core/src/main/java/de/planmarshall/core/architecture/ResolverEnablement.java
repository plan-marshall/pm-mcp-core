/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonBoolean;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;

/**
 * The machine-local resolver enablement of the {@code derivation_resolvers} member of a project's
 * {@code local-config.json} (Domain Extensions § Axis-C resolver enablement).
 * <p>
 * An absent section or an absent entry means <em>enabled</em>; only an explicit {@code false} disables a resolver, and a
 * disabled resolver is still discovered and reported (status {@code NOT_DISPATCHED}, reason {@code DISABLED}) rather than
 * pruned. The resolver {@code project-script} carries no entry at all: the operator's enrolment of an {@code
 * edge_resolver} script is its enablement, so this binding never disables it.
 * <p>
 * {@link #read(JsonValue)} takes the member's JSON, never the whole {@code local-config.json} document: reading and
 * writing that document belongs to the project setup, while the enablement is one closed member of it. A section or
 * entry that breaks the closed schema of the member is refused with a diagnostic and never read as a setting, so a
 * malformed entry can neither enable nor disable a resolver by accident.
 *
 * @param entries the explicit entries of the member, resolver id to its {@code enabled} value; unmodifiable
 * @since 0.1
 */
public record ResolverEnablement(Map<String, Boolean> entries) {

    /** The resolver whose enrolment is its enablement, so that the binding carries no entry for it. */
    public static final String PROJECT_SCRIPT = "project-script";

    /** The member of {@code local-config.json} this value reads, as a diagnostic names it. */
    private static final String MEMBER = "derivation_resolvers";

    /** The one member an entry carries. */
    private static final String ENABLED = "enabled";

    /** The closed property-name pattern of the member's schema. */
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9-]{0,31}");

    /**
     * @throws NullPointerException     if the map, a name or a value is {@code null}
     * @throws IllegalArgumentException if a name breaks the closed pattern or names {@code project-script}
     */
    public ResolverEnablement {
        var confirmed = new LinkedHashMap<String, Boolean>();
        Objects.requireNonNull(entries, "entries").forEach((name, enabled) -> {
            requireAdmissibleName(name);
            confirmed.put(name, Objects.requireNonNull(enabled, "enabled of " + name));
        });
        entries = Collections.unmodifiableMap(confirmed);
    }

    /**
     * The outcome of reading the member: the enablement of a well-formed member, or the diagnostic of one that breaks
     * the closed schema.
     *
     * @since 0.1
     */
    public sealed interface Reading permits Reading.Enabled, Reading.Refused {

        /**
         * The enablement a well-formed member states.
         *
         * @param enablement the enablement
         * @since 0.1
         */
        record Enabled(ResolverEnablement enablement) implements Reading {

            /**
             * @throws NullPointerException if the enablement is {@code null}
             */
            public Enabled {
                Objects.requireNonNull(enablement, "enablement");
            }
        }

        /**
         * The refusal of a member that breaks the closed schema.
         *
         * @param diagnostic the statement why the member is no setting, naming the member or entry at fault
         * @since 0.1
         */
        record Refused(String diagnostic) implements Reading {

            /**
             * @throws NullPointerException if the diagnostic is {@code null}
             */
            public Refused {
                Objects.requireNonNull(diagnostic, "diagnostic");
            }
        }
    }

    /**
     * Reads the {@code derivation_resolvers} member of a project's {@code local-config.json}.
     *
     * @param member the member's JSON; {@code null} when the document carries no such member
     * @return the enablement, or the refusal of a member that breaks the closed schema
     */
    public static Reading read(@Nullable JsonValue member) {
        if (member == null) {
            return new Reading.Enabled(new ResolverEnablement(Map.of()));
        }
        if (!(member instanceof JsonObject(var members))) {
            return refuse("'" + MEMBER + "' carries an object of resolver entries");
        }
        var entries = new LinkedHashMap<String, Boolean>();
        for (var entry : members.entrySet()) {
            var refusal = readEntry(entry.getKey(), entry.getValue(), entries);
            if (refusal.isPresent()) {
                return new Reading.Refused(refusal.get());
            }
        }
        return new Reading.Enabled(new ResolverEnablement(entries));
    }

    /**
     * @param name    the property name of one entry
     * @param value   the entry's JSON
     * @param entries the entries read so far, completed with this one when it is well-formed
     * @return the diagnostic of a malformed entry; empty when the entry is read
     */
    private static Optional<String> readEntry(String name, JsonValue value, Map<String, Boolean> entries) {
        if (PROJECT_SCRIPT.equals(name)) {
            return Optional.of("'" + MEMBER + "' carries no entry for '" + PROJECT_SCRIPT
                    + "': its enrolment is its enablement");
        }
        if (!NAME.matcher(name).matches()) {
            return Optional.of("'" + MEMBER + "' names an inadmissible resolver id '" + name + "'");
        }
        if (!(value instanceof JsonObject(var members))) {
            return Optional.of("'" + MEMBER + "." + name + "' carries an object with the member '" + ENABLED + "'");
        }
        for (var member : members.keySet()) {
            if (!ENABLED.equals(member)) {
                return Optional.of("'" + MEMBER + "." + name + "' carries no member '" + member + "'");
            }
        }
        if (!(members.get(ENABLED) instanceof JsonBoolean(var enabled))) {
            return Optional.of("'" + MEMBER + "." + name + "' carries the member '" + ENABLED
                    + "' as a boolean");
        }
        entries.put(name, enabled);
        return Optional.empty();
    }

    private static Reading refuse(String diagnostic) {
        return new Reading.Refused(diagnostic);
    }

    /**
     * @param resolverId the stable resolver id, for example {@code lsp} or {@code maven}
     * @return whether the binding lets the resolver run: {@code false} only for an explicit entry that disables it;
     *         {@code project-script}, which carries no entry, is always enabled by this binding
     */
    public boolean isEnabled(String resolverId) {
        Objects.requireNonNull(resolverId, "resolverId");
        if (PROJECT_SCRIPT.equals(resolverId)) {
            return true;
        }
        var enabled = entries.get(resolverId);
        return enabled == null || enabled;
    }

    /**
     * @param resolverId the stable resolver id
     * @return the explicit entry of the resolver; empty when the member carries none, which means enabled
     */
    public Optional<Boolean> entry(String resolverId) {
        return Optional.ofNullable(entries.get(Objects.requireNonNull(resolverId, "resolverId")));
    }

    /**
     * @return the resolver ids the member explicitly disables, in id order
     */
    public Set<String> disabled() {
        var disabled = new TreeSet<String>();
        entries.forEach((name, enabled) -> {
            if (Boolean.FALSE.equals(enabled)) {
                disabled.add(name);
            }
        });
        return Collections.unmodifiableSet(disabled);
    }

    private static void requireAdmissibleName(String name) {
        Objects.requireNonNull(name, "name");
        if (PROJECT_SCRIPT.equals(name) || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Not an admissible resolver id of " + MEMBER + ": " + name);
        }
    }
}
