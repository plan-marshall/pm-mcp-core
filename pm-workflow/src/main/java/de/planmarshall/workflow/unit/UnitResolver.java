/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.unit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;

import de.planmarshall.core.config.ConfigUnit;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.plan.UnitReference;

/**
 * Resolves every workflow unit by level: the project's copy (or the in-force composition copy) first, then the machine's
 * copy, then the compiled default (Workflow DSL § Designable Workflow Units, levels). Only an absent unit defers to the
 * next level: a copy that is present but refused is refused by its loader before it reaches this resolver, so no
 * fallback replaces it, whether the unit is the project's or the machine's.
 * <p>
 * The resolver is the one precedence rule for the loader and for the composition: a caller resolves the unit it needs
 * and passes the resolved unit, with the origin of its level, into the loader result or the composition request. It
 * also publishes the resolved units with the level in force as the {@link ConfigUnit} rows of the project's effective
 * configuration.
 *
 * @since 0.1
 */
public final class UnitResolver {

    private static final String PROJECT_LEVEL = "project";

    private static final String MACHINE_LEVEL = "machine";

    private static final String LEVEL = "level";

    /** The three levels, nearest first. */
    public enum Level {
        /** The project's copy, in {@code .marshall/config/}. */
        PROJECT(PROJECT_LEVEL, UnitOrigin.PROJECT),
        /** The machine's copy, in {@code <PM_MCP_BASE>/workflows/}. */
        MACHINE(MACHINE_LEVEL, UnitOrigin.MACHINE),
        /** The compiled default. */
        COMPILED("default", UnitOrigin.DEFAULT);

        private final String wireName;
        private final UnitOrigin origin;

        Level(String wireName, UnitOrigin origin) {
            this.wireName = wireName;
            this.origin = origin;
        }

        /** @return the level name the configuration view uses for this level */
        public String wireName() {
            return wireName;
        }

        /** @return the origin an instance header records for a unit of this level */
        public UnitOrigin origin() {
            return origin;
        }
    }

    /**
     * One unit and the level in force.
     *
     * @param unit   the verified unit
     * @param level  the level that supplies it
     * @param file   the file the unit was read from
     * @param digest the SHA-256 of the unit's printed text, the same UTF-8 SHA-256 `PlanFacts.sha256` applies to a
     *               composed file's text; a file edit that leaves the printed tree unchanged (comments, whitespace)
     *               keeps the digest, so it raises no drift, while a semantic change changes it
     * @since 0.1
     */
    @Builder
    public record Resolved(WorkflowDefinition unit, Level level, String file, String digest) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Resolved {
            Objects.requireNonNull(unit, "unit");
            Objects.requireNonNull(level, LEVEL);
            Objects.requireNonNull(file, "file");
            Objects.requireNonNull(digest, "digest");
        }

