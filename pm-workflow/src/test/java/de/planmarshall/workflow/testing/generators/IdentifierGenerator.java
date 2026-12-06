/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;

/**
 * Generates a short identifier of letters, the form the unit files and the scenario records carry in the tests of the
 * workflow engine. A caller bounds the length so the identifier can feed a validated construct, and a caller that
 * needs another grammar — a question key's {@code Q-} prefix, say — applies it around the generated value.
 *
 * @since 0.1
 */
public final class IdentifierGenerator implements TypedGenerator<String> {

    private final int minLength;
    private final int maxLength;

    /**
     * @param minLength the shortest identifier this generator yields, at least one
     * @param maxLength the longest identifier this generator yields, at least {@code minLength}
     */
    public IdentifierGenerator(int minLength, int maxLength) {
        if (minLength < 1 || maxLength < minLength) {
            throw new IllegalArgumentException("the length bounds must be a non-empty range");
        }
        this.minLength = minLength;
        this.maxLength = maxLength;
    }

    @Override
    public String next() {
        return Generators.letterStrings(minLength, maxLength).next();
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }
}
