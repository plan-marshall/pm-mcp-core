/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.selfreview;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * What a detector found at the base, each occurrence of it standing for one at the head: where the head says the same
 * once more, the change wrote one of the places. Which one is not known, and the last is reported.
 *
 * @param <T> what a detector finds, comparable between the two sides and with its path
 * @since 0.1
 */
public final class BaseOccurrences<T> {

    private final Map<T, Integer> left = new HashMap<>();

    /**
     * @param found every occurrence at the base
     */
    public BaseOccurrences(Collection<T> found) {
        found.forEach(each -> left.merge(each, 1, Integer::sum));
    }

    /**
     * Takes one occurrence of the base for one of the head.
     *
     * @param paths the paths the file could have had at the base
     * @param at    what was found, with the path it is given
     * @return whether the base still had one
     */
    public boolean take(Collection<String> paths, Function<String, T> at) {
        for (var path : paths) {
            var known = at.apply(path);
            if (left.getOrDefault(known, 0) > 0) {
                left.merge(known, -1, Integer::sum);
                return true;
            }
        }
        return false;
    }
}
