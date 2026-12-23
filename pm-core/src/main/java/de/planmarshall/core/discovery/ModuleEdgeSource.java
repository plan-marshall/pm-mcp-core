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
import org.jspecify.annotations.Nullable;

/**
 * The port that delivers the module edges a crawl can state without an enrolled discovery job: the edges between the
 * npm and the {@code pyproject} modules of one crawl, from what their descriptors declare (PM-EXT-3).
 * <p>
 * The {@link ModuleCrawl} of the change map asks it once per tree. The edges of a Maven or a Gradle module come only
 * from the enrolled discovery job, which the map does not run, so the source never delivers them and the crawl marks
 * those modules {@code edges_partial}. A source that cannot derive its edges answers {@link Edges#failed(String)},
 * never an empty list: an empty list is the measured answer that no module depends on another.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ModuleEdgeSource {

    /**
     * @param snapshot the modules of one crawl
     * @return the edges between those modules, or the failure of a source that could not derive them
     */
    Edges edges(ModuleDiscoverySnapshot snapshot);

    /**
     * The answer of one read: the edges, or why they could not be derived.
     *
     * @param edges   the derived edges; empty for a failed read
     * @param failure why the read failed; {@code null} for a read that succeeded
     * @since 0.1
     */
    record Edges(List<ModuleEdge> edges, @Nullable String failure) {

        /**
         * @throws NullPointerException     if the edges are {@code null}
         * @throws IllegalArgumentException if a failed read carries edges
         */
        public Edges {
            edges = List.copyOf(Objects.requireNonNull(edges, "edges"));
            if (failure != null && !edges.isEmpty()) {
                throw new IllegalArgumentException("A failed edge read carries no edges");
            }
        }

        /**
         * @param edges the derived edges
         * @return the successful answer
         */
        public static Edges of(List<ModuleEdge> edges) {
            return new Edges(edges, null);
        }

        /**
         * @param reason why the edges could not be derived
         * @return the failed answer
         * @throws NullPointerException if the reason is {@code null}
         */
        public static Edges failed(String reason) {
            return new Edges(List.of(), Objects.requireNonNull(reason, "reason"));
        }

        /** @return whether the edges were derived */
        public boolean readable() {
            return failure == null;
        }
    }
}
