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
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.InstantSource;
import java.util.HexFormat;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.TemplateRef;
import de.planmarshall.runtime.job.TerminationProtocol;
import de.planmarshall.runtime.job.WorkerEgressProxy;
import de.planmarshall.runtime.log.RuntimeLogMessages.INFO;
import de.planmarshall.runtime.log.RuntimeLogMessages.WARN;
import de.planmarshall.runtime.worker.WorkerTimers;

/**
 * One live local upstream MCP server instance (Job Runtime § Local Upstream MCP Servers): the handle a caller reads and
 * writes through. Its consumer-visible set is the instance id, the template reference, the owner, the two streams
 * ({@link #stdin()} and {@link #stdout()}) and the state.
 * <p>
 * The process is no job: it has no job record, no job log and no job id, and the instance id is not a {@code job_id}.
 * The state starts at {@link State#STARTING}, moves to {@link State#RUNNING} when the registry registers and starts it,
 * and becomes {@link State#ENDED} when it is ended (by its owner, the idle timeout, the drain or its stdin closing).
 * Ending is idempotent: a second end is a no-op and signals no process again.
 * <p>
 * An external end cancels the idle timer, runs {@link TerminationProtocol} on the process group ({@code SIGTERM}, the
 * grace period, then {@code SIGKILL}), closes the streams and the egress proxy and writes the ended log record. A
 * process that exits by itself — after its stdin closed following a runtime crash — ends the same way without ANY
 * signal. A refused signal with a live leader leaves the instance running with its streams open; a refused signal
 * after the leader exited, while a member of its group still lives, closes the streams and the egress proxy, says so
 * in a WARN record and leaves the instance tracked for the drain (ADR runtime-upstream/008).
 * <p>
 * The streams touch the idle timer on every read or write, so traffic resets the {@code shared} instance's idle
 * deadline, and a call in flight holds it: between {@link #beginCall()} and the close of the {@link Call} it returns
 * the instance is not ended by the idle timeout, however long the server takes to answer (ADR runtime-upstream/005).
 * The handle does not serialise its callers: the two streams are one pipe pair, and the relay that owns the handle
 * writes whole frames one after the other and assigns the answers. The expiry of the idle timeout ends the instance on
 * a thread of its own, never on the thread of the timers. A {@code per_worker} instance has no timer.
 *
 * @since 0.1
 */
public final class UpstreamServerInstance {

    private static final CuiLogger LOGGER = new CuiLogger(UpstreamServerInstance.class);

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final int ID_BYTES = 8;

    private static final String ID_PREFIX = "u-";

    private static final long FORCE_WAIT_SECONDS = 5;

    /** The pass named in the record of an idle end that failed. */
    private static final String PASS_IDLE_TIMEOUT = "idle timeout";

    /** The pass named in the record of a failed end of the group a leader left that exited by itself. */
    private static final String PASS_PROCESS_EXIT = "process exit";

    /** How an end went that did not end the instance, or that it did. */
    private enum Refusal {

        /** The group is ended or gone. */
        NONE,

        /** The signal was refused and the leader lives: the instance runs on. */
        LEADER_LIVES,

        /** The signal was refused, the leader exited and a member of its group lives. */
        GROUP_REMAINS
    }

    /**
     * The lifetime state of an instance.
     *
     * @since 0.1
     */
    public enum State {

        /** The instance was created and not registered yet. */
        STARTING("starting"),

        /** The instance is registered and its process runs. */
        RUNNING("running"),

        /** The instance ended and its streams are closed. */
        ENDED("ended");

        private final String wireName;

