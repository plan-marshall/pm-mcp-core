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
 * Generates a full commit id: forty lower-case hexadecimal digits, the form a head, a base reference and a merge base
 * carry in the footprint and merge-path tests of the workflow engine.
 *
 * @since 0.1
 */
public final class CommitShaGenerator implements TypedGenerator<String> {

    /** The length of a full commit id. */
    public static final int LENGTH = 40;

    private static final int RADIX = 16;

    @Override
    public String next() {
        var digits = Generators.integers(0, RADIX - 1);
        var sha = new StringBuilder(LENGTH);
        for (var index = 0; index < LENGTH; index++) {
            sha.append(Character.forDigit(digits.next(), RADIX));
        }
        return sha.toString();
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }
}
