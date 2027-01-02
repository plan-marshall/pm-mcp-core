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

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.JobRunner;
import de.planmarshall.core.service.JobRunner.CancelCause;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecordStore;

/**
 * A job recorded {@code queued}. One that is held at its start keeps the request it was started with and is admitted
 * later; one that was asked for while the runtime drains keeps none and is never spawned.
 * <p>
 * An admission and a cancel can meet. Each claims the job first, and one of them gets it: a cancel that comes while the
 * job is being admitted is kept here and applied to the running job, so a cancel that was answered {@code true} always
 * decides the fate. The monitor guards the phase alone and is never held across a lock of a store.
 */
final class QueuedJob {

    /** Where a queued job stands. */
    private enum Phase {
        /** It waits; an admission or a cancel may claim it. */
        WAITING,
        /** An admission has claimed it. */
        ADMITTING,
        /** A cancel or the drain has claimed it. */
        SETTLING,
        /** It is running or settled. */
        LEFT
    }

    /**
     * What a held job was started with.
     *
     * @param request     the request of the start
     * @param budget      the budget of the job
     * @param store       the store of its record
     * @param preparation the preparation of a tree the job carries out; {@code null} for every job a caller asked for
     */
    @Builder
    record Start(JobRunner.StartRequest<JobRequest> request, JobBudget budget, JobRecordStore store,
    TreePreparation.@Nullable Run preparation) {

        Start {
            Objects.requireNonNull(request, "request");
            Objects.requireNonNull(budget, "budget");
            Objects.requireNonNull(store, "store");
        }
    }

    private final long order;
    private final JobRecord job;
    private final JobRecordStore store;
    private final @Nullable Start start;
    private final @Nullable Path projectRoot;
    private final CompletableFuture<Boolean> left = new CompletableFuture<>();
    private Phase phase = Phase.WAITING;
    private @Nullable CancelCause deferred;
    private final CopyOnWriteArrayList<TreePreparation.Run> needed = new CopyOnWriteArrayList<>();

    private QueuedJob(long order, JobRecord job, JobRecordStore store, @Nullable Start start,
            @Nullable Path projectRoot) {
        this.order = order;
        this.job = job;
        this.store = store;
        this.start = start;
        this.projectRoot = projectRoot;
    }

    /** @return a job asked for while the runtime drains */
    static QueuedJob ofDrain(long order, JobRecord job, JobRecordStore store) {
        return new QueuedJob(order, job, store, null, null);
    }

    /** @return a job held at its start */
    static QueuedJob held(long order, JobRecord job, Start start, Path projectRoot) {
        return new QueuedJob(order, job, start.store(), start, projectRoot);
    }

    long order() {
        return order;
    }

    JobRecord job() {
        return job;
    }

    JobRecordStore store() {
        return store;
    }

    /** @return what the job was started with; empty for a job of the drain */
    Optional<Start> start() {
        return Optional.ofNullable(start);
    }

    /** @return the canonical root of the project of a held job */
    Path projectRoot() {
        return Objects.requireNonNull(projectRoot, "projectRoot");
    }

    /** The job cannot start before a run has prepared its tree. */
    void needs(TreePreparation.Run run) {
        needed.addIfAbsent(run);
    }

    /** @return the runs the job needs or needed, in the order it began to wait for them */
    List<TreePreparation.Run> needed() {
        return List.copyOf(needed);
    }

    /**
     * Whether a run the job waited for has prepared the tree for it. A script of the package may change the descriptor
     * at every installation, so the job accepts the one run whatever it finds there afterwards, unless the tree went to
     * another commit while its setup script was due ({@link TreePreparation#isForgotten}); the next build of the tree
     * is asked again.
     */
    boolean isPreparedFor(TreePreparation.Need need) {
        return needed.stream().anyMatch(run -> run.prepared(need));
    }

    /** @return whether the caller may admit the job now */
    synchronized boolean claimAdmission() {
        return claim(Phase.ADMITTING);
    }

    /**
     * @param cause the cause of a cancel
     * @return the cause the caller settles the job by now, which is that of a cancel answered {@code true} before when
     *         its end could not be recorded; empty when the job is admitted, settled or gone
     */
    synchronized Optional<CancelCause> claimSettlement(CancelCause cause) {
        if (!claim(Phase.SETTLING)) {
            return Optional.empty();
        }
        return Optional.of(deferred != null ? deferred : cause);
    }

    /** @return the cancel that was answered {@code true} and not settled yet */
    synchronized Optional<CancelCause> keptCancel() {
        return Optional.ofNullable(deferred);
    }

    private boolean claim(Phase next) {
        if (phase != Phase.WAITING) {
            return false;
        }
        phase = next;
        return true;
    }

    /** @return whether the job is being admitted and the cancel is kept until that is done */
    synchronized boolean defer(CancelCause cause) {
        if (phase != Phase.ADMITTING || deferred != null) {
            return false;
        }
        deferred = cause;
        return true;
    }

    /**
     * Hands the job on to the running one, with the cancel that came during the admission. A cancel that comes at the
     * same moment waits for the end of this method and then finds that the job has left, so it cannot take the place of
     * the one that was answered {@code true} before.
     *
     * @param running takes the cancel
     * @return whether there was one, so that no process is started
     */
    synchronized boolean handOver(Consumer<CancelCause> running) {
        phase = Phase.LEFT;
        if (deferred == null) {
            return false;
        }
        running.accept(deferred);
        return true;
    }

    /** @return whether the job is running or settled, so that a cancel looks for it there */
    synchronized boolean hasLeft() {
        return phase == Phase.LEFT;
    }

    /** @return the cancel that came during the admission; from now on none is kept */
    synchronized Optional<CancelCause> closeAdmission() {
        phase = Phase.SETTLING;
        return Optional.ofNullable(deferred);
    }

    /**
     * Ends an admission that started nothing, in one step, so that no cancel falls between it and the wait after it.
     *
     * @return the cancel that came meanwhile, by which the caller settles the job; empty when the job waits again
     */
    synchronized Optional<CancelCause> endAdmission() {
        phase = deferred == null ? Phase.WAITING : Phase.SETTLING;
        return Optional.ofNullable(deferred);
    }

    /** The job waits again. A cancel that was answered {@code true} is kept until its end is recorded. */
    synchronized void giveBack() {
        phase = Phase.WAITING;
    }

    /** The job is running or settled. */
    void leave() {
        synchronized (this) {
            phase = Phase.LEFT;
        }
        left.complete(true);
    }

    /** @return completes when the job is running or settled */
    CompletableFuture<Boolean> left() {
        return left;
    }
}
