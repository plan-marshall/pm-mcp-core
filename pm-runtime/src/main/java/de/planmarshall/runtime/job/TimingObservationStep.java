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

import java.io.UncheckedIOException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import de.planmarshall.core.store.BuildTimings.KeyTimings;
import de.planmarshall.core.store.BuildTimings.Residue;
import de.planmarshall.core.store.BuildTimingsStore;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.job.SettlementStep.Outcome;
import de.planmarshall.runtime.job.SettlementStep.Settled;
import de.planmarshall.runtime.job.TimingFeedDecision.Escalate;
import de.planmarshall.runtime.job.TimingFeedDecision.Feed;
import de.planmarshall.runtime.job.TimingFeedDecision.Ignore;

/**
 * The {@code TIMING_OBSERVATION} step of the settlement of a job at its end (PM-EXEC-4, PM-EXEC-6; Job Runtime §
 * Adaptive Timeout Learning): it feeds the learned budget of the run's key, sets its one-shot escalation after a
 * timeout, or leaves the store alone, as {@link TimingFeedRule} decides.
 * <p>
 * The step is registered through the existing replacement seam of
 * {@link JobSettlement#of(de.planmarshall.core.store.JobRecordStore, de.planmarshall.core.service.LockManager,
 * java.util.Map)}, so {@code JobSettlement} and {@link SettlementStep} are not edited:
 * {@code JobSettlement.of(store, lockManager, Map.of(Name.TIMING_OBSERVATION, step))}. The {@link Outcome} of the step
 * reports what it did; a failure of its store that it can name is an {@link Outcome.Failed}, the slot release and
 * job-private cleanup still run after it, and a fault it cannot name is turned into a {@code Failed} by the settlement
 * itself.
 * <p>
 * The step reads its two facts through the seams: the {@link TimingFeedFacts} of the run from the caller's
 * {@code facts} function (the attempts of a warm worker and the deferral of an in-process operation, which the
 * {@link Settled} record does not carry), and the {@link Residue} of the run from {@link ResidueProbe} and
 * {@link ColdStartProbe}. The escalation cap is the caller's, because it is the operator's machine configuration and
 * not a member of the job record. The {@code budget_derivation} of the job stays in the job record, where the fate
 * step writes it, and is in no report and in no representation this step produces.
 *
 * @since 0.1
 */
public final class TimingObservationStep implements SettlementStep {

    /** The report prefix of a run the rule fed nothing for. */
    private static final String NO_OBSERVATION = "no timing observation: ";

    private final BuildTimingsStore store;
    private final ResidueProbe residueProbe;
    private final ColdStartProbe coldStartProbe;
    private final long escalationCapSeconds;
    private final Function<JobRecord, TimingFeedFacts> facts;

    /**
     * @param store               the build timings store of the run's project
     * @param residueProbe        the seam of the worktree's git-ignored build output
     * @param coldStartProbe      the seam of the dependency sync and build-cache invalidation
     * @param escalationCapSeconds the escalation cap {@code C} of the machine configuration, at least 1
     * @param facts               the facts of a run the settled record does not carry
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if the escalation cap is below one second
     */
    public TimingObservationStep(BuildTimingsStore store, ResidueProbe residueProbe, ColdStartProbe coldStartProbe,
            long escalationCapSeconds, Function<JobRecord, TimingFeedFacts> facts) {
        this.store = Objects.requireNonNull(store, "store");
        this.residueProbe = Objects.requireNonNull(residueProbe, "residueProbe");
        this.coldStartProbe = Objects.requireNonNull(coldStartProbe, "coldStartProbe");
        if (escalationCapSeconds < 1) {
            throw new IllegalArgumentException("The escalation cap is at least one second: " + escalationCapSeconds);
        }
        this.escalationCapSeconds = escalationCapSeconds;
        this.facts = Objects.requireNonNull(facts, "facts");
    }

    /**
     * The step of a run whose record carries its own duration: the child wall time of a process run. A worker's
     * durations are decided by its form — a fresh worker's is the run's, a warm worker's are its attempts' — and this
     * record-only view cannot tell them apart, so a worker settled through this factory is ignored rather than fed the
     * wall time of its whole run. Register a worker through
     * {@link #TimingObservationStep(BuildTimingsStore, ResidueProbe, ColdStartProbe, long, Function)} with
     * {@link TimingFeedFacts#of(Duration)} for a fresh worker and {@link TimingFeedFacts#ofWarmAttempts(List)} for a
     * warm one. An in-process operation has no process instant either, so its caller supplies the measured duration the
     * same way.
     *
     * @param store                the build timings store of the run's project
     * @param residueProbe         the seam of the worktree's git-ignored build output
     * @param coldStartProbe       the seam of the dependency sync and build-cache invalidation
     * @param escalationCapSeconds the escalation cap {@code C} of the machine configuration
     * @return the step
     */
    public static TimingObservationStep of(BuildTimingsStore store, ResidueProbe residueProbe,
            ColdStartProbe coldStartProbe, long escalationCapSeconds) {
        return new TimingObservationStep(store, residueProbe, coldStartProbe, escalationCapSeconds,
                TimingObservationStep::factsOf);
    }

