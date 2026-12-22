/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.WaitSlicePort;

/**
 * The cross-plan merge mutex and its FIFO admission queue (PM-WF-15; Phase Workflows § Cross-Plan Merge Mutex &amp;
 * FIFO Admission Queue; Store Schemas § Machine Lease Stores): the state/merge-queue.json document under the machine
 * store lock {@code locks/merge.lock}.
 * <p>
 * A plan requests admission for a repository key: it enters the per-repository FIFO {@code waiting[]} in enqueue order
 * (idempotent per owning scope, so a waiter already in the queue keeps its position) and may hold the active
 * {@code holder} slot only when it is at the head of the queue and no other plan holds the slot. A holder re-requesting
 * the mutex is granted reentrantly without re-queueing. Its queue entry stays in {@code waiting[]} from enqueue until
 * the plan releases and pops: releasing the holder slot while an asynchronous wait is open therefore keeps the plan's
 * FIFO position without a second write, and a holder whose plan is no longer live (or whose lease expiry has passed) is
 * reclaimed inside the same short transaction as admission, so the next live waiter is admitted without head-of-line
 * blocking.
 * <p>
 * Every update is one short transaction on {@link LockKey#mergeQueue(Path)}: the document is read, the pure decision is
 * applied, and the document is written back only when it changed. The wait slice of reason {@link WaitReason#MERGE_MUTEX}
 * is opened when the plan enters the FIFO queue and closed when it takes the holder slot, through the
 * {@link WaitSlicePort}. The holder lease carries the owning scope ({@link LeaseOwner}), the acquisition instant, the
 * heartbeat instant and the lease expiry, so a liveness-driven reclaim follows the machine lease store rules.
 *
 * @since 0.1
 */
public final class MergeMutex {

    /** The format version of the merge-queue document. */
    public static final int FORMAT_VERSION = 1;

    /** The name of the document below the machine state directory. */
    public static final String FILE_NAME = "merge-queue.json";

    private static final String OWNER = "owner";
    private static final String NOW = "now";
    private static final String LEASE_BUDGET = "leaseBudget";
    private static final String REPOSITORY_KEY = "repositoryKey";
    private static final String PLAN_LIVE = "planLive";

    private final AtomicStoreFile storeFile;
    private final LockManager lockManager;
    private final WaitSlicePort waitSlices;

