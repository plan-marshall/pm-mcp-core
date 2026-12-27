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

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicLandingPort;
import de.planmarshall.core.spi.LandingFailureCause;
import de.planmarshall.core.spi.ShortLandingKind;

/**
 * The wait for the merge, the outcomes and the hold of a short landing (PM-WF-16; State Catalogue § Short Landings,
 * {@code git-land-<kind>.await-merge} and {@code .failed}): carries the landing from the opened pull request to its
 * end, stamps the end through {@link LandingOutcome} from the observed pull-request state, and exposes a failed
 * landing as the hold {@value #LANDING_FAILED_HOLD} with its cause and acts.
 * <p>
 * The observation outranks a command: a pull request observed {@code merged} with its commit is {@code landed}
 * whatever the merge or the push command answered, and an observed {@code ejected}, {@code closed},
 * {@code cancelled} or {@code timed_out} names the failure. Only while the pull request is still open does a refused
 * push or merge fail the landing, and a wait whose last progress lies further back than the stall bound of
 * {@code finalize.merge-queue-wait} ends as {@code timed_out}.
 * <p>
 * One refused merge is no failure: a merge the provider refuses because the pull request has another head than the
 * one the landing is for ends the landing as {@link Refused} with the cause
 * {@value ShortLanding#PULL_REQUEST_HEAD_MISMATCH}, without a hold and without an act, as the same finding ends it
 * before the wait ({@code git-land-<kind>.await-merge} to {@code .refused}). Every other refused merge and every
 * refused push hold.
 * <p>
 * The causes are the one closed set {@link LandingFailureCause}, which the hold record takes its names from. A
 * {@code unit} landing offers {@code retry} only; a {@code removal} and a {@code setup} landing also offer
 * {@code give_up}. A retry of the head that failed is not started again on its own; the operator's act starts it.
 *
 * @since 0.1
 */
@UtilityClass
public class ShortLandingWait {

    /** The hold of a failed landing. */
    public static final String LANDING_FAILED_HOLD = "landing_failed";

    /** {@code give_up} is offered only for the removal and setup kinds. */
    public static final String GIVE_UP_REFUSED = "give_up_refused";

    /** The act of retrying a failed landing. */
    public static final String ACT_RETRY = "retry";

    /** The act of giving up a failed landing. */
    public static final String ACT_GIVE_UP = "give_up";

    /**
     * The closed exits of a short landing: each one takes the landing out of the in-flight view. A refused landing
     * leaves it as {@link #REFUSED}, never as {@link #FAILED}, which means the hold.
     */
    public enum Exit {
        /** The landing landed: a merge commit was observed on the base branch. */
        LANDED,
        /** The landing failed and waits for the operator as the hold. */
        FAILED,
        /** The change is left uncommitted in the primary checkout. */
        LEFT,
        /** The operator gave up the landing. */
        GIVEN_UP,
        /** The landing was refused with its cause: no hold, and nothing waits for the operator. */
        REFUSED
    }

    /**
     * The inputs of the landing's wait and settlement.
     *
     * @param kind                  the kind
     * @param head                  the head the landing is for
     * @param observation           the provider's observation of the pull request
     * @param mergeCommandSucceeded what the merge command reported; recorded, never used to stamp
     * @param mergeRefused          whether the merge dispatch was refused
     * @param mergeRefusedForOtherHead whether the provider refused the merge because the pull request has another
     *                              head than {@code head}; only ever set together with {@code mergeRefused}
     * @param pushRefused           whether the push was refused
     * @param lastProgress          when the queue last showed progress for the head
     * @param now                   the moment of the decision
     * @param stallBound            the stall bound of {@code finalize.merge-queue-wait}
     * @since 0.1
     */
    @Builder
    public record WaitInput(ShortLandingKind kind, String head, LandingOutcome.Observation observation,
    boolean mergeCommandSucceeded, boolean mergeRefused, boolean mergeRefusedForOtherHead, boolean pushRefused,
    Instant lastProgress, Instant now, Duration stallBound) {

        /**
         * @throws NullPointerException     if a component is {@code null}
         * @throws IllegalArgumentException if the stall bound is negative, or the merge is named refused for another
         *                                  head without being refused
         */
        public WaitInput {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(head, "head");
            Objects.requireNonNull(observation, "observation");
            Objects.requireNonNull(lastProgress, "lastProgress");
            Objects.requireNonNull(now, "now");
            Objects.requireNonNull(stallBound, "stallBound");
            if (stallBound.isNegative()) {
                throw new IllegalArgumentException("The stall bound of the queue wait is never negative");
            }
            if (mergeRefusedForOtherHead && !mergeRefused) {
                throw new IllegalArgumentException("A merge refused for another head is a refused merge");
            }
        }
    }

