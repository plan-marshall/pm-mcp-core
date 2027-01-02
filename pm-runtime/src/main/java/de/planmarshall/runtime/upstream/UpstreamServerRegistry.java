/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.upstream;

import de.cuioss.tools.logging.CuiLogger;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.SequencedSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.start.DrainParticipant;
import de.planmarshall.runtime.start.IncompleteTerminationException;

/**
 * The registry of the live local upstream MCP server instances (Job Runtime § Local Upstream MCP Servers) and the
 * runtime's drain participant for them.
 * <p>
 * Every instance has one owner: its worker generation for a {@code per_worker} template, its worktree for a
 * {@code shared} one. The registry's listener seam {@link #workerEnded(String)} and {@link #worktreeRemoved(Path)} —
 * the assembly registers them with the end listener of {@code runtime.worker}
 * ({@link de.planmarshall.runtime.worker.WorkerEndListener}) and with the removal seam of {@code runtime.workspace}
 * ({@link de.planmarshall.runtime.workspace.WorktreeRemovals}) — ends every live instance of that owner with
 * {@link UpstreamServerInstance#end()} ({@code SIGTERM}, the grace period, then {@code SIGKILL}). An owner that ends
 * while an instance is still starting is remembered on the start's reservation, and the instance ends once it has
 * started. A second end of an ended instance is a no-op.
 * <p>
 * A worker owner that ended is remembered beyond its starts, so a start that begins after the end is refused instead
 * of running unowned ({@link #beginStart}). Only worker owners are remembered: a generation id is never used again,
 * while a worktree path is, and a remembered path would refuse the legitimate start of a worktree created again at
 * the same place. The memory is bounded: it holds the last {@value #ENDED_WORKER_MEMORY} ended generation ids in the
 * order they ended and forgets the oldest for each one beyond that, so it never grows with the life of the runtime. A
 * start for a generation forgotten that way would run unowned again; by then its job token is revoked and more than
 * {@value #ENDED_WORKER_MEMORY} later generations have ended.
 * <p>
 * A {@code shared} instance is reused by a start of the same template and owner while it lives; a {@code per_worker}
 * start for another worker starts another instance. On the drain ({@link #stopAdmitting()} and {@link #endIdle()}) every
 * instance ends; {@link #awaitQuiet(Instant)} waits until every tracked process has exited and answers {@code false}
 * when the deadline passed first, so the drain reports an instance that did not end rather than finishing silently;
 * {@link #terminateRemaining()} kills the remaining processes and names them. Stopping the runtime closes them too.
 * Every pass over several instances — an owner's end, the drain, the forced end and the stop — goes on after an
 * instance whose end failed and names it in a WARN record (ADR runtime-upstream/008).
 * <p>
 * The process of a start is spawned outside the registry monitor (ADR runtime-upstream/006): the reservation marks
 * the start, and a stop or an owner's end that arrives during the spawn is seen when the process is bound.
 *
 * @since 0.1
 */
public final class UpstreamServerRegistry implements DrainParticipant {

    private static final CuiLogger LOGGER = new CuiLogger(UpstreamServerRegistry.class);

    /** The name of the pool as a drain participant. */
    public static final String PARTICIPANT_NAME = "upstream-servers";

    /** The name of the owner parameter in a null check. */
    private static final String ARG_OWNER = "owner";

    /** The name of the reservation parameter in a null check. */
    private static final String ARG_RESERVATION = "reservation";

    /** The name of the instance id parameter in a null check. */
    private static final String ARG_INSTANCE_ID = "instanceId";

    private static final long WAIT_SLICE_MILLIS = 50;

    private static final long FORCE_WAIT_SECONDS = 5;

    /** The pass named in the record of an end that failed at its owner's end. */
    private static final String PASS_OWNER_END = "owner end";

    /** The pass named in the record of an end that failed at the drain. */
    private static final String PASS_DRAIN = "drain";

    /** The pass named in the record of an end that failed at the stop of the runtime. */
    private static final String PASS_STOP = "stop";

    /** The pass named in the record of a forced end that failed after the drain's deadline. */
    private static final String PASS_FORCED_END = "forced end";

    /** The pass named in the record of a failed end of a process whose start failed or was ended. */
    private static final String PASS_FAILED_START = "failed start";

