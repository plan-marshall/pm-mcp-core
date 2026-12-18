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
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.config.ConfigUnit;
import de.planmarshall.workflow.ast.UnitOrigin;
import de.planmarshall.workflow.ast.WorkflowDefinition;
import de.planmarshall.workflow.dsl.WorkflowPrinter;
import de.planmarshall.workflow.plan.UnitReference;
import lombok.Builder;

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
     * @param digest the SHA-256 of the unit's text
     * @since 0.1
     */
    @Builder
    public record Resolved(WorkflowDefinition unit, Level level, String file, String digest) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Resolved {
            Objects.requireNonNull(unit, "unit");
            Objects.requireNonNull(level, "level");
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

    private final Map<String, Resolved> resolved;

    /**
     * Builds the resolver from verified machine and project loads, refusing a refused load before any fallback
     * replaces its unit.
     *
     * @param compiled the verified compiled default units by identifier
     * @param machine  the result of the machine load
     * @param project  the result of the project load
     * @return the resolver over the verified units
     * @throws NullPointerException     if an argument is {@code null}
     * @throws IllegalArgumentException if either load carries a finding, naming the first refusal's file and line
     */
    public static UnitResolver of(Map<String, WorkflowDefinition> compiled, UnitLoadResult machine,
            UnitLoadResult project) {
        Objects.requireNonNull(compiled, "compiled");
        Objects.requireNonNull(machine, MACHINE_LEVEL);
        Objects.requireNonNull(project, PROJECT_LEVEL);
        if (!machine.isVerified()) {
            throw refusal(MACHINE_LEVEL, machine);
        }
        if (!project.isVerified()) {
            throw refusal(PROJECT_LEVEL, project);
        }
        return new UnitResolver(compiled, machine.units(), project.units());
    }

    private static IllegalArgumentException refusal(String level, UnitLoadResult result) {
        var refusal = result.refusal().orElseThrow();
        return new IllegalArgumentException("the %s unit load is refused: %s at %s:%d: %s"
                .formatted(level, refusal.code(), refusal.file(), refusal.line(), refusal.message()));
    }

    /**
     * @param compiled the verified compiled default units by identifier
     * @param machine  the verified machine units by identifier
     * @param project  the verified project units by identifier
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public UnitResolver(Map<String, WorkflowDefinition> compiled, Map<String, WorkflowDefinition> machine,
            Map<String, WorkflowDefinition> project) {
        Objects.requireNonNull(compiled, "compiled");
        Objects.requireNonNull(machine, MACHINE_LEVEL);
        Objects.requireNonNull(project, PROJECT_LEVEL);
        var byId = new LinkedHashMap<String, Resolved>();
        addLevel(byId, compiled, Level.COMPILED);
        addLevel(byId, machine, Level.MACHINE);
        addLevel(byId, project, Level.PROJECT);
        this.resolved = Collections.unmodifiableMap(byId);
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
     * @return the resolved units as the configuration view publishes them: one row per unit with the level in force
     */
    public List<ConfigUnit> configUnits() {
        return resolved.values().stream().map(unit -> ConfigUnit.builder().unit(unit.unit().id())
                .file(unit.file()).digest(unit.digest()).origin(unit.level().wireName())
                .verification("verified").findings(List.of()).build()).toList();
    }

    private static String digest(WorkflowDefinition unit) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(WorkflowPrinter.print(unit).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
