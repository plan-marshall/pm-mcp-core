/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Objects;

/**
 * The optional architectural fitness gate a domain declares (Domain Extensions § Declarative Domain Descriptor Schema,
 * {@code arch_gate}).
 * <p>
 * A descriptor either declares no gate ({@code null} in {@link DomainDescriptor#archGate()}) or a complete one: the
 * engine, the canonical verb every gate runs as, and the finding category its findings carry. The two closed values
 * are compiled here so a descriptor cannot spell a gate that no build or finding record understands.
 *
 * @param engine          the fitness-function engine
 * @param canonicalVerb   the canonical verb of the gate
 * @param findingCategory the category its findings carry
 * @since 0.1
 */
public record ArchGateDeclaration(ArchGateEngine engine, String canonicalVerb, String findingCategory) {

    /** The one canonical verb an architectural gate runs as. */
    public static final String CANONICAL_VERB = "arch-gate";

    /** The one finding category an architectural gate's findings carry. */
    public static final String FINDING_CATEGORY = "arch-constraint";

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the verb or the category is not the compiled one
     */
    public ArchGateDeclaration {
        Objects.requireNonNull(engine, "engine");
        if (!CANONICAL_VERB.equals(canonicalVerb)) {
            throw new IllegalArgumentException("An architectural gate runs as '%s': '%s'"
                    .formatted(CANONICAL_VERB, canonicalVerb));
        }
        if (!FINDING_CATEGORY.equals(findingCategory)) {
            throw new IllegalArgumentException("An architectural gate reports '%s': '%s'"
                    .formatted(FINDING_CATEGORY, findingCategory));
        }
    }
}
