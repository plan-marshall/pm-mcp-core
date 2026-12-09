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

/**
 * The architectural-fitness-function engines a domain may declare in its {@code arch_gate} (Domain Extensions §
 * Declarative Domain Descriptor Schema, {@code arch_gate.engine}).
 *
 * @since 0.1
 */
public enum ArchGateEngine {

    /** The ArchUnit engine of the Java domains. */
    ARCHUNIT("archunit"),
    /** The import-linter engine of the Python domain. */
    IMPORT_LINTER("import-linter"),
    /** The dependency-cruiser engine of the JavaScript domains. */
    DEPENDENCY_CRUISER("dependency-cruiser");

    private final String wire;

    ArchGateEngine(String wire) {
        this.wire = wire;
    }

    /** @return the engine as the descriptor and the schema spell it */
    public String wire() {
        return wire;
    }
}
