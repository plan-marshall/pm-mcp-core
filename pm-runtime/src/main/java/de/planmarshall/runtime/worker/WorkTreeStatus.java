/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.util.List;
import java.util.Optional;

/**
 * The worktree as the runtime's own observation reads it (Harness Profiles § What a Worker Does, the observed file
 * changes): the porcelain lines of a {@code git status --porcelain --untracked-files=all} and the digest of one path.
 * <p>
 * The port keeps {@link FileChangeObserver} free of {@code git} and of the file system, so the comparison, the dedup
 * against the harness's own {@code file_changed} entries and the ignored-path rule are testable without a repository.
 * The real implementation is {@link GitWorkTreeStatus}; a tree the runtime must not or cannot read answers empty, so
 * the observer takes no observation rather than inventing one.
 *
 * @since 0.1
 */
public interface WorkTreeStatus {

    /**
     * @return the porcelain lines of the worktree, or empty when no observation can be taken (not a git work tree, the
     *         metadata check refused, {@code git} failed)
     */
    Optional<List<String>> porcelainLines();

    /**
     * @param path a path as a porcelain line names it, relative to the worktree
     * @return the digest of the path's content, a marker for a directory, or empty when the path is absent
     */
    Optional<String> digest(String path);
}
