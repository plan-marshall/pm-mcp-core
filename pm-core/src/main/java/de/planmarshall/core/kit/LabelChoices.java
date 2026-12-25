/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Collection;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * The labels the role {@code outline} may add to a deliverable of one module, the values of the {@code enum}s of its
 * submission (PM-SKILL-6): every concern of the vocabulary, and the technologies of the module's ecosystems and of
 * {@code general} within the machine's ecosystems.
 *
 * @param concerns     the concerns, sorted
 * @param technologies the technologies, sorted
 * @since 0.1
 */
public record LabelChoices(Set<String> concerns, Set<String> technologies) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public LabelChoices {
        concerns = sorted(Objects.requireNonNull(concerns, "concerns"));
        technologies = sorted(Objects.requireNonNull(technologies, "technologies"));
    }

    private static Set<String> sorted(Collection<String> labels) {
        return Collections.unmodifiableSet(new TreeSet<>(labels));
    }

    /**
     * @param addition a label the role adds
     * @return whether the label is one of these choices on its axis
     */
    public boolean admits(AddedLabel addition) {
        return (addition.axis() == KitAxis.CONCERN ? concerns : technologies).contains(addition.label());
    }
}
