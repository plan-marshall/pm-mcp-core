/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import java.util.Objects;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One observation of a plan's recorded pull request, the {@code pm-workflow} record onto which the assembly maps the
 * CI provider's observation (Phase Workflows § Merge Path items 1 and 6; State Catalogue § {@code finalize.merge-gate},
 * {@code finalize.adopt-pr}, {@code finalize.open-pr}).
 * <p>
 * The record is a value: the routing, gate entry and adoption decisions read it and never observe the provider
 * themselves. An observation that cannot be made is {@link State#UNAVAILABLE} and decides neither of the terminal
 * states.
 *
 * @param state               the observed pull-request state
 * @param headSha             the pull request's head commit; {@code null} when unavailable
 * @param baseBranch          the pull request's base branch; {@code null} when unavailable
 * @param mergeQueueRequired  whether the forge requires the merge queue; {@code null} when the forge states none
 * @param mergedHeadSha       the head commit the pull request merged with; {@code null} unless merged
 * @since 0.1
 */
@Builder
public record PullRequestObservation(State state, @Nullable String headSha, @Nullable String baseBranch,
@Nullable Boolean mergeQueueRequired, @Nullable String mergedHeadSha) {

    /** The closed observed states of a pull request. */
    public enum State {
        /** The pull request is open. */
        OPEN("open"),
        /** The pull request is closed without merging. */
        CLOSED("closed"),
        /** The pull request is merged. */
        MERGED("merged"),
        /** The observation could not be made; it decides neither. */
        UNAVAILABLE("unavailable");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the state */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * @throws NullPointerException if the state is {@code null}
     */
    public PullRequestObservation {
        Objects.requireNonNull(state, "state");
    }

    /** @return whether the observation can decide anything */
    public boolean available() {
        return state != State.UNAVAILABLE;
    }

    /**
     * @param baseBranch the plan's base branch
     * @return whether the pull request was retargeted to another base
     */
    public boolean retargetedFrom(String baseBranch) {
        Objects.requireNonNull(baseBranch, "baseBranch");
        return state != State.UNAVAILABLE && this.baseBranch != null && !this.baseBranch.equals(baseBranch);
    }
}
