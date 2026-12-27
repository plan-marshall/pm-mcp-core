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

import de.planmarshall.core.store.IdentityColour;
import de.planmarshall.core.store.IdentityGlyph;
import de.planmarshall.core.store.ProjectMark;

/**
 * Generates a valid {@link ProjectMark}: a pair of the letters grammar, one of the identity colours, and in about half
 * of the marks one of the glyphs. The grammar has 936 pairs, so two marks may share theirs; a test that needs another
 * pair takes {@link #otherThan(ProjectMark)}.
 *
 * @since 0.1
 */
public final class ProjectMarkGenerator implements TypedGenerator<ProjectMark> {

    private static final String FIRST = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final String SECOND = FIRST + "0123456789";

    @Override
    public ProjectMark next() {
        return new ProjectMark(Generators.strings(FIRST, 1, 1).next() + Generators.strings(SECOND, 1, 1).next(),
                Generators.enumValues(IdentityColour.class).next(),
                Generators.booleans().next() ? Generators.enumValues(IdentityGlyph.class).next() : null);
    }

    /**
     * @param taken a mark
     * @return a generated mark with another letters pair
     */
    public ProjectMark otherThan(ProjectMark taken) {
        var other = next();
        while (other.letters().equals(taken.letters())) {
            other = next();
        }
        return other;
    }

    @Override
    public Class<ProjectMark> getType() {
        return ProjectMark.class;
    }
}
