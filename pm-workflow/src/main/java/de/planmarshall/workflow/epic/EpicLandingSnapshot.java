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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;


import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.EpicLandingPort.BranchObservation;
import de.planmarshall.core.spi.EpicLandingPort.LandingAttempt;
import de.planmarshall.core.store.LedgerPaths;

/**
 * What the epic branch holds that the default branch lacks (Model Work § Epic Landing): the
 * commits, the changed paths grouped by the epic they touch, the queue rows changed and the landings and inbox records
 * added. It is derived from the branch observation the epic landing port hands in.
 * <p>
 * The snapshot is the value {@code ledger_unlanded} is derived from: the epic branch holds unlanded ledger changes
 * while the snapshot is non-empty and the last landing did not fail on the same head. The predicate
 * {@link #ledgerUnlandedPredicate(EpicLandingSnapshot, LandingAttempt)} is the value the assembly hands to
 * {@code EpicNextWork} for the outcome {@code ledger_unlanded}.
 * <p>
 * A path under {@code .marshall/epics/} is grouped under its epic-id directory segment; a path under
 * {@code .marshall/archived-epics/} is grouped under its dated archive directory name, because this pure value carries
 * paths only and never reads an archived header for identity.
 * <p>
 * {@link #strayPaths(boolean)} names every changed path that is not a ledger path ({@link LedgerPaths}), so the landing
 * composition refuses the landing and names the path.
 *
 * @param head               the epic branch head
 * @param baseBranch         the project's default branch
 * @param baseCommit         the base commit the observation was taken at
 * @param commits            the commits the epic branch holds that the default branch lacks
 * @param changedPaths       the changed paths between the base and the head
 * @param changedPathsByEpic the ledger paths grouped by the epic they touch, sorted
 * @param queueRowsChanged   the queue row paths changed, sorted
 * @param landingsAdded      the landings added since the base
 * @param inboxRecordsAdded  the inbox records added since the base
 * @since 0.1
 */
@Builder
public record EpicLandingSnapshot(String head, String baseBranch, String baseCommit, List<String> commits,
List<String> changedPaths, Map<String, List<String>> changedPathsByEpic, List<String> queueRowsChanged,
List<String> landingsAdded, List<String> inboxRecordsAdded) {

    private static final String QUEUE_SEGMENT = "queue";
    private static final String JSON_SUFFIX = ".json";

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public EpicLandingSnapshot {
        Objects.requireNonNull(head, "head");
        Objects.requireNonNull(baseBranch, "baseBranch");
        Objects.requireNonNull(baseCommit, "baseCommit");
        commits = List.copyOf(Objects.requireNonNull(commits, "commits"));
        changedPaths = List.copyOf(Objects.requireNonNull(changedPaths, "changedPaths"));
        var grouped = new TreeMap<String, List<String>>();
        Objects.requireNonNull(changedPathsByEpic, "changedPathsByEpic").forEach((epic, paths) -> grouped.put(
                Objects.requireNonNull(epic, "epic"), List.copyOf(Objects.requireNonNull(paths, "paths"))));
        changedPathsByEpic = Collections.unmodifiableMap(new LinkedHashMap<>(grouped));
        queueRowsChanged = List.copyOf(Objects.requireNonNull(queueRowsChanged, "queueRowsChanged"));
        landingsAdded = List.copyOf(Objects.requireNonNull(landingsAdded, "landingsAdded"));
        inboxRecordsAdded = List.copyOf(Objects.requireNonNull(inboxRecordsAdded, "inboxRecordsAdded"));
    }

    /**
     * Derives the snapshot from a branch observation.
     *
     * @param observation what the epic branch holds that the default branch lacks
     * @return the snapshot
     */
    public static EpicLandingSnapshot from(BranchObservation observation) {
        Objects.requireNonNull(observation, "observation");
        var grouped = new TreeMap<String, SortedSet<String>>();
        var queueRows = new TreeSet<String>();
        for (var path : observation.changedPaths()) {
            var epic = epicOf(path);
            if (epic != null) {
                grouped.computeIfAbsent(epic, _ -> new TreeSet<>()).add(path);
            }
            if (isQueueRow(path)) {
                queueRows.add(path);
            }
        }
        var byEpic = new LinkedHashMap<String, List<String>>();
        grouped.forEach((epic, paths) -> byEpic.put(epic, List.copyOf(paths)));
        return new EpicLandingSnapshot(observation.head(), observation.baseBranch(), observation.baseCommit(),
                observation.commits(), observation.changedPaths(), byEpic, List.copyOf(queueRows),
                observation.landingsAdded(), observation.inboxRecordsAdded());
    }

    private static @Nullable String epicOf(String path) {
        if (!LedgerPaths.isLedgerPath(path, true)) {
            return null;
        }
        var segments = path.split("/");
        return segments.length > 2 ? segments[2] : null;
    }

    private static boolean isQueueRow(String path) {
        if (!LedgerPaths.isLedgerPath(path, true)) {
            return false;
        }
        var segments = path.split("/");
        return segments.length == 5 && QUEUE_SEGMENT.equals(segments[3]) && segments[4].endsWith(JSON_SUFFIX);
    }

    /**
     * @return whether the epic branch holds nothing the default branch lacks
     */
    public boolean isEmpty() {
        return commits.isEmpty() && changedPaths.isEmpty() && landingsAdded.isEmpty() && inboxRecordsAdded.isEmpty();
    }

    /**
     * @param archiving whether the epic archives
     * @return the changed paths that are not a ledger path ({@link LedgerPaths}), sorted
     */
    public List<String> strayPaths(boolean archiving) {
        return changedPaths.stream().filter(path -> !LedgerPaths.isLedgerPath(path, archiving)).sorted().toList();
    }

    /**
     * Whether the epic branch holds unlanded ledger changes: the snapshot is non-empty and the last landing did not
     * fail on the same head. A failed landing on the same head lands that head again only on {@code retry}; a new head
     * is always allowed. The landing state records no base-branch head, so an advance of the default branch resumes
     * the landing job through the assembly's trigger and does not by itself release the same-head block.
     *
     * @param lastAttempt the last landing attempt, or {@code null} when none is recorded
     * @return whether the epic branch holds unlanded ledger changes
     */
    public boolean ledgerUnlanded(@Nullable LandingAttempt lastAttempt) {
        if (isEmpty()) {
            return false;
        }
        return lastAttempt == null || !lastAttempt.failed() || !lastAttempt.head().equals(head);
    }

    /**
     * @param snapshot    the snapshot
     * @param lastAttempt the last landing attempt, or {@code null} when none is recorded
     * @return the predicate value {@code EpicNextWork} takes for the outcome {@code ledger_unlanded}
     */
    public static BooleanSupplier ledgerUnlandedPredicate(EpicLandingSnapshot snapshot,
            @Nullable LandingAttempt lastAttempt) {
        Objects.requireNonNull(snapshot, "snapshot");
        return () -> snapshot.ledgerUnlanded(lastAttempt);
    }
}
