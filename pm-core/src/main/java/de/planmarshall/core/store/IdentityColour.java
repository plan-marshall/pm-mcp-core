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
 * The closed set of the ten identity colours of a project's mark (Provenance item 1): {@code indigo}, {@code ocean},
 * {@code lagoon}, {@code pine}, {@code moss}, {@code ochre}, {@code rust}, {@code brick}, {@code plum} and
 * {@code slate}. The declaration order is the order in which the proposal breaks a tie between equally used colours.
 *
 * @since 0.1
 */
public enum IdentityColour {

    /** indigo. */
    INDIGO("indigo"),
    /** ocean. */
    OCEAN("ocean"),
    /** lagoon. */
    LAGOON("lagoon"),
    /** pine. */
    PINE("pine"),
    /** moss. */
    MOSS("moss"),
    /** ochre. */
    OCHRE("ochre"),
    /** rust. */
    RUST("rust"),
    /** brick. */
    BRICK("brick"),
    /** plum. */
    PLUM("plum"),
    /** slate. */
    SLATE("slate");

    private final String wireName;

    IdentityColour(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the colour in the specification and the wire format */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName the name of a colour
     * @return the colour of that name; empty if no colour has it
     */
    public static Optional<IdentityColour> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }
}
