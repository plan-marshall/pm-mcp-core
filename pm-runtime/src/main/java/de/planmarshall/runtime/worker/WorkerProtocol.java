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

import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import lombok.Builder;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The module-boundary contract between the supervisor and the task protocol (PM-WORK-3, PM-ARCH-8).
 * <p>
 * The task protocol lives in {@code pm-workflow}, which {@code pm-runtime} may not reference; the assembly
 * {@code pm-mcp-server} adapts it to this interface over {@code de.planmarshall.workflow.task.TaskProtocol}. The
 * protocol stays the owner of the fences, the re-offers and the {@code agent_started} security record: the supervisor
 * reports the fact and never writes those records itself.
 *
 * @since 0.1
 */
public interface WorkerProtocol {

    /**
     * Fences one worker generation, so every later request of its job token is refused {@code generation_fenced}.
     *
     * @param generationId the worker's generation
     */
    void fence(String generationId);

    /**
     * Ends the attempt of the task a generation still leases with the end {@code usage_limit}, because its worker ended
     * without a result at the usage limit of its harness's account (Model Work § Usage-Limit Hold): the task is offered
     * again after the reset and spends no re-offer, and it closes only by what bounds it otherwise, as a vote by its
     * deadline. Called right before {@link #fence(String)}, also for the task of a {@code zero_tool} worker. A
     * generation that leases no task changes nothing, so a repeated call is harmless.
     * <p>
     * After this call the protocol accepts no result of the worker. The caller of a {@code zero_tool} worker therefore
     * judges its output and reports a valid result ({@link WorkerCalls#taskClosed}) before the supervision pass that
     * settles the end; a result it reports later is refused like that of every ended attempt, and the task is offered
     * again after the reset.
     *
     * @param generationId the worker's generation
     */
    void endedAtUsageLimit(String generationId);

    /**
     * Reports that a process of the worker's tree started an enrolled harness executable or the operator binary.
     *
     * @param generationId the worker's generation
     * @param queueTaskId  the queue task the generation holds
     * @param attempt      the attempt of that task
     * @param executable   the executable's path
     * @param at           the instant the process started
     */
    void agentStarted(String generationId, String queueTaskId, int attempt, String executable, Instant at);

    /**
     * Reports an activity-derived off-track signal to the task protocol, which records it in the queue task's
     * {@code signals[]} and as a {@code signal} entry of the activity journal, and takes its action (Model Work § A
     * Worker Off Track).
     * <p>
     * A final refusal — the attempt has ended or the generation is fenced, so the signal can no longer be recorded —
     * returns normally and records nothing; only a failure that can succeed on a retry throws. The recorder keeps a
     * signal it could not report until this call returns normally and the pump tries it again on a later pass.
     *
     * @param report the signal and the facts the protocol records
     */
    void offTrack(OffTrackReport report);

    /**
     * One activity-derived off-track signal as the runtime reports it.
     *
     * @param generationId the worker's generation
     * @param queueTaskId  the queue task the generation holds
     * @param attempt      the attempt of that task
     * @param signal       the signal's wire name, one of {@code repeating}, {@code no_progress}, {@code failing_again},
     *                     {@code edit_churn}, {@code agent_started}
     * @param action       the action's wire name, one of {@code show}, {@code nudge}, {@code yield}, {@code restart}
     * @param measurement  the measured value
     * @param threshold    the threshold in force
     * @param at           the instant the signal was raised
     * @since 0.1
     */
    @Builder
    record OffTrackReport(String generationId, String queueTaskId, int attempt, String signal, String action,
    double measurement, double threshold, Instant at) {
    }

    /**
     * Reports that a generation's hold ended: its task is suspended where it may resume, else it falls back, and the
     * worker is recycled (Model Work § Continuing after a Question, Budget).
     * <p>
     * The notification is sent before the recycle, while the generation still leases its task, so the protocol names
     * the attempt it ends.
     *
     * @param report the ended hold and the facts the protocol decides from
     * @since 0.1
     */
    void holdEnded(HoldEndedReport report);

