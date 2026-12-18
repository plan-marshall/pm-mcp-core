/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.List;
import java.util.Objects;

/**
 * The refusal of an identity mark whose letters pair is already in use among the active projects of the machine or
 * among the active epics of the project (Provenance item 5): the refusal names the holder of the pair and the free
 * alternatives, for example {@code "pm-mcp-core uses CR. Free pairs: CI, CN, C2."}. The restore act of an archived
 * project and the enrolment of a released project use this same refusal.
 *
 * @param owner     the id of the active project (or the title of the active epic) that holds the pair
 * @param letters   the requested pair that is in use
 * @param freePairs the free alternatives, in the collision order of the proposal rule; at most three
 * @since 0.1
 */
public record IdentityMarkRefusal(String owner, String letters, List<String> freePairs) {

    /** The refusal code of a pair that is in use. */
    public static final String REASON = "identity_mark_in_use";

    /**
     * @throws NullPointerException if the owner, the letters or the list are {@code null}, or an entry is {@code null}
     */
    public IdentityMarkRefusal {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(letters, "letters");
        freePairs = List.copyOf(Objects.requireNonNull(freePairs, "free_pairs"));
    }

    /** @return the refusal code, {@value #REASON} */
    public String reason() {
        return REASON;
    }

    /** @return the refusal sentence naming the holder, its pair and the free alternatives */
    public String message() {
        return "%s uses %s. Free pairs: %s.".formatted(owner, letters, String.join(", ", freePairs));
    }
}
