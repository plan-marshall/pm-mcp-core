/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The resident surface of one harness profile (Harness Profiles § Harness-Resident Surface Inventory): the bytes the
 * harness injects into every turn of a worker, measured per component and in total, with the population the
 * calculation measured.
 * <p>
 * The calculator is a pure function of the validated profile and a measured component set. It never reads a file and
 * never renders a template: the served set is handed to it, so the population is the served set for the profile after
 * domain filtering, never the set of files in a binary. Residency follows the injection mechanism, not file existence:
 * the tool schemas and descriptions count where {@code skill_loading.schema_residency} is {@code resident} and not
 * where it is {@code on_demand}; the shim skill's description counts only where {@code skill_loading.skills_extension}
 * is {@code false}; and the launch prompt and the delivered skills are measured with the task, so they never count as
 * resident surface.
 * <p>
 * The calculator sits beside {@link HarnessProfileRenderer}: both are pure functions over a {@link LoadedProfile}, the
 * renderer translates one template into the profile's vocabulary and measures the rendered bytes, and the calculator
 * measures the always-injected bytes of a component set it does not render.
 *
 * @param components the resident components, with their own byte lengths
 * @param totalBytes the sum of the resident components' byte lengths, in UTF-8 bytes
 * @param population the population the calculation measured: its count and the criteria it was selected by
 * @since 0.1
 */
public record ResidentSurface(List<Component> components, int totalBytes, Population population) {

    private static final String SKILL_LOADING = "skill_loading";
    private static final String SCHEMA_RESIDENCY = "schema_residency";
    private static final String SKILLS_EXTENSION = "skills_extension";
    private static final String RESIDENT = "resident";

    /** Keeps the components immutable and refuses a state the calculation cannot produce. */
    public ResidentSurface {
        components = List.copyOf(components);
        Objects.requireNonNull(population, "population");
        if (totalBytes < 0) {
            throw new IllegalArgumentException("the total resident bytes are never negative");
        }
        if (components.stream().mapToInt(Component::utf8Bytes).sum() != totalBytes) {
            throw new IllegalArgumentException("the total is the sum of the resident components");
        }
    }

    /**
     * Measures the resident surface of a profile over a served component set.
     *
     * @param profile the validated profile whose injection mechanism decides residency
     * @param served  the served component set, after domain filtering; its size is the measured population
     * @return the resident components, their total bytes and the measured population
     */
    public static ResidentSurface measure(LoadedProfile profile, List<MeasuredComponent> served) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(served, "served");
        var resident = new ArrayList<Component>();
        var total = 0;
        for (var component : served) {
            if (isResident(profile, component.kind())) {
                resident.add(new Component(component.name(), component.kind(), component.utf8Bytes()));
                total += component.utf8Bytes();
            }
        }
        return new ResidentSurface(resident, total, new Population(served.size(),
                Criteria.SERVED_SET_AFTER_DOMAIN_FILTERING));
    }

    private static boolean isResident(LoadedProfile profile, Kind kind) {
        return switch (kind) {
            case TOOL_SCHEMA -> RESIDENT.equals(schemaResidency(profile));
            case SHIM_SKILL -> !skillsExtension(profile);
            case LAUNCH_PROMPT, DELIVERED_SKILL -> false;
        };
    }

    private static String schemaResidency(LoadedProfile profile) {
        return skillLoading(profile).member(SCHEMA_RESIDENCY)
                .flatMap(JsonNode::text)
                .orElseThrow(() -> new IllegalStateException(
                        "the profile carries no skill_loading.schema_residency"));
    }

    private static boolean skillsExtension(LoadedProfile profile) {
        return skillLoading(profile).member(SKILLS_EXTENSION)
                .flatMap(JsonNode::booleanValue)
                .orElseThrow(() -> new IllegalStateException(
                        "the profile carries no skill_loading.skills_extension"));
    }

    private static JsonNode skillLoading(LoadedProfile profile) {
        return profile.document().member(SKILL_LOADING)
                .orElseThrow(() -> new IllegalStateException("the profile carries no skill_loading"));
    }

    /** The injection mechanism of a served component, which decides whether it is resident. The set is closed. */
    public enum Kind {

        /** A tool schema and its description, injected through the harness registration. */
        TOOL_SCHEMA("tool_schema"),
        /** The description of the shim skill where the bundle installed it in the project. */
        SHIM_SKILL("shim_skill"),
        /** The launch prompt, which is measured with the task and never resident. */
        LAUNCH_PROMPT("launch_prompt"),
        /** A skill the server delivers with the task, never resident. */
        DELIVERED_SKILL("delivered_skill");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in a representation */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One component of the served set, measured before the calculation: its name, its injection mechanism and the
     * UTF-8 byte length of its description or schema.
     *
     * @param name      the component's name
     * @param kind      the injection mechanism
     * @param utf8Bytes the UTF-8 byte length of its description or schema
     */
    public record MeasuredComponent(String name, Kind kind, int utf8Bytes) {

        /** refuses a name or kind that is absent and a negative byte length. */
        public MeasuredComponent {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(kind, "kind");
            if (name.isBlank()) {
                throw new IllegalArgumentException("a measured component carries a name");
            }
            if (utf8Bytes < 0) {
                throw new IllegalArgumentException("a measured component is never negative in bytes");
            }
        }
    }

    /**
     * One component of the resident surface.
     *
     * @param name      the component's name
     * @param kind      the injection mechanism that made it resident
     * @param utf8Bytes the UTF-8 byte length of its description or schema
     */
    public record Component(String name, Kind kind, int utf8Bytes) {

        /** refuses an absent name or kind and a negative byte length. */
        public Component {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(kind, "kind");
            if (utf8Bytes < 0) {
                throw new IllegalArgumentException("a resident component is never negative in bytes");
            }
        }
    }

    /**
     * The population the calculation measured.
     *
     * @param count    the number of components in the served set, resident or not
     * @param criteria what the population is: the served set after domain filtering
     */
    public record Population(int count, Criteria criteria) {

        /** refuses a negative count and an absent criteria. */
        public Population {
            Objects.requireNonNull(criteria, "criteria");
            if (count < 0) {
                throw new IllegalArgumentException("the population count is never negative");
            }
        }
    }

    /** The criteria a population is selected by. The set is closed. */
    public enum Criteria {

        /** The served set for the profile after domain filtering, never the set of files in a binary. */
        SERVED_SET_AFTER_DOMAIN_FILTERING("served_set_after_domain_filtering");

        private final String wireName;

        Criteria(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the criteria in a representation */
        public String wireName() {
            return wireName;
        }
    }
}