    /** How many ended worker owners the registry remembers; the oldest is forgotten for each one beyond it. */
    static final int ENDED_WORKER_MEMORY = 8192;

    private final InstantSource clock;
    private final int endedWorkerMemory;
    private final SequencedSet<String> endedWorkers = new LinkedHashSet<>();
    private final Map<String, UpstreamServerInstance> tracked = new LinkedHashMap<>();
    private final Map<Key, String> activeByKey = new HashMap<>();
    private final Map<String, Key> keyById = new HashMap<>();
    private final Map<Key, Reservation> pendingByKey = new HashMap<>();
    private final Map<UpstreamServerOwner, OwnerTracking> owners = new HashMap<>();
    private final Set<Reservation> reservations = new HashSet<>();
    private final Map<String, Spawned> unended = new LinkedHashMap<>();
    private boolean admitting = true;
    private boolean closed;

    /**
     * @param clock the clock the drain's wait deadline is measured on
     * @throws NullPointerException if the clock is {@code null}
     */
    public UpstreamServerRegistry(InstantSource clock) {
        this(clock, ENDED_WORKER_MEMORY);
    }

    /**
     * @param clock             the clock the drain's wait deadline is measured on
     * @param endedWorkerMemory how many ended worker owners are remembered
     * @throws NullPointerException     if the clock is {@code null}
     * @throws IllegalArgumentException if the memory holds no owner
     */
    UpstreamServerRegistry(InstantSource clock, int endedWorkerMemory) {
        this.clock = Objects.requireNonNull(clock, "clock");
        if (endedWorkerMemory < 1) {
            throw new IllegalArgumentException("The memory of ended workers holds at least one owner");
        }
        this.endedWorkerMemory = endedWorkerMemory;
    }

    /** @return how many ended worker owners are remembered at this moment */
    synchronized int rememberedWorkerEnds() {
        return endedWorkers.size();
    }

    @Override
    public String name() {
        return PARTICIPANT_NAME;
    }

    /**
     * @param owner     the owner
     * @param reference the template reference
     * @param pin       the effective record's pin the instance was started from
     * @return the live active instance of that owner, template reference and pin, when one is registered, is not ending
     *         and was not retired by a failed end at its owner's end
     */
    public synchronized Optional<UpstreamServerInstance> findActive(UpstreamServerOwner owner, TemplateRef reference,
            String pin) {
        Objects.requireNonNull(owner, ARG_OWNER);
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(pin, "pin");
        var id = activeByKey.get(new Key(owner, reference, pin));
        if (id == null) {
            return Optional.empty();
        }
        var instance = tracked.get(id);
        // read in this order: a failed end retires the instance before it is no end in progress any more
        return instance == null || instance.state() == UpstreamServerInstance.State.ENDED || instance.ending()
                || instance.retired() ? Optional.empty() : Optional.of(instance);
    }

    /**
     * Records the beginning of a start before its catalogue is loaded, so an owner end during that load is seen by
     * the claim and the owner's bookkeeping lives only while a start still needs it. A worker owner that ended before
     * this call is refused here, before anything is loaded or reserved.
     *
     * @param owner the owner the start belongs to
     * @return the start's mark, passed to {@link #claim} and released by {@link #endStart}
     * @throws IllegalStateException if the owner is a worker that ended already
     */
    synchronized StartMark beginStart(UpstreamServerOwner owner) {
        Objects.requireNonNull(owner, ARG_OWNER);
        if (owner.type() == UpstreamServerOwner.Type.WORKER && endedWorkers.contains(owner.id())) {
            throw new IllegalStateException("The upstream server owner ended before the start began");
        }
        var tracking = owners.computeIfAbsent(owner, _ -> new OwnerTracking());
        tracking.starts++;
        return new StartMark(owner, tracking.ends);
    }

    /**
     * Releases one start's owner bookkeeping after its claim has been made or abandoned.
     *
     * @param mark the start's mark
     */
    synchronized void endStart(StartMark mark) {
        Objects.requireNonNull(mark, "mark");
        var tracking = owners.get(mark.owner());
        if (tracking == null) {
            return;
        }
        tracking.starts--;
        if (tracking.starts == 0) {
            owners.remove(mark.owner(), tracking);
        }
    }

