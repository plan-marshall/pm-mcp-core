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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * The evaluated technique-precondition results of a project, which a render reads (Harness Profiles § Rendering
 * Invariant 6; Domain Extensions § Core Architectural Invariants, Technique Preconditions). The key is the technique
 * identifier that a guarded section names in its {@code {{#technique:<id>}}} marker and that the domain descriptor's
 * {@code technique_preconditions} entry declares; the value is whether the project satisfies the technique's
 * precondition.
 * <p>
 * The renderer is fail-closed: a technique the map does not name counts as unmet, so a guarded section whose status was
 * never measured renders the marker instead of binding guidance. A caller that evaluates the preconditions supplies
 * every technique it measured; it never has to enumerate the techniques a template happens to guard.
 *
 * @param met the evaluated result by technique identifier, {@code true} when the project satisfies the precondition
 * @since 0.1
 */
public record TechniqueStates(Map<String, Boolean> met) {

    /** Copies the map and refuses a {@code null} key or value. */
    public TechniqueStates {
        Objects.requireNonNull(met, "met");
        var copy = new LinkedHashMap<String, Boolean>();
        for (var entry : met.entrySet()) {
            copy.put(Objects.requireNonNull(entry.getKey(), "technique"),
                    Objects.requireNonNull(entry.getValue(), "met"));
        }
        met = Collections.unmodifiableMap(copy);
    }

    /**
     * @return the states of a project that adopted no technique; every guarded section renders the marker
     */
    public static TechniqueStates none() {
        return new TechniqueStates(Map.of());
    }

    /**
     * @param met the evaluated result by technique identifier
     * @return the states, copied
     */
    public static TechniqueStates of(Map<String, Boolean> met) {
        return new TechniqueStates(met);
    }

    /**
     * @param technique a technique identifier
     * @return whether the project satisfies the technique's precondition; {@code false} for a technique not named
     */
    public boolean isMet(String technique) {
        return Boolean.TRUE.equals(met.get(technique));
    }
}
