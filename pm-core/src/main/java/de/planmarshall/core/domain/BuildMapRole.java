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

import java.util.Optional;

/**
 * The role of one build-map route (Domain Extensions § Build Map &amp; Deterministic {@code derive-verification}).
 * <p>
 * The set is closed by the specification: a path a build system classifies is a production path, a test path or a
 * build, lint and packaging configuration path. The build class a role defaults to is {@link BuildClass}'s business, and
 * a build system may override it for a specific path.
 *
 * @since 0.1
 */
public enum BuildMapRole {

    /** A production source path. */
    PRODUCTION("production"),
    /** A test path. */
    TEST("test"),
    /** A build, lint or packaging configuration path. */
    CONFIG("config");

    private final String wire;

    BuildMapRole(String wire) {
        this.wire = wire;
    }

    /** @return the role as the build map spells it */
    public String wire() {
        return wire;
    }

    /**
     * @param wire the role as the build map spells it
     * @return the role; empty for an unknown spelling
     */
    public static Optional<BuildMapRole> fromWire(String wire) {
        for (var role : values()) {
            if (role.wire.equals(wire)) {
                return Optional.of(role);
            }
        }
        return Optional.empty();
    }
}
