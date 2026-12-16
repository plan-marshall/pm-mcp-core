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

import de.cuioss.tools.logging.CuiLogger;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EnrolmentStore;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JournalScopeType;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.runtime.enrolment.EnrolmentCheck;
import de.planmarshall.runtime.enrolment.Enrolments;
import de.planmarshall.runtime.log.RuntimeLogMessages.ERROR;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The per-project recovery of the runtime and the recovery of its onboarding entries
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Per-Project Recovery; PM-ARCH-7). It never
 * runs before the socket is bound: nothing is recovered at construction,
 * only by one of two triggers.
 * <ul>
 * <li>The lazy trigger {@link #awaitRecovered(String)}, on the first call addressing a project. It waits at most the
 * project recovery wait ({@link #RECOVERY_WAIT}) and then answers {@link Result.Recovering}, which the assembly maps
 * to the retryable error {@code runtime_recovering}; the recovery continues, and a repeated call is served once it
 * has finished.</li>
 * <li>The background pass {@link #startBackgroundPass()}, called after the bind, over every project of
 * {@link EnrolledProjects}; it then submits the background task, if one was given (the owed audit records of
 * projects no longer enrolled, {@link OwedEnrolmentAuditStep#unenrolledPass()}).</li>
 * </ul>
 * Each enrolled project is recovered once per runtime instance, by whichever trigger comes first; the other waits
 * for the same result. A project that is not enrolled is not recovered and gets no outcome.
 * <p>
 * The steps run in the order of {@link RecoveryStep.Name}, whatever order they are given in; the enrolment integrity
 * step therefore runs first and the jobs-and-workers step before the leases step. A failed step is logged and
 * recorded in the outcome and stops the recovery of its project only; other projects are unaffected. The recoveries
 * run on the executor the caller supplies.
 * <p>
 * A per-project recovery carries exactly one step per {@link RecoveryStep.Name}; the recovery built by
 * {@link #withOnboardingEntries} carries only {@link RecoveryStep.Name#JOBS_AND_WORKERS} and
 * {@link RecoveryStep.Name#JOURNAL_ROLL_FORWARD}. The two enrolment steps, {@code ENROLMENT_INTEGRITY} and
 * {@code OWED_ENROLMENT_AUDIT}, are built from the enrolment store by {@link #withEnrolment}; a caller of a
 * constructor that leaves either out, as the step lists written before the enrolment store did, gets a seam that does
 * nothing for it, and the enrolment check then does not run. The plan-archive step, {@code PLAN_ARCHIVE}, is left out
 * the same way and gets the same seam, so a caller that predates it still constructs the recovery; any other missing
 * name is an {@link IllegalArgumentException} naming it. The jobs part of step 3, {@code JOBS_AND_WORKERS}, is a
 * {@link JobRecoveryStep}: the overload of {@code withEnrolment} that takes one places it in place of any step of that
 * name in the list, and the overload without it keeps the step the list holds, a seam included.
 * <p>
 * "Recover once, whichever trigger comes first" is a claim on a shared slot: an atomic
 * {@link ConcurrentMap#computeIfAbsent} installs the future of a project's recovery, only the installer starts it,
 * and every other caller waits on the installed future. The bounded wait never cancels the recovery. Across
 * processes the singleton lock rules out two runtime instances recovering the same base.
 *
 * @since 0.1
 */
public final class ProjectRecovery {

    private static final CuiLogger LOGGER = new CuiLogger(ProjectRecovery.class);

    /** The project recovery wait (doc/specification/timeouts/02-runtime-leases-operator-web.adoc). */
    public static final Duration RECOVERY_WAIT = Duration.ofSeconds(10);

    /** The two steps of the enrolment, which a caller may leave out: each is then a seam that does nothing. */
    private static final Set<RecoveryStep.Name> ENROLMENT_STEPS =
            EnumSet.of(RecoveryStep.Name.ENROLMENT_INTEGRITY, RecoveryStep.Name.OWED_ENROLMENT_AUDIT);

    /**
     * The steps a caller may leave out beside the two enrolment steps: each is then a seam that does nothing. The plan
     * archive is one so a caller of the steps written before it existed still constructs the recovery; the assembly
     * passes {@link PlanArchiveRecoveryStep} once this repository's follow-up lands (R16).
     */
    private static final Set<RecoveryStep.Name> OPTIONAL_STEPS =
            EnumSet.of(RecoveryStep.Name.PLAN_ARCHIVE);

    /** The background task of a recovery that was given none: nothing is submitted. */
    private static final Runnable NO_TASK = () -> {
        // no background task: the background pass recovers the enrolled projects only
    };

    private final EnrolledProjects enrolled;
    private final List<RecoveryStep> steps;
    private final Executor executor;
    private final Runnable backgroundPassTask;
    private final Duration wait;
    private final ConcurrentMap<String, CompletableFuture<ProjectOutcome>> recoveries = new ConcurrentHashMap<>();

    /**
     * What the recovery of one project did.
     *
     * @param projectId the id of the project
     * @param steps     the steps that ran, in their order, with their outcomes; a failed step is the last
     */
    public record ProjectOutcome(String projectId, List<StepResult> steps) {

        /**
         * Copies the steps.
         */
        public ProjectOutcome {
            Objects.requireNonNull(projectId, "projectId");
            steps = List.copyOf(steps);
        }

        /**
         * @return {@code true} when a step failed and the recovery of the project stopped there
         */
        public boolean failed() {
            return !steps.isEmpty() && steps.getLast().outcome() instanceof RecoveryStep.Outcome.Failed;
        }
    }

    /**
     * One step of a project's recovery and its outcome.
     *
     * @param name    the name of the step
     * @param outcome what the step did
     */
    public record StepResult(RecoveryStep.Name name, RecoveryStep.Outcome outcome) {
    }

    /**
     * The answer of the lazy trigger.
     */
    public sealed interface Result {

        /**
         * The recovery of the project has finished; a failed one included.
         *
         * @param outcome what the recovery did
         */
        record Recovered(ProjectOutcome outcome) implements Result {
        }

        /** The recovery has not finished within the project recovery wait; it continues. */
        record Recovering() implements Result {
        }

        /** The project is not enrolled; nothing is recovered. */
        record NotEnrolled() implements Result {
        }
    }

    /**
     * @param enrolled the enrolled projects
     * @param steps    the recovery steps, one per {@link RecoveryStep.Name}; a step whose content is not built yet is
     *                 a {@link RecoveryStep#notImplemented(RecoveryStep.Name)} seam, and so is each of the two
     *                 enrolment steps the list does not hold
     * @param executor the executor the recoveries run on
     * @throws IllegalArgumentException if two steps have the same name, or a {@link RecoveryStep.Name} other than the
     *                                  two enrolment steps and the plan-archive step has no step; the message names
     *                                  the missing ones
     */
    public ProjectRecovery(EnrolledProjects enrolled, List<RecoveryStep> steps, Executor executor) {
        this(enrolled, steps, executor, NO_TASK, RECOVERY_WAIT);
    }

    /**
     * @param enrolled           the enrolled projects
     * @param steps              the recovery steps, as for {@link #ProjectRecovery(EnrolledProjects, List, Executor)}
     * @param executor           the executor the recoveries and the background task run on
     * @param backgroundPassTask the task the background pass submits once after it started the recoveries of the
     *                           enrolled projects, such as {@link OwedEnrolmentAuditStep#unenrolledPass()}; its
     *                           unchecked failure is its own business
     * @throws IllegalArgumentException as for {@link #ProjectRecovery(EnrolledProjects, List, Executor)}
     */
    public ProjectRecovery(EnrolledProjects enrolled, List<RecoveryStep> steps, Executor executor,
            Runnable backgroundPassTask) {
        this(enrolled, steps, executor, backgroundPassTask, RECOVERY_WAIT);
    }

    ProjectRecovery(EnrolledProjects enrolled, List<RecoveryStep> steps, Executor executor, Duration wait) {
        this(enrolled, steps, executor, NO_TASK, wait);
    }

    ProjectRecovery(EnrolledProjects enrolled, List<RecoveryStep> steps, Executor executor,
            Runnable backgroundPassTask, Duration wait) {
        this(enrolled, steps, executor, backgroundPassTask, wait, EnumSet.allOf(RecoveryStep.Name.class), true);
    }

    private ProjectRecovery(EnrolledProjects enrolled, List<RecoveryStep> steps, Executor executor,
            Runnable backgroundPassTask, Duration wait, Set<RecoveryStep.Name> required, boolean projectSteps) {
        this.enrolled = Objects.requireNonNull(enrolled, "enrolled");
        this.executor = Objects.requireNonNull(executor, "executor");
        this.backgroundPassTask = Objects.requireNonNull(backgroundPassTask, "backgroundPassTask");
        this.wait = Objects.requireNonNull(wait, "wait");
        var names = EnumSet.noneOf(RecoveryStep.Name.class);
        var all = new ArrayList<RecoveryStep>();
        for (var step : steps) {
            if (!names.add(step.name())) {
                throw new IllegalArgumentException("two recovery steps named " + step.name());
            }
            all.add(step);
        }
        if (projectSteps) {
            ENROLMENT_STEPS.stream().filter(name -> !names.contains(name)).map(RecoveryStep::notImplemented)
                    .forEach(all::add);
            names.addAll(ENROLMENT_STEPS);
            OPTIONAL_STEPS.stream().filter(name -> !names.contains(name)).map(RecoveryStep::notImplemented)
                    .forEach(all::add);
            names.addAll(OPTIONAL_STEPS);
        }
        var missing = EnumSet.copyOf(required);
        missing.removeAll(names);
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("no recovery step named " + missing);
        }
        this.steps = all.stream().sorted(Comparator.comparing(RecoveryStep::name)).toList();
    }

    /**
     * The recovery of every onboarding entry that the startup sequence runs after the bind
     * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Per-Project Recovery): its journal rolled
     * forward and its jobs settled with the job-private directories of its ended jobs removed. It runs the two steps
     * an entry has the data for, {@link RecoveryStep.Name#JOBS_AND_WORKERS} and
     * {@link RecoveryStep.Name#JOURNAL_ROLL_FORWARD}, over the entries of {@link OnboardingEntries#of(Path)}, and
     * none of the steps that concern a project's enrolment and worktrees. The entry's journal scope is built over its
     * home {@code onboardings/<entry_id>/} with its own home as path base, the {@code mcp/} journal and sidecar, and
     * the entry lock; its type is {@link JournalScopeType#WORKSPACE} because that enum is the status vocabulary and
     * has no entry value, an onboarding entry has no status document, and the entry stands at the workspace lock
     * level.
     * <p>
     * The caller starts it with {@link #startBackgroundPass()}; the lazy trigger {@link #awaitRecovered(String)}
     * serves an entry id it lists like a project id.
     *
     * @param base        the base directory of the runtime, below which {@code onboardings/} lies
     * @param lockManager the lock manager of the runtime
     * @param auditSink   where the recovery records are handed over
     * @param signalling  the signalling collaborators of the job step
     * @param bootTime    the boot time of the system, which settles a probe spawned before it without a signal
     * @param slots       the slots of the entry jobs, released by their settlement; {@link JobRecoveryStep.Slots#NONE}
     *                    when the caller releases none
     * @param clock       the clock of the settled job records
     * @param executor    the executor the recoveries and the background task run on
     * @return the recovery of the onboarding entries
     * @throws NullPointerException if an argument is {@code null}
     */
    // The factory takes one argument per seam the two steps read, as the withEnrolment factories do.
    @SuppressWarnings("java:S107")
    public static ProjectRecovery withOnboardingEntries(Path base, LockManager lockManager, AuditSink auditSink,
            JobRecoveryStep.Signalling signalling, Instant bootTime, JobRecoveryStep.Slots slots,
            InstantSource clock, Executor executor) {
        Objects.requireNonNull(base, "base");
        Objects.requireNonNull(lockManager, "lockManager");
        Objects.requireNonNull(auditSink, "auditSink");
        Objects.requireNonNull(signalling, "signalling");
        Objects.requireNonNull(bootTime, "bootTime");
        Objects.requireNonNull(slots, "slots");
        Objects.requireNonNull(clock, "clock");
        Objects.requireNonNull(executor, "executor");
        var canonical = base.toAbsolutePath().normalize();
        var entries = OnboardingEntries.of(canonical);
        var steps = List.<RecoveryStep>of(
                new JobRecoveryStep(canonical, id -> JobRecordStore.ofEntry(canonical, id), lockManager, signalling,
                        auditSink, bootTime, slots, clock),
                new JournalRollForwardStep(id -> List.of(entryScope(canonical, id)), lockManager, auditSink));
        return new ProjectRecovery(() -> entries.entryIds(), steps, executor, NO_TASK, RECOVERY_WAIT,
                EnumSet.of(RecoveryStep.Name.JOBS_AND_WORKERS, RecoveryStep.Name.JOURNAL_ROLL_FORWARD), false);
    }

    /**
     * @param base    the base directory of the runtime
     * @param entryId the onboarding entry
     * @return the journal scope of the entry's home {@code onboardings/<entry_id>/}
     */
    private static JournalScope entryScope(Path base, String entryId) {
        var home = base.resolve("onboardings").resolve(entryId);
        return new JournalScope(JournalScopeType.WORKSPACE, null, home,
                home.resolve("mcp/transaction-journal.json"), home.resolve("mcp/digests.json"), List.of(home),
                LockKey.onboardingEntry(base, entryId));
    }

    /**
     * The recovery with the two enrolment steps built from the enrolment store: {@link EnrolmentIntegrityStep} and
     * {@link OwedEnrolmentAuditStep} as steps 1 and 2, the enrolled projects of the store
     * ({@link EnrolledProjects#of(EnrolmentStore)}) and the background pass of the owed records of projects no longer
     * enrolled ({@link OwedEnrolmentAuditStep#unenrolledPass()}). A step of either enrolment name in the given list,
     * such as the seam a caller passed before the enrolment store existed, is replaced by the built one.
     *
     * @param store       the enrolment store
     * @param check       the enrolment check
     * @param enrolments  the operator writes of the enrolment store
     * @param lockManager the lock manager of the runtime
     * @param steps       the other recovery steps, one per other {@link RecoveryStep.Name}
     * @param executor    the executor the recoveries and the background task run on
     * @return the recovery
     * @throws IllegalArgumentException if two steps have the same name, or another {@link RecoveryStep.Name} has no
     *                                  step
     */
    public static ProjectRecovery withEnrolment(EnrolmentStore store, EnrolmentCheck check, Enrolments enrolments,
            LockManager lockManager, List<RecoveryStep> steps, Executor executor) {
        var owedAudit = new OwedEnrolmentAuditStep(enrolments);
        var all = new ArrayList<RecoveryStep>();
        all.add(new EnrolmentIntegrityStep(store, check, lockManager));
        all.add(owedAudit);
        steps.stream().filter(step -> !ENROLMENT_STEPS.contains(step.name())).forEach(all::add);
        return new ProjectRecovery(EnrolledProjects.of(store), all, executor, owedAudit.unenrolledPass());
    }

    /**
     * The recovery with the two enrolment steps built from the enrolment store, as
     * {@link #withEnrolment(EnrolmentStore, EnrolmentCheck, Enrolments, LockManager, List, Executor)} builds it, and
     * the jobs step as step 3: a step named {@link RecoveryStep.Name#JOBS_AND_WORKERS} in the given list, such as the
     * seam a caller passed before the job record store existed, is replaced by the given one, as the enrolment steps
     * are.
     *
     * @param store       the enrolment store
     * @param check       the enrolment check
     * @param enrolments  the operator writes of the enrolment store
     * @param lockManager the lock manager of the runtime
     * @param jobs        the jobs step, built by the caller from the job records and the signalling primitive
     * @param steps       the other recovery steps, one per other {@link RecoveryStep.Name}
     * @param executor    the executor the recoveries and the background task run on
     * @return the recovery
     * @throws IllegalArgumentException if two steps have the same name, or another {@link RecoveryStep.Name} has no
     *                                  step
     */
    public static ProjectRecovery withEnrolment(EnrolmentStore store, EnrolmentCheck check, Enrolments enrolments,
            LockManager lockManager, JobRecoveryStep jobs, List<RecoveryStep> steps, Executor executor) {
        Objects.requireNonNull(jobs, "jobs");
        var all = new ArrayList<RecoveryStep>();
        all.add(jobs);
        steps.stream().filter(step -> step.name() != RecoveryStep.Name.JOBS_AND_WORKERS).forEach(all::add);
        return withEnrolment(store, check, enrolments, lockManager, all, executor);
    }

    /**
     * Starts the recovery of every enrolled project that no trigger has started yet, on the executor, and then
     * submits the background task, if one was given, once to the executor.
     *
     * @throws RejectedExecutionException if the executor rejects the background task; the recoveries were started
     */
    public void startBackgroundPass() {
        for (var projectId : enrolled.projectIds()) {
            recovery(projectId);
        }
        if (backgroundPassTask != NO_TASK) {
            executor.execute(backgroundPassTask);
        }
    }

    /**
     * The lazy trigger: starts the recovery of the project unless a trigger has started it, and waits for it, at
     * most the project recovery wait.
     *
     * @param projectId the id of the project a call addresses
     * @return the outcome of the recovery, {@link Result.Recovering} when it has not finished in time, or
     *         {@link Result.NotEnrolled}
     */
    public Result awaitRecovered(String projectId) {
        if (!enrolled.projectIds().contains(projectId)) {
            return new Result.NotEnrolled();
        }
        try {
            return new Result.Recovered(recovery(projectId).get(wait.toMillis(), TimeUnit.MILLISECONDS));
        } catch (TimeoutException _) {
            LOGGER.warn(WARN.PROJECT_RECOVERY_WAIT_EXPIRED, projectId, wait);
            return new Result.Recovering();
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return new Result.Recovering();
        } catch (ExecutionException e) {
            // Unreachable: whatever ends a recovery exceptionally, a step that throws, a rejected executor or a
            // failure after the last step, is turned into a failed outcome by brokenStep
            throw new IllegalStateException("recovery of " + projectId + " ended without an outcome", e);
        }
    }

    /**
     * Whether the recovery of the project has finished without a failure, without starting or waiting for it; the
     * periodic sweep skips a project for which this is {@code false}.
     *
     * @param projectId the id of a project
     * @return {@code true} if a trigger recovered the project and no step failed
     */
    public boolean isRecovered(String projectId) {
        var recovery = recoveries.get(projectId);
        return recovery != null && recovery.isDone() && !recovery.join().failed();
    }

    private CompletableFuture<ProjectOutcome> recovery(String projectId) {
        return recoveries.computeIfAbsent(projectId, this::start);
    }

    private CompletableFuture<ProjectOutcome> start(String projectId) {
        var results = new CopyOnWriteArrayList<StepResult>();
        // Applied to a completed stage, an executor that rejects the task completes the future exceptionally
        // instead of throwing to the caller, so a rejection reaches brokenStep like a failing step
        return CompletableFuture.completedFuture(projectId)
                .thenApplyAsync(id -> recover(id, results), executor)
                .exceptionally(failure -> brokenStep(projectId, results, failure));
    }

    private ProjectOutcome recover(String projectId, List<StepResult> results) {
        for (var step : steps) {
            var outcome = step.run(projectId);
            results.add(new StepResult(step.name(), outcome));
            if (outcome instanceof RecoveryStep.Outcome.Failed(var reason)) {
                LOGGER.error(ERROR.PROJECT_RECOVERY_FAILED, projectId, step.name(), reason);
                break;
            }
        }
        return finished(new ProjectOutcome(projectId, results));
    }

    /**
     * The recovery ended exceptionally: a step broke its contract and threw instead of reporting a failure, the
     * executor rejected the recovery, or something failed after the last step. The pending step, or the last step when
     * none is pending, is recorded as the failed step.
     */
    ProjectOutcome brokenStep(String projectId, List<StepResult> results, Throwable failure) {
        var cause = failure instanceof CompletionException && failure.getCause() != null ? failure.getCause()
                : failure;
        var pending = results.size() < steps.size();
        var step = (pending ? steps.get(results.size()) : steps.getLast()).name();
        String reason;
        if (cause instanceof RejectedExecutionException) {
            reason = "the recovery was not started: " + cause;
        } else if (pending) {
            reason = "the step threw " + cause;
        } else {
            reason = "the recovery failed after its last step: " + cause;
        }
        LOGGER.error(cause, ERROR.PROJECT_RECOVERY_FAILED, projectId, step, reason);
        var all = new ArrayList<>(results);
        all.add(new StepResult(step, new RecoveryStep.Outcome.Failed(reason)));
        return finished(new ProjectOutcome(projectId, all));
    }

    private static ProjectOutcome finished(ProjectOutcome outcome) {
        var summary = outcome.failed() ? "failed in " + outcome.steps().getLast().name()
                : outcome.steps().size() + " steps done";
        LOGGER.info(INFO.PROJECT_RECOVERY_FINISHED, outcome.projectId(), summary);
        return outcome;
    }
}
