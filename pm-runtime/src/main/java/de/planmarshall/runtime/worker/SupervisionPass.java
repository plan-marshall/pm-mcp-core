/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkerState;
import de.planmarshall.core.store.WorkerState.EndReason;
import de.planmarshall.runtime.job.JobLog;
import de.planmarshall.runtime.launch.HeadlessBlock;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * One periodic step of the supervision (PM-WORK-3, PM-WORK-7): the part of the loop that reads the world and settles
 * what it finds, as a function the assembly schedules.
 * <p>
 * The class starts no thread and owns no timer: the deadlines of {@link LossDetection} keep running on
 * {@link WorkerTimers}, which already owns the supervisor's one scheduler thread, so {@link #run()} is a step a caller
 * drives from wherever its scheduling belongs. It takes one reading of the clock and, for every generation that is not
 * terminal, creates the generation's loss detection — so a worker that never calls is lost at the deadline of "silent
 * from spawn", not at the runner's budget — and reads the generation's job record from the job store the settlement
 * writes, whose settled record carries the terminal worker block with the fate. A job the record reports as ended settles its detection with {@link LossDetection#exit(Instant)} and
 * completes the end through {@link WorkerEnding#exited(WorkerGeneration)}, a loss going through
 * {@link WorkerEnding#end(WorkerGeneration, LossSignal)} first. A generation that holds a task reads its job log from
 * the offset its pump last read, hands the complete lines to that generation's {@link WorkerActivityPump} and runs
 * {@link AgentStartedDetector#detect(WorkerGeneration, long, AgentStartedDetector.HeldTask)} with the PID of the job
 * record. Once per pass the recycling yields an idle slot to a role that waits for one.
 * <p>
 * A pass that finds nothing to do reads the job records and their logs and writes nothing; a log that is unreadable or
 * truncated appends nothing and is read again at the next pass (ADR {@code runtime-worker/011}). Every state change of
 * a generation is written through {@link WorkerSupervisor#replaced(WorkerGeneration)} and its {@link WorkerLifecycle}
 * transition table.
 * <p>
 * The monitor of {@link SupervisorCalls} is taken only to claim a generation's end and to record its result; the end
 * work itself — the fence, the token revoke, the slot release and the read of the terminal state — runs outside it, so
 * a deadline that fires on the supervisor's one timer thread while an end is written is dispatched instead of waiting
 * for the store ({@code SupervisorCalls}). A failure of one generation's step is reported as that generation's failure
 * and the pass goes on to the later generation, and the idle yield's own failure is reported as well, never in place of
 * the generation's.
 *
 * @since 0.1
 */
public final class SupervisionPass {

    private static final CuiLogger LOGGER = new CuiLogger(SupervisionPass.class);

    /**
     * The ends that are evidence of a limit: nobody instructed them. The worker exited, or it was lost, which includes one
     * the supervisor ended for its silence or a missing acknowledgement. An end nobody requested is the empty one.
     */
    private static final Set<Optional<EndCause>> DIED = Set.of(Optional.empty(), Optional.of(EndCause.LOST),
            Optional.of(EndCause.START_FAILURE));

    private final WorkerSupervisor supervisor;
    private final SupervisorCalls calls;
    private final WorkerEnding ending;
    private final WorkerRecycling recycling;
    private final WorkerTaskActivity tasks;
    private final AgentStartedDetector detector;
    private final Function<WorkerGeneration, WorkerActivityPump> pumps;
    private final Map<String, WorkerActivityPump> active = new ConcurrentHashMap<>();
    private final Set<String> beginFailed = ConcurrentHashMap.newKeySet();
    private final Set<String> finished = new HashSet<>();

    /**
     * The claimed ends of workers that made no call, which the start-failure guard is still to be told, in the order
     * they were claimed. Guarded by this pass's monitor.
     */
    private final Deque<UnconnectedEnd> untold = new ArrayDeque<>();

    /**
     * The generations whose claimed end waits until the start-failure guard was told of it. Another run of the pass
     * leaves such an end alone, so no successor starts ahead of the count.
     */
    private final Set<String> awaitingGuard = ConcurrentHashMap.newKeySet();

    /**
     * @param supervisor the supervisor whose registry the pass advances
     * @param calls      the supervisor's inbound calls, which own the per-generation loss detections
     * @param ending     the one end path of a generation
     * @param recycling  the recycling decision of the idle yield
     * @param tasks      the facts of a served task, which name the attempt the {@code agent_started} signal carries
     * @param detector   the {@code agent_started} detection of a generation's process tree
     * @param pumps      the activity pump of one generation, which the caller composes with its mapper and recorder
     * @throws NullPointerException if an argument is {@code null}
     */
    public SupervisionPass(WorkerSupervisor supervisor, SupervisorCalls calls, WorkerEnding ending,
            WorkerRecycling recycling, WorkerTaskActivity tasks, AgentStartedDetector detector,
            Function<WorkerGeneration, WorkerActivityPump> pumps) {
        this.supervisor = Objects.requireNonNull(supervisor, "supervisor");
        this.calls = Objects.requireNonNull(calls, "calls");
        this.ending = Objects.requireNonNull(ending, "ending");
        this.recycling = Objects.requireNonNull(recycling, "recycling");
        this.tasks = Objects.requireNonNull(tasks, "tasks");
        this.detector = Objects.requireNonNull(detector, "detector");
        this.pumps = Objects.requireNonNull(pumps, "pumps");
        // The observation's baseline is taken when a task is handed over, not at the first log read: the supervisor
        // tells this pass, and the pass begins the generation's attempt through its own pump.
        this.supervisor.onTaskOffered(this::offered);
    }

    /**
     * Notes the length of the worker's log at the hand-over and begins the attempt. The length is noted first and needs
     * nothing of the task, so it is kept when the attempt can only be begun by a later pass.
     */
    private void offered(WorkerGeneration generation) {
        reported(generation, () -> {
            var task = generation.leasedTask();
            if (task != null) {
                pumpOf(generation).offered(task, logOf(generation));
            }
            beginAttempt(generation);
        });
    }

    /**
     * Begins the attempt of a task the generation was just handed: takes the observation's baseline before the worker
     * receives the task, so a write that precedes the attempt's first output line is observed. A generation that holds
     * no task, or whose task facts cannot be read, has nothing to begin; the pass retries on its next step, before it
     * reads the log, so the baseline still precedes the lines of that pass.
     * <p>
     * The hand-over is a supervisor call, so nothing may escape here: a store that refuses, an unreadable log and a
     * refused observation are reported as the generation's failure and the call returns.
     *
     * @param generation the generation the task was handed to
     */
    void begin(WorkerGeneration generation) {
        reported(generation, () -> beginAttempt(generation));
    }

    private void reported(WorkerGeneration generation, Runnable step) {
        try {
            step.run();
            beginFailed.remove(generation.generationId());
        } catch (StoreRefusal | UncheckedIOException | IllegalStateException | IllegalArgumentException failure) {
            // One line per generation while the failure persists: the next pass retries silently, so a dead observation
            // does not flood the log with one entry per pass.
            if (beginFailed.add(generation.generationId())) {
                LOGGER.warn(failure, WARN.WORKER_ADVANCE_FAILED, generation.generationId(), failure.getMessage());
            }
        }
    }

    private void beginAttempt(WorkerGeneration generation) {
        if (generation.leasedTask() == null) {
            return;
        }
        var pump = pumpOf(generation);
        // The register may have moved on while this step read the task: a stale begin would close the task the worker
        // now holds. Re-read the lease and repeat with what is current.
        for (var attempt = 0; attempt < 3; attempt++) {
            var leased = current(generation).leasedTask();
            if (leased == null) {
                return;
            }
            var currentFacts = tasks.facts(leased).orElse(null);
            if (currentFacts == null) {
                return;
            }
            pump.begin(leased, generation.generationId(), currentFacts.attempt(), logOf(generation));
            if (leased.equals(current(generation).leasedTask())) {
                return;
            }
        }
    }

    /**
     * The generation as the registry holds it now, or the one given when it holds none. It is read under the monitor of
     * the calls, because a call leases a task and tells this pass of the hand-over under that monitor: a lease read here
     * was told already, so its attempt starts at the length noted then.
     */
    private WorkerGeneration current(WorkerGeneration generation) {
        synchronized (calls) {
            return supervisor.generation(generation.generationId()).orElse(generation);
        }
    }

    private WorkerActivityPump pumpOf(WorkerGeneration generation) {
        return active.computeIfAbsent(generation.generationId(), ignored -> pumps.apply(generation));
    }

    private JobLog logOf(WorkerGeneration generation) {
        var environment = supervisor.environment();
        return new JobLog(JobRecordStore.ofProject(environment.base(), environment.projectId())
                .logPath(generation.jobId()));
    }

    /**
     * Runs one step of the supervision over the supervisor's registry, the job records and the job logs. A failure of
     * one generation's step is reported and the later generations still run, and the idle yield runs even then, so a
     * single failing generation neither hides the others nor starves a role that waits for a slot.
     * <p>
     * A worker that ended before its first call is handed to the start-failure guard between two parts of the step,
     * with no monitor of the pass, the calls or the supervisor held: the guard counts it before the end path starts a
     * successor, so a role the count holds gets none. The tasks of a hold are closed last, so that a task the end path
     * offered again is closed with them, and with no monitor held, because closing them waits for the queue lock. The
     * end path can ask for a successor that the hold refuses; that start closes the tasks itself, under the monitor of
     * the pass, which no holder of the queue lock waits for (ADR {@code runtime-worker/042}).
     */
    public void run() {
        var told = new ArrayList<WorkerGeneration>();
        try {
            advanceAndEnd(told);
        } finally {
            yieldAndClose(told);
        }
    }

    /** Advances the registry and ends the claimed workers, also when a neighbour's step ends in a fault passed on. */
    private void advanceAndEnd(List<WorkerGeneration> told) {
        try {
            advanceAll();
        } finally {
            endUnconnected(told);
        }
    }

    /** Yields an idle slot and closes the tasks of the holds, also when the yield ends in a fault that is passed on. */
    private void yieldAndClose(List<WorkerGeneration> told) {
        try {
            yieldIdleSlot();
        } finally {
            closeHeld(told);
        }
    }

    /** Tells the guard of the claimed ends and completes them, also when a count ends in a fault that is passed on. */
    private void endUnconnected(List<WorkerGeneration> told) {
        try {
            tellGuard(told);
        } finally {
            completeUnconnected(told);
        }
    }

    /** Advances every generation of the registry; the end of a worker that made no call is claimed and left open. */
    private synchronized void advanceAll() {
        var environment = supervisor.environment();
        var now = environment.clock().instant();
        var jobs = JobRecordStore.ofProject(environment.base(), environment.projectId());
        // A task handed over by another path still gets its baseline before its lines are read: the call is a
        // no-op for an attempt already begun, and it retries an attempt whose tail could not be closed at the
        // hand-over.
        for (var generation : supervisor.generations()) {
            if (!generation.terminal() && generation.leasedTask() != null) {
                begin(generation);
            }
        }
        for (var generation : supervisor.generations()) {
            advanceReported(generation, now, jobs);
        }
    }

    /**
     * Tells the start-failure guard of every worker whose end was claimed before its first call, each once. A worker
     * that died or fell silent is one start failure, reported with the output it left. A worker the runtime ended for
     * another reason (its plan ended, a drain, a pause) says nothing about the harness: it counts nothing, and a probe
     * ended so is over. A guard that throws has its failure reported as that generation's; the count is not repeated,
     * and the end of the worker completes all the same. A fault no store or engine contract names is passed on, behind
     * the end and the close of the tasks; the ends not told yet stay for the next step.
     *
     * @param told receives the generations the guard was told of
     */
    private void tellGuard(List<WorkerGeneration> told) {
        var environment = supervisor.environment();
        for (var next = nextUntold(); next.isPresent(); next = nextUntold()) {
            var end = next.get();
            var generation = end.generation();
            told.add(generation);
            try {
                if (end.failed()) {
                    environment.startGuard().startFailed(generation.role(), generation.harness(),
                            outputOf(generation));
                } else {
                    environment.startGuard().probeDeclined(generation.role(), generation.harness());
                }
            } catch (StoreRefusal | UncheckedIOException | InternalFaultException | IllegalStateException
                    | IllegalArgumentException failure) {
                LOGGER.warn(failure, WARN.WORKER_ADVANCE_FAILED, generation.generationId(), failure.getMessage());
            } finally {
                awaitingGuard.remove(generation.generationId());
                // before the first of these ends completes: its successor would wait for the turn of one still to come
                environment.spacing().ended(generation.harness(), generation.generationId());
            }
        }
    }

    /** @return the next claimed end the guard is still to be told, taken off the queue; empty when none is left */
    private synchronized Optional<UnconnectedEnd> nextUntold() {
        return Optional.ofNullable(untold.poll());
    }

    /** Completes the ends the guard was told of; one another run completed meanwhile is left alone. */
    private synchronized void completeUnconnected(List<WorkerGeneration> told) {
        var environment = supervisor.environment();
        var now = environment.clock().instant();
        var jobs = JobRecordStore.ofProject(environment.base(), environment.projectId());
        for (var generation : told) {
            supervisor.generation(generation.generationId()).filter(registered -> !registered.terminal())
                    .ifPresent(registered -> advanceReported(registered, now, jobs));
        }
    }

    /** Lets the guard close the tasks of each role the told ends belong to, when it holds; no monitor is held. */
    private void closeHeld(List<WorkerGeneration> told) {
        var guard = supervisor.environment().startGuard();
        told.stream().map(generation -> List.of(generation.role(), generation.harness())).distinct()
                .forEach(held -> guard.closeHeld(held.getFirst(), held.getLast()));
    }

    /** @return what the worker wrote before it ended, for the operator's report; {@code ""} for an unreadable log */
    private String outputOf(WorkerGeneration generation) {
        return logOf(generation).readWhole(0) instanceof JobLog.Complete(var reading, _) ? reading.jobOutput() : "";
    }

    /**
     * Advances one generation and reports a failure of its step as that generation's: a store that refuses the record,
     * a resource whose read or write fails, a fault of the engine and the settled-record refusal a fallback write meets
     * stop this generation's step alone.
     */
    private void advanceReported(WorkerGeneration generation, Instant now, JobRecordStore jobs) {
        try {
            advance(generation, now, jobs);
        } catch (StoreRefusal | UncheckedIOException | InternalFaultException | IllegalStateException
                | IllegalArgumentException failure) {
            LOGGER.warn(failure, WARN.WORKER_ADVANCE_FAILED, generation.generationId(), failure.getMessage());
        }
    }

    /**
     * Yields an idle slot to a waiting role and reports a failure of the yield instead of letting it replace the
     * failure of a generation's step that is still in flight.
     */
    private synchronized void yieldIdleSlot() {
        try {
            recycling.yieldIdleSlot();
        } catch (StoreRefusal | UncheckedIOException | InternalFaultException | IllegalStateException failure) {
            LOGGER.warn(failure, WARN.WORKER_IDLE_YIELD_FAILED, failure.getMessage());
        }
    }

    /**
     * Advances one generation of the registry: a terminal one is left alone, a running one gets its detection, an
     * ended job completes its end, and a running worker's log and process tree are read. A generation that closed its
     * task without an end path first closes the attempt whose log its pump still holds. The step waits for a call that
     * runs, which may hand the worker a task or close one, so it goes on with the generation as that call left it.
     */
    private void advance(WorkerGeneration read, Instant now, JobRecordStore jobs) {
        if (read.terminal()) {
            return;
        }
        calls.detection(read);
        var generation = current(read);
        if (generation.terminal()) {
            return;
        }
        var job = jobs.read(generation.jobId());
        if (job.isEmpty()) {
            return;
        }
        if (job.get().status().isSettled()) {
            completeEnd(generation, now, jobs, job.get());
            return;
        }
        var task = generation.leasedTask();
        if (task != null) {
            observe(generation, task, job.get(), jobs);
        } else {
            closeAttempt(generation, jobs);
        }
    }

    /**
     * Reads the log a generation's task grew and examines its process tree. The log's offset lives in the pump, so a
     * line the log gained is appended once however often the pass runs.
     */
    private void observe(WorkerGeneration generation, String task, JobRecord job, JobRecordStore jobs) {
        pump(generation, task, jobs);
        var pid = job.pid();
        if (pid == null) {
            return;
        }
        tasks.facts(task).ifPresent(facts -> detector.detect(generation, pid,
                new AgentStartedDetector.HeldTask(task, facts.attempt())));
    }

    /**
     * Appends the lines the job log gained, through the generation's own pump. A task whose facts can no longer be read
     * has no journal this run can append to — the recorder refuses an unknown or closed task — so nothing is appended
     * for it and the pass moves on instead of failing every later pass. The attempts handed over before that task are
     * closed all the same: they need nothing of it, and a worker that ends now leaves no later pass for them.
     */
    private void pump(WorkerGeneration generation, String task, JobRecordStore jobs) {
        var facts = tasks.facts(task).orElse(null);
        var log = new JobLog(jobs.logPath(generation.jobId()));
        if (facts == null) {
            var known = active.get(generation.generationId());
            if (known != null) {
                known.closePrevious(generation.generationId(), log);
            }
            return;
        }
        var pump = pumpOf(generation);
        try {
            pump.pump(task, generation.generationId(), facts.attempt(), log);
        } catch (TaskNotOpenException _) {
            // The task closed between the read of its facts and the append: the recorder refuses an unknown or closed
            // task, and that refusal is a benign race of the pass, not a defect of the worker. Any other failure is not
            // a closed task and reaches the caller.
        }
    }

    /**
     * Closes the attempt a generation's pump still holds after its task closed without an end path: the tail the worker
     * wrote before the close and the attempt's end go to the task that produced them, never to the next one.
     * <p>
     * The generation this pass read may be behind: when the worker was handed a task since, the pump holds that task,
     * and the hand-over closed the attempt before. The number of hand-overs is read before the lease, so one that
     * follows the lease read here is noticed by the pump.
     */
    private void closeAttempt(WorkerGeneration generation, JobRecordStore jobs) {
        var pump = active.get(generation.generationId());
        if (pump == null) {
            return;
        }
        var offers = pump.offers();
        if (current(generation).leasedTask() == null) {
            pump.close(generation.generationId(), new JobLog(jobs.logPath(generation.jobId())), offers);
        }
    }

    /**
     * Settles a generation whose job record is settled: a deadline or the observed exit decides the loss, an exit
     * before the first call is the start failure, and the one end path completes the end exactly once. The generation's
     * log is read once more first, so the tail a worker wrote before its exit is appended before the attempt ends. The
     * generation is claimed under the calls' monitor, the end work runs outside it, and its result is recorded under
     * the monitor again.
     */
    private void completeEnd(WorkerGeneration generation, Instant now, JobRecordStore jobs, JobRecord job) {
        var generationId = generation.generationId();
        var task = generation.leasedTask();
        if (!finished.contains(generationId)) {
            if (task != null) {
                // The log's tail is read before the monitor is taken: a pump writes the journal, not the generation,
                // and the monitor must not hold the supervisor's timer thread for the length of a log read.
                try {
                    pump(generation, task, jobs);
                } catch (OffTrackReportFailure _) {
                    // A pending off-track report that fails must not keep the attempt's end out of the journal:
                    // finish appends the end first and delivers the report; a report that fails at the end of an
                    // attempt is not made again.
                }
            } else {
                // The task closed before the job settled: the tail and the attempt's end still belong to that task.
                closeAttempt(generation, jobs);
            }
            var pump = active.get(generationId);
            if (pump != null) {
                pump.leaveUnopened(new JobLog(jobs.logPath(generation.jobId())));
            }
        }
        // The classification reads the settled record, which is I/O: it happens before the monitor is taken, so a
        // deadline of another generation never waits for it.
        var recorded = recordedEnd(jobs, job);
        var claimed = claimEnd(generation, now, recorded);
        WorkerGeneration terminal = null;
        try {
            if (claimed != null) {
                var claim = atTheUsageLimit(generation, claimed);
                // The journal write is I/O too, and it runs outside the monitor for the same reason; the claim is
                // recorded only once it is written, so a retry after a failure here appends it instead of losing it.
                finishAttempt(generation, claim.cause(), claim.loss(), claim.recorded());
                synchronized (calls) {
                    finished.add(generationId);
                }
                if (claim.unconnected()) {
                    // the guard is told first, with no monitor held; the end completes in the second part of the step
                    awaitingGuard.add(generationId);
                    untold.add(new UnconnectedEnd(generation, claim.startFailed()));
                }
            }
            if (awaitingGuard.contains(generationId)) {
                return;
            }
            terminal = ending.exited(generation);
        } finally {
            recordEnd(generation, terminal);
        }
    }

    /**
     * Tells the usage-limit hold of a claimed end and, where the worker ended at the limit of its harness's account,
     * names that as the cause. The output is read only for a worker that ended without a result, and only where the
     * profile names the line that reports the limit (Model Work § Usage-Limit Hold). No monitor of the calls is held:
     * the log is read and an audit record appended. A claim made again after a failed end keeps the cause it had.
     *
     * @param generation the ended generation
     * @param claim      the claimed end
     * @return the claim with the cause the end completes with
     */
    private Claim atTheUsageLimit(WorkerGeneration generation, Claim claim) {
        if (claim.cause() == EndCause.USAGE_LIMIT) {
            return claim;
        }
        var environment = supervisor.environment();
        var line = claim.withoutResult() ? HeadlessBlock.of(environment.profile()).usageLimit() : null;
        var output = line == null ? "" : outputOf(generation);
        var resetsAt = line == null ? null : UsageLimitLine.refusedUntil(output, line).orElse(null);
        var end = environment.usageLimitHold().ended(generation, resetsAt, output,
                () -> tasksServed(generation) > claim.tasksServed());
        if (!end.atTheLimit()) {
            return claim;
        }
        // named before the record: when the sink refuses that, the repeated end keeps the cause, past the reset as well
        ending.usageLimit(generation);
        environment.usageLimitHold().announce(end);
        return claim.withCause(EndCause.USAGE_LIMIT);
    }

    /**
     * Claims a generation's end under the monitor of the calls: the detection settles, the requested end is read, and
     * the claim is answered with what the attempt's end needs, so the caller appends it and the reading of the settled
     * record and the journal write stay outside the monitor. A generation whose end was claimed before answers
     * {@code null}: its attempt's end is written already.
     *
     * @return the claim, or {@code null} when the generation's end was claimed before
     */
    private @Nullable Claim claimEnd(WorkerGeneration generation, Instant now, @Nullable EndReason recorded) {
        var generationId = generation.generationId();
        synchronized (calls) {
            if (finished.contains(generationId)) {
                return null;
            }
            var detection = calls.detection(generation);
            // The detection settles with every claimed end, so a deadline cannot fire into an end that already ran —
            // also for a settled worker that holds no task. An exit is a loss only while the generation still leases a
            // task: that is the task the loss offers again. A worker that ended without a task has no attempt to lose,
            // and the settled record names its end.
            var exit = detection.exit(now);
            var lostTask = generation.leasedTask() != null ? exit : Optional.<LossSignal>empty();
            lostTask.ifPresent(signal -> {
                // The exit is kept for a retry whose attempt end is not written yet: the settled detection answers
                // nothing, and the pass must still name the exit rather than a plain loss.
                calls.remember(generationId, signal);
                ending.end(generation, signal);
            });
            var loss = lostTask.or(() -> calls.loss(generationId)).orElse(null);
            var requested = ending.requestedCause(generationId).orElse(null);
            if (requested == null && detection.startFailure()) {
                ending.end(generation, EndCause.START_FAILURE);
                requested = ending.requestedCause(generationId).orElse(null);
            }
            return Claim.builder().cause(requested).loss(loss).recorded(recorded)
                    .unconnected(detection.awaitsFirstCall())
                    .withoutResult(DIED.contains(Optional.ofNullable(requested)) && resultOwed(generation, detection))
                    .tasksServed(tasksServed(generation))
                    .build();
        }
    }

    /**
     * @return how many results of the worker were accepted until now
     */
    private int tasksServed(WorkerGeneration read) {
        synchronized (calls) {
            return supervisor.generation(read.generationId()).orElse(read).servedTasks().size();
        }
    }

    /**
     * @return whether the worker still owed a result: it made no call, it holds a task, or its role makes no call and no
     *         result of it was accepted yet. Asked under the monitor of the calls, with the generation as it is now
     */
    private boolean resultOwed(WorkerGeneration read, LossDetection detection) {
        var generation = supervisor.generation(read.generationId()).orElse(read);
        return detection.awaitsFirstCall() || generation.leasedTask() != null
                || detection.makesNoCall() && generation.servedTasks().isEmpty();
    }

    /**
     * Records the result of an end under the monitor of the calls: the terminal lifecycle is carried onto the generation
     * the registry holds now, the end path forgets its request, and the per-generation values are forgotten. A failed
     * end keeps them, and the generation, for the next pass.
     * <p>
     * The registered generation is read again here, because a call that ran while the end work was outside the monitor
     * — a closed task, a completed turn — replaced it after the pass read it; registering the pass's own snapshot would
     * drop those facts. The end path's request is removed only after the registration, so a pause or a forced end that
     * arrives in between finds the end still requested and installs nothing.
     */
    private void recordEnd(WorkerGeneration generation, @Nullable WorkerGeneration terminal) {
        var generationId = generation.generationId();
        synchronized (calls) {
            if (terminal == null) {
                // The end failed and stays owed: the generation keeps its claim, so the retry neither re-reads the log
                // nor appends a second attempt end.
                return;
            }
            try {
                supervisor.replaced(onRegistered(terminal));
                ending.completed(generationId);
                calls.forget(generationId);
            } finally {
                finished.remove(generationId);
                beginFailed.remove(generationId);
                active.remove(generationId);
            }
        }
    }

    /**
     * @param terminal the generation in its terminal state, as the end path derived it from the pass's snapshot
     * @return the generation the registry holds now in that terminal state; the registered value itself when it is
     *         terminal already, and the end path's value when the registry holds none
     */
    private WorkerGeneration onRegistered(WorkerGeneration terminal) {
        return supervisor.generation(terminal.generationId())
                .map(registered -> registered.terminal() ? registered : registered.withLifecycle(terminal.lifecycle()))
                .orElse(terminal);
    }

    /**
     * Appends the attempt's end to the journal of the task the generation held, through the pump that read its log; a
     * generation whose log was never pumped appends nothing, because the attempt has no journal in this run. The
     * attempt's end of one reason is written once: a retry of that end answers the committed entry, while a retry that
     * names another end appends that one ({@link WorkerActivityPump#finish}).
     */
    private void finishAttempt(WorkerGeneration generation, @Nullable EndCause cause, @Nullable LossSignal loss,
            @Nullable EndReason recorded) {
        var task = generation.leasedTask();
        var pump = active.get(generation.generationId());
        if (task != null && pump != null && tasks.facts(task).isPresent()) {
            try {
                pump.finish(task, generation.generationId(), attemptEnd(cause, loss, recorded));
            } catch (TaskNotOpenException | OffTrackReportFailure _) {
                // A task that closed first has no journal entry to append; an end already appended before a failing
                // pending report still lets the generation become terminal.
            }
        }
        // The pump leaves only after its finish completed: a completion that throws keeps the pump, and the retry resumes
        // from its offset instead of re-reading the whole log. A finish that threw after the journal committed the end
        // leaves that end with the pump, so the retry appends no second one.
        active.remove(generation.generationId());
    }

    /**
     * @param cause    why the generation was ended; {@code null} when the registry holds no requested end
     * @param loss     the signal that settled its detection; {@code null} when it was not lost
     * @param recorded the end reason the settled record carries; {@code null} when it carries none
     * @return how the attempt of the held task ended
     */
    static QueueTaskRecord.AttemptEnd attemptEnd(@Nullable EndCause cause, @Nullable LossSignal loss,
            @Nullable EndReason recorded) {
        if (cause == null) {
            return recorded == null ? QueueTaskRecord.AttemptEnd.WORKER_LOST : attemptEndOf(recorded);
        }
        return switch (cause) {
            case TASK_DONE, RECYCLE -> QueueTaskRecord.AttemptEnd.CLOSED;
            case DRAIN -> QueueTaskRecord.AttemptEnd.DRAIN;
            case PAUSE_AT_ONCE -> QueueTaskRecord.AttemptEnd.PAUSED;
            case PLAN_ENDED, CANCELLED, RELEASED -> QueueTaskRecord.AttemptEnd.WITHDRAWN;
            case OFF_TRACK -> QueueTaskRecord.AttemptEnd.OFF_TRACK;
            case START_FAILURE -> QueueTaskRecord.AttemptEnd.START_FAILURE;
            case USAGE_LIMIT -> QueueTaskRecord.AttemptEnd.USAGE_LIMIT;
            case LOST -> loss == null ? QueueTaskRecord.AttemptEnd.WORKER_LOST : loss.reason().attemptEnd();
        };
    }

    /**
     * The end of an attempt whose worker ended without an end the supervisor requested, as the settlement recorded it:
     * an end reason a loss records takes the attempt's end of that loss ({@link LossReason#attemptEnd()}, the one
     * mapping of ADR {@code runtime-worker/020}); a task the worker finished closes its attempt, and a budget, a drain,
     * a start failure and a withdrawal carry their own end.
     *
     * @param recorded the end reason the settled record carries
     * @return how the attempt ended
     */
    private static QueueTaskRecord.AttemptEnd attemptEndOf(EndReason recorded) {
        return LossReason.recording(recorded).map(LossReason::attemptEnd).orElseGet(() -> switch (recorded) {
            case TASK_DONE, IDLE_RECYCLE, IDLE_YIELD, TOKEN_BUDGET, TASKS_PER_GENERATION, ARTIFACT_CHANGED ->
                QueueTaskRecord.AttemptEnd.CLOSED;
            case BUDGET -> QueueTaskRecord.AttemptEnd.BUDGET;
            case DRAIN -> QueueTaskRecord.AttemptEnd.DRAIN;
            case START_FAILURE -> QueueTaskRecord.AttemptEnd.START_FAILURE;
            case WITHDRAWN -> QueueTaskRecord.AttemptEnd.PAUSED;
            default -> throw new IllegalStateException("An end reason no loss records and no arm maps: " + recorded);
        });
    }

    /**
     * @param jobs the job records of the generation's project
     * @param job  the settled record of the generation's job
     * @return the end reason the record carries; {@code null} when it carries none
     */
    private static @Nullable EndReason recordedEnd(JobRecordStore jobs, JobRecord job) {
        return WorkerEnding.recordedTerminal(jobs, job.jobId()).map(WorkerState::endReason).orElse(null);
    }

    /**
     * What a claimed end hands to the attempt's journal write, so that write runs outside the calls' monitor.
     *
     * @param cause         why the generation was ended; {@code null} when the registry holds no requested end
     * @param loss          the signal that settled its detection; {@code null} when it was not lost
     * @param recorded      the end reason the settled record carries; {@code null} when it carries none
     * @param unconnected   whether the worker, of a role with a connection, made no call
     * @param withoutResult whether the worker ended by itself or as lost while it still owed a result
     * @param tasksServed   how many results of the worker were accepted until the claim
     */
    @Builder
    private record Claim(@With @Nullable EndCause cause, @Nullable LossSignal loss, @Nullable EndReason recorded,
    boolean unconnected, boolean withoutResult, int tasksServed) {

        /** @return whether the worker died or was lost before its first call, for no reason of the runtime's */
        private boolean startFailed() {
            return unconnected && (cause == null || cause == EndCause.START_FAILURE || cause == EndCause.LOST);
        }
    }

    /**
     * The end of a worker that made no call.
     *
     * @param generation the generation as the pass read it
     * @param failed     whether the start failed; {@code false} when the runtime ended the worker for another reason
     */
    private record UnconnectedEnd(WorkerGeneration generation, boolean failed) {
    }
}