    /**
     * Ends every live instance of an owner and marks the starting reservations of that owner ended, so they end the
     * moment they have started. A worker owner is remembered as ended, so a later start for it is refused. An instance
     * whose termination signal was refused keeps running and is named in a WARN record; the drain ends it. An end that
     * fails with a runtime fault is named in a WARN record too, the other instances of the owner are ended, and the
     * instance is given to no later start.
     *
     * @param owner the owner that ended
     * @return how many live instances this call ended
     */
    public int ownerEnded(UpstreamServerOwner owner) {
        Objects.requireNonNull(owner, ARG_OWNER);
        List<UpstreamServerInstance> toEnd;
        synchronized (this) {
            var tracking = owners.get(owner);
            if (tracking != null) {
                tracking.ends++;
            }
            rememberEnded(owner);
            for (var reservation : reservations) {
                if (reservation.owner.equals(owner)) {
                    reservation.ended = true;
                }
            }
            toEnd = tracked.values().stream()
                    .filter(instance -> instance.owner().equals(owner))
                    .filter(instance -> !instance.settled()).toList();
            // the ends run one after the other: no start is given one that waits for its turn
            toEnd.forEach(UpstreamServerInstance::ownerEnded);
        }
        var ended = 0;
        for (var instance : toEnd) {
            if (attempt(instance.id(), PASS_OWNER_END, () -> endForOwner(instance))) {
                ended++;
            }
        }
        return ended;
    }

    /**
     * Runs the end of one instance within a pass over several. A runtime fault of that end — of the signalling
     * primitive, of the egress proxy's close — is said in a WARN record with the instance and the pass and does not
     * leave the pass, so the instances after it are ended all the same (ADR runtime-upstream/008).
     *
     * @return what the end answered; {@code false} when it failed
     */
    // the signalling primitive and the proxy's close may fail any runtime way; the pass must reach the next instance
    @SuppressWarnings("java:S1181")
    private static boolean attempt(String instanceId, String pass, BooleanSupplier end) {
        try {
            return end.getAsBoolean();
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            LOGGER.warn(failure, WARN.UPSTREAM_SERVER_END_FAILED, instanceId, pass);
            return false;
        }
    }

    /**
     * Ends an instance because its owner ended. A refused signal is said in a WARN record, because nothing ends this
     * owner's instance again before the drain; an end another caller has in progress is not a refusal and is not
     * said.
     *
     * @return whether this call ended the instance
     */
    private static boolean endForOwner(UpstreamServerInstance instance) {
        if (instance.endForOwner()) {
            return true;
        }
        if (!instance.endInProgress() && instance.state() == UpstreamServerInstance.State.RUNNING) {
            var owner = instance.owner();
            LOGGER.warn(WARN.UPSTREAM_SERVER_OUTLIVES_OWNER, instance.id(), owner.type().wireName(), owner.id());
        }
        return false;
    }

    /**
     * Remembers an ended worker owner, the newest last, and forgets the oldest beyond the bound. A worktree owner is
     * not remembered: its path is used again by a worktree created at the same place.
     */
    private void rememberEnded(UpstreamServerOwner owner) {
        if (owner.type() != UpstreamServerOwner.Type.WORKER) {
            return;
        }
        if (endedWorkers.add(owner.id()) && endedWorkers.size() > endedWorkerMemory) {
            endedWorkers.removeFirst();
        }
    }

    /**
     * The listener seam for the worker end of {@code runtime.worker}: ends every instance owned by that worker
     * generation and remembers the generation, so a later start for it is refused.
     *
     * @param workerId the generation id of the worker, which equals its job id
     */
    public void workerEnded(String workerId) {
        Objects.requireNonNull(workerId, "workerId");
        ownerEnded(UpstreamServerOwner.worker(workerId));
    }

    /**
     * The listener seam for the worktree removal of {@code runtime.workspace}: ends every instance owned by that
     * worktree. The path is not remembered, so a worktree created again at the same place starts its server.
     *
     * @param worktree the removed worktree path
     */
    public void worktreeRemoved(Path worktree) {
        Objects.requireNonNull(worktree, "worktree");
        ownerEnded(UpstreamServerOwner.worktree(worktree));
    }

