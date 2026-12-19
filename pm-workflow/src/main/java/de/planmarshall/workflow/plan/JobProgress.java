/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

import de.planmarshall.core.store.CiWaitRecord;
import de.planmarshall.core.store.JobRecord;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The progress of running work against its budget (Runtime &amp; Interaction Model § Local API; Timeouts &amp;
 * Budgets § CI Wait): a job's elapsed time against {@code budget_seconds}, and an open CI wait's elapsed time against
 * its expected duration from the CI-wait record.
 *
 * @since 0.1
 */
public final class JobProgress {

    private JobProgress() {
    }

    /**
     * The progress of one job.
     *
     * @param jobId         the job id
     * @param status        the job record's status
     * @param state         the state derived from the record, {@code queued}, {@code running}, {@code ended} or
     *                      {@code refused}
     * @param startedAt     the instant its elapsed time starts at
     * @param endedAt       the instant it ended; {@code null} while running
     * @param elapsedMs     the elapsed time in milliseconds
     * @param budgetSeconds the job's budget in seconds
     * @param budgetMs      the job's budget in milliseconds
     * @param remainingMs   the remaining budget in milliseconds, negative when over budget
     * @param finished      whether the job ended
     * @since 0.1
     */
    @Builder
    public record Job(String jobId, JobRecord.Status status, String state, Instant startedAt,
            @Nullable Instant endedAt, long elapsedMs, long budgetSeconds, long budgetMs, long remainingMs,
            boolean finished) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a duration or budget is negative
         */
        public Job {
            Objects.requireNonNull(jobId, "jobId");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(startedAt, "startedAt");
            if (elapsedMs < 0 || budgetSeconds < 1 || budgetMs < 0) {
                throw new IllegalArgumentException("job progress durations must not be negative");
            }
        }
    }

    /**
     * The progress of an open CI wait.
     *
     * @param stateId          the wait's state id
     * @param since            the instant the wait began
     * @param expectedDuration the expected duration of the wait
     * @param elapsedMs        the elapsed time in milliseconds
     * @param expectedMs       the expected duration in milliseconds
     * @param overdue          whether the elapsed time exceeds the expected duration
     * @since 0.1
     */
    @Builder
    public record CiWait(String stateId, Instant since, Duration expectedDuration, long elapsedMs, long expectedMs,
            boolean overdue) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if a duration is negative or the state id is blank
         */
        public CiWait {
            Objects.requireNonNull(stateId, "stateId");
            Objects.requireNonNull(since, "since");
            Objects.requireNonNull(expectedDuration, "expectedDuration");
            if (stateId.isBlank() || expectedDuration.isNegative() || elapsedMs < 0 || expectedMs < 0) {
                throw new IllegalArgumentException("CI wait progress is non-negative and names its state");
            }
        }
    }

    /**
     * Derives the progress of a job at an instant.
     *
     * @param record the job record
     * @param now    the instant of the read
     * @return the progress
     */
    public static Job of(JobRecord record, Instant now) {
        Objects.requireNonNull(record, "record");
        Objects.requireNonNull(now, "now");
        var start = record.spawnedAt() != null ? record.spawnedAt() : record.createdAt();
        var finished = record.endedAt() != null;
        var end = finished ? record.endedAt() : now;
        var elapsed = end.isBefore(start) ? 0L : Duration.between(start, end).toMillis();
        var budgetMs = Math.multiplyExact(record.budgetSeconds(), 1_000L);
        var state = switch (record.status()) {
            case QUEUED -> "queued";
            case RUNNING -> "running";
            case ENDED -> "ended";
            case REFUSED -> "refused";
        };
        return Job.builder()
                .jobId(record.jobId().value())
                .status(record.status())
                .state(state)
                .startedAt(start)
                .endedAt(record.endedAt())
                .elapsedMs(elapsed)
                .budgetSeconds(record.budgetSeconds())
                .budgetMs(budgetMs)
                .remainingMs(budgetMs - elapsed)
                .finished(finished)
                .build();
    }

    /**
     * Derives the progress of an open CI wait at an instant.
     *
     * @param stateId the wait's state id
     * @param record  the CI-wait record
     * @param now     the instant of the read
     * @return the progress
     */
    public static CiWait ciWait(String stateId, CiWaitRecord record, Instant now) {
        Objects.requireNonNull(stateId, "stateId");
        Objects.requireNonNull(record, "record");
        Objects.requireNonNull(now, "now");
        var elapsed = now.isBefore(record.since()) ? 0L : Duration.between(record.since(), now).toMillis();
        var expected = record.expectedDuration().toMillis();
        return CiWait.builder()
                .stateId(stateId)
                .since(record.since())
                .expectedDuration(record.expectedDuration())
                .elapsedMs(elapsed)
                .expectedMs(expected)
                .overdue(elapsed > expected)
                .build();
    }
}
