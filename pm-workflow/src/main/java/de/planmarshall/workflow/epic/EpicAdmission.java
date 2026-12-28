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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.EpicQueueRow;

/**
 * Admits launchable rows, those a running plan waits for first and the others in {@code position} order, breaking a
 * tie of two rows sharing a position by {@code plan_id}
 * (Model Work § Server-Started Plans, _Admission_). A duplicate position is tolerated and reported through the listing's
 * {@code duplicatePositions}, never refused (crash window of a row-by-row re-order).
 * <p>
 * The admission admits while fewer than {@code parallelization_scope} rows are {@code running}, {@code pausing} or
 * {@code paused}, and only while the row's declared surface shares at most {@code overlap_max_files} files with each
 * running plan's realized footprint. The footprint arrives as a value; a running plan whose footprint is
 * {@code unresolved} is compared by its declared surface instead (conservative). Over the limit the row waits with the
 * reason {@code overlap} naming that running plan until it has ended. A running plan that relies on the row, directly or
 * through other rows, holds it for no overlap and takes no slot of the scope from it: that plan waits for the row, so
 * neither would ever go on. Such a row comes before the position order, so that no other row takes the place first.
 * The running plan counts as before for every other row. The wait reasons are derived on read.
 * <p>
 * A row the pass admits counts as running for every row after it in the same pass: it takes a slot of the scope, and
 * a later row is compared with its declared surface, because a row that has not started has no realized footprint. Two
 * launchable rows that share more than {@code overlap_max_files} files are therefore never both admitted in one pass;
 * the first by position is admitted and the second waits {@code overlap} naming the first.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicAdmission {

    /**
     * A running plan's realized footprint, resolved or unresolved.
     *
     * @param paths      the realized paths; empty when unresolved
     * @param unresolved whether the resolver could not answer
     */
    public record Footprint(Set<String> paths, boolean unresolved) {

        /** Normalizes a footprint. */
        public Footprint {
            paths = paths == null ? Set.of() : Set.copyOf(paths);
        }

        /**
         * @param paths the realized paths
         * @return a resolved footprint
         */
        public static Footprint resolved(Set<String> paths) {
            return new Footprint(paths, false);
        }

        /** @return an unresolved footprint */
        public static Footprint unresolvedFootprint() {
            return new Footprint(Set.of(), true);
        }
    }

    /**
     * All inputs of one admission.
     *
     * @param rows               the epic's rows
     * @param duplicatePositions the positions more than one row states
     * @param settings           the epic's settings
     * @param launchFacts        the launchability facts
     * @param declaredSurfaces   the resolved declared path sets by plan id
     * @param footprints         the running plans' realized footprints by plan id
     */
    @Builder
    public record Request(List<EpicQueueRow> rows, List<Integer> duplicatePositions, EpicSettings settings,
    EpicLaunchability.Facts launchFacts, Map<String, Set<String>> declaredSurfaces,
    Map<String, Footprint> footprints) {

        /** Normalizes the optional collections to empty ones. */
        public Request {
            rows = List.copyOf(Objects.requireNonNull(rows, "rows"));
            duplicatePositions = duplicatePositions == null ? List.of() : List.copyOf(duplicatePositions);
            Objects.requireNonNull(settings, "settings");
            Objects.requireNonNull(launchFacts, "launchFacts");
            declaredSurfaces = declaredSurfaces == null ? Map.of() : Map.copyOf(declaredSurfaces);
            footprints = footprints == null ? Map.of() : Map.copyOf(footprints);
        }
    }

    /**
     * One admitted row.
     *
     * @param planId   the row's plan id
     * @param position the row's position
     */
    public record Admitted(String planId, int position) {
    }

    /**
     * One waiting row.
     *
     * @param planId      the row's plan id
     * @param reason      why it waits
     * @param namedPlanId the plan the reason names, or {@code null}
     * @param detail      the finer detail, or {@code null}
     */
    @Builder
    public record Waiting(String planId, EpicLaunchability.WaitReason reason, @Nullable String namedPlanId,
    @Nullable String detail) {

        /** Validates the non-null components. */
        public Waiting {
            Objects.requireNonNull(planId, "planId");
            Objects.requireNonNull(reason, "reason");
        }
    }

    /**
     * The admissions and the waits of one run.
     *
     * @param admitted           the admitted rows, in admission order
     * @param waiting            every waiting row, the launchability waits first and then the scope and overlap waits
     *                           in the order of the admission, a row a running plan waits for before the others
     * @param duplicatePositions the duplicate positions reported
     */
    public record Decision(List<Admitted> admitted, List<Waiting> waiting, List<Integer> duplicatePositions) {
    }

    /**
     * Admits the launchable rows of one epic.
     *
     * @param request the admission inputs
     * @return the decision
     */
    public static Decision admit(Request request) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(request.settings(), "settings");
        var rowsById = new LinkedHashMap<String, EpicQueueRow>();
        for (var row : request.rows()) {
            rowsById.put(row.planId(), row);
        }
        var waiting = new ArrayList<Waiting>();
        var candidates = new ArrayList<EpicQueueRow>();
        for (var row : request.rows()) {
            if (row.status() != EpicQueueRow.Status.STAGED) {
                continue;
            }
            var verdict = EpicLaunchability.evaluate(row, rowsById, request.launchFacts());
            switch (verdict) {
                case EpicLaunchability.Waiting(var reason, var namedPlanId, var detail) -> waiting.add(
                        new Waiting(row.planId(), reason, namedPlanId, detail));
                case EpicLaunchability.Launchable _ -> candidates.add(row);
            }
        }
        var running = new ArrayList<EpicQueueRow>();
        for (var row : request.rows()) {
            if (row.status().countsTowardParallelizationScope()) {
                running.add(row);
            }
        }
        var awaited = candidates.stream().filter(candidate -> !racing(candidate, request, running).equals(running))
                .map(EpicQueueRow::planId).collect(Collectors.toSet());
        candidates.sort(Comparator.comparing((EpicQueueRow candidate) -> !awaited.contains(candidate.planId()))
                .thenComparingInt(EpicQueueRow::position).thenComparing(EpicQueueRow::planId));
        var admitted = new ArrayList<Admitted>();
        for (var candidate : candidates) {
            var racing = racing(candidate, request, running);
            var overlapWith = overlapViolation(candidate, request, racing);
            if (overlapWith != null) {
                waiting.add(new Waiting(candidate.planId(), EpicLaunchability.WaitReason.OVERLAP, overlapWith,
                        "overlap_over_limit"));
            } else if (racing.size() >= request.settings().parallelizationScope()) {
                waiting.add(new Waiting(candidate.planId(), EpicLaunchability.WaitReason.SCOPE, null,
                        "scope_full"));
            } else {
                admitted.add(new Admitted(candidate.planId(), candidate.position()));
                running.add(candidate);
            }
        }
        return new Decision(admitted, waiting, request.duplicatePositions());
    }

    /**
     * The running rows a candidate is held against, for the scope and for the overlap alike: every one but those that
     * rely on the candidate, directly or through other rows. Such a row waits for the candidate, so it neither fills
     * the candidate's slot nor races with it.
     */
    private static List<EpicQueueRow> racing(EpicQueueRow candidate, Request request, List<EpicQueueRow> running) {
        return running.stream()
                .filter(row -> !EpicStagingCheck.dependsOn(request.rows(), row.planId(), candidate.planId())).toList();
    }

    private static @Nullable String overlapViolation(EpicQueueRow candidate, Request request,
            List<EpicQueueRow> racing) {
        var candidateSurface = declaredPaths(candidate, request);
        for (var runningRow : racing) {
            var footprint = request.footprints().get(runningRow.planId());
            Set<String> compared;
            if (footprint == null || footprint.unresolved()) {
                compared = declaredPaths(runningRow, request);
            } else {
                compared = footprint.paths();
            }
            var shared = new TreeSet<>(candidateSurface);
            shared.retainAll(compared);
            if (shared.size() > request.settings().overlapMaxFiles()) {
                return runningRow.planId();
            }
        }
        return null;
    }

    private static Set<String> declaredPaths(EpicQueueRow row, Request request) {
        var supplied = request.declaredSurfaces().get(row.planId());
        if (supplied != null) {
            return supplied;
        }
        return Set.copyOf(row.declaredSurface().paths());
    }
}
