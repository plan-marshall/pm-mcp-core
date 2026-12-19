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
import java.util.List;
import java.util.Optional;

/**
 * The closed set of the colours of an epic's identity mark (Provenance item 2): one of the ten identity hue names, or
 * one of the six tones of the project's hue, {@code tone:1} to {@code tone:6}. The first six tones in the declaration
 * order are the tones the proposal cycles through; the hue names are the operator's explicit choice.
 *
 * @since 0.1
 */
public enum EpicColour {

    /** indigo. */
    INDIGO(IdentityColour.INDIGO),
    /** ocean. */
    OCEAN(IdentityColour.OCEAN),
    /** lagoon. */
    LAGOON(IdentityColour.LAGOON),
    /** pine. */
    PINE(IdentityColour.PINE),
    /** moss. */
    MOSS(IdentityColour.MOSS),
    /** ochre. */
    OCHRE(IdentityColour.OCHRE),
    /** rust. */
    RUST(IdentityColour.RUST),
    /** brick. */
    BRICK(IdentityColour.BRICK),
    /** plum. */
    PLUM(IdentityColour.PLUM),
    /** slate. */
    SLATE(IdentityColour.SLATE),
    /** tone:1, the first tone of the project's hue. */
    TONE_1("tone:1", true),
    /** tone:2, the second tone of the project's hue. */
    TONE_2("tone:2", true),
    /** tone:3, the third tone of the project's hue. */
    TONE_3("tone:3", true),
    /** tone:4, the fourth tone of the project's hue. */
    TONE_4("tone:4", true),
    /** tone:5, the fifth tone of the project's hue. */
    TONE_5("tone:5", true),
    /** tone:6, the sixth tone of the project's hue. */
    TONE_6("tone:6", true);

    private final String wireName;
    private final boolean tone;

    EpicColour(IdentityColour hue) {
        this.wireName = hue.wireName();
        this.tone = false;
    }

    EpicColour(String wireName, boolean tone) {
        this.wireName = wireName;
        this.tone = tone;
    }

    /** @return the name of the colour in the specification and the wire format */
    public String wireName() {
        return wireName;
    }

    /** @return whether the colour is a tone of the project's hue rather than a hue name */
    public boolean isTone() {
        return tone;
    }

    /**
     * @param wireName the name of a colour
     * @return the colour of that name; empty if no colour has it
     */
    public static Optional<EpicColour> fromWireName(String wireName) {
        return Arrays.stream(values()).filter(value -> value.wireName.equals(wireName)).findFirst();
    }

    /** @return the six tones of the project's hue in their declaration order */
    public static List<EpicColour> tones() {
        return Arrays.stream(values()).filter(EpicColour::isTone).toList();
    }
}