        State(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the state */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The started process, its termination protocol and its optional egress proxy.
     *
     * @param process     the started process
     * @param termination the termination protocol of the process group
     * @param egress      the egress proxy, closed when the instance ends; {@code null} for none
     */
    record ProcessBinding(Process process, TerminationProtocol termination, @Nullable WorkerEgressProxy egress) {

        ProcessBinding {
            Objects.requireNonNull(process, "process");
            Objects.requireNonNull(termination, "termination");
        }
    }

    /**
     * The idle-timer settings of one instance.
     *
     * @param clock       the clock of the idle timer
     * @param idleTimeout the idle timeout of a {@code shared} instance; {@code null} for a {@code per_worker} instance
     * @param timers      the timers of the idle timer
     */
    record IdleSettings(InstantSource clock, @Nullable Duration idleTimeout, WorkerTimers timers) {

        IdleSettings {
            Objects.requireNonNull(clock, "clock");
            Objects.requireNonNull(timers, "timers");
        }
    }

    private final String id;
    private final TemplateRef templateRef;
    private final UpstreamServerOwner owner;
    private final Process process;
    private final TerminationProtocol termination;
    private final @Nullable UpstreamIdleTimer idleTimer;
    private final @Nullable WorkerEgressProxy egress;
    private final Runnable onActiveEnded;
    private final Runnable onProcessExited;
    private final AtomicReference<State> state = new AtomicReference<>(State.STARTING);
    private final AtomicBoolean ending = new AtomicBoolean();
    private final AtomicBoolean watching = new AtomicBoolean();
    private final CompletableFuture<Void> exited = new CompletableFuture<>();
    private final Object lifecycle = new Object();
    private final InputStream stdout;
    private final OutputStream stdin;
    private boolean finished;
    private boolean exitObserved;
    private boolean exitPublished;
    private boolean groupRemainsReported;
    private boolean groupWatched;
    private boolean ownerEnded;
    private boolean ownerEndDue;
    private boolean retired;

    /**
     * @param id              the instance id
     * @param templateRef     the template reference the instance was started from
     * @param owner           the single owner of the instance
     * @param processBinding  the started process, its termination protocol and its egress proxy
     * @param idle            the idle-timer settings; a {@code null} timeout for a {@code per_worker} instance
     * @param onActiveEnded   the registry callback that removes the instance from its active map
     * @param onProcessExited the registry callback that removes the exited process from its tracked map
     * @throws NullPointerException     if a required argument is {@code null}
     * @throws IllegalArgumentException if the id is blank
     */
    UpstreamServerInstance(String id, TemplateRef templateRef, UpstreamServerOwner owner, ProcessBinding processBinding,
            IdleSettings idle, Runnable onActiveEnded, Runnable onProcessExited) {
        this.id = Objects.requireNonNull(id, "id");
        if (id.isBlank()) {
            throw new IllegalArgumentException("An instance id is not blank");
        }
        this.templateRef = Objects.requireNonNull(templateRef, "templateRef");
        this.owner = Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(processBinding, "processBinding");
        Objects.requireNonNull(idle, "idle");
        this.process = processBinding.process();
        this.termination = processBinding.termination();
        this.egress = processBinding.egress();
        this.onActiveEnded = Objects.requireNonNull(onActiveEnded, "onActiveEnded");
        this.onProcessExited = Objects.requireNonNull(onProcessExited, "onProcessExited");
        this.idleTimer = idle.idleTimeout() == null ? null
                : new UpstreamIdleTimer(idle.clock(), idle.timers(), idle.idleTimeout(), this::onIdleExpired);
        this.stdout = new TouchingInput(process.getInputStream());
        this.stdin = new TouchingOutput(process.getOutputStream());
    }

    /**
     * @return a new instance id: the prefix {@code u-} and 16 random lower-case hexadecimal digits, outside the
     *         {@code job_id} vocabulary
     */
    static String newId() {
        var bytes = new byte[ID_BYTES];
        RANDOM.nextBytes(bytes);
        return ID_PREFIX + HexFormat.of().formatHex(bytes);
    }

    /** @return the instance id */
    public String id() {
        return id;
    }

    /** @return the template reference the instance was started from */
    public TemplateRef templateRef() {
        return templateRef;
    }

    /** @return the single owner of the instance */
    public UpstreamServerOwner owner() {
        return owner;
    }

    /**
     * @return the stream to the child's standard input (from the caller's side: writes reach the server); a read or a
     *         write resets a {@code shared} instance's idle deadline
     */
    public OutputStream stdin() {
        return stdin;
    }

    /**
     * @return the stream from the child's standard output (from the caller's side: reads receive the server's MCP
     *         frames); a read resets a {@code shared} instance's idle deadline
     */
    public InputStream stdout() {
        return stdout;
    }

    /** @return the current lifetime state */
    public State state() {
        return state.get();
    }

    /**
     * One call to the server that is in flight: from {@link #beginCall()} until {@link #close()}.
     *
     * @since 0.1
     */
    public interface Call extends AutoCloseable {

        /** Ends the call; a second close is a no-op. */
        @Override
        void close();
    }

    /**
     * Begins a call to the server: until the returned call is closed, the idle timeout of a {@code shared} instance
     * does not end the instance, and it runs again from the close of the last call in flight. Calls may overlap. A
     * {@code per_worker} instance has no idle timeout; its call holds nothing and is closed the same way.
     *
     * @return the call in flight, closed by the caller when the server answered or the call was given up
     * @throws IllegalStateException if the instance does not run or an end of it has begun; the caller starts the
     *                               server again through the launcher
     */
    public Call beginCall() {
        if (state.get() != State.RUNNING || ending.get() || idleTimer != null && !idleTimer.callBegan()) {
            throw new IllegalStateException("The upstream server instance %s takes no call: it is ending or ended"
                    .formatted(id));
        }
        return new InFlight();
    }

    /** @return whether an end is in progress or due because the owner ended, or the instance has ended */
    boolean ending() {
        synchronized (lifecycle) {
            return ownerEndDue || ending.get();
        }
    }

    /** @return the process id of the instance's launcher and process group */
    long pid() {
        return process.pid();
    }

    /** @return the completion of the process's exit */
    CompletableFuture<Void> exited() {
        return exited;
    }

    /** Moves the instance from starting to running and starts its idle timer when it has one. */
    void markRunning() {
        if (state.compareAndSet(State.STARTING, State.RUNNING) && idleTimer != null) {
            idleTimer.start();
        }
    }

    /** Starts watching the process exit, once. */
    void startWatching() {
        if (watching.compareAndSet(false, true)) {
            process.onExit().whenComplete((_, _) -> processExited());
        }
    }

    /** @return whether an end of this instance has begun and has neither finished nor been refused yet */
    boolean endInProgress() {
        return ending.get() && !settled();
    }

    /**
     * Ends the instance, once: an ended instance answers a second end with {@code false} and sends no signal again. A
     * fault of the signalling primitive leaves no end in progress, so a later end can try again: a running instance
     * runs on with its idle timeout started anew, and one whose leader exited meanwhile gives up its streams and its
     * egress proxy and stays tracked for the drain or until its group is gone.
     *
     * @return {@code true} when this call ended the instance; {@code false} when it already ended, another end is in
     *         progress or the signal was refused
     */
    boolean end() {
        return end(false);
    }

    /**
     * Ends the instance because its owner ended. An end that fails with a fault, this one or one that was in progress
     * already, leaves the instance {@link #retired()}: it runs on, and no later owner of the same worktree is given it.
     *
     * @return as {@link #end()}
     */
    boolean endForOwner() {
        ownerEnded();
        try {
            return end();
        } finally {
            synchronized (lifecycle) {
                ownerEndDue = false;
            }
        }
    }

    /** Marks the owner of the instance ended, so that no start is given it before {@link #endForOwner()} has run. */
    void ownerEnded() {
        synchronized (lifecycle) {
            ownerEnded = true;
            ownerEndDue = true;
        }
    }

    /** @return whether an end failed after the owner of the instance ended, so that no start may return it any more */
    boolean retired() {
        synchronized (lifecycle) {
            return retired;
        }
    }

    /** @return whether the idle timer runs; {@code false} for an instance without one */
    boolean idleTimerRuns() {
        return idleTimer != null && idleTimer.running();
    }

    private boolean end(boolean idle) {
        if (!beginEnd(idle)) {
            return false;
        }
        Refusal refusal;
        var answered = false;
        try {
            if (idleTimer != null) {
                idleTimer.cancel();
            }
            refusal = terminateGroup();
            answered = true;
        } finally {
            if (!answered) {
                restoreAfterFailedEnd();
            }
        }
        return switch (refusal) {
            case NONE -> {
                finishEnded();
                yield true;
            }
            case LEADER_LIVES -> false;
            case GROUP_REMAINS -> {
                releaseForRemainingGroup();
                yield false;
            }
        };
    }

    /**
     * Takes the end of the instance for the caller. An idle end is not taken while the idle timer runs: the timer
     * stopped when it expired, so another end was refused or failed since and started it anew, and a call may be in
     * flight again.
     */
    private boolean beginEnd(boolean idle) {
        synchronized (lifecycle) {
            return !finished && !(idle && idleTimerRuns()) && ending.compareAndSet(false, true);
        }
    }

    private Refusal terminateGroup() {
        boolean leaderMayLive;
        synchronized (lifecycle) {
            leaderMayLive = !exitObserved && !exited.isDone();
        }
        var report = termination.terminate(process.pid(), leaderMayLive);
        synchronized (lifecycle) {
            if (report.ending() != TerminationProtocol.Ending.SIGNAL_REFUSED
                    || !process.isAlive() && !termination.groupAlive(process.pid())) {
                state.set(State.ENDED);
                return Refusal.NONE;
            }
            ending.set(false);
            if (process.isAlive()) {
                state.set(State.RUNNING);
                // a refused signal keeps the instance active, also for the next owner of the same worktree
                ownerEnded = false;
                if (idleTimer != null) {
                    idleTimer.start();
                }
                return Refusal.LEADER_LIVES;
            }
            state.set(State.ENDED);
            return Refusal.GROUP_REMAINS;
        }
    }

    /** Puts an instance whose termination failed with a fault back, so that the end is no end in progress. */
    private void restoreAfterFailedEnd() {
        boolean leaderExited;
        synchronized (lifecycle) {
            leaderExited = exitObserved || !process.isAlive();
            retired |= ownerEnded;
            ending.set(false);
            if (!leaderExited && state.get() == State.RUNNING && idleTimer != null) {
                idleTimer.start();
            }
        }
        if (leaderExited) {
            // the watcher has run or found this end in progress: nothing else gives up what the runtime holds
            releaseAndWatchGroup();
        }
    }

    /**
     * Closes what the runtime holds of an instance whose leader exited while a member of its group lives and refuses
     * the signal: the streams and the egress proxy. The instance stays unsettled, so the drain ends the group, and the
     * refusal is said once.
     */
    private void releaseForRemainingGroup() {
        boolean report;
        synchronized (lifecycle) {
            report = !groupRemainsReported;
            groupRemainsReported = true;
        }
        if (report) {
            LOGGER.warn(WARN.UPSTREAM_SERVER_GROUP_OUTLIVES_LEADER, id, templateRef.text());
        }
        releaseAndWatchGroup();
    }

    /** Gives up what the runtime holds of an instance whose leader exited, and settles it once its group is gone. */
    private void releaseAndWatchGroup() {
        onActiveEnded.run();
        boolean watch;
        synchronized (lifecycle) {
            watch = !groupWatched;
            groupWatched = true;
        }
        if (watch) {
            RemainingGroupWatch.start(process, termination, () -> !settled(), this::settleWithoutGroup);
        }
        closeStreams();
        closeEgress();
    }

    /** Settles an instance of which no process is left, unless an end in progress does that. */
    private void settleWithoutGroup() {
        if (beginEnd(false)) {
            finishEnded();
        }
    }

    private void finishEnded() {
        boolean clean;
        synchronized (lifecycle) {
            clean = !finished;
            finished = true;
            ending.set(true);
            state.set(State.ENDED);
        }
        try {
            if (clean) {
                releaseEnded();
            }
        } finally {
            publishExitIfComplete();
        }
    }

    private void releaseEnded() {
        if (idleTimer != null) {
            idleTimer.cancel();
        }
        onActiveEnded.run();
        try {
            closeStreams();
            closeEgress();
        } finally {
            LOGGER.info(INFO.UPSTREAM_SERVER_ENDED, id, templateRef.text());
        }
    }

    /**
     * Ends the process group forcibly after the drain's deadline; kills the group, not only its leader. The group is
     * signalled only while its leader or a member of it lives: once the leader exited and the group is gone, its id
     * may name another process group. The instance is settled whatever the signalling primitive answers, so a fault
     * of it leaves the pool no instance that never ends.
     *
     * @throws IllegalStateException if the kernel refused the signal and a member of the group outlives the leader, or
     *                               when the leader itself outlived the wait after {@code SIGKILL}
     */
    void forceKill() {
        try {
            if (!ending.get()) {
                end();
            }
        } finally {
            killAndSettle();
        }
    }

    private void killAndSettle() {
        process.destroyForcibly();
        try {
            var refused = (process.isAlive() || termination.groupAlive(process.pid()))
                    && termination.killGroupNow(process.pid()).ending() == TerminationProtocol.Ending.SIGNAL_REFUSED;
            awaitLeader();
            if (process.isAlive()) {
                throw new IllegalStateException("The leader outlived SIGKILL");
            }
            // asked again after the leader's exit: only a member that outlives the leader is left over
            if (refused && termination.groupAlive(process.pid())) {
                throw new IllegalStateException("The signal to the process group was refused");
            }
        } finally {
            finishEnded();
        }
    }

    private void awaitLeader() {
        try {
            process.waitFor(Duration.ofSeconds(FORCE_WAIT_SECONDS));
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
    }

    /** @return whether the process is alive */
    boolean alive() {
        return process.isAlive();
    }

    /** @return whether the end cleanup and lifecycle record are complete */
    boolean settled() {
        synchronized (lifecycle) {
            return finished;
        }
    }

    /** Hands the idle end to a thread of its own: the end waits through the grace period, the timers do not. */
    private void onIdleExpired() {
        Thread.ofVirtual().name("upstream-idle-end-" + id).start(this::endAfterIdleTimeout);
    }

    /** The idle end; one that arrives after the timer was started anew ends nothing. */
    // the signalling primitive and the proxy's close may fail any runtime way; nothing stands above this thread
    @SuppressWarnings("java:S1181")
    void endAfterIdleTimeout() {
        try {
            end(true);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            LOGGER.warn(failure, WARN.UPSTREAM_SERVER_END_FAILED, id, PASS_IDLE_TIMEOUT);
        }
    }

    private void processExited() {
        boolean clean;
        synchronized (lifecycle) {
            state.set(State.ENDED);
            exitObserved = true;
            clean = !finished && ending.compareAndSet(false, true);
        }
        if (clean) {
            endGroupOfExitedLeader();
            return;
        }
        publishExitIfComplete();
    }

    /**
     * Ends what the leader that exited by itself left of its group. A fault of the signalling primitive would be lost
     * with the watcher's thread: it is logged, the streams and the proxy are given up, and the instance stays tracked
     * and unsettled for the drain or until its group is gone.
     */
    // the signalling primitive may fail any runtime way; nothing stands above the watcher's thread
    @SuppressWarnings("java:S1181")
    private void endGroupOfExitedLeader() {
        boolean refused;
        try {
            refused = termination.groupAlive(process.pid())
                    && termination.terminate(process.pid(), false).ending() == TerminationProtocol.Ending.SIGNAL_REFUSED;
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException failure) {
            LOGGER.warn(failure, WARN.UPSTREAM_SERVER_END_FAILED, id, PASS_PROCESS_EXIT);
            restoreAfterFailedEnd();
            return;
        }
        if (refused) {
            ending.set(false);
            releaseForRemainingGroup();
            return;
        }
        finishEnded();
    }

    private void publishExitIfComplete() {
        boolean publish;
        synchronized (lifecycle) {
            publish = finished && exitObserved && !exitPublished;
            if (publish) {
                exitPublished = true;
            }
        }
        if (publish) {
            onProcessExited.run();
            exited.complete(null);
        }
    }

    void touch() {
        if (state.get() == State.RUNNING && idleTimer != null) {
            idleTimer.touch();
        }
    }

    private void closeStreams() {
        try {
            stdin.close();
        } catch (IOException _) {
            // the pipe was closed already
        }
        try {
            stdout.close();
        } catch (IOException _) {
            // the pipe was closed already
        }
    }

    private void closeEgress() {
        if (egress != null) {
            egress.close();
        }
    }

    /** One call in flight: its close ends it once. */
    private final class InFlight implements Call {

        private final AtomicBoolean closed = new AtomicBoolean();

        @Override
        public void close() {
            if (closed.compareAndSet(false, true) && idleTimer != null) {
                idleTimer.callEnded();
            }
        }
    }

    /** The caller's view of the child's stdin: every write touches the idle timer. */
    private final class TouchingOutput extends FilterOutputStream {

        TouchingOutput(OutputStream out) {
            super(out);
        }

        @Override
        public void write(int value) throws IOException {
            touch();
            out.write(value);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            touch();
            out.write(bytes, offset, length);
        }

        @Override
        public void flush() throws IOException {
            touch();
            out.flush();
        }
    }

    /** The caller's view of the child's stdout: every successful read touches the idle timer. */
    private final class TouchingInput extends FilterInputStream {

        TouchingInput(InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            var value = in.read();
            if (value >= 0) {
                touch();
            }
            return value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            var read = in.read(bytes, offset, length);
            if (read > 0) {
                touch();
            }
            return read;
        }
    }
}
