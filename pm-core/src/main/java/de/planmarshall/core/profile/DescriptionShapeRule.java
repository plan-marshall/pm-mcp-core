/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.profile;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * The shape rule a description is held to, with the runtimes and models it was reasoned about (Harness Profiles §
 * Harness-Resident Surface Inventory, Named Runtimes): a shape rule is only a rule for the runtimes and models it names,
 * so a rule that names none is refused. The enforced bound carries it: {@link SurfaceBound.ShapeBound} and
 * {@link SurfaceBound.Derivation} refuse to be built without it.
 * <p>
 * The rule states one invariant: {@link #BYTE_IDENTICAL} — every runtime reads the descriptions byte-identically, so a
 * bound measured over one runtime's reading holds for all of them. The invalidity of an unnamed rule is the reason the
 * record refuses an empty {@code runtimes} or {@code models} set: a bound reasoned about no runtime is a number with no
 * population behind it.
 *
 * @param runtimes the harness runtimes the shape rule was reasoned about, at least one
 * @param models   the models the shape rule was reasoned about, at least one
 * @since 0.1
 */
public record DescriptionShapeRule(Set<String> runtimes, Set<String> models) {

    /** The invariant every shape rule states: the descriptions are read byte-identically across runtimes. */
    public static final String BYTE_IDENTICAL = "every runtime reads the descriptions byte-identically";

    /** Copies the sets and refuses a rule that names no runtime or no model. */
    public DescriptionShapeRule {
        runtimes = copy(runtimes, "runtimes");
        models = copy(models, "models");
        if (runtimes.isEmpty()) {
            throw new IllegalArgumentException("a shape rule names the runtimes it was reasoned about");
        }
        if (models.isEmpty()) {
            throw new IllegalArgumentException("a shape rule names the models it was reasoned about");
        }
    }

    /**
     * @param runtimes the harness runtimes the rule was reasoned about
     * @param models   the models the rule was reasoned about
     * @return the rule
     */
    public static DescriptionShapeRule of(Set<String> runtimes, Set<String> models) {
        return new DescriptionShapeRule(runtimes, models);
    }

    /** @return the invariant the rule states: every runtime reads the descriptions byte-identically */
    public String statement() {
        return BYTE_IDENTICAL;
    }

    private static Set<String> copy(Set<String> values, String name) {
        Objects.requireNonNull(values, name);
        var copy = new LinkedHashSet<String>();
        for (var value : values) {
            var entry = Objects.requireNonNull(value, name);
            if (entry.isBlank()) {
                throw new IllegalArgumentException("a shape rule names no blank " + name + " entry");
            }
            copy.add(entry);
        }
        return Collections.unmodifiableSet(copy);
    }
}
