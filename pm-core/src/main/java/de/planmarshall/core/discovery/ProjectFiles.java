/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeSet;

import de.planmarshall.core.kit.FileAttributor;
import de.planmarshall.core.kit.KitVocabulary;

/**
 * Collects the files of a project that a technology of the vocabulary claims by a glob, while the crawl walks the tree
 * for its descriptors (PM-SKILL-6): the input of the project's detected kit.
 * <p>
 * The walk decides what is read; the collector keeps a file only when the attribution names a technology for it, and per
 * technology at most {@link #MAX_PER_TECHNOLOGY} files, the nearest to the root first. The bound is per technology,
 * because a bound over all files would let one technology's files hide another's. The crawl knows no path claim of a
 * module, so files such a claim takes later count towards the bound.
 */
final class ProjectFiles {

    /** The largest number of files kept for one technology. */
    static final int MAX_PER_TECHNOLOGY = 256;

    /** The order of the files: the nearer to the root the earlier, then by path. */
    private static final Comparator<String> NEAREST_FIRST = Comparator
            .<String>comparingLong(path -> path.chars().filter(character -> character == '/').count())
            .thenComparing(Comparator.naturalOrder());

    private final FileAttributor attributor;
    private final Map<String, TreeSet<String>> files = new HashMap<>();

    /** @param vocabulary the vocabulary whose technologies claim files by their globs */
    ProjectFiles(KitVocabulary vocabulary) {
        attributor = new FileAttributor(Objects.requireNonNull(vocabulary, "vocabulary"), List.of());
    }

    /**
     * @param path the path of a file of the project, relative to its root; one no technology claims is not kept
     */
    void add(String path) {
        attributor.attribute(path).technologyValue().ifPresent(technology -> {
            var kept = files.computeIfAbsent(technology, _ -> new TreeSet<>(NEAREST_FIRST));
            kept.add(path);
            if (kept.size() > MAX_PER_TECHNOLOGY) {
                kept.pollLast();
            }
        });
    }

    /** @return the kept files, the nearest to the root first */
    List<String> values() {
        return files.values().stream().flatMap(TreeSet::stream).sorted(NEAREST_FIRST).toList();
    }
}
