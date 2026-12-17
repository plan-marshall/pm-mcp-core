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
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import lombok.experimental.UtilityClass;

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
 * <li>A worker (kind {@code llm}) feeds only successful work. A warm worker feeds with the duration of every attempt
 * that closed its task, from the task's offer to the attempt's end, so its idle time between tasks never counts; an
 * attempt that ended any other way fed nothing. A fresh worker feeds with its spawn-to-exit duration when it ended
 * {@code succeeded}.</li>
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
     * @return feed the baseline once per measured duration, escalate the key, or ignore the run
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
        return feed(job.execution() == Execution.IN_PROCESS && facts.elapsed() != null
                ? Optional.of(facts.elapsed().minus(facts.rateLimitDeferred()))
                : Optional.ofNullable(facts.elapsed()));
    }

    /**
     * The rule of a worker: the attempts of a warm worker decide on their own, a fresh worker on its run.
     *
     * @param job   the settled record of the worker
     * @param facts the facts of the run
     * @return the decision of the run
     */
    private static TimingFeedDecision worker(JobRecord job, TimingFeedFacts facts) {
        var attempts = facts.warmAttempts();
        if (!attempts.isEmpty()) {
            var closed = new ArrayList<Duration>();
            var endedOtherwise = false;
            for (var attempt : attempts) {
                var duration = attemptDuration(attempt);
                if (duration.isPresent()) {
                    closed.add(duration.get());
                } else {
                    endedOtherwise = true;
                }
            }
            var fed = feedable(closed);
            if (!fed.isEmpty()) {
                return new Feed(fed);
            }
            return new Ignore(endedOtherwise ? "the attempt ended without closing the task"
                    : "the run measured less than a second");
        }
        if (job.fate() != Fate.SUCCEEDED) {
            return new Ignore("a worker feeds only successful work");
        }
        return feed(Optional.ofNullable(facts.elapsed()));
    }

    /**
     * @param attempt the attempt of a warm worker
     * @return the duration from the task's offer to the attempt's end; empty when the attempt did not close the task
     */
    private static Optional<Duration> attemptDuration(Attempt attempt) {
        if (attempt.end() != AttemptEnd.CLOSED || attempt.endedAt() == null) {
            return Optional.empty();
        }
        return Optional.of(Duration.between(attempt.offeredAt(), attempt.endedAt()));
    }

    /**
     * @param durations the durations a run measured
     * @return those the store records, in their order
     */
    private static List<Duration> feedable(List<Duration> durations) {
        return durations.stream().filter(duration -> duration.compareTo(MINIMUM_DURATION) >= 0).toList();
    }

    /**
     * @param duration the duration a run measured; empty when it measured none
     * @return the feed of a measured run, or the ignore of a run whose duration the store cannot record
     */
    private static TimingFeedDecision feed(Optional<Duration> duration) {
        if (duration.isEmpty()) {
            return new Ignore("the run measured no duration");
        }
        var measured = duration.get();
        if (measured.isZero() || measured.isNegative()) {
            return new Ignore("the deferral covers the whole run");
        }
        if (measured.compareTo(MINIMUM_DURATION) < 0) {
            return new Ignore("the run measured less than a second");
        }
        return Feed.of(measured);
    }

    /**
     * @param job the settled record of the run
     * @return whether the budget of the run's key is fixed, so the key is never learned or escalated
     */
    static boolean hasFixedBudget(JobRecord job) {
        return job.kind() == Kind.PROJECT_SCRIPT || job.kind() == Kind.SPEECH
                || job.budgetKey().startsWith(PROBE_KEY_PREFIX);
    }
}
