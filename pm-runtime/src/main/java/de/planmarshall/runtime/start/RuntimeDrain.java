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
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.api.MachinePaths;
import de.planmarshall.api.system.PostStopAction;
import de.planmarshall.api.system.StopAction;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;

/**
 * The drain of the runtime, which the assembly calls on {@code SIGTERM}/{@code SIGINT} and on the stop endpoint
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Drain, Stop &amp; Upgrade; PM-ARCH-7). In order:
 * <ol>
 * <li>{@link DrainParticipant#stopAdmitting()} and {@link DrainParticipant#endIdle()} on every participant;</li>
 * <li>{@link DrainParticipant#awaitQuiet(java.time.Instant)} up to the drain timeout ({@link DrainTimeout}); a
 * timeout of {@code 0} does not wait;</li>
 * <li>on expiry, {@link DrainParticipant#terminateRemaining()} on every participant that did not get quiet;</li>
 * <li>{@link DrainParticipant#close()} on every participant in the given order, the web listener last;</li>
 * <li>removal of {@code state/runtime.json}, {@code run/runtime.token} and {@code run/runtime.sock};</li>
 * <li>release of the held singleton lock.</li>
 * </ol>
 * A failing participant or file operation is logged and recorded in the {@link Outcome}; the drain still completes
 * the file removal and the lock release, and the runtime exits with code {@value #EXIT_DRAINED}. This holds for an
 * unchecked failure of a participant too: whatever a participant throws in one of its phases is logged and recorded
 * like a checked failure, and the drain continues with the next phase. Should the drain itself end exceptionally, the
 * file removal and the lock release still run, and every caller of {@link #drain()}, a concurrent one included, gets
 * the cause as a {@link java.util.concurrent.CompletionException}, never a bare cancellation. The drain never touches a
 * lease store: merge-queue and review-bot leases are left in place for the next start.
 * <p>
 * The drain carries the operator's ask: {@code when} is {@link StopAction#DRAIN} or {@link StopAction#NOW}, {@code
 * then} is {@link PostStopAction#EXIT} or {@link PostStopAction#RESTART}, and {@code askedBy} names whether the
 * operator, a signal or the service manager asked it. A stop with {@code now} is the drain with its wait cut to zero:
 * what still runs is stopped and settled as after the drain timeout. A stop with {@code now} during a running drain
 * cuts that drain's wait ({@link #cutNow()}). A drain the operator asked can be withdrawn while its wait runs:
 * {@link #withdraw()} readmits work on every participant, returns the runtime to {@code running} and records the
 * withdrawal; a participant whose readmission fails names it in the withdrawal answer with {@value #READMIT_FAILED}
 * and the runtime still returns to running, so the operator is told of both the withdrawal and the failed
 * participant; a drain asked by a signal or the service manager, and a drain whose stop has already begun, refuse with
 * {@code not_withdrawable}.
 * <p>
 * The drain runs once. The first call runs it; every further call, also a concurrent one, waits for that run and
 * returns its outcome. A withdrawn drain resets the run, so the runtime is running again and a later drain may start.
 * The draining flag is set atomically before any participant is called (the admission contract of
 * {@link DrainParticipant}).
 *
 * @since 0.1
 */
public final class RuntimeDrain {

    private static final CuiLogger LOGGER = new CuiLogger(RuntimeDrain.class);

    /** The exit code of the runtime after a drain. */
    public static final int EXIT_DRAINED = 0;

    /** The reason of a withdrawal the drain does not offer. */
    public static final String NOT_WITHDRAWABLE = "not_withdrawable";

    /** The reason of a withdrawal whose participants could not all be readmitted. */
    public static final String READMIT_FAILED = "readmit_failed";

    /** The least time between two announcements of a changed running list, measured on the monotonic clock. */
    private static final long ANNOUNCEMENT_INTERVAL_NANOS = 1_000_000_000L;

