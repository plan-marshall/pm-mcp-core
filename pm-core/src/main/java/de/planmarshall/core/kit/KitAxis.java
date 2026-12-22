/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

/**
 * The four axes of the kit label vocabulary (Kits § Labels: Four Axes, One Question Each): the ecosystem, the
 * technology, the concern and the activity. A name is the label of one axis only.
 *
 * @since 0.1
 */
public enum KitAxis {

    /** The toolchain family of the files, or {@code general} for what needs no toolchain. */
    ECOSYSTEM("ecosystem"),

    /** A library, framework, tool or format inside its ecosystem. */
    TECHNOLOGY("technology"),

    /** A part of a system: {@code ui}, {@code api}, {@code data}, {@code integration} or {@code infrastructure}. */
    CONCERN("concern"),

    /** The kind of work: a task profile or the review state. */
    ACTIVITY("activity");

    private final String wire;

    KitAxis(String wire) {
        this.wire = wire;
    }

    /**
     * @return the name of the axis as the specification spells it
     */
    public String wire() {
        return wire;
    }
}
