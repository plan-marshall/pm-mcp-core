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
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord.Attempt;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.store.JobId.Kind;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.runtime.job.TimingFeedDecision.Escalate;
import de.planmarshall.runtime.job.TimingFeedDecision.Feed;
import de.planmarshall.runtime.job.TimingFeedDecision.Ignore;

/**
 * Which finished run feeds the learned baseline of the adaptive timeout (Job Runtime § Adaptive Timeout Learning): a
 * pure decision over the settled {@link JobRecord} and the {@link TimingFeedFacts} the settlement does not carry.
 * <p>
 * The rules, in the order they are decided:
 * <ol>
 * <li>A {@code killed} or {@code cancelled} run never feeds a baseline, and neither does a job refused before it ran:
 * none of them measured the time the work takes.</li>
 * <li>A key whose budget is fixed is never learned and never escalated: a {@code project_script} job's enrolled
 * maximum, and a probe's compiled budget, which the Timeouts &amp; Budgets Specification states for both.</li>
 * <li>A {@code timed_out} run is a non-finish: its duration is unknown, so it never feeds a baseline and sets the
 * one-shot escalation of its key instead, which the next finished run clears.</li>
 * <li>A worker (kind {@code llm}) feeds only successful work. A warm worker feeds with the duration of its attempt
 * that closed its task, from the task's offer to the attempt's end, so its idle time between tasks never counts; a
 * warm attempt that ended any other way fed nothing. A fresh worker feeds with its spawn-to-exit duration when it
 * ended {@code succeeded}.</li>
 * <li>Every other finished run feeds with its measured duration, whatever its exit code. An in-process operation's
 * duration is its measured time less the time it spent deferred by a provider rate limit.</li>
 * </ol>
 * <p>
 * A run whose duration is unknown or below the one second the store records is ignored, never fed with a guess: the
 * reason of the {@link Ignore} is the decision's report.
 *
 * @since 0.1
 */
@UtilityClass
public class TimingFeedRule {

    /** The implicit key prefix of a probe job, whose budget is compiled per probe and never learned. */
    private static final String PROBE_KEY_PREFIX = "probe:";

    /** The shortest duration the build timings store records, which the store itself enforces. */
    private static final Duration MINIMUM_DURATION = Duration.ofSeconds(1);

    /**
     * Decides what a finished run does to the learned budget of its key.
     *
     * @param job   the settled record of the run
     * @param facts the facts the settled record does not carry
     * @return feed the baseline, escalate the key, or ignore the run
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the record carries no fate, so it is no finished run
     */
    public static TimingFeedDecision decide(JobRecord job, TimingFeedFacts facts) {
        Objects.requireNonNull(job, "job");
        Objects.requireNonNull(facts, "facts");
        var fate = job.fate();
        if (fate == null) {
            throw new IllegalArgumentException("A finished run carries its fate: " + job.jobId());
        }
        if (fate == Fate.KILLED || fate == Fate.CANCELLED) {
            return new Ignore("a " + fate.wireName() + " run never feeds a baseline");
        }
        if (fate == Fate.REFUSED) {
            return new Ignore("a refused job never ran");
        }
        if (hasFixedBudget(job)) {
            return new Ignore("the budget of the key is fixed by its kind");
        }
        if (fate == Fate.TIMED_OUT) {
            return new Escalate();
        }
        if (job.kind() == Kind.LLM) {
            return worker(job, facts);
        }
        return feed(measured(job, facts));
    }

    /**
     * The rule of a worker: the attempt of a warm worker decides on its own, a fresh worker on its run.
     *
     * @param job   the settled record of the worker
     * @param facts the facts of the run
     * @return the decision of the run
     */
    private static TimingFeedDecision worker(JobRecord job, TimingFeedFacts facts) {
        var attempt = facts.warmAttempt();
        if (attempt != null) {
            var duration = attemptDuration(attempt);
            if (duration == null) {
                return new Ignore("the attempt ended without closing the task");
            }
            return feed(duration);
        }
        if (job.fate() != Fate.SUCCEEDED) {
            return new Ignore("a worker feeds only successful work");
        }
        return feed(facts.elapsed());
    }

    /**
     * @param attempt the attempt of a warm worker
     * @return the duration from the task's offer to the attempt's end; {@code null} when the attempt did not close the
     *         task or measured no duration
     */
    private static @Nullable Duration attemptDuration(Attempt attempt) {
        if (attempt.end() != AttemptEnd.CLOSED || attempt.endedAt() == null) {
            return null;
        }
        return Duration.between(attempt.offeredAt(), attempt.endedAt());
    }

    /**
     * The duration of a run that is no worker: its measured duration, less the rate-limit deferral of an in-process
     * operation.
     *
     * @param job   the settled record of the run
     * @param facts the facts of the run
     * @return the duration the baseline is fed with; {@code null} when the run measured none
     */
    private static @Nullable Duration measured(JobRecord job, TimingFeedFacts facts) {
        var elapsed = facts.elapsed();
        if (elapsed == null) {
            return null;
        }
        return job.execution() == Execution.IN_PROCESS ? elapsed.minus(facts.rateLimitDeferred()) : elapsed;
    }

    /**
     * @param duration the duration a run measured; {@code null} when it measured none
     * @return the feed of a measured run, or the ignore of a run whose duration the store cannot record
     */
    private static TimingFeedDecision feed(@Nullable Duration duration) {
        if (duration == null) {
            return new Ignore("the run measured no duration");
        }
        if (duration.isZero() || duration.isNegative()) {
            return new Ignore("the deferral covers the whole run");
        }
        if (duration.compareTo(MINIMUM_DURATION) < 0) {
            return new Ignore("the run measured less than a second");
        }
        return new Feed(duration);
    }

    /**
     * @param job the settled record of the run
     * @return whether the budget of the run's key is fixed, so the key is never learned or escalated
     */
    private static boolean hasFixedBudget(JobRecord job) {
        return job.kind() == Kind.PROJECT_SCRIPT || job.budgetKey().startsWith(PROBE_KEY_PREFIX);
    }
}
