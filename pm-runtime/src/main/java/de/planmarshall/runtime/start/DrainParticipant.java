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
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * A component that joins the {@link RuntimeDrain}: jobs, workers, the LSP pool and the web listener
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Drain, Stop &amp; Upgrade). The drain calls every
 * participant in the order of the specification:
 * <ol>
 * <li>{@link #stopAdmitting()} and {@link #endIdle()} on every participant;</li>
 * <li>{@link #awaitQuiet(Instant)} up to the drain timeout;</li>
 * <li>{@link #terminateRemaining()} on every participant that did not get quiet in time;</li>
 * <li>{@link #close()} on every participant, in the order they were given to the drain, so the web listener, given
 * last, closes after everything else has ended.</li>
 * </ol>
 * <p>
 * Admission contract: stopping the admission is a check-then-act against a concurrent admission. The drain sets its
 * draining flag atomically before it calls any participant, and a participant takes every admission decision under
 * its own lock and re-reads {@link RuntimeDrain#isDraining()} there, so nothing admitted between the check and the
 * flag outlives the drain unsupervised.
 * <p>
 * A participant that holds build or model slots or task leases releases them in {@link #terminateRemaining()}.
 * Merge-queue and review-bot leases are never released by a drain: they are left in place, become orphaned at the
 * next start and are handled there like those of a crash.
 *
 * @since 0.1
 */
public interface DrainParticipant {

    /** The closed kind of a piece of work a participant still runs. */
    enum Kind {

        /** A job of the job runner. */
        JOB("job"),
        /** A queue task a worker holds. */
        TASK("task"),
        /** A local upstream MCP server instance. */
        SERVER("server");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name of the kind */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One piece of work that still runs during the drain: its kind, its id and, where it has one, its scope. It names
     * no command line and no path.
     *
     * @param kind  the kind of the work
     * @param id    the id of the work: a job id, a queue task id or a server instance id
     * @param scope the scope the work belongs to, or {@code null} where it has none or it is not nameable without a
     *              path
     * @since 0.1
     */
    record Running(Kind kind, String id, @Nullable String scope) {

        /**
         * @throws NullPointerException     if the kind or the id is {@code null}
         * @throws IllegalArgumentException if the id is blank
         */
        public Running {
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(id, "id");
            if (id.isBlank()) {
                throw new IllegalArgumentException("A running work id is not blank");
            }
        }
    }

    /**
     * @return the name of the participant in the log and in the drain outcome
     */
    String name();

    /**
     * Reads what of this participant still runs, for the draining status and the drain's announcements: per item its
     * kind, its id and its scope where it has one, never a command line or a path. An empty answer, or a throw of this
     * method, means the participant cannot be read: the list is then marked incomplete, and every phase of the drain
     * still runs for this participant and for the others. A throw is also named in one log record
     * ({@code PM_RUNTIME-197}); an empty answer marks the list incomplete without a log record. The read is made
     * outside the drain's lock.
     *
     * @return the running work, or empty when the participant cannot be read
     */
    Optional<List<Running>> running();

    /**
     * Stops admitting new work: no job is admitted and no task offered any more.
     *
     * @throws IOException if the participant cannot record the stop
     */
    void stopAdmitting() throws IOException;

    /**
     * Ends what is idle, for example warm workers without a task.
     *
     * @throws IOException if the participant cannot end what is idle
     */
    void endIdle() throws IOException;

    /**
     * Readmits work after a drain the operator asked was withdrawn: the participant admits new work again, so the
     * runtime returns to {@code running}. A participant that recorded work during the drain starts or settles it, as
     * its own contract states.
     *
     * @throws IOException if the participant cannot record the withdrawal
     */
    void readmit() throws IOException;

    /**
     * Waits until nothing of the participant runs any more, at most until the deadline.
     *
     * @param deadline the end of the drain timeout
     * @return {@code true} when nothing runs any more, {@code false} when the deadline passed first
     * @throws InterruptedException if the wait is interrupted
     * @throws IOException          if the participant cannot observe what runs
     */
    boolean awaitQuiet(Instant deadline) throws InterruptedException, IOException;

    /**
     * Terminates what still runs after the drain timeout, records it {@code killed} and releases its build and model
     * slots and task leases.
     *
     * @return what was terminated and recorded {@code killed}, for the drain outcome
     * @throws IOException if the participant cannot terminate or record what still runs; an
     *                     {@link IncompleteTerminationException} when it terminated a part of it
     */
    List<String> terminateRemaining() throws IOException;

    /**
     * Closes the participant after everything has ended: the LSP pool shuts down its servers, the web listener closes.
     *
     * @throws IOException if the participant cannot close
     */
    void close() throws IOException;
}
