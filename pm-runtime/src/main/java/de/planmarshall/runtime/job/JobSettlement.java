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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.runtime.job.SettlementStep.Name;
import de.planmarshall.runtime.job.SettlementStep.Outcome;
import de.planmarshall.runtime.job.SettlementStep.Settled;

/**
 * The settlement of a job at its end (PM-EXEC-4, PM-ARCH-7): the {@link SettlementStep steps} run in the fixed write
 * order of {@link Name}, whatever order they are given in, the fate of the job record first and the release of its
 * slot after it, so a released slot never precedes the recorded fate.
 * <p>
 * After the fate is recorded, the slot release ({@code SLOT_RELEASE}) and the removal of the job-private directory
 * ({@code JOB_PRIVATE_DIRECTORY}) run even when an earlier step ({@code WORKER_QUEUE_TASK}, {@code METRICS_ROW},
 * {@code CHANGE_LEDGER_ROW}, {@code TIMING_OBSERVATION}) returned {@code Failed} or threw, and the report names every
 * failed step; a {@code Failed} {@code FATE} still stops every later step, because its record stays for the recovery.
 * The report also names every skipped step ({@link Report#skippedSteps()}): a failed earlier step withholds the gate
 * evidence ({@code CHANGE_LEDGER_ROW} does not run when {@code WORKER_QUEUE_TASK} or {@code METRICS_ROW} failed before
 * it) because the evidence chain of the job is incomplete without the earlier record, so the missing evidence is
 * reported instead of silent.
 * Of the steps after the fate, this runtime implements only the slot release: the worker queue task record with its
 * task lease release is a named seam, and the
 * slot is named by the caller of the settlement. The runner settles its own jobs without a slot, and the recovery of
 * {@code runtime.start} names it through {@code JobRecoveryStep.Slots}, whose {@code Slots.NONE} names none. The jobs
 * part of that recovery skips every settled job, so the slot of a job whose fate is recorded and whose slot release did
 * not run is not released there: the leases step of the same recovery releases it on the evidence of the end fate, at
 * the next start and with the audit record {@code slot_released}, which closes the slot-release part of
 * PM-WATCH-JOB-23 ({@code doc/implementation-watch/job-runtime.adoc}).
 * <p>
 * Specification: {@code doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc} (Outcome Derivation, Write
 * order at job end); {@code doc/specification/store-schemas/10-job-and-lesson-records.adoc} (Job Record).
 *
 * @since 0.1
 */
public final class JobSettlement {

    /**
     * The steps this runtime implements. A new implementation in the factory switch below is added here in the same
     * change, so {@link #replacements(Map)} refuses to replace it.
     */
    private static final Set<Name> IMPLEMENTED = EnumSet.of(Name.FATE, Name.SLOT_RELEASE);

    private final List<SettlementStep> steps;

    /**
     * @param steps one step for every {@link Name}, in any order
     * @throws NullPointerException     if the steps or a step is {@code null}
     * @throws IllegalArgumentException if a name has no step or more than one
     */
    public JobSettlement(Collection<SettlementStep> steps) {
        var byName = new EnumMap<Name, SettlementStep>(Name.class);
        for (var step : Objects.requireNonNull(steps, "steps")) {
            var name = Objects.requireNonNull(step, "step").name();
            if (byName.put(name, step) != null) {
                throw new IllegalArgumentException("More than one settlement step is named " + name);
            }
        }
        var missing = EnumSet.allOf(Name.class);
        missing.removeAll(byName.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Every name of the settlement needs a step, missing: " + missing);
        }
        this.steps = List.copyOf(byName.values());
    }

    /**
     * The settlement of this runtime: the fate in the job's record store, the slot release through the lease store
     * the slot came from, and the seams of every step whose store does not exist yet.
     *
     * @param store       the job records of the job's store
     * @param lockManager the lock manager of the runtime
     * @return the settlement
     */
    public static JobSettlement of(JobRecordStore store, LockManager lockManager) {
        return of(store, lockManager, Map.of());
    }

