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

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;

/**
 * The end of a lesson's claim by what its plan did (Store Schemas § A Claimed Lesson Ends with the Landing): the lesson
 * is retired {@code applied} when the plan lands its changes, and released on every other end. It is the one function
 * that ends a claim at a plan's end, so no caller decides from the name of an outcome on its own.
 * <p>
 * {@link #landed} is the call of the land step (the merge of {@code landing.pull-request}, the push of
 * {@code landing.main}, the write of {@code landing.files}); {@link #ended} the call after the plan's terminal
 * transaction. A plan that wrote its files and then ends {@code handed_back} has no claim left to release, so the two
 * calls need no order between them beyond the one of the plan. Each is one transaction of the lesson store, after the
 * plan's own one and never nested in it. A repeated call changes nothing and reports the state of each lesson it was
 * asked for; a lesson another plan has claimed since is left as it is.
 * <p>
 * {@link #reconcile} is the recovery: it ends the claim of every plan that is terminal, archived or no longer there.
 *
 * @since 0.1
 */
public final class LessonClaimEnd implements CrossScopeReconciler {

    /** The name of the reconciliation in its audit record. */
    public static final String RECONCILIATION = "plan.end.lesson-claim";

    private static final CuiLogger LOGGER = new CuiLogger(LessonClaimEnd.class);

    private static final String PLAN_ID = "planId";
    private static final String STATUS = "mcp/status.json";
    private static final String MERGE_OUTCOME = "merge_outcome";
    private static final String MERGE_OUTCOME_MERGED = "\"merged\"";

    private final Path base;
    private final String projectId;
    private final LockManager locks;
    private final AuditSink audit;
    private final Clock clock;
    private final JournalScope lessons;
    private final LessonStore store;

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose lessons are claimed
     * @param locks     the lock manager the lesson store's lock is taken from
     * @param audit     the audit sink of the lesson store's transactions
     * @param clock     the clock of the retirement and of the transaction ids
     */
    public LessonClaimEnd(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
        lessons = JournalScope.lessons(base, projectId);
        store = new LessonStore(lessons);
    }

    /**
     * Retires every lesson the plan claimed: the plan landed its changes.
     *
     * @param planId the plan
     * @return one outcome per claimed lesson; empty for a plan that claims none
     */
    public List<LessonResolution.Outcome> landed(String planId) {
        return landed(planId, claimedBy(planId));
    }

    /**
     * Retires the given lessons as applied by the plan that landed its changes.
     *
     * @param planId    the plan
     * @param lessonIds the lessons the plan was started with
     * @return one outcome per lesson, in the order given
     */
    public List<LessonResolution.Outcome> landed(String planId, Collection<LessonId> lessonIds) {
        Objects.requireNonNull(planId, PLAN_ID);
        return end(lessonIds, write -> lessonId -> store.endClaimApplied(write, lessonId, planId, clock.instant()));
    }

    /**
     * Ends the claims of a plan that reached its end.
     *
     * @param planId  the plan
     * @param outcome the {@code outcome} of the plan's status, by its wire name: {@code merged} retires its lessons,
     *                and so does every other one of a plan whose record says that it was merged before; any other end
     *                releases them
     * @return one outcome per claimed lesson; empty for a plan that claims none
     * @throws IllegalArgumentException if the outcome is outside the closed list of the status
     */
    public List<LessonResolution.Outcome> ended(String planId, String outcome) {
        return ended(planId, outcome, claimedBy(planId));
    }

    /**
     * Ends the claims of a plan on the given lessons.
     *
     * @param planId    the plan
     * @param outcome   the {@code outcome} of the plan's status, by its wire name
     * @param lessonIds the lessons the plan was started with
     * @return one outcome per lesson, in the order given
     * @throws IllegalArgumentException if the outcome is outside the closed list of the status
     */
    public List<LessonResolution.Outcome> ended(String planId, String outcome, Collection<LessonId> lessonIds) {
        Objects.requireNonNull(planId, PLAN_ID);
        var end = PlanOutcome.of(outcome)
                .orElseThrow(() -> new IllegalArgumentException("Not the outcome of a plan: " + outcome));
        // A plan can end cancelled after its merge, when a stop kept the land step from ending the claim
        var landed = end == PlanOutcome.MERGED || recordedEnd(planId).filter(PlanOutcome.MERGED::equals).isPresent();
        return landed ? landed(planId, lessonIds)
                : end(lessonIds, write -> lessonId -> store.release(write, lessonId, planId));
    }

    private List<LessonId> claimedBy(String planId) {
        return store.claimedBy(planId).stream().map(LessonResolution.Found::lessonId).toList();
    }

