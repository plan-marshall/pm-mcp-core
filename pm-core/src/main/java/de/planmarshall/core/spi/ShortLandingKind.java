/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.Objects;
import java.util.Optional;

/**
 * The three kinds of a short landing (State Catalogue § Short Landings): the removal of documents tracked in git, the
 * placement or removal of a unit or recipe at project level, and the team configuration a project's setup changed.
 * Each kind names the compiled sub-workflow that hosts its instances.
 *
 * @since 0.1
 */
public enum ShortLandingKind {
    /** The removal from git of documents moved into a source directory. */
    REMOVAL("git.land-removal"),
    /** A workflow unit or a recipe's workflow placed or removed at project level. */
    UNIT("git.land-unit"),
    /** The team configuration a project's setup changed. */
    SETUP("git.land-setup");

    private final String unitId;

    ShortLandingKind(String unitId) {
        this.unitId = unitId;
    }

    /** @return the compiled sub-workflow that hosts the kind's instances */
    public String unitId() {
        return unitId;
    }

    /**
     * @param unitId a compiled sub-workflow id
     * @return the kind whose unit it is, or empty for any other id
     */
    public static Optional<ShortLandingKind> fromUnitId(String unitId) {
        for (var kind : values()) {
            if (kind.unitId.equals(unitId)) {
                return Optional.of(kind);
            }
        }
        return Optional.empty();
    }

    /**
     * Whether a repository-relative path belongs to the kind's change set: {@code setup} admits
     * {@code .marshall/config/**}, {@code .marshall/project-architecture/**} and {@code .gitignore};
     * {@code unit} admits a path below {@code .marshall/config/**} or {@code .marshall/recipes/**};
     * {@code removal} admits any normal relative path.
     *
     * @param path the repository-relative path
     * @return whether the path is admitted; a parent segment, an absolute path or a backslash is never admitted
     */
    public boolean admits(String path) {
        Objects.requireNonNull(path, "path");
        if (path.isBlank() || path.startsWith("/") || path.contains("\\")) {
            return false;
        }
        for (var segment : path.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) {
                return false;
            }
        }
        return switch (this) {
            case SETUP -> ".gitignore".equals(path) || path.startsWith(".marshall/config/")
                    || path.startsWith(".marshall/project-architecture/");
            case UNIT -> path.startsWith(".marshall/config/") || path.startsWith(".marshall/recipes/");
            case REMOVAL -> true;
        };
    }
}
