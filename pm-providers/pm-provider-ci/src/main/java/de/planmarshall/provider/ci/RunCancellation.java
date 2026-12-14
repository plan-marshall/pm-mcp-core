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

import java.util.List;
import java.util.Objects;

/**
 * The answer of {@code ci.cancel-run}: the runs of one head commit, split by what the cancel did with each of them.
 * <p>
 * Only a run of the named head that is still in progress or queued is cancelled. A run that has already finished is
 * reported as finished and is never touched, a run of another head is not listed at all, and a run the forge refuses
 * to cancel is reported with its cause - never silently dropped, so the caller sees what still runs.
 *
 * @param cancelled   the runs this call cancelled
 * @param finished    the runs of the head that had already finished
 * @param uncancelled the runs of the head that were in progress or queued but could not be cancelled, each with its
 *                    cause
 * @since 0.1
 */
public record RunCancellation(List<RunCancellation.Run> cancelled, List<RunCancellation.Run> finished,
List<RunCancellation.Uncancelled> uncancelled) {

    /**
     * @param cancelled   the cancelled runs
     * @param finished    the finished runs
     * @param uncancelled the uncancelled runs
     */
    public RunCancellation {
        cancelled = List.copyOf(Objects.requireNonNull(cancelled, "cancelled"));
        finished = List.copyOf(Objects.requireNonNull(finished, "finished"));
        uncancelled = List.copyOf(Objects.requireNonNull(uncancelled, "uncancelled"));
    }

    /**
     * One run of the head.
     *
     * @param id   the provider's run id
     * @param name the run's name, empty when the provider gives none
     */
    public record Run(String id, String name) {

        /**
         * @param id   the id
         * @param name the name
         */
        public Run {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("a run carries its id");
            }
            Objects.requireNonNull(name, "name");
        }
    }

    /**
     * One run that could not be cancelled.
     *
     * @param id    the provider's run id
     * @param name  the run's name, empty when the provider gives none
     * @param cause the provider's reason, never blank
     */
    public record Uncancelled(String id, String name, String cause) {

        /**
         * @param id    the id
         * @param name  the name
         * @param cause the cause
         */
        public Uncancelled {
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("a run carries its id");
            }
            Objects.requireNonNull(name, "name");
            if (cause == null || cause.isBlank()) {
                throw new IllegalArgumentException("an uncancelled run carries its cause");
            }
        }
    }
}
