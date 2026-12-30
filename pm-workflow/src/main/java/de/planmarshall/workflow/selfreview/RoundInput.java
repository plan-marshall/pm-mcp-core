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

import java.util.List;
import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.Diagnostic;

/**
 * What a round of the self-review reads, as values: the caller read the repository, the stores and the build logs.
 *
 * @param scope           what the round covers
 * @param surface         the realized footprint with its content at the plan's base and at the head, and the files
 *                        outside it a statement can lie in
 * @param detectedDomains the domains detected over the realized footprint, never the ones the plan recorded
 * @param targetClass     the defect class the outline says the plan removes; {@code null} when it names none
 * @param diagnostics     the diagnostics the plan's own build, validator and gate runs emitted
 * @param worktree        the absolute path of the worktree the diagnostics name their files in
 * @param sinceAnchor     the files that changed since the last reviewed round, with their content at its head as the
 *                        base; empty for a full round
 * @param versions        the texts the steps and tasks of the plan left behind, in the order they were written; they
 *                        also tell a file the plan put back to the base from one that came with a merge
 * @since 0.1
 */
@Builder
public record RoundInput(RoundScope.Reviewable scope, ReviewSurface surface, Set<String> detectedDomains,
@Nullable String targetClass, List<Diagnostic> diagnostics, String worktree, List<ChangedContent> sinceAnchor,
List<FileVersion> versions) {

    /**
     * The text of a file after one step or task changed it.
     *
     * @param path   the path the file had then, also when a later change moved it
     * @param writer the id of the step or task
     * @param text   the content the change left; {@code null} when it deleted the file
     * @since 0.1
     */
    public record FileVersion(String path, String writer, @Nullable String text) {

        /** @throws NullPointerException if the path or the writer is {@code null} */
        public FileVersion {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(writer, "writer");
        }
    }

    /**
     * Copies the collections.
     *
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if a file of the footprint changed since the anchor and its two texts are not
     *                                  handed, so that the symbols it changed could not be told
     */
    public RoundInput {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(surface, "surface");
        Objects.requireNonNull(worktree, "worktree");
        detectedDomains = Set.copyOf(Objects.requireNonNull(detectedDomains, "detectedDomains"));
        diagnostics = List.copyOf(Objects.requireNonNull(diagnostics, "diagnostics"));
        sinceAnchor = List.copyOf(Objects.requireNonNull(sinceAnchor, "sinceAnchor"));
        versions = List.copyOf(Objects.requireNonNull(versions, "versions"));
        if (scope instanceof RoundScope.Delta(_, var changed)) {
            var handed = sinceAnchor.stream().map(ChangedContent::path).toList();
            var footprint = surface.footprintPaths();
            for (var file : changed) {
                if (!file.binary() && footprint.contains(file.path()) && !handed.contains(file.path())) {
                    throw new IllegalArgumentException("a delta round needs both texts of " + file.path());
                }
            }
        }
    }
}
