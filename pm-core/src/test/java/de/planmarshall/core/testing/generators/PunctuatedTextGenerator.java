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

/**
 * Generates free text that carries the characters a persisted or parsed form escapes: spaces, a double quote, a
 * backslash and one non-ASCII character ({@code ü}). A caller bounds the length so the text can feed a validated
 * record; the fixed punctuation adds eight characters beside the generated letters, so the maximum must leave room
 * for them.
 *
 * @since 0.1
 */
public final class PunctuatedTextGenerator implements TypedGenerator<String> {

    /** The punctuation a round trip must keep: space, quoted value, backslash and a non-ASCII letter. */
    private static final String PUNCTUATION = " \"q\" \\ \u00fc";

    private static final int PUNCTUATION_LENGTH = PUNCTUATION.length();

    private final int minLength;
    private final int maxLength;

    /**
     * @param minLength the shortest text this generator aims for; the punctuation can make the result longer
     * @param maxLength the longest text this generator yields
     */
    public PunctuatedTextGenerator(int minLength, int maxLength) {
        if (minLength < 1 || maxLength < minLength || maxLength < PUNCTUATION_LENGTH + 1) {
            throw new IllegalArgumentException("the length bounds must leave room for the punctuation");
        }
        this.minLength = minLength;
        this.maxLength = maxLength;
    }

    @Override
    public String next() {
        var lower = Math.max(1, minLength - PUNCTUATION_LENGTH);
        var upper = maxLength - PUNCTUATION_LENGTH;
        return Generators.letterStrings(lower, upper).next() + PUNCTUATION;
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }
}
