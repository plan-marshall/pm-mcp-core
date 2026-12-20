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

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.runtime.start.DrainParticipant;

/**
 * The registry of the live local upstream MCP server instances (Job Runtime § Local Upstream MCP Servers) and the
 * runtime's drain participant for them.
 * <p>
 * Every instance has one owner: its worker for a {@code per_worker} template, its worktree for a {@code shared} one.
 * The registry's listener seam {@link #workerEnded(String)} and {@link #worktreeRemoved(Path)} — at the head neither
 * {@code runtime.worker} nor {@code runtime.workspace} publishes an event, so these are the narrowest seam the assembly
 * wires to the worker end and the worktree removal — ends every live instance of that owner with
 * {@link UpstreamServerInstance#end()} ({@code SIGTERM}, the grace period, then {@code SIGKILL}). An owner that ends
 * while an instance is still starting is remembered on the start's reservation, and the instance ends once it has
 * started. A second end of an ended instance is a no-op.
 * <p>
 * A {@code shared} instance is reused by a start of the same template and owner while it lives; a {@code per_worker}
 * start for another worker starts another instance. On the drain ({@link #stopAdmitting()} and {@link #endIdle()}) every
 * instance ends; {@link #awaitQuiet(Instant)} waits until every tracked process has exited and answers {@code false}
 * when the deadline passed first, so the drain reports an instance that did not end rather than finishing silently;
 * {@link #terminateRemaining()} kills the remaining processes and names them. Stopping the runtime closes them too.
 *
 * @since 0.1
 */
public final class UpstreamServerRegistry implements DrainParticipant {

    /** The name of the pool as a drain participant. */
    public static final String PARTICIPANT_NAME = "upstream-servers";

    /** The name of the owner parameter in a null check. */
    private static final String ARG_OWNER = "owner";

    private static final long WAIT_SLICE_MILLIS = 50;

    private final InstantSource clock;
    private final Map<String, UpstreamServerInstance> tracked = new LinkedHashMap<>();
    private final Map<Key, String> activeByKey = new HashMap<>();
    private final Map<String, Key> keyById = new HashMap<>();
    private final Set<Reservation> reservations = new HashSet<>();
    private boolean admitting = true;