    /**
     * The active holder lease of a repository queue.
     *
     * @param owner          the owning scope served by the runtime instance
     * @param acquiredAt     the instant the holder slot was taken
     * @param heartbeatAt    the instant of the last heartbeat of the lease
     * @param leaseExpiresAt the instant the holder lease expires
     * @since 0.1
     */
    @Builder
    public record Holder(LeaseOwner owner, Instant acquiredAt, Instant heartbeatAt, Instant leaseExpiresAt) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Holder {
            Objects.requireNonNull(owner, OWNER);
            Objects.requireNonNull(acquiredAt, "acquired_at");
            Objects.requireNonNull(heartbeatAt, "heartbeat_at");
            Objects.requireNonNull(leaseExpiresAt, "lease_expires_at");
        }
    }

    /**
     * One entry of the FIFO {@code waiting[]} queue.
     *
     * @param owner      the owning scope of the waiting plan
     * @param enqueuedAt the instant the plan entered the queue
     * @param released   whether the plan released the holder slot for an asynchronous wait and so is not eligible for
     *                   admission while it keeps its FIFO position; {@code false} for an ordinary waiter
     * @since 0.1
     */
    @Builder
    public record Waiting(LeaseOwner owner, Instant enqueuedAt, boolean released) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Waiting {
            Objects.requireNonNull(owner, OWNER);
            Objects.requireNonNull(enqueuedAt, "enqueued_at");
        }

        /**
         * @param owner      the owning scope of the waiting plan
         * @param enqueuedAt the instant the plan entered the queue
         */
        public Waiting(LeaseOwner owner, Instant enqueuedAt) {
            this(owner, enqueuedAt, false);
        }
    }

    /**
     * The queue of one repository.
     *
     * @param holder  the active holder; {@code null} when the slot is free
     * @param waiting the FIFO waiting entries in enqueue order
     * @since 0.1
     */
    public record RepositoryQueue(@Nullable Holder holder, List<Waiting> waiting) {

        /**
         * @throws NullPointerException if the waiting list or an element is {@code null}
         */
        public RepositoryQueue {
            waiting = List.copyOf(Objects.requireNonNull(waiting, "waiting"));
            waiting.forEach(entry -> Objects.requireNonNull(entry, "entry"));
        }

        /** @return the empty queue */
        public static RepositoryQueue empty() {
            return new RepositoryQueue(null, List.of());
        }
    }

    /**
     * The merge-queue document, keyed by repository key.
     *
     * @param repositories the queues by repository key
     * @since 0.1
     */
    public record Document(Map<String, RepositoryQueue> repositories) {

        /**
         * @throws NullPointerException if the map or an element is {@code null}
         */
        public Document {
            var copy = new LinkedHashMap<String, RepositoryQueue>();
            Objects.requireNonNull(repositories, "repositories")
                    .forEach((key, queue) -> copy.put(Objects.requireNonNull(key, "repository key"),
                            Objects.requireNonNull(queue, "queue")));
            repositories = Map.copyOf(copy);
        }

        /** @return the empty document */
        public static Document empty() {
            return new Document(Map.of());
        }
    }

    /**
     * The closed job outcomes of an interrupted lease job; {@code timed_out} records {@code no_verdict}. The closed
     * set is the one Phase Workflows § Merge Path item 2 names for {@code finalize.merge-lease-interrupted}.
     */
    public enum Fate {
        /** The lease job failed. */
        FAILED("failed"),
        /** The lease job timed out; recorded {@code no_verdict}. */
        TIMED_OUT("timed_out"),
        /** The lease job was cancelled; its entry rejoins the queue at the tail. */
        CANCELLED("cancelled"),
        /** The lease job was killed. */
        KILLED("killed"),
        /** The lease job was refused. */
        REFUSED("refused"),
        /** The lease job ended indeterminate. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        Fate(String wireName) {
            this.wireName = wireName;
        }

        /** @return the job outcome's wire name */
        public String wireName() {
            return wireName;
        }

        /** @return the recorded outcome: {@code timed_out} records {@code no_verdict}, every other its wire name */
        public String recordedOutcome() {
            return this == TIMED_OUT ? "no_verdict" : wireName;
        }
    }

    /** The result of a request for admission. */
    public enum AdmissionOutcome {
        /** The plan now holds the holder slot. */
        GRANTED,
        /** The plan waits in the FIFO queue behind another holder or waiter. */
        WAITING
    }

    /**
     * The result of requesting admission.
     *
     * @param outcome       whether the plan holds the slot or waits
     * @param holder        the active holder lease; present when the outcome is {@code GRANTED}
     * @param queuePosition the plan's 1-based position in the FIFO queue; 0 when the plan was granted reentrantly
     *                      without an entry in {@code waiting[]}
     * @since 0.1
     */
    public record Admission(AdmissionOutcome outcome, @Nullable Holder holder, int queuePosition) {

        /**
         * @throws NullPointerException     if the outcome is {@code null}
         * @throws IllegalArgumentException if a granted admission lacks its holder or the position is negative
         */
        public Admission {
            Objects.requireNonNull(outcome, "outcome");
            if (outcome == AdmissionOutcome.GRANTED && holder == null) {
                throw new IllegalArgumentException("a granted admission carries the holder lease");
            }
            if (queuePosition < 0) {
                throw new IllegalArgumentException("queue position must be at least 0: " + queuePosition);
            }
        }

        /** @return whether the plan holds the holder slot */
        public boolean granted() {
            return outcome == AdmissionOutcome.GRANTED;
        }
    }

    /**
     * The recorded interruption of a lease job.
     *
     * @param fate                    the closed job fate
     * @param recordedOutcome         the recorded outcome ({@code no_verdict} for {@code timed_out})
     * @param fifoPosition            the plan's 1-based FIFO position after the interruption; 0 when it holds none
     * @param holderReleased          whether the holder slot was released by this call
     * @since 0.1
     */
    @Builder
    public record Interruption(Fate fate, String recordedOutcome, int fifoPosition, boolean holderReleased) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Interruption {
            Objects.requireNonNull(fate, "fate");
            Objects.requireNonNull(recordedOutcome, "recordedOutcome");
        }
    }

    /**
     * @param base        the base directory of the runtime
     * @param lockManager the lock manager of the runtime
     * @param waitSlices  the port onto the wait-slice writer seam
     */
    public MergeMutex(Path base, LockManager lockManager, WaitSlicePort waitSlices) {
        Objects.requireNonNull(base, "base");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.waitSlices = Objects.requireNonNull(waitSlices, "waitSlices");
        var root = base.toAbsolutePath().normalize();
        this.storeFile = new AtomicStoreFile(root.resolve("state").resolve(FILE_NAME),
                LockKey.mergeQueue(root));
    }

    /** @return the store file, absolute and normalized */
    public Path store() {
        return storeFile.store();
    }

    /**
     * Requests admission to the merge mutex of a repository: enqueues the plan in FIFO order when it is not queued,
     * reclaims a dead or expired holder, and takes the holder slot when the plan stands at the head of the queue.
     *
     * @param repositoryKey the repository key of the queue
     * @param owner         the owning scope requesting admission
     * @param now           the instant of the request
     * @param leaseBudget   the holder lease budget from {@code now}
     * @param planLive      whether an owning scope's plan is still live; a holder whose plan is not live is reclaimed
     * @return the admission result
     * @throws StoreRefusal           if the document is in another format version or unreadable
     * @throws UncheckedIOException   if the store cannot be read or written
     * @throws InternalFaultException if the lock must not be acquired by the transaction
     */
    public Admission request(String repositoryKey, LeaseOwner owner, Instant now, Duration leaseBudget,
            Predicate<LeaseOwner> planLive) {
        Objects.requireNonNull(repositoryKey, REPOSITORY_KEY);
        Objects.requireNonNull(owner, OWNER);
        Objects.requireNonNull(now, NOW);
        Objects.requireNonNull(leaseBudget, LEASE_BUDGET);
        Objects.requireNonNull(planLive, PLAN_LIVE);
        if (repositoryKey.isBlank()) {
            throw new IllegalArgumentException("repositoryKey must not be blank");
        }
        if (leaseBudget.isZero() || leaseBudget.isNegative()) {
            throw new IllegalArgumentException("leaseBudget must be positive: " + leaseBudget);
        }
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var before = read(transaction);
            var queue = before.repositories().getOrDefault(repositoryKey, RepositoryQueue.empty());
            var context = new AdmissionContext(transaction, before, repositoryKey, now, leaseBudget);
            var holder = queue.holder();
            var waiting = new ArrayList<>(queue.waiting());
            var changed = pruneDeadWaiters(context, waiting, planLive);
            if (holder != null && (!planLive.test(holder.owner()) || !holder.leaseExpiresAt().isAfter(now))) {
                var deadOwner = holder.owner();
                waiting.removeIf(entry -> sameScope(entry.owner(), deadOwner));
                holder = null;
                changed = true;
            }
            if (holder != null && sameScope(holder.owner(), owner)) {
                return reentrant(context, holder, waiting, owner);
            }
            return admit(context, holder, waiting, owner, changed);
        }
    }

    private boolean pruneDeadWaiters(AdmissionContext context, List<Waiting> waiting,
            Predicate<LeaseOwner> planLive) {
        var removed = new ArrayList<Waiting>();
        waiting.removeIf(entry -> {
            if (planLive.test(entry.owner())) {
                return false;
            }
            removed.add(entry);
            return true;
        });
        for (var entry : removed) {
            waitSlices.close(sliceId(context.repositoryKey, entry), context.now);
        }
        return !removed.isEmpty();
    }

    private Admission reentrant(AdmissionContext context, Holder holder, List<Waiting> waiting, LeaseOwner owner) {
        var refreshed = Hub.refresh(holder, owner, context.now, context.leaseBudget);
        write(context, new RepositoryQueue(refreshed, waiting));
        var index = indexOf(waiting, owner);
        if (index >= 0) {
            var entry = waiting.get(index);
            var id = sliceId(context.repositoryKey, entry);
            waitSlices.open(id, WaitReason.MERGE_MUTEX, entry.enqueuedAt());
            waitSlices.close(id, refreshed.acquiredAt());
        }
        return new Admission(AdmissionOutcome.GRANTED, refreshed, index + 1);
    }

    private Admission admit(AdmissionContext context, @Nullable Holder holder, List<Waiting> waiting,
            LeaseOwner owner, boolean changed) {
        var index = indexOf(waiting, owner);
        var opened = index < 0;
        if (opened) {
            waiting.add(new Waiting(owner, context.now));
            index = waiting.size() - 1;
        } else if (waiting.get(index).released()) {
            waiting.set(index, new Waiting(owner, context.now, false));
            changed = true;
        }
        var entry = waiting.get(index);
        if (holder == null && firstEligibleIndex(waiting) == index) {
            return grant(context, waiting, entry, owner);
        }
        if (opened || changed) {
            write(context, new RepositoryQueue(holder, waiting));
        }
        waitSlices.open(sliceId(context.repositoryKey, entry), WaitReason.MERGE_MUTEX, entry.enqueuedAt());
        return new Admission(AdmissionOutcome.WAITING, holder, index + 1);
    }

    private Admission grant(AdmissionContext context, List<Waiting> waiting, Waiting entry, LeaseOwner owner) {
        var granted = new Holder(owner, context.now, context.now, context.now.plus(context.leaseBudget));
        write(context, new RepositoryQueue(granted, waiting));
        waitSlices.open(sliceId(context.repositoryKey, entry), WaitReason.MERGE_MUTEX, entry.enqueuedAt());
        waitSlices.close(sliceId(context.repositoryKey, entry), context.now);
        return new Admission(AdmissionOutcome.GRANTED, granted, indexOf(waiting, owner) + 1);
    }

    private static int firstEligibleIndex(List<Waiting> waiting) {
        for (var index = 0; index < waiting.size(); index++) {
            if (!waiting.get(index).released()) {
                return index;
            }
        }
        return -1;
    }

    private void write(AdmissionContext context, RepositoryQueue queue) {
        write(context.transaction, context.before, context.repositoryKey, queue);
    }

    /** The transaction and instants of one admission request. */
    private static final class AdmissionContext {

        private final LockTransaction transaction;
        private final Document before;
        private final String repositoryKey;
        private final Instant now;
        private final Duration leaseBudget;

        private AdmissionContext(LockTransaction transaction, Document before, String repositoryKey, Instant now,
                Duration leaseBudget) {
            this.transaction = transaction;
            this.before = before;
            this.repositoryKey = repositoryKey;
            this.now = now;
            this.leaseBudget = leaseBudget;
        }
    }

    /**
     * Requests admission while every plan is considered live.
     *
     * @param repositoryKey the repository key of the queue
     * @param owner         the owning scope requesting admission
     * @param now           the instant of the request
     * @param leaseBudget   the holder lease budget from {@code now}
     * @return the admission result
     */
    public Admission request(String repositoryKey, LeaseOwner owner, Instant now, Duration leaseBudget) {
        return request(repositoryKey, owner, now, leaseBudget, ignored -> true);
    }

    /**
     * Releases the holder slot while keeping the plan's FIFO queue position, for an asynchronous wait entered under the
     * lease (Phase Workflows § Cross-Plan Merge Mutex item 3). A plan that does not hold the slot changes nothing.
     *
     * @param repositoryKey the repository key of the queue
     * @param owner         the owning scope releasing the slot
     * @param now           the instant of the release
     * @return whether the slot was released
     */
    public boolean releaseKeepingPosition(String repositoryKey, LeaseOwner owner, Instant now) {
        return release(repositoryKey, owner, now, false);
    }

    /**
     * Releases the holder slot and pops the plan's FIFO queue entry, ending its claim on the mutex.
     *
     * @param repositoryKey the repository key of the queue
     * @param owner         the owning scope releasing the slot
     * @param now           the instant of the release
     * @return whether the slot was released
     */
    public boolean releaseAndPop(String repositoryKey, LeaseOwner owner, Instant now) {
        return release(repositoryKey, owner, now, true);
    }

    private boolean release(String repositoryKey, LeaseOwner owner, Instant now, boolean pop) {
        Objects.requireNonNull(repositoryKey, REPOSITORY_KEY);
        Objects.requireNonNull(owner, OWNER);
        Objects.requireNonNull(now, NOW);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var before = read(transaction);
            var queue = before.repositories().get(repositoryKey);
            if (queue == null) {
                return false;
            }
            var waiting = new ArrayList<>(queue.waiting());
            var holder = queue.holder();
            var wasHolder = holder != null && sameScope(holder.owner(), owner);
            if (wasHolder) {
                holder = null;
                if (!pop) {
                    markReleased(waiting, owner);
                }
            }
            var removed = new ArrayList<Waiting>();
            if (pop) {
                removeOwned(waiting, owner, removed);
            }
            if (!wasHolder) {
                closeRemoved(repositoryKey, removed, now);
            }
            var released = wasHolder || !removed.isEmpty();
            if (released) {
                write(transaction, before, repositoryKey, new RepositoryQueue(holder, waiting));
            }
            return released;
        }
    }

    private static void removeOwned(List<Waiting> waiting, LeaseOwner owner, List<Waiting> removed) {
        waiting.removeIf(entry -> {
            if (!sameScope(entry.owner(), owner)) {
                return false;
            }
            removed.add(entry);
            return true;
        });
    }

    private void closeRemoved(String repositoryKey, List<Waiting> removed, Instant now) {
        for (var entry : removed) {
            waitSlices.close(sliceId(repositoryKey, entry), now);
        }
    }

    private boolean cancelWaiting(String repositoryKey, List<Waiting> waiting, LeaseOwner owner, Instant now,
            boolean wasHolder) {
        var removed = new ArrayList<Waiting>();
        waiting.removeIf(entry -> {
            if (!sameScope(entry.owner(), owner)) {
                return false;
            }
            removed.add(entry);
            return true;
        });
        if (!wasHolder) {
            closeRemoved(repositoryKey, removed, now);
        }
        return !removed.isEmpty();
    }

    private void closeActive(String repositoryKey, List<Waiting> waiting, LeaseOwner owner, Instant now) {
        for (var entry : waiting) {
            if (sameScope(entry.owner(), owner) && !entry.released()) {
                waitSlices.close(sliceId(repositoryKey, entry), now);
            }
        }
    }

    private static boolean markReleased(List<Waiting> waiting, LeaseOwner owner) {
        var changed = false;
        for (var index = 0; index < waiting.size(); index++) {
            var entry = waiting.get(index);
            if (sameScope(entry.owner(), owner) && !entry.released()) {
                waiting.set(index, new Waiting(entry.owner(), entry.enqueuedAt(), true));
                changed = true;
            }
        }
        return changed;
    }

    /**
     * Refreshes the holder lease of a plan still inside the critical section.
     *
     * @param repositoryKey the repository key of the queue
     * @param owner         the owning scope of the holder
     * @param now           the instant of the heartbeat
     * @param leaseBudget   the holder lease budget from {@code now}
     * @return the refreshed holder lease; empty when the plan holds no usable slot
     */
    public Optional<Holder> heartbeat(String repositoryKey, LeaseOwner owner, Instant now, Duration leaseBudget) {
        Objects.requireNonNull(repositoryKey, REPOSITORY_KEY);
        Objects.requireNonNull(owner, OWNER);
        Objects.requireNonNull(now, NOW);
        Objects.requireNonNull(leaseBudget, LEASE_BUDGET);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var before = read(transaction);
            var queue = before.repositories().get(repositoryKey);
            if (queue == null || queue.holder() == null || !sameScope(queue.holder().owner(), owner)
                    || !queue.holder().leaseExpiresAt().isAfter(now)) {
                return Optional.empty();
            }
            var refreshed = Hub.refresh(queue.holder(), owner, now, leaseBudget);
            write(transaction, before, repositoryKey, new RepositoryQueue(refreshed, queue.waiting()));
            return Optional.of(refreshed);
        }
    }

    /**
     * Records the interruption of a lease job: releases the holder slot and records the job outcome and the FIFO
     * position in the result. A cancelled job leaves the queue and rejoins at its tail on the next request; every
     * other fate keeps the plan's position but marks its retained entry ineligible until the plan requests again, so
     * ready siblings are not blocked behind it.
     *
     * @param repositoryKey the repository key of the queue
     * @param owner         the owning scope whose lease job was interrupted
     * @param fate          the closed job fate
     * @param now           the instant of the interruption
     * @return the recorded interruption
     */
    public Interruption interrupt(String repositoryKey, LeaseOwner owner, Fate fate, Instant now) {
        Objects.requireNonNull(repositoryKey, REPOSITORY_KEY);
        Objects.requireNonNull(owner, OWNER);
        Objects.requireNonNull(fate, "fate");
        Objects.requireNonNull(now, NOW);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(storeFile.lockKey());
            var before = read(transaction);
            var queue = before.repositories().getOrDefault(repositoryKey, RepositoryQueue.empty());
            var waiting = new ArrayList<>(queue.waiting());
            var holder = queue.holder();
            var wasHolder = holder != null && sameScope(holder.owner(), owner);
            var released = wasHolder;
            if (wasHolder) {
                holder = null;
            }
            var changed = false;
            if (fate == Fate.CANCELLED) {
                changed = cancelWaiting(repositoryKey, waiting, owner, now, wasHolder);
            } else if (!wasHolder) {
                closeActive(repositoryKey, waiting, owner, now);
                changed = markReleased(waiting, owner);
            } else {
                changed = markReleased(waiting, owner);
            }
            if (released || changed) {
                write(transaction, before, repositoryKey, new RepositoryQueue(holder, waiting));
            }
            var position = indexOf(waiting, owner) + 1;
            return new Interruption(fate, fate.recordedOutcome(), position, released);
        }
    }

    /**
     * Reads the document without a lock, as it is at the moment of the read.
     *
     * @return the document; the empty document if the store does not exist
     * @throws StoreRefusal         if the store is in another format version or unreadable
     * @throws UncheckedIOException if the store exists and cannot be read
     */
    public Document snapshot() {
        return StoreSnapshot.read(storeFile.store()).content().map(this::decode).orElseGet(Document::empty);
    }

    /**
     * @param repositoryKey a repository key
     * @return the queue of that repository, as the snapshot reads it
     */
    public RepositoryQueue snapshot(String repositoryKey) {
        Objects.requireNonNull(repositoryKey, REPOSITORY_KEY);
        return snapshot().repositories().getOrDefault(repositoryKey, RepositoryQueue.empty());
    }

    private Document read(LockTransaction transaction) {
        return storeFile.read(transaction).map(this::decode).orElseGet(Document::empty);
    }

    private Document decode(byte[] document) {
        return MergeQueueCodec.read(storeFile.store(), document);
    }

    private void write(LockTransaction transaction, Document before, String repositoryKey, RepositoryQueue queue) {
        var repositories = new LinkedHashMap<>(before.repositories());
        repositories.put(repositoryKey, queue);
        storeFile.write(transaction, MergeQueueCodec.write(new Document(repositories)));
    }

    private static boolean sameScope(LeaseOwner left, LeaseOwner right) {
        return left.projectId().equals(right.projectId()) && left.scopeType() == right.scopeType()
                && Objects.equals(left.scopeId(), right.scopeId());
    }

    private static int indexOf(List<Waiting> waiting, LeaseOwner owner) {
        for (var index = 0; index < waiting.size(); index++) {
            if (sameScope(waiting.get(index).owner(), owner)) {
                return index;
            }
        }
        return -1;
    }

    private static String sliceId(String repositoryKey, Waiting entry) {
        var owner = entry.owner();
        var scope = owner.scopeId() == null ? "-" : owner.scopeId();
        return WaitReason.MERGE_MUTEX.wireName() + ":" + repositoryKey + ":" + owner.projectId() + "/"
                + owner.scopeType().wireName() + "/" + scope + "@" + entry.enqueuedAt().toEpochMilli();
    }

    /** The one place a holder is refreshed, so the invariant of the lease times is kept. */
    private static final class Hub {

        private Hub() {
        }

        static Holder refresh(Holder current, LeaseOwner caller, Instant now, Duration leaseBudget) {
            var adopted = current.owner().adoptedBy(caller.holderInstance());
            return new Holder(adopted, current.acquiredAt(), now, now.plus(leaseBudget));
        }
    }
}
