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

/**
 * One {@code (glob, role)} build-map route a build system declares (Domain Extensions § Sealed Java Interfaces for Axes
 * A–D, {@code classify_globs}).
 * <p>
 * The glob is the build-map {@code fnmatch} dialect: a single {@code *} matches any sequence, the {@code /} included; a
 * glob without a {@code /} is a bare basename; and {@code **} is no operator of the dialect, so a route that carries it
 * is refused at construction rather than silently matching like one star.
 *
 * @param glob the route's glob
 * @param role the role of the paths the glob claims
 * @since 0.1
 */
public record BuildMapRoute(String glob, BuildMapRole role) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the glob is blank or carries a recursive {@code **}
     */
    public BuildMapRoute {
        GlobPattern.requireBuildMapGlob(Objects.requireNonNull(glob, "glob"));
        Objects.requireNonNull(role, "role");
    }

    /**
     * @param path the repository-relative path
     * @return whether the path matches the route
     */
    public boolean claims(String path) {
        return GlobPattern.buildMapRoute(glob, path);
    }
}
