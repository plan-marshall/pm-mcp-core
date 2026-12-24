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

import java.util.Collection;
import java.util.List;
import java.util.TreeSet;


import lombok.experimental.UtilityClass;

/**
 * Finds the module ids a text names (PM-TOOL-3): an id counts where it stands as a whole word or as a segment of a
 * path, so {@code pm-core} is named by {@code pm-core/src/main} and by {@code `pm-core`}, never by
 * {@code pm-core-extra}. The ids are compared as text; no pattern is built from them.
 *
 * @since 0.1
 */
@UtilityClass
class ModuleMentions {

    /**
     * @param text      a text
     * @param moduleIds the module ids the project's discovery knows
     * @return the ids the text names, ordered and without duplicates
     */
    static List<String> in(String text, Collection<String> moduleIds) {
        var named = new TreeSet<String>();
        for (var moduleId : moduleIds) {
            if (!moduleId.isEmpty() && names(text, moduleId)) {
                named.add(moduleId);
            }
        }
        return List.copyOf(named);
    }

    private static boolean names(String text, String moduleId) {
        var from = 0;
        while (true) {
            var at = text.indexOf(moduleId, from);
            if (at < 0) {
                return false;
            }
            var end = at + moduleId.length();
            if ((at == 0 || !partOfName(text.charAt(at - 1))) && (end == text.length() || !partOfName(text.charAt(end)))) {
                return true;
            }
            from = at + 1;
        }
    }

    private static boolean partOfName(char character) {
        return Character.isLetterOrDigit(character) || character == '-' || character == '_';
    }
}
