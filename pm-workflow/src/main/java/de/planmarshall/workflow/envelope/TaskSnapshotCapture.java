/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.envelope;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;


import lombok.experimental.UtilityClass;

import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.store.TaskSnapshot;
import de.planmarshall.workflow.finalize.FootprintCapture;

/**
 * Takes the snapshot of a plan task from the plan's own worktree (PM-IMPL-7): the paths changed since the base, each
 * with the digest of its content.
 * <p>
 * The paths are those of {@link FootprintCapture#changedPaths}, and their digests come from the content-digest read
 * of the one worktree-read port, {@link WorktreeGitRead#contentDigests}. A snapshot could not be taken, and is
 * recorded {@link TaskSnapshot.State#UNAVAILABLE} with its reason, when a read of the port fails, the porcelain status
 * cannot be parsed, the digest read does not answer exactly the asked paths, or a digest is no SHA-256. An unavailable
 * snapshot is never turned into an empty one.
 *
 * @since 0.1
 */
@UtilityClass
public class TaskSnapshotCapture {

    /**
     * @param git        the worktree-read port of the plan's own worktree
     * @param baseBranch the base branch
     * @param takenAt    when the snapshot is taken
     * @return the measured snapshot, or the unavailable one with its reason
     * @throws NullPointerException if an argument is {@code null}
     */
    public static TaskSnapshot take(WorktreeGitRead git, String baseBranch, Instant takenAt) {
        Objects.requireNonNull(git, "git");
        Objects.requireNonNull(baseBranch, "baseBranch");
        Objects.requireNonNull(takenAt, "takenAt");
        var paths = FootprintCapture.changedPaths(git, baseBranch);
        if (paths.failed()) {
            return TaskSnapshot.unavailable(paths.failure(), takenAt);
        }
        if (paths.value().isEmpty()) {
            return TaskSnapshot.measured(List.of(), takenAt);
        }
        var digests = git.contentDigests(paths.value());
        if (digests.failed()) {
            return TaskSnapshot.unavailable("content_digests_failed: " + digests.failure(), takenAt);
        }
        var answered = new HashSet<String>();
        var entries = new ArrayList<TaskSnapshot.Entry>();
        try {
            for (var digest : digests.value()) {
                if (!answered.add(digest.path())) {
                    return TaskSnapshot.unavailable("content_digests_duplicate: " + digest.path(), takenAt);
                }
                entries.add(new TaskSnapshot.Entry(digest.path(), digest.digest()));
            }
        } catch (IllegalArgumentException e) {
            return TaskSnapshot.unavailable("content_digest_invalid: " + e.getMessage(), takenAt);
        }
        if (!answered.equals(new HashSet<>(paths.value()))) {
            return TaskSnapshot.unavailable("content_digests_incomplete: asked for " + paths.value().size()
                    + " paths, answered " + answered.size(), takenAt);
        }
        return TaskSnapshot.measured(entries, takenAt);
    }
}
