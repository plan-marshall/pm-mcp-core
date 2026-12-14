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

import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.domain.BuildMapRoute;
import de.planmarshall.core.domain.RoutePrecedenceRule;

/**
 * The cross-domain route precedence of the build map (Domain Extensions § Route Precedence).
 * <p>
 * A path matched by several routes, across all domains, takes the route with the longest glob string; equal lengths
 * break by the glob string's alphabetical order, and two entries that carry the identical glob break by the role's wire
 * name, then the build class's wire name, then the build-map domain's order, so the answer never depends on the order of
 * the domains or the entries (not even for a hand-edited map that files two contradictory routes under one glob). The
 * longest-then-alphabetical half is {@link RoutePrecedenceRule}, the one rule Axis B applies within a build system, never
 * a copy of it. A path no route claims is {@linkplain Optional#empty() unclaimed}: the outline gate then classifies it
 * {@code unknown} and blocks its deliverable.
 *
 * @param map the build map to classify against
 * @since 0.1
 */
public record RoutePrecedence(BuildMap map) {

    /**
     * @throws NullPointerException if the map is {@code null}
     */
    public RoutePrecedence {
        Objects.requireNonNull(map, "map");
    }

    /**
     * One claimed path: the build-map domain that claimed it and the entry that won the precedence.
     *
     * @param domain the build-map domain key the winning entry was filed under
     * @param entry  the winning entry
     * @since 0.1
     */
    public record Claim(String domain, BuildMapEntry entry) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the domain is blank
         */
        public Claim {
            if (Objects.requireNonNull(domain, "domain").isBlank()) {
                throw new IllegalArgumentException("A claim names its build-map domain");
            }
            Objects.requireNonNull(entry, "entry");
        }
    }

    /**
     * @param path the repository-relative path
     * @return the claim that wins the precedence over every domain; empty when no route claims the path
     */
    public Optional<Claim> classify(String path) {
        Objects.requireNonNull(path, "path");
        Claim claimed = null;
        var routes = map.routes();
        for (var domain : routes.keySet()) {
            for (var entry : routes.get(domain)) {
                if (entry.claims(path) && (claimed == null || outranks(entry, domain, claimed))) {
                    claimed = new Claim(domain, entry);
                }
            }
        }
        return Optional.ofNullable(claimed);
    }

    private static boolean outranks(BuildMapEntry candidate, String domain, Claim current) {
        BuildMapRoute candidateRoute = candidate.route();
        BuildMapRoute currentRoute = current.entry().route();
        if (RoutePrecedenceRule.outranks(candidateRoute, currentRoute)) {
            return true;
        }
        if (RoutePrecedenceRule.outranks(currentRoute, candidateRoute)) {
            return false;
        }
        var byRole = candidate.role().wire().compareTo(current.entry().role().wire());
        if (byRole != 0) {
            return byRole < 0;
        }
        var byBuildClass = candidate.buildClass().wire().compareTo(current.entry().buildClass().wire());
        if (byBuildClass != 0) {
            return byBuildClass < 0;
        }
        return domain.compareTo(current.domain()) < 0;
    }
}