    /**
     * Claims the start of a template for an owner: returns the live active instance, joins a start that is already
     * pending for the same owner, reference and pin, or reserves the start for this caller so an owner end that
     * arrives before the instance is registered reaches the instance the moment it has started. Admission is checked
     * again after every wait; an owner that ended while the catalogue was loading is refused before any reservation.
     *
     * @param owner     the owner
     * @param reference the template reference
     * @param pin       the effective record's pin the start is committed to
     * @param start     the mark the caller was given before loading its catalogue
     * @return the claim: an active instance, a leader reservation or a pending start to await
     * @throws IllegalStateException if admission closed or the owner ended while the catalogue was loading
     * @throws IllegalArgumentException if the mark belongs to another owner
     */
    synchronized Claim claim(UpstreamServerOwner owner, TemplateRef reference, String pin, StartMark start) {
        Objects.requireNonNull(owner, ARG_OWNER);
        Objects.requireNonNull(reference, "reference");
        Objects.requireNonNull(pin, "pin");
        Objects.requireNonNull(start, "start");
        if (!owner.equals(start.owner())) {
            throw new IllegalArgumentException("The start mark belongs to another owner");
        }
        var key = new Key(owner, reference, pin);
        while (true) {
            requireAdmitting();
            requireOwnerLifetime(owner, start.ends());
            var claim = claimNow(owner, key);
            if (claim.isPresent()) {
                return claim.orElseThrow();
            }
            try {
                wait(WAIT_SLICE_MILLIS);
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while awaiting an upstream server change");
            }
        }
    }

    private Optional<Claim> claimNow(UpstreamServerOwner owner, Key key) {
        var id = activeByKey.get(key);
        var current = id == null ? null : tracked.get(id);
        // read in this order: a failed end retires the instance before it is no end in progress any more
        var live = current != null && current.state() != UpstreamServerInstance.State.ENDED;
        var ending = live && current.ending();
        if (live && !ending && !current.retired()) {
            return Optional.of(new Claim.Active(current));
        }
        var pending = pendingByKey.get(key);
        if (ending || pending != null && pending.ended) {
            return Optional.empty();
        }
        if (pending == null) {
            return Optional.of(new Claim.Leader(reserve(owner, key)));
        }
        return Optional.of(new Claim.Follower(pending.started()));
    }

    private void requireAdmitting() {
        if (!admitting) {
            throw new IllegalStateException("The upstream server registry does not admit starts during the drain");
        }
    }

    private void requireOwnerLifetime(UpstreamServerOwner owner, long startEnds) {
        var tracking = owners.get(owner);
        var currentEnds = tracking == null ? 0L : tracking.ends;
        if (currentEnds != startEnds) {
            throw new IllegalStateException("The upstream server owner ended before the start was claimed");
        }
    }

    private Reservation reserve(UpstreamServerOwner owner, Key key) {
        var reservation = new Reservation(owner, key);
        reservations.add(reservation);
        pendingByKey.put(key, reservation);
        return reservation;
    }

    /**
     * Spawns the process of a reservation outside the registry monitor, so a slow spawn holds no other owner's claim,
     * lookup or end (ADR runtime-upstream/006). The reservation is checked before the spawn and again, under the
     * monitor, when the spawned process is bound to it: a reservation a stop or its owner's end marked ended in
     * between has its process group killed ({@link #endSpawned}) and the start refused. A process that is bound is
     * visible to {@link #terminateRemaining()}.
     *
     * @param reservation the leader reservation
     * @param instanceId  the instance id
     * @param termination the termination protocol of the process group
     * @param spawner     the spawn call
     * @return the spawned process, bound to its reservation
     * @throws IOException              if the spawn fails
     * @throws IllegalStateException    if the reservation ended before the spawn or during it
     * @throws NullPointerException     if an argument is {@code null}
     */
    Process launch(Reservation reservation, String instanceId, TerminationProtocol termination,
            ProcessLauncher spawner) throws IOException {
        Objects.requireNonNull(reservation, ARG_RESERVATION);
        Objects.requireNonNull(instanceId, ARG_INSTANCE_ID);
        Objects.requireNonNull(termination, "termination");
        Objects.requireNonNull(spawner, "spawner");
        synchronized (this) {
            if (reservation.ended) {
                throw new IllegalStateException("The upstream server start ended before its process could spawn");
            }
            reservation.instanceId = instanceId;
        }
        var spawned = new Spawned(instanceId, spawner.launch(), termination);
        synchronized (this) {
            if (!reservation.ended) {
                reservation.spawned = spawned;
                return spawned.process();
            }
        }
        endSpawned(spawned);
        throw new IllegalStateException("The upstream server start ended while its process spawned");
    }