    /**
     * The settlement of this runtime with the caller's steps in place of the named seams.
     * <p>
     * A package that brings one of the stores replaces only its step and leaves the fixed write order as it is. Every
     * name the map does not carry keeps the default step of {@link #of(JobRecordStore, LockManager)}. Only the named
     * seams may be replaced; the two implemented steps, {@code FATE} and {@code SLOT_RELEASE}, are the settlement's own.
     *
     * @param store       the job records of the job's store
     * @param lockManager the lock manager of the runtime
     * @param replacements the steps by the name they replace
     * @return the settlement
     * @throws NullPointerException     if a component or a replacement is {@code null}
     * @throws IllegalArgumentException if a replacement names a step other than its key, or replaces an implemented
     *                                  step
     */
    public static JobSettlement of(JobRecordStore store, LockManager lockManager,
            Map<Name, SettlementStep> replacements) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(lockManager, "lockManager");
        var replacement = replacements(replacements);
        return new JobSettlement(Arrays.stream(Name.values()).<SettlementStep>map(name -> {
            var replaced = replacement.get(name);
            if (replaced != null) {
                return replaced;
            }
            return switch (name) {
                case FATE -> SettlementStep.fate(store, lockManager);
                case SLOT_RELEASE -> SettlementStep.slotRelease();
                case WORKER_QUEUE_TASK, METRICS_ROW, CHANGE_LEDGER_ROW, TIMING_OBSERVATION, JOB_PRIVATE_DIRECTORY ->
                    SettlementStep.notImplemented(name);
            };
        }).toList());
    }

    /**
     * Validates a map of replacement steps and freezes it, so a caller that carries one can fail at construction rather
     * than at the first settlement.
     *
     * @param replacements the steps by the name they replace
     * @return a frozen copy of the map
     * @throws NullPointerException     if the map, a name or a step is {@code null}
     * @throws IllegalArgumentException if a replacement names a step other than its key
     */
    static Map<Name, SettlementStep> replacements(Map<Name, SettlementStep> replacements) {
        var checked = Objects.requireNonNull(replacements, "replacements");
        for (var entry : checked.entrySet()) {
            var name = Objects.requireNonNull(entry.getKey(), "name");
            if (Objects.requireNonNull(entry.getValue(), "step").name() != name) {
                throw new IllegalArgumentException("A replacement step is filed under another name than its own: "
                        + name);
            }
            if (IMPLEMENTED.contains(name)) {
                throw new IllegalArgumentException("The implemented settlement step %s cannot be replaced"
                        .formatted(name));
            }
        }
        return Map.copyOf(checked);
    }

    /**
     * What one step did.
     *
     * @param name    the step
     * @param outcome what it did
     * @since 0.1
     */
    public record StepReport(Name name, Outcome outcome) {

        /** @throws NullPointerException if a component is {@code null} */
        public StepReport {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /**
     * The report of a settlement: the steps that ran, in their order, and the steps skipped after an earlier failure.
     *
     * @param steps        the reports of the steps that ran, in the fixed write order
     * @param skippedSteps the steps an earlier failure skipped, in the fixed write order
     * @since 0.1
     */
    public record Report(List<StepReport> steps, List<Name> skippedSteps) {

        /**
         * @param steps the reports of the steps that ran, with no skipped steps
         */
        public Report(List<StepReport> steps) {
            this(steps, List.of());
        }

        /**
         * @throws NullPointerException if the steps or skipped steps are {@code null}
         */
        public Report {
            steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
            skippedSteps = List.copyOf(Objects.requireNonNull(skippedSteps, "skippedSteps"));
        }

        /**
         * @return the first failed step; empty when no step failed (a failed fate is first and last)
         */
        public Optional<Name> stoppedAt() {
            return steps.stream().filter(step -> step.outcome() instanceof Outcome.Failed)
                    .map(StepReport::name).findFirst();
        }

        /**
         * @return every failed step of the settlement, in write order
         */
        public List<Name> failedSteps() {
            return steps.stream().filter(step -> step.outcome() instanceof Outcome.Failed)
                    .map(StepReport::name).toList();
        }

        /** @return whether every step ran and none failed */
        public boolean complete() {
            return steps.size() == Name.values().length && failedSteps().isEmpty();
        }
    }

    /**
     * Settles a job: runs the steps in their fixed order. A failed fate stops every later step; after the fate is
     * recorded, a failed or throwing earlier step leaves the slot release and the job-private directory running, and
     * every failed step is reported.
     *
     * @param settled the settled record of the job and the slot it held
     * @return what each step that ran did
     */
    public Report settle(Settled settled) {
        Objects.requireNonNull(settled, "settled");
        var reports = new ArrayList<StepReport>();
        var skipped = new ArrayList<Name>();
        boolean failed = false;
        boolean fateFailed = false;
        int index = 0;
        while (index < steps.size()) {
            var step = steps.get(index++);
            if (fateFailed || (failed && !cleanupStep(step.name()))) {
                skipped.add(step.name());
                continue;
            }
            var outcome = run(step, settled);
            reports.add(new StepReport(step.name(), outcome));
            if (outcome instanceof Outcome.Failed) {
                failed = true;
                fateFailed = step.name() == Name.FATE;
            }
        }
        return new Report(reports, skipped);
    }

    private static boolean cleanupStep(Name name) {
        return name == Name.SLOT_RELEASE || name == Name.JOB_PRIVATE_DIRECTORY;
    }

    /**
     * Runs one step. A step after the fate never throws: a fault it cannot report as a value is a programming fault,
     * and the settlement turns any runtime fault into a {@link Outcome.Failed} so a settlement of an already-ended job
     * never escapes to the caller. The fate step is the exception: a fault it does not report as a {@code Failed}
     * propagates so the runner's last-resort path can retry the record write; a store fault the fate step names is a
     * {@code Failed} step and the record stays for the recovery.
     * <p>
     * The catch is this class's last-resort handler for the settlement of a job, recorded in ADR 035 class (c). It is
     * not one the specification names: the fixed write order at job end (Job Runtime § Outcome Derivation, Write order
     * at job end) names no catch, last-resort handler or sink fault and is cited as context only — under that order
     * the fate may already be durable, and a later step's fault must not hide the record from the settlement wait. It
     * is a {@code RuntimeException} rather than {@code Throwable}: an {@code Error} is not contained, so no
     * {@code java:S1181} suppression is needed.
     */
    @SuppressWarnings("java:S112") // last-resort handler recorded in ADR 035 class (c); Job Runtime § Outcome Derivation, Write order at job end is context only
    private static Outcome run(SettlementStep step, Settled settled) {
        try {
            return Objects.requireNonNull(step.run(settled), "outcome");
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            if (step.name() == Name.FATE) {
                throw e;
            }
            return new Outcome.Failed("the step %s failed: %s".formatted(step.name(), e.getMessage()));
        }
    }

    /** @return the names of the steps in the order they run */
    List<Name> order() {
        return steps.stream().map(SettlementStep::name).toList();
    }
}
