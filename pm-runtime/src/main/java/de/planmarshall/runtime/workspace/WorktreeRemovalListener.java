/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.workspace;

import java.nio.file.Path;

/**
 * The observer of a worktree removal (PM-SVC-3): {@link WorktreeRemovals} calls it for every removal that is reported
 * to it, with the normalized absolute path of the worktree that is gone. A listener may fail with any runtime
 * exception; the seam logs the fault and still calls the other listeners.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface WorktreeRemovalListener {

    /**
     * @param worktree the normalized absolute path of the removed worktree
     */
    void worktreeRemoved(Path worktree);
}
