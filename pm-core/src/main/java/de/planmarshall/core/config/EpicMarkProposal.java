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

import de.planmarshall.core.store.EpicColour;
import de.planmarshall.core.store.EpicMark;

/**
 * The proposal of an epic's identity mark (Provenance item 4): the first of the six tones of the project's hue that no
 * active epic of the project uses, the tones repeating from the seventh active epic, and the two letters by the rule
 * of {@link IdentityLetters} over the epic's title and the active epics of the project. The proposal is a read the
 * form calls before the operator confirms or changes it; the operator may also choose any hue name or another tone.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicMarkProposal {

    /**
     * @param epicTitle      the epic's title the letters are proposed for
     * @param activeEpics    the active epics of the project other than the one proposed
     * @param coloursInUse   the colours of the active epics of the project, one entry per active epic carrying one
     * @return the proposed epic mark
     * @throws NullPointerException if an argument or an element is {@code null}
     */
    public static EpicMark propose(String epicTitle, List<ActiveIdentity> activeEpics,
            Collection<EpicColour> coloursInUse) {
        Objects.requireNonNull(epicTitle, "epicTitle");
        Objects.requireNonNull(activeEpics, "activeEpics");
        Objects.requireNonNull(coloursInUse, "coloursInUse");
        var otherIds = new ArrayList<String>();
        var taken = new HashSet<String>();
        for (var active : activeEpics) {
            Objects.requireNonNull(active, "activeEpics element");
            otherIds.add(active.id());
            if (active.letters() != null) {
                taken.add(active.letters());
            }
        }
        var letters = IdentityLetters.propose(epicTitle, otherIds, taken);
        return new EpicMark(letters, tone(coloursInUse));
    }

    /**
     * @param coloursInUse the colours of the active epics of the project; hue colours do not take a tone
     * @return the first tone no active epic uses, or the least-used tone on a tie from the seventh active epic
     * @throws NullPointerException if the collection or an element is {@code null}
     */
    public static EpicColour tone(Collection<EpicColour> coloursInUse) {
        var counts = new EnumMap<EpicColour, Integer>(EpicColour.class);
        for (var tone : EpicColour.tones()) {
            counts.put(tone, 0);
        }
        for (var colour : Objects.requireNonNull(coloursInUse, "coloursInUse")) {
            var value = Objects.requireNonNull(colour, "coloursInUse element");
            if (value.isTone()) {
                counts.merge(value, 1, Integer::sum);
            }
        }
        var least = EpicColour.tones().getFirst();
        for (var tone : EpicColour.tones()) {
            if (counts.get(tone) < counts.get(least)) {
                least = tone;
            }
        }
        return least;
    }
}
