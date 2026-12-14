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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * The pure filter that turns the ignored paths of a worktree into a gate's {@code side_state} (Job Runtime § Gate Honesty
 * Verification, item 5).
 * <p>
 * A path that matches an entry of the compiled {@link ArtifactPatternTable}, lies under the runtime's own store
 * {@code .marshall/} or is blank names no side state and is dropped. The remainder is recorded in the listing's order,
 * de-duplicated, at most {@link GateFacts.SideState#MAX_PATHS} paths with the total count: the bound is the fixed
 * compiled constant of Timeouts &amp; Budgets, so a dependency cache with ten thousand files costs one entry, and a
 * listing longer than the bound still reports its total. The record blocks nothing, changes no {@link GateCoverage} and is
 * never rendered to the model.
 *
 * @since 0.1
 */
@UtilityClass
public class SideStateFilter {

    /** The runtime's own store below a project root; an ignored path under it is no side state of the plan. */
    private static final String MARSHALL = ".marshall";

    /**
     * Builds the side state of a worktree's ignored listing.
     * <p>
     * A null or blank element names no path and is dropped. The exclusions are decided on the complete path, so a
     * truncation can never turn a kept path into a build-output lookalike or merge two distinct paths; the deduplication
     * and the total count use the complete paths too. Only the recorded value is cut at the schema's
     * {@link GateFacts.SideState#MAX_PATH} characters — the schema's own {@code maxLength} unit and the record's check —
     * never splitting a surrogate pair, and the whitespace inside a non-blank name is preserved, because a git path may
     * begin with a space.
     *
     * @param ignoredPaths the repository-relative ignored paths the {@link IgnoredPathSource} returned
     * @return the recorded side state, at most {@value GateFacts.SideState#MAX_PATHS} paths with the total count
     * @throws NullPointerException if the listing is null
     */
    public static GateFacts.SideState filter(List<String> ignoredPaths) {
        Objects.requireNonNull(ignoredPaths, "ignoredPaths");
        var kept = new LinkedHashSet<String>();
        for (String path : ignoredPaths) {
            if (path == null || path.isBlank()) {
                continue;
            }
            String normalized = normalize(path);
            if (!normalized.isBlank() && !underMarshall(normalized)
                    && !ArtifactPatternTable.matches(normalized)) {
                kept.add(normalized);
            }
        }
        List<String> paths = kept.stream().limit(GateFacts.SideState.MAX_PATHS).map(SideStateFilter::cut).toList();
        return new GateFacts.SideState(paths, kept.size());
    }

    private static String cut(String path) {
        if (path.length() <= GateFacts.SideState.MAX_PATH) {
            return path;
        }
        int end = GateFacts.SideState.MAX_PATH;
        if (Character.isHighSurrogate(path.charAt(end - 1)) && Character.isLowSurrogate(path.charAt(end))) {
            end--;
        }
        return path.substring(0, end);
    }

    private static String normalize(String path) {
        String normalized = path;
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private static boolean underMarshall(String path) {
        return MARSHALL.equals(path) || path.startsWith(MARSHALL + "/");
    }
}
