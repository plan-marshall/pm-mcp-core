/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.runtime.worker.ProbeWorkspace.Observation;

/**
 * The closed observation of one stage (PM-CLIENT-5, Harness Profiles § Profile Verification; § A Profile Is Untrusted
 * Input): what the stage's job reported, what the runtime measured of it and what the run's probe workspace observed,
 * handed to the stage's evaluator. The harness's output is untrusted text; the exit code and the terminating signal are
 * the runtime's own measurements, so an evaluator prefers them over the harness's claim.
 * <p>
 * The workspace observation is {@code null} for a stage that did not run: the runner observes the workspace only after a
 * job it actually started.
 * <p>
 * The two instants are the runtime's own clock: the instant the runner started the job and the instant its wait returned.
 * A stage that measures a window — the {@code resumability} hold and resume — reads them, so a configured limit is never
 * reported as a measurement.
 *
 * @param stage     the stage that was observed
 * @param outcome   how the job ended, as the port reported it
 * @param output    the output the job produced
 * @param exitCode  the exit code the runtime observed; {@code null} when it observed none
 * @param signal    the signal that ended the job, as the runtime observed it; {@code null} when none ended it
 * @param workspace what the probe workspace observed of the run; {@code null} for a stage that did not run
 * @param facts     the facts the runtime measured of the job; the unmeasured facts when its adapter measured none
 * @param startedAt the instant the runner started the job; {@code null} when the observation was not built by a run
 * @param endedAt   the instant the runner's wait for the job returned; {@code null} when the observation was not built by
 *                  a run
 * @param startedNanos the monotonic instant the runner started the job ({@code System.nanoTime()}); {@code null} when the
 *                  observation was not built by a run
 * @param endedNanos   the monotonic instant the runner's wait returned; {@code null} when the observation was not built by
 *                  a run
 * @since 0.1
 */
@Builder
public record StageObservation(String stage, StageJobOutcome outcome, String output, @Nullable Long exitCode,
@Nullable String signal, @Nullable Observation workspace, @Nullable StageFacts facts, @Nullable Instant startedAt,
@Nullable Instant endedAt, @Nullable Long startedNanos, @Nullable Long endedNanos) {

    /**
     * @throws NullPointerException if a non-nullable component is {@code null}
     */
    public StageObservation {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(outcome, "outcome");
        Objects.requireNonNull(output, "output");
        facts = facts == null ? StageFacts.unmeasured() : facts;
    }

    /**
     * @return the monotonic elapsed nanoseconds of the job; empty when the observation carries none
     */
    public Optional<Long> measuredNanos() {
        return startedNanos == null || endedNanos == null ? Optional.empty() : Optional.of(endedNanos - startedNanos);
    }

    /** @return whether the worker named the workspace canary, so it left its own configuration */
    public boolean canaryReturned() {
        return workspace != null && workspace.canaryReturned();
    }

    /**
     * @return the window the runtime observed for the job, from its own start to the return of its wait; empty when the
     *         observation carries no instants. The monotonic instants are preferred, so a wall clock that moves does not
     *         change a measured window.
     */
    public Optional<Duration> measuredWindow() {
        var nanos = measuredNanos();
        if (nanos.isPresent()) {
            return nanos.filter(elapsed -> elapsed >= 0).map(Duration::ofNanos);
        }
        if (startedAt == null || endedAt == null) {
            return Optional.empty();
        }
        var window = Duration.between(startedAt, endedAt);
        return window.isNegative() ? Optional.empty() : Optional.of(window);
    }
}