    /**
     * The facts a record carries: the child wall time of a process run is its spawn-to-exit duration. A worker's
     * durations are decided by its form, which this record-only view cannot read — a fresh worker's is the run's, a warm
     * worker's are its attempts' — so a worker settled through this factory is ignored rather than fed a figure that may
     * be the idle time between its tasks. The assembly registers a worker through the facts-function constructor, with
     * {@link TimingFeedFacts#of(Duration)} for a fresh worker and {@link TimingFeedFacts#ofWarmAttempts(List)} for a
     * warm one; an in-process operation supplies its measured duration the same way.
     *
     * @param job the record of the run
     * @return the facts of the run
     */
    public static TimingFeedFacts factsOf(JobRecord job) {
        var jobRecord = Objects.requireNonNull(job, "job");
        if (jobRecord.kind() == JobId.Kind.LLM) {
            return TimingFeedFacts.none();
        }
        var spawnedAt = jobRecord.spawnedAt();
        var endedAt = jobRecord.endedAt();
        if (spawnedAt != null && endedAt != null) {
            // the spawn-to-exit interval the baseline records; child_wall_ms measures from the process start
            var measured = Duration.between(spawnedAt, endedAt);
            return measured.compareTo(Duration.ofSeconds(1)) < 0 ? TimingFeedFacts.none()
                    : TimingFeedFacts.of(measured);
        }
        var childWallMs = jobRecord.childWallMs();
        return childWallMs == null || childWallMs < 1 ? TimingFeedFacts.none()
                : TimingFeedFacts.of(Duration.ofMillis(childWallMs));
    }

    @Override
    public Name name() {
        return Name.TIMING_OBSERVATION;
    }

    @Override
    public Outcome run(Settled settled) {
        var job = settled.job();
        var decision = TimingFeedRule.decide(job, Objects.requireNonNull(facts.apply(job), "facts"));
        return switch (decision) {
            case Ignore(var reason) -> ignored(job, reason);
            case Escalate() -> escalate(job);
            case Feed(var durations) -> observe(job, durations);
        };
    }

    /**
     * Reports an ignored run and clears the key's one-shot escalation when the run finished: the specification makes the
     * next finished run clear it, whatever that run feeds, and a run whose whole duration a rate limit deferred (or a
     * worker that ended without a closed attempt) feeds nothing. A job that ended without a process, as one whose tree
     * could not be prepared, is no finished run of its key.
     *
     * @param job    the settled record of the run
     * @param reason why the run feeds nothing
     * @return what the step did
     */
    private Outcome ignored(JobRecord job, String reason) {
        if (job.status() != Status.ENDED || TimingFeedRule.hasFixedBudget(job) || job.endedAt() == null
                || job.execution() == JobRecord.Execution.PROCESS && job.spawnedAt() == null) {
            return new Outcome.Done(NO_OBSERVATION + reason);
        }
        try {
            var cleared = store.clearEscalation(job.budgetKey()).isPresent();
            return new Outcome.Done(cleared
                    ? NO_OBSERVATION + reason + "; the escalation is cleared"
                    : NO_OBSERVATION + reason);
        } catch (UncheckedIOException | StoreRefusal e) {
            return new Outcome.Failed("the escalation of %s was not cleared: %s".formatted(job.budgetKey(),
                    e.getMessage()));
        }
    }

    /**
     * Feeds the learned baseline of the run's key, once per measured duration.
     *
     * @param job       the settled record of the run
     * @param durations the measured durations, in the run's order
     * @return what the step did
     */
    private Outcome observe(JobRecord job, List<Duration> durations) {
        var key = job.budgetKey();
        var endedAt = job.endedAt();
        if (endedAt == null) {
            return new Outcome.Done(NO_OBSERVATION + "the run recorded no end instant");
        }
        try {
            var residue = ResidueClassifier.classify(job, residueProbe, coldStartProbe,
                    previousObservation(key).orElse(null));
            for (var duration : durations) {
                store.observe(key, duration, residue, endedAt);
            }
            var measured = durations.size() == 1 ? durations.getFirst().toString()
                    : durations.size() + " attempts (" + durations.stream().map(Duration::toString)
                    .collect(Collectors.joining(", ")) + ")";
            return new Outcome.Done("observed %s %s of %s".formatted(residue.wireName(), measured, key));
        } catch (UncheckedIOException | StoreRefusal e) {
            return new Outcome.Failed("the timing observation of %s failed: %s".formatted(key, e.getMessage()));
        }
    }

    /**
     * Sets the one-shot escalation of the run's key.
     *
     * @param job the settled record of a timed-out run
     * @return what the step did
     */
    private Outcome escalate(JobRecord job) {
        var key = job.budgetKey();
        try {
            var timings = store.escalate(key, job.budgetSeconds(), escalationCapSeconds);
            return new Outcome.Done("escalated %s to %s seconds".formatted(key, timings.escalationSeconds()));
        } catch (UncheckedIOException | StoreRefusal e) {
            return new Outcome.Failed("the escalation of %s failed: %s".formatted(key, e.getMessage()));
        }
    }

    /**
     * @param key the budget key of the run
     * @return the instant of the key's previous finished run; empty before the first observation
     * @throws StoreRefusal         if the store is in another format version or unreadable
     * @throws UncheckedIOException if the store exists and cannot be read
     */
    private Optional<Instant> previousObservation(String key) {
        return store.timings(key).map(KeyTimings::lastObservedAt);
    }
}
