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
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.IdentityColour;
import de.planmarshall.core.store.ProjectMark;

/**
 * The proposal of a project's identity mark (Provenance item 4): two letters by the rule of {@link IdentityLetters}
 * over the id and the other active projects, and the least-used identity colour among the active projects of the
 * machine, a tie broken by the declaration order of {@link IdentityColour}. The proposal is a read the form calls
 * before the operator confirms or changes it; it names no glyph.
 *
 * @since 0.1
 */
@UtilityClass
public class ProjectMarkProposal {

    /**
     * @param projectId       the project id to propose the letters for
     * @param activeProjects  the active projects other than the one proposed
     * @param coloursInUse    the colours of the active projects of the machine, one entry per project carrying one
     * @return the proposed mark
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static ProjectMark propose(String projectId, List<ActiveIdentity> activeProjects,
            Collection<IdentityColour> coloursInUse) {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(activeProjects, "activeProjects");
        Objects.requireNonNull(coloursInUse, "coloursInUse");
        var otherIds = new ArrayList<String>();
        var taken = new HashSet<String>();
        for (var active : activeProjects) {
            Objects.requireNonNull(active, "activeProjects element");
            otherIds.add(active.id());
            if (active.letters() != null) {
                taken.add(active.letters());
            }
        }
        var letters = IdentityLetters.propose(projectId, otherIds, taken);
        return new ProjectMark(letters, leastUsed(coloursInUse), null);
    }

    /**
     * @param coloursInUse the colours of the active projects of the machine
     * @return the least-used colour; the first in the declaration order on a tie
     * @throws NullPointerException if the collection or an element is {@code null}
     */
    public static IdentityColour leastUsed(Collection<IdentityColour> coloursInUse) {
        var counts = new EnumMap<IdentityColour, Integer>(IdentityColour.class);
        for (var colour : IdentityColour.values()) {
            counts.put(colour, 0);
        }
        for (var colour : Objects.requireNonNull(coloursInUse, "coloursInUse")) {
            counts.merge(Objects.requireNonNull(colour, "coloursInUse element"), 1, Integer::sum);
        }
        var least = IdentityColour.INDIGO;
        for (var colour : IdentityColour.values()) {
            if (counts.get(colour) < counts.get(least)) {
                least = colour;
            }
        }
        return least;
    }
}
