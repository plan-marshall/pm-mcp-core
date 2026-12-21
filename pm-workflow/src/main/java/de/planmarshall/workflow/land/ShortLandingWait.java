/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.land;

import java.util.List;
import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.ShortLandingKind;

/**
 * The wait for the merge, the outcomes and the hold of a short landing (State Catalogue § Short Landings,
 * {@code git-land-<kind>.await-merge} and {@code .failed}): carries the landing from the opened pull request to its
 * end, stamps the end through {@link LandingOutcome} from the observed pull-request state only, and exposes a failed
 * landing as the hold {@value #LANDING_FAILED_HOLD} with its cause and acts. A {@code unit} landing offers
 * {@code retry} only; a {@code removal} and a {@code setup} landing also offer {@code give_up}. A retry of a head
 * that failed lands nothing until the head changes.
 *
 * @since 0.1
 */
@UtilityClass
public class ShortLandingWait {

    /** The hold of a failed landing. */
    public static final String LANDING_FAILED_HOLD = "landing_failed";

    /** The landing was ejected by the merge queue. */
    public static final String CAUSE_EJECTED = "ejected";

    /** The pull request was closed without a merge. */
    public static final String CAUSE_CLOSED = "closed";

    /** The stall-bounded queue wait returned no verdict. */
    public static final String CAUSE_TIMED_OUT = "timed_out";

    /** The merge dispatch was refused. */
    public static final String CAUSE_MERGE_REFUSED = "merge_refused";

    /** The push of the landing was refused. */
    public static final String CAUSE_PUSH_REFUSED = "push_refused";

    /** {@code give_up} is offered only for the removal and setup kinds. */
    public static final String GIVE_UP_REFUSED = "give_up_refused";

    /** The act of retrying a failed landing on a new head. */
    public static final String ACT_RETRY = "retry";

    /** The act of giving up a failed landing. */
    public static final String ACT_GIVE_UP = "give_up";

    /** The closed exits of a short landing. */
    public enum Exit {
        /** The landing landed: a merge commit was observed on the base branch. */
        LANDED,
        /** The landing failed and is shown as the hold. */
        FAILED,
        /** The change is left uncommitted in the primary checkout. */
        LEFT,
        /** The operator gave up the landing. */
        GIVEN_UP
    }

    /**
     * The inputs of the landing's wait and settlement.
     *
     * @param kind                the kind
     * @param head                the head the landing is for
     * @param failedHead          the head whose landing failed before, or {@code null}
     * @param observation         the provider's observation of the pull request
     * @param mergeCommandSucceeded what the merge command reported; recorded, never used to stamp
     * @param mergeRefused        whether the merge dispatch was refused
     * @param pushRefused         whether the push was refused
     * @since 0.1
     */
    @Builder
    public record WaitInput(ShortLandingKind kind, String head, @Nullable String failedHead,
    LandingOutcome.Observation observation, boolean mergeCommandSucceeded, boolean mergeRefused,
    boolean pushRefused) {

        /**
         * @throws NullPointerException if a required component is {@code null}
         */
        public WaitInput {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(head, "head");
            Objects.requireNonNull(observation, "observation");
        }
    }

    /** The closed result of a wait. */
    public sealed interface Result permits Landed, Pending, Left, Failed, GivenUp {
    }

    /** The landing landed with its merge commit. */
    public record Landed(String mergeCommitSha) implements Result {

        /** @throws NullPointerException if the merge commit is {@code null} */
        public Landed {
            Objects.requireNonNull(mergeCommitSha, "mergeCommitSha");
        }
    }

    /** The pull request is still open and the landing has no verdict yet. */
    public record Pending() implements Result {
    }

    /** The change is left uncommitted in the primary checkout. */
    public record Left() implements Result {
    }

    /** The landing failed and waits as the hold with its cause and acts. */
    @Builder
    public record Failed(String hold, String cause, String head, List<String> acts) implements Result {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Failed {
            Objects.requireNonNull(hold, "hold");
            Objects.requireNonNull(cause, "cause");
            Objects.requireNonNull(head, "head");
            acts = List.copyOf(Objects.requireNonNull(acts, "acts"));
        }
    }

