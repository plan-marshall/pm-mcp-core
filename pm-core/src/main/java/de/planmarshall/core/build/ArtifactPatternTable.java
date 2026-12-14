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

import java.util.List;
import lombok.experimental.UtilityClass;

/**
 * The compiled artifact pattern table of the gate's untracked side state (Job Runtime § Gate Honesty Verification, item
 * 5): the directory names of build output, dependency caches and tool caches, which a whole-tree gate may rest on without
 * the branch carrying them.
 * <p>
 * A path matches when one of its segments equals an entry, so a file below {@code target/} matches {@code target} and a
 * collapsed ignored directory ({@code target/}) matches it too. The table is deliberately narrow: an entry that would
 * hide a file a worker created defeats the check, so {@code tmp}, {@code out}, {@code bin}, {@code logs} and
 * {@code coverage} are not entries until a family owns them (ADR {@code core-build/019}). Every entry is pinned by a test
 * that derives its cases from {@link #entries()}, so a new entry cannot be added silently.
 *
 * @since 0.1
 */
@UtilityClass
public class ArtifactPatternTable {

    /**
     * The directory names of the known build output, dependency caches and tool caches, one per family the package's
     * parsers serve.
     */
    private static final List<String> ENTRIES = List.of(
            "target", "build", "dist", ".gradle", "node_modules", "__pycache__", ".pytest_cache", ".mypy_cache",
            ".ruff_cache");

    /**
     * @return the table's directory names, in the table's order
     */
    public static List<String> entries() {
        return ENTRIES;
    }

    /**
     * Decides whether an ignored path matches a table entry.
     *
     * @param path the repository-relative ignored path; a collapsed directory may carry a trailing separator
     * @return whether one of the path's segments equals a table entry
     */
    public static boolean matches(String path) {
        for (String segment : path.split("/")) {
            if (ENTRIES.contains(segment)) {
                return true;
            }
        }
        return false;
    }
}