    /**
     * One ended hold as the runtime reports it.
     *
     * @param generationId the worker's generation
     * @param queueTaskId  the queue task the generation held
     * @param attempt      the attempt of that task, from 1
     * @param cause        why the hold ended
     * @param at           the instant the hold ended
     * @since 0.1
     */
    @Builder
    record HoldEndedReport(String generationId, String queueTaskId, int attempt, HoldEndCause cause, Instant at) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if the attempt is below 1
         */
        public HoldEndedReport {
            Objects.requireNonNull(generationId, "generationId");
            Objects.requireNonNull(queueTaskId, "queueTaskId");
            Objects.requireNonNull(cause, "cause");
            Objects.requireNonNull(at, "at");
            if (attempt < 1) {
                throw new IllegalArgumentException("'attempt' must not be below 1: " + attempt);
            }
        }
    }

    /**
     * Why a hold ended, as the closed set this runtime raises: the token budget is the only cause a supervisor decides
     * (Model Work § Continuing after a Question, Budget). A later cause extends this set, never a free string.
     *
     * @since 0.1
     */
    enum HoldEndCause {

        /** The holding worker reached its token budget. */
        TOKEN_BUDGET("token_budget");

        private final String wireName;

        HoldEndCause(String wireName) {
            this.wireName = wireName;
        }

        /** @return the wire name the protocol's record carries */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * Closes the queued tasks of one role on one harness as lost with the reason {@code role_unavailable}, with their
     * conservative fallback, when the start-failure guard holds.
     * <p>
     * The implementation takes the queue lock and may wait for it. The guard can be cleared meanwhile, and the tasks of
     * the opened role are then served and not closed: the implementation asks {@code stillHeld} inside its queue
     * transaction, before it closes the first task, and closes none when the answer is {@code false}. The question
     * takes no monitor, so it is safe under the queue lock.
     * <p>
     * The caller holds neither the supervisor's monitor nor the guard's, and is in no queue transaction. It does hold
     * the monitor the guard serializes its closes with, and it can hold the monitor of the chat binding, when the start
     * that failed served a chat's turn, and the one of the supervision pass, when that start was a successor's. An
     * implementation therefore calls neither the guard nor the chat binding ({@link ChatWorkerBinding#turnClosed}
     * among others), on this thread or on one it waits for: another thread may hold the binding's monitor and wait for
     * this close (ADR {@code runtime-worker/042}).
     *
     * @param role      the role
     * @param harness   the harness id of the harness
     * @param stillHeld whether the hold whose tasks are closed is still in force
     * @throws StoreRefusal           if a record of the queue is unreadable or in another format version
     * @throws UncheckedIOException   if the queue or its lock cannot be read or written
     * @throws InternalFaultException if the queue lock must not be acquired after the locks the caller holds
     * @throws IllegalStateException  if the queue lock is held by this process past its lock manager
     */
    void closeUnavailable(String role, String harness, BooleanSupplier stillHeld);

    /**
     * Closes one queued task as lost with the reason {@code role_unavailable}, with its conservative fallback: the
     * task a {@code zero_tool} worker was started for, when the runtime refused that start with a report. Such a role
     * makes no call, so its refused start is not counted by the start-failure guard, and nothing else would end the
     * task (Model Work § Start-Failure Guard). No other task of the role is touched. A task that is closed already,
     * or is no longer queued, is left as it is.
     * <p>
     * A {@code zero_tool} worker never takes its task from the queue itself: the caller of the start does, once the
     * start answered that the worker runs, so the task is still queued while that worker is started. A later start can
     * therefore bring a worker for the task while this close waits: the implementation asks {@code stillOwed} inside
     * its queue transaction, before it closes the task, and closes nothing when the answer is {@code false}. The
     * question takes no monitor, so it is safe under the queue lock. A {@code true} binds: until this call ends, no
     * start brings a worker for the task.
     * <p>
     * The implementation takes the queue lock and may wait for it. The caller holds neither the supervisor's monitor
     * nor the guard's and is in no queue transaction; it can hold the monitors {@link #closeUnavailable} names for
     * its caller, so the same rule holds: the implementation calls neither the guard nor the chat binding.
     *
     * @param queueTaskId the task the refused start was for
     * @param role        the role
     * @param harness     the harness id of the harness
     * @param stillOwed   whether the task is still to be closed: no worker was started for it meanwhile
     * @throws StoreRefusal           if a record of the queue is unreadable or in another format version
     * @throws UncheckedIOException   if the queue or its lock cannot be read or written
     * @throws InternalFaultException if the queue lock must not be acquired after the locks the caller holds
     * @throws IllegalStateException  if the queue lock is held by this process past its lock manager
     */
    void closeRefused(String queueTaskId, String role, String harness, BooleanSupplier stillOwed);
}
