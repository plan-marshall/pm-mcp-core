/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.config.EffortSetting;
import de.planmarshall.core.config.RoleAssignmentValue;
import de.planmarshall.core.store.PlanOverrides;
import de.planmarshall.core.store.PlanOverridesStore;

/**
 * A plan's settings read with the origin of each value (PM-WF-25; Workflow DSL § Plan Overrides; Store Schemas § Project
 * Configuration): the plan's own values from {@code overrides.json}, the project's and the machine's values below them,
 * and the shipped {@code plan_defaults} where no level sets a value. The source names are the specification's —
 * {@code plan}, {@code project}, {@code machine} and {@code default} — and the read carries the revision of the
 * document the operator would write against.
 * <p>
 * The behaviour axes and the posture resolve through {@link PlanAxisLevels}, which owns the three levels' shape; the
 * per-role values resolve over the plan's own {@link PlanOverrides.Role} and the project's and the machine's
 * {@link RoleAssignmentValue}, field by field, so a role that sets only its model takes its harness from the next level.
 * A plan override of a role configuration whose qualification record is missing is reported as unqualified, and its
 * tasks take the qualification fallback (PM-WORK-6).
 * <p>
 * The reader reads no other store: the plan's document comes from its {@link PlanOverridesStore}, the project's and the
 * machine's level values are handed in by the caller that owns those stores, so this class holds no runtime seam.
 *
 * @since 0.1
 */
@UtilityClass
public class PlanSettings {

    /** The plan's own values, the nearest level, in the order the binding reads them. */
    private static final List<PlanFacts.Level> LEVELS = Arrays.stream(PlanFacts.Level.values())
            .filter(level -> level != PlanFacts.Level.SHIPPED).toList();

