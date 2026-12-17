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

import java.net.URI;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Optional;

/**
 * The port through which a grading run checks an item out at its origin commit (Model Work § Grading; {@code Checkout}).
 * <p>
 * An item taken from the project's own repository runs in a job-private detached worktree of the project at that commit,
 * so its worker never sees a change made after the decision the item was taken from. A commit the repository does not
 * hold, or a checkout the runtime cannot create, answers empty, and the adapter then leaves the item ungraded: the record
 * must never claim `item_commit` for a run that happened elsewhere. Whether a commit is present at all is the grading
 * engine's `ItemCheckout` port, which records {@code CURRENT} for one the repository does not hold.
 * <p>
 * The checkout lies inside the project root and is not the root itself, because a writer-class graded worker is started in
 * the plan-worktree form with it as its write root; the adapter releases such a checkout of a writer-class role again and
 * leaves the item ungraded rather than start a worker under a root the confinement refuses. A source that created a
 * checkout removes it in {@link #release(Path)} when the item is done, so no checkout of a run outlives the run.
 * <p>
 * A source may answer the same path for two fresh checkouts — two items of one project commit are common — and the
 * adapter then releases the path once per fresh checkout it took, so a source that hands one directory to its fresh
 * items must answer {@link #checkout(URI, String)} with that path each time and must have re-created it for the second
 * checkout, because the adapter released it after the first. A warm worker that serves several items uses one directory
 * and releases it once when it is rotated or the run closes.
 *
 * @since 0.1
 */
public interface ItemWorktrees {

    /**
     * @param repository the origin repository of the item
     * @param commit     the origin commit of the item
     * @return the job-private detached worktree at that commit, inside the project root; empty when it is not present
     *         or not creatable
     */
    Optional<Path> checkout(URI repository, String commit);

    /**
     * Releases the checkout a run took for one item, so its directory does not outlive the run that measured it. An
     * implementation may fail with any runtime exception; the grading adapter reports the fault and never replaces the
     * item's answer with it.
     *
     * @param worktree the worktree the same source returned from {@link #checkout(URI, String)}
     */
    void release(Path worktree);

    /** @return a source of worktrees that holds no commit, so every origin-commit item is left ungraded */
    static ItemWorktrees none() {
        return new ItemWorktrees() {

            @Override
            public Optional<Path> checkout(URI repository, String commit) {
                Objects.requireNonNull(repository, "repository");
                Objects.requireNonNull(commit, "commit");
                return Optional.empty();
            }

            @Override
            public void release(Path worktree) {
                Objects.requireNonNull(worktree, "worktree");
                // A source that holds no commit created no checkout, so it has nothing to release.
            }
        };
    }
}
