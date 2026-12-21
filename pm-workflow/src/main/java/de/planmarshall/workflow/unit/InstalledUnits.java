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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;

import de.planmarshall.workflow.dsl.WorkflowPrinter;

/**
 * The installed units as a read model (Workflow DSL § Designing a Process): the designable units of a scope with the
 * copy each level holds and the level in force. The project view covers the project, machine and compiled levels; the
 * machine view covers the machine and compiled levels only, so a machine-level unit is designed with no project chosen.
 * <p>
 * The level in force and the per-level copies are read from the {@link UnitResolver} of the machine's unit store and
 * the project's load; this class holds no precedence rule of its own. A compiled-only unit is no designable unit and is
 * never listed; the workflow units of machine and project recipes have no compiled default and are included when the
 * caller supplies their designable recipe keys (from {@code RecipeRegistry}). The text and digest of a copy are its
 * printed text and the SHA-256 digest the instance header records for that unit.
 *
 * @since 0.1
 */
@UtilityClass
public class InstalledUnits {

    private static final String LEVEL = "level";

    /**
     * One copy of a unit at a level.
     *
     * @param text   the printed text of the copy
     * @param digest the SHA-256 digest of the printed text, the value the instance header records
     * @since 0.1
     */
    public record Copy(String text, String digest) {

        /** @throws NullPointerException if a component is {@code null} */
        public Copy {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(digest, "digest");
        }
    }

    /**
     * One designable unit with the copies of its scope and the level in force.
     *
     * @param unit    the unit identifier
     * @param copies  the levels of the scope that hold a copy, each with its text and digest
     * @param inForce the level in force for the unit
     * @since 0.1
     */
    public record InstalledUnit(String unit, Map<UnitResolver.Level, Copy> copies, UnitResolver.Level inForce) {

        /**
         * @throws NullPointerException if a component or a copy is {@code null}
         */
        public InstalledUnit {
            Objects.requireNonNull(unit, "unit");
            Objects.requireNonNull(copies, "copies");
            Objects.requireNonNull(inForce, "inForce");
            var snapshot = new LinkedHashMap<UnitResolver.Level, Copy>();
            for (var entry : copies.entrySet()) {
                snapshot.put(Objects.requireNonNull(entry.getKey(), LEVEL),
                        Objects.requireNonNull(entry.getValue(), "copy"));
            }
            copies = Collections.unmodifiableMap(snapshot);
        }

        /**
         * @param level a level of the scope
         * @return the copy at that level; empty when the level holds none
         */
        public Optional<Copy> copyAt(UnitResolver.Level level) {
            return Optional.ofNullable(copies.get(Objects.requireNonNull(level, LEVEL)));
        }

        /**
         * @param level a level of the scope
         * @return {@code true} when the level holds a copy of the unit
         */
        public boolean hasCopyAt(UnitResolver.Level level) {
            return copies.containsKey(Objects.requireNonNull(level, LEVEL));
        }
    }

    /**
     * The installed units of one scope.
     *
     * @param units the designable units with their copies and level in force, in resolution order
     * @since 0.1
     */
    public record View(List<InstalledUnit> units) {

        /** @throws NullPointerException if the list or an element is {@code null} */
        public View {
            Objects.requireNonNull(units, "units");
            units = List.copyOf(units);
        }

        /**
         * @param unitId a unit identifier
         * @return the row of the unit; empty when the scope does not hold it or it is compiled only
         */
        public Optional<InstalledUnit> find(String unitId) {
            Objects.requireNonNull(unitId, "unitId");
            return units.stream().filter(unit -> unitId.equals(unit.unit())).findFirst();
        }

        /**
         * @return the unit identifiers of the rows, in resolution order
         */
        public List<String> unitIds() {
            return units.stream().map(InstalledUnit::unit).toList();
        }
    }

    /**
     * The project scope: the designable units with their project, machine and compiled copies and the level in force.
     *
     * @param resolver the unit resolver
     * @return the project view of the installed units
     * @throws NullPointerException if the resolver is {@code null}
     */
    public static View project(UnitResolver resolver) {
        return project(resolver, Set.of());
    }

    /**
     * The project scope with the workflow units of designable recipes included: a recipe workflow has no compiled
     * default and is designable by its recipe key (the keys of the machine's and the project's recipes, never a
     * compiled key). The caller supplies those keys from the {@code RecipeRegistry}; the copies and the level in force
     * are read from the resolver like those of every other designable unit.
     *
     * @param resolver            the unit resolver
     * @param designableRecipeKeys the keys of the designable machine and project recipe workflows
     * @return the project view of the installed units
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static View project(UnitResolver resolver, Collection<String> designableRecipeKeys) {
        return view(resolver, List.of(UnitResolver.Level.values()), designableRecipeKeys);
    }

    /**
     * The machine scope: the designable units with their machine and compiled copies and the level in force, with no
     * project copy and no project level.
     *
     * @param resolver the unit resolver
     * @return the machine view of the installed units
     * @throws NullPointerException if the resolver is {@code null}
     */
    public static View machine(UnitResolver resolver) {
        return machine(resolver, Set.of());
    }

    /**
     * The machine scope with the workflow units of designable recipes included.
     *
     * @param resolver            the unit resolver
     * @param designableRecipeKeys the keys of the designable machine recipe workflows
     * @return the machine view of the installed units
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static View machine(UnitResolver resolver, Collection<String> designableRecipeKeys) {
        return view(resolver, Arrays.stream(UnitResolver.Level.values())
                .filter(level -> level != UnitResolver.Level.PROJECT).toList(), designableRecipeKeys);
    }

    private static View view(UnitResolver resolver, List<UnitResolver.Level> levels,
            Collection<String> designableRecipeKeys) {
        Objects.requireNonNull(resolver, "resolver");
        Objects.requireNonNull(designableRecipeKeys, "designableRecipeKeys");
        var recipeKeys = Set.copyOf(designableRecipeKeys);
        var rows = new ArrayList<InstalledUnit>();
        for (var unitId : resolver.resolved().keySet()) {
            if (!isInstalled(resolver, levels, recipeKeys, unitId)) {
                continue;
            }
            var copies = new LinkedHashMap<UnitResolver.Level, Copy>();
            for (var level : levels) {
                var resolved = resolver.resolvedAt(level).get(unitId);
                if (resolved != null) {
                    copies.put(level, new Copy(WorkflowPrinter.print(resolved.unit()), resolved.digest()));
                }
            }
            var inForce = resolver.resolve(unitId, levels).map(UnitResolver.Resolved::level).orElseThrow();
            rows.add(new InstalledUnit(unitId, copies, inForce));
        }
        return new View(rows);
    }

    private static boolean isInstalled(UnitResolver resolver, List<UnitResolver.Level> levels, Set<String> recipeKeys,
            String unitId) {
        return (DesignableUnits.isDesignable(unitId) || recipeKeys.contains(unitId))
                && levels.stream().anyMatch(level -> resolver.resolvedAt(level).containsKey(unitId));
    }
}