    /**
     * Dispatches the landing's merge through {@code EpicLandingPort} and answers the dispatch to run.
     *
     * @param head               the head the landing is for
     * @param baseBranch         the base branch of the landing pull request
     * @param mergeQueueRequired whether the observation requires the merge queue
     * @param port               the epic landing port
     * @return the dispatch to run
     */
    public static EpicLandingPort.Dispatch dispatch(String head, String baseBranch, boolean mergeQueueRequired,
            EpicLandingPort port) {
        Objects.requireNonNull(head, "head");
        Objects.requireNonNull(baseBranch, "baseBranch");
        Objects.requireNonNull(port, "port");
        return port.dispatch(new EpicLandingPort.DispatchRequest(head, baseBranch, mergeQueueRequired));
    }

    /** The closed result of a wait. */
    public sealed interface Result permits Landed, Pending, Left, Failed, Refused, GivenUp, GiveUpRefused {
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

    /**
     * The landing failed and waits as the hold with its cause and acts.
     *
     * @param hold  the hold, {@value ShortLandingWait#LANDING_FAILED_HOLD}
     * @param cause the cause, one of the closed set of the hold
     * @param head  the head the landing failed on; {@code null} for a refused push that named no commit
     * @param acts  the acts the hold offers, in order
     * @since 0.1
     */
    @Builder
    public record Failed(String hold, LandingFailureCause cause, @Nullable String head, List<String> acts)
            implements Result {

        /**
         * @throws NullPointerException if the hold, the cause or the acts are {@code null}
         */
        public Failed {
            Objects.requireNonNull(hold, "hold");
            Objects.requireNonNull(cause, "cause");
            acts = List.copyOf(Objects.requireNonNull(acts, "acts"));
        }
    }

    /**
     * The landing was refused during the wait and ends: no hold is shown and no act is offered.
     *
     * @param cause the cause of the refusal, {@value ShortLanding#PULL_REQUEST_HEAD_MISMATCH}
     * @param head  the head the landing was for, which the pull request no longer has
     * @since 0.1
     */
    public record Refused(String cause, String head) implements Result {

        /** @throws NullPointerException if the cause or the head is {@code null} */
        public Refused {
            Objects.requireNonNull(cause, "cause");
            Objects.requireNonNull(head, "head");
        }
    }

    /** The operator gave up the landing; it ends without a commit. */
    public record GivenUp() implements Result {
    }

    /** {@code give_up} is not offered for the kind; the landing keeps its hold. */
    public record GiveUpRefused(String reason) implements Result {

