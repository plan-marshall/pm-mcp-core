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

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import de.planmarshall.workflow.sanity.SurfacerSelection;

/**
 * What the detectors of a round read: the realized footprint, and files the change did not touch that a statement or a
 * call of the footprint can reach.
 *
 * @param footprint the files of the realized footprint
 * @param context   files outside the footprint; a detector may name one as the place of a candidate, and none of them
 *                  counts as a file of the change
 * @since 0.1
 */
public record ReviewSurface(List<ChangedContent> footprint, List<ChangedContent> context) {

    /**
     * Copies the lists.
     *
     * @throws NullPointerException     if a list or an element is {@code null}
     * @throws IllegalArgumentException if a path is handed twice
     */
    public ReviewSurface {
        footprint = List.copyOf(Objects.requireNonNull(footprint, "footprint"));
        context = List.copyOf(Objects.requireNonNull(context, "context"));
        var paths = new HashSet<String>();
        Stream.concat(footprint.stream(), context.stream()).map(ChangedContent::path).forEach(path -> {
            if (!paths.add(path)) {
                throw new IllegalArgumentException("a surface holds a path once: " + path);
            }
        });
    }

    /**
     * @param footprint the files of the realized footprint
     * @return a surface without a file outside the footprint
     */
    public static ReviewSurface of(List<ChangedContent> footprint) {
        return new ReviewSurface(footprint, List.of());
    }

    /** @return the files of the footprint, then those outside it */
    public List<ChangedContent> files() {
        return Stream.concat(footprint.stream(), context.stream()).toList();
    }

    /**
     * @param contentClass a content class
     * @return the files of that class, the footprint first
     */
    public List<ChangedContent> files(String contentClass) {
        return files().stream().filter(file -> file.contentClass().equals(contentClass)).toList();
    }

    /** @return the paths of the footprint, in its order */
    public List<String> footprintPaths() {
        return footprint.stream().map(ChangedContent::path).toList();
    }

    /**
     * @param path the path of a file of the footprint
     * @return the paths a mismatch in it can have stood at before: its own, and for a file the change added those of
     *         the files of its content class the change deleted, because a move is a deletion and an addition
     */
    public List<String> earlierPaths(String path) {
        var added = footprint.stream().anyMatch(file -> file.path().equals(path) && file.base() == null);
        var contentClass = SurfacerSelection.contentClassOf(path);
        return Stream.concat(Stream.of(path), footprint.stream()
                .filter(file -> added && file.head() == null && file.contentClass().equals(contentClass))
                .map(ChangedContent::path)).toList();
    }
}
