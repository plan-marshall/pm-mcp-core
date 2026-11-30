/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile.stage;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;

/**
 * The bounds an observation value keeps before an evaluator reads it (PM-CLIENT-5, Harness Profiles § Profile
 * Verification; § A Profile Is Untrusted Input): the observation values are built by the runner from a harness's output,
 * which is untrusted, so every name an evaluator keeps is a bounded, model-readable token.
 *
 * @since 0.1
 */
@UtilityClass
final class Observations {

    /** The longest name an evaluator keeps for a key, a switch, a class or a file. */
    static final int MAX_NAME = 64;

    /**
     * @param value the observation value
     * @param name  the member, as a refusal names it
     * @param max   the longest accepted length
     * @return the value
     * @throws NullPointerException     if the value is {@code null}
     * @throws IllegalArgumentException if the value is blank, longer than {@code max}, or carries a control character
     */
    static String token(String value, String name, int max) {
        Objects.requireNonNull(value, name);
        if (value.isBlank() || value.length() > max) {
            throw new IllegalArgumentException("'%s' must be 1 to %d characters".formatted(name, max));
        }
        if (value.chars().anyMatch(character -> Character.isISOControl((char) character))) {
            throw new IllegalArgumentException("'%s' must carry no control character".formatted(name));
        }
        return value;
    }

    /**
     * @param values the observation values
     * @param name   the member, as a refusal names it
     * @param max    the longest accepted length of one value
     * @return an unmodifiable copy of the values
     * @throws NullPointerException     if the set or one value is {@code null}
     * @throws IllegalArgumentException if one value is outside the bounds
     */
    static Set<String> tokens(Set<String> values, String name, int max) {
        Objects.requireNonNull(values, name);
        var copy = new LinkedHashSet<String>();
        for (var value : values) {
            copy.add(token(value, name, max));
        }
        return Collections.unmodifiableSet(copy);
    }
}
