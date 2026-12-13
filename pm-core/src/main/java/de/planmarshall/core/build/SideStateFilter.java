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
     * A null element is no path and is dropped like a blank one, and a path longer than the schema's
     * {@link GateFacts.SideState#MAX_PATH} characters is cut at that bound — the schema's own {@code maxLength} unit and
     * the record's check — never splitting a surrogate pair: a deep tree is a legal ignored path, and this filter must
     * record it rather than fail the gate on it.
     *
     * @param ignoredPaths the repository-relative ignored paths the {@link IgnoredPathSource} returned
     * @return the recorded side state, at most {@value GateFacts.SideState#MAX_PATHS} paths with the total count
     * @throws NullPointerException if the listing is null
     */
    public static GateFacts.SideState filter(List<String> ignoredPaths) {
        Objects.requireNonNull(ignoredPaths, "ignoredPaths");
        var kept = new LinkedHashSet<String>();
        for (String path : ignoredPaths) {
            if (path == null) {
                continue;
            }
            String normalized = cut(normalize(path));
            if (normalized.isEmpty() || underMarshall(normalized) || ArtifactPatternTable.matches(normalized)) {
                continue;
            }
            kept.add(normalized);
        }
        List<String> paths = kept.stream().limit(GateFacts.SideState.MAX_PATHS).toList();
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
        String normalized = path.strip();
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
