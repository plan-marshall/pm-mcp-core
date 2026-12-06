/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;
import java.util.Locale;

/**
 * Generates a lower-case word of letters: the form the stores, the identifiers and the reason codes carry. A caller
 * bounds the length so the word can feed a validated record; the generator lower-cases the letters with
 * {@link Locale#ROOT}, so the value is the same on every host.
 *
 * @since 0.1
 */
public final class WordGenerator implements TypedGenerator<String> {

    private final int minLength;
    private final int maxLength;

    /**
     * @param minLength the shortest word this generator yields, at least one
     * @param maxLength the longest word this generator yields, at least {@code minLength}
     */
    public WordGenerator(int minLength, int maxLength) {
        if (minLength < 1 || maxLength < minLength) {
            throw new IllegalArgumentException("the length bounds must be a non-empty range");
        }
        this.minLength = minLength;
        this.maxLength = maxLength;
    }

    @Override
    public String next() {
        return Generators.letterStrings(minLength, maxLength).next().toLowerCase(Locale.ROOT);
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }
}
