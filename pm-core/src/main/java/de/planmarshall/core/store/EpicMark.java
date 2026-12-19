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

import java.util.Objects;

/**
 * The identity mark of an epic (Provenance item 2): two letters and a colour that is either a tone of the project's
 * hue ({@code tone:1} to {@code tone:6}) or one of the ten identity hue names. The value validates its letters by the
 * shared pair grammar and refuses a missing colour.
 *
 * @param letters the two-letter pair, {@code [A-Z][A-Z0-9]}
 * @param colour  the epic colour, a tone or a hue name
 * @since 0.1
 */
public record EpicMark(String letters, EpicColour colour) {

    /**
     * @throws NullPointerException     if the letters or the colour are {@code null}
     * @throws IllegalArgumentException if the letters are outside the pair grammar
     */
    public EpicMark {
        letters = IdentityMarkLetters.require(letters);
        Objects.requireNonNull(colour, "colour");
    }
}
