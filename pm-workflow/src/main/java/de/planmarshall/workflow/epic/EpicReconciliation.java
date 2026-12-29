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

import java.io.UncheckedIOException;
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
import java.util.stream.Collectors;
import java.util.stream.Stream;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.EpicInbox;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LandingEnvelopeCodec;
import de.planmarshall.core.store.LandingRecord;
import de.planmarshall.core.store.LandingStore;
import de.planmarshall.core.store.LessonFrontMatter;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MessageEvent;
import de.planmarshall.core.store.MessageLog;
import de.planmarshall.core.store.PlanOutcome;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.workflow.finalize.PullRequestObservation;

/**
 * The reconciliation pass {@code epic.next-work} runs before it starts anything (Model Work § Epic Workflow, <i>Next
 * work</i>; § Server-Derived Landing Facts, <i>Shipped-Without-Landing Reconciliation</i>).
 * <p>
 * One pass does these things under the epic lock, in this order:
 * <ol>
 * <li>a live row whose plan ended with an outcome the caller names takes the status of the one outcome table,
 * {@link EpicPlanFollow#statusFor(PlanOutcome)}; this class holds no table of its own. The {@code cancelled} or
 * {@code abandoned} record of such a plan that the inbox lacks is appended once: the act that ended the plan tells the
 * epic after its commit, and a process that ended in between told it nothing;</li>
 * <li>a started row takes the status of its plan's activity. The record of a pause, a start or a change of settings that
 * was lost is not made up;</li>
 * <li>every {@code handed_back} row the caller observed is settled from that one observation: a pull request merged
 * with the head of the plan's last recorded push makes the row {@code merged} and retires the plan's lesson
 * {@code applied}; merged with another head, closed, or no pull request at all makes it {@code abandoned} and leaves
 * the lesson as it is; an open pull request, and an observation that could not be made, leave the row
 * {@code handed_back};</li>
 * <li>a started row gains the {@code prerequisite} follow-up it waits for where the staging of that follow-up stopped
 * before the edge ({@link FollowUpEdges}); an edge that would close a cycle is named instead;</li>
 * <li>the hold {@value EpicEndedPlanReaction#PREREQUISITE_ENDED} of a row that relies on no plan that ended without
 * landing any more is lifted;</li>
 * <li>every row in {@code terminal.shipped} without a landing record is listed as {@code unlanded_shipped} and its
 * landing facts are derived through the caller's {@link LandingFacts} and appended to the landing store.</li>
 * </ol>
 * A row made {@code merged} by the settlement is a shipped row without a landing record for the derivation, so one
 * pass settles row, landing facts and lesson.
 * <p>
 * Last, the merge of a plan whose one landing says {@code handed_back} is annotated on its landing message. One fault
 * ends none of these steps for the other rows: a damaged lesson, a failing derivation, an inbox with an unreadable line
 * and one that cannot be read at all are named in the {@link Result}.
 * <p>
 * The pass is resumable per crash window (R14): the lesson is retired before the row is written, and the row is the
 * record that drives the repetition. A crash after the retirement leaves the row {@code handed_back}, and the next
 * pass retires nothing twice: a lesson that is retired already is not written again. A crash after the row leaves a
 * shipped row without a landing record, which the next pass derives. A landing record is appended only for a plan the store holds none of,
 * and only when it names that plan.
 * <p>
 * The lesson is retired while it is unclaimed or still claimed by the plan; a lesson another plan claimed since, and
 * one that is retired already, is not written.
 * <p>
 * The pass runs no reaction. For a row it made {@code cancelled}, {@code abandoned} or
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
         * Derives the record under the epic's lock, which the pass holds: a derivation may take a lock whose level
         * stands behind {@link de.planmarshall.core.store.LockLevel#EPIC} in that order, and never the lock of a plan or
         * of the workspace, so it reads an archived plan without its lock. The pass holds no other lock by then. A
         * derivation that fails with one of the
         * exceptions named here leaves its row unlanded and named in {@link Result#failures()}, and the pass goes on.
         *
         * @param planId the plan of a shipped row
         * @return the landing record of the plan; empty while the facts cannot be derived
         * @throws StoreRefusal             if a store of the plan is absent or unreadable
         * @throws UncheckedIOException     if a file cannot be read
         * @throws IllegalStateException    if the stores of the plan contradict each other
         * @throws IllegalArgumentException if a stored value is out of its bound
         */
        Optional<LandingRecord> derive(String planId);
    }

    /**
     * The facts of a merge the plan did not see, which the ledger records behind the plan's landing.
     *
     * @param pullRequest the number of the merged pull request
     * @param mergeCommit the commit the merge made on the base branch
     * @since 0.1
     */
    public record MergeFacts(int pullRequest, String mergeCommit) {

        /** @throws NullPointerException if the commit is {@code null} */
        public MergeFacts {
            Objects.requireNonNull(mergeCommit, "mergeCommit");
        }
    }

    /**
     * What the caller observed of one {@code handed_back} row, or of the {@code merged} row of a plan
     * {@link Result#mergeFactsOwed()} names.
     *
     * @param observation    the observation of the plan's pull request; {@code null} when the plan has none
     *                       ({@code merge_outcome} {@code local_only} or {@code no_pr})
     * @param lastPushedHead the head commit of the plan's last recorded push ({@code branch_pushed_at});
     *                       {@code null} when the plan recorded none, which leaves the facts of a merge owed
     * @param lessonId       the lesson the plan was started from; {@code null} when it has none
     * @param merge          the facts of the merge; {@code null} while the pull request is not merged or the facts are
     *                       not known, which leaves them owed
     * @since 0.1
     */
    @Builder
    public record HandedBack(@Nullable PullRequestObservation observation, @Nullable String lastPushedHead,
    @Nullable LessonId lessonId, @Nullable MergeFacts merge) {

        /**
         * @return the facts of a plan without a pull request, which settle the row {@code abandoned}
         */
        public static HandedBack withoutPullRequest() {
            return new HandedBack(null, null, null, null);
        }
    }

    /**
     * The end of a plan of this epic, as the plan's archive records it.
     *
     * @param outcome  the plan's outcome
     * @param reason   the reason of the end; empty when the end needed none
     * @param channel  the channel of the act that ended the plan
     * @param deviceId the paired device of the act; {@code null} when it had none
     * @since 0.1
     */
    @Builder
    public record EndedPlan(PlanOutcome outcome, String reason, String channel, @Nullable String deviceId) {

        /** @throws NullPointerException if a required component is {@code null} */
        public EndedPlan {
            Objects.requireNonNull(outcome, "outcome");
            Objects.requireNonNull(reason, "reason");
            Objects.requireNonNull(channel, "channel");
        }
    }

    /**
     * The inputs of one pass.
     *
     * @param landingFacts  the derivation of a shipped plan's landing facts
     * @param handedBack    what the caller observed of the {@code handed_back} rows, by plan id; a row without an
     *                      entry is left as it is
     * @param endedPlans   the end of every orchestrated plan whose row or whose inbox record may not have followed,
     *                      by plan id
     * @param activities   the activity of every plan that has not ended, by plan id. The caller reads it before the
     *                      pass takes the epic's lock, so an act in between makes it older than the row; the row then
     *                      shows the earlier activity until the next pass
     * @param at            the instant of the pass
     * @param startCheck    whether the start of a row held for a refused start is still refused
     *                      ({@link RefusedStartHolds}); {@code null} when the caller asked nothing, and every such hold
     *                      then stands
     * @since 0.1
     */
    @Builder
    public record Pass(LandingFacts landingFacts, Map<String, HandedBack> handedBack,
    Map<String, EndedPlan> endedPlans, Map<String, WorkflowStatus.Activity> activities, Instant at,
    RefusedStartHolds.@Nullable StartCheck startCheck) {

        /** Validates the components and copies the maps. */
        public Pass {
            Objects.requireNonNull(landingFacts, "landingFacts");
            handedBack = Map.copyOf(Objects.requireNonNull(handedBack, "handedBack"));
            endedPlans = Map.copyOf(Objects.requireNonNull(endedPlans, "endedPlans"));
            activities = Map.copyOf(Objects.requireNonNull(activities, "activities"));
            Objects.requireNonNull(at, "at");
        }
    }

    /**
     * A lesson the pass could not retire, because it differs from its digest or cannot be read. It stays as it is.
     *
     * @param planId the merged plan whose lesson it is
     * @param lesson the lesson with its state
     * @since 0.1
     */
    public record LessonLeft(String planId, LessonResolution.Unavailable lesson) {

        /** @throws NullPointerException if a component is {@code null} */
        public LessonLeft {
            Objects.requireNonNull(planId, PLAN_ID);
            Objects.requireNonNull(lesson, "lesson");
        }
    }

    /**
     * A step of the pass that failed for one row. The steps on the other rows ran, and so did the other steps on this
     * one: a row whose end could not be told still has the status of that end. The next pass tries the step again.
     *
     * @param planId the plan of the row
     * @param reason what failed
     * @since 0.1
     */
    public record Failure(String planId, String reason) {

        /** @throws NullPointerException if a component is {@code null} */
        public Failure {
            Objects.requireNonNull(planId, PLAN_ID);
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * What one pass found and wrote. A list the builder is not given is empty.
     *
     * @param unlandedShipped the shipped rows the pass found without a landing record, in row order; the count is
     *                        always stated, zero included
     * @param rowsWritten     the rows whose status the pass wrote, in the order of the writes
     * @param edgesCompleted  the started rows the pass gave the {@code prerequisite} follow-up they wait for
     * @param landingsWritten the plans whose landing record the pass appended
     * @param holdsLifted     the rows whose hold the pass lifted: {@code prerequisite_ended} first, then the holds
     *                        of a refused start ({@link RefusedStartHolds})
     * @param holdsRestated   the rows still held for a refused start whose hold the pass wrote again, because the start
     *                        is refused for another reason by now
     * @param endsTold        the ended plans whose missing inbox record the pass appended
     * @param mergesAnnotated the plans whose landing message the pass annotated with the facts of the later merge
     * @param mergeFactsOwed  the merged plans whose landing says {@code handed_back} and has no landing message with
     *                        these facts after the pass; the caller hands in their {@link HandedBack} again. While
     *                        the inbox cannot be read, each merged plan whose landing says {@code handed_back}
     * @param lessonsLeft     the lessons of merged plans the pass left as they are: the one a plan was started from, and
     *                        one found claimed by it. The claim of a lesson damaged before the pass is not trusted, so
     *                        that lesson is named only where the plan was started from it
     * @param failures        the steps that failed, each with the plan of its row
     * @since 0.1
     */
    @Builder
    public record Result(List<String> unlandedShipped, List<String> rowsWritten, List<String> edgesCompleted,
    List<String> landingsWritten, List<String> holdsLifted, List<String> holdsRestated, List<String> endsTold,
    List<String> mergesAnnotated,
    List<String> mergeFactsOwed, List<LessonLeft> lessonsLeft, List<Failure> failures) {

        /** Copies the lists; one that is not given is empty. */
        public Result {
            unlandedShipped = copied(unlandedShipped);
            rowsWritten = copied(rowsWritten);
            edgesCompleted = copied(edgesCompleted);
            landingsWritten = copied(landingsWritten);
            holdsLifted = copied(holdsLifted);
            holdsRestated = copied(holdsRestated);
            endsTold = copied(endsTold);
            mergesAnnotated = copied(mergesAnnotated);
            mergeFactsOwed = copied(mergeFactsOwed);
            lessonsLeft = copied(lessonsLeft);
            failures = copied(failures);
        }

        private static <T> List<T> copied(@Nullable List<T> values) {
            return values == null ? List.of() : List.copyOf(values);
        }

        /**
         * @return whether the pass wrote the ledger: a queue row, a landing fact or an inbox record; the predicate of
         *         the outcome {@code reconciled} of {@code epic.next-work}
         */
        public boolean reconciled() {
            return Stream.of(rowsWritten, edgesCompleted, landingsWritten, holdsLifted, holdsRestated, endsTold,
                    mergesAnnotated)
                    .anyMatch(written -> !written.isEmpty());
        }

        /**
         * @return the shipped rows that are still without a landing record after the pass
         */
        public List<String> stillUnlanded() {
            return unlandedShipped.stream().filter(planId -> !landingsWritten.contains(planId)).toList();
        }
    }

    /** Begins the note of the annotation that records a merge behind the landing of a handed-back plan. */
    static final String MERGED_NOTE = "merged after the hand-back:";

    private static final String PLAN_ID = "planId";
    private static final Set<EpicQueueRow.Status> STARTED = Stream.of(WorkflowStatus.Activity.values())
            .map(EpicPlanFollow::statusFor).collect(Collectors.toUnmodifiableSet());

    private final EpicQueueStore queue;
    private final EpicInbox inbox;
    private final String epicId;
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
     * @param auditSink       where the audit records of the lesson transaction and of an append are handed over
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
        this.epicId = Objects.requireNonNull(epicLock.id(), "epicId");
        this.inbox = new EpicInbox(ledgerDirectory, epicLock, lockManager);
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
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var written = new Written();
            followEndedPlans(pass, written);
            followActivities(pass, written);
            settleHandedBack(pass, written);
            completeFollowUpEdges(pass.at(), written);
            var lifted = new ArrayList<>(PrerequisiteHolds.lift(queue, pass.at()));
            var restated = new ArrayList<String>();
            if (pass.startCheck() != null) {
                var rechecked = RefusedStartHolds.recheck(queue, pass.startCheck(), pass.at());
                lifted.addAll(rechecked.lifted());
                restated.addAll(rechecked.restated());
            }
            var listing = landings.list();
            var unlanded = unlandedShipped(queue.list().rows(), listing);
            if (listing.unreadable().isEmpty()) {
                for (var planId : unlanded) {
                    deriveLanding(pass, planId, written);
                }
            }
            annotateMerges(pass, written);
            return Result.builder().unlandedShipped(unlanded).rowsWritten(written.rows)
                    .edgesCompleted(written.edgesCompleted).landingsWritten(written.landings)
                    .holdsLifted(lifted).holdsRestated(restated).endsTold(written.endsTold)
                    .mergesAnnotated(written.mergesAnnotated).mergeFactsOwed(written.mergeFactsOwed)
                    .lessonsLeft(written.lessonsLeft).failures(written.failures).build();
        }
    }

    /** What the steps of one pass wrote and found, collected until its result is built. */
    private static final class Written {

        private final List<String> rows = new ArrayList<>();
        private final List<String> edgesCompleted = new ArrayList<>();
        private final List<String> landings = new ArrayList<>();
        private final List<String> endsTold = new ArrayList<>();
        private final List<String> mergesAnnotated = new ArrayList<>();
        private final List<String> mergeFactsOwed = new ArrayList<>();
        private final List<LessonLeft> lessonsLeft = new ArrayList<>();
        private final List<Failure> failures = new ArrayList<>();
    }

    /** The record is appended before the row is written, as {@link EpicPlanFollow} does it. */
    private void followEndedPlans(Pass pass, Written written) {
        for (var row : queue.list().rows()) {
            var ended = pass.endedPlans().get(row.planId());
            if (ended == null) {
                continue;
            }
            tellEnd(row.planId(), ended, pass.at(), written);
            var status = EpicPlanFollow.statusFor(ended.outcome());
            if (row.status().partition() == EpicQueueRow.Partition.LIVE && status.isPresent()
                    && status.get() != row.status()) {
                queue.replace(row.withStatus(status.get(), pass.at()));
                written.rows.add(row.planId());
            }
        }
    }

    /**
     * Appends the record of the plan's end unless the inbox holds it. While the inbox has an unreadable line and no
     * readable record of the end nothing is appended: that line may be the record.
     */
    private void tellEnd(String planId, EndedPlan ended, Instant at, Written written) {
        var kind = EpicPlanFollow.inboxKindFor(ended.outcome());
        if (kind.isEmpty()) {
            return;
        }
        var read = inboxFold(List.of(planId), written);
        if (read.isEmpty() || lastMessage(read.get(), planId, kind.get()).isPresent()) {
            return;
        }
        if (read.get().state() == MessageLog.LogState.UNREADABLE) {
            written.failures.add(new Failure(planId, "the inbox holds an unreadable line, so the record of the end is "
                    + "neither found nor appended"));
            return;
        }
        try {
            inbox.appendMessage(auditSink, at, new MessageEvent.Sender(MessageEvent.Scope.PLAN, planId), kind.get(),
                    EpicPlanFollow.boundedSummary(ended.reason()),
                    EpicPlanFollow.body(ended.reason(), ended.channel(), ended.deviceId()), null);
            written.endsTold.add(planId);
        } catch (StoreRefusal | UncheckedIOException | IllegalArgumentException e) {
            written.failures.add(new Failure(planId, "the end could not be told: " + e.getMessage()));
        }
    }

    /** @return the fold of the inbox; empty, with a failure named for each plan, while the file cannot be read */
    private Optional<MessageLog.Fold> inboxFold(List<String> planIds, Written written) {
        try {
            return Optional.of(inbox.fold());
        } catch (UncheckedIOException e) {
            for (var planId : planIds) {
                written.failures.add(new Failure(planId, "the inbox could not be read: " + e.getMessage()));
            }
            return Optional.empty();
        }
    }

    private static Optional<MessageLog.Message> lastMessage(MessageLog.Fold fold, String planId,
            MessageEvent.Kind kind) {
        return fold.messages().stream().filter(message -> message.events().stream()
                .anyMatch(event -> event.kind() == kind && event.sender() != null
                        && planId.equals(event.sender().id()))).reduce((_, last) -> last);
    }

    /**
     * Only a started row follows: a staged row whose plan exists is the start transaction's, completed by the startup
     * recovery, and a handed-back one waits for its pull request.
     */
    private void followActivities(Pass pass, Written written) {
        for (var row : queue.list().rows()) {
            var activity = pass.activities().get(row.planId());
            if (activity == null || !STARTED.contains(row.status())) {
                continue;
            }
            var status = EpicPlanFollow.statusFor(activity);
            if (status != row.status()) {
                queue.replace(row.withStatus(status, pass.at()));
                written.rows.add(row.planId());
            }
        }
    }

    private void settleHandedBack(Pass pass, Written written) {
        for (var row : queue.list().rows()) {
            var facts = pass.handedBack().get(row.planId());
            if (row.status() == EpicQueueRow.Status.HANDED_BACK && facts != null) {
                settle(row, facts, pass.at(), written);
            }
        }
    }

    /**
     * Only a source that has started gains the edge here: the prerequisites of a staged row are a re-cut's to change,
     * and a re-cut may have taken the edge away.
     */
    private void completeFollowUpEdges(Instant at, Written written) {
        var rows = queue.list().rows();
        for (var followUp : rows) {
            if (PrerequisiteHolds.hasNotStarted(followUp)) {
                rows.stream().filter(source -> STARTED.contains(source.status())
                        && FollowUpEdges.isMissing(source, followUp)).findFirst()
                        .ifPresent(source -> completeEdge(source, followUp, rows, at, written));
            }
        }
    }

    private void completeEdge(EpicQueueRow source, EpicQueueRow followUp, List<EpicQueueRow> rows, Instant at,
            Written written) {
        if (FollowUpEdges.closesCycle(source, followUp, rows)) {
            written.failures.add(new Failure(followUp.planId(), "the follow-up relies on %s, which waits for it"
                    .formatted(source.planId())));
            return;
        }
        queue.update(source.planId(), stored -> FollowUpEdges.withEdge(stored, followUp, at));
        written.edgesCompleted.add(source.planId());
    }

    private void settle(EpicQueueRow row, HandedBack facts, Instant at, Written written) {
        var settled = settlement(facts);
        if (settled.isEmpty() || settled.get() == PlanOutcome.MERGED
                && !lessonsRetired(row.planId(), facts.lessonId(), at, written)) {
            return;
        }
        queue.replace(row.withStatus(EpicPlanFollow.statusFor(settled.get()).orElseThrow(), at));
        written.rows.add(row.planId());
    }

    /**
     * @return whether every lesson of the plan is retired or left as it is; {@code false} when the lesson store itself
     *         could not be read or written, so the row stays {@code handed_back} for the next pass
     */
    private boolean lessonsRetired(String planId, @Nullable LessonId started, Instant at, Written written) {
        try {
            retireLessons(planId, started, at, written);
            return true;
        } catch (StoreRefusal | UncheckedIOException e) {
            written.failures.add(new Failure(planId, "the lessons could not be retired: " + e.getMessage()));
            return false;
        }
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

    /**
     * Retires the lessons in a lock transaction of their own: the pass holds the lock of the lesson store for this step
     * alone, so the derivations that follow take their locks behind the epic's and behind no other one.
     */
    private void retireLessons(String planId, @Nullable LessonId started, Instant at, Written written) {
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
        try (var lock = lockManager.openTransaction()) {
            lock.acquire(lessonScope.lockKey());
            var transaction = ScopeTransaction.open(lock, lessonScope, auditSink, clock);
            lessons.recover(transaction);
            var retired = false;
            for (var lessonId : targets) {
                retired |= retireLesson(transaction, planId, lessonId, at, written);
            }
            if (retired) {
                transaction.commit();
            }
        }
    }

    /** @return whether the transaction holds the retirement of the lesson; one that is not sound is named instead */
    private boolean retireLesson(ScopeTransaction transaction, String planId, LessonId lessonId, Instant at,
            Written written) {
        var resolution = resolved(transaction, lessonId);
        if (resolution.isPresent() && resolution.get() instanceof LessonResolution.Found found) {
            if (!retirable(found, planId)) {
                return false;
            }
            lessons.endClaimApplied(transaction, lessonId, planId, at);
            return true;
        }
        var state = resolution.map(LessonResolution::state).orElse(LessonResolution.State.PRESENT_UNREADABLE);
        written.lessonsLeft.add(new LessonLeft(planId,
                new LessonResolution.Unavailable(lessonId, LessonResolution.Refusal.of(state), null)));
        return false;
    }

    /**
     * Reads a lesson as the transaction reads it: one that differs from its digest is no {@code Found} here.
     *
     * @return the resolution; empty when the file cannot be read or lies behind a symbolic link
     */
    private Optional<LessonResolution> resolved(ScopeTransaction transaction, LessonId lessonId) {
        try {
            return Optional.of(lessons.get(transaction, lessonId));
        } catch (UncheckedIOException | JournalScope.SymbolicLinkRefusal _) {
            return Optional.empty();
        }
    }

    /**
     * An active lesson that is unclaimed or claimed by the plan. A lesson that is retired already or claimed by another
     * plan is left to the store as it is.
     */
    private static boolean retirable(LessonResolution.Found found, String planId) {
        var frontMatter = found.lesson().frontMatter();
        var claim = frontMatter.claim();
        return frontMatter.status() == LessonFrontMatter.Status.ACTIVE
                && (claim == null || planId.equals(claim.planId()));
    }

    private void deriveLanding(Pass pass, String planId, Written written) {
        try {
            var derived = pass.landingFacts().derive(planId);
            if (derived.isPresent() && planId.equals(derived.get().planId())) {
                landings.append(auditSink, derived.get());
                written.landings.add(planId);
            }
        } catch (StoreRefusal | UncheckedIOException | IllegalStateException | IllegalArgumentException e) {
            written.failures.add(new Failure(planId, "the landing facts could not be derived: " + e.getMessage()));
        }
    }

    /**
     * Records the merge of a plan whose one landing says {@code handed_back}: the landing stays as it is, and the facts
     * of the merge become an {@code annotation} of the plan's landing message, once. An annotation corrects a processed
     * message, so the facts stay owed while the inbox holds no landing message of the plan, while the epic has not
     * processed it, and while the caller handed in no merge or no pushed head. An unreadable line of the inbox may be the
     * annotation, so nothing is appended beside one, and while the inbox cannot be read all of these facts stay owed.
     */
    private void annotateMerges(Pass pass, Written written) {
        var handedBack = landings.list().records().stream()
                .filter(landing -> LandingEnvelopeCodec.outcome(landing.envelope())
                        .filter(PlanOutcome.HANDED_BACK.wireName()::equals).isPresent())
                .map(LandingRecord::planId).collect(Collectors.toSet());
        var merged = queue.list().rows().stream().filter(row -> row.status() == EpicQueueRow.Status.MERGED)
                .map(EpicQueueRow::planId).filter(handedBack::contains).toList();
        if (merged.isEmpty()) {
            return;
        }
        var read = inboxFold(merged, written);
        if (read.isEmpty()) {
            written.mergeFactsOwed.addAll(merged);
            return;
        }
        var fold = read.get();
        for (var planId : merged) {
            var message = lastMessage(fold, planId, MessageEvent.Kind.LANDING_NOTIFICATION);
            if (message.isPresent() && message.get().events().stream().anyMatch(EpicReconciliation::recordsAMerge)) {
                continue;
            }
            if (fold.state() != MessageLog.LogState.UNREADABLE && message.isPresent()
                    && annotated(message.get(), planId, pass, written)) {
                written.mergesAnnotated.add(planId);
            } else {
                written.mergeFactsOwed.add(planId);
            }
        }
    }

    private static boolean recordsAMerge(MessageEvent event) {
        return event.event() == MessageEvent.Event.ANNOTATION && event.note() != null
                && event.note().startsWith(MERGED_NOTE);
    }

    /** @return whether the annotation is appended; {@code false} while a fact is missing, and when the append failed */
    private boolean annotated(MessageLog.Message message, String planId, Pass pass, Written written) {
        var facts = pass.handedBack().get(planId);
        if (facts == null || message.state() != MessageLog.MessageState.PROCESSED) {
            return false;
        }
        var merge = facts.merge();
        var head = facts.lastPushedHead();
        if (merge == null || head == null) {
            return false;
        }
        try {
            inbox.appendTransition(auditSink, MessageEvent.builder().formatVersion(MessageEvent.FORMAT_VERSION)
                    .event(MessageEvent.Event.ANNOTATION).messageId(message.messageId()).at(pass.at()).by(epicId)
                    .note("%s pull_request=%d merge_commit=%s head=%s".formatted(MERGED_NOTE, merge.pullRequest(),
                            merge.mergeCommit(), head)).build());
            return true;
        } catch (StoreRefusal | UncheckedIOException | IllegalArgumentException e) {
            written.failures.add(new Failure(planId, "the merge could not be annotated: " + e.getMessage()));
            return false;
        }
    }
}
