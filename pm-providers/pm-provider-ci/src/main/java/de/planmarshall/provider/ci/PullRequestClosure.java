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
 * of the reason comment it posted when known.
 * <p>
 * The comment that names the reason is posted before the pull request is closed and carries the operation marker
 * {@value #CLOSE_MARKER}, so a failure after the comment leaves the comment on the forge:
 * {@link Outcome#COMMENT_POSTED_CLOSE_FAILED} is that state, and a retry reads the pull request's state first and
 * checks existing comments before posting on an open pull request, so it posts no second comment (module ADR
 * {@code provider-ci/021}). When the comment read is cut before finding the marker, the retry posts nothing new and
 * answers {@link Outcome#COMMENT_POSTED_CLOSE_FAILED} with a {@code null} comment id.
 *
 * @param outcome   the closed outcome
 * @param commentId the id of the posted reason comment; required for {@link Outcome#CLOSED}, {@code null} for
 *                  {@link Outcome#ALREADY_CLOSED} and for {@link Outcome#COMMENT_POSTED_CLOSE_FAILED} when a cut comment
 *                  read prevented locating the comment
 * @since 0.1
 */
public record PullRequestClosure(Outcome outcome, @Nullable String commentId) {

    /** Marker naming the operation on posted reason comments so retries detect an already-posted reason. */
    public static final String CLOSE_MARKER = "<!-- plan-marshall:ci.pr-close -->";

    /** The closed outcome of closing a pull request. */
    public enum Outcome {
        /** The reason comment was posted and the pull request was closed afterwards. */
        CLOSED,
        /** The pull request was already closed; nothing was posted and nothing was changed. */
        ALREADY_CLOSED,
        /** The reason comment was posted (or may exist beyond a cut read) and the close failed or was not retried. */
        COMMENT_POSTED_CLOSE_FAILED
    }

    /**
     * @param outcome   the outcome
     * @param commentId the reason comment's id
     */
    public PullRequestClosure {
        Objects.requireNonNull(outcome, "outcome");
        if (outcome == Outcome.CLOSED && (commentId == null || commentId.isBlank())) {
            throw new IllegalArgumentException("a closed outcome carries its comment id");
        }
        if (outcome == Outcome.COMMENT_POSTED_CLOSE_FAILED && commentId != null && commentId.isBlank()) {
            throw new IllegalArgumentException("a known comment id is never blank");
        }
    }

    /**
     * @param reason the close reason, never blank
     * @return the formatted comment body carrying the operation marker and the reason
     */
    public static String markedReason(String reason) {
        Objects.requireNonNull(reason, "reason");
        if (reason.isBlank()) {
            throw new IllegalArgumentException("reason must not be blank");
        }
        return CLOSE_MARKER + "\n" + reason;
    }

    /**
     * @param body   an existing comment body
     * @param reason the requested close reason
     * @return {@code true} when {@code body} matches the marked close reason comment
     */
    public static boolean matchesCloseReason(String body, String reason) {
        String expected = markedReason(reason).replace("\r\n", "\n").strip();
        String normalised = body.replace("\r\n", "\n").strip();
        return expected.equals(normalised);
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
        Objects.requireNonNull(commentId, "commentId");
        if (commentId.isBlank()) {
            throw new IllegalArgumentException("a posted comment carries its id");
        }
        return new PullRequestClosure(Outcome.COMMENT_POSTED_CLOSE_FAILED, commentId);
    }

    /**
     * @return the outcome when a cut comment read prevents confirming whether the reason comment was already posted
     */
    public static PullRequestClosure commentPostedCloseFailedUnknown() {
        return new PullRequestClosure(Outcome.COMMENT_POSTED_CLOSE_FAILED, null);
    }
}
