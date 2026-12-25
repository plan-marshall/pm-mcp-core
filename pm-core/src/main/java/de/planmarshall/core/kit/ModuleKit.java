/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.TechnologyEvidence;

/**
 * The kit facts of one module as a stored module record states them (PM-SKILL-6): the ecosystems of the module and its
 * detected technologies, each with the evidence of its detection rule.
 * <p>
 * This is the typed read form of the {@code ecosystems} and {@code technologies} members of a {@code module_discovery}
 * record. A record written before those members existed reads as a module with neither.
 *
 * @param moduleId     the module id of the record
 * @param ecosystems   the ecosystems of the module
 * @param technologies the detected technologies with their evidence, keyed by the technology label
 * @since 0.1
 */
public record ModuleKit(String moduleId, Set<String> ecosystems, Map<String, TechnologyEvidence> technologies) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public ModuleKit {
        Objects.requireNonNull(moduleId, "moduleId");
        ecosystems = Set.copyOf(Objects.requireNonNull(ecosystems, "ecosystems"));
        technologies = Map.copyOf(Objects.requireNonNull(technologies, "technologies"));
    }

    /**
     * @param facts the discovered facts of a module
     * @return the kit facts those facts carry
     */
    public static ModuleKit of(DiscoveredModuleFacts facts) {
        return new ModuleKit(facts.moduleId(), facts.ecosystems(), facts.technologies());
    }
}
