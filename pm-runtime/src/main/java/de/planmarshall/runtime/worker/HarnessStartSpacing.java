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

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * The machine-wide start spacing of one harness (PM-WORK-3, Starts of One Harness): concurrent starts of the same
 * harness can collide in what the harness shares besides its per-worker data home — its caches, its login refresh — so
 * the workers of one harness start one after another on the machine.
 * <p>
 * The next start waits until the previous worker of the harness made its first call or ended, at most the compiled
 * bound of {@value #SPACING_BOUND}. A collision that still makes a worker exit before its first call is a start failure
 * and counts for the {@link StartFailureGuard}, which is why the spacing only ever delays a start and never refuses one:
 * past the bound the next start proceeds.
 * <p>
 * The instance is shared by every supervisor of the runtime, so the spacing spans the supervisors of all projects: the
 * class keys on the harness id of the harness alone and holds no per-project state. Each turn has an OWNER — the id of
 * the start it was reserved for — and only that owner releases it: {@link #awaitTurn} reserves the turn for an owner,
 * {@link #firstCall} and {@link #ended} release it for that owner and are a no-op for any other. So an unrelated end of
 * the harness — a generation that already made its first call, another project's worker — releases nothing, and once
 * the bound handed the turn to the next start, the former owner's late release leaves it alone. A release is
 * idempotent.
 * <p>
 * The wait happens outside the monitors of the caller that the pending worker's first call needs: the spacing's own
 * monitor is the only one released while the thread waits, so the first call reaches the release without the caller's
 * lock in its way.
 *
 * @since 0.1
 */
public final class HarnessStartSpacing {

    /** The compiled cap on the wait for the previous worker of the harness. */
    public static final Duration SPACING_BOUND = Duration.ofSeconds(30);

    /** The longest real wait between two reads of the clock, so an injected clock can hand the turn over at once. */
    private static final long WAIT_SLICE_NANOS = Duration.ofMillis(25).toNanos();

    private final Duration bound;

    private final LongSupplier nanoTime;

    private final Object monitor = new Object();

    /** The owner of each harness's turn, with the instant it took the turn. */
    private final Map<String, Turn> pending = new HashMap<>();

    /** The spacing of the production runtime: the compiled {@link #SPACING_BOUND} and the system's nano time. */
    public HarnessStartSpacing() {
        this(SPACING_BOUND);
    }

    /**
     * @param bound the cap on the wait for the previous worker, which a test lowers to run its scenario without a
     *              sleep of the compiled value
     * @throws NullPointerException     if the bound is {@code null}
     * @throws IllegalArgumentException if the bound is not positive
     */
    public HarnessStartSpacing(Duration bound) {
        this(bound, System::nanoTime);
    }

    /**
     * @param bound    the cap on the wait for the previous worker
     * @param nanoTime the nanos of the clock the bound is measured against; a test advances it instead of waiting, and
     *                 the production constructor supplies {@code System::nanoTime}
     * @throws NullPointerException     if the bound or the clock is {@code null}
     * @throws IllegalArgumentException if the bound is not positive
     */
    HarnessStartSpacing(Duration bound, LongSupplier nanoTime) {
        this.bound = Objects.requireNonNull(bound, "bound");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime");
        if (bound.isZero() || bound.isNegative()) {
            throw new IllegalArgumentException("'bound' must be positive: " + bound);
        }
    }

    /**
     * Waits until the previous start of the harness made its first call or ended, at most the bound measured from the
     * instant that start took the turn, and then records the turn as this owner's. A harness with no pending start
     * proceeds at once; a turn this owner already holds is not waited for again. Past the bound the caller proceeds and
     * becomes the turn's owner, so the former owner's later release is a no-op. The wait releases the spacing's monitor,
     * so the pending worker's first call — which needs the callers' own monitors, not this one — releases it. The wait
     * re-reads the clock at most every 25 ms, so an injected clock can hand the turn over without a real wait of the
     * bound.
     * <p>
     * An interrupt during the wait records no turn for the caller: the previous owner's marker stays in place and the
     * caller's own later release is a no-op, so an interrupted start never owns the turn it gave up on. The supervisor's
     * own {@code awaitTurn} restores the interrupt flag and proceeds, so the started worker owns no turn and the next
     * start of the harness is not spaced behind it; that is the stated behaviour of ADR {@code runtime-worker/024}, not
     * an accident.
     *
     * @param harness the harness id of the harness the worker starts on
     * @param owner   the id of the start that takes the turn, its generation id
     * @throws InterruptedException if the wait is interrupted
     * @throws NullPointerException if the harness or the owner is {@code null}
     */
    public void awaitTurn(String harness, String owner) throws InterruptedException {
        Objects.requireNonNull(harness, "harness");
        Objects.requireNonNull(owner, "owner");
        synchronized (monitor) {
            while (true) {
                var turn = pending.get(harness);
                if (turn == null || turn.owner().equals(owner)) {
                    break;
                }
                var remaining = turn.claimedAt() + bound.toNanos() - nanoTime.getAsLong();
                if (remaining <= 0) {
                    break;
                }
                TimeUnit.NANOSECONDS.timedWait(monitor, Math.min(remaining, WAIT_SLICE_NANOS));
            }
            pending.put(harness, new Turn(owner, nanoTime.getAsLong()));
        }
    }

    /**
     * Records that the pending worker of the harness made its first call, which releases the next start at once. A call
     * of an owner that no longer holds the turn releases nothing.
     *
     * @param harness the harness id of the harness
     * @param owner   the id of the start whose worker called
     * @throws NullPointerException if the harness or the owner is {@code null}
     */
    public void firstCall(String harness, String owner) {
        release(harness, owner);
    }

    /**
     * Records that the start the harness's turn belongs to is over — its worker ended, or the runtime refused the
     * launch after the turn was taken, so no worker of it is left to make a first call. The next start is released at
     * once. An end of any other start releases nothing.
     *
     * @param harness the harness id of the harness
     * @param owner   the id of the start whose turn is over
     * @throws NullPointerException if the harness or the owner is {@code null}
     */
    public void ended(String harness, String owner) {
        release(harness, owner);
    }

    private void release(String harness, String owner) {
        Objects.requireNonNull(harness, "harness");
        Objects.requireNonNull(owner, "owner");
        synchronized (monitor) {
            var turn = pending.get(harness);
            if (turn != null && turn.owner().equals(owner)) {
                pending.remove(harness);
                monitor.notifyAll();
            }
        }
    }

    /**
     * The holder of one harness's turn, with the instant it took it.
     *
     * @param owner     the id of the start that took the turn
     * @param claimedAt the nano time at which the turn was taken
     */
    private record Turn(String owner, long claimedAt) {
    }
}
