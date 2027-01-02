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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import de.planmarshall.core.log.CoreLogMessages;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;

/**
 * The end of a lesson's claim by what its plan did (Store Schemas § A Claimed Lesson Ends with the Landing): the lesson
 * is retired {@code applied} when the plan lands its changes, and released on every other end the status
 * names. It is the one function that ends a claim at a plan's end, so no caller decides from the name of an outcome on
 * its own.
 * <p>
 * {@link #landed} is the call of the land step (the merge of {@code landing.pull-request}, the push of
 * {@code landing.main}, the write of {@code landing.files}); {@link #ended} the call after the plan's terminal
 * transaction. A plan that wrote its files and then ends {@code handed_back} has no claim left to release, and one a
 * stop kept from the first call is retired by the second, because its status records the write. Each is one transaction
 * of the lesson store, after the plan's own one and never nested in it. A repeated call changes nothing and reports the
 * state of each lesson it was asked for; a lesson another plan has claimed since is left as it is.
 * <p>
 * {@link #reconcile} is the recovery: it ends the claim of every plan that is terminal, archived or no longer there,
 * by the same reading of the status. Where the status of a plan that began to write its files does not say whether they
 * were written, also when the plan was cancelled then, neither call ends the claim: a release would offer work again that
 * may be done, a retirement would close work that may be open. Each instance logs it once, and the operator ends the claim. A
 * record that cannot be read keeps the claim in the recovery; {@link #ended} then goes by the outcome it is given.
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
    /** What a status records of a landing without a pull request; none of them says whether files were written. */
    private static final Set<String> WITHOUT_PULL_REQUEST = Set.of("null", "\"no_pr\"", "\"local_only\"");
    private static final String LAND_FILES_STEP = "default:land-files";

    /** What the end of a plan does to its claims. */
    private enum ClaimEnd {
        RETIRE, RELEASE, UNDECIDED
    }

    private final Path base;
    private final String projectId;
    private final LockManager locks;
    private final AuditSink audit;
    private final Clock clock;
    private final JournalScope lessons;
    private final LessonStore store;

    /** The plans whose undecided claims were logged: a recovery that runs again says it no second time. */
    private final Set<String> logged = ConcurrentHashMap.newKeySet();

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
     *                and so does every other one of a plan whose record says that it was merged or wrote its files
     *                before; any other end releases them
     * @return one outcome per claimed lesson; empty for a plan that claims none, and for one whose record does not say
     *         whether its files were written: its claims stay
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
     * @return one outcome per lesson, in the order given; empty where the plan's record does not say whether its files
     *         were written, and then the claims stay
     * @throws IllegalArgumentException if the outcome is outside the closed list of the status
     */
    public List<LessonResolution.Outcome> ended(String planId, String outcome, Collection<LessonId> lessonIds) {
        Objects.requireNonNull(planId, PLAN_ID);
        var end = PlanOutcome.of(outcome)
                .orElseThrow(() -> new IllegalArgumentException("Not the outcome of a plan: " + outcome));
        // A plan can end otherwise after it landed, when a stop kept the land step from ending the claim
        return switch (end == PlanOutcome.MERGED ? ClaimEnd.RETIRE : recordedEnd(planId).orElse(ClaimEnd.RELEASE)) {
            case RETIRE -> landed(planId, lessonIds);
            case RELEASE -> end(lessonIds, write -> lessonId -> store.release(write, lessonId, planId));
            case UNDECIDED -> {
                if (!lessonIds.isEmpty()) {
                    logUndecided(planId);
                }
                yield List.of();
            }
        };
    }

    private void logUndecided(String planId) {
        if (logged.add(planId)) {
            LOGGER.warn(CoreLogMessages.WARN.LESSON_CLAIMS_UNDECIDED, planId);
        }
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
     * because nothing says what it did, and so does one whose record does not say whether its files were written; the
     * second is logged, once for a plan.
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
            var end = readableEnd(planId);
            if (end.filter(ClaimEnd.UNDECIDED::equals).isPresent()) {
                logUndecided(planId);
                return Optional.empty();
            }
            return end.isEmpty() ? Optional.empty()
                    : reconcileUnderLock(transaction, auditSink, lessonId, planId, end.get());
        }
    }

    private Optional<Reconciliation> reconcileUnderLock(LockTransaction transaction, AuditSink auditSink,
            LessonId lessonId, String planId, ClaimEnd end) {
        transaction.acquire(lessons.lockKey());
        var write = ScopeTransaction.open(transaction, lessons, auditSink, clock);
        var ended = end == ClaimEnd.RETIRE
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
    private Optional<ClaimEnd> readableEnd(String planId) {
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
     * @return what the end does to the claims; empty for a plan that has not ended or whose record cannot be read
     * @throws StoreRefusal         if its status or its tombstone is unreadable
     * @throws UncheckedIOException if the one or the other cannot be read
     */
    private Optional<ClaimEnd> recordedEnd(String planId) {
        return switch (new PlanLocation(new ProjectStore(base, projectId)).locate(planId)) {
            case PlanLocation.Live(Path directory) -> statusEnd(directory);
            case PlanLocation.Archived(Path directory) -> statusEnd(directory);
            case PlanLocation.Deleted(Path tombstone) -> tombstoneEnd(tombstone);
            case PlanLocation.Absent _, PlanLocation.EpicLive _, PlanLocation.EpicArchived _,
                PlanLocation.EpicDeleted _ -> Optional.of(ClaimEnd.RELEASE);
            case PlanLocation.Unreadable _, PlanLocation.Fault _, PlanLocation.EpicUnreadable _ -> Optional.empty();
        };
    }

    /**
     * Whether the status of an ended plan says more about its lessons than its outcome does. The tombstone the cleanup
     * leaves names the outcome alone, so with it the lessons of such a plan would be released.
     *
     * @param status the status of an ended plan
     * @return whether the status records a landing its outcome does not name, or leaves open whether the plan's files
     *         were written
     */
    public static boolean saysMoreThanItsOutcome(WorkflowStatus status) {
        return status.outcome() != PlanOutcome.MERGED && claimEnd(status) != ClaimEnd.RELEASE;
    }

    private static Optional<ClaimEnd> statusEnd(Path directory) {
        var file = directory.resolve(STATUS);
        return StoreSnapshot.read(file).content().map(document -> WorkflowStatusCodec.read(file, document))
                .filter(PlanArchive::isEnded).map(LessonClaimEnd::claimEnd);
    }

    /** What an ended status does to the claims: its merge first, then the write of the files, then its outcome. */
    private static ClaimEnd claimEnd(WorkflowStatus status) {
        if (status.outcome() == PlanOutcome.MERGED
                || MERGE_OUTCOME_MERGED.equals(status.retained().get(MERGE_OUTCOME))) {
            return ClaimEnd.RETIRE;
        }
        var step = status.steps().get(LAND_FILES_STEP);
        // Without the step the plan had another landing or never reached this one, and a skipped step wrote nothing
        if (step == null || step.outcome() == StepRecord.Outcome.SKIPPED
                || hasGap(status, GapRecord.Cause.FILES_NOT_APPLICABLE)) {
            return ClaimEnd.RELEASE;
        }
        var done = step.outcome() == StepRecord.Outcome.DONE;
        if (done && Boolean.TRUE.equals(step.workPerformed())) {
            return ClaimEnd.RETIRE;
        }
        var pullRequest = !WITHOUT_PULL_REQUEST.contains(status.retained().getOrDefault(MERGE_OUTCOME, "null"));
        return pullRequest || done && Boolean.FALSE.equals(step.workPerformed()) ? ClaimEnd.RELEASE
                : ClaimEnd.UNDECIDED;
    }

    private static boolean hasGap(WorkflowStatus status, GapRecord.Cause cause) {
        return status.gaps().stream().anyMatch(gap -> gap.cause() == cause);
    }

    private static Optional<ClaimEnd> tombstoneEnd(Path tombstone) {
        return StoreSnapshot.read(tombstone).content()
                .map(document -> ArchiveTombstone.read(tombstone, document).outcome()).flatMap(PlanOutcome::of)
                .map(outcome -> outcome == PlanOutcome.MERGED ? ClaimEnd.RETIRE : ClaimEnd.RELEASE);
    }
}
