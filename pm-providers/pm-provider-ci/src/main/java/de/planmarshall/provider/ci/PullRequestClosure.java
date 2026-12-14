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

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The answer of {@code ci.pr-close}: the closed outcome of closing one pull request that is never merged, with the id
 * of the reason comment it posted.
 * <p>
 * The comment that names the reason is posted before the pull request is closed, so a failure after the comment leaves
 * the comment on the forge: {@link Outcome#COMMENT_POSTED_CLOSE_FAILED} is that state, and a retry after a close that took
 * effect reads the pull request's state first, so it posts no second comment (module ADR
 * {@code provider-ci/021}).
 *
 * @param outcome   the closed outcome
 * @param commentId the id of the posted reason comment; present for every outcome that posted one
 * @since 0.1
 */
public record PullRequestClosure(Outcome outcome, @Nullable String commentId) {

    /** The closed outcome of closing a pull request. */
    public enum Outcome {
        /** The reason comment was posted and the pull request was closed afterwards. */
        CLOSED,
        /** The pull request was already closed; nothing was posted and nothing was changed. */
        ALREADY_CLOSED,
        /** The reason comment was posted but the close failed; a retry after a close that took effect reads first. */
        COMMENT_POSTED_CLOSE_FAILED
    }

    /**
     * @param outcome   the outcome
     * @param commentId the reason comment's id
     */
    public PullRequestClosure {
        Objects.requireNonNull(outcome, "outcome");
        if (outcome != Outcome.ALREADY_CLOSED && (commentId == null || commentId.isBlank())) {
            throw new IllegalArgumentException("an outcome that posted a comment carries its id");
        }
    }

    /**
     * @param commentId the posted reason comment's id
     * @return the closed outcome
     */
    public static PullRequestClosure closed(String commentId) {
        return new PullRequestClosure(Outcome.CLOSED, commentId);
    }

    /** @return the already-closed outcome */
    public static PullRequestClosure alreadyClosed() {
        return new PullRequestClosure(Outcome.ALREADY_CLOSED, null);
    }

    /**
     * @param commentId the posted reason comment's id
     * @return the outcome of a posted comment whose close failed
     */
    public static PullRequestClosure commentPostedCloseFailed(String commentId) {
        return new PullRequestClosure(Outcome.COMMENT_POSTED_CLOSE_FAILED, commentId);
    }
}
