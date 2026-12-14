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

import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;

/**
 * One entry of the build map: a {@code (glob, role)} route stamped with the build class it resolves to (Domain Extensions
 * § Build Map &amp; Deterministic {@code derive-verification}).
 * <p>
 * The entry reuses {@link BuildMapRoute} and {@link BuildClass} rather than restating them: the route owns the {@code
 * fnmatch} dialect and the role, the build class is the closed class the entry's {@code build_class} names. A Failsafe
 * path routes to {@code verify} through its own entry's class, so neither this class nor the deriver holds a Failsafe
 * rule.
 *
 * @param route      the {@code (glob, role)} route
 * @param buildClass the build class the entry resolves to
 * @since 0.1
 */
public record BuildMapEntry(BuildMapRoute route, BuildClass buildClass) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public BuildMapEntry {
        Objects.requireNonNull(route, "route");
        Objects.requireNonNull(buildClass, "buildClass");
    }

    /** @return the entry's glob */
    public String glob() {
        return route.glob();
    }

    /** @return the role of the paths the glob claims */
    public BuildMapRole role() {
        return route.role();
    }

    /**
     * @param path the repository-relative path
     * @return whether the entry's route claims the path
     */
    public boolean claims(String path) {
        return route.claims(path);
    }
}
