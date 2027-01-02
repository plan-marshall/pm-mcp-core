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
import java.time.Duration;
import java.time.InstantSource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import de.planmarshall.core.service.AuditEvent;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The start-failure guard of one supervisor (PM-WORK-3, Start-Failure Guard): it counts the consecutive starts of one
 * role on one harness that failed before the worker's first call, holds the role's starts there once the count reaches
 * {@value #HOLD_THRESHOLD}, and admits one probe after {@link #PROBE_BACKOFF} to find out whether the harness recovered.
 * <p>
 * A start fails when the worker exits before its first call — the launch's job record carries no {@code connected_at} —
 * and when the runtime refuses the launch before its spawn. A worker of a {@code zero_tool} role makes no call at all,
 * so its refused start is never counted here: the supervisor reports it with its cause and ends the one task it was
 * for itself ({@link WorkerProtocol#closeRefused}). It asks the guard before every start, of such a role too, and
 * for such a role the guard never holds.
 * <p>
 * A launch the runtime refuses before its spawn is counted by {@code WorkerSupervisor} through {@link #startFailed}:
 * the four enrolment-store refusals the Store Schemas part names — {@code harness_store_unreadable},
 * {@code harness_tampered}, {@code harness_version_unsupported} and {@code harness_not_enrolled} — a launch the
 * composer cannot compose, a start the runner refuses, and one whose ignored secret files cannot be listed. A refusal
 * of {@code harness_update_unverified} is a decision about that one start and counts nothing (ADR {@code
 * runtime-worker/025}). A spawned worker that died or fell silent before its first call is counted by the supervision
 * pass, the only reader of the settled record, once per generation and before its end is registered. A worker the
 * runtime ended for a reason of its own before that call, as at a drain or with its plan, counts nothing; a probe ended
 * so is declined ({@link #probeDeclined}). So is one that ended at the usage limit of the harness's account, which
 * {@link UsageLimitHold} holds the role for.
 * <p>
 * The guard owns four transitions of the specification:
 * <ul>
 *   <li><em>Count</em>: {@link #startFailed} counts one failure per role and harness and reports it, bounded and
 *       redacted, through the audit log and as its returned value;</li>
 *   <li><em>Hold</em>: at {@value #HOLD_THRESHOLD} consecutive failures the guard holds, and {@link #closeHeld}, which
 *       the supervisor and the pass call once they hold no monitor of their own, closes the role's queued and new tasks
 *       {@code lost} with the reason {@code role_unavailable} through {@link WorkerProtocol#closeUnavailable}, once per
 *       hold; a close that fails is made good by the next call, but not while a probe of the role is under way, whose
 *       own task it would close: a probe that fails makes it good, and one that connects forgets it;</li>
 *   <li><em>Probe</em>: after the backoff the next start of the role on that harness is one probe instead of a hold,
 *       and a probe that fails or is declined before it starts restarts the backoff;</li>
 *   <li><em>Clear</em>: {@link #firstCall} resets the count on the first call of any worker of the role on the
 *       harness — a probe's first call clears the guard — and {@link #clear} does the same when the role's
 *       configuration changes or the harness is enrolled again.</li>
 * </ul>
 * The count is kept per supervisor in a {@link StartFailureState} per role and harness, rebuilt from the supervisor's
 * generation registry when the guard is constructed, so a guard built beside a supervisor that already started workers
 * resumes the count of the generations that exited before their first call instead of counting from zero. {@link #clear}
 * retires those failed generations from the registry, so a later guard over the same registry does not recreate a hold
 * the clear removed. The guard reads the instant of the probe backoff from the injected clock and logs its counted
 * failures and its holds through {@code WORKER_START_FAILED} and {@code WORKER_START_GUARD_HELD}.
 * <p>
 * The guard's monitor is the inner one of the start path: a start counts and asks under the supervisor's monitor. No
 * method of the guard therefore calls into the supervisor or the task protocol while it holds its own
 * (ADR {@code runtime-worker/024}, ADR {@code runtime-worker/042}).
 *
 * @since 0.1
 */
public final class StartFailureGuard implements SupervisorEnvironment.StartGuard {

    /** The number of consecutive start failures after which the guard holds. */
    public static final int HOLD_THRESHOLD = 3;

    /** The backoff after which the next start of the role on the harness is one probe. */
    public static final Duration PROBE_BACKOFF = Duration.ofSeconds(1800);

    private static final CuiLogger LOGGER = new CuiLogger(StartFailureGuard.class);

    private final String projectId;

    private final Supplier<List<WorkerGeneration>> generations;

    private final WorkerProtocol protocol;

    private final AuditSink audit;

    private final InstantSource clock;

    private final Map<StartFailureState.Key, StartFailureState> states = new HashMap<>();

    /**
     * The holds whose tasks are not closed yet, each with the mark of the failure that entered it last. A close removes
     * the mark it began with, so a failure counted meanwhile leaves its own. Concurrent, because the close asks inside
     * a queue transaction, where no monitor of the guard may be waited for.
     */
    private final Map<StartFailureState.Key, Object> unclosed = new ConcurrentHashMap<>();

    /**
     * The roles a probe is under way for. Concurrent like {@link #unclosed}, for the same question inside a queue
     * transaction; written under this guard's monitor alone, with the state it mirrors.
     */
    private final Set<StartFailureState.Key> probing = ConcurrentHashMap.newKeySet();

    /** Held while a hold's tasks are closed, so a second caller returns after the close; taken by {@link #closeHeld} alone. */
    private final Object closing = new Object();

    private final BiConsumer<String, String> retireFailures;

    /**
     * @param projectId   the project whose starts the report names
     * @param generations the supervisor's registered generations, in start order, which the count is rebuilt from
     * @param protocol    the module-boundary contract that closes the role's tasks when the guard holds
     * @param audit       where the report of a counted failure is handed over
     * @param clock       the clock of the probe backoff
     * @throws NullPointerException if a collaborator is {@code null}
     */
    public StartFailureGuard(String projectId, Supplier<List<WorkerGeneration>> generations, WorkerProtocol protocol,
            AuditSink audit, InstantSource clock) {
        this(projectId, generations, protocol, audit, clock, (role, harness) -> {
            // a guard over a registry it cannot retire from: the clear resets this instance only
        });
    }

    /**
     * @param projectId      the project whose starts the report names
     * @param generations    the supervisor's registered generations, in start order, which the count is rebuilt from
     * @param protocol       the module-boundary contract that closes the role's tasks when the guard holds
     * @param audit          where the report of a counted failure is handed over
     * @param clock          the clock of the probe backoff
     * @param retireFailures retires the role's failed generations from the registry, so a guard rebuilt from that
     *                       registry does not recreate a hold that {@link #clear} removed
     * @throws NullPointerException if a collaborator is {@code null}
     */
    public StartFailureGuard(String projectId, Supplier<List<WorkerGeneration>> generations, WorkerProtocol protocol,
            AuditSink audit, InstantSource clock, BiConsumer<String, String> retireFailures) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.generations = Objects.requireNonNull(generations, "generations");
        this.protocol = Objects.requireNonNull(protocol, "protocol");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.retireFailures = Objects.requireNonNull(retireFailures, "retireFailures");
        rebuild();
    }

    /**
     * {@inheritDoc}
     * <p>
     * Once the probe backoff has passed, this answer admits exactly one start as the probe: the caller that receives
     * {@code false} for a holding guard is that probe, and every later start is held again until the probe's first call
     * or its failure settles it.
     */
    @Override
    public synchronized boolean holds(String role, String harness) {
        var key = new StartFailureState.Key(role, harness);
        var state = states.get(key);
        if (state == null || !state.held()) {
            return false;
        }
        if (state.probeInFlight() || clock.instant().isBefore(state.probeDue())) {
            return true;
        }
        states.put(key, state.withProbeInFlight(true));
        probing.add(key);
        return false;
    }

    @Override
    public synchronized boolean heldMeanwhile(String role, String harness) {
        var state = states.get(new StartFailureState.Key(role, harness));
        return state != null && state.held() && !state.probeInFlight();
    }

    /**
     * Records that the probe {@link #holds} admitted never started: the caller declined it before any worker made its
     * first call, so neither {@link #firstCall} nor {@link #startFailed} settles it. The backoff restarts from now, so
     * the guard holds until a later probe is due instead of holding forever.
     * <p>
     * A declined start that the runtime refused is a start failure and goes through {@link #startFailed} as well, which
     * counts it and restarts the same backoff; this method only clears the consumed probe and counts nothing.
     *
     * @param role    the role
     * @param harness the harness id of the harness
     * @throws NullPointerException if a value is {@code null}
     */
    @Override
    public synchronized void probeDeclined(String role, String harness) {
        var key = new StartFailureState.Key(role, harness);
        var state = states.get(key);
        if (state == null || !state.probeInFlight()) {
            return;
        }
        states.put(key, state.withProbeInFlight(false).withProbeDue(clock.instant().plus(PROBE_BACKOFF)));
        probing.remove(key);
    }

    /**
     * {@inheritDoc}
     * <p>
     * The specification requires the clear when the role's configuration changes or the harness is enrolled again; the
     * next start of the role on that harness is then admitted as if no start had failed. The failed generations are
     * retired from the registry the count is rebuilt from, so a guard constructed later over that registry does not
     * recreate the hold the clear removed.
     * <p>
     * The retirement takes the supervisor's monitor and runs before this guard's is taken, because a start counts its
     * failure under the supervisor's. A failure counted between the two steps belongs to the time before the clear and
     * is forgotten with it. A retirement that throws forgets nothing: the hold stays in force and the clear is
     * repeated.
     */
    @Override
    public void clear(String role, String harness) {
        Objects.requireNonNull(role, "role");
        Objects.requireNonNull(harness, "harness");
        retireFailures.accept(role, harness);
        forget(new StartFailureState.Key(role, harness));
    }

    /**
     * Records the first call of a worker of the role on the harness: the count resets, so the guard is open again. A
     * probe worker's first call clears the hold the same way, and a worker that connects after fewer failures resets a
     * count that had not reached the hold.
     *
     * @param role    the role
     * @param harness the harness id of the harness
     * @throws NullPointerException if a value is {@code null}
     */
    @Override
    public void firstCall(String role, String harness) {
        forget(new StartFailureState.Key(role, harness));
    }

    /** Opens the guard again: a hold that is gone closes no task any more. */
    private synchronized void forget(StartFailureState.Key key) {
        states.remove(key);
        unclosed.remove(key);
        probing.remove(key);
    }

    /**
     * Counts one start failure of the role on the harness and reports it: the {@code WORKER_START_FAILED} record carries
     * the consecutive number and the bounded, redacted detail, and the guard hands one
     * {@link AuditEvent#workerStartFailed} record to the audit log per counted failure. Reaching the hold logs
     * {@code WORKER_START_GUARD_HELD} and leaves the role's queued and new tasks to be closed by {@link #closeHeld}; a
     * failure of a holding guard is a failed probe and restarts the backoff the same way. No task is closed here,
     * because the caller may count under the supervisor's monitor. The audit record is appended after the failure was
     * counted: a sink that refuses it ends this call with its failure, and the count, a hold it reached and the end of
     * the probe stay. A caller does not repeat the call. The failure a hold begins with is followed by one more record,
     * {@code worker_starts_stopped}, also when the sink refused the one before; a failed probe of a hold begins none
     * and adds none.
     *
     * @param role    the role whose start failed
     * @param harness the harness id of the harness the start failed on
     * @param logTail the failed worker's own error text, which the report bounds and redacts; {@code null} or blank
     *                reports {@link StartFailureReport#NO_OUTPUT}
     * @return the bounded, redacted report of this failure, which the assembly hands to its clients
     * @throws NullPointerException if the role or the harness is {@code null}
     */
    @Override
    public synchronized StartFailureReport startFailed(String role, String harness, String logTail) {
        var key = new StartFailureState.Key(role, harness);
        var previous = states.getOrDefault(key, StartFailureState.OPEN);
        var counted = previous.consecutiveFailures() + 1;
        var report = StartFailureReport.of(role, harness, logTail);
        LOGGER.warn(WARN.WORKER_START_FAILED, role, harness, counted, report.detail());
        probing.remove(key);
        if (previous.held() || counted >= HOLD_THRESHOLD) {
            states.put(key, StartFailureState.builder()
                    .consecutiveFailures(counted)
                    .held(true)
                    .probeDue(clock.instant().plus(PROBE_BACKOFF))
                    .probeInFlight(false)
                    .lastFailure(report.detail())
                    .build());
            LOGGER.warn(WARN.WORKER_START_GUARD_HELD, role, harness, counted);
            unclosed.put(key, new Object());
        } else {
            states.put(key, StartFailureState.builder()
                    .consecutiveFailures(counted)
                    .held(false)
                    .probeDue(null)
                    .probeInFlight(false)
                    .lastFailure(report.detail())
                    .build());
        }
        // last: a record the sink refuses costs neither the count nor the end of the probe
        try {
            audit.append(AuditEvent.workerStartFailed(projectId, role, harness, report.detail()));
        } finally {
            if (!previous.held() && counted >= HOLD_THRESHOLD) {
                // no later failure writes it: each one finds the guard holding
                audit.append(AuditEvent.workerStartsStopped(role, harness, counted, report.detail()));
            }
        }
        return report;
    }

    /**
     * {@inheritDoc}
     * <p>
     * The tasks are closed outside this guard's monitor, so no count or read of the guard waits for the queue lock. A
     * caller that finds the close begun by another returns once it is done, and closes nothing again. A hold that is
     * cleared before the close, or while it waits for the queue lock, closes nothing. A close the store or its lock
     * refuses is logged and stays owed, so the next caller makes it good and the start that asked keeps its result; a
     * fault the contract of {@link WorkerProtocol#closeUnavailable} does not name is passed on and leaves it owed too.
     * While a probe of the role is under way nothing is closed, an owed close included: the probe's own task is among
     * the role's tasks. A probe admitted while the close waits for the queue lock answers the close's question with
     * no, and that close keeps its mark; a probe that fails or is declined leaves the tasks to this method again.
     */
    @Override
    public void closeHeld(String role, String harness) {
        var key = new StartFailureState.Key(role, harness);
        synchronized (closing) {
            var mark = unclosed.get(key);
            if (mark == null || probing.contains(key)) {
                return;
            }
            var putOff = new AtomicBoolean();
            try {
                protocol.closeUnavailable(role, harness, () -> stillOwed(key, putOff));
                if (!putOff.get()) {
                    // a probe admitted during the wait closed nothing: its failure or decline finds the mark
                    unclosed.remove(key, mark);
                }
            } catch (StoreRefusal | UncheckedIOException | InternalFaultException | IllegalStateException failure) {
                LOGGER.warn(failure, WARN.WORKER_TASKS_NOT_CLOSED, role, harness, failure.getMessage());
            }
        }
    }

    /**
     * Answers a close whether the hold's tasks are still to be closed, and notes when a probe under way puts the
     * close off. It reads concurrent sets alone, so it waits for no monitor.
     */
    private boolean stillOwed(StartFailureState.Key key, AtomicBoolean putOff) {
        if (!unclosed.containsKey(key)) {
            return false;
        }
        if (probing.contains(key)) {
            putOff.set(true);
            return false;
        }
        return true;
    }

    /**
     * Rebuilds the count from the supervisor's generation registry: the generations of one role and harness are read in
     * start order, every generation that exited before its first call — the {@link WorkerLifecycle#START_FAILED} state
     * the one end path enters for {@link EndCause#START_FAILURE} — counts one failure, any generation that reached
     * another lifecycle state resets the count, and one that is still starting neither counts nor resets. A rebuilt
     * count at or past the hold holds, with its probe due one backoff from now and no failure text, because the
     * registry keeps none; whether its tasks were closed is not known, so the next {@link #closeHeld} closes them.
     */
    private void rebuild() {
        var now = clock.instant();
        for (var generation : generations.get()) {
            var key = new StartFailureState.Key(generation.role(), generation.harness());
            var counted = states.getOrDefault(key, StartFailureState.OPEN).consecutiveFailures();
            if (generation.lifecycle() == WorkerLifecycle.START_FAILED) {
                counted++;
            } else if (generation.lifecycle() != WorkerLifecycle.STARTING) {
                counted = 0;
            } else {
                continue;
            }
            if (counted == 0) {
                forget(key);
            } else if (counted >= HOLD_THRESHOLD) {
                states.put(key, StartFailureState.builder()
                        .consecutiveFailures(counted)
                        .held(true)
                        .probeDue(now.plus(PROBE_BACKOFF))
                        .probeInFlight(false)
                        .lastFailure(null)
                        .build());
                unclosed.put(key, new Object());
            } else {
                states.put(key, StartFailureState.builder()
                        .consecutiveFailures(counted)
                        .held(false)
                        .probeDue(null)
                        .probeInFlight(false)
                        .lastFailure(null)
                        .build());
            }
        }
    }
}
