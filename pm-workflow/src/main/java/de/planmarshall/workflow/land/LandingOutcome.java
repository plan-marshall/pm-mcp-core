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

import java.util.Objects;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

/**
 * The stamped outcome of a landing (Model Work § Epic Landing; State Catalogue § {@code epic.landing}): a
 * landing is stamped {@code landed} only from the provider's observed pull-request state ({@code merged}, with the
 * merge commit on the base branch), never from a merge command's return value or exit code. The observed outcomes
 * {@code merged}, {@code ejected}, {@code closed}, {@code cancelled} and {@code timed_out} map to the exits of
 * {@code epic.landing}: {@code merged} to {@code succeeded}, and {@code ejected}, {@code closed}, {@code cancelled}
 * and {@code timed_out} to {@code failed}; {@code open} has no exit yet and {@code merged} without its merge commit
 * is refused. {@code timed_out} is a
 * no-verdict outcome of the stall-bounded queue wait; it is not a landing verdict and never lands.
 * <p>
 * Short landings of {@code PLAN-CL-82} share this type, so the epic's landing and a short landing are stamped by one
 * rule.
 *
 * @since 0.1
 */
@UtilityClass
public class LandingOutcome {

    /** The observed pull-request state the landing reads. */
    public enum Observed {
        /** The pull request is still open: not landed. */
        OPEN("open"),
        /** The provider observed the pull request merged; landed when the merge commit is named. */
        MERGED("merged"),
        /** The merge queue ejected the pull request: failed. */
        EJECTED("ejected"),
        /** The pull request was closed without a merge: failed. */
        CLOSED("closed"),
        /** The landing was cancelled: failed. */
        CANCELLED("cancelled"),
        /** The stall-bounded queue wait timed out without a verdict: failed. */
        TIMED_OUT("timed_out");

        private final String wireName;

        Observed(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the value in the facts */
        public String wireName() {
            return wireName;
        }
    }

    /** The exit of {@code epic.landing}. */
    public enum Exit {
        /** The landing landed: the observed {@code merged} outcome with its merge commit. */
        SUCCEEDED("succeeded"),
        /** The landing failed: {@code ejected}, {@code closed}, {@code cancelled} or {@code timed_out}. */
        FAILED("failed");

        private final String wireName;

        Exit(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the exit in the specification */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The provider's observation of the landing pull request.
     *
     * @param observed       the observed pull-request state
     * @param mergeCommitSha the merge commit on the base branch, or {@code null} when the observation names none
     */
    public record Observation(Observed observed, @Nullable String mergeCommitSha) {

        /**
         * @throws NullPointerException if the observed state is {@code null}
         */
        public Observation {
            Objects.requireNonNull(observed, "observed");
        }
    }

    /**
     * The stamped landing outcome.
     *
     * @param landed                  whether the landing is stamped {@code landed}
     * @param observed                the observed pull-request state
     * @param mergeCommitSha          the merge commit on the base branch, or {@code null}
     * @param exit                    the exit of {@code epic.landing}, or {@code null} while the observation is open
     * @param mergeCommandSucceeded   what the merge command reported; recorded, never used to stamp the landing
     */
    @Builder
    public record Outcome(boolean landed, Observed observed, @Nullable String mergeCommitSha, @Nullable Exit exit,
    boolean mergeCommandSucceeded) {

        /**
         * @throws NullPointerException if the observed state is {@code null}
         */
        public Outcome {
            Objects.requireNonNull(observed, "observed");
        }
    }

    /**
     * Stamps the landing from the provider's observation. The merge command's return value is recorded and never
     * decides {@code landed}: only an observed {@code merged} with a merge commit is landed.
     *
     * @param mergeCommandSucceeded whether the merge command reported success
     * @param observation            the provider's observation
     * @return the stamped outcome
     */
    public static Outcome stamp(boolean mergeCommandSucceeded, Observation observation) {
        Objects.requireNonNull(observation, "observation");
        return switch (observation.observed()) {
            case MERGED -> hasCommit(observation)
                    ? new Outcome(true, Observed.MERGED, observation.mergeCommitSha(), Exit.SUCCEEDED,
                    mergeCommandSucceeded)
                    : throwMissingMergeCommit();
            case EJECTED -> new Outcome(false, Observed.EJECTED, null, Exit.FAILED, mergeCommandSucceeded);
            case CLOSED -> new Outcome(false, Observed.CLOSED, null, Exit.FAILED, mergeCommandSucceeded);
            case CANCELLED -> new Outcome(false, Observed.CANCELLED, null, Exit.FAILED, mergeCommandSucceeded);
            case TIMED_OUT -> new Outcome(false, Observed.TIMED_OUT, null, Exit.FAILED, mergeCommandSucceeded);
            case OPEN -> new Outcome(false, Observed.OPEN, observation.mergeCommitSha(), null, mergeCommandSucceeded);
        };
    }

    private static Outcome throwMissingMergeCommit() {
        throw new IllegalArgumentException("A merged observation names its merge commit on the base branch");
    }

    private static boolean hasCommit(Observation observation) {
        return observation.mergeCommitSha() != null && !observation.mergeCommitSha().isBlank();
    }
}
