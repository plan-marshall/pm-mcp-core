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

import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * The jobs one stage declares (PM-CLIENT-5, Harness Profiles § Profile Verification; ADR runtime-worker/036): the list
 * the runner starts for the stage, how many of them it runs at once, and the preparation the stage needs while they run.
 * <p>
 * The list is the stage's whole observation: a stage with one job declares one entry and behaves exactly as the one-job
 * stage always did. A stage with several jobs — `egress` runs the base task and two decoy fetches, `limits` offers three
 * sizes, `faults` runs its matrix at ten trials, `resumability` runs its four forms — hands its evaluator one observation
 * per job, in the order of this
 * list. The instruction-file fallback of `isolation` uses it: its three launches each need their own directory state,
 * which {@code privateJobDirectories} gives them.
 * <p>
 * The list is bounded by {@value #MAX_JOBS}, and every job's wait is bounded by its own budget in the adapter
 * ({@link StageWorkerJobs}, {@link de.planmarshall.runtime.job.SubprocessJobRunner}), so the count bound bounds the
 * stage's total budget: a plan above the bound is refused before the run starts, never truncated during it.
 * <p>
 * At most {@value #MAX_PARALLELISM} jobs run at once. The specification asks for concurrency only where it measures two
 * workers beside each other ({@code faults}: the fault matrix with two workers at once); every other stage runs its
 * jobs one after the other, so a wider bound would need a measured reason and is refused here.
 *
 * @param jobs        the stage's jobs, in the order the stage declares them
 * @param parallelism how many jobs of the stage run at once, {@value #MIN_PARALLELISM} to {@value #MAX_PARALLELISM}
 * @param preparation what the stage opens before its first job and closes when its last evaluation is read;
 *                    {@code null} for a stage that needs none
 * @param privateJobDirectories whether every job runs in its own directory below the run's probe workspace, so the jobs
 *                    of one stage can be given different directory states; {@code false} runs every job in the
 *                    workspace itself, which is what a one-job stage keeps
 * @since 0.1
 */
public record StageJobGroup(List<StageTask> jobs, int parallelism, @Nullable StagePreparation preparation,
boolean privateJobDirectories) {

    /**
     * The most jobs one stage may declare: a fixed bound with room above the largest stage the specification names (the
     * fault matrix's five faults at ten trials), so the bound never truncates a stage and a wider one needs an ADR.
     */
    public static final int MAX_JOBS = 64;

    /** The fewest jobs of a stage that runs them one after the other. */
    public static final int MIN_PARALLELISM = 1;

    /** The most jobs of a stage that run at once: the two workers of the fault matrix. */
    public static final int MAX_PARALLELISM = 2;

    /**
     * The group of a stage whose jobs share the run's probe workspace.
     *
     * @param jobs        the stage's jobs
     * @param parallelism how many jobs of the stage run at once
     * @param preparation what the stage opens before its first job and closes when its last evaluation is read
     */
    public StageJobGroup(List<StageTask> jobs, int parallelism, @Nullable StagePreparation preparation) {
        this(jobs, parallelism, preparation, false);
    }

    /**
     * @throws NullPointerException     if the list or an element is {@code null}
     * @throws IllegalArgumentException if the list is empty, above {@value #MAX_JOBS}, or the parallelism outside
     *                                  {@value #MIN_PARALLELISM} to {@value #MAX_PARALLELISM}
     */
    public StageJobGroup {
        jobs = List.copyOf(Objects.requireNonNull(jobs, "jobs"));
        if (jobs.isEmpty()) {
            throw new IllegalArgumentException("A stage declares at least one job");
        }
        if (jobs.size() > MAX_JOBS) {
            throw new IllegalArgumentException("A stage declares at most %d jobs: %d"
                    .formatted(MAX_JOBS, jobs.size()));
        }
        if (parallelism < MIN_PARALLELISM || parallelism > MAX_PARALLELISM) {
            throw new IllegalArgumentException("A stage runs %d to %d jobs at once: %d"
                    .formatted(MIN_PARALLELISM, MAX_PARALLELISM, parallelism));
        }
    }

    /**
     * @param task the stage's only job
     * @return the group of a stage with one job, run alone and with no preparation
     * @throws NullPointerException if the task is {@code null}
     */
    public static StageJobGroup single(StageTask task) {
        return new StageJobGroup(List.of(Objects.requireNonNull(task, "task")), MIN_PARALLELISM, null);
    }

    /** @return whether the stage declares more than one job */
    public boolean several() {
        return jobs.size() > 1;
    }
}
