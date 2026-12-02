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
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.LeaseRecord;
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
 * never touched. The records of the project being recovered are read through {@link JobRecordStore#ofProject}, so one
 * step serves every enrolled project.
 * <p>
 * The record of a release is durable before the slot it releases goes: the step hands it over per slot, for a model slot
 * inside the store transaction that removes it and before the document is written, for a build slot before the sweep's
 * transaction. A release of this step is therefore never silent. A slot that an admission's reaping removes first is not
 * recorded — the reaping is unchanged and might reach a slot of a dead holder before this step does.
 * <p>
 * The model slots are no {@link LeaseStore}: they are the slot store of {@code runtime.launch}, whose admission reaps a
 * slot whose runtime died in its own transaction. This step releases them on the end fate, so a release it performs is
 * reported as one instead of being taken silently, and the waiting workers the freed room admits are admitted in the
 * same transaction. A reaping that reaches a slot first removes it without a record: the reaping itself is not changed,
 * and a slot whose job did not end is left to it.
 * <p>
 * The releases of task leases and of the workers' generation fences for jobs that ended with the previous runtime belong
 * to {@link RecoveryStep.Name#JOBS_AND_WORKERS} and are not done here.
 *
 * @since 0.1
 */
public final class LeaseRecoveryStep implements RecoveryStep {

    /** The prefix of the failure a store refusal causes, one clause per store. */
    private static final String LEASE_STORE = "lease store ";

    private final Path base;
    private final @Nullable ModelSlotScheduler modelSlots;
    private final AuditSink audit;
    private final List<LeaseStore> stores;
    private final Clock clock;

    /**
     * @param base       the base directory of the runtime, below which the job records of the project lie
     * @param modelSlots the admission of the machine model slots, which releases the slot of an ended job in one store
     *                   transaction; {@code null} for a machine without a model-slot store, whose step sweeps the lease
     *                   stores only
     * @param audit      where the record of a release is handed over
     * @param stores     the machine lease stores
     * @param clock      the clock whose instant an orphaned lease records
     */
    public LeaseRecoveryStep(Path base, @Nullable ModelSlotScheduler modelSlots, AuditSink audit,
            List<LeaseStore> stores, Clock clock) {
        this.base = Objects.requireNonNull(base, "base");
        this.modelSlots = modelSlots;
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
        var evidence = new EndFateEvidence(JobRecordStore.ofProject(base, projectId), audit);
        var reports = new ArrayList<String>();
        if (modelSlots != null) {
            var outcome = releaseModelSlots(projectId, evidence);
            if (outcome instanceof Outcome.Failed failed) {
                return failed;
            }
            if (outcome instanceof Outcome.Done(var report)) {
                reports.add(report);
            }
        }
        for (var store : stores) {
            var unreadable = new ArrayList<String>();
            StaleLeaseSweep.Result result;
            try {
                var settled = settledLeases(store, projectId, evidence, unreadable);
                result = StaleLeaseSweep.sweep(store, projectId, lease -> settled.contains(lease.key()), now);
            } catch (StoreRefusal e) {
                return new Outcome.Failed(LEASE_STORE + store.store() + " refused: " + e.outcome());
            } catch (UncheckedIOException e) {
                return new Outcome.Failed(LEASE_STORE + store.store() + " not swept: " + e.getMessage());
            }
            if (result.refusal() != null) {
                // A refused store was never read: its leases are not recovered, so the step is not either
                return new Outcome.Failed(LEASE_STORE + store.store() + " refused: " + result.refusal());
            }
            reports.add(report(store, result, unreadable));
        }
        return new Outcome.Done(reports.isEmpty() ? "no lease store" : String.join("; ", reports));
    }

    /** Releases the model slots of the project whose job ended, and reports what it did. */
    private Outcome releaseModelSlots(String projectId, EndFateEvidence evidence) {
        var kept = new int[1];
        var unreadable = new ArrayList<String>();
        try {
            var release = Objects.requireNonNull(modelSlots, "modelSlots").releaseEnded(projectId,
                    lease -> switch (evidence.look(lease.jobId())) {
                        case Look.Ended(JobRecord job) -> {
                            evidence.recordRelease(projectId, EndFateEvidence.SLOT_KIND_MODEL, job);
                            yield Optional.of(Objects.requireNonNull(job.fate(), "the fate of a settled job"));
                        }
                        case Look.Unreadable(String reason) -> {
                            unreadable.add(reason);
                            yield Optional.empty();
                        }
                        case Look.Kept() -> {
                            kept[0]++;
                            yield Optional.empty();
                        }
                    });
            return new Outcome.Done("model slots: %d released, %d admitted, %d kept by the evidence%s"
                    .formatted(release.released().size(), release.admitted().size(), kept[0],
                            unreadable(unreadable)));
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
    private Set<String> settledLeases(LeaseStore store, String projectId, EndFateEvidence evidence,
            List<String> unreadable) {
        var settled = new LinkedHashSet<String>();
        for (LeaseRecord lease : store.snapshot()) {
            if (!projectId.equals(lease.owner().projectId()) || HolderLiveness.isAlive(lease.owner().holderInstance())) {
                continue;
            }
            switch (evidence.look(lease.key())) {
                case Look.Ended(JobRecord job) -> {
                    evidence.recordRelease(projectId, EndFateEvidence.SLOT_KIND_BUILD, job);
                    settled.add(lease.key());
                }
                case Look.Unreadable(String reason) -> unreadable.add(reason);
                case Look.Kept() -> {
                    // no evidence: the sweep marks the lease orphaned as it is and keeps it
                }
            }
        }
        return settled;
    }

    private static String report(LeaseStore store, StaleLeaseSweep.Result result, List<String> unreadable) {
        var counts = "%s kept, %s orphaned, %s removed".formatted(result.count(Action.KEPT),
                result.count(Action.ORPHANED), result.count(Action.REMOVED));
        var empty = result.emptyPopulation() != null ? " (" + result.emptyPopulation().code() + ")" : "";
        return store.store() + ": " + counts + empty + unreadable(unreadable);
    }

    /** @return the report segment of the job records the evidence could not read, empty when it read every one */
    private static String unreadable(List<String> unreadable) {
        if (unreadable.isEmpty()) {
            return "";
        }
        var codes = String.join(", ", new LinkedHashSet<>(unreadable));
        var plural = unreadable.size() == 1 ? "" : "s";
        return ", %d unreadable job record%s (%s)".formatted(unreadable.size(), plural, codes);
    }
}
