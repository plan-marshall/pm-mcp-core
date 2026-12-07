/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.testing.generators;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;

/**
 * Generates a version in the written form a harness reports it and a supported range compares it:
 * {@code major.minor.patch}. The major stays {@code 1}, the one major every harness profile of this product supports
 * ({@code >=1.0.0 <2.0.0}), so a generated version is inside the range wherever a test asserts membership; the minor
 * and the patch are drawn from {@code 0} to {@code 99}. A test uses the value where the code under test reports,
 * stores or compares a version but never resolves one.
 *
 * @since 0.1
 */
public final class VersionGenerator implements TypedGenerator<String> {

    /** The major of every generated version: the profiles of the product accept no other. */
    public static final int MAJOR = 1;

    /** The largest minor and the largest patch this generator yields. */
    public static final int GREATEST_PART = 99;

    @Override
    public String next() {
        return MAJOR + "." + Generators.integers(0, GREATEST_PART).next() + "."
                + Generators.integers(0, GREATEST_PART).next();
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }
}
