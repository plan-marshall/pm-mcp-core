/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;

/**
 * Generates the name of a fork owner or of a fork group: three to twelve lower-case letters, drawn from the alphabet
 * WITHOUT the letters the target owner {@code cuioss} carries. A generated name therefore never reads as the target of
 * the pull request, which is what a test of the fork-versus-target distinction needs, and it is a valid name segment of
 * both forges.
 *
 * @since 0.1
 */
public final class ForgeNameGenerator implements TypedGenerator<String> {

    /**
     * The alphabet: a to z without the eight letters the owner {@code cuioss} carries, so no draw names the target
     * (contract: the letters of the fixture's owner).
     */
    private static final String ALPHABET = "abdefghjklmnpqrtvwxyz";

    /** The shortest generated name. */
    private static final int MIN_LENGTH = 3;

    /** The longest generated name. */
    private static final int MAX_LENGTH = 12;

    @Override
    public String next() {
        return Generators.strings(ALPHABET, MIN_LENGTH, MAX_LENGTH).next();
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }
}
