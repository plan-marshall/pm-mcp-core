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

import java.io.IOException;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.api.runtime.OnDemandStart;
import de.planmarshall.api.runtime.RuntimeStarter;
import de.planmarshall.api.system.PostStopAction;

/**
 * What follows a drain with {@code then: restart} (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc,
 * Drain, Stop &amp; Upgrade, Restart): the runtime finishes its drain, starts its successor detached through the
 * on-demand start procedure of {@code pm-api} ({@link OnDemandStart}), and releases the singleton lock by exiting; the
 * successor waits for the lock and starts. A runtime the service manager runs starts no successor of its own and
 * exits with code {@value #EXIT_TEMPFAIL} ({@code EX_TEMPFAIL}), on which the unit restarts the service
 * ({@code Restart=on-failure} under {@code systemd}; {@code KeepAlive} with {@code SuccessfulExit: false} under
 * {@code launchd}, both written by {@link ServiceUnitFile} and installed by {@link ServiceUnitInstaller}).
 * <p>
 * The instruction is idempotent: a repeated ask never starts a second successor. The caller invokes {@link #finish()}
 * after the drain has ended and released the lock, and exits with the decision's exit code.
 *
 * @since 0.1
 */
public final class RuntimeRestart {

    /** The exit code that tells the service manager to restart the unit ({@code EX_TEMPFAIL}). */
    public static final int EXIT_TEMPFAIL = 75;

    private final RuntimeDrain.Ask ask;
    private final boolean serviceManaged;
    private final RuntimeStarter successor;
    private boolean started;
    private @Nullable IOException failure;
    // java:S3077 does not apply: Decision is an immutable record and the reference is replaced as a whole, never mutated.
    @SuppressWarnings("java:S3077")
    private volatile @Nullable Decision decision;

    /**
     * The outcome of the restart after a drain.
     *
     * @param exitCode         the exit code of the runtime: {@link RuntimeDrain#EXIT_DRAINED} or
     *                         {@link #EXIT_TEMPFAIL}
     * @param successorStarted whether this restart started the detached successor
     * @since 0.1
     */
    public record Decision(int exitCode, boolean successorStarted) {
    }

    /**
     * @param ask            who asked the drain and what follows it
     * @param serviceManaged whether the service manager runs this runtime
     * @param successor      the on-demand start procedure of {@code pm-api} that starts the detached successor
     * @throws NullPointerException if an argument is {@code null}
     */
    public RuntimeRestart(RuntimeDrain.Ask ask, boolean serviceManaged, RuntimeStarter successor) {
        this.ask = Objects.requireNonNull(ask, "ask");
        this.serviceManaged = serviceManaged;
        this.successor = Objects.requireNonNull(successor, "successor");
    }

    /**
     * Builds the restart over the on-demand start procedure of {@code pm-api}.
     *
     * @param ask            who asked the drain and what follows it
     * @param serviceManaged whether the service manager runs this runtime
     * @param onDemandStart  the on-demand start procedure of {@code pm-api}
     * @return the restart
     */
    public static RuntimeRestart of(RuntimeDrain.Ask ask, boolean serviceManaged, OnDemandStart onDemandStart) {
        return new RuntimeRestart(ask, serviceManaged, onDemandStart);
    }

    /**
     * Finishes the restart after the drain: under the service manager the answer is the exit code
     * {@value #EXIT_TEMPFAIL} and no successor is started; outside one the successor is started detached, exactly
     * once, and the answer is the clean exit code. A repeated call returns the first decision and starts no second
     * successor.
     *
     * @return the decision the runtime exits with
     * @throws IOException if the on-demand start of the successor fails
     */
    public Decision finish() throws IOException {
        var current = decision;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            current = decision;
            if (current != null) {
                return current;
            }
            if (failure != null) {
                throw failure;
            }
            Decision result;
            if (ask.then() != PostStopAction.RESTART) {
                result = new Decision(RuntimeDrain.EXIT_DRAINED, false);
            } else if (serviceManaged) {
                result = new Decision(EXIT_TEMPFAIL, false);
            } else {
                if (!started) {
                    started = true;
                    try {
                        successor.ensureRunning();
                    } catch (IOException e) {
                        failure = e;
                        throw e;
                    }
                }
                result = new Decision(RuntimeDrain.EXIT_DRAINED, true);
            }
            decision = result;
            return result;
        }
    }
}