        /** @throws NullPointerException if the reason is {@code null} */
        public GiveUpRefused {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /** The retry decision of a failed landing. */
    public sealed interface RetryDecision permits RetryAllowed, RetryBlocked {
    }

    /** The retry may prepare again. */
    public record RetryAllowed() implements RetryDecision {
    }

    /** The same head failed and the operator gave no act: nothing is started again on its own. */
    public record RetryBlocked(String reason) implements RetryDecision {

        /** @throws NullPointerException if the reason is {@code null} */
        public RetryBlocked {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * Settles the landing from the observation taken on the head. The observation decides first: {@code merged} is
     * {@code landed} whatever a command answered, and an observed failure names its cause. While the pull request is
     * open, a refused push fails the landing; a merge refused because the pull request has another head ends it as
     * {@link Refused}, every other refused merge fails it; and a wait without progress past the stall bound ends as
     * {@code timed_out}.
     *
     * @param input the wait inputs
     * @return the result
     */
    public static Result settle(WaitInput input) {
        Objects.requireNonNull(input, "input");
        var stamped = LandingOutcome.stamp(input.mergeCommandSucceeded(), input.observation());
        return switch (input.observation().observed()) {
            case MERGED -> new Landed(Objects.requireNonNull(stamped.mergeCommitSha(), "mergeCommitSha"));
            case EJECTED -> failed(input, LandingFailureCause.EJECTED);
            case CLOSED -> failed(input, LandingFailureCause.CLOSED);
            case CANCELLED -> failed(input, LandingFailureCause.CANCELLED);
            case TIMED_OUT -> failed(input, LandingFailureCause.TIMED_OUT);
            case OPEN -> settleOpen(input);
        };
    }

    private static Result settleOpen(WaitInput input) {
        if (input.pushRefused()) {
            return failed(input, LandingFailureCause.REFUSED_PUSH);
        }
        if (input.mergeRefusedForOtherHead()) {
            return new Refused(ShortLanding.PULL_REQUEST_HEAD_MISMATCH, input.head());
        }
        if (input.mergeRefused()) {
            return failed(input, LandingFailureCause.REFUSED_MERGE);
        }
        if (stalled(input.lastProgress(), input.now(), input.stallBound())) {
            return failed(input, LandingFailureCause.TIMED_OUT);
        }
        return new Pending();
    }

    /**
     * The exit a result of the wait records in the in-flight view ({@link ShortLandingStates#ended}): a refused
     * landing ends as {@link Exit#REFUSED} and only a failed one, which shows the hold, as {@link Exit#FAILED}.
     *
     * @param result a result of {@link #settle} or {@link #giveUp}
     * @return the exit, or empty while the landing has no end: a pending wait and a refused {@code give_up}
     */
    public static Optional<Exit> exitOf(Result result) {
        Objects.requireNonNull(result, "result");
        return switch (result) {
            case Landed _ -> Optional.of(Exit.LANDED);
            case Left _ -> Optional.of(Exit.LEFT);
            case Failed _ -> Optional.of(Exit.FAILED);
            case Refused _ -> Optional.of(Exit.REFUSED);
            case GivenUp _ -> Optional.of(Exit.GIVEN_UP);
            case Pending _, GiveUpRefused _ -> Optional.empty();
        };
    }

    /**
     * The exit a refusal of {@link ShortLanding} records in the in-flight view: a refused push shows the hold and
     * ends as {@link Exit#FAILED} ({@link #holdOf}); every other refusal ends as {@link Exit#REFUSED}.
     *
     * @param refused the refusal of the prepare and commit
     * @return the exit
     */
    public static Exit exitOf(ShortLanding.Refused refused) {
        Objects.requireNonNull(refused, "refused");
        return LandingFailureCause.REFUSED_PUSH.wireName().equals(refused.cause()) ? Exit.FAILED : Exit.REFUSED;
    }

    /**
     * Whether a queue wait stalled: its last progress lies further back than the bound.
     *
     * @param lastProgress when the queue last showed progress
     * @param now          the moment of the decision
     * @param stallBound   the stall bound of {@code finalize.merge-queue-wait}
     * @return whether more than the bound passed without progress
     */
    public static boolean stalled(Instant lastProgress, Instant now, Duration stallBound) {
        Objects.requireNonNull(lastProgress, "lastProgress");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(stallBound, "stallBound");
        return Duration.between(lastProgress, now).compareTo(stallBound) > 0;
    }

    /**
     * The hold of a refusal of {@link ShortLanding}: a refused push is the hold {@value #LANDING_FAILED_HOLD} with
     * the cause {@code refused_push} and the acts of the kind. Every other refusal is a refusal of the prepare and
     * no hold.
     *
     * @param kind    the kind
     * @param refused the refusal of the prepare and commit
     * @return the hold of a refused push, or empty for any other refusal
     */
    public static Optional<Failed> holdOf(ShortLandingKind kind, ShortLanding.Refused refused) {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(refused, "refused");
        if (!LandingFailureCause.REFUSED_PUSH.wireName().equals(refused.cause())) {
            return Optional.empty();
        }
        return Optional.of(new Failed(LANDING_FAILED_HOLD, LandingFailureCause.REFUSED_PUSH, refused.head(),
                acts(kind)));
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
     * Decides whether a retry of the current head may prepare again. Without the operator's act the head that failed
     * is not started again, so nothing retries a failed head on its own; the operator's {@code retry} allows it, also
     * on the same head, as a landing that only timed out needs.
     *
     * @param failedHead  the head whose landing failed, or {@code null}
     * @param currentHead the head a retry is requested on
     * @param operatorAct whether the operator gave the act {@code retry}
     * @return allowed, or blocked naming the failed head
     */
    public static RetryDecision retry(@Nullable String failedHead, String currentHead, boolean operatorAct) {
        Objects.requireNonNull(currentHead, "currentHead");
        if (!operatorAct && failedHead != null && failedHead.equals(currentHead)) {
            return new RetryBlocked(failedHead);
        }
        return new RetryAllowed();
    }

    /**
     * Applies {@code give_up}: offered for {@code removal} and {@code setup} only, refused for {@code unit}.
     *
     * @param kind the kind
     * @return the given-up result, or a {@link GiveUpRefused} for a {@code unit} landing
     */
    public static Result giveUp(ShortLandingKind kind) {
        Objects.requireNonNull(kind, "kind");
        if (kind == ShortLandingKind.UNIT) {
            return new GiveUpRefused(GIVE_UP_REFUSED);
        }
        return new GivenUp();
    }

    private static Failed failed(WaitInput input, LandingFailureCause cause) {
        return new Failed(LANDING_FAILED_HOLD, cause, input.head(), acts(input.kind()));
    }
}