    /**
     * Ends a spawned process that became no instance, with its whole group. An end that fails is said in a WARN record
     * and does not reach the caller, whose start failed for a reason of its own; the process stays tracked while it or
     * its group lives, so {@link #awaitQuiet} waits for it and the drain and the stop try again. A process that was
     * registered as an instance is tracked as that already.
     *
     * @param spawned the spawned process
     */
    void endSpawned(Spawned spawned) {
        Objects.requireNonNull(spawned, "spawned");
        boolean afterTheStop;
        synchronized (this) {
            afterTheStop = closed;
            if (!tracked.containsKey(spawned.instanceId())) {
                unended.put(spawned.instanceId(), spawned);
            }
        }
        var ended = attemptUnended(spawned, PASS_FAILED_START);
        if (!ended && afterTheStop) {
            // the stop has passed over what was tracked before this process: it gets its second try here
            ended = attemptUnended(spawned, PASS_STOP);
        }
        if (!ended) {
            RemainingGroupWatch.start(spawned.process(), spawned.termination(), () -> isUnended(spawned),
                    () -> forget(spawned));
        }
    }

    private boolean attemptUnended(Spawned spawned, String pass) {
        return attempt(spawned.instanceId(), pass, () -> endUnended(spawned));
    }

    /**
     * Kills the process and its group, waits for the exit of the leader and then takes the process out of tracking.
     *
     * @return whether the leader exited within the wait
     */
    private boolean endUnended(Spawned spawned) {
        spawned.kill();
        awaitExit(spawned.process());
        if (spawned.process().isAlive()) {
            return false;
        }
        forget(spawned);
        return true;
    }

    private synchronized boolean isUnended(Spawned spawned) {
        return unended.containsKey(spawned.instanceId());
    }

    private synchronized void forget(Spawned spawned) {
        unended.remove(spawned.instanceId());
        notifyAll();
    }

    /** The spawn call of a reservation, run outside the registry monitor. */
    @FunctionalInterface
    interface ProcessLauncher {

        /**
         * @return the spawned process
         * @throws IOException if the process cannot be started
         */
        Process launch() throws IOException;
    }

    /** Releases a reservation whose start failed before any instance was created, failing a joined follower too. */
    synchronized void cancel(Reservation reservation, @Nullable Throwable failure) {
        Objects.requireNonNull(reservation, ARG_RESERVATION);
        reservations.remove(reservation);
        pendingByKey.remove(reservation.key(), reservation);
        notifyAll();
        reservation.started().completeExceptionally(failure == null
                ? new IllegalStateException("The upstream server start was cancelled") : failure);
    }

