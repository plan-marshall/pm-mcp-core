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
import java.util.Optional;
import java.util.Set;

/**
 * The closed dispositions of a {@code tools.idioms} member (Harness Profiles § Normative Harness Profile JSON Schema,
 * {@code tools.idioms}). The validator's accepted names and the renderer's dispatch both read this one definition, so
 * they cannot drift: a disposition the validator admits always reaches a renderer branch.
 *
 * @since 0.1
 */
public enum IdiomDisposition {

    /** Renders the member's replacement in place of the span's canonical text. */
    REWRITE("rewrite"),
    /** Renders the span's canonical text as it stands. */
    PRESERVE("preserve"),
    /** Renders nothing. */
    OMIT("omit");

    private final String wireName;

    IdiomDisposition(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the disposition in a representation */
    public String wireName() {
        return wireName;
    }

    /** @return the wire names of every disposition, in declaration order */
    public static Set<String> wireNames() {
        var names = new LinkedHashSet<String>();
        for (var disposition : values()) {
            names.add(disposition.wireName);
        }
        return Collections.unmodifiableSet(names);
    }

    /**
     * @param wireName a disposition name in a representation
     * @return the disposition, or empty for a name outside the set
     */
    public static Optional<IdiomDisposition> of(String wireName) {
        for (var disposition : values()) {
            if (disposition.wireName.equals(wireName)) {
                return Optional.of(disposition);
            }
        }
        return Optional.empty();
    }
}
