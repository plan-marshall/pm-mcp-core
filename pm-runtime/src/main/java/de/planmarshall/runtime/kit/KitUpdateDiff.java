/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * How the content of an item at a new pin differs from the recorded one (PM-SKILL-6), by the digest of each file; for a
 * server the one entry is its tool list. A file that moved is one removed and one added.
 *
 * @param added   the files only the new pin has, in the order of their paths
 * @param removed the files only the recorded pin has, in the order of their paths
 * @param changed the files whose digest differs, in the order of their paths
 * @since 0.1
 */
public record KitUpdateDiff(Set<String> added, Set<String> removed, Set<String> changed) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public KitUpdateDiff {
        added = ordered(Objects.requireNonNull(added, "added"));
        removed = ordered(Objects.requireNonNull(removed, "removed"));
        changed = ordered(Objects.requireNonNull(changed, "changed"));
    }

    private static Set<String> ordered(Set<String> files) {
        return Collections.unmodifiableSet(new TreeSet<>(files));
    }

    /**
     * @param recorded the recorded digest per file
     * @param offered  the digest per file at the new pin
     * @return the difference
     */
    public static KitUpdateDiff between(Map<String, String> recorded, Map<String, String> offered) {
        var added = new TreeSet<>(offered.keySet());
        added.removeAll(recorded.keySet());
        var removed = new TreeSet<>(recorded.keySet());
        removed.removeAll(offered.keySet());
        var changed = new TreeSet<>(recorded.keySet());
        changed.retainAll(offered.keySet());
        changed.removeIf(file -> recorded.get(file).equals(offered.get(file)));
        return new KitUpdateDiff(added, removed, changed);
    }

    /** @return whether every file is the recorded one */
    public boolean isEmpty() {
        return added.isEmpty() && removed.isEmpty() && changed.isEmpty();
    }
}
