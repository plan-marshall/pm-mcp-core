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

import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The seam through which the tier-0 file inventory receives the file listing (Domain Extensions § Architecture Query
 * Resources, {@code pm://architecture/files}): a value of the tracked and ignored paths, relative to the project root,
 * and the exclusions the producer measured, supplied by the assembly (the working-tree listing is the git contract
 * operation of {@code pm-provider-git}, owed to {@code plan-marshall-mcp}). No class of {@code core.discovery} reads
 * the working tree's git state itself. The paths have the base the module paths have: where the project root lies
 * below the repository's root, the producer hands them over relative to the project root, because the queries hold
 * no repository root to rebase them from.
 * <p>
 * {@code complete} states whether the listing examined the whole working tree; an incomplete listing makes every zero
 * category count {@code indeterminate} instead of an honest zero. The binary, size-capped and unreadable exclusion
 * counts are measured by the producer: a {@code null} count means the producer did not measure that reason and the
 * coverage omits it rather than reporting an unmeasured {@code 0}.
 *
 * @param tracked             the paths of the tracked files, relative to the project root
 * @param ignored             the paths of the git-ignored files, relative to the project root
 * @param complete            whether the listing examined the whole working tree
 * @param binaryExcluded      the number of binary files the producer excluded, or {@code null} when not measured
 * @param sizeCappedExcluded  the number of size-capped files the producer excluded, or {@code null} when not measured
 * @param unreadableExcluded  the number of unreadable paths the producer excluded, or {@code null} when not measured
 * @since 0.1
 */
@Builder
public record FileInventorySource(Set<String> tracked, Set<String> ignored, boolean complete,
@Nullable Integer binaryExcluded, @Nullable Integer sizeCappedExcluded, @Nullable Integer unreadableExcluded) {

    /**
     * @throws NullPointerException     if the tracked or the ignored set is {@code null}
     * @throws IllegalArgumentException if a measured exclusion count is negative
     */
    public FileInventorySource {
        tracked = Set.copyOf(Objects.requireNonNull(tracked, "tracked"));
        ignored = Set.copyOf(Objects.requireNonNull(ignored, "ignored"));
        validateNonNegative(binaryExcluded, "binaryExcluded");
        validateNonNegative(sizeCappedExcluded, "sizeCappedExcluded");
        validateNonNegative(unreadableExcluded, "unreadableExcluded");
    }

    /**
     * A source whose binary, size-capped and unreadable exclusions were not measured.
     *
     * @param tracked  the tracked paths
     * @param ignored  the ignored paths
     * @param complete whether the listing examined the whole working tree
     */
    public FileInventorySource(Set<String> tracked, Set<String> ignored, boolean complete) {
        this(tracked, ignored, complete, null, null, null);
    }

    /**
     * @param tracked the tracked paths of a complete listing
     * @param ignored the ignored paths of a complete listing
     * @return the complete listing of the two sets, with the other exclusions unmeasured
     */
    public static FileInventorySource of(Set<String> tracked, Set<String> ignored) {
        return new FileInventorySource(tracked, ignored, true);
    }

    /**
     * @return the tracked paths in path order
     */
    public Set<String> sortedTracked() {
        return Collections.unmodifiableSet(new TreeSet<>(tracked));
    }

    private static void validateNonNegative(@Nullable Integer count, String name) {
        if (count != null && count < 0) {
            throw new IllegalArgumentException("An exclusion count is not negative: " + name);
        }
    }
}
