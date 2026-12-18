/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.Arrays;
import java.util.Optional;

/**
 * The closed set of the 24 glyph names a project's mark may carry instead of showing only the letters (Provenance
 * item 1). The clients draw the glyph; the names are stated once in the specification (Store Schemas § Project
 * Enrolment Store, Field Semantics).
 *
 * @since 0.1
 */
public enum IdentityGlyph {

    /** star. */
    STAR("star"),
    /** moon. */
    MOON("moon"),
    /** sun. */
    SUN("sun"),
    /** cloud. */
    CLOUD("cloud"),
    /** bolt. */
    BOLT("bolt"),
    /** flame. */
    FLAME("flame"),
    /** leaf. */
    LEAF("leaf"),
    /** tree. */
    TREE("tree"),
    /** mountain. */
    MOUNTAIN("mountain"),
    /** wave. */
    WAVE("wave"),
    /** drop. */
    DROP("drop"),
    /** snowflake. */
    SNOWFLAKE("snowflake"),
    /** heart. */
    HEART("heart"),
    /** diamond. */
    DIAMOND("diamond"),
    /** circle. */
    CIRCLE("circle"),
    /** square. */
    SQUARE("square"),
    /** triangle. */
    TRIANGLE("triangle"),
    /** hexagon. */
    HEXAGON("hexagon"),
    /** anchor. */
    ANCHOR("anchor"),
    /** compass. */
    COMPASS("compass"),
    /** rocket. */
    ROCKET("rocket"),
    /** key. */
    KEY("key"),
    /** shield. */
    SHIELD("shield"),
    /** bell. */
    BELL("bell");

    private final String wireName;

    IdentityGlyph(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the glyph in the specification and the wire format */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a glyph
     * @return the glyph of that name; empty if no glyph has it
     */
    public static Optional<IdentityGlyph> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }
}
