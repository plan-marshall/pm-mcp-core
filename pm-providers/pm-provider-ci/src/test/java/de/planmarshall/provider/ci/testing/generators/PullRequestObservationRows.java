/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.provider.ci.testing.generators;

import java.time.Instant;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.provider.ci.PullRequest;
import de.planmarshall.provider.ci.PullRequestObservation;

/**
 * The shared observation table of the CI contract: one row per observation, published in the {@code pm-provider-ci:tests}
 * artifact as DATA, not as a test. Each adapter test, {@code GitHubCiProviderTest} and {@code GitLabCiProviderTest},
 * walks every row against its own mock web server: it builds its own recorded forge response from the row's expected
 * values, reads it through {@code ci.pr-observe} and compares the result with the row.
 * <p>
 * A row is forge-neutral because the two wire formats differ; the expected values are the contract's, and each adapter
 * decides which of its own fields carry them. A row added here without a mapping in an adapter fails in that adapter's
 * own test, and the author column is read through {@code ci.pr-view} beside the observation, so a forge that stops
 * reporting an author fails there too.
 * <p>
 * The values are the table's contract: the states, the queue states, the three-valued members, the branches, the commit
 * ids, the merge commits and the author logins are the recorded data itself, so they stay literal by design.
 *
 * @since 0.1
 */
public final class PullRequestObservationRows {

    private static final List<Row> ROWS = List.of(
            Row.builder().name("open, not behind, not queued").prState(PullRequest.State.OPEN).baseBranch("main")
                    .queueState(PullRequestObservation.QueueState.NOT_QUEUED).behind(Boolean.FALSE)
                    .mergeQueueRequired(Boolean.FALSE)
                    .headSha("1111111111111111111111111111111111111111").author("octocat").build(),
            Row.builder().name("open, behind, queued").prState(PullRequest.State.OPEN).baseBranch("release")
                    .queueState(PullRequestObservation.QueueState.QUEUED).behind(Boolean.TRUE)
                    .mergeQueueRequired(Boolean.TRUE)
                    .headSha("2222222222222222222222222222222222222222").author("octocat").build(),
            Row.builder().name("open, unobservable queue").prState(PullRequest.State.OPEN).baseBranch("main")
                    .queueState(PullRequestObservation.QueueState.UNOBSERVABLE).behind(Boolean.FALSE)
                    .mergeQueueRequired(Boolean.TRUE)
                    .headSha("3333333333333333333333333333333333333333").author("ghost").build(),
            Row.builder().name("closed, unknown behind").prState(PullRequest.State.CLOSED).baseBranch("main")
                    .queueState(PullRequestObservation.QueueState.NOT_QUEUED).mergeQueueRequired(Boolean.FALSE)
                    .headSha("4444444444444444444444444444444444444444").author("octocat").build(),
            Row.builder().name("merged, with a merge commit").prState(PullRequest.State.MERGED).baseBranch("main")
                    .queueState(PullRequestObservation.QueueState.NOT_QUEUED)
                    .mergeQueueRequired(Boolean.FALSE)
                    .mergeCommitSha("5555555555555555555555555555555555555555")
                    .headSha("6666666666666666666666666666666666666666").author("octocat").build());

    private PullRequestObservationRows() {
    }

    /** @return the rows of the shared observation table, in the table's order */
    public static List<Row> rows() {
        return ROWS;
    }

    /**
     * One row of the shared observation table: the expected observation of one recorded forge response, and the author
     * the pull-request view reports for the same pull request.
     *
     * @param name                the row's name, for the test report
     * @param prState             the expected pull-request state
     * @param baseBranch          the expected base branch
     * @param queueState          the expected queue state
     * @param behind              the expected three-valued {@code behind}; {@code null} where the forge reports none
     * @param mergeQueueRequired  the expected three-valued queue requirement; {@code null} where the forge states none
     * @param mergeCommitSha      the expected merge commit; {@code null} unless the pull request is merged
     * @param headSha             the expected head commit
     * @param author              the login {@code ci.pr-view} reports for the pull request's author
     */
    @Builder
    public record Row(String name, PullRequest.State prState, String baseBranch,
                      PullRequestObservation.QueueState queueState, @Nullable Boolean behind,
                      @Nullable Boolean mergeQueueRequired, @Nullable String mergeCommitSha, String headSha, String author) {

        /**
         * @param observedAt the instant the adapter's read is expected to stamp
         * @return the expected observation of this row
         */
        public PullRequestObservation observationAt(Instant observedAt) {
            return PullRequestObservation.builder().prState(prState).baseBranch(baseBranch).queueState(queueState)
                    .behind(behind).mergeQueueRequired(mergeQueueRequired).mergeCommitSha(mergeCommitSha)
                    .headSha(headSha).observedAt(observedAt).build();
        }
    }
}
