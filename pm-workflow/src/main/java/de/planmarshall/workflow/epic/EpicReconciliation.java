/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.epic;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LandingRecord;
import de.planmarshall.core.store.LandingStore;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.finalize.PullRequestObservation;

/**
 * The reconciliation pass {@code epic.next-work} runs before it starts anything (Model Work § Epic Workflow, <i>Next
 * work</i>; § Server-Derived Landing Facts, <i>Shipped-Without-Landing Reconciliation</i>).
 * <p>
 * One pass does three things under the epic lock, in this order:
 * <ol>
 * <li>a live row whose plan ended with an outcome the caller names takes the status of the one outcome table,
 * {@link EpicPlanFollow#statusFor(PlanOutcome)}; this class holds no table of its own;</li>
 * <li>every {@code handed_back} row the caller observed is settled from that one observation: a pull request merged
 * with the head of the plan's last recorded push makes the row {@code merged} and retires the plan's lesson
 * {@code applied}; merged with another head, closed, or no pull request at all makes it {@code abandoned} and leaves
 * the lesson as it is; an open pull request, and an observation that could not be made, leave the row
 * {@code handed_back};</li>
 * <li>every row in {@code terminal.shipped} without a landing record is listed as {@code unlanded_shipped} and its
 * landing facts are derived through the caller's {@link LandingFacts} and appended to the landing store.</li>
 * </ol>
 * A row made {@code merged} in step 2 is a shipped row without a landing record in step 3, so one pass settles row,
 * landing facts and lesson.
 * <p>
 * The pass is resumable per crash window (R14): the lesson is retired before the row is written, and the row is the
 * record that drives the repetition. A crash after the retirement leaves the row {@code handed_back}, and the next
 * pass retires nothing twice: a lesson that is retired already is not written again. A crash after the row leaves a
 * shipped row without a landing record, which step 3 of the next pass derives. A landing record is appended only for a plan the store holds none of, and only when it names that plan.
 * <p>
 * The lesson is retired while it is unclaimed or still claimed by the plan; a lesson another plan claimed since, and
 * one that is retired already, is not written.
 * <p>
 * The pass writes a queue row and never an inbox record. For a row it made {@code cancelled}, {@code abandoned} or
 * {@code handed_back}, the caller calls {@link EpicEndedPlanReaction#endedWithoutLanding} for the plans
 * {@link EpicEndedPlanReaction#endsOwedAReaction()} names,
 * as it does for an end that reached the inbox. A pass that ends by an exception of a store has written what it wrote
 * before: the caller treats it as possibly reconciled and commits the ledger.
 *
 * @since 0.1
 */
public final class EpicReconciliation {

