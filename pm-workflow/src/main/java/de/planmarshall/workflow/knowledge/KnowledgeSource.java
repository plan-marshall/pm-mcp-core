/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.knowledge;

import java.util.List;
import java.util.Objects;


import org.jspecify.annotations.Nullable;

import de.planmarshall.workflow.knowledge.KnowledgeAnswer.NotSearched;

/**
 * One source of the knowledge index: it lists its units with a stamp that changes when a unit changes, and reads one
 * unit into the records of the index. The index reads a unit only when its stamp differs from the one it kept, so
 * listing has to be cheap and must open no content.
 *
 * @since 0.1
 */
interface KnowledgeSource {

    /** @return the kind of the records this source reads */
    KnowledgeKind kind();

    /** @return the units of the source as they are now, and what of the source cannot be listed */
    Listing list();

    /**
     * @param unit    a unit of the listing
     * @param listing the listing the unit comes from
     * @return what the unit holds
     */
    Reading read(Unit unit, Listing listing);

    /**
     * One unit of a source: a lesson file, an ADR file, the decision logs of the project.
     *
     * @param key   the key of the unit within its source
     * @param stamp a value that differs whenever the unit changed; {@code null} when the source cannot tell, so that
     *              the unit is read on every listing
     * @since 0.1
     */
    record Unit(String key, @Nullable String stamp) {

        public Unit {
            Objects.requireNonNull(key, "key");
        }
    }

    /**
     * What a source lists.
     *
     * @param units       the units, in a stable order
     * @param notSearched what of the source could not be listed
     * @since 0.1
     */
    record Listing(List<Unit> units, List<NotSearched> notSearched) {

        public Listing {
            units = List.copyOf(Objects.requireNonNull(units, "units"));
            notSearched = List.copyOf(Objects.requireNonNull(notSearched, "notSearched"));
        }
    }

    /**
     * What one unit holds.
     *
     * @param entries     the records that were read
     * @param notSearched what of the unit was not read, or read only in part; {@code partial} states a damage in the
     *                    content the stamp stands for, so such a reading is kept, and every other cause has the unit
     *                    read again by the next query
     * @param sources     the number of sources the unit read: files or logs
     * @since 0.1
     */
    record Reading(List<KnowledgeEntry> entries, List<NotSearched> notSearched, int sources) {

        public Reading {
            entries = List.copyOf(Objects.requireNonNull(entries, "entries"));
            notSearched = List.copyOf(Objects.requireNonNull(notSearched, "notSearched"));
        }
    }
}
