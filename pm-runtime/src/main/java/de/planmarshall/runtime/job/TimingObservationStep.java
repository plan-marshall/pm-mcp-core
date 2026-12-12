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
import java.util.Objects;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.BuildTimings.KeyTimings;
import de.planmarshall.core.store.BuildTimings.Residue;
import de.planmarshall.core.store.BuildTimingsStore;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.job.SettlementStep.Name;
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
 * reports what it did; a failure of its store that it can name is an {@link Outcome.Failed}, which stops the
 * settlement, and a fault it cannot name is turned into a {@code Failed} by the settlement itself.
 * <p>
 * The step reads its two facts through the seams: the {@link TimingFeedFacts} of the run from the caller's
 * {@code facts} function (the warm worker's attempt and the deferral of an in-process operation, which the
 * {@link Settled} record does not carry), and the {@link Residue} of the run from {@link ResidueProbe} and
 * {@link ColdStartProbe}. The escalation cap is the caller's, because it is the operator's machine configuration and
 * not a member of the job record. The {@code budget_derivation} of the job stays in the job record, where the fate
 * step writes it, and is in no report and in no representation this step produces.
 *
 * @since 0.1
 */
public final class TimingObservationStep implements SettlementStep {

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
     * The step of a run whose record carries its own duration: the child wall time of a process run, and no duration
     * for an in-process operation, whose caller supplies the measured one through
     * {@link #TimingObservationStep(BuildTimingsStore, ResidueProbe, ColdStartProbe, long, Function)}.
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
     * The facts a record carries: the child wall time of a process run is its spawn-to-exit duration, and the attempt
     * of a warm worker and the deferral of a rate limit arrive through the caller's function.
     *
     * @param job the record of the run
     * @return the facts of the run
     */
    public static TimingFeedFacts factsOf(JobRecord job) {
        var childWallMs = Objects.requireNonNull(job, "job").childWallMs();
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
            case Ignore(var reason) -> new Outcome.Done("no timing observation: " + reason);
            case Escalate() -> escalate(job);
            case Feed(var duration) -> observe(job, duration);
        };
    }

    /**
     * Feeds the learned baseline of the run's key.
     *
     * @param job      the settled record of the run
     * @param duration the measured duration
     * @return what the step did
     */
    private Outcome observe(JobRecord job, Duration duration) {
        var key = job.budgetKey();
        var endedAt = job.endedAt();
        if (endedAt == null) {
            return new Outcome.Done("no timing observation: the run recorded no end instant");
        }
        try {
            var residue = ResidueClassifier.classify(job, residueProbe, coldStartProbe, previousObservation(key));
            store.observe(key, duration, residue, endedAt);
            return new Outcome.Done("observed %s %s of %s".formatted(residue.wireName(), duration, key));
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
     * @return the instant of the key's previous finished run; {@code null} before the first observation
     * @throws StoreRefusal         if the store is in another format version or unreadable
     * @throws UncheckedIOException if the store exists and cannot be read
     */
    private @Nullable Instant previousObservation(String key) {
        return store.timings(key).map(KeyTimings::lastObservedAt).orElse(null);
    }
}
