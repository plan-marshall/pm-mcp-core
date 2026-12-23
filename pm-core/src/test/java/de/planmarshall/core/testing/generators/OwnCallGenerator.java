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
import java.util.ArrayList;
import java.util.List;

import de.planmarshall.core.store.OwnCall;

/**
 * Generates a valid {@link OwnCall} of the kind {@code design} that touches nothing, with one to four options. A test
 * that needs a shortcut or a touched identifier derives it from {@link #shortcut(String)} or rebuilds the generated
 * call through its builder.
 *
 * @since 0.1
 */
public final class OwnCallGenerator implements TypedGenerator<OwnCall> {

    @Override
    public OwnCall next() {
        return design().build();
    }

    /**
     * @return the builder of a valid design call that touches nothing
     */
    public static OwnCall.OwnCallBuilder design() {
        var options = new ArrayList<String>();
        var count = Generators.integers(1, OwnCall.OPTIONS_MAX).next();
        for (var index = 0; index < count; index++) {
            options.add(Generators.letterStrings(1, OwnCall.OPTION_MAX).next());
        }
        return OwnCall.builder()
                .call(Generators.letterStrings(OwnCall.TEXT_MIN, OwnCall.TEXT_MAX).next())
                .options(List.copyOf(options))
                .reason(Generators.letterStrings(OwnCall.TEXT_MIN, OwnCall.TEXT_MAX).next())
                .touches(List.of())
                .kind(OwnCall.Kind.DESIGN);
    }

    /**
     * @param sitePath the path of the shortcut's site
     * @return the builder of a valid shortcut at a line of that path, touching nothing
     */
    public static OwnCall.OwnCallBuilder shortcut(String sitePath) {
        return design()
                .kind(OwnCall.Kind.SHORTCUT)
                .site(sitePath + ":" + Generators.integers(1, 9_999).next())
                .limit(Generators.letterStrings(1, OwnCall.TEXT_MAX).next())
                .endsWhen(Generators.letterStrings(1, OwnCall.TEXT_MAX).next());
    }
}