        /**
         * @return the reference a composition request names the unit by, with the level's origin
         */
        public UnitReference reference() {
            return UnitReference.builder().unit(unit.id()).file(file).digest(digest)
                    .origin(level.origin()).build();
        }
    }

    /**
     * The outcome of building the resolver from the loaded levels: the resolver when every load verified, otherwise
     * the refused level with the typed refusal of that load. A refused load's empty unit map never reaches the
     * resolver, so a caller cannot fall back to the compiled level by accident.
     *
     * @since 0.1
     */
    public sealed interface Resolution permits Accepted, Refused {
    }

    /**
     * Both loads verified.
     *
     * @param resolver the resolver over the loaded levels
     * @since 0.1
     */
    public record Accepted(UnitResolver resolver) implements Resolution {

        /** @throws NullPointerException if the resolver is {@code null} */
        public Accepted {
            Objects.requireNonNull(resolver, "resolver");
        }
    }

    /**
     * One loaded level was refused.
     *
     * @param level   the level that was refused
     * @param refusal the typed refusal of that load
     * @since 0.1
     */
    public record Refused(Level level, UnitLoadResult.Refusal refusal) implements Resolution {

        /** @throws NullPointerException if a component is {@code null} */
        public Refused {
            Objects.requireNonNull(level, LEVEL);
            Objects.requireNonNull(refusal, "refusal");
        }
    }

    private final Map<String, Resolved> resolved;

    private final Map<Level, Map<String, Resolved>> byLevel;

    /**
     * Builds the resolver from the verified units of the three levels; a caller builds it through
     * {@link #of(Map, UnitLoadResult, UnitLoadResult)} so a refused load is a typed value before the resolver exists.
     *
     * @param compiled the verified compiled default units by identifier
     * @param machine  the verified machine units by identifier
     * @param project  the verified project units by identifier
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    private UnitResolver(Map<String, WorkflowDefinition> compiled, Map<String, WorkflowDefinition> machine,
            Map<String, WorkflowDefinition> project) {
        Objects.requireNonNull(compiled, "compiled");
        Objects.requireNonNull(machine, MACHINE_LEVEL);
        Objects.requireNonNull(project, PROJECT_LEVEL);
        var winners = new LinkedHashMap<String, Resolved>();
        var levels = new EnumMap<Level, Map<String, Resolved>>(Level.class);
        var levelValues = Level.values();
        for (var index = levelValues.length - 1; index >= 0; index--) {
            var level = levelValues[index];
            var units = switch (level) {
                case COMPILED -> compiled;
                case MACHINE -> machine;
                case PROJECT -> project;
            };
            var atLevel = new LinkedHashMap<String, Resolved>();
            addLevel(atLevel, units, level);
            levels.put(level, Collections.unmodifiableMap(atLevel));
            winners.putAll(atLevel);
        }
        this.resolved = Collections.unmodifiableMap(winners);
        this.byLevel = Collections.unmodifiableMap(levels);
    }

    /**
     * Builds the resolver from the loaded levels; a refused machine or project load is returned as a typed
     * {@link Refused} value carrying the refused level and its refusal, never as an exception and never with its empty
     * unit map standing in for the level.
     *
     * @param compiled the verified compiled default units by identifier
     * @param machine  the result of the machine load
     * @param project  the result of the project load
     * @return the resolver when both loads verified, otherwise the typed refusal of the refused level
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Resolution of(Map<String, WorkflowDefinition> compiled, UnitLoadResult machine,
            UnitLoadResult project) {
        Objects.requireNonNull(compiled, "compiled");
        Objects.requireNonNull(machine, MACHINE_LEVEL);
        Objects.requireNonNull(project, PROJECT_LEVEL);
        if (!machine.isVerified()) {
            return new Refused(Level.MACHINE, machine.refusal().orElseThrow());
        }
        if (!project.isVerified()) {
            return new Refused(Level.PROJECT, project.refusal().orElseThrow());
        }
        return new Accepted(new UnitResolver(compiled, machine.units(), project.units()));
    }

    private static void addLevel(Map<String, Resolved> byId, Map<String, WorkflowDefinition> units, Level level) {
        for (var entry : units.entrySet()) {
            var unit = Objects.requireNonNull(entry.getValue(), "unit");
            if (entry.getKey() == null) {
                throw new NullPointerException("unit id");
            }
            byId.put(entry.getKey(), new Resolved(unit, level, unit.location().resourceName(), digest(unit)));
        }
    }

    /**
     * @param unitId the unit identifier
     * @param scope  the levels the scope resolves over, for example project, machine and compiled, or machine and
     *               compiled for the machine scope
     * @return the unit and the highest level of the scope that supplies it; empty when no level of the scope holds it
     * @throws NullPointerException if an argument is {@code null}
     */
    public Optional<Resolved> resolve(String unitId, Collection<Level> scope) {
        Objects.requireNonNull(unitId, "unitId");
        Objects.requireNonNull(scope, "scope");
        for (var level : Level.values()) {
            if (!scope.contains(level)) {
                continue;
            }
            var found = byLevel.get(level).get(unitId);
            if (found != null) {
                return Optional.of(found);
            }
        }
        return Optional.empty();
    }

    /**
     * @param unitId the unit identifier
     * @return the unit and its level in force; empty when no level holds the unit
     */
    public Optional<Resolved> resolve(String unitId) {
        return Optional.ofNullable(resolved.get(Objects.requireNonNull(unitId, "unitId")));
    }

    /** @return every resolved unit by identifier, the compiled units first */
    public Map<String, Resolved> resolved() {
        return resolved;
    }

    /**
     * The units a level supplies, before the resolution takes the nearer level's unit over it: used by the installed
     * units read model to show the copy of every level, never for the precedence itself.
     *
     * @param level the level
     * @return every unit the level supplies by identifier
     */
    public Map<String, Resolved> resolvedAt(Level level) {
        return byLevel.get(Objects.requireNonNull(level, LEVEL));
    }

    /**
     * @return the resolved units as the configuration view publishes them: one row per unit with the level in force
     */
    public List<ConfigUnit> configUnits() {
        return resolved.values().stream().map(unit -> ConfigUnit.builder().unit(unit.unit().id())
                .file(unit.file()).digest(unit.digest()).origin(unit.level().wireName())
                .verification("verified").findings(List.of()).build()).toList();
    }

    /**
     * The SHA-256 of the unit's printed text, the value the instance header records for the unit. It is the same
     * UTF-8 SHA-256 as {@code PlanFacts.sha256} applies to a composed file's text, and it covers the printed tree
     * rather than the raw file bytes: a file edit that leaves the printed form unchanged (comments, whitespace)
     * keeps the digest and raises no config drift, while a semantic change changes it.
     *
     * @param unit the unit
     * @return the SHA-256 of its printed text, 64 lowercase hexadecimal characters
     */
    private static String digest(WorkflowDefinition unit) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(WorkflowPrinter.print(unit).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
