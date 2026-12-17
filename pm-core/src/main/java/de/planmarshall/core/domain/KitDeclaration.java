/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The kit labels a domain descriptor declares (Kits § Labels of the Shipped Skills; Domain Extensions § Kit Labels of
 * the Shipped Skills and Technologies).
 * <p>
 * A descriptor declares its ecosystem, for a descriptor that is a technology its technology with parent and implied
 * concerns, and per listed skill what the placement cannot say: concerns, a narrower technology, {@code use},
 * {@code refines} and {@code provides}.
 *
 * @param ecosystem  one of the compiled ecosystems
 * @param technology the technology the descriptor is, or {@code null} when the descriptor is an ecosystem
 * @param skills     the per-skill labels keyed by the skill name
 * @since 0.1
 */
@Builder
public record KitDeclaration(String ecosystem, @Nullable KitTechnology technology, Map<String, KitSkill> skills) {

    /** The ecosystems a descriptor may declare. */
    public static final Set<String> ECOSYSTEMS = Set.of("java", "javascript", "python", "docs", "marshall-plugin",
            "general");

    /**
     * @throws NullPointerException if a required value is {@code null}
     */
    public KitDeclaration {
        Objects.requireNonNull(ecosystem, "ecosystem");
        skills = Map.copyOf(new TreeMap<>(Objects.requireNonNull(skills, "skills")));
    }

    /** @return the technology declaration; empty when the descriptor is an ecosystem */
    public Optional<KitTechnology> technologyDeclaration() {
        return Optional.ofNullable(technology);
    }

    /**
     * @param name     the technology id
     * @param parent   the parent technology it narrows
     * @param concerns the concerns it implies
     * @since 0.1
     */
    public record KitTechnology(String name, String parent, Set<String> concerns) {

        /**
         * @throws NullPointerException if a value is {@code null}
         */
        public KitTechnology {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(parent, "parent");
            concerns = Set.copyOf(Objects.requireNonNull(concerns, "concerns"));
        }
    }

    /**
     * The per-skill record of a domain descriptor.
     *
     * @param concerns   the concerns the skill implies
     * @param technology a narrower technology than the descriptor's
     * @param use        the layer use, {@code reference} or {@code null}
     * @param refines    the {@code provides} of the layer above that the skill refines, or {@code null}
     * @param provides   the identity a replacement is keyed by, or {@code null}
     * @since 0.1
     */
    @Builder
    public record KitSkill(Set<String> concerns, @Nullable String technology, @Nullable String use,
    @Nullable String refines, @Nullable String provides) {

        /**
         * @throws NullPointerException if {@code concerns} is {@code null}
         */
        public KitSkill {
            concerns = Set.copyOf(Objects.requireNonNull(concerns, "concerns"));
        }
    }
}
