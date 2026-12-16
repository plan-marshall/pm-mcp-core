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

/**
 * The seam through which the tier-0 file inventory receives the file listing (Domain Extensions § Architecture Query
 * Resources, {@code pm://architecture/files}): a value of the tracked and ignored repository-relative paths, supplied
 * by the assembly (the working-tree listing is the git contract operation of {@code pm-provider-git}, owed to
 * {@code plan-marshall-mcp}). No class of {@code core.discovery} reads the working tree's git state itself.
 * <p>
 * {@code complete} states whether the listing examined the whole working tree; an incomplete listing makes every zero
 * category count {@code indeterminate} instead of an honest zero.
 *
 * @param tracked  the repository-relative paths of the tracked files
 * @param ignored  the repository-relative paths of the git-ignored files
 * @param complete whether the listing examined the whole working tree
 * @since 0.1
 */
public record FileInventorySource(Set<String> tracked, Set<String> ignored, boolean complete) {

    /**
     * @throws NullPointerException if the tracked or the ignored set is {@code null}
     */
    public FileInventorySource {
        tracked = Set.copyOf(Objects.requireNonNull(tracked, "tracked"));
        ignored = Set.copyOf(Objects.requireNonNull(ignored, "ignored"));
    }

    /**
     * @param tracked the tracked paths of a complete listing
     * @param ignored the ignored paths of a complete listing
     * @return the complete listing of the two sets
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
}
