/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.git.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;

/**
 * Generates a full commit id: 40 lower-case hexadecimal characters, the written form a git object name has. The id
 * names no object of any repository; a test uses it where the code under test records, passes on or compares a commit
 * id but never resolves one.
 *
 * @since 0.1
 */
public final class CommitIdGenerator implements TypedGenerator<String> {

    /** The alphabet of a commit id (contract: the hexadecimal object name of a commit). */
    private static final String HEX = "0123456789abcdef";

    /** The length of a full commit id (contract: a SHA-1 object name). */
    public static final int LENGTH = 40;

    @Override
    public String next() {
        return Generators.strings(HEX, LENGTH, LENGTH).next();
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }
}
