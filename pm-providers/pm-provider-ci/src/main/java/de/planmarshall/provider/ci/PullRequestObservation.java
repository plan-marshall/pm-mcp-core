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

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One pull request (a merge request on GitLab) as {@code ci.pr-observe} answers it: the state of the pull request, the
 * branch it targets, its queue state, whether its head branch lacks commits of the base, whether the base requires the
 * merge queue, the merge commit when it is merged, the head commit and the instant of the read.
 * <p>
 * The observation re-reads the forge on every call. It is the re-observing primitive of the Workflow DSL, so it keeps
 * no cache and no memo: two calls are two reads, and a value is only what the forge said at its own
 * {@link #observedAt()}. It is read-only: it sends no write to a forge.
 * <p>
 * The closed values are types of the contract, not strings (module ADR {@code provider-ci/013}). {@link #prState()} is
 * the state the pull-request view already carries; {@link #queueState()} is this operation's own enumeration.
 * {@link #behind()} and {@link #mergeQueueRequired()} are three-valued: {@code true}, {@code false}, or {@code null}
 * where the forge reports none ({@code behind} is three-valued by module ADR {@code provider-ci/014}).
 *
 * @param prState            the state of the pull request
 * @param baseBranch         the branch the pull request targets, the forge's own base
 * @param queueState         the state of the pull request in the merge queue
 * @param behind             whether the head branch lacks commits of the base branch; {@code null} where the forge
 *                           reports none
 * @param mergeQueueRequired whether the pull request must go through the merge queue to reach the base branch;
 *                           {@code null} where the forge states none, or where the credential may not read it
 * @param mergeCommitSha     the commit that carried the pull request onto the base; {@code null} unless it is merged
 * @param headSha            the commit at the head of the pull request
 * @param observedAt         the instant of the read that produced this observation
 * @since 0.1
 */
@Builder
public record PullRequestObservation(PullRequest.State prState, String baseBranch, QueueState queueState,
                                     @Nullable Boolean behind, @Nullable Boolean mergeQueueRequired,
                                     @Nullable String mergeCommitSha, String headSha, Instant observedAt) {

    /**
     * The state of a pull request in its forge's merge queue.
     */
    public enum QueueState {
        /**
         * The pull request is not in a merge queue: the forge reported no entry, and either its base requires none, a
         * complete read holds no car of the merge request, or the pull request is no longer open and therefore cannot
         * be waiting in a queue.
         */
        NOT_QUEUED,
        /** The pull request holds an entry in the merge queue. */
        QUEUED,
        /** The pull request was ejected from the merge queue. */
        EJECTED,
        /**
         * The queue state cannot be observed: an open pull request reports no entry and the forge carries no field that
         * would tell an ejection from an entry not yet made.
         */
        UNOBSERVABLE
    }

    /**
     * @param prState            the state
     * @param baseBranch         the base branch
     * @param queueState         the queue state
     * @param behind             whether the branch is behind, or {@code null}
     * @param mergeQueueRequired whether the queue is required, or {@code null}
     * @param mergeCommitSha     the merge commit, or {@code null}
     * @param headSha            the head commit
     * @param observedAt         the instant of the read
     * @throws NullPointerException     if a required component is {@code null}
     * @throws IllegalArgumentException if the base branch or the head commit is blank, or a merge commit is blank
     */
    public PullRequestObservation {
        Objects.requireNonNull(prState, "prState");
        requireText(baseBranch, "baseBranch");
        Objects.requireNonNull(queueState, "queueState");
        if (mergeCommitSha != null && mergeCommitSha.isBlank()) {
            throw new IllegalArgumentException("a merge commit is never blank");
        }
        requireText(headSha, "headSha");
        Objects.requireNonNull(observedAt, "observedAt");
    }

    /**
     * @return the commit that carried the pull request onto the base; empty unless it is merged
     */
    public Optional<String> mergeCommit() {
        return Optional.ofNullable(mergeCommitSha);
    }

    private static void requireText(String value, String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " is never blank");
        }
    }
}
