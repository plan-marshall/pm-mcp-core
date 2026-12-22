/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.time.Instant;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicLandingPort.LandingAttempt;

/**
 * The epic landing state record of the project's machine store (Model Work § Epic Landing): what a landing
 * must remember across a restart — the head it last tried, its outcome and cause, and the open pull request of the
 * epic branch. It is written in the transaction that stamps the outcome and read by the landing snapshot's
 * {@code ledger_unlanded} predicate.
 * <p>
 * A failed landing blocks the same head until a new head is pushed or the operator's {@code retry} is recorded; a
 * retry is the {@code retried} member, so the same head lands again on retry and the failure stays recorded with its
 * cause. Every member is the member of the schema file
 * {@code de/planmarshall/core/store/epic-landing-state.schema.json} in that file's order, pinned by
 * {@code EpicLandingStateSchemaParityTest}.
 *
 * @param formatVersion   the format version of the document; 1
 * @param head            the epic branch head the landing last tried, 40 lower-case hexadecimal digits
 * @param outcome         whether the landing landed or failed
 * @param cause           why it failed, 1 to 500 characters; {@code null} when it landed
 * @param openPullRequest the open pull request of the epic branch, or {@code null} when none is known
 * @param retried         whether the operator asked a retry for this head
 * @param updatedAt       when the state was last written
 * @since 0.1
 */
@Builder
public record EpicLandingState(int formatVersion, String head, Outcome outcome, @Nullable String cause,
@Nullable OpenPullRequest openPullRequest, boolean retried, Instant updatedAt) {

    /** The one format version of the landing-state document. */
    public static final int FORMAT_VERSION = 1;

    /** The greatest length of a commit head: 40 lower-case hexadecimal digits. */
    public static final int HEAD_MAX_LENGTH = 40;

    /** The grammar of a commit head, the schema file's pattern. */
    public static final String HEAD_PATTERN = "^[0-9a-f]{40}$";

    private static final Pattern HEAD_PATTERN_MATCHER = Pattern.compile(HEAD_PATTERN);

    /** The greatest length of a failure cause. */
    public static final int CAUSE_MAX_LENGTH = 500;

    /** The greatest length of a pull-request branch name. */
    public static final int BRANCH_MAX_LENGTH = 255;

    /**
     * @throws IllegalArgumentException if a member is out of its bound or its grammar
     * @throws NullPointerException     if a non-nullable value is {@code null}
     */
    public EpicLandingState {
        if (formatVersion != FORMAT_VERSION) {
            throw new IllegalArgumentException(
                    "'format_version' is %d: %d".formatted(FORMAT_VERSION, formatVersion));
        }
        Objects.requireNonNull(head, "head");
        if (!HEAD_PATTERN_MATCHER.matcher(head).matches()) {
            throw new IllegalArgumentException("'head' is not a commit head: " + head);
        }
        Objects.requireNonNull(outcome, "outcome");
        if (outcome == Outcome.FAILED && cause == null) {
            throw new IllegalArgumentException("A failed landing names its cause");
        }
        if (outcome == Outcome.LANDED && cause != null) {
            throw new IllegalArgumentException("A landed state carries no failure cause");
        }
        if (cause != null) {
            var length = cause.codePointCount(0, cause.length());
            if (length < 1 || length > CAUSE_MAX_LENGTH) {
                throw new IllegalArgumentException("'cause' is 1 to %d characters: %d".formatted(CAUSE_MAX_LENGTH,
                        length));
            }
        }
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    /**
     * Whether a landing may run for the candidate head: a failed landing blocks its own head until the operator's
     * retry is recorded; a new head is always allowed.
     *
     * @param candidateHead the epic branch head a landing is about to try
     * @return whether the landing may run
     */
    public boolean allowsLandingOn(String candidateHead) {
        Objects.requireNonNull(candidateHead, "candidateHead");
        return outcome != Outcome.FAILED || retried || !head.equals(candidateHead);
    }

    /**
     * @return the state as the landing snapshot's {@code ledger_unlanded} predicate reads it: the head tried and
     *         whether it blocks a landing on that head
     */
    public LandingAttempt attempt() {
        return new LandingAttempt(head, outcome == Outcome.FAILED && !retried);
    }

    /**
     * Records the operator's retry for this head; the outcome and cause stay as recorded.
     *
     * @param at when the retry was recorded
     * @return the state with {@code retried} set
     */
    public EpicLandingState retried(Instant at) {
        return new EpicLandingState(formatVersion, head, outcome, cause, openPullRequest, true,
                Objects.requireNonNull(at, "at"));
    }

    /**
     * Whether the last landing landed or failed.
     *
     * @since 0.1
     */
    public enum Outcome {
        /** The provider observed the pull request merged with its merge commit on the base branch. */
        LANDED("landed"),
        /** The landing failed or was refused, and blocks the same head until a new head or retry. */
        FAILED("failed");

        private final String wireName;

        Outcome(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the schema file and the document */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The open pull request of the epic branch.
     *
     * @param number the pull request number, at least 1
     * @param head   the pull request's head, 40 lower-case hexadecimal digits
     * @param branch the pull request's head branch, 1 to 255 characters
     * @since 0.1
     */
    public record OpenPullRequest(int number, String head, String branch) {

        /**
         * @throws IllegalArgumentException if a member is out of its bound or its grammar
         * @throws NullPointerException     if a non-nullable value is {@code null}
         */
        public OpenPullRequest {
            if (number < 1) {
                throw new IllegalArgumentException("A pull request number is at least 1: " + number);
            }
            Objects.requireNonNull(head, "head");
            if (!HEAD_PATTERN_MATCHER.matcher(head).matches()) {
                throw new IllegalArgumentException("'head' is not a commit head: " + head);
            }
            Objects.requireNonNull(branch, "branch");
            var length = branch.codePointCount(0, branch.length());
            if (length < 1 || length > BRANCH_MAX_LENGTH) {
                throw new IllegalArgumentException("a branch is 1 to %d characters: %d".formatted(BRANCH_MAX_LENGTH,
                        length));
            }
        }
    }
}
