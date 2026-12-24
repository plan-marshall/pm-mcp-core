/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.NpmEdgeResolver;
import de.planmarshall.core.domain.PyprojectEdgeResolver;

/**
 * The port that delivers the module edges a crawl can state without an enrolled discovery job, from what the
 * descriptors and documents of the crawled modules declare (PM-EXT-3).
 * <p>
 * The {@link ModuleCrawl} of the change map asks it once per tree. Every answer names the build systems whose edges
 * it derived ({@link Edges#buildSystems()}): the npm and the {@code pyproject} modules for an answer of
 * {@link Edges#of(List)}, and whatever a source adds with {@link Edges#of(List, Set)}, such as the cross references
 * of the documentation module ({@code documentation}) and of the plugin bundles of a marketplace
 * ({@code marshall-plugin}). A module with a build system the answer does not name is marked {@code edges_partial} by
 * the crawl, so an edge the source did not look for is never read as an edge that is not there. The edges of a Maven
 * or a Gradle module come only from the enrolled discovery job, which the map does not run, so a source never names
 * those two and the crawl always marks their modules {@code edges_partial}. A source that cannot derive its edges
 * answers {@link Edges#failed(String)}, never an empty list: an empty list is the measured answer that no module
 * depends on another.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ModuleEdgeSource {

    /**
     * The build systems whose edges an answer of {@link Edges#of(List)} derived: the ones of the two descriptor
     * resolvers, npm and {@code pyproject}.
     */
    Set<String> DESCRIPTOR_BUILD_SYSTEMS = Set.of(NpmEdgeResolver.BUILD_SYSTEM, PyprojectEdgeResolver.BUILD_SYSTEM);

    /**
     * @param snapshot the modules of one crawl
     * @return the edges between those modules, or the failure of a source that could not derive them
     */
    Edges edges(ModuleDiscoverySnapshot snapshot);

    /**
     * The answer of one read: the edges and the build systems they were derived for, or why they could not be
     * derived.
     *
     * @param edges        the derived edges; empty for a failed read
     * @param failure      why the read failed; {@code null} for a read that succeeded
     * @param buildSystems the build systems of the modules whose edges the read derived; empty for a failed read
     * @since 0.1
     */
    record Edges(List<ModuleEdge> edges, @Nullable String failure, Set<String> buildSystems) {

        /**
         * @throws NullPointerException     if the edges or the build systems are {@code null}
         * @throws IllegalArgumentException if a failed read carries edges or build systems
         */
        public Edges {
            edges = List.copyOf(Objects.requireNonNull(edges, "edges"));
            buildSystems = Set.copyOf(Objects.requireNonNull(buildSystems, "buildSystems"));
            if (failure != null && !(edges.isEmpty() && buildSystems.isEmpty())) {
                throw new IllegalArgumentException("A failed edge read carries no edges and no build systems");
            }
        }

        /**
         * @param edges the edges derived from the npm and the {@code pyproject} descriptors
         * @return the successful answer of a source that derives the edges of
         *         {@link ModuleEdgeSource#DESCRIPTOR_BUILD_SYSTEMS} alone
         */
        public static Edges of(List<ModuleEdge> edges) {
            return new Edges(edges, null, DESCRIPTOR_BUILD_SYSTEMS);
        }

        /**
         * @param edges        the derived edges
         * @param buildSystems the build systems of the modules whose edges the source derived
         * @return the successful answer
         */
        public static Edges of(List<ModuleEdge> edges, Set<String> buildSystems) {
            return new Edges(edges, null, buildSystems);
        }

        /**
         * @param reason why the edges could not be derived
         * @return the failed answer
         * @throws NullPointerException if the reason is {@code null}
         */
        public static Edges failed(String reason) {
            return new Edges(List.of(), Objects.requireNonNull(reason, "reason"), Set.of());
        }

        /** @return whether the edges were derived */
        public boolean readable() {
            return failure == null;
        }
    }
}
