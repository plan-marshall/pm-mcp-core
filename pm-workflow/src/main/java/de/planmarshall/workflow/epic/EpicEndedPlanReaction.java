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
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EpicLinkage;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.store.FollowUpRecord;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LandingRecord;
import de.planmarshall.core.store.LandingStore;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.MessageLog;
import de.planmarshall.core.store.ReferencesRecord.UnplannedChange;

/**
 * The reaction of an epic on a plan of its own that ended (Model Work § An Epic Runs by Itself, <i>An ended plan</i>).
 * It runs on every end that reaches the epic's inbox and never reads the epic's automatic mode: what it does is the
 * same with {@code auto_start} on and off.
 * <p>
 * For a landed plan, {@link #landed} records the landing and answers the facts the landing analysis judges on: the
 * landing's unplanned changes and, among them, those that lie in the declared surface of another non-terminal row that
 * is not ordered with the plan (§ Staging-Time Surface Disjointness, item 5). A proposal the analysis returns goes
 * through {@link #proposal}: {@link RecutEvaluation} applies one that only re-orders or amends staged rows, and one
 * that adds, drops or re-scopes a plan is saved as the epic's decomposition draft, where it waits for the review.
 * <p>
 * For a plan that ended without landing, {@link #endedWithoutLanding} holds every row that has not started and relies on
 * it, directly or through other such rows, with the reason {@value #PREREQUISITE_ENDED}. It writes no inbox transition: the
 * record stays {@code pending} for the {@code coordinate} task, which raises the operator's decision. The hold stands
 * exactly as long as its reason: the engine lifts it in the write after which the row relies on no such plan any more,
 * the merge of a handed-back plan or a re-cut that takes the edge away ({@link PrerequisiteHolds}).
 * {@link #endsOwedAReaction} names, from the queue alone, the ended plans such an unheld row still relies on.
 * <p>
 * {@link #stageFollowUp} stages the follow-up of a re-plan as one row of the epic, under the epic lock and the staging
 * check; a follow-up that fails a check stays a recorded proposal and is answered as one, never written.
 * <p>
 * A plan whose epic linkage is not {@code orchestrated} writes nothing here: a detached plan's epic has ended, and
 * every method answers without a write for it.
 *
 * @since 0.1
 */
public final class EpicEndedPlanReaction {

    /** The hold reason of a row that relies on a plan that ended without landing. */
    public static final String PREREQUISITE_ENDED = "prerequisite_ended";

    /** A follow-up for a plan whose epic linkage is not {@code orchestrated}. */
    public static final String NOT_ORCHESTRATED = "not_orchestrated";

    /** A follow-up whose source plan has no row in the epic. */
    public static final String SOURCE_ROW_UNKNOWN = "source_row_unknown";

    /** A follow-up for which no declared surface could be derived from its moved deliverables. */
    public static final String SURFACE_MISSING = "surface_missing";

    /** A follow-up whose plan id another row of the epic already has. */
    public static final String PLAN_ID_IN_USE = "plan_id_in_use";

    /** A follow-up whose plan id makes the ordinal {@code PLAN-<plan_id>} longer than a row admits. */
    public static final String ORDINAL_TOO_LONG = "ordinal_too_long";

    /** A follow-up whose plan id is no section anchor, or whose anchor a section of the specification already has. */
    public static final String SECTION_IN_USE = "section_in_use";

    /** A staged {@code prerequisite} follow-up that relies on its source by now, so the edge would close a cycle. */
    public static final String PREREQUISITE_CYCLE = DecompositionChecks.PREREQUISITE_CYCLE;

    /** A follow-up whose section holds an unreadable claim section. */
    public static final String CLAIM_SECTION_UNREADABLE = DecompositionChecks.CLAIM_SECTION_UNREADABLE;

    private static final String ORDINAL_PREFIX = "PLAN-";
    private static final String REQUEST_ARGUMENT = "request";
    private static final String PLAN_ID_ARGUMENT = "planId";
    private static final String LINKAGE_ARGUMENT = "linkage";

