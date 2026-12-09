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
 * The build class of one build-map route (Domain Extensions § Build Map &amp; Deterministic
 * {@code derive-verification}).
 * <p>
 * The set is closed by the specification. A production path defaults to {@link #COMPILE}, a test path to
 * {@link #MODULE_TESTS}, a configuration path to {@link #VERIFY}, and any other role to {@link #NONE}; a build system
 * may override the default for a specific path. {@link #NONE} requires zero build jobs and routes to the validating
 * domain verbs of the owning domain instead.
 *
 * @since 0.1
 */
public enum BuildClass {

    /** The compile of the owning module. */
    COMPILE("compile"),
    /** The test-compile and module-tests of the owning module. */
    MODULE_TESTS("module-tests"),
    /** The verify of the affected module. */
    VERIFY("verify"),
    /** No build job; the owning domain's validating verbs apply. */
    NONE("none");

    private final String wire;

    BuildClass(String wire) {
        this.wire = wire;
    }

    /** @return the build class as the build map spells it */
    public String wire() {
        return wire;
    }

    /**
     * @param wire the build class as the build map spells it
     * @return the build class; empty for an unknown spelling
     */
    public static Optional<BuildClass> fromWire(String wire) {
        for (var buildClass : values()) {
            if (buildClass.wire.equals(wire)) {
                return Optional.of(buildClass);
            }
        }
        return Optional.empty();
    }
}
