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

/**
 * The seam the gate reads the ignored paths of a worktree through (Job Runtime § Gate Honesty Verification, item 5).
 * <p>
 * The implementation is the git contract's {@code git.status} operation with its ignored set (PLAN-PV-01): the CLI
 * variant runs {@code git status --porcelain --ignored} and the native variant reads the same status with JGit, and both
 * report an ignored directory collapsed as one path. The listing is repository-relative, so a consumer never has to
 * resolve a worktree path itself. This package composes no {@code git} command and starts no process: {@link
 * SideStateFilter} is a pure function of whatever the seam returns, and a test supplies values.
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
     */
    List<String> ignoredPaths();
}
