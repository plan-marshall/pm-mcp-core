/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci;

import java.util.List;
import java.util.Objects;

/**
 * The answer of {@code ci.pr-find}: the pull requests of one head branch of one repository, in every state, each with
 * the state and the reference of the existing {@link PullRequest} value, and whether the list is complete.
 * <p>
 * None found is an empty list, never {@code NOT_FOUND}: the branch may simply have no pull request, which is a value
 * the push barrier's decision reads. A list the provider cut at its page cap is {@link #complete()} {@code false},
 * never presented as the whole list.
 *
 * @param pullRequests the pull requests of the branch, in the provider's order
 * @param complete     whether every page was read
 * @since 0.1
 */
public record PullRequestLookup(List<PullRequestLookup.Entry> pullRequests, boolean complete) {

    /**
     * @param pullRequests the entries
     * @param complete     whether every page was read
     */
    public PullRequestLookup {
        pullRequests = List.copyOf(Objects.requireNonNull(pullRequests, "pullRequests"));
    }

    /** @return a complete empty list, the answer of a branch without a pull request */
    public static PullRequestLookup none() {
        return new PullRequestLookup(List.of(), true);
    }

    /**
     * One pull request of the branch.
     *
     * @param reference the pull request's reference
     * @param state     the pull request's state
     */
    public record Entry(PullRequestRef reference, PullRequest.State state) {

        /**
         * @param reference the reference
         * @param state     the state
         */
        public Entry {
            Objects.requireNonNull(reference, "reference");
            Objects.requireNonNull(state, "state");
        }
    }
}