    /**
     * The derivation of a plan's landing facts from its archived stores and the git history, which the caller
     * supplies.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface LandingFacts {

        /**
         * @param planId the plan of a shipped row
         * @return the landing record of the plan; empty while the facts cannot be derived
         */
        Optional<LandingRecord> derive(String planId);
    }

    /**
     * What the caller observed of one {@code handed_back} row.
     *
     * @param observation    the observation of the plan's pull request; {@code null} when the plan has none
     *                       ({@code merge_outcome} {@code local_only} or {@code no_pr})
     * @param lastPushedHead the head commit of the plan's last recorded push ({@code branch_pushed_at});
     *                       {@code null} when the plan recorded none
     * @param lessonId       the lesson the plan was started from; {@code null} when it has none
     * @since 0.1
     */
    public record HandedBack(@Nullable PullRequestObservation observation, @Nullable String lastPushedHead,
    @Nullable LessonId lessonId) {

        /**
         * @return the facts of a plan without a pull request, which settle the row {@code abandoned}
         */
        public static HandedBack withoutPullRequest() {
            return new HandedBack(null, null, null);
        }
    }

    /**
     * The inputs of one pass.
     *
     * @param landingFacts  the derivation of a shipped plan's landing facts
     * @param handedBack    what the caller observed of the {@code handed_back} rows, by plan id; a row without an
     *                      entry is left as it is
     * @param endedOutcomes the outcome of every plan that ended and whose row may not have followed, by plan id
     * @param at            the instant of the pass
     * @since 0.1
     */
    @Builder
    public record Pass(LandingFacts landingFacts, Map<String, HandedBack> handedBack,
    Map<String, PlanOutcome> endedOutcomes, Instant at) {

        /** Validates the components and copies the maps. */
        public Pass {
            Objects.requireNonNull(landingFacts, "landingFacts");
            handedBack = Map.copyOf(Objects.requireNonNull(handedBack, "handedBack"));
            endedOutcomes = Map.copyOf(Objects.requireNonNull(endedOutcomes, "endedOutcomes"));
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * What one pass found and wrote.
     *
     * @param unlandedShipped the shipped rows the pass found without a landing record, in row order; the count is
     *                        always stated, zero included
     * @param rowsWritten     the rows whose status the pass wrote, in the order of the writes
     * @param landingsWritten the plans whose landing record the pass appended
     * @since 0.1
     */
    public record Result(List<String> unlandedShipped, List<String> rowsWritten, List<String> landingsWritten) {

        /** Copies the lists. */
        public Result {
            unlandedShipped = List.copyOf(Objects.requireNonNull(unlandedShipped, "unlandedShipped"));
            rowsWritten = List.copyOf(Objects.requireNonNull(rowsWritten, "rowsWritten"));
            landingsWritten = List.copyOf(Objects.requireNonNull(landingsWritten, "landingsWritten"));
        }

        /**
         * @return whether the pass wrote a queue row or a landing fact, the predicate of the outcome
         *         {@code reconciled} of {@code epic.next-work}
         */
        public boolean reconciled() {
            return !rowsWritten.isEmpty() || !landingsWritten.isEmpty();
        }

        /**
         * @return the shipped rows that are still without a landing record after the pass
         */
        public List<String> stillUnlanded() {
            return unlandedShipped.stream().filter(planId -> !landingsWritten.contains(planId)).toList();
        }
    }

    private final EpicQueueStore queue;
    private final LandingStore landings;
    private final LockKey epicLock;
    private final LessonStore lessons;
    private final JournalScope lessonScope;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * @param ledgerDirectory the epic's ledger directory
     * @param epicScope       the epic's machine scope, {@link JournalScope#epic}
     * @param lessonScope     the scope of the project's lesson store, {@link JournalScope#lessons}
     * @param lockManager     the lock manager of the runtime
     * @param auditSink       where the audit records of the lesson transaction and of a landing append are handed over
     * @param clock           the clock of the lesson transaction
     */
    public EpicReconciliation(Path ledgerDirectory, JournalScope epicScope, JournalScope lessonScope,
            LockManager lockManager, AuditSink auditSink, Clock clock) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicScope, "epicScope");
        this.lessonScope = Objects.requireNonNull(lessonScope, "lessonScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.epicLock = epicScope.lockKey();
        this.queue = new EpicQueueStore(ledgerDirectory, epicLock, lockManager);
        this.landings = new LandingStore(ledgerDirectory, epicLock, lockManager);
        this.lessons = new LessonStore(lessonScope);
    }

    /**
     * Names the shipped rows without a landing record, the {@code unlanded_shipped} of every epic representation. A
     * shipped row is never read as landed without a readable landing record of its plan.
     *
     * @param rows    the epic's queue rows
     * @param listing the listing of the landing store
     * @return the plan ids of the rows in {@code terminal.shipped} without a landing record, in row order
     */
    public static List<String> unlandedShipped(List<EpicQueueRow> rows, LandingStore.Listing listing) {
        Objects.requireNonNull(rows, "rows");
        Objects.requireNonNull(listing, "listing");
        Set<String> landed = new LinkedHashSet<>();
        for (var landing : listing.records()) {
            landed.add(landing.planId());
        }
        return rows.stream()
                .filter(row -> row.status().partition() == EpicQueueRow.Partition.TERMINAL_SHIPPED)
                .map(EpicQueueRow::planId)
                .filter(planId -> !landed.contains(planId))
                .toList();
    }

    /**
     * Runs one pass.
     *
     * @param pass the inputs of the pass
     * @return what the pass found and wrote; a landing record the derivation answered for another plan is not
     *         appended, and its row stays in {@link Result#stillUnlanded()}
     */
    public Result run(Pass pass) {
        Objects.requireNonNull(pass, "pass");
        var rowsWritten = new ArrayList<String>();
        var landingsWritten = new ArrayList<String>();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            followEndedOutcomes(pass, rowsWritten);
            settleHandedBack(transaction, pass, rowsWritten);
            var listing = landings.list();
            var unlanded = unlandedShipped(queue.list().rows(), listing);
            if (listing.unreadable().isEmpty()) {
                for (var planId : unlanded) {
                    deriveLanding(pass, planId, landingsWritten);
                }
            }
            return new Result(unlanded, rowsWritten, landingsWritten);
        }
    }

    private void followEndedOutcomes(Pass pass, List<String> rowsWritten) {
        for (var row : queue.list().rows()) {
            var outcome = pass.endedOutcomes().get(row.planId());
            if (outcome == null || row.status().partition() != EpicQueueRow.Partition.LIVE) {
                continue;
            }
            var status = EpicPlanFollow.statusFor(outcome);
            if (status.isPresent() && status.get() != row.status()) {
                queue.replace(row.withStatus(status.get(), pass.at()));
                rowsWritten.add(row.planId());
            }
        }
    }

    private void settleHandedBack(LockTransaction transaction, Pass pass, List<String> rowsWritten) {
        for (var row : queue.list().rows()) {
            var facts = pass.handedBack().get(row.planId());
            if (row.status() == EpicQueueRow.Status.HANDED_BACK && facts != null
                    && settle(transaction, row, facts, pass.at())) {
                rowsWritten.add(row.planId());
            }
        }
    }

    private boolean settle(LockTransaction transaction, EpicQueueRow row, HandedBack facts, Instant at) {
        var settled = settlement(facts);
        if (settled.isEmpty()) {
            return false;
        }
        if (settled.get() == PlanOutcome.MERGED) {
            retireLessons(transaction, row.planId(), facts.lessonId(), at);
        }
        queue.replace(row.withStatus(EpicPlanFollow.statusFor(settled.get()).orElseThrow(), at));
        return true;
    }

    /**
     * @return the outcome the observation settles the row with; empty while the pull request is open or could not be
     *         observed
     */
    private static Optional<PlanOutcome> settlement(HandedBack facts) {
        var observation = facts.observation();
        if (observation == null) {
            return Optional.of(PlanOutcome.ABANDONED);
        }
        return switch (observation.state()) {
            case OPEN, UNAVAILABLE -> Optional.empty();
            case CLOSED -> Optional.of(PlanOutcome.ABANDONED);
            case MERGED -> Optional.of(mergedAtLastPush(observation, facts.lastPushedHead())
                    ? PlanOutcome.MERGED
                    : PlanOutcome.ABANDONED);
        };
    }

    private static boolean mergedAtLastPush(PullRequestObservation observation, @Nullable String lastPushedHead) {
        var mergedHead = observation.mergedHeadSha() != null ? observation.mergedHeadSha() : observation.headSha();
        return lastPushedHead != null && lastPushedHead.equals(mergedHead);
    }

    private void retireLessons(LockTransaction transaction, String planId, @Nullable LessonId started, Instant at) {
        Set<LessonId> targets = new LinkedHashSet<>();
        if (started != null) {
            targets.add(started);
        }
        for (var claimed : lessons.claimedBy(planId)) {
            targets.add(claimed.lessonId());
        }
        if (targets.isEmpty()) {
            return;
        }
        transaction.acquire(lessonScope.lockKey());
        var retirable = targets.stream().filter(lessonId -> retirable(lessonId, planId)).toList();
        if (retirable.isEmpty()) {
            return;
        }
        var lessonTransaction = ScopeTransaction.open(transaction, lessonScope, auditSink, clock);
        for (var lessonId : retirable) {
            lessons.endClaimApplied(lessonTransaction, lessonId, planId, at);
        }
        lessonTransaction.commit();
    }

    /**
     * Read under the lesson store's lock: an active lesson that is unclaimed or claimed by the plan. A lesson that is
     * retired already, claimed by another plan or unreadable is left to the store as it is.
     */
    private boolean retirable(LessonId lessonId, String planId) {
        if (!(lessons.get(lessonId) instanceof LessonResolution.Found found)) {
            return false;
        }
        var frontMatter = found.lesson().frontMatter();
        var claim = frontMatter.claim();
        return frontMatter.status() == LessonFrontMatter.Status.ACTIVE
                && (claim == null || planId.equals(claim.planId()));
    }

    private void deriveLanding(Pass pass, String planId, List<String> landingsWritten) {
        var derived = pass.landingFacts().derive(planId);
        if (derived.isEmpty()) {
            return;
        }
        var landing = derived.get();
        if (planId.equals(landing.planId())) {
            landings.append(auditSink, landing);
            landingsWritten.add(planId);
        }
    }
}
