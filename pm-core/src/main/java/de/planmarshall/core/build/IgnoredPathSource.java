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

import java.io.IOException;
import java.util.List;

/**
 * The seam the gate reads the ignored paths of a worktree through (Job Runtime § Gate Honesty Verification, item 5).
 * <p>
 * The implementation is the git contract's {@code git.status} operation with its ignored set (PLAN-PV-01). The contract
 * reports the ignored directory collapsed as one path in both variants; the native variant's reader is {@code
 * WorktreeStatusReader} of {@code provider-git}, and the CLI variant's call and the differential test are owed to {@code
 * plan-marshall/plan-marshall-mcp}. The listing is repository-relative, so a consumer never has to resolve a worktree
 * path itself: the discovery crawl rebases the listing to a nested project root and drops paths outside it. The
 * production factories {@code of} and {@code unreadable} were removed, a compile-level change for the assembly's
 * adapter (R24); {@link #ignoredPaths()} declares {@code IOException}, and the crawl records a diagnostic and walks
 * every path for an I/O failure, an unchecked exception or a {@code null} result. This package composes no {@code git}
 * command and starts no process: {@link SideStateFilter} is a pure function of whatever the seam returns, and a test
 * supplies values.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface IgnoredPathSource {

    /**
     * Lists the ignored paths of the worktree the source is bound to.
     *
     * @return the repository-relative ignored paths, a collapsed directory with a trailing separator, in the source's
     *         own order
     * @throws IOException if the ignored paths cannot be read
     */
    List<String> ignoredPaths() throws IOException;
}