    /** The operator gave up the landing; it ends without a commit. */
    public record GivenUp() implements Result {
    }

    /** The retry decision of a failed landing. */
    public sealed interface RetryDecision permits RetryAllowed, RetryBlocked {
    }

    /** The retry may prepare a new worktree. */
    public record RetryAllowed() implements RetryDecision {
    }

    /** The same head failed: nothing lands until the head changes. */
    public record RetryBlocked(String reason) implements RetryDecision {

        /** @throws NullPointerException if the reason is {@code null} */
        public RetryBlocked {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Settles the landing from the observation taken on the head.
     *
     * @param input the wait inputs
     * @return the result
     */
    public static Result settle(WaitInput input) {
        Objects.requireNonNull(input, "input");
        if (input.kind() == ShortLandingKind.REMOVAL || input.kind() == ShortLandingKind.UNIT
                || input.kind() == ShortLandingKind.SETUP) {
            // every kind settles through the observation
        }
        if (input.pushRefused()) {
            return failed(input, CAUSE_PUSH_REFUSED);
        }
        if (input.mergeRefused()) {
            return failed(input, CAUSE_MERGE_REFUSED);
        }
        var stamped = LandingOutcome.stamp(input.mergeCommandSucceeded(), input.observation());
        return switch (input.observation().observed()) {
            case MERGED -> stamped.landed()
                    ? new Landed(Objects.requireNonNull(stamped.mergeCommitSha(), "mergeCommitSha"))
                    : new Failed(LANDING_FAILED_HOLD, CAUSE_MERGE_REFUSED, input.head(), acts(input.kind()));
            case EJECTED -> failed(input, CAUSE_EJECTED);
            case CLOSED -> failed(input, CAUSE_CLOSED);
            case TIMED_OUT -> failed(input, CAUSE_TIMED_OUT);
            case CANCELLED -> failed(input, CAUSE_MERGE_REFUSED);
            case OPEN -> new Pending();
        };
    }

    /**
     * The acts the hold offers for a failed landing of the kind: {@code retry} for every kind, {@code give_up} for
     * {@code removal} and {@code setup} only.
     *
     * @param kind the kind
     * @return the acts in order
     */
    public static List<String> acts(ShortLandingKind kind) {
        Objects.requireNonNull(kind, "kind");
        return kind == ShortLandingKind.UNIT ? List.of(ACT_RETRY) : List.of(ACT_RETRY, ACT_GIVE_UP);
    }

    /**
     * Decides whether a retry of the current head may prepare again: a retry of the head that failed lands nothing
     * until the head changes.
     *
     * @param failedHead  the head whose landing failed, or {@code null}
     * @param currentHead the head a retry is requested on
     * @return allowed, or blocked naming the failed head
     */
    public static RetryDecision retry(@Nullable String failedHead, String currentHead) {
        Objects.requireNonNull(currentHead, "currentHead");
        if (failedHead != null && failedHead.equals(currentHead)) {
            return new RetryBlocked(failedHead);
        }
        return new RetryAllowed();
    }

    /**
     * Applies {@code give_up}: offered for {@code removal} and {@code setup} only, refused for {@code unit}.
     *
     * @param kind the kind
     * @return the given-up result, or a failed hold refusal for a {@code unit} landing
     */
    public static Result giveUp(ShortLandingKind kind) {
        Objects.requireNonNull(kind, "kind");
        if (kind == ShortLandingKind.UNIT) {
            return new Failed(LANDING_FAILED_HOLD, GIVE_UP_REFUSED, "", List.of(ACT_RETRY));
        }
        return new GivenUp();
    }

    private static Failed failed(WaitInput input, String cause) {
        return new Failed(LANDING_FAILED_HOLD, cause, input.head(), acts(input.kind()));
    }
}
