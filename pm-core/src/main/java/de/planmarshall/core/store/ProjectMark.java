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
import org.jspecify.annotations.Nullable;

/**
 * The identity mark of a project (Provenance item 1): two letters in one of the ten identity colours, and optionally
 * the name of a glyph the operator picked instead of showing only the letters. The letters stay the mark's name when a
 * glyph is shown.
 * <p>
 * The value validates itself: the pair is an upper-case letter and an upper-case letter or digit, the colour is one of
 * {@link IdentityColour}, and the glyph, when present, is one of {@link IdentityGlyph}. The glyph is absent
 * ({@code null}) when the operator picked none.
 *
 * @param letters the two-letter pair, {@code [A-Z][A-Z0-9]}
 * @param colour  the identity colour
 * @param glyph   the glyph name; {@code null} when the mark shows its letters alone
 * @since 0.1
 */
public record ProjectMark(String letters, IdentityColour colour, @Nullable IdentityGlyph glyph) {

    /**
     * @throws NullPointerException     if the letters or the colour are {@code null}
     * @throws IllegalArgumentException if the letters are not an upper-case letter followed by an upper-case letter or
     *                                  digit
     */
    public ProjectMark {
        letters = IdentityMarkLetters.require(letters);
        Objects.requireNonNull(colour, "colour");
    }
}
