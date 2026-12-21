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

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;


import lombok.Builder;

import de.planmarshall.core.service.ReportSink;
import de.planmarshall.core.store.EpicHeader;
import de.planmarshall.core.store.EpicHeader.CompletionReview;
import de.planmarshall.core.store.EpicHeader.Verdict;
import de.planmarshall.core.store.EpicHeaderStore;
import de.planmarshall.core.store.EpicQueueRow;
import de.planmarshall.core.store.ReportFrom;
import de.planmarshall.core.store.ReportKind;

/**
 * Whether an epic is through and what the epic's mode does then (Model Work § Epic Workflow, _Next work_): every row is
 * shipped or ended, no message is pending, every landing is analysed and the ledger is landed.
 * <p>
 * With {@code auto_start} on the next work runs the completion review and reports {@code epic.through} once; with it off
 * the epic rests at idle, reports that it is through once, and the completion review runs at the operator's archive
 * before the archive check. The report is written once per epic after the decision, outside any transaction. The
 * predicate for the outcome {@code through} of {@link EpicNextWork} is {@link #predicate(EpicHeader, Facts)}, which
 * holds only while automatic is on and no completion review has completed the current through point.
 *
 * @since 0.1
 */
public final class EpicThrough {

    /** The subject argument naming the epic of the report. */
    private static final String EPIC_ID_ARGUMENT = "epic_id";
    private static final String FACTS_ARGUMENT = "facts";
    private static final String HEADER_ARGUMENT = "header";

    /**
     * The facts of one {@code epic.next-work} pass against the through predicate.
     *
     * @param rows               the epic's queue rows
     * @param messagePending     whether the inbox holds a pending message
     * @param unanalyzedLandings the plan ids whose landing has no analysis
     * @param ledgerLanded       whether the epic ledger is landed on the default branch
     */
    @Builder
    public record Facts(List<EpicQueueRow> rows, boolean messagePending, Set<String> unanalyzedLandings,
    boolean ledgerLanded) {

        /** Validates the non-null components and copies the collections. */
        public Facts {
            rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
            unanalyzedLandings = Set.copyOf(Objects.requireNonNull(unanalyzedLandings, "unanalyzedLandings"));
        }
    }

    /** What the epic's mode does at the through point. */
    public enum Action {
        /** The epic is not through. */
        NOTHING,
        /** Automatic is on and the completion review runs. */
        REVIEW_COMPLETION,
        /** Automatic is off, or the review already ran; the epic rests. */
        IDLE
    }

    private final String projectId;
    private final String epicId;
    private final ReportSink reports;
    private final Set<String> reported = new HashSet<>();

    /**
     * @param projectId the project of the epic
     * @param epicId    the epic
     * @param reports   where {@code epic.through} is handed over once
     */
    public EpicThrough(String projectId, String epicId, ReportSink reports) {
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.epicId = Objects.requireNonNull(epicId, "epicId");
        this.reports = Objects.requireNonNull(reports, "reports");
    }

    /**
     * @param facts the facts of the pass
     * @return whether the epic is through
     */
    public static boolean isThrough(Facts facts) {
        Objects.requireNonNull(facts, FACTS_ARGUMENT);
        var everyRowEnded = facts.rows().stream()
                .allMatch(row -> row.status().partition() != EpicQueueRow.Partition.LIVE);
        return everyRowEnded && !facts.messagePending() && facts.unanalyzedLandings().isEmpty()
                && facts.ledgerLanded();
    }

    /**
     * @param header the epic header
     * @param rows   the epic's queue rows
     * @return whether a {@code complete} completion review ran since the rows last changed; a {@code continue}
     *         verdict never is a completion
     */
    public static boolean completionDoneSinceThrough(EpicHeader header, List<EpicQueueRow> rows) {
        Objects.requireNonNull(header, HEADER_ARGUMENT);
        Objects.requireNonNull(rows, "rows");
        var review = header.completionReview();
        if (review == null || review.verdict() != Verdict.COMPLETE) {
            return false;
        }
        var latestRow = rows.stream().map(EpicQueueRow::updatedAt).max(Instant::compareTo);
        return latestRow.isEmpty() || !latestRow.get().isAfter(review.at());
    }

    /**
     * The predicate handed to {@link EpicNextWork} for the outcome {@code through}.
     *
     * @param header the epic header
     * @param facts  the facts of the pass
     * @return the predicate
     */
    public static BooleanSupplier predicate(EpicHeader header, Facts facts) {
        Objects.requireNonNull(header, HEADER_ARGUMENT);
        Objects.requireNonNull(facts, FACTS_ARGUMENT);
        return () -> isThrough(facts) && header.autoStart()
                && !completionDoneSinceThrough(header, facts.rows());
    }

    /**
     * The mode's decision at the through point: reports {@code epic.through} once and answers whether the completion
     * review runs.
     *
     * @param header the epic header
     * @param facts  the facts of the pass
     * @return the action of the mode
     */
    public Action nextWork(EpicHeader header, Facts facts) {
        Objects.requireNonNull(header, HEADER_ARGUMENT);
        Objects.requireNonNull(facts, FACTS_ARGUMENT);
        if (!isThrough(facts)) {
            return Action.NOTHING;
        }
        if (header.autoStart()) {
            if (completionDoneSinceThrough(header, facts.rows())) {
                return Action.IDLE;
            }
            reportThrough();
            return Action.REVIEW_COMPLETION;
        }
        reportThrough();
        return Action.IDLE;
    }

    /**
     * Records the completion review's result in the epic header through the store's single read-modify-write.
     *
     * @param store  the epic header store
     * @param review the review's result
     */
    public static void recordReview(EpicHeaderStore store, CompletionReview review) {
        Objects.requireNonNull(store, "store");
        Objects.requireNonNull(review, "review");
        store.update(header -> header.withCompletionReview(review));
    }

    private void reportThrough() {
        if (!reported.contains(epicId)) {
            reports.report(ReportKind.EPIC_THROUGH, ReportFrom.epic(projectId, epicId),
                    Map.of(EPIC_ID_ARGUMENT, epicId), Map.of(),
                    ReportKind.EPIC_THROUGH.detailPath("/api/v1/epics/" + epicId));
            reported.add(epicId);
        }
    }
}
