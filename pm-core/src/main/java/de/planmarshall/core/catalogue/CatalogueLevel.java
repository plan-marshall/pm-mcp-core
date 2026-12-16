/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

/**
 * The three levels of a catalogue (Domain Extensions § Levels and Level Files): the release read in place from the
 * binary, the machine's level and the project's operator level. There is no epic level.
 *
 * @since 0.1
 */
public enum CatalogueLevel {

    /** The records the release ships in the binary. */
    RELEASE("release"),

    /** The machine's level file. */
    MACHINE("machine"),

    /** The project's operator level file. */
    PROJECT("project");

    private final String wireName;

    CatalogueLevel(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the level in the specification and the published view */
    public String wireName() {
        return wireName;
    }
}
