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
import lombok.Builder;

/**
 * One changed path classified by a build system (Domain Extensions § Sealed Java Interfaces for Axes A–D,
 * {@code classifyPaths}).
 * <p>
 * The route carries the glob that claimed the path and the length of that glob as its {@link #specificity()}, the figure
 * the build map's single longest-glob precedence compares across domains. A path no route of the build system claims is
 * not classified at all and has no {@code ClassifiedPathRoute}.
 *
 * @param path        the repository-relative path
 * @param role        the role of the claiming route
 * @param buildClass  the build class the role and the build system's override yield
 * @param glob        the glob that claimed the path
 * @param specificity the length of the claiming glob
 * @since 0.1
 */
@Builder
public record ClassifiedPathRoute(String path, BuildMapRole role, BuildClass buildClass, String glob, int specificity) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the path or the glob is blank
     */
    public ClassifiedPathRoute {
        if (Objects.requireNonNull(path, "path").isBlank()) {
            throw new IllegalArgumentException("A classified path is not blank");
        }
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(buildClass, "buildClass");
        if (Objects.requireNonNull(glob, "glob").isBlank()) {
            throw new IllegalArgumentException("A classified path names its glob: " + path);
        }
        if (specificity != glob.length()) {
            throw new IllegalArgumentException("The specificity is the glob's length: " + glob);
        }
    }
}