    private final Path specFile;
    private final String epicId;
    private final LockKey epicLock;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final EpicQueueStore queue;
    private final LandingStore landings;
    private final RecutEvaluation recut;
    private final DecompositionDraftStore drafts;

    /**
     * @param ledgerDirectory the epic's ledger directory
     * @param epicScope       the epic's machine scope, {@link JournalScope#epic}
     * @param lockManager     the lock manager of the runtime
     * @param auditSink       where the audit record of a landing append is handed over
     * @param recut           the return evaluation a proposal of the landing analysis goes through
     * @param drafts          the epic's decomposition draft store, where a proposal waits for the review
     */
    public EpicEndedPlanReaction(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager,
            AuditSink auditSink, RecutEvaluation recut, DecompositionDraftStore drafts) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicScope, "epicScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.recut = Objects.requireNonNull(recut, "recut");
        this.drafts = Objects.requireNonNull(drafts, "drafts");
        this.epicLock = epicScope.lockKey();
        this.epicId = Objects.requireNonNull(epicLock.id(), "epicId");
        this.queue = new EpicQueueStore(ledgerDirectory, epicLock, lockManager);
        this.landings = new LandingStore(ledgerDirectory, epicLock, lockManager);
        this.specFile = ledgerDirectory.resolve("spec.md");
    }

    // ---------------------------------------------------------------- a landed plan

    /**
     * The landing of one plan as it reaches the epic.
     *
     * @param linkage          the plan's epic linkage
     * @param landing          the landing record of the plan
     * @param unplannedChanges the unplanned changes of the landing, with their provenance
     * @param view             the workspace the other rows' declared surfaces resolve against
     * @since 0.1
     */
    @Builder
    public record Landed(EpicLinkage.State linkage, LandingRecord landing, List<UnplannedChange> unplannedChanges,
    WorkspaceView view) {

        /** Validates the components and copies the list. */
        public Landed {
            Objects.requireNonNull(linkage, LINKAGE_ARGUMENT);
            Objects.requireNonNull(landing, "landing");
            unplannedChanges = List.copyOf(Objects.requireNonNull(unplannedChanges, "unplannedChanges"));
            Objects.requireNonNull(view, "view");
        }
    }

    /**
     * The unplanned paths of a landing that lie in the declared surface of one other row.
     *
     * @param planId the other row's plan, non-terminal and not ordered with the landed plan
     * @param paths  the unplanned paths its declared surface matches, sorted
     * @since 0.1
     */
    public record Overlap(String planId, Set<String> paths) {

        /** Validates the plan and copies the paths in their order. */
        public Overlap {
            Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
            paths = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(paths, "paths")));
        }
    }

    /**
     * The facts of a landing the landing analysis judges on.
     *
     * @param planId           the landed plan
     * @param unplannedChanges the landing's unplanned changes
     * @param overlaps         the unordered overlaps, one per other plan; its size is the overlap count
     * @param unevaluated      the non-terminal, unordered rows whose declared surface could not be resolved, which are
     *                         never read as disjoint
     * @since 0.1
     */
    @Builder
    public record AnalysisFacts(String planId, List<UnplannedChange> unplannedChanges, List<Overlap> overlaps,
    List<String> unevaluated) {

        /** Validates the plan and copies the lists. */
        public AnalysisFacts {
            Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
            unplannedChanges = List.copyOf(Objects.requireNonNull(unplannedChanges, "unplannedChanges"));
            overlaps = List.copyOf(Objects.requireNonNull(overlaps, "overlaps"));
            unevaluated = List.copyOf(Objects.requireNonNull(unevaluated, "unevaluated"));
        }
    }

    /** What the epic did with a landing. */
    public sealed interface LandingReaction permits Recorded, NotOrchestrated {
    }

    /**
     * The landing is recorded and its facts are handed to the landing analysis.
     *
     * @param newlyRecorded whether this call appended the landing record; {@code false} when the store held it
     * @param facts         the facts for the landing analysis
     * @since 0.1
     */
    public record Recorded(boolean newlyRecorded, AnalysisFacts facts) implements LandingReaction {

        /** @throws NullPointerException if the facts are {@code null} */
        public Recorded {
            Objects.requireNonNull(facts, "facts");
        }
    }

    /**
     * The plan's linkage is not {@code orchestrated}; nothing was written.
     *
     * @param linkage the linkage that kept the epic untouched
     * @since 0.1
     */
    public record NotOrchestrated(EpicLinkage.State linkage) implements LandingReaction, FollowUpOutcome {

        /** @throws NullPointerException if the linkage is {@code null} */
        public NotOrchestrated {
            Objects.requireNonNull(linkage, LINKAGE_ARGUMENT);
        }
    }

    /**
     * Records the landing of a plan and answers the facts of its landing analysis.
     *
     * @param request the landing as it reached the epic
     * @return the recorded landing with its facts, or {@link NotOrchestrated} without a write
     * @throws IllegalArgumentException if the plan is orchestrated and has no row in this epic; nothing is written
     * @throws IllegalStateException    if the landing store cannot be read
     */
    public LandingReaction landed(Landed request) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        if (request.linkage() != EpicLinkage.State.ORCHESTRATED) {
            return new NotOrchestrated(request.linkage());
        }
        var planId = request.landing().planId();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var rows = queue.list().rows();
            if (rows.stream().noneMatch(row -> row.planId().equals(planId))) {
                throw new IllegalArgumentException("The epic %s has no row of the landed plan %s"
                        .formatted(epicId, planId));
            }
            var newlyRecorded = landings.find(planId).isEmpty();
            if (newlyRecorded) {
                landings.append(auditSink, request.landing());
            }
            return new Recorded(newlyRecorded, facts(planId, request, rows));
        }
    }

    private static AnalysisFacts facts(String planId, Landed request, List<EpicQueueRow> rows) {
        Set<String> unplanned = new TreeSet<>();
        for (var change : request.unplannedChanges()) {
            unplanned.add(change.path());
        }
        var overlaps = new ArrayList<Overlap>();
        var unevaluated = new ArrayList<String>();
        for (var row : rows) {
            if (unplanned.isEmpty() || !racesWith(row, planId, rows)) {
                continue;
            }
            switch (DeclaredSurface.resolve(request.view(), row.declaredSurface())) {
                case DeclaredSurface.Undeclared _ -> unevaluated.add(row.planId());
                case DeclaredSurface.Resolved(DeclaredSurface surface) -> {
                    var shared = unplanned.stream().filter(surface::matchesPath).collect(Collectors.toSet());
                    if (!shared.isEmpty()) {
                        overlaps.add(new Overlap(row.planId(), shared));
                    }
                }
            }
        }
        return new AnalysisFacts(planId, request.unplannedChanges(), overlaps, unevaluated);
    }

    /** A live row of another plan that is not ordered with the landed plan, so its surface can race the landing. */
    private static boolean racesWith(EpicQueueRow row, String planId, List<EpicQueueRow> rows) {
        return !row.planId().equals(planId)
                && row.status().partition() == EpicQueueRow.Partition.LIVE
                && !EpicStagingCheck.orderedEitherWay(rows, planId, row.planId());
    }

    // ---------------------------------------------------------------- the proposal of the landing analysis

    /**
     * What became of a proposal the landing analysis returned.
     *
     * @param outcome        the outcome of the return evaluation
     * @param waitsForReview whether the proposal was saved as the decomposition draft and waits for the review there
     * @since 0.1
     */
    public record Proposed(RecutEvaluation.Outcome outcome, boolean waitsForReview) {

        /** @throws NullPointerException if the outcome is {@code null} */
        public Proposed {
            Objects.requireNonNull(outcome, "outcome");
        }
    }

    /**
     * Sends a proposal of the landing analysis through the return evaluation. A proposal that only re-orders or
     * amends staged rows is applied once its checks pass. One that adds, drops or re-scopes a plan is saved as the
     * epic's decomposition draft and waits for the review; while another draft is open it is not saved over that
     * draft, and the answer says so, so the caller keeps it pending.
     *
     * @param proposal the proposal, of run {@code recut}
     * @param view     the workspace the amended surfaces resolve against
     * @return the outcome of the evaluation and whether the proposal waits in the draft store
     */
    public Proposed proposal(DecompositionDraft proposal, WorkspaceView view) {
        Objects.requireNonNull(proposal, "proposal");
        Objects.requireNonNull(view, "view");
        var outcome = recut.evaluate(proposal, view);
        if (!(outcome instanceof RecutEvaluation.Review)) {
            return new Proposed(outcome, false);
        }
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var open = drafts.read();
            if (open.isPresent()) {
                return new Proposed(outcome, sameProposal(open.get(), proposal));
            }
            drafts.write(proposal, drafts.currentRevision());
            return new Proposed(outcome, true);
        }
    }

    /**
     * @return whether two drafts propose the same decomposition, whatever their revision and instant are
     */
    private static boolean sameProposal(DecompositionDraft first, DecompositionDraft second) {
        return first.formatVersion() == second.formatVersion()
                && first.run() == second.run()
                && Objects.equals(first.instruction(), second.instruction())
                && Objects.equals(first.intent(), second.intent())
                && first.rows().equals(second.rows())
                && first.sections().equals(second.sections())
                && first.workstreams().equals(second.workstreams())
                && first.dropped().equals(second.dropped())
                && first.operatorDropped().equals(second.operatorDropped());
    }

    // ---------------------------------------------------------------- a plan that ended without landing

    /**
     * Holds every row that has not started and relies on a plan that ended without landing (cancelled, abandoned,
     * handed back, aborted), directly or through other rows that have not started, with the reason
     * {@value #PREREQUISITE_ENDED}. A row that is held already keeps its hold, and a row without that dependency is
     * untouched. A started row is not held: the end of its prerequisite reaches it through its own wait. A reaction
     * that comes late, for a plan whose row has shipped since, holds nothing. No inbox transition is written.
     *
     * @param planId  the plan that ended without landing
     * @param linkage the plan's epic linkage
     * @param at      the instant of the hold
     * @return the plans of the rows this call held, in row order; empty for a plan that is not orchestrated
     */
    public List<String> endedWithoutLanding(String planId, EpicLinkage.State linkage, Instant at) {
        Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
        Objects.requireNonNull(linkage, LINKAGE_ARGUMENT);
        Objects.requireNonNull(at, "at");
        if (linkage != EpicLinkage.State.ORCHESTRATED) {
            return List.of();
        }
        var held = new ArrayList<String>();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var rows = queue.list().rows();
            if (rows.stream().anyMatch(row -> row.planId().equals(planId)
                    && row.status().partition() == EpicQueueRow.Partition.TERMINAL_SHIPPED)) {
                return List.of();
            }
            for (var row : PrerequisiteHolds.owed(rows, Set.of(planId))) {
                queue.replace(row.withHeld(new EpicQueueRow.Held(PREREQUISITE_ENDED, at), at));
                held.add(row.planId());
            }
        }
        return List.copyOf(held);
    }

    /**
     * The plans whose reaction on an end without landing is owed: every row that is {@code cancelled},
     * {@code abandoned} or {@code handed_back} and has an unheld row relying on it that has not started, by the rule
     * of {@link #endedWithoutLanding}. The answer is read from the queue alone, so it names such a plan also after a
     * process ended between the write of its row and the call of {@link #endedWithoutLanding}; the caller reacts from this list and not only
     * from the rows one reconciliation pass wrote.
     *
     * @return the plan ids, in the order of the queue
     */
    public List<String> endsOwedAReaction() {
        var rows = queue.list().rows();
        return rows.stream()
                .filter(PrerequisiteHolds::endedWithoutLanding)
                .filter(row -> !PrerequisiteHolds.owed(rows, Set.of(row.planId())).isEmpty())
                .map(EpicQueueRow::planId).toList();
    }

    // ---------------------------------------------------------------- the follow-up of a re-plan

    /**
     * The follow-up of a re-plan, to be staged as a row of the plan's epic.
     *
     * @param linkage         the epic linkage of the plan that was re-planned
     * @param sourcePlanId    the plan the follow-up continues
     * @param followUp        the follow-up record of the re-plan
     * @param planId          the plan id of the row to stage
     * @param declaredSurface the declared surface derived from the moved deliverables; {@code null} when none could
     *                        be derived, because the follow-up record carries no surface
     * @param sectionText     the staged section of the row, written under the row's plan id as its anchor
     * @param doneWhen        the row's done-when
     * @param view            the workspace the staging check resolves against
     * @param at              the instant of the staging
     * @since 0.1
     */
    @Builder
    public record FollowUpStaging(EpicLinkage.State linkage, String sourcePlanId, FollowUpRecord followUp,
    String planId, EpicQueueRow.@Nullable DeclaredSurface declaredSurface, String sectionText, String doneWhen,
    WorkspaceView view, Instant at) {

        /** Validates the non-null components. */
        public FollowUpStaging {
            Objects.requireNonNull(linkage, LINKAGE_ARGUMENT);
            Objects.requireNonNull(sourcePlanId, "sourcePlanId");
            Objects.requireNonNull(followUp, "followUp");
            Objects.requireNonNull(planId, PLAN_ID_ARGUMENT);
            Objects.requireNonNull(sectionText, "sectionText");
            Objects.requireNonNull(doneWhen, "doneWhen");
            Objects.requireNonNull(view, "view");
            Objects.requireNonNull(at, "at");
        }
    }

    /** What became of a follow-up. */
    public sealed interface FollowUpOutcome permits Staged, Proposal, NotOrchestrated {
    }

    /**
     * The follow-up is a row of the epic.
     *
     * @param row            the staged row, placed last by {@code position}
     * @param alreadyStaged  whether an earlier call staged it, so this call wrote no row for it
     * @since 0.1
     */
    public record Staged(EpicQueueRow row, boolean alreadyStaged) implements FollowUpOutcome {

        /** @throws NullPointerException if the row is {@code null} */
        public Staged {
            Objects.requireNonNull(row, "row");
        }
    }

    /**
     * The follow-up failed a check: it stays the recorded proposal of the re-plan, and this call wrote nothing. Under
     * {@value #PREREQUISITE_CYCLE} an earlier call staged its row, and the row stays without the edge from its source.
     *
     * @param refusal the refusal code
     * @param plans   the plans the refusal names
     * @param paths   the paths the refusal names
     * @since 0.1
     */
    public record Proposal(String refusal, List<String> plans, Set<String> paths) implements FollowUpOutcome {

        /** Validates the refusal and copies the collections. */
        public Proposal {
            Objects.requireNonNull(refusal, "refusal");
            plans = List.copyOf(Objects.requireNonNull(plans, "plans"));
            paths = Collections.unmodifiableSet(new TreeSet<>(Objects.requireNonNull(paths, "paths")));
        }
    }

    /**
     * Stages the follow-up of a re-plan as one row of the epic: its {@code follow_up} member names the plan it
     * continues, and it is placed last by {@code position}. A {@code split} and a {@code deferred} follow-up are
     * ordered after the plan they continue through {@code prerequisites}. A {@code prerequisite} follow-up, which the
     * continued plan waits for, is ordered the other way round: it carries none, and the live row of the continued plan
     * gains it as one, under the same lock, so the staging check admits both on one surface. The section is written
     * before the row and the row before that edge. A repeated call for a follow-up that is staged answers its row and
     * completes the edge where an earlier call stopped before it; else it writes nothing. Where a re-cut made the staged
     * follow-up rely on its source in between, the edge would close a cycle: it is not written, and the call answers a
     * {@link Proposal} with {@value #PREREQUISITE_CYCLE}.
     *
     * @param request the follow-up and what the row needs
     * @return the staged row, the proposal the follow-up stays, or {@link NotOrchestrated}
     * @throws IllegalArgumentException if the section text holds a character the specification file refuses
     */
    public FollowUpOutcome stageFollowUp(FollowUpStaging request) {
        Objects.requireNonNull(request, REQUEST_ARGUMENT);
        if (request.linkage() != EpicLinkage.State.ORCHESTRATED) {
            return new NotOrchestrated(request.linkage());
        }
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var rows = queue.list().rows();
            for (var row : rows) {
                if (isRowOf(row, request)) {
                    return stagedBefore(row, request, rows);
                }
            }
            var refusal = precheck(request, rows).or(() -> sectionRefusal(request));
            if (refusal.isPresent()) {
                return refusal.get();
            }
            var candidate = candidate(request, rows);
            var ordered = rows.stream().map(row -> FollowUpEdges.withEdge(row, candidate, request.at())).toList();
            return switch (EpicStagingCheck.check(candidate, EpicPopulation.of(epicId, ordered), request.view())) {
                case EpicStagingCheck.Outcome.Refused(String code, List<String> plans, Set<String> paths) ->
                    new Proposal(code, plans, paths);
                case EpicStagingCheck.Outcome.Admitted _ -> {
                    EpicSpec.writeSection(specFile, candidate.specSection(), request.sectionText());
                    var staged = queue.create(position -> candidate.withPosition(position, request.at()));
                    orderBeforeSource(staged, request);
                    yield new Staged(staged, false);
                }
            };
        }
    }

    /** Answers the row an earlier call staged, with the edge that call may have left out. */
    private FollowUpOutcome stagedBefore(EpicQueueRow followUp, FollowUpStaging request, List<EpicQueueRow> rows) {
        var closesCycle = rows.stream().anyMatch(source -> FollowUpEdges.isMissing(source, followUp)
                && FollowUpEdges.closesCycle(source, followUp, rows));
        if (closesCycle) {
            return new Proposal(PREREQUISITE_CYCLE, List.of(request.sourcePlanId(), followUp.planId()), Set.of());
        }
        orderBeforeSource(followUp, request);
        return new Staged(followUp, true);
    }

    /** Writes the edge that lets the continued plan's row wait for its {@code prerequisite} follow-up. */
    private void orderBeforeSource(EpicQueueRow followUp, FollowUpStaging request) {
        queue.update(request.sourcePlanId(), source -> FollowUpEdges.withEdge(source, followUp, request.at()));
    }

    private static boolean isRowOf(EpicQueueRow row, FollowUpStaging request) {
        var followUp = row.followUp();
        return followUp != null && followUp.sourcePlanId().equals(request.sourcePlanId())
                && followUp.followUpId().equals(request.followUp().followUpId());
    }

    private static Optional<Proposal> precheck(FollowUpStaging request, List<EpicQueueRow> rows) {
        var planId = request.planId();
        if (rows.stream().noneMatch(row -> row.planId().equals(request.sourcePlanId()))) {
            return refused(SOURCE_ROW_UNKNOWN, List.of(request.sourcePlanId()), Set.of());
        }
        if (rows.stream().anyMatch(row -> row.planId().equals(planId))) {
            return refused(PLAN_ID_IN_USE, List.of(planId), Set.of());
        }
        if (request.declaredSurface() == null) {
            return refused(SURFACE_MISSING, List.of(planId), Set.of());
        }
        var ordinal = ORDINAL_PREFIX + planId;
        if (ordinal.codePointCount(0, ordinal.length()) > EpicQueueRow.ORDINAL_MAX_LENGTH) {
            return refused(ORDINAL_TOO_LONG, List.of(planId), Set.of());
        }
        if (EpicSpec.claimSectionState(request.sectionText()) == EpicSpec.ClaimSectionState.UNREADABLE) {
            return refused(CLAIM_SECTION_UNREADABLE, List.of(planId), Set.of());
        }
        return Optional.empty();
    }

    /**
     * A section with the follow-up's anchor and the follow-up's own text is the section an earlier call of this
     * staging wrote before its row failed: the repeated call completes it. Any other section under the anchor is in
     * use.
     */
    private Optional<Proposal> sectionRefusal(FollowUpStaging request) {
        var planId = request.planId();
        if (!EpicSpec.isAnchor(planId)) {
            return refused(SECTION_IN_USE, List.of(planId), Set.of());
        }
        var existing = EpicSpec.read(specFile).get(planId);
        if (existing != null && !existing.strip().equals(request.sectionText().strip())) {
            return refused(SECTION_IN_USE, List.of(planId), Set.of());
        }
        return Optional.empty();
    }

    private static Optional<Proposal> refused(String code, List<String> plans, Set<String> paths) {
        return Optional.of(new Proposal(code, plans, paths));
    }

    private static EpicQueueRow candidate(FollowUpStaging request, List<EpicQueueRow> rows) {
        var source = rows.stream().filter(row -> row.planId().equals(request.sourcePlanId())).findFirst()
                .orElseThrow();
        var followUp = request.followUp();
        var kind = switch (followUp.kind()) {
            case SPLIT -> EpicQueueRow.FollowUp.Kind.SPLIT;
            case DEFERRED -> EpicQueueRow.FollowUp.Kind.DEFERRED;
            case PREREQUISITE -> EpicQueueRow.FollowUp.Kind.PREREQUISITE;
        };
        var prerequisites = followUp.kind() == FollowUpRecord.Kind.PREREQUISITE
                ? List.<String>of()
                : List.of(request.sourcePlanId());
        return EpicQueueRow.builder()
                .formatVersion(EpicQueueRow.FORMAT_VERSION)
                .planId(request.planId())
                .ordinal(ORDINAL_PREFIX + request.planId())
                .position(0)
                .workstreamId(source.workstreamId())
                .status(EpicQueueRow.Status.STAGED)
                .prerequisites(prerequisites)
                .declaredSurface(Objects.requireNonNull(request.declaredSurface(), "declaredSurface"))
                .specSection(request.planId())
                .doneWhen(request.doneWhen())
                .followUp(EpicQueueRow.FollowUp.builder().sourcePlanId(request.sourcePlanId())
                        .followUpId(followUp.followUpId()).kind(kind).splitRef(followUp.splitRef()).build())
                .stagedAt(request.at())
                .updatedAt(request.at())
                .build();
    }

    // ---------------------------------------------------------------- the predicates of next work

    /**
     * The predicates of the three outcomes of {@code epic.next-work} this reaction owns, to be handed to
     * {@link EpicNextWork} with the predicates of the other owners: {@code landing_unanalyzed} holds while a recorded
     * landing has no analysis, {@code rows_impacted} while an analysed landing's re-order or re-cut of staged rows is
     * not applied, and {@code message_pending} while the inbox holds a message in the state {@code pending}.
     *
     * @param landings the landing states by plan id, as the launchability facts carry them
     * @param inbox    the fold of the epic's inbox
     * @return the three predicates by outcome
     */
    public static Map<EpicNextWork.Outcome, BooleanSupplier> predicates(
            Supplier<Map<String, EpicLaunchability.LandingState>> landings, Supplier<MessageLog.Fold> inbox) {
        Objects.requireNonNull(landings, "landings");
        Objects.requireNonNull(inbox, "inbox");
        var predicates = new EnumMap<EpicNextWork.Outcome, BooleanSupplier>(EpicNextWork.Outcome.class);
        predicates.put(EpicNextWork.Outcome.LANDING_UNANALYZED, () -> landings.get().values().stream()
                .anyMatch(landing -> landing.recorded() && !landing.analysed()));
        predicates.put(EpicNextWork.Outcome.ROWS_IMPACTED, () -> landings.get().values().stream()
                .anyMatch(landing -> landing.recorded() && landing.analysed() && !landing.recutApplied()));
        predicates.put(EpicNextWork.Outcome.MESSAGE_PENDING, () -> inbox.get().messages().stream()
                .anyMatch(message -> message.state() == MessageLog.MessageState.PENDING));
        return Map.copyOf(predicates);
    }
}
