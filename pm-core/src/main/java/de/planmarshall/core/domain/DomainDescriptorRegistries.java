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

import java.util.Objects;
import java.util.Set;
import lombok.Builder;

/**
 * The id sets a domain descriptor is validated against (Domain Extensions § Domain Records; § Catalogues as Data).
 * <p>
 * The assembly hands each validator the ids of the registries the descriptor resolves against: the skills of the kit's
 * registry, the compiled domain verbs, edge resolvers and arch-gate engines, the build systems of the build-system
 * catalogue and the language servers of the language-server catalogue. A record whose implementation or skill id is not
 * in the handed set is refused as {@code unknown_implementation}, naming the member and the id; the schema carries only
 * the id grammar and no longer a closed enumeration.
 *
 * @param skills         the skill ids of the kit's registry
 * @param domainVerbs    the compiled domain verb ids
 * @param edgeResolvers  the compiled edge-resolver ids
 * @param archGateEngines the compiled arch-gate engine ids
 * @param buildSystems   the build-system ids of the catalogue
 * @param languageServers the language-server ids of the catalogue
 * @since 0.1
 */
@Builder
public record DomainDescriptorRegistries(Set<String> skills, Set<String> domainVerbs, Set<String> edgeResolvers,
Set<String> archGateEngines, Set<String> buildSystems, Set<String> languageServers) {

    /**
     * @throws NullPointerException if a set is {@code null}
     */
    public DomainDescriptorRegistries {
        skills = Set.copyOf(Objects.requireNonNull(skills, "skills"));
        domainVerbs = Set.copyOf(Objects.requireNonNull(domainVerbs, "domainVerbs"));
        edgeResolvers = Set.copyOf(Objects.requireNonNull(edgeResolvers, "edgeResolvers"));
        archGateEngines = Set.copyOf(Objects.requireNonNull(archGateEngines, "archGateEngines"));
        buildSystems = Set.copyOf(Objects.requireNonNull(buildSystems, "buildSystems"));
        languageServers = Set.copyOf(Objects.requireNonNull(languageServers, "languageServers"));
    }

    /**
     * @return the registries of the compiled implementations and the given skill and language-server ids, with the four
     *         build systems the release ships
     */
    public static DomainDescriptorRegistries compiled(Set<String> skills, Set<String> languageServers) {
        return DomainDescriptorRegistries.builder()
                .skills(skills)
                .domainVerbs(DomainDescriptorValidator.DOMAIN_VERBS)
                .edgeResolvers(DomainDescriptorValidator.EDGE_RESOLVERS)
                .archGateEngines(DomainDescriptorValidator.ARCH_GATE_ENGINES)
                .buildSystems(DomainDescriptorValidator.BUILD_SYSTEMS)
                .languageServers(languageServers)
                .build();
    }
}