    /** One transaction of the lesson store over the lessons; none is opened where there is nothing to end. */
    private List<LessonResolution.Outcome> end(Collection<LessonId> lessonIds,
            Function<ScopeTransaction, Function<LessonId, LessonResolution.Outcome>> act) {
        var targets = List.copyOf(Objects.requireNonNull(lessonIds, "lessonIds"));
        if (targets.isEmpty()) {
            return List.of();
        }
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(lessons.lockKey());
            var write = ScopeTransaction.open(transaction, lessons, audit, clock);
            var outcomes = targets.stream().map(act.apply(write)).toList();
            if (write.hasTarget()) {
                write.commit();
            }
            return outcomes;
        }
    }

    /**
     * Ends every claim whose plan ended without ending it: retired where the plan's record says that its work landed,
     * released otherwise, a plan that no longer exists included. A plan whose record cannot be read keeps its claims,
     * because nothing says what it did.
     *
     * @param lockManager the lock manager to take the plan's and the lesson store's lock from
     * @param auditSink   the audit sink of the transactions
     * @return one reconciliation per claim ended
     */
    @Override
    public List<Reconciliation> reconcile(LockManager lockManager, AuditSink auditSink) {
        Objects.requireNonNull(lockManager, "lockManager");
        Objects.requireNonNull(auditSink, "auditSink");
        var applied = new ArrayList<Reconciliation>();
        for (var claimed : store.claims().claimed()) {
            var claim = Objects.requireNonNull(claimed.lesson().frontMatter().claim(), "claim");
            reconcile(lockManager, auditSink, claimed.lessonId(), claim.planId()).ifPresent(applied::add);
        }
        return List.copyOf(applied);
    }

    private Optional<Reconciliation> reconcile(LockManager lockManager, AuditSink auditSink, LessonId lessonId,
            String planId) {
        try (var transaction = lockManager.openTransaction()) {
            // The plan's lock first, the order of the lock levels: a plan that is created or ends now is seen whole
            transaction.acquire(JournalScope.plan(base, projectId, planId).lockKey());
            var outcome = readableEnd(planId);
            return outcome.isEmpty() ? Optional.empty()
                    : reconcileUnderLock(transaction, auditSink, lessonId, planId, outcome.get());
        }
    }

    private Optional<Reconciliation> reconcileUnderLock(LockTransaction transaction, AuditSink auditSink,
            LessonId lessonId, String planId, PlanOutcome outcome) {
        transaction.acquire(lessons.lockKey());
        var write = ScopeTransaction.open(transaction, lessons, auditSink, clock);
        var ended = outcome == PlanOutcome.MERGED
                ? store.endClaimApplied(write, lessonId, planId, clock.instant())
                : store.release(write, lessonId, planId);
        if (ended instanceof LessonResolution.Unavailable || !write.hasTarget()) {
            // Another plan's by now, or ended between the search and the lock
            return Optional.empty();
        }
        var reconciliation = new Reconciliation(RECONCILIATION, LessonStore.storePath(lessonId));
        OrderedWrite.oweReconciled(write, reconciliation);
        write.commit();
        return Optional.of(reconciliation);
    }

    /** The recorded end for the recovery: a record that cannot be read ends no claim and holds up no other one. */
    private Optional<PlanOutcome> readableEnd(String planId) {
        try {
            return recordedEnd(planId);
        } catch (StoreRefusal | UncheckedIOException e) {
            LOGGER.debug(e, "The record of the plan %s cannot be read, its claims stay", planId);
            return Optional.empty();
        }
    }

    /**
     * How the plan ended, as far as its lessons are concerned: read from its live or archived status, or from the
     * tombstone the cleanup left. A plan that is nowhere has no end anyone will write, so its claim is released.
     *
     * @return the outcome, {@link PlanOutcome#MERGED} also for a plan that was ended after its merge; empty for a plan
     *         that has not ended or whose record cannot be read
     * @throws StoreRefusal         if its status or its tombstone is unreadable
     * @throws UncheckedIOException if the one or the other cannot be read
     */
    private Optional<PlanOutcome> recordedEnd(String planId) {
        return switch (new PlanLocation(new ProjectStore(base, projectId)).locate(planId)) {
            case PlanLocation.Live(Path directory) -> statusEnd(directory);
            case PlanLocation.Archived(Path directory) -> statusEnd(directory);
            case PlanLocation.Deleted(Path tombstone) -> tombstoneEnd(tombstone);
            case PlanLocation.Absent _ -> Optional.of(PlanOutcome.RELEASED);
            case PlanLocation.Unreadable _, PlanLocation.Fault _ -> Optional.empty();
        };
    }

    /**
     * Whether a plan was ended otherwise after its work was merged. Only its status says so: the tombstone the cleanup
     * leaves names the outcome alone.
     *
     * @param status the status of an ended plan
     * @return whether the status records a merge that its outcome does not name
     */
    public static boolean endedAfterMerge(WorkflowStatus status) {
        return MERGE_OUTCOME_MERGED.equals(status.retained().get(MERGE_OUTCOME))
                && status.outcome() != PlanOutcome.MERGED;
    }

    private static Optional<PlanOutcome> statusEnd(Path directory) {
        var file = directory.resolve(STATUS);
        return StoreSnapshot.read(file).content().map(document -> WorkflowStatusCodec.read(file, document))
                .filter(PlanArchive::isEnded)
                .flatMap(status -> MERGE_OUTCOME_MERGED.equals(status.retained().get(MERGE_OUTCOME))
                        ? Optional.of(PlanOutcome.MERGED)
                        : Optional.ofNullable(status.outcome()));
    }

    private static Optional<PlanOutcome> tombstoneEnd(Path tombstone) {
        return StoreSnapshot.read(tombstone).content()
                .map(document -> ArchiveTombstone.read(tombstone, document).outcome()).flatMap(PlanOutcome::of);
    }
}
