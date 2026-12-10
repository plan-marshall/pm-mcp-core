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
 * The canonical verbs a build system declares an argument template for (Domain Extensions § Sealed Java Interfaces for
 * Axes A–D, {@code canonicalCommandTemplates}).
 * <p>
 * The set is the build lifecycle from {@code clean} through {@code package}, which every build system publishes, plus
 * the four canonical verbs the engine's build map resolves: {@link #TEST_COMPILE} and {@link #MODULE_TESTS} for a test
 * path, {@link #QUALITY_GATE} and {@link #VERIFY} for a configuration path and the merge gate.
 *
 * @since 0.1
 */
public enum CanonicalBuildVerb {

    /** The clean of the build tool. */
    CLEAN("clean"),
    /** The compile of the owning module. */
    COMPILE("compile"),
    /** The test compile, which produces the test classes without running them. */
    TEST_COMPILE("test-compile"),
    /** The test run. */
    TEST("test"),
    /** The package of the owning module. */
    PACKAGE("package"),
    /** The module-tests of the owning module. */
    MODULE_TESTS("module-tests"),
    /** The project's quality gate. */
    QUALITY_GATE("quality-gate"),
    /** The project's full verification. */
    VERIFY("verify");

    private final String wire;

    CanonicalBuildVerb(String wire) {
        this.wire = wire;
    }

    /** @return the verb as the build map's canonical name spells it */
    public String wire() {
        return wire;
    }

    /**
     * @param wire the canonical name
     * @return the verb; empty for an unknown name
     */
    public static Optional<CanonicalBuildVerb> fromWire(String wire) {
        for (var verb : values()) {
            if (verb.wire.equals(wire)) {
                return Optional.of(verb);
            }
        }
        return Optional.empty();
    }
}
