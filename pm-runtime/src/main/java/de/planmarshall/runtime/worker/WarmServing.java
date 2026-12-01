/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.util.Collection;
import java.util.regex.Pattern;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.role.corpus.ImportedItem;

/**
 * The contamination rule of a warm grading run (Model Work § Grading; ADR {@code core-role/004}): one supervised worker
 * takes the items of a form in order, and two items whose {@code contamination} notes name each other never share a
 * worker.
 * <p>
 * The note is literal text copied from the corpus row, and it names an item by its id at an id boundary: {@code
 * review/own} never matches inside {@code review/own-two}, so a prefix id of another item is never taken for a name. An
 * item may join the group of the running worker only when none of the items already served carries a note naming it and
 * its own note names none of them; otherwise the worker's group is closed and the item opens a new one. A fresh form
 * needs no rule: every fresh item runs in its own worker.
 *
 * @since 0.1
 */
@UtilityClass
class WarmServing {

    /** The characters an item id is made of, as `ImportedItem.ID_PATTERN` declares them; a name ends where an id ends. */
    private static final String ID_CHARACTERS = "a-z0-9/-";

    /**
     * @param contamination the contamination note of the candidate item
     * @param servedIds     the ids of the items already served by the running worker
     * @return {@code true} when the candidate may share the running worker
     */
    static boolean mayShare(@Nullable String contamination, Collection<String> servedIds) {
        if (contamination == null) {
            return true;
        }
        for (var id : servedIds) {
            if (names(contamination, id)) {
                return false;
            }
        }
        return true;
    }

    /**
     * @param served the items already served by the running worker
     * @param item   the candidate item
     * @return {@code true} when one of the served items' notes names the candidate, so the two never share a worker
     */
    static boolean names(Collection<ImportedItem> served, ImportedItem item) {
        for (var other : served) {
            if (names(other.contamination(), item.id())) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param note the note; {@code null} names nothing
     * @param id   the item id the note may name
     * @return whether the note names that id at an id boundary
     */
    private static boolean names(@Nullable String note, String id) {
        if (note == null) {
            return false;
        }
        var pattern = "(?<![" + ID_CHARACTERS + "])" + Pattern.quote(id) + "(?![" + ID_CHARACTERS + "])";
        return Pattern.compile(pattern).matcher(note).find();
    }
}