    /**
     * @param clock the clock the drain's wait deadline is measured on
     * @throws NullPointerException if the clock is {@code null}
     */
    public UpstreamServerRegistry(InstantSource clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public String name() {
        return PARTICIPANT_NAME;
    }

    /**
     * @param owner     the owner
     * @param reference the template reference
     * @return the live active instance of that owner and template reference, when one is registered and not ended
     */
    public synchronized Optional<UpstreamServerInstance> findActive(UpstreamServerOwner owner, TemplateRef reference) {
        Objects.requireNonNull(owner, ARG_OWNER);
        Objects.requireNonNull(reference, "reference");
        var id = activeByKey.get(new Key(owner, reference));
        if (id == null) {
            return Optional.empty();
        }
        var instance = tracked.get(id);
        return instance == null || instance.state() == UpstreamServerInstance.State.ENDED ? Optional.empty()
                : Optional.of(instance);
    }

    /**
     * Ends every live instance of an owner and marks the starting reservations of that owner ended, so they end the
     * moment they have started.
     *
     * @param owner the owner that ended
     * @return how many live instances this call ended
     */
    public int ownerEnded(UpstreamServerOwner owner) {
        Objects.requireNonNull(owner, ARG_OWNER);
        List<UpstreamServerInstance> toEnd;
        synchronized (this) {
            for (var reservation : reservations) {
                if (reservation.owner.equals(owner)) {
                    reservation.ended = true;
                }
            }
            toEnd = tracked.values().stream()
                    .filter(instance -> instance.owner().equals(owner))
                    .filter(instance -> instance.state() != UpstreamServerInstance.State.ENDED).toList();
        }
        var ended = 0;
        for (var instance : toEnd) {
            if (instance.end()) {
                ended++;
            }
        }
        return ended;
    }

    /**
     * The listener seam for the worker end of {@code runtime.worker}: ends every instance owned by that worker.
     *
     * @param workerId the worker id
     */
    public void workerEnded(String workerId) {
        Objects.requireNonNull(workerId, "workerId");
        ownerEnded(UpstreamServerOwner.worker(workerId));
    }

    /**
     * The listener seam for the worktree removal of {@code runtime.workspace}: ends every instance owned by that
     * worktree.
     *
     * @param worktree the removed worktree path
     */
    public void worktreeRemoved(Path worktree) {
        Objects.requireNonNull(worktree, "worktree");
        ownerEnded(UpstreamServerOwner.worktree(worktree));
    }

    /**
     * Reserves a start of a template for an owner, so an owner end that arrives before the instance is registered
     * reaches the instance the moment it has started.
     *
     * @param owner     the owner
     * @param reference the template reference
     * @return the reservation, released by {@link #register} or {@link #cancel}
     * @throws IllegalStateException if the registry stopped admitting starts
     */
    synchronized Reservation reserve(UpstreamServerOwner owner, TemplateRef reference) {
        Objects.requireNonNull(owner, ARG_OWNER);
        Objects.requireNonNull(reference, "reference");
        if (!admitting) {
            throw new IllegalStateException("The upstream server registry does not admit starts during the drain");
        }
        var reservation = new Reservation(owner, reference);
        reservations.add(reservation);
        return reservation;
    }

    /** Releases a reservation whose start failed before any instance was created. */
    synchronized void cancel(Reservation reservation) {
        Objects.requireNonNull(reservation, "reservation");
        reservations.remove(reservation);
    }

    /**
     * Registers a started instance. An instance whose reservation was ended by its owner while starting ends at once,
     * without becoming active; a live instance of the same owner and template reference stays active.
     *
     * @param instance    the started instance
     * @param reservation the start's reservation
     */
    void register(UpstreamServerInstance instance, Reservation reservation) {
        Objects.requireNonNull(instance, "instance");
        Objects.requireNonNull(reservation, "reservation");
        boolean endedDuringStart;
        synchronized (this) {
            reservations.remove(reservation);
            endedDuringStart = reservation.ended;
            if (!endedDuringStart) {
                var key = reservation.key();
                tracked.put(instance.id(), instance);
                activeByKey.put(key, instance.id());
                keyById.put(instance.id(), key);
            }
        }
        instance.markRunning();
        instance.startWatching();
        if (endedDuringStart) {
            instance.end();
        }
    }

    /** Removes an ended instance from the active map; its process may still be exiting and stays tracked until then. */
    synchronized void activeEnded(String instanceId) {
        Objects.requireNonNull(instanceId, "instanceId");
        var key = keyById.remove(instanceId);
        if (key != null && instanceId.equals(activeByKey.get(key))) {
            activeByKey.remove(key);
        }
    }

    /** Removes an exited process from the tracked map and wakes a waiting drain. */
    synchronized void processExited(String instanceId) {
        Objects.requireNonNull(instanceId, "instanceId");
        tracked.remove(instanceId);
        var key = keyById.remove(instanceId);
        if (key != null && instanceId.equals(activeByKey.get(key))) {
            activeByKey.remove(key);
        }
        notifyAll();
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
        synchronized (this) {
            for (var reservation : reservations) {
                reservation.ended = true;
            }
            toEnd = tracked.values().stream()
                    .filter(instance -> instance.state() != UpstreamServerInstance.State.ENDED).toList();
        }
        for (var instance : toEnd) {
            instance.end();
        }
    }

    @Override
    public synchronized void readmit() {
        admitting = true;
    }

    @Override
    public synchronized boolean awaitQuiet(Instant deadline) throws InterruptedException {
        Objects.requireNonNull(deadline, "deadline");
        while (!tracked.isEmpty()) {
            var remainingMillis = Duration.between(clock.instant(), deadline).toMillis();
            if (remainingMillis <= 0) {
                return false;
            }
            wait(Math.min(remainingMillis, WAIT_SLICE_MILLIS));
        }
        return true;
    }

    @Override
    public List<String> terminateRemaining() {
        List<UpstreamServerInstance> toKill;
        synchronized (this) {
            toKill = new ArrayList<>(tracked.values());
        }
        var terminated = new ArrayList<String>();
        for (var instance : toKill) {
            if (instance.alive()) {
                instance.forceKill();
                terminated.add(instance.id());
            }
        }
        return List.copyOf(terminated);
    }

    @Override
    public void close() throws IOException {
        stopAdmitting();
        endIdle();
    }

    /** The key of a template reference and one owner for the active instance. */
    private record Key(UpstreamServerOwner owner, TemplateRef reference) {
    }

    /**
     * One start that has reserved its instance, before the instance is registered.
     *
     * @since 0.1
     */
    static final class Reservation {

        private final UpstreamServerOwner owner;
        private final TemplateRef reference;
        private boolean ended;

        private Reservation(UpstreamServerOwner owner, TemplateRef reference) {
            this.owner = owner;
            this.reference = reference;
        }

        private Key key() {
            return new Key(owner, reference);
        }
    }
}
