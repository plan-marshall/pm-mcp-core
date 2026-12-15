/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Seam supplying changed 1-based line numbers per repository-relative file path (e.g. derived from git diff hunks) to
 * join against {@link CoverageLineRecords} in {@link UncoveredChanges}.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ChangedLineSet {

    /**
     * @return changed 1-based line numbers keyed by repository-relative file path
     */
    Map<String, NavigableSet<Integer>> changedLinesByFile();

    /** @return an empty changed-line set */
    static ChangedLineSet empty() {
        return Collections::emptyMap;
    }

    /**
     * Wraps a map of path to 1-based line numbers into an immutable, path-normalized {@link ChangedLineSet}.
     *
     * @param raw map of file path to changed 1-based line numbers
     * @return immutable changed-line set
     */
    static ChangedLineSet of(Map<String, ? extends Collection<Integer>> raw) {
        Objects.requireNonNull(raw, "raw");
        var normalized = new TreeMap<String, NavigableSet<Integer>>();
        raw.forEach((path, lines) -> {
            Objects.requireNonNull(lines, "lines");
            String key = CoverageLineRecords.normalizePath(path);
            var set = new TreeSet<Integer>();
            for (Integer line : lines) {
                Objects.requireNonNull(line, "line");
                if (line < 1) {
                    throw new IllegalArgumentException("Changed line number must be >= 1: " + line);
                }
                set.add(line);
            }
            normalized.merge(key, set, (left, right) -> {
                var merged = new TreeSet<>(left);
                merged.addAll(right);
                return Collections.unmodifiableNavigableSet(merged);
            });
            normalized.computeIfPresent(key, (_, v) -> Collections.unmodifiableNavigableSet(v));
        });
        var snapshot = Collections.unmodifiableMap(normalized);
        return () -> snapshot;
    }
}
