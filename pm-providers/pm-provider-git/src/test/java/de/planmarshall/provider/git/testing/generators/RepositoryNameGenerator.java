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
import java.util.Locale;

/**
 * Generates a repository name: four to twelve lower-case letters, drawn from the alphabet WITHOUT the hexadecimal
 * digits, so a name never reads as an abbreviated commit id, and drawn UNIQUELY, so the names of one generator instance
 * differ from each other. A test that needs several distinct names holds one generator and draws each name from it.
 *
 * @since 0.1
 */
public final class RepositoryNameGenerator implements TypedGenerator<String> {

    /** The alphabet: lower-case letters outside the hexadecimal digits, so no name reads as a commit id. */
    private static final String ALPHABET = "ghijklmnopqrstuvwxyz";

    /** The shortest generated name. */
    private static final int MIN_LENGTH = 4;

    /** The longest generated name. */
    private static final int MAX_LENGTH = 12;

    private final TypedGenerator<String> names = Generators.uniqueValues(
            Generators.strings(ALPHABET, MIN_LENGTH, MAX_LENGTH));

    @Override
    public String next() {
        return names.next().toLowerCase(Locale.ROOT);
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }
}
