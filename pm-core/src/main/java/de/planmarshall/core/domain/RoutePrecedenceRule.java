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
import java.util.Optional;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The one longest-then-alphabetical route rule of the build-map {@code fnmatch} dialect (Domain Extensions § Route
 * Precedence).
 * <p>
 * Among the routes that claim a path, the route with the longest glob string wins; two routes of equal length break by
 * the glob string's alphabetical order, and two routes that carry the identical glob break by the role's wire name — a
 * total order over routes, so the first of two identical routes is the same answer either way. The rule is stated
 * <em>once</em>: Axis B applies it within one build system
 * through {@link #claiming(Iterable, String)} and the cross-domain precedence of {@code core.discovery} applies it
 * through {@link #outranks(BuildMapRoute, BuildMapRoute)} with the build-map domain as the final break, so neither
 * depends on the order of the routes, the entries or the domains.
 *
 * @since 0.1
 */
@UtilityClass
public final class RoutePrecedenceRule {

    /**
     * @param routes the routes of one build system, in any order
     * @param path   the repository-relative path
     * @return the route with the longest glob that claims the path, the alphabetically first of equal lengths; empty when
     *         no route claims it
     */
    public static Optional<BuildMapRoute> claiming(Iterable<BuildMapRoute> routes, String path) {
        Objects.requireNonNull(routes, "routes");
        Objects.requireNonNull(path, "path");
        BuildMapRoute claimed = null;
        for (var route : routes) {
            if (route.claims(path) && outranks(route, claimed)) {
                claimed = route;
            }
        }
        return Optional.ofNullable(claimed);
    }

    /**
     * @param candidate the route that may claim the path
     * @param current   the route that claims it so far; {@code null} when none does
     * @return whether the candidate outranks the current route: a longer glob, the alphabetically first of two globs of
     *         equal length, or the alphabetically first role of two routes that carry the identical glob
     */
    public static boolean outranks(BuildMapRoute candidate, @Nullable BuildMapRoute current) {
        Objects.requireNonNull(candidate, "candidate");
        if (current == null) {
            return true;
        }
        if (candidate.glob().length() != current.glob().length()) {
            return candidate.glob().length() > current.glob().length();
        }
        var byGlob = candidate.glob().compareTo(current.glob());
        if (byGlob != 0) {
            return byGlob < 0;
        }
        return candidate.role().wire().compareTo(current.role().wire()) < 0;
    }
}
