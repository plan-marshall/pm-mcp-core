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
 * signal. The streams touch the idle timer on every read or write, so a call resets the {@code shared} instance's idle
 * deadline; a {@code per_worker} instance has no timer.
 *
 * @since 0.1
 */
public final class UpstreamServerInstance {

    private static final CuiLogger LOGGER = new CuiLogger(UpstreamServerInstance.class);

    private static final SecureRandom RANDOM = new SecureRandom();

    private static final int ID_BYTES = 8;

    private static final String ID_PREFIX = "u-";

    private static final long FORCE_WAIT_SECONDS = 5;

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

    /** @return whether an end is in progress or the instance has ended */
    boolean ending() {
        return ending.get();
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
     * Ends the instance, once: an ended instance answers a second end with {@code false} and sends no signal again.
     *
     * @return {@code true} when this call ended the instance; {@code false} when it already ended
     */
    boolean end() {
        if (!ending.compareAndSet(false, true)) {
            return false;
        }
        if (idleTimer != null) {
            idleTimer.cancel();
        }
        boolean leaderMayLive;
        synchronized (lifecycle) {
            leaderMayLive = !exitObserved && !exited.isDone();
        }
        var report = termination.terminate(process.pid(), leaderMayLive);
        synchronized (lifecycle) {
            if (report.ending() == TerminationProtocol.Ending.SIGNAL_REFUSED
                    && (process.isAlive() || termination.groupAlive(process.pid()))) {
                ending.set(false);
                if (process.isAlive()) {
                    state.set(State.RUNNING);
                    if (idleTimer != null) {
                        idleTimer.start();
                    }
                } else {
                    state.set(State.ENDED);
                }
                return false;
            }
            state.set(State.ENDED);
        }
        finishEnded();
        return true;
    }

    private void finishEnded() {
        boolean clean;
        synchronized (lifecycle) {
            clean = !finished;
            finished = true;
            state.set(State.ENDED);
        }
        if (clean) {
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
        publishExitIfComplete();
    }

    /** Ends the process group forcibly after the drain's deadline; kills the group, not only its leader. */
    void forceKill() {
        if (!ending.get()) {
            end();
        }
        process.destroyForcibly();
        termination.killGroupNow(process.pid());
        try {
            process.waitFor(Duration.ofSeconds(FORCE_WAIT_SECONDS));
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
        }
        closeStreams();
        closeEgress();
        finishEnded();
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

    private void onIdleExpired() {
        end();
    }

    private void processExited() {
        boolean clean;
        synchronized (lifecycle) {
            state.set(State.ENDED);
            exitObserved = true;
            clean = !finished && ending.compareAndSet(false, true);
        }
        if (clean) {
            var refused = termination.groupAlive(process.pid())
                    && termination.terminate(process.pid(), false).ending() == TerminationProtocol.Ending.SIGNAL_REFUSED;
            if (refused) {
                ending.set(false);
                return;
            }
            finishEnded();
            return;
        }
        publishExitIfComplete();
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