    /**
     * Reads a plan's settings with the origin of each value.
     *
     * @param store        the plan's overrides
     * @param axes         the three levels of the behaviour axes and the posture
     * @param projectRoles the project's role assignments, by role
     * @param machineRoles the machine's role assignments, by role
     * @param qualified    the roles that hold a current qualification record
     * @return the values with their origins and the document's revision
     * @throws NullPointerException if an argument is {@code null}
     */
    public static Read read(PlanOverridesStore store, PlanAxisLevels axes,
            Map<String, RoleAssignmentValue> projectRoles, Map<String, RoleAssignmentValue> machineRoles,
            Set<String> qualified) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(axes, "axes");
        Objects.requireNonNull(projectRoles, "projectRoles");
        Objects.requireNonNull(machineRoles, "machineRoles");
        Objects.requireNonNull(qualified, "qualified");
        var overrides = store.read();
        var values = new ArrayList<Value>();
        axes(axes, values);
        var postureLevel = axes.postureLevel();
        if (postureLevel.isPresent()) {
            values.add(new Value(PlanAxisLevels.POSTURE_KEY, axes.posture().orElseThrow().wireName(),
                    source(postureLevel.get())));
        }
        ownValues(overrides, values);
        var unqualified = roles(overrides, projectRoles, machineRoles, qualified, values);
        return new Read(overrides.revision(), List.copyOf(values), Set.copyOf(unqualified));
    }

    /** The plan's own scalar values and provider lists, which only its {@code overrides.json} sets. */
    private static void ownValues(PlanOverrides overrides, List<Value> values) {
        if (overrides.baseBranch() != null) {
            values.add(new Value("base_branch", overrides.baseBranch(), Source.PLAN));
        }
        overrides.integrations().forEach((name, variant) ->
                values.add(new Value("integration." + name, variant.wireName(), Source.PLAN)));
        if (!overrides.providers().codeAnalysis().isEmpty()) {
            values.add(new Value("providers.code_analysis", String.join(",", overrides.providers().codeAnalysis()),
                    Source.PLAN));
        }
        if (!overrides.providers().reviewBots().isEmpty()) {
            values.add(new Value("providers.review_bots", String.join(",", overrides.providers().reviewBots()),
                    Source.PLAN));
        }
    }

    private static void axes(PlanAxisLevels axes, List<Value> values) {
        var recorded = axes.axes();
        for (var axis : PlanFacts.Axis.values()) {
            var byLevel = recorded.getOrDefault(axis, Map.of());
            var origin = firstLevel(byLevel);
            if (origin.isPresent()) {
                values.add(new Value(axis.wireName(), byLevel.get(origin.get()), source(origin.get())));
            } else {
                values.add(new Value(axis.wireName(), axis.shipped(), Source.DEFAULT));
            }
        }
    }

    private static Optional<PlanFacts.Level> firstLevel(Map<PlanFacts.Level, String> byLevel) {
        return LEVELS.stream().filter(byLevel::containsKey).findFirst();
    }

    private static Set<String> roles(PlanOverrides overrides, Map<String, RoleAssignmentValue> projectRoles,
            Map<String, RoleAssignmentValue> machineRoles, Set<String> qualified, List<Value> values) {
        var names = new LinkedHashSet<String>(overrides.roles().keySet());
        names.addAll(projectRoles.keySet());
        names.addAll(machineRoles.keySet());
        var unqualified = new LinkedHashSet<String>();
        var sorted = new ArrayList<>(names);
        sorted.sort(String::compareTo);
        for (var role : sorted) {
            var own = overrides.roles().get(role);
            var project = projectRoles.get(role);
            var machine = machineRoles.get(role);
            roleValues(values, role, own, project, machine);
            if (isUnqualified(own, role, qualified)) {
                unqualified.add(role);
            }
        }
        return unqualified;
    }

    private static void roleValues(List<Value> values, String role, PlanOverrides.@Nullable Role own,
            @Nullable RoleAssignmentValue project, @Nullable RoleAssignmentValue machine) {
        roleValue(values, role, HARNESS_FIELD, own(own, HARNESS_FIELD).orElse(null), harness(project).orElse(null),
                harness(machine).orElse(null));
        roleValue(values, role, MODEL_FIELD, own(own, MODEL_FIELD).orElse(null), model(project).orElse(null),
                model(machine).orElse(null));
        roleValue(values, role, EFFORT_FIELD, own(own, EFFORT_FIELD).orElse(null), effort(project).orElse(null),
                effort(machine).orElse(null));
    }

    /** A plan role configuration without a current qualification record is unqualified, an effort-only one included. */
    private static boolean isUnqualified(PlanOverrides.@Nullable Role own, String role, Set<String> qualified) {
        return own != null && !qualified.contains(role);
    }

    /** The three fields of a role configuration, shared by the read and its field selection. */
    private static final String HARNESS_FIELD = "harness";
    private static final String MODEL_FIELD = "model";
    private static final String EFFORT_FIELD = "effort";

    private static Optional<String> own(PlanOverrides.@Nullable Role own, String field) {
        if (own == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(switch (field) {
            case HARNESS_FIELD -> own.harness();
            case MODEL_FIELD -> own.model();
            default -> own.effort();
        });
    }

    private static Optional<String> harness(@Nullable RoleAssignmentValue value) {
        return value == null ? Optional.empty() : Optional.ofNullable(value.harness());
    }

    private static Optional<String> model(@Nullable RoleAssignmentValue value) {
        return value == null ? Optional.empty() : Optional.ofNullable(value.model());
    }

    private static void roleValue(List<Value> values, String role, String field, @Nullable String own,
            @Nullable String project, @Nullable String machine) {
        var key = "role." + role + "." + field;
        if (own != null) {
            values.add(new Value(key, own, Source.PLAN));
        } else if (project != null) {
            values.add(new Value(key, project, Source.PROJECT));
        } else if (machine != null) {
            values.add(new Value(key, machine, Source.MACHINE));
        }
    }

    /**
     * The effort of a role assignment: an inherited effort defers to the next level, an explicit default clears it, and
     * a named value is the value. Empty only where no level holds an assignment.
     */
    private static Optional<String> effort(@Nullable RoleAssignmentValue value) {
        if (value == null || value.effort() == EffortSetting.INHERIT) {
            return Optional.empty();
        }
        if (value.effort() == EffortSetting.DEFAULT) {
            return Optional.of("default");
        }
        return value.effortValue() == null ? Optional.empty() : Optional.ofNullable(value.effortValue().value());
    }

    private static Source source(PlanFacts.Level level) {
        for (var source : Source.values()) {
            if (source.wireName.equals(level.wireName())) {
                return source;
            }
        }
        throw new IllegalArgumentException("not a plan settings source: " + level.wireName());
    }

    /**
     * The origin of a value by the specification's source names (Store Schemas § Project Configuration).
     *
     * @since 0.1
     */
    public enum Source {

        /** The plan's own value in {@code overrides.json}. */
        PLAN("plan"),

        /** The project's value in its local configuration. */
        PROJECT("project"),

        /** The machine's value in its configuration. */
        MACHINE("machine"),

        /** The shipped {@code plan_defaults} of the compiled default. */
        DEFAULT("default");

        private final String wireName;

        Source(String wireName) {
            this.wireName = wireName;
        }

        /** @return the source name of the specification */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One setting with the origin of the value that took effect.
     *
     * @param key    the key of the value: an axis's name, {@code posture}, {@code base_branch}, or
     *               {@code role.<role>.<harness|model|effort>}
     * @param value  the value in force
     * @param source the level that set it
     * @since 0.1
     */
    public record Value(String key, String value, Source source) {

        /** @throws NullPointerException if a component is {@code null} */
        public Value {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(value, "value");
            Objects.requireNonNull(source, "source");
        }
    }

    /**
     * A plan's settings as read.
     *
     * @param revision   the {@code revision} of {@code overrides.json} the operator writes against
     * @param values     the values in force, each with its origin
     * @param unqualified the roles whose plan-level configuration has no current qualification record
     * @since 0.1
     */
    public record Read(long revision, List<Value> values, Set<String> unqualified) {

        /** Keeps the collections unmodifiable. */
        public Read {
            values = List.copyOf(values);
            unqualified = Set.copyOf(unqualified);
        }

        /**
         * @param key a value's key
         * @return the value in force under that key; empty where no level sets it
         */
        public Optional<Value> value(String key) {
            Objects.requireNonNull(key, "key");
            return values.stream().filter(value -> value.key().equals(key)).findFirst();
        }

        /** @return the values by key, in the order they were read */
        public Map<String, Value> byKey() {
            var map = new LinkedHashMap<String, Value>();
            values.forEach(value -> map.put(value.key(), value));
            return Collections.unmodifiableMap(map);
        }
    }
}