    /**
     * The listener the drain tells when the list of what still runs has become another one, at most once a second
     * while the drain waits, and never after its end. The listener is called without the lock of the drain, so a
     * listener that blocks holds up neither the drain's timeout nor a withdrawal nor a read of the state; an
     * announcement that has begun may finish, and no new one begins after the drain's end or a withdrawal. A failure
     * the listener throws is logged by the drain and does not stop the watcher; the changed list is told again on a
     * later poll.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Listener {

        /**
         * @param draining the draining record with the new list, its full count and whether a participant could not
         *                 be read
         */
        void drainingChanged(RuntimeLifecycle.Draining draining);
    }

    private final MachinePaths paths;
    private final RuntimeLock lock;
    private final List<DrainParticipant> participants;
    private final Duration timeout;
    private final Clock clock;
    private final LongSupplier monotonicNanos;
    private final AtomicReference<CompletableFuture<Outcome>> run = new AtomicReference<>();
    private final AtomicInteger withdrawals = new AtomicInteger();
    private final AtomicReference<Listener> listener = new AtomicReference<>(_ -> {
    });
    private @Nullable RunningSnapshot lastRunning;
    private long lastAnnouncementNanos;
    private @Nullable CompletableFuture<Outcome> announcingOwner;

    /** Guards the drain's phase and the handshake between the drain, a withdrawal and a cut to now. */
    private final Object monitor = new Object();

    // java:S3077 does not apply: Ask is an immutable record and the reference is replaced as a whole, never mutated.
    @SuppressWarnings("java:S3077")
    private volatile Ask ask;
    private Phase phase = Phase.RUNNING;
    private boolean cut;
    private boolean stopBegun;
    private boolean withdrawRequested;
    private @Nullable Instant startedAt;
    private @Nullable Instant deadline;
    private CompletableFuture<Withdrawal> readmitted = new CompletableFuture<>();

    /**
     * Who asked the drain and what it does.
     *
     * @param when    {@link StopAction#DRAIN} or {@link StopAction#NOW}
     * @param then    {@link PostStopAction#EXIT} or {@link PostStopAction#RESTART}
     * @param askedBy who asked the drain
     * @since 0.1
     */
    public record Ask(StopAction when, PostStopAction then, RuntimeLifecycle.AskedBy askedBy) {

        /**
         * Validates the ask.
         *
         * @throws NullPointerException if a component is {@code null}
         */
        public Ask {
            Objects.requireNonNull(when, "when");
            Objects.requireNonNull(then, "then");
            Objects.requireNonNull(askedBy, "askedBy");
        }

        /**
         * @return the ask of a signal: drain, exit, asked by the signal
         */
        public static Ask signal() {
            return new Ask(StopAction.DRAIN, PostStopAction.EXIT, RuntimeLifecycle.AskedBy.SIGNAL);
        }

        /**
         * @return the ask of the service manager: drain, exit, asked by the service manager
         */
        public static Ask serviceManager() {
            return new Ask(StopAction.DRAIN, PostStopAction.EXIT, RuntimeLifecycle.AskedBy.SERVICE_MANAGER);
        }

        /**
         * @param when what the operator asked: drain or now
         * @param then what follows the drain: exit or restart
         * @return the ask of the operator
         */
        public static Ask operator(StopAction when, PostStopAction then) {
            return new Ask(when, then, RuntimeLifecycle.AskedBy.OPERATOR);
        }
    }

    /**
     * The answer to a withdrawal request.
     *
     * @param withdrawn      whether the drain was withdrawn, so the runtime returns to {@code running}
     * @param reason         {@value #NOT_WITHDRAWABLE} when the drain cannot be withdrawn, {@value #READMIT_FAILED}
     *                       when it was withdrawn and a participant failed to readmit, {@code null} otherwise
     * @param failedReadmit  the names of the participants whose readmission failed; empty when every participant
     *                       readmitted
     * @since 0.1
     */
    public record Withdrawal(boolean withdrawn, @Nullable String reason, List<String> failedReadmit) {

        /**
         * Copies the failed names.
         */
        public Withdrawal {
            failedReadmit = List.copyOf(failedReadmit);
        }

        /**
         * @return the accepted withdrawal whose participants all readmitted
         */
        public static Withdrawal accepted() {
            return new Withdrawal(true, null, List.of());
        }

        /**
         * @param failedReadmit the names of the participants whose readmission failed; at least one
         * @return the withdrawal of a drain that returned to running with failed readmissions
         * @throws IllegalArgumentException if the list is empty
         */
        public static Withdrawal acceptedWithFailedReadmit(List<String> failedReadmit) {
            if (Objects.requireNonNull(failedReadmit, "failedReadmit").isEmpty()) {
                throw new IllegalArgumentException("A withdrawal with failed readmissions names at least one");
            }
            return new Withdrawal(true, READMIT_FAILED, failedReadmit);
        }

        /**
         * @return the refusal with {@value #NOT_WITHDRAWABLE}
         */
        public static Withdrawal notWithdrawable() {
            return new Withdrawal(false, NOT_WITHDRAWABLE, List.of());
        }
    }

    /** The phase of the drain's state machine. */
    private enum Phase {
        RUNNING, DRAINING, STOPPING, DRAINED
    }

    /**
     * What the drain did.
     *
     * @param exitCode   the exit code of the runtime, {@value #EXIT_DRAINED}
     * @param ended      the participants that got quiet within the drain timeout
     * @param terminated what participants terminated and recorded {@code killed} after the drain timeout
     * @param failures   the failures of participants and file operations, each naming what failed
     * @param withdrawn  whether the drain was withdrawn instead of ending the runtime
     */
    @Builder
    public record Outcome(int exitCode, List<String> ended, List<String> terminated, List<String> failures,
    boolean withdrawn) {

        /**
         * Copies the lists.
         */
        public Outcome {
            ended = List.copyOf(ended);
            terminated = List.copyOf(terminated);
            failures = List.copyOf(failures);
        }

        /**
         * Creates the outcome of a completed drain.
         *
         * @param exitCode   the exit code
         * @param ended      the ended participants
         * @param terminated the terminated work
         * @param failures   the failures
         */
        public Outcome(int exitCode, List<String> ended, List<String> terminated, List<String> failures) {
            this(exitCode, ended, terminated, failures, false);
        }
    }

    /**
     * @param paths        the machine paths
     * @param lock         the singleton lock the runtime holds
     * @param participants the participants, in the order they are closed; the web listener last
     * @param timeout      the drain timeout ({@link DrainTimeout#read(Path)}), not negative
     * @param clock        the clock of the drain timeout
     * @throws IllegalArgumentException if the timeout is negative
     */
    public RuntimeDrain(MachinePaths paths, RuntimeLock lock, List<DrainParticipant> participants, Duration timeout,
            Clock clock) {
        this(paths, lock, participants, timeout, clock, Ask.signal(), System::nanoTime);
    }

    /**
     * @param paths        the machine paths
     * @param lock         the singleton lock the runtime holds
     * @param participants the participants, in the order they are closed; the web listener last
     * @param timeout      the drain timeout ({@link DrainTimeout#read(Path)}), not negative
     * @param clock        the clock of the drain timeout
     * @param ask          who asked the drain and what it does
     * @throws IllegalArgumentException if the timeout is negative
     */
    @SuppressWarnings("java:S2637") // sonar's symbolic execution misreads the volatile ask field's assignment here
    public RuntimeDrain(MachinePaths paths, RuntimeLock lock, List<DrainParticipant> participants, Duration timeout,
            Clock clock, Ask ask) {
        this(paths, lock, participants, timeout, clock, ask, System::nanoTime);
    }

    /**
     * The package-private constructor of the tests, which hands in the monotonic clock the interval between two
     * announcements is measured on.
     *
     * @param paths          the machine paths
     * @param lock           the singleton lock the runtime holds
     * @param participants   the participants, in the order they are closed; the web listener last
     * @param timeout        the drain timeout, not negative
     * @param clock          the clock of the drain timeout
     * @param ask            who asked the drain and what it does
     * @param monotonicNanos the monotonic clock of the announcement interval, in nanoseconds
     * @throws IllegalArgumentException if the timeout is negative
     */
    @SuppressWarnings("java:S2637") // sonar's symbolic execution misreads the volatile ask field's assignment here
    RuntimeDrain(MachinePaths paths, RuntimeLock lock, List<DrainParticipant> participants, Duration timeout,
            Clock clock, Ask ask, LongSupplier monotonicNanos) {
        this.paths = Objects.requireNonNull(paths, "paths");
        this.lock = Objects.requireNonNull(lock, "lock");
        this.participants = List.copyOf(participants);
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.ask = Objects.requireNonNull(ask, "ask");
        this.monotonicNanos = Objects.requireNonNull(monotonicNanos, "monotonicNanos");
        if (timeout.isNegative()) {
            throw new IllegalArgumentException("negative drain timeout " + timeout);
        }
    }

    /**
     * @param listener the listener told when the list of what still runs has become another one
     * @throws NullPointerException if the listener is {@code null}
     */
    public void setListener(Listener listener) {
        this.listener.set(Objects.requireNonNull(listener, "listener"));
    }

    /**
     * @return {@code true} from the start of the drain on; serves {@code facts.runtime: draining}
     */
    public boolean isDraining() {
        return run.get() != null;
    }

    /**
     * Reads what still runs across the participants, for the draining status, the watcher and the drain's first read.
     * A participant that cannot be read (an empty answer, or a {@code running()} that throws) makes the list incomplete
     * and holds no drain up: the throw is logged with one record naming the participant, and every phase of the drain
     * still runs for it and for the others.
     */
    private RunningSnapshot runningSnapshot() {
        var items = new ArrayList<DrainParticipant.Running>();
        var incomplete = false;
        for (var participant : participants) {
            var read = readRunning(participant);
            if (read.isEmpty()) {
                incomplete = true;
            } else {
                items.addAll(read.get());
            }
        }
        items.sort(Comparator.comparingInt((DrainParticipant.Running item) -> item.kind().ordinal())
                .thenComparing(DrainParticipant.Running::scope, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(DrainParticipant.Running::id));
        return new RunningSnapshot(List.copyOf(items), items.size(), incomplete);
    }

    /**
     * Reads one participant's running work, an unchecked failure of its {@code running()} contained in the form
     * {@link #call} has and answered as one that cannot be read, with one log record naming the participant.
     */
    private Optional<List<DrainParticipant.Running>> readRunning(DrainParticipant participant) {
        return CompletableFuture.supplyAsync(participant::running, Runnable::run)
                .exceptionally(thrown -> {
                    var failure = cause(thrown);
                    LOGGER.warn(failure, WARN.DRAIN_PARTICIPANT_UNREADABLE, participant.name(), message(failure));
                    return Optional.empty();
                }).join();
    }

    private static String message(Throwable thrown) {
        return thrown.getMessage() != null ? thrown.getMessage() : thrown.toString();
    }

    /** What one read of the participants answered: the sorted items, their full count and whether one was unreadable. */
    private record RunningSnapshot(List<DrainParticipant.Running> items, int total, boolean incomplete) {
    }

    /**
     * Polls the running list once, for the watcher and the tests: when it has become another one and a second has
     * passed since the last announcement or the start, the listener is told the new draining record. Nothing happens
     * outside the draining phase, so no announcement follows the drain's end or a withdrawal, and a snapshot read
     * during an earlier drain is ignored by the drain that replaced it. A listener that throws is logged and the
     * changed list is told again on a later poll.
     */
    // the listener is the assembly's; a failing announcement is logged and the changed list stays for a later poll
    @SuppressWarnings("java:S1181")
    void pollRunning() {
        pollRunning(run.get());
    }

    private void pollRunning(@Nullable CompletableFuture<Outcome> owner) {
        var snapshot = runningSnapshot();
        RuntimeLifecycle.Draining changed;
        long claimedAt;
        synchronized (monitor) {
            if (phase != Phase.DRAINING || owner == null || run.get() != owner || announcingOwner != null) {
                return;
            }
            var now = monotonicNanos.getAsLong();
            if (lastRunning == null) {
                lastRunning = snapshot;
                lastAnnouncementNanos = now;
                return;
            }
            if (snapshot.equals(lastRunning)) {
                return;
            }
            if (now - lastAnnouncementNanos < ANNOUNCEMENT_INTERVAL_NANOS) {
                return;
            }
            var current = ask;
            var start = startedAt != null ? startedAt : clock.instant();
            var end = deadline != null ? deadline : saturatingDeadline(start, timeout);
            changed = RuntimeLifecycle.Draining.builder().askedBy(current.askedBy()).withdrawable(withdrawable())
                    .then(current.then()).startedAt(start).deadline(end).running(snapshot.items())
                    .runningTotal(snapshot.total()).runningIncomplete(snapshot.incomplete()).build();
            announcingOwner = owner;
            claimedAt = now;
        }
        // The announcement runs outside the monitor: a listener that blocks holds up neither the drain's timeout
        // nor a withdrawal nor a read of the state, and an announcement that has begun here may finish.
        try {
            listener.get().drainingChanged(changed);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            LOGGER.warn(failure, WARN.RUNNING_LIST_ANNOUNCEMENT_FAILED, failure.getMessage());
            synchronized (monitor) {
                if (announcingOwner == owner) {
                    announcingOwner = null;
                }
            }
            return;
        }
        synchronized (monitor) {
            if (announcingOwner == owner) {
                announcingOwner = null;
                if (phase == Phase.DRAINING && run.get() == owner) {
                    lastRunning = snapshot;
                    lastAnnouncementNanos = claimedAt;
                }
            }
        }
    }

    /** Starts the virtual watcher that polls the running list while the drain waits, at most about once a second. */
    private void watchRunning(CompletableFuture<Outcome> owner) {
        while (true) {
            synchronized (monitor) {
                if (phase != Phase.DRAINING || run.get() != owner) {
                    return;
                }
                try {
                    monitor.wait(1_000L);
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                    return;
                }
                if (phase != Phase.DRAINING || run.get() != owner) {
                    return;
                }
            }
            pollRunning(owner);
        }
    }

    /**
     * @return how many withdrawals this drain accepted
     */
    public int withdrawals() {
        return withdrawals.get();
    }

    /**
     * @return the lifecycle state of the runtime, with the given installed version
     * @throws NullPointerException if the version is {@code null}
     */
    public RuntimeLifecycle lifecycle(String version) {
        Objects.requireNonNull(version, "version");
        while (true) {
            CompletableFuture<Outcome> owner;
            synchronized (monitor) {
                if (phase == Phase.RUNNING) {
                    return RuntimeLifecycle.running(version);
                }
                if (phase != Phase.DRAINING) {
                    return RuntimeLifecycle.stopping(version);
                }
                owner = run.get();
            }
            // The participants are read outside the monitor, so a blocking or failing running() holds up neither
            // the drain nor this read of the state.
            var running = runningSnapshot();
            synchronized (monitor) {
                if (phase == Phase.RUNNING) {
                    return RuntimeLifecycle.running(version);
                }
                if (phase != Phase.DRAINING) {
                    return RuntimeLifecycle.stopping(version);
                }
                if (run.get() != owner) {
                    continue;
                }
                var current = ask;
                var start = startedAt != null ? startedAt : clock.instant();
                var end = deadline != null ? deadline : saturatingDeadline(start, timeout);
                return new RuntimeLifecycle(version, RuntimeLifecycle.State.DRAINING,
                        RuntimeLifecycle.Draining.builder().askedBy(current.askedBy()).withdrawable(withdrawable())
                                .then(current.then()).startedAt(start).deadline(end).running(running.items())
                                .runningTotal(running.total()).runningIncomplete(running.incomplete()).build());
            }
        }
    }

    private boolean withdrawable() {
        return phase == Phase.DRAINING && ask.askedBy() == RuntimeLifecycle.AskedBy.OPERATOR && !stopBegun && !cut
                && !withdrawRequested;
    }

    /**
     * Drains the runtime with the ask of this drain, or waits for the drain another call started.
     *
     * @return the outcome of the drain
     * @throws java.util.concurrent.CompletionException if the drain ended exceptionally; the runtime files are
     *                                                  removed and the lock is released all the same, and every caller
     *                                                  gets the same cause
     */
    public Outcome drain() {
        return drain(ask);
    }

    /**
     * Drains the runtime with the given ask, or waits for the drain another call started. A stop with
     * {@link StopAction#NOW} during a running drain cuts that drain's wait instead of starting a second drain.
     *
     * @param requestedAsk who asked the drain and what it does
     * @return the outcome of the drain
     * @throws java.util.concurrent.CompletionException if the drain ended exceptionally; the runtime files are
     *                                                  removed and the lock is released all the same, and every caller
     *                                                  gets the same cause
     */
    public Outcome drain(Ask requestedAsk) {
        Objects.requireNonNull(requestedAsk, "requestedAsk");
        final CompletableFuture<Outcome> target;
        final boolean owner;
        synchronized (monitor) {
            var current = run.get();
            if (current == null) {
                target = install(requestedAsk);
                owner = true;
            } else {
                applyNowCut(requestedAsk, current);
                target = current;
                owner = false;
            }
        }
        if (!owner) {
            var outcome = target.join();
            return requestedAsk.when() == StopAction.NOW && outcome.withdrawn() ? drain(requestedAsk) : outcome;
        }
        // The run is taken on the calling thread; an exceptional end completes the shared future with its cause, so
        // a concurrent caller is told the cause instead of waiting forever or seeing a bare cancellation
        CompletableFuture.supplyAsync(this::runOnce, Runnable::run).whenComplete((Outcome outcome, @Nullable Throwable failure) -> {
            if (failure == null) {
                target.complete(outcome);
            } else {
                target.completeExceptionally(cause(failure));
            }
        });
        return target.join();
    }

    /**
     * Starts the drain with the given ask on a virtual thread and returns the future of its outcome, for a caller
     * that must answer the operator before the drain ends. The drain is registered synchronously before this call
     * returns, so an immediate withdrawal sees it; it still runs once: a call while a drain runs waits for that run,
     * and a stop with {@link StopAction#NOW} cuts its wait.
     *
     * @param requestedAsk who asked the drain and what it does
     * @return the future of the drain outcome
     * @throws NullPointerException if the ask is {@code null}
     */
    public CompletableFuture<Outcome> begin(Ask requestedAsk) {
        Objects.requireNonNull(requestedAsk, "requestedAsk");
        final CompletableFuture<Outcome> target;
        final boolean owner;
        synchronized (monitor) {
            var current = run.get();
            if (current == null) {
                target = install(requestedAsk);
                owner = true;
            } else {
                applyNowCut(requestedAsk, current);
                target = current;
                owner = false;
            }
        }
        if (!owner) {
            if (requestedAsk.when() == StopAction.NOW) {
                return target.thenCompose(outcome -> outcome.withdrawn() ? begin(requestedAsk)
                        : CompletableFuture.completedFuture(outcome));
            }
            return target;
        }
        CompletableFuture.supplyAsync(this::runOnce,
                task -> Thread.ofVirtual().name("pm-runtime-drain").start(task))
                .whenComplete((Outcome outcome, @Nullable Throwable failure) -> {
                    if (failure == null) {
                        target.complete(outcome);
                    } else {
                        target.completeExceptionally(cause(failure));
                    }
                });
        return target;
    }

    /**
     * @param requestedAsk the ask that would start a new drain
     * @return {@code true} when no drain runs or the running drain has the same post-stop action
     */
    public boolean accepts(Ask requestedAsk) {
        Objects.requireNonNull(requestedAsk, "ask");
        synchronized (monitor) {
            return run.get() == null || ask.then() == requestedAsk.then();
        }
    }

    /** Installs a new run; the caller holds {@link #monitor}. */
    private CompletableFuture<Outcome> install(Ask requestedAsk) {
        var mine = new CompletableFuture<Outcome>();
        ask = requestedAsk;
        phase = Phase.DRAINING;
        cut = false;
        stopBegun = false;
        withdrawRequested = false;
        startedAt = null;
        deadline = null;
        lastRunning = null;
        lastAnnouncementNanos = 0L;
        announcingOwner = null;
        readmitted = new CompletableFuture<>();
        run.set(mine);
        return mine;
    }

    /** Applies a NOW cut to the selected running drain; the caller holds {@link #monitor}. */
    private void applyNowCut(Ask requestedAsk, CompletableFuture<Outcome> target) {
        synchronized (monitor) {
            if (requestedAsk.when() == StopAction.NOW && run.get() == target && phase == Phase.DRAINING && !cut
                    && !withdrawRequested) {
                cut = true;
                stopBegun = true;
                monitor.notifyAll();
            }
        }
    }

    /**
     * Cuts the wait of a running drain to zero: what still runs is stopped and settled as after the drain timeout. A
     * drain whose wait is already over, or whose withdrawal is pending, is not affected.
     *
     * @return {@code true} when a running drain's wait was cut
     */
    public boolean cutNow() {
        synchronized (monitor) {
            if (phase != Phase.DRAINING || run.get() == null || cut || withdrawRequested) {
                return false;
            }
            cut = true;
            stopBegun = true;
            monitor.notifyAll();
            return true;
        }
    }

    /**
     * Withdraws a drain the operator asked while its wait runs: every participant readmits work, the runtime returns
     * to {@code running} and one withdrawal is recorded. A drain asked by a signal or the service manager, and a drain
     * whose stop has already begun, are refused with {@value #NOT_WITHDRAWABLE}.
     *
     * @return the accepted withdrawal or the refusal
     */
    public Withdrawal withdraw() {
        CompletableFuture<Withdrawal> readmittedNow;
        synchronized (monitor) {
            if (!withdrawable()) {
                return Withdrawal.notWithdrawable();
            }
            withdrawRequested = true;
            withdrawals.incrementAndGet();
            readmittedNow = readmitted;
            monitor.notifyAll();
        }
        try {
            return readmittedNow.join();
        } catch (CompletionException _) {
            return Withdrawal.notWithdrawable();
        }
    }

    @SuppressWarnings("java:S3776") // the drain runs the specified phases in their order; the orchestration is one sequence
    private Outcome runOnce() {
        LOGGER.info(INFO.RUNTIME_DRAIN_STARTED, timeout.toSeconds());
        var owner = Objects.requireNonNull(run.get(), "run");
        var failures = new ArrayList<String>();
        var ended = new ArrayList<String>();
        var terminated = new ArrayList<String>();
        var keepRunning = false;
        try {
            var start = clock.instant();
            var startNanos = monotonicNanos.getAsLong();
            var initialRunning = runningSnapshot();
            synchronized (monitor) {
                startedAt = start;
                deadline = saturatingDeadline(start, timeout);
                lastRunning = initialRunning;
                lastAnnouncementNanos = startNanos;
                monitor.notifyAll();
            }
            Thread.ofVirtual().name("pm-runtime-drain-running").start(() -> watchRunning(owner));
            for (var participant : participants) {
                call(participant, "stopAdmitting", () -> {
                    participant.stopAdmitting();
                    return Boolean.TRUE;
                }, failures);
                if (withdrawRequested()) {
                    keepRunning = true;
                    return finishWithdrawal(failures, ended, terminated);
                }
                call(participant, "endIdle", () -> {
                    participant.endIdle();
                    return Boolean.TRUE;
                }, failures);
                if (withdrawRequested()) {
                    keepRunning = true;
                    return finishWithdrawal(failures, ended, terminated);
                }
            }
            List<DrainParticipant> remaining;
            if (ask.when() == StopAction.NOW) {
                remaining = List.copyOf(participants);
            } else {
                remaining = awaitQuiet(failures);
            }
            boolean withdrawNow;
            synchronized (monitor) {
                withdrawNow = withdrawRequested;
                if (!withdrawNow) {
                    phase = Phase.STOPPING;
                    stopBegun = true;
                    monitor.notifyAll();
                }
            }
            if (withdrawNow) {
                keepRunning = true;
                return finishWithdrawal(failures, ended, terminated);
            }
            participants.stream().filter(p -> !remaining.contains(p)).map(DrainParticipant::name).forEach(ended::add);
            if (!remaining.isEmpty()) {
                if (!cut && ask.when() != StopAction.NOW) {
                    LOGGER.warn(WARN.DRAIN_TIMEOUT_EXPIRED, timeout.toSeconds());
                }
                for (var participant : remaining) {
                    var killed = call(participant, "terminateRemaining", participant::terminateRemaining, failures);
                    if (killed.value() != null) {
                        terminated.addAll(killed.value());
                    } else if (killed.failure() instanceof IncompleteTerminationException incomplete) {
                        terminated.addAll(incomplete.terminated());
                    }
                }
            }
            for (var participant : participants) {
                call(participant, "close", () -> {
                    participant.close();
                    return Boolean.TRUE;
                }, failures);
            }
            LOGGER.info(INFO.RUNTIME_DRAINED, ended, terminated, EXIT_DRAINED);
            return Outcome.builder().exitCode(EXIT_DRAINED).ended(ended).terminated(terminated).failures(failures)
                    .build();
        } finally {
            if (!keepRunning) {
                // Whatever happened to the participants, the runtime files go and the singleton lock is released
                for (var file : List.of(paths.runtimeRecord(), paths.runtimeToken(), paths.socket())) {
                    remove(file, failures);
                }
                try {
                    lock.close();
                } catch (IOException e) {
                    failures.add("release of the singleton lock: " + e.getMessage());
                }
                synchronized (monitor) {
                    phase = Phase.DRAINED;
                    monitor.notifyAll();
                    readmitted.completeExceptionally(new IllegalStateException("the drain ended before readmission"));
                }
            }
        }
    }

    private boolean withdrawRequested() {
        synchronized (monitor) {
            return withdrawRequested;
        }
    }

    private Outcome finishWithdrawal(List<String> failures, List<String> ended, List<String> terminated) {
        var failedReadmit = new ArrayList<String>();
        for (var participant : participants) {
            var attempt = call(participant, "readmit", () -> {
                participant.readmit();
                return Boolean.TRUE;
            }, failures);
            if (attempt.failure() != null) {
                failedReadmit.add(participant.name());
            }
        }
        var withdrawal = failedReadmit.isEmpty() ? Withdrawal.accepted()
                : Withdrawal.acceptedWithFailedReadmit(failedReadmit);
        CompletableFuture<Withdrawal> toComplete;
        synchronized (monitor) {
            phase = Phase.RUNNING;
            run.set(null);
            stopBegun = false;
            cut = false;
            withdrawRequested = false;
            startedAt = null;
            deadline = null;
            toComplete = readmitted;
            monitor.notifyAll();
        }
        toComplete.complete(withdrawal);
        return Outcome.builder().exitCode(EXIT_DRAINED).ended(ended).terminated(terminated).failures(failures)
                .withdrawn(true).build();
    }

    /** @return the participants that did not get quiet within the drain timeout, or were still waiting at a cut */
    private List<DrainParticipant> awaitQuiet(List<String> failures) {
        if (timeout.isZero()) {
            return List.copyOf(participants);
        }
        Instant currentDeadline;
        synchronized (monitor) {
            currentDeadline = deadline == null ? saturatingDeadline(clock.instant(), timeout) : deadline;
        }
        var remaining = new ArrayList<DrainParticipant>();
        for (int index = 0; index < participants.size(); index++) {
            var participant = participants.get(index);
            if (isAborted()) {
                remaining.add(participant);
                remaining.addAll(participants.subList(index + 1, participants.size()));
                return remaining;
            }
            var quiet = callAwaitQuiet(participant, currentDeadline, failures);
            if (isAborted()) {
                remaining.add(participant);
                remaining.addAll(participants.subList(index + 1, participants.size()));
                return remaining;
            }
            if (!Boolean.TRUE.equals(quiet.value())) {
                remaining.add(participant);
            }
        }
        return remaining;
    }

    private boolean isAborted() {
        synchronized (monitor) {
            return cut || withdrawRequested;
        }
    }

    /**
     * Runs {@link DrainParticipant#awaitQuiet(Instant)} on a virtual thread and waits for it on the drain thread,
     * waking on a withdrawal or a cut to now so both reach a wait that runs synchronously on the calling thread.
     */
    private Attempt<Boolean> callAwaitQuiet(DrainParticipant participant, Instant deadline, List<String> failures) {
        var result = new CompletableFuture<Attempt<Boolean>>();
        result.whenComplete((ignoredValue, ignoredFailure) -> {
            synchronized (monitor) {
                monitor.notifyAll();
            }
        });
        var helper = Thread.ofVirtual().unstarted(() -> result.complete(
                CompletableFuture.supplyAsync(() -> attempt(() -> Boolean.valueOf(participant.awaitQuiet(deadline))),
                        Runnable::run).exceptionally(thrown -> new Attempt<>(null, cause(thrown))).join()));
        helper.start();
        synchronized (monitor) {
            while (!result.isDone() && !cut && !withdrawRequested) {
                try {
                    monitor.wait();
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        if (!result.isDone()) {
            helper.interrupt();
            return new Attempt<>(Boolean.FALSE, null);
        }
        var attempt = result.join();
        if (attempt.failure() != null) {
            failure(participant, "awaitQuiet", attempt.failure(), failures);
        }
        return attempt;
    }

    private static Instant saturatingDeadline(Instant start, Duration timeout) {
        // A deadline beyond the last representable instant is that instant: the drain never fails for its timeout
        return timeout.compareTo(Duration.between(start, Instant.MAX)) > 0 ? Instant.MAX : start.plus(timeout);
    }

    /**
     * Runs one phase of a participant and records its failure, checked or unchecked. The phase runs on the calling
     * thread; an unchecked failure is received by the future's handler, so it is contained without a catch clause.
     *
     * @return the result of the phase; its value is {@code null} when the phase failed
     */
    private static <T> Attempt<T> call(DrainParticipant participant, String phase, PhaseAction<T> action,
            List<String> failures) {
        var attempt = CompletableFuture.supplyAsync(() -> attempt(action), Runnable::run)
                .exceptionally(thrown -> new Attempt<>(null, cause(thrown)))
                .join();
        if (attempt.failure() != null) {
            failure(participant, phase, attempt.failure(), failures);
        }
        return attempt;
    }

    private static <T> Attempt<T> attempt(PhaseAction<T> action) {
        try {
            return new Attempt<>(action.run(), null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Attempt<>(null, e);
        } catch (IOException e) {
            return new Attempt<>(null, e);
        }
    }

    private static Throwable cause(Throwable thrown) {
        return thrown instanceof CompletionException && thrown.getCause() != null ? thrown.getCause() : thrown;
    }

    private static void failure(DrainParticipant participant, String phase, Throwable thrown, List<String> failures) {
        var message = message(thrown);
        LOGGER.warn(thrown, WARN.DRAIN_PARTICIPANT_FAILED, participant.name(), phase, message);
        failures.add("%s %s: %s".formatted(participant.name(), phase, message));
    }

    private static void remove(Path file, List<String> failures) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            failures.add("removal of %s: %s".formatted(file, e.getMessage()));
        }
    }

    /** One drain phase of a participant. */
    @FunctionalInterface
    private interface PhaseAction<T> {

        T run() throws IOException, InterruptedException;
    }

    /**
     * The result of one phase: its value, or the failure that ended it.
     *
     * @param value   the value of the phase, {@code null} when it failed
     * @param failure what the phase threw, {@code null} when it succeeded
     */
    private record Attempt<T>(@Nullable T value, @Nullable Throwable failure) {
    }
}
