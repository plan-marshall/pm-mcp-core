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
import java.util.List;
import java.util.Objects;

/**
 * What a finished run does to the learned budget of its key (Job Runtime § Adaptive Timeout Learning): it feeds the
 * learned baseline with the measured durations, it sets the one-shot escalation of the key, or it is ignored.
 * <p>
 * A {@link Feed} carries one duration per fed run: a finished run is one, a warm worker is one per attempt that closed
 * its task. No fed duration is below the one second the store records, and an ignored run carries no duration at all,
 * so the store never sees a run the rule did not measure.
 *
 * @since 0.1
 */
public sealed interface TimingFeedDecision {

    /**
     * The run feeds the learned baseline of its key, once per measured duration.
     *
     * @param durations the durations the baseline is fed with, in the run's order, at least one and each at least one
     *                  second
     * @since 0.1
     */
    record Feed(List<Duration> durations) implements TimingFeedDecision {

        /**
         * @throws NullPointerException     if the durations are {@code null}
         * @throws IllegalArgumentException if no duration is given or one is below one second
         */
        public Feed {
            durations = List.copyOf(Objects.requireNonNull(durations, "durations"));
            if (durations.isEmpty()) {
                throw new IllegalArgumentException("A feed carries at least one duration");
            }
            for (var duration : durations) {
                if (Objects.requireNonNull(duration, "duration").compareTo(Duration.ofSeconds(1)) < 0) {
                    throw new IllegalArgumentException("A fed duration is at least one second: " + duration);
                }
            }
        }

        /**
         * @param durations the durations the baseline is fed with
         * @return the feed of those durations
         */
        public static Feed of(Duration... durations) {
            return new Feed(List.of(durations));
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
