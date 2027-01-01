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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.DecompositionDraft;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.DecompositionDraftStore;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.EpicSpec;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The return evaluation of {@code epic.recut} (Model Work § The Decomposition Is Reviewed, *Applied without the review*;
 * State Catalogue § Epic Workflow).
 * <p>
 * A proposal that only re-orders staged rows or amends a staged row's declared surface or prerequisites is applied once
 * the staging check and the dependency cycle check pass (outcome {@link Applied}), the re-order rewriting each moved
 * row's {@code position} row by row through {@link EpicQueueStore#replace} so a crash resumes row by row; the report
 * {@code epic.recut_applied} is handed to {@link ReportSink} at least once per applied proposal, by an evaluation that
 * has a row to write, before the last of its writes. A proposal that is already applied changes nothing and reports
 * nothing, so evaluating it again, also after a crash between the last write and the return, reports it no second
 * time. The ledger keeps no identity of a proposal, so exactly once is not given: after a crash between the report and
 * the last write the next evaluation writes that row and reports again. The reader of the operator's reports has to
 * tolerate that duplicate; it says the same as the first and asks for nothing. A proposal
 * that adds, drops or re-scopes a plan (a changed section) is routed to the review (outcome {@link Review}) with no
 * write and no report, whatever the epic's automatic mode.
 * <p>
 * {@link #decompositionPending(DecompositionDraft, boolean)} answers the predicate of the outcome
 * {@code decomposition_pending} of {@code epic.next-work}: a draft waits for its review, or a recut proposal is
 * pending.
 * <p>
 * An amendment that takes the last edge to a plan that ended without landing away lifts the hold
 * {@value EpicEndedPlanReaction#PREREQUISITE_ENDED} of the row, and of the rows that rely on it, under the same lock.
 *
 * @since 0.1
 */
public final class RecutEvaluation {

    /** A test hook called after each re-order row write, to inject a crash mid-write. */
    @FunctionalInterface
    public interface RowWriteHook {

        /**
         * @param index  the zero-based order of the write in this evaluation
         * @param planId the row just moved
         */
        void afterRow(int index, String planId);
    }

    /** The crash a {@link RowWriteHook} throws to interrupt the re-order between two rows. */
    public static final class RowWriteCrash extends RuntimeException {

        private final int index;
        private final String planId;

        /**
         * @param index  the zero-based order of the write
         * @param planId the row that was just moved
         */
        public RowWriteCrash(int index, String planId) {
            super("crash after row " + index + ": " + planId);
            this.index = index;
            this.planId = Objects.requireNonNull(planId, "planId");
        }

        /** @return the zero-based order of the write */
        public int index() {
            return index;
        }

        /** @return the row that was just moved */
        public String planId() {
            return planId;
        }
    }

    /**
     * The outcome of the return evaluation.
     *
     * @since 0.1
     */
    public sealed interface Outcome permits Applied, Review, Refused {
    }

    /**
     * The proposal was applied without the review; it was reported when this evaluation had a row to write, and not
     * when both counts are zero.
     *
     * @param amendedRows   the rows whose surface or prerequisites were amended
     * @param reorderedRows the rows whose position was rewritten
     * @since 0.1
     */
    public record Applied(int amendedRows, int reorderedRows) implements Outcome {
    }

    /**
     * The proposal waits for the operator's review.
     *
     * @param reason why it was routed to the review
     * @since 0.1
     */
    public record Review(String reason) implements Outcome {

        /** @throws NullPointerException if the reason is {@code null} */
        public Review {
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * The proposal failed the staging or the cycle check and was not applied.
     *
     * @param findings the failing checks
     * @since 0.1
     */
    public record Refused(List<DecompositionChecks.Finding> findings) implements Outcome {

        /** Copies the findings. */
        public Refused {
            findings = List.copyOf(Objects.requireNonNull(findings, "findings"));
        }
    }

    private static final String RESCOPE = "rescope";

    private final Path specFile;
    private final EpicQueueStore queue;
    private final EpicHeaderStore headers;
    private final ReportSink reports;
    private final String projectId;
    private final String epicId;
    private final LockManager lockManager;
    private final LockKey epicLock;
    private final Clock clock;
    private final @Nullable RowWriteHook hook;
    private static final String EPIC_ID = "epic_id";

    /**
     * @param ledgerDirectory the epic's ledger directory
     * @param epicScope       the epic's machine scope, {@link JournalScope#epic}
     * @param lockManager     the lock manager of the runtime
     * @param reports         where the {@code epic.recut_applied} report is handed over
     * @param projectId       the project of the epic
     * @param clock           the clock of the row writes
     */
    public RecutEvaluation(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager,
            ReportSink reports, String projectId, Clock clock) {
        this(ledgerDirectory, epicScope, lockManager, reports, projectId, clock, null);
    }

    /**
     * @param ledgerDirectory the epic's ledger directory
     * @param epicScope       the epic's machine scope
     * @param lockManager     the lock manager of the runtime
     * @param reports         where the report is handed over
     * @param projectId       the project of the epic
     * @param clock           the clock of the row writes
     * @param hook            a hook called after each re-order row write, or {@code null}
     */
    public RecutEvaluation(Path ledgerDirectory, JournalScope epicScope, LockManager lockManager,
            ReportSink reports, String projectId, Clock clock,
            @Nullable RowWriteHook hook) {
        Objects.requireNonNull(ledgerDirectory, "ledgerDirectory");
        Objects.requireNonNull(epicScope, "epicScope");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.epicLock = epicScope.lockKey();
        this.queue = new EpicQueueStore(ledgerDirectory, epicLock, lockManager);
        this.headers = new EpicHeaderStore(ledgerDirectory, epicLock, lockManager);
        this.specFile = ledgerDirectory.resolve("spec.md");
        this.reports = Objects.requireNonNull(reports, "reports");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.epicId = Objects.requireNonNull(epicLock.id(), "epicId");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.hook = hook;
    }

    /**
     * Evaluates a re-cut proposal.
     *
     * @param proposal the proposal, of run {@code recut}
     * @param view     the workspace the amended surfaces resolve against
     * @return the outcome
     */
    @SuppressWarnings("java:S3776") // the classification order is the specification's read top to bottom
    public Outcome evaluate(DecompositionDraft proposal, WorkspaceView view) {
        Objects.requireNonNull(proposal, "proposal");
        Objects.requireNonNull(view, "view");
        if (proposal.run() != Run.RECUT) {
            return new Review("not_a_recut");
        }
        if (!proposal.dropped().isEmpty()) {
            return new Review("drop");
        }
        if (proposal.rows().isEmpty()) {
            return new Review("empty");
        }
        if (proposal.intent() != null) {
            return new Review("intent");
        }
        if (!proposal.workstreams().isEmpty()) {
            return new Review("workstream");
        }
        var amended = 0;
        var reordered = 0;
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(epicLock);
            var committedRows = queue.list().rows();
            var byId = new HashMap<String, EpicQueueRow>();
            for (var row : committedRows) {
                byId.put(row.planId(), row);
            }
            var currentSections = EpicSpec.read(specFile);
            for (var row : proposal.rows()) {
                if (row.replaces() != null && !row.replaces().equals(row.planId())) {
                    return new Review("add");
                }
                var committed = byId.get(row.planId());
                if (committed == null) {
                    return new Review("add");
                }
                if (committed.status() != EpicQueueRow.Status.STAGED) {
                    return new Review("non_staged");
                }
                if (!row.specSection().equals(committed.specSection())) {
                    return new Review(RESCOPE);
                }
                var proposedSection = proposal.sections().get(row.specSection());
                if (proposedSection != null && !proposedSection.equals(currentSections.get(row.specSection()))) {
                    return new Review(RESCOPE);
                }
                if (!Objects.equals(row.workstreamId(), committed.workstreamId())
                        || !row.doneWhen().equals(committed.doneWhen())) {
                    return new Review("amendment_not_allowed");
                }
            }
            for (var section : proposal.sections().entrySet()) {
                if (!Objects.equals(section.getValue(), currentSections.get(section.getKey()))) {
                    return new Review(RESCOPE);
                }
            }
            var header = headers.read().orElse(null);
            var merged = merged(proposal, committedRows, byId, currentSections, header);
            var findings = DecompositionChecks.recutFindings(merged,
                    new DecompositionChecks.Context(epicId, header, committedRows, view));
            if (!findings.isEmpty()) {
                return new Refused(findings);
            }
            var now = clock.instant();
            var writes = new ArrayList<PlannedWrite>(amendments(proposal, byId, now));
            amended = writes.size();
            writes.addAll(moves(proposal, committedRows, now));
            reordered = writes.size() - amended;
            apply(writes);
            // Also with nothing to write: it completes an evaluation that stopped behind its last row.
            PrerequisiteHolds.lift(queue, now);
        }
        return new Applied(amended, reordered);
    }

    /** One row write of an applied proposal: the row is read as it is stored and written changed. */
    private record PlannedWrite(String planId, UnaryOperator<EpicQueueRow> change, boolean move) {
    }

    /**
     * Writes the planned rows in order and hands the report over before the last of them. An evaluation with nothing
     * to write reports nothing. A crash before the last write is resumed by the next evaluation, which then has a row
     * left to write and reports; a crash behind it leaves nothing to write and nothing to report.
     */
    private void apply(List<PlannedWrite> writes) {
        var moveIndex = 0;
        for (var index = 0; index < writes.size(); index++) {
            var write = writes.get(index);
            if (index == writes.size() - 1) {
                reports.report(ReportKind.EPIC_RECUT_APPLIED, ReportFrom.epic(projectId, epicId),
                        Map.of(EPIC_ID, epicId), Map.of(EPIC_ID, epicId),
                        ReportKind.EPIC_RECUT_APPLIED.detailPath("/api/v1/epics/" + epicId));
            }
            queue.replace(write.change().apply(queue.read(write.planId()).orElseThrow()));
            if (write.move()) {
                if (hook != null) {
                    hook.afterRow(moveIndex, write.planId());
                }
                moveIndex++;
            }
        }
    }

    private DecompositionDraft merged(DecompositionDraft proposal, List<EpicQueueRow> committedRows,
            Map<String, EpicQueueRow> byId, Map<String, String> currentSections, @Nullable EpicHeader header) {
        var ordered = new ArrayList<Row>();
        var seen = new HashSet<String>();
        for (var proposalRow : proposal.rows()) {
            var committed = byId.get(proposalRow.planId());
            if (committed != null && committed.status() == EpicQueueRow.Status.STAGED) {
                ordered.add(proposalRow);
                seen.add(proposalRow.planId());
            }
        }
        for (var committed : stagedByPosition(committedRows)) {
            if (seen.add(committed.planId())) {
                ordered.add(rowOf(committed));
            }
        }
        var sections = new LinkedHashMap<>(currentSections);
        sections.putAll(proposal.sections());
        var workstreams = header == null ? List.<EpicHeader.Workstream>of() : header.workstreams();
        var allWorkstreams = new ArrayList<>(workstreams);
        for (var workstream : proposal.workstreams()) {
            if (allWorkstreams.stream().noneMatch(existing ->
                    existing.workstreamId().equals(workstream.workstreamId()))) {
                allWorkstreams.add(workstream);
            }
        }
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .revision(proposal.revision())
                .run(Run.RECUT)
                .instruction(proposal.instruction())
                .intent(null)
                .rows(ordered)
                .sections(sections)
                .workstreams(allWorkstreams)
                .dropped(List.of())
                .operatorDropped(List.of())
                .updatedAt(proposal.updatedAt())
                .build();
    }

    private static List<PlannedWrite> amendments(DecompositionDraft proposal, Map<String, EpicQueueRow> byId,
            Instant now) {
        var amended = new ArrayList<PlannedWrite>();
        for (var row : proposal.rows()) {
            var committed = byId.get(row.planId());
            if (committed.declaredSurface().equals(row.declaredSurface())
                    && committed.prerequisites().equals(row.prerequisites())) {
                continue;
            }
            amended.add(new PlannedWrite(row.planId(), stored -> new EpicQueueRow(stored.formatVersion(),
                    stored.planId(), stored.ordinal(), stored.position(), stored.workstreamId(), stored.status(),
                    stored.held(), row.prerequisites(), row.declaredSurface(), stored.specSection(),
                    stored.doneWhen(), stored.intake(), stored.followUp(), stored.disposition(), stored.origin(),
                    stored.promotedFrom(), stored.stagedAt(), stored.startedAt(), now), false));
        }
        return amended;
    }

    @SuppressWarnings("java:S3776") // the order is built from the proposal and the committed rows in one pass
    private static List<PlannedWrite> moves(DecompositionDraft proposal, List<EpicQueueRow> committedRows,
            Instant now) {
        var staged = stagedByPosition(committedRows);
        if (staged.isEmpty()) {
            return List.of();
        }
        var proposedOrder = new ArrayList<String>();
        for (var row : proposal.rows()) {
            if (staged.stream().anyMatch(committed -> committed.planId().equals(row.planId()))
                    && !proposedOrder.contains(row.planId())) {
                proposedOrder.add(row.planId());
            }
        }
        for (var row : staged) {
            if (!proposedOrder.contains(row.planId())) {
                proposedOrder.add(row.planId());
            }
        }
        var currentOrder = staged.stream().map(EpicQueueRow::planId).toList();
        var distinctPositions = staged.stream().map(EpicQueueRow::position).distinct().count();
        if (currentOrder.equals(proposedOrder) && distinctPositions == staged.size()) {
            return List.of();
        }
        var occupied = new HashSet<Integer>();
        for (var row : committedRows) {
            if (row.status() != EpicQueueRow.Status.STAGED) {
                occupied.add(row.position());
            }
        }
        var targets = new ArrayList<Integer>();
        for (var candidate = 0; targets.size() < staged.size(); candidate++) {
            if (!occupied.contains(candidate)) {
                targets.add(candidate);
            }
        }
        var positions = new HashMap<String, Integer>();
        for (var row : staged) {
            positions.put(row.planId(), row.position());
        }
        var moved = new ArrayList<PlannedWrite>();
        for (var index = 0; index < proposedOrder.size(); index++) {
            var planId = proposedOrder.get(index);
            int target = targets.get(index);
            if (positions.get(planId) != target) {
                moved.add(new PlannedWrite(planId, stored -> stored.withPosition(target, now), true));
            }
        }
        return moved;
    }

    private static List<EpicQueueRow> stagedByPosition(List<EpicQueueRow> rows) {
        return rows.stream()
                .filter(row -> row.status() == EpicQueueRow.Status.STAGED)
                .sorted(Comparator.comparingInt(EpicQueueRow::position).thenComparing(EpicQueueRow::planId))
                .toList();
    }

    private static Row rowOf(EpicQueueRow committed) {
        return Row.builder().planId(committed.planId()).replaces(committed.planId())
                .workstreamId(committed.workstreamId()).prerequisites(committed.prerequisites())
                .declaredSurface(committed.declaredSurface()).specSection(committed.specSection())
                .doneWhen(committed.doneWhen()).editedByOperator(false).build();
    }

    /**
     * @param openDraft           the open decomposition draft, or {@code null}
     * @param recutProposalPending whether a recut proposal is pending
     * @return whether the outcome {@code decomposition_pending} holds
     */
    public static boolean decompositionPending(@Nullable DecompositionDraft openDraft, boolean recutProposalPending) {
        return openDraft != null || recutProposalPending;
    }

    /**
     * @param drafts               the draft store
     * @param recutProposalPending the owner's predicate of a pending recut proposal
     * @return the predicate of the {@code decomposition_pending} outcome of {@code epic.next-work}
     */
    public static BooleanSupplier decompositionPendingPredicate(DecompositionDraftStore drafts,
            BooleanSupplier recutProposalPending) {
        Objects.requireNonNull(drafts, "drafts");
        Objects.requireNonNull(recutProposalPending, "recutProposalPending");
        return () -> {
            try {
                return decompositionPending(drafts.read().orElse(null), recutProposalPending.getAsBoolean());
            } catch (StoreRefusal _) {
                return true;
            }
        };
    }
}
