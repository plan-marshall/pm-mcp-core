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

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import de.planmarshall.core.store.EpicQueueRow;
import lombok.experimental.UtilityClass;

/**
 * The staging-time surface check of one epic (Model Work § Staging-Time Surface Disjointness, item 2): a candidate
 * row's declared surface is compared, under the epic lock the caller holds, with the surface of every other
 * non-terminal row of the same epic, and the write is refused {@code surface_overlap} when the two overlap and are not
 * ordered through {@code prerequisites}.
 * <p>
 * Two surfaces overlap in the tracked files both match plus the untracked entries they share. An overlap is admitted
 * only when one row depends, transitively over {@code prerequisites}, on the other, so it can only start after the other
 * reached {@code terminal.shipped}; an unordered overlap is refused naming the overlapping plans and paths and its
 * recovery. A member ordered with the candidate in either direction is never compared, so an undeclarable surface of an
 * ordered member refuses no candidate. The scan evaluates every unordered member instead of returning at the first one:
 * one refusal names every member whose surface cannot be evaluated together with every overlap it found, so a single
 * refusal carries the whole recovery. An undeclarable surface is never read as empty or disjoint, and a refusal names
 * the row to repair — the candidate's own {@code surface_undeclared} keeps its code, a member's row is named among the
 * refused plans. The population is exactly the rows handed in, filtered to the live states of the closed vocabulary: a
 * terminal row, a transferred row and the epic's own archive are never members (PM-WATCH-DISP-16). The check carries no
 * epic identity; the caller reads one epic's queue, so a row of another epic's ledger is never handed in, and that read
 * is the boundary.
 * <p>
 * The check carries no lock and writes nothing: the caller holds the epic lock and writes the row only when the check
 * admits it. {@link #sharedFileCount(DeclaredSurface, DeclaredSurface)} is the value the admission compares with the
 * epic's {@code overlap_max_files}.
 *
 * @since 0.1
 */
@UtilityClass
public class EpicStagingCheck {

    /** The refusal of an overlap between two rows not ordered through prerequisites. */
    public static final String SURFACE_OVERLAP = "surface_overlap";

    /** The recovery an overlap refusal names. */
    public static final String RECOVERY = "re-cut the plans or declare the ordering";

    /** The recovery an undeclarable-surface refusal names. */
    public static final String UNDECLARED_RECOVERY = "declare a tracked path or module";

    /**
     * @param candidate the row to write, its declared surface not yet resolved
     * @param epicRows  the rows of the same epic the caller read, terminal rows included
     * @param view      the workspace the surfaces are resolved against
     * @return {@link Outcome.Admitted} when the write may proceed, or the refusal naming its plans and paths
     */
    public static Outcome check(EpicQueueRow candidate, List<EpicQueueRow> epicRows, WorkspaceView view) {
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(epicRows, "epicRows");
        Objects.requireNonNull(view, "view");
        return switch (DeclaredSurface.resolve(view, candidate.declaredSurface())) {
            case DeclaredSurface.Undeclared(String refusal, Set<String> entries) ->
                new Outcome.Refused(refusal, List.of(candidate.planId()), entries);
            case DeclaredSurface.Resolved(DeclaredSurface candidateSurface) ->
                checkAgainst(candidateSurface, candidate, epicRows, view);
        };
    }

