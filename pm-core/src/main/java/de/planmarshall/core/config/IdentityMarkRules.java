/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.IdentityMarkRefusal;

/**
 * The refusal rule of identity marks (Provenance item 5): the letters pairs are unique among the active projects of the
 * machine and among the active epics of one project; the colour and the glyph need not be unique. A pair in use is
 * refused with the holder and the free alternatives, and every act that sets or restores a mark uses this one rule,
 * so the restore of an archived project is refused alike.
 *
 * @since 0.1
 */
@UtilityClass
public class IdentityMarkRules {

    /**
     * @param targetId          the id or title the requested pair was proposed for, whose free alternatives are named
     * @param requestedLetters  the requested letters pair
     * @param activeIdentities  the active projects (or the active epics of the project) other than the one being set
     * @return the refusal with the holder and the free alternatives, or empty when the pair is free
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static Optional<IdentityMarkRefusal> pairInUse(String targetId, String requestedLetters,
            List<ActiveIdentity> activeIdentities) {
        Objects.requireNonNull(targetId, "targetId");
        Objects.requireNonNull(requestedLetters, "requestedLetters");
        Objects.requireNonNull(activeIdentities, "activeIdentities");
        var otherIds = new ArrayList<String>();
        var taken = new HashSet<String>();
        String owner = null;
        for (var active : activeIdentities) {
            Objects.requireNonNull(active, "activeIdentities element");
            otherIds.add(active.id());
            if (active.letters() != null) {
                taken.add(active.letters());
                if (owner == null && requestedLetters.equals(active.letters())) {
                    owner = active.id();
                }
            }
        }
        if (owner == null) {
            return Optional.empty();
        }
        var free = IdentityLetters.freePairs(targetId, otherIds, taken, 3);
        return Optional.of(new IdentityMarkRefusal(owner, requestedLetters, free));
    }
}
