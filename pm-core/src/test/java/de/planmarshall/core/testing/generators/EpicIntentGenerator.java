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
import java.util.List;

import de.planmarshall.core.store.EpicIntent;
import de.planmarshall.core.store.EpicIntent.SourceClaim;

/**
 * Generates a valid {@link EpicIntent} inside the bounds of the {@code epic-intent} schema file: a generated
 * destination, three done-when checks, one non-goal, no open question and one dropped source claim.
 *
 * @since 0.1
 */
public final class EpicIntentGenerator implements TypedGenerator<EpicIntent> {

    @Override
    public EpicIntent next() {
        return new EpicIntent(Generators.letterStrings(10, 300).next(),
                List.of(Generators.letterStrings(10, 300).next(), Generators.letterStrings(10, 300).next(),
                        Generators.letterStrings(10, 300).next()),
                List.of(Generators.letterStrings(10, 300).next()), List.of(),
                List.of(new SourceClaim(Generators.letterStrings(5, 500).next(), "dropped",
                        Generators.letterStrings(10, 100).next())));
    }

    @Override
    public Class<EpicIntent> getType() {
        return EpicIntent.class;
    }
}
