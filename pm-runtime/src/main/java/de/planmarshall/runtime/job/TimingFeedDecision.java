/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import java.time.Duration;
import java.util.Objects;

/**
 * What a finished run does to the learned budget of its key (Job Runtime § Adaptive Timeout Learning): it feeds the
 * learned baseline with its duration, it sets the one-shot escalation of the key, or it is ignored.
 * <p>
 * A {@link Feed} never carries a zero duration and an ignored run never carries a duration at all, so the store never
 * sees a run the rule did not measure: a duration the rule could not measure is an {@link Ignore} with its reason.
 *
 * @since 0.1
 */
public sealed interface TimingFeedDecision {

    /**
     * The run feeds the learned baseline of its key.
     *
     * @param duration the duration the baseline is fed with, at least one second
     * @since 0.1
     */
    record Feed(Duration duration) implements TimingFeedDecision {

        /**
         * @throws NullPointerException     if the duration is {@code null}
         * @throws IllegalArgumentException if the duration is below one second
         */
        public Feed {
            Objects.requireNonNull(duration, "duration");
            if (duration.compareTo(Duration.ofSeconds(1)) < 0) {
                throw new IllegalArgumentException("A fed duration is at least one second: " + duration);
            }
        }
    }

    /**
     * The run is a non-finish: it sets the one-shot escalation of its key for the next run and feeds no baseline.
     *
     * @since 0.1
     */
    record Escalate() implements TimingFeedDecision {
    }

    /**
     * The run leaves the store alone. The reason is the report of the decision, never a store state.
     *
     * @param reason why the run feeds nothing
     * @since 0.1
     */
    record Ignore(String reason) implements TimingFeedDecision {

        /** @throws NullPointerException if the reason is {@code null} */
        public Ignore {
            Objects.requireNonNull(reason, "reason");
        }
    }
}
