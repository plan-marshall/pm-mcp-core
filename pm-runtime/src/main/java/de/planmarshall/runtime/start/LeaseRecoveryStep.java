/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.LeaseStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.launch.ModelSlotScheduler;
import de.planmarshall.runtime.lock.HolderLiveness;
import de.planmarshall.runtime.lock.StaleLeaseSweep;
import de.planmarshall.runtime.lock.StaleLeaseSweep.Action;
import de.planmarshall.runtime.start.EndFateEvidence.Look;

/**
 * Step 4 of the per-project recovery ({@link RecoveryStep.Name#LEASES}): the slot of a job that already ended is
 * released on the evidence of its end fate, with one audit record naming the fate, and the leases of the project whose
 * holder is dead are marked orphaned as {@link StaleLeaseSweep#sweep(LeaseStore, String, java.util.function.Predicate,
 * java.time.Instant)} does in every machine lease store the caller passes (the merge queue, the review-bot windows and
 * the build slots).
 * <p>
 * The evidence is the job's own record, read by {@link EndFateEvidence}: a model slot names the worker generation it
 * was granted to and a build slot's key is the id of the job that holds it. Only a settled record releases a slot, and
 * only for a holder that is not alive; a key that is no job id, an absent record and an unsettled job release nothing,
 * and a record that cannot be read is reported. A lease of another project is not judged, and a holder that is alive is
 * never touched.
 * <p>
 * The record of a release is durable before the slot goes: the leases step hands it over per slot before the store
 * transaction that removes the slot, so a stop between the two is repaired by the next recovery, which hands the same
 * record over again under the same {@code transaction_id}. A slot that is released with no record is a defect.
 * <p>
 * The model slots are no {@link LeaseStore}: they are the slot store of {@code runtime.launch}, whose admission reaps a
 * slot whose runtime died in its own transaction. This step releases them on the end fate before any admission reaps
 * them, so the release is reported as one rather than taken silently, and the waiting workers the freed room admits are
 * admitted in the same transaction. The reaping itself is not changed: a slot whose job did not end is left to it.
 * <p>
 * The releases of task leases and of the workers' generation fences for jobs that ended with the previous runtime belong
 * to {@link RecoveryStep.Name#JOBS_AND_WORKERS} and are not done here.
 *
 * @since 0.1
 */
public final class LeaseRecoveryStep implements RecoveryStep {

    private final @Nullable ModelSlotScheduler modelSlots;
    private final JobRecordStore jobs;
    private final AuditSink audit;
    private final List<LeaseStore> stores;
    private final Clock clock;