    private static Outcome checkAgainst(DeclaredSurface candidateSurface, EpicQueueRow candidate,
            List<EpicQueueRow> epicRows, WorkspaceView view) {
        var graph = prerequisites(epicRows, candidate);
        var overlappingPlans = new TreeSet<String>();
        var overlappingPaths = new TreeSet<String>();
        var undeclarablePlans = new TreeSet<String>();
        var undeclarablePaths = new TreeSet<String>();
        for (var row : epicRows) {
            if (row.planId().equals(candidate.planId()) || row.status().partition() != EpicQueueRow.Partition.LIVE) {
                continue;
            }
            if (ordered(graph, candidate.planId(), row.planId()) || ordered(graph, row.planId(), candidate.planId())) {
                continue;
            }
            switch (DeclaredSurface.resolve(view, row.declaredSurface())) {
                case DeclaredSurface.Undeclared(String _, Set<String> entries) -> {
                    undeclarablePlans.add(row.planId());
                    undeclarablePaths.addAll(entries);
                }
                case DeclaredSurface.Resolved(DeclaredSurface other) -> {
                    var shared = candidateSurface.overlap(other);
                    if (!shared.isEmpty()) {
                        overlappingPlans.add(row.planId());
                        overlappingPaths.addAll(shared);
                    }
                }
            }
        }
        if (!overlappingPlans.isEmpty()) {
            return new Outcome.Refused(SURFACE_OVERLAP, refusedPlans(overlappingPlans, undeclarablePlans),
                    refusedPaths(overlappingPaths, undeclarablePaths));
        }
        if (!undeclarablePlans.isEmpty()) {
            return new Outcome.Refused(DeclaredSurface.SURFACE_UNDECLARED, List.copyOf(undeclarablePlans),
                    undeclarablePaths);
        }
        return new Outcome.Admitted();
    }

    private static List<String> refusedPlans(Set<String> overlappingPlans, Set<String> undeclarablePlans) {
        var plans = new TreeSet<>(overlappingPlans);
        plans.addAll(undeclarablePlans);
        return List.copyOf(plans);
    }

    private static Set<String> refusedPaths(Set<String> overlappingPaths, Set<String> undeclarablePaths) {
        var paths = new TreeSet<>(overlappingPaths);
        paths.addAll(undeclarablePaths);
        return paths;
    }

    /**
     * @param first  one resolved surface
     * @param second another resolved surface
     * @return the number of paths the two surfaces share, the value the admission compares with
     *         {@code overlap_max_files}
     */
    public static int sharedFileCount(DeclaredSurface first, DeclaredSurface second) {
        Objects.requireNonNull(first, "first");
        return first.sharedFileCount(second);
    }

    private static Map<String, Set<String>> prerequisites(List<EpicQueueRow> rows, EpicQueueRow candidate) {
        var graph = new HashMap<String, Set<String>>();
        for (var row : rows) {
            graph.put(row.planId(), new TreeSet<>(row.prerequisites()));
        }
        graph.put(candidate.planId(), new TreeSet<>(candidate.prerequisites()));
        return graph;
    }

    private static boolean ordered(Map<String, Set<String>> graph, String from, String to) {
        var visited = new HashSet<String>();
        var pending = new ArrayDeque<>(graph.getOrDefault(from, Set.of()));
        while (!pending.isEmpty()) {
            var current = pending.poll();
            if (current.equals(to)) {
                return true;
            }
            if (visited.add(current)) {
                pending.addAll(graph.getOrDefault(current, Set.of()));
            }
        }
        return false;
    }

    /** The outcome of the staging check. */
    public sealed interface Outcome permits Outcome.Admitted, Outcome.Refused {

        /** The write may proceed: no unordered overlap was found. */
        record Admitted() implements Outcome {
        }

        /**
         * The write is refused.
         *
         * @param refusal the refusal code, {@code surface_overlap} or {@code surface_undeclared}
         * @param plans   every plan the refusal names, sorted: the overlapping plans and the member rows whose surface
         *                cannot be evaluated, or the candidate for its own undeclarable surface
         * @param paths   the overlapping or offending paths, sorted
         */
        record Refused(String refusal, List<String> plans, Set<String> paths) implements Outcome {

            /**
             * @throws NullPointerException if a component is {@code null}
             */
            public Refused {
                Objects.requireNonNull(refusal, "refusal");
                plans = List.copyOf(Objects.requireNonNull(plans, "plans"));
                paths = Set.copyOf(Objects.requireNonNull(paths, "paths"));
            }

            /** @return the recovery the refusal names */
            public String recovery() {
                return SURFACE_OVERLAP.equals(refusal) ? RECOVERY : UNDECLARED_RECOVERY;
            }
        }
    }
}
