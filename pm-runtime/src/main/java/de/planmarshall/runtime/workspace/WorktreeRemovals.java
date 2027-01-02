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

import de.cuioss.tools.logging.CuiLogger;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The seam through which a worktree removal is observed (PM-SVC-3; Job Runtime § Local Upstream MCP Servers): the
 * site that removed a worktree reports it with {@link #removed(Path)}, and every listener is told, so what the worktree
 * owned — a local upstream MCP server of a {@code shared} template, for one — ends with it.
 * <p>
 * The runtime's own removal sites report here: the release of a grading run's item worktree and the sweep of the
 * planning trees. The removals of the other modules — the baseline worktrees, a plan worktree, a planning tree its plan
 * no longer needs, a short landing, an epic worktree — lie in modules that cannot see this one, so the assembly reports
 * them to the same instance after the removal succeeded.
 * <p>
 * A report is made after the removal, never before it, and for a removal that failed not at all. One listener's fault
 * is logged and does not keep the others from being told, and it never reaches the site that removed the worktree.
 * The listeners are fixed at construction, so a report needs no lock.
 *
 * @since 0.1
 */
public final class WorktreeRemovals {

    private static final CuiLogger LOGGER = new CuiLogger(WorktreeRemovals.class);

    private final List<WorktreeRemovalListener> listeners;

    /**
     * @param listeners the listeners, told in this order
     * @throws NullPointerException if the list or a listener is {@code null}
     */
    public WorktreeRemovals(List<WorktreeRemovalListener> listeners) {
        this.listeners = List.copyOf(Objects.requireNonNull(listeners, "listeners"));
    }

    /** @return a seam without a listener, for a site whose removals nobody observes */
    public static WorktreeRemovals none() {
        return new WorktreeRemovals(List.of());
    }

    /**
     * Reports a removed worktree to every listener.
     *
     * @param worktree the worktree that was removed
     * @throws NullPointerException if the worktree is {@code null}
     */
    // the listeners are the assembly's; a failing one must neither stop the others nor reach the removal site
    @SuppressWarnings("java:S1181")
    public void removed(Path worktree) {
        var path = Objects.requireNonNull(worktree, "worktree").toAbsolutePath().normalize();
        for (var listener : listeners) {
            try {
                listener.worktreeRemoved(path);
                // cui-rewrite:disable InvalidExceptionUsageRecipe
            } catch (RuntimeException failure) {
                LOGGER.warn(failure, WARN.WORKTREE_REMOVAL_LISTENER_FAILED, path, failure.getMessage());
            }
        }
    }
}