    /**
     * @param modelSlots the admission of the machine model slots, which releases the slot of an ended job in one store
     *                   transaction; {@code null} for a machine without a model-slot store, whose step sweeps the lease
     *                   stores only
     * @param jobs       the job records of the project, the evidence of every release
     * @param audit      where the record of a release is handed over
     * @param stores     the machine lease stores
     * @param clock      the clock whose instant an orphaned lease records
     */
    public LeaseRecoveryStep(@Nullable ModelSlotScheduler modelSlots, JobRecordStore jobs, AuditSink audit,
            List<LeaseStore> stores, Clock clock) {
        this.modelSlots = modelSlots;
        this.jobs = Objects.requireNonNull(jobs, "jobs");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.stores = List.copyOf(stores);
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Name name() {
        return Name.LEASES;
    }

    /**
     * Releases the model slots of the ended jobs of the project, then sweeps the leases of the project in every store
     * on the same evidence.
     *
     * @param projectId the id of the enrolled project
     * @return the counts per store and the model slots released; a failure when a record of a release cannot be handed
     *         over, a store cannot be read or written, or is refused (unreadable, of another format version,
     *         unsupported) so that none of its leases was judged, after which the remaining stores are not swept
     */
    @Override
    public Outcome run(String projectId) {
        var now = clock.instant();
        var evidence = new EndFateEvidence(jobs, audit);
        var reports = new ArrayList<String>();
        if (modelSlots != null) {
            var outcome = releaseModelSlots(projectId, evidence);
            if (outcome instanceof Outcome.Failed failed) {
                return failed;
            }
            reports.add(((Outcome.Done) outcome).report());
        }
        for (var store : stores) {
            var unreadable = new int[1];
            StaleLeaseSweep.Result result;
            try {
                var settled = settledLeases(store, projectId, evidence, unreadable);
                result = StaleLeaseSweep.sweep(store, projectId, lease -> settled.contains(lease.key()), now);
            } catch (StoreRefusal e) {
                return new Outcome.Failed("lease store " + store.store() + " refused: " + e.outcome());
            } catch (UncheckedIOException e) {
                return new Outcome.Failed("lease store " + store.store() + " not swept: " + e.getMessage());
            }
            if (result.refusal() != null) {
                // A refused store was never read: its leases are not recovered, so the step is not either
                return new Outcome.Failed("lease store " + store.store() + " refused: " + result.refusal());
            }
            reports.add(report(store, result, unreadable[0]));
        }
        return new Outcome.Done(reports.isEmpty() ? "no lease store" : String.join("; ", reports));
    }

    /** Releases the model slots of the project whose job ended, and reports what it did. */
    private Outcome releaseModelSlots(String projectId, EndFateEvidence evidence) {
        var kept = new int[1];
        var unreadable = new int[1];
        try {
            var release = Objects.requireNonNull(modelSlots, "modelSlots").releaseEnded(projectId,
                    lease -> switch (evidence.look(lease.jobId())) {
                        case Look.Ended ended -> {
                            evidence.recordRelease(projectId, EndFateEvidence.SLOT_KIND_MODEL, ended.job());
                            yield Optional.of(Objects.requireNonNull(ended.job().fate(), "the fate of a settled job"));
                        }
                        case Look.Unreadable _ -> {
                            unreadable[0]++;
                            yield Optional.empty();
                        }
                        case Look.Kept _ -> {
                            kept[0]++;
                            yield Optional.empty();
                        }
                    });
            return new Outcome.Done("model slots: %d released, %d admitted, %d kept, %d unreadable job record"
                    .formatted(release.released().size(), release.admitted().size(), kept[0], unreadable[0]));
        } catch (StoreRefusal e) {
            return new Outcome.Failed("model slots not released: " + e.outcome());
        } catch (UncheckedIOException e) {
            return new Outcome.Failed("model slots not released: " + e.getMessage());
        }
    }

    /**
     * Hands the record of every build slot of the project whose holder is gone and whose job ended over, and answers the
     * evidence the sweep of that store judges with: the keys whose job record carries an end fate.
     */
    private Set<String> settledLeases(LeaseStore store, String projectId, EndFateEvidence evidence, int[] unreadable) {
        var settled = new HashSet<String>();
        for (var lease : store.snapshot()) {
            if (!projectId.equals(lease.owner().projectId()) || HolderLiveness.isAlive(lease.owner().holderInstance())) {
                continue;
            }
            switch (evidence.look(lease.key())) {
                case Look.Ended ended -> {
                    evidence.recordRelease(projectId, EndFateEvidence.SLOT_KIND_BUILD, ended.job());
                    settled.add(lease.key());
                }
                case Look.Unreadable _ -> unreadable[0]++;
                case Look.Kept _ -> {
                    // no evidence: the sweep marks the lease orphaned as it is and keeps it
                }
            }
        }
        return settled;
    }

    private static String report(LeaseStore store, StaleLeaseSweep.Result result, int unreadable) {
        var counts = "%s kept, %s orphaned, %s removed".formatted(result.count(Action.KEPT),
                result.count(Action.ORPHANED), result.count(Action.REMOVED));
        var empty = result.emptyPopulation() != null ? " (" + result.emptyPopulation().code() + ")" : "";
        var reported = unreadable == 0 ? "" : ", %d unreadable job record".formatted(unreadable);
        return store.store() + ": " + counts + empty + reported;
    }
}
