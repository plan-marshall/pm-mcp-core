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

import java.util.Locale;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.TypedGenerator;

/**
 * Generates a repository-relative path of a Java source file: up to two lower-case directories and a file name ending
 * in {@code .java}, the form a declared, derived or realized footprint path carries in the tests of the workflow
 * engine. A path holds letters, {@code /} and the suffix only, so it survives a porcelain or numstat line unquoted.
 *
 * @since 0.1
 */
public final class RepoPathGenerator implements TypedGenerator<String> {

    /** The suffix every generated path ends in. */
    public static final String SUFFIX = ".java";

    private static final int MIN_SEGMENT = 6;
    private static final int MAX_SEGMENT = 12;
    private static final int MAX_DIRECTORIES = 2;

    @Override
    public String next() {
        var path = new StringBuilder();
        var directories = Generators.integers(0, MAX_DIRECTORIES).next();
        for (var index = 0; index < directories; index++) {
            path.append(segment()).append('/');
        }
        return path.append(segment()).append(SUFFIX).toString();
    }

    @Override
    public Class<String> getType() {
        return String.class;
    }

    private static String segment() {
        return Generators.letterStrings(MIN_SEGMENT, MAX_SEGMENT).next().toLowerCase(Locale.ROOT);
    }
}
