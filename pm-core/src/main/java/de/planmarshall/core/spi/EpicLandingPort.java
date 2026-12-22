/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;

/**
 * The engine port through which the epic landing takes its observations and delegates the merge dispatch (Model Work §
 * Epic Landing; Filesystem Layout § Shared Epic Worktree). The landing is pure over the values this port hands in:
 * the epic branch against the default branch (the commits, the changed paths, the landings and inbox records added),
 * the open pull request of the epic branch, and the choice between {@code ci.merge} and {@code ci.enqueue} of
 * {@code PLAN-CL-55}'s {@code merge.dispatch}, called here and never copied. The assembly fills the port; the changed
 * paths adapter is the per-file diff of {@code GitOperations}.
 *
 * @since 0.1
 */
public interface EpicLandingPort {

    /**
     * Observes what the epic branch holds that the default branch lacks.
     *
     * @param worktree     the shared epic worktree root
     * @param baseBranch   the project's default branch
     * @return the observation
     */
    BranchObservation observe(Path worktree, String baseBranch);

    /**
     * @param branch the epic branch
     * @return the open pull request of the epic branch, or empty when none is open
     */
    Optional<OpenPullRequest> openPullRequest(String branch);

    /**
     * Opens one pull request of a branch against the base branch (the short landing's pull request).
     *
     * @param request the request
     * @return the opened pull request
     */
    OpenPullRequest openPullRequest(OpenRequest request);

    /**
     * The request to open a pull request.
     *
     * @param branch     the head branch
     * @param baseBranch the base branch
     * @param head       the head commit
     * @param title      the title
     * @param body       the body
     * @since 0.1
     */
    @Builder
    record OpenRequest(String branch, String baseBranch, String head, String title, String body) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public OpenRequest {
            Objects.requireNonNull(branch, "branch");
            Objects.requireNonNull(baseBranch, "a request names its base branch");
            Objects.requireNonNull(head, "head");
            Objects.requireNonNull(title, "title");
            Objects.requireNonNull(body, "body");
        }
    }

    /**
     * Calls the merge dispatch bound to the landing head: {@code ci.enqueue} when the observation requires the merge
     * queue, otherwise {@code ci.merge}.
     *
     * @param request the dispatch request
     * @return the dispatch to run
     */
    Dispatch dispatch(DispatchRequest request);

    /**
     * The kind of merge dispatch the landing runs.
     *
     * @since 0.1
     */
    enum Dispatch {
        /** The provider merges directly ({@code ci.merge}). */
        CI_MERGE,
        /** The provider's merge queue is used ({@code ci.enqueue}). */
        CI_ENQUEUE
    }

    /**
     * The request of the merge dispatch, bound to the expected head.
     *
     * @param head               the epic branch head the landing is composed for
     * @param baseBranch         the base branch of the landing pull request
     * @param mergeQueueRequired whether the observation requires the merge queue
     */
    record DispatchRequest(String head, String baseBranch, boolean mergeQueueRequired) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public DispatchRequest {
            Objects.requireNonNull(head, "head");
            Objects.requireNonNull(baseBranch, "a dispatch names its base branch");
        }
    }

    /**
     * What the epic branch holds that the default branch lacks.
     *
     * @param head              the epic branch head
     * @param baseBranch        the project's default branch
     * @param baseCommit        the base branch commit the observation was taken at
     * @param commits           the commits the epic branch holds that the default branch lacks
     * @param changedPaths      the repository-relative changed paths between the base and the head
     * @param landingsAdded     the landings added since the base
     * @param inboxRecordsAdded the inbox records added since the base
     */
    @Builder
    record BranchObservation(String head, String baseBranch, String baseCommit,
    List<String> commits, List<String> changedPaths, List<String> landingsAdded, List<String> inboxRecordsAdded) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public BranchObservation {
            Objects.requireNonNull(head, "head");
            Objects.requireNonNull(baseBranch, "an observation names its base branch");
            Objects.requireNonNull(baseCommit, "baseCommit");
            commits = List.copyOf(Objects.requireNonNull(commits, "commits"));
            changedPaths = List.copyOf(Objects.requireNonNull(changedPaths, "changedPaths"));
            landingsAdded = List.copyOf(Objects.requireNonNull(landingsAdded, "landingsAdded"));
            inboxRecordsAdded = List.copyOf(Objects.requireNonNull(inboxRecordsAdded, "inboxRecordsAdded"));
        }
    }

    /**
     * The open pull request of the epic branch.
     *
     * @param number the pull request number
     * @param head   the pull request's head commit
     * @param branch the pull request's head branch
     */
    record OpenPullRequest(int number, String head, String branch) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the number is below 1
         */
        public OpenPullRequest {
            if (number < 1) {
                throw new IllegalArgumentException("A pull request number is at least 1: " + number);
            }
            Objects.requireNonNull(head, "head");
            Objects.requireNonNull(branch, "branch");
        }
    }

    /**
     * What the last landing attempt recorded: the head it tried and whether it failed. The landing-state record of
     * {@code core.store} maps onto this value.
     *
     * @param head   the epic branch head the landing was tried at
     * @param failed whether the landing failed at that head
     */
    record LandingAttempt(String head, boolean failed) {

        /**
         * @throws NullPointerException if the head is {@code null}
         */
        public LandingAttempt {
            Objects.requireNonNull(head, "head");
        }
    }
}