    /**
     * Registers a started instance. An instance whose reservation was ended by its owner while starting ends at once
     * and does not become active, and stays tracked until its process exits; a live instance of the same owner and
     * template reference stays active.
     *
     * @param instance    the started instance
     * @param reservation the start's reservation
     */
    void register(UpstreamServerInstance instance, Reservation reservation) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(reservation, ARG_RESERVATION);
        boolean endedDuringStart;
        synchronized (this) {
            reservations.remove(reservation);
            pendingByKey.remove(reservation.key(), reservation);
            endedDuringStart = reservation.ended;
            tracked.put(instance.id(), instance);
            if (!endedDuringStart) {
                var key = reservation.key();
                activeByKey.put(key, instance.id());
                keyById.put(instance.id(), key);
            }
            notifyAll();
        }
        try {
            instance.markRunning();
        } finally {
            // a start that fails here is ended by its launcher; the watcher then takes the instance out of tracking
            instance.startWatching();
        }
        if (endedDuringStart) {
            endForOwner(instance);
        }
        reservation.started().complete(instance);
    }

    /** Removes an ended instance from the active map; its process may still be exiting and stays tracked until then. */
    synchronized void activeEnded(String instanceId) {
        Objects.requireNonNull(instanceId, ARG_INSTANCE_ID);
        var key = keyById.remove(instanceId);
        if (key != null && instanceId.equals(activeByKey.get(key))) {
            activeByKey.remove(key);
        }
        notifyAll();
    }

    /** Removes an exited process from the tracked map and wakes a waiting drain. */
    synchronized void processExited(String instanceId) {
        Objects.requireNonNull(instanceId, ARG_INSTANCE_ID);
        tracked.remove(instanceId);
        var key = keyById.remove(instanceId);
        if (key != null && instanceId.equals(activeByKey.get(key))) {
            activeByKey.remove(key);
        }
        notifyAll();
    }

    @Override
    public synchronized Optional<List<Running>> running() {
        var items = new LinkedHashMap<String, Running>();
        tracked.forEach((id, instance) -> items.put(id, running(id, instance.owner())));
        for (var reservation : reservations) {
            var id = reservation.runningId();
            items.putIfAbsent(id, running(id, reservation.owner));
        }
        unended.keySet().forEach(id -> items.putIfAbsent(id, new Running(Kind.SERVER, id, null)));
        return Optional.of(List.copyOf(items.values()));
    }

    /** A worker owner scopes its server by its generation id; a worktree owner has no scope that is no path. */
    private static Running running(String id, UpstreamServerOwner owner) {
        return new Running(Kind.SERVER, id,
                owner.type() == UpstreamServerOwner.Type.WORKER ? owner.id() : null);
    }

    @Override
    public synchronized void stopAdmitting() throws IOException {
        admitting = false;
        for (var reservation : reservations) {
            reservation.ended = true;
        }
    }

    @Override
    public void endIdle() {
        List<UpstreamServerInstance> toEnd;
        List<Spawned> leftOver;
        synchronized (this) {
            for (var reservation : reservations) {
                reservation.ended = true;
            }
            toEnd = tracked.values().stream()
                    .filter(instance -> !instance.settled()).toList();
            leftOver = List.copyOf(unended.values());
            notifyAll();
        }
        if (!toEnd.isEmpty() || !leftOver.isEmpty()) {
            Thread.ofVirtual().name("upstream-end-idle").start(() -> {
                toEnd.forEach(instance -> attempt(instance.id(), PASS_DRAIN, instance::end));
                leftOver.forEach(spawned -> attemptUnended(spawned, PASS_DRAIN));
            });
        }
    }

    @Override
    public synchronized void readmit() {
        admitting = true;
    }

    @Override
    public synchronized boolean awaitQuiet(Instant deadline) throws InterruptedException {
        Objects.requireNonNull(deadline, "deadline");
        while (!tracked.isEmpty() || !reservations.isEmpty() || !unended.isEmpty()) {
            var remainingMillis = Duration.between(clock.instant(), deadline).toMillis();
            if (remainingMillis <= 0) {
                return false;
            }
            wait(Math.min(remainingMillis, WAIT_SLICE_MILLIS));
        }
        return true;
    }

    /**
     * Kills what still runs after the drain's deadline: the bound process of a pending start, a process whose end
     * failed before it became an instance, and every instance that is alive or not settled.
     *
     * @return the ids of what was ended
     * @throws IncompleteTerminationException if the end of one failed; it names that one and carries the ids of the
     *                                        others, which are ended all the same
     */
    @Override
    public List<String> terminateRemaining() throws IncompleteTerminationException {
        List<UpstreamServerInstance> toKill;
        Map<String, Spawned> pending;
        synchronized (this) {
            toKill = new ArrayList<>(tracked.values());
            pending = new LinkedHashMap<>(unended);
            for (var reservation : reservations) {
                if (reservation.spawned != null) {
                    pending.put(reservation.spawned.instanceId(), reservation.spawned);
                }
            }
        }
        var terminated = new ArrayList<String>();
        var failed = new ArrayList<String>();
        for (var spawned : pending.values()) {
            if (!attempt(spawned.instanceId(), PASS_FORCED_END, () -> killPending(spawned, terminated))) {
                failed.add(spawned.instanceId());
            }
        }
        for (var instance : toKill) {
            if (instance.alive() || !instance.settled()) {
                var ended = attempt(instance.id(), PASS_FORCED_END, () -> {
                    instance.forceKill();
                    return true;
                });
                (ended ? terminated : failed).add(instance.id());
            }
        }
        if (!failed.isEmpty()) {
            throw new IncompleteTerminationException(terminated, failed);
        }
        return List.copyOf(terminated);
    }

    /**
     * Kills a spawned process that is no instance, and names it when it or its group lived.
     *
     * @return whether its leader exited; one that outlives {@code SIGKILL} is not ended and not named as terminated
     */
    private boolean killPending(Spawned spawned, List<String> terminated) {
        var lived = spawned.lives();
        if (!endUnended(spawned)) {
            return false;
        }
        if (lived) {
            terminated.add(spawned.instanceId());
        }
        return true;
    }

    private static void awaitExit(Process process) {
        try {
            process.waitFor(Duration.ofSeconds(FORCE_WAIT_SECONDS));
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() throws IOException {
        stopAdmitting();
        List<UpstreamServerInstance> toEnd;
        List<Spawned> leftOver;
        synchronized (this) {
            closed = true;
            leftOver = List.copyOf(unended.values());
            toEnd = tracked.values().stream()
                    .filter(instance -> !instance.settled()).toList();
        }
        leftOver.forEach(spawned -> attemptUnended(spawned, PASS_STOP));
        for (var instance : toEnd) {
            attempt(instance.id(), PASS_STOP, instance::end);
        }
    }

    /** The claim of one start: an active instance, a leader reservation or a pending start to await. */
    sealed interface Claim permits Claim.Active, Claim.Leader, Claim.Follower {

        /**
         * A live instance that already serves the owner and template reference.
         *
         * @param instance the active instance
         */
        record Active(UpstreamServerInstance instance) implements Claim {
        }

        /**
         * The caller reserves the start and must register or cancel it.
         *
         * @param reservation the reservation
         */
        record Leader(Reservation reservation) implements Claim {
        }

        /**
         * A start of the same owner and template reference is pending; await its instance.
         *
         * @param started the future of the pending start's instance
         */
        record Follower(CompletableFuture<UpstreamServerInstance> started) implements Claim {
        }
    }

    /** The bookkeeping of one owner while at least one of its starts still needs the owner's end count. */
    private static final class OwnerTracking {

        private long ends;
        private int starts;
    }

    /**
     * The mark of a start that began before its catalogue was loaded.
     *
     * @param owner the owner the start belongs to
     * @param ends  the owner's end count the start captured
     */
    record StartMark(UpstreamServerOwner owner, long ends) {
    }

    /** The key of a template reference, owner and effective pin for the active instance. */
    private record Key(UpstreamServerOwner owner, TemplateRef reference, String pin) {
    }

    /**
     * A spawned process that is no instance: its start is pending, failed or was ended.
     *
     * @param instanceId  the id its instance has or would have had
     * @param process     the spawned process, the leader of its group
     * @param termination the termination protocol of the process group
     */
    record Spawned(String instanceId, Process process, TerminationProtocol termination) {

        /** @return whether the leader or a member of its group lives */
        private boolean lives() {
            return process.isAlive() || termination.groupAlive(process.pid());
        }

        /**
         * Sends {@code SIGKILL} to the whole process group while the leader or a member of it lives, then ends the
         * leader by its handle, which also ends a launcher that had not made its group yet.
         *
         * @throws IllegalStateException if the kernel refused the signal to the group
         */
        private void kill() {
            try {
                if (lives() && termination.killGroupNow(process.pid())
                        .ending() == TerminationProtocol.Ending.SIGNAL_REFUSED) {
                    throw new IllegalStateException("The signal to the process group was refused");
                }
            } finally {
                process.destroyForcibly();
            }
        }
    }

    /**
     * One start that has reserved its instance, before the instance is registered.
     *
     * @since 0.1
     */
    static final class Reservation {

        private final UpstreamServerOwner owner;
        private final Key key;
        private final CompletableFuture<UpstreamServerInstance> started = new CompletableFuture<>();
        private @Nullable Spawned spawned;
        private String instanceId = UpstreamServerInstance.newId();
        private boolean ended;

        private Reservation(UpstreamServerOwner owner, Key key) {
            this.owner = owner;
            this.key = key;
        }

        /** @return the instance id reserved for this start, before its launch as behind it */
        String instanceId() {
            return instanceId;
        }

        /** @return the reserved instance id, or the spawned process's id once launch bound one */
        private String runningId() {
            return spawned != null ? spawned.instanceId() : instanceId;
        }

        private Key key() {
            return key;
        }

        private CompletableFuture<UpstreamServerInstance> started() {
            return started;
        }
    }
}
