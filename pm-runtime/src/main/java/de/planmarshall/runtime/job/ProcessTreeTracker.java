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

import de.cuioss.tools.logging.CuiLogger;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * Records the process tree of a job while it runs and ends the descendants that are still alive when it ends
 * (termination step 3a of the job runtime specification; the runtime side, on every platform).
 * <p>
 * A descendant that left the job's process group or started a new session is no longer reached by
 * {@code kill(-pgid, sig)}. It is still the job's descendant to others: {@link ProcessHandle#descendants()} lists it
 * while it hangs below the job, whatever group it moved to. The tracker is refreshed while the job runs and remembers
 * every member it saw with the {@link ProcessHandle} it was read from and the process start that handle carries, so a
 * member that detaches between two refreshes is still known at the job's end. The sweep sends {@code SIGTERM} to every
 * remembered member that still runs through that member's own handle ({@link ProcessHandle#destroy()}), waits the sweep
 * grace period, and sends {@code SIGKILL} through it ({@link ProcessHandle#destroyForcibly()}) to those left. The JDK's
 * destroy checks the start time of the PID immediately before its {@code kill(2)} and refuses a PID that moved since the
 * handle was read, so a reuse before that check is not signalled; a reuse between the check and the call is the JDK's
 * own two-system-call window, which ADR 017 records as accepted. The sweep sends no numeric signal of its own. The
 * members still alive after the {@code SIGKILL} are answered as {@link Survivor}s, for the
 * {@code job_descendant_survived} audit record.
 * <p>
 * On Linux the specification's primary mechanism is the launcher: {@code pm-exec} marks itself child subreaper and
 * starts the command as its child, so no descendant can leave its reach. That change lives in the launcher, not in this
 * repository; the tracker is the runtime side of the same step on every platform and covers what the launcher's reach
 * does not.
 * <p>
 * Specification: {@code doc/specification/job-runtime/01-pipeline-and-subprocesses.adoc} (Process Termination &
 * Cancellation Protocol, step 3a).
 *
 * @since 0.1
 */
public final class ProcessTreeTracker {

    private static final CuiLogger LOGGER = new CuiLogger(ProcessTreeTracker.class);

    /** How often the tree is refreshed while the job runs: the specification's at least once per second. */
    public static final Duration REFRESH_INTERVAL = Duration.ofSeconds(1);

    /** How long the sweep waits between {@code SIGTERM} and {@code SIGKILL}. */
    public static final Duration SWEEP_GRACE = Duration.ofSeconds(1);

    /** How often the sweep probes its members during the grace period. */
    static final Duration POLL_INTERVAL = Duration.ofMillis(100);

    /**
     * One descendant as it was seen: its PID, the start instant that tells a reused PID from it, and the
     * {@link ProcessHandle} it was read from. The handle carries that start instant; the JDK's destroy checks it
     * immediately before it signals, so a PID that moved before that check is not signalled, and a reuse between the
     * check and the {@code kill(2)} is the residual window ADR {@code runtime-job/017} records as accepted.
     *
     * @param pid       its PID
     * @param startedAt the start instant the handle was read with
     * @param handle    the handle the descendants were read from
     */
    public record Member(long pid, Instant startedAt, ProcessHandle handle) {

        /** @throws NullPointerException if the start instant or the handle is {@code null} */
        public Member {
            Objects.requireNonNull(startedAt, "startedAt");
            Objects.requireNonNull(handle, "handle");
        }
    }

    /**
     * A remembered descendant that was still alive after the sweep's {@code SIGKILL}, written as the security audit
     * record {@code job_descendant_survived}.
     *
     * @param pid     its PID
     * @param command its executable, when the process table names it; {@code null} when it does not
     * @since 0.1
     */
    public record Survivor(long pid, @Nullable String command) {
    }

    /**
     * The descendants of a process.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface Descendants {

        /**
         * @param root the PID of the job's process
         * @return its descendants, at one instant
         */
        Set<Member> of(long root);

        /** @return the descendants the process table answers for a PID, each with the handle it was read from */
        static Descendants system() {
            return root -> ProcessHandle.of(root).map(handle -> handle.descendants()
                    .map(member -> member.info().startInstant()
                            .map(startedAt -> new Member(member.pid(), startedAt, member)))
                    .flatMap(Optional::stream)
                    .collect(Collectors.toUnmodifiableSet())).orElse(Set.of());
        }
    }

    /** @return the start instant the process table answers for a PID; empty for a process that does not exist */
    @FunctionalInterface
    interface Starts {
        Optional<Instant> of(long pid);

        Starts SYSTEM = pid -> ProcessHandle.of(pid).flatMap(handle -> handle.info().startInstant());
    }

    private final long root;
    private final Descendants descendants;
    private final Starts starts;
    private final InstantSource clock;
    private final TerminationProtocol.Pause pause;
    private final Map<Long, Member> members = new ConcurrentHashMap<>();
    private final @Nullable Instant rootStartedAt;

    /**
     * A tracker that reads the process table of this host. The sweep ends a member through the {@link ProcessHandle}
     * it was read from, so it needs no signalling primitive of its own.
     *
     * @param root the job PID, the root of the tree
     */
    public ProcessTreeTracker(long root) {
        this(root, Descendants.system(), Starts.SYSTEM, InstantSource.system(), Thread::sleep);
    }

    /**
     * @param root        the job PID, the root of the tree
     * @param descendants where the tree is read
     * @param starts      where the start instant of a PID is read
     * @param clock       the clock of the grace period
     * @param pause       how the sweep waits
     * @throws NullPointerException if an argument is {@code null}
     */
    ProcessTreeTracker(long root, Descendants descendants, Starts starts, InstantSource clock,
            TerminationProtocol.Pause pause) {
        this.root = root;
        this.descendants = Objects.requireNonNull(descendants, "descendants");
        this.starts = Objects.requireNonNull(starts, "starts");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.pause = Objects.requireNonNull(pause, "pause");
        this.rootStartedAt = this.starts.of(root).orElse(null);
    }

    /**
     * Remembers the descendants the job has now; a member seen earlier stays remembered. Nothing is recorded once the
     * root is gone or its PID belongs to a process that started at another instant: the descendants of a reused root are
     * not the job's.
     */
    public void refresh() {
        if (!Objects.equals(starts.of(root).orElse(null), rootStartedAt)) {
            return;
        }
        for (var member : descendants.of(root)) {
            members.put(member.pid(), member);
        }
    }

    /** @return the PIDs remembered so far, whether the process still hangs below the job or not */
    public Set<Long> members() {
        return Set.copyOf(members.keySet());
    }

    /**
     * Ends the remembered descendants that are still alive: {@code SIGTERM} through the handle of each, the sweep grace
     * period, and {@code SIGKILL} through the handle of those left. A remembered member whose PID now belongs to a
     * process that started at another instant was reused: the sweep does not select it, and the JDK's destroy refuses a
     * PID that moved before its own check. A reuse between that check and its {@code kill(2)} is the residual window
     * ADR 017 records as accepted. A signal that throws for one member leaves the others signalled, the escalation run
     * and that member reported as a survivor when it is still alive. A runtime fault of the process table or the clock
     * propagates to the caller; the runner logs it and still settles the job.
     *
     * @return the members still alive after the {@code SIGKILL}, with their executables; empty when the sweep ended them
     */
    public List<Survivor> sweep() {
        var targets = survivors();
        if (targets.isEmpty()) {
            return List.of();
        }
        for (var member : targets) {
            signal(member, ProcessHandle::destroy);
        }
        var interrupted = false;
        var deadline = clock.instant().plus(SWEEP_GRACE);
        while (!interrupted && clock.instant().isBefore(deadline) && !survivors().isEmpty()) {
            var remaining = Duration.between(clock.instant(), deadline);
            interrupted = !sleep(remaining.compareTo(POLL_INTERVAL) < 0 ? remaining : POLL_INTERVAL);
        }
        var left = survivors();
        for (var member : left) {
            signal(member, ProcessHandle::destroyForcibly);
        }
        if (!left.isEmpty()) {
            // give SIGKILL a moment, so a process it ended is not reported as a survivor
            interrupted |= !sleep(POLL_INTERVAL);
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        var killed = left.stream().map(Member::pid).collect(Collectors.toUnmodifiableSet());
        return survivors().stream().filter(member -> killed.contains(member.pid()))
                .map(member -> new Survivor(member.pid(), member.handle().info().command().orElse(null)))
                .toList();
    }

    /**
     * Signals one member through its own handle. A primitive that throws for one member does not end the sweep: the
     * JDK's destroy throws {@link IllegalStateException} for the JVM's own PID and
     * {@link UnsupportedOperationException} where the platform cannot signal, and either leaves the other members
     * signalled, the escalation run and a member the throw left alive reported as a {@link Survivor}. The returned flag
     * is ignored: a refused signal ends as a reported survivor too.
     *
     * @param member    the member to signal
     * @param primitive {@link ProcessHandle#destroy()} or {@link ProcessHandle#destroyForcibly()}
     */
    private static void signal(Member member, Predicate<ProcessHandle> primitive) {
        try {
            primitive.test(member.handle());
        } catch (IllegalStateException | UnsupportedOperationException failure) {
            LOGGER.debug(failure, "Signalling the descendant %s failed; the sweep goes on", member.pid());
        }
    }

    /** @return the remembered member of every PID that is still the process it was, and still runs */
    private Set<Member> survivors() {
        return members.values().stream()
                .filter(member -> starts.of(member.pid()).filter(member.startedAt()::equals).isPresent())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * @return {@code false} if the waiting thread was interrupted; the caller restores the interrupt once the sweep
     *         has sent its {@code SIGKILL}
     */
    // java:S2142 does not apply: the interrupt is reported to the caller, not swallowed; the sweep still sends the
    // signal it owes and restores the interrupt after it.
    @SuppressWarnings("java:S2142")
    private boolean sleep(Duration duration) {
        if (duration.isNegative() || duration.isZero()) {
            return true;
        }
        try {
            pause.sleep(duration);
            return true;
        } catch (InterruptedException _) {
            return false;
        }
    }
}
