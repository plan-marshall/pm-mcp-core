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


import lombok.experimental.UtilityClass;

import de.planmarshall.core.store.EpicQueueRow;

/**
 * The staging-time surface check of one epic (Model Work § Staging-Time Surface Disjointness, item 2): a candidate
 * row's declared surface is compared, under the epic lock the caller holds, with the surface of every other
 * non-terminal row of the same epic that is not ordered with the candidate, and the write is refused
 * {@code surface_overlap} when the two overlap and are not ordered through {@code prerequisites}.
 * <p>
 * Two surfaces overlap in the tracked files both match plus the untracked entries they share. An overlap is admitted
 * only when one row depends, transitively over {@code prerequisites}, on the other, so it can only start after the other
 * reached {@code terminal.shipped}; an unordered overlap is refused naming the overlapping plans and paths and its
 * recovery. A member ordered with the candidate in either direction is never compared, so an undeclarable surface of an
 * ordered member refuses no candidate. The scan evaluates every unordered member instead of returning at the first one:
 * one refusal names every member whose surface cannot be evaluated together with every overlap it found, with every
 * offending entry, so one repair pass covers the population. An undeclarable surface is never read as empty or disjoint,
 * and a refusal names the row to repair — the candidate's own {@code surface_undeclared} keeps its code, a member's row
 * is named among the refused plans. The population is the {@link EpicPopulation} the caller hands in: it names the epic
 * being staged into and carries the rows the caller read, terminal rows included, because the prerequisite graph is built
 * from all of them. Only the comparison is filtered to the live states of the closed vocabulary, so a terminal row, a
 * transferred row and the epic's own archive are never compared (PM-WATCH-DISP-16). A row the population attributes to
 * another epic is refused {@code foreign_population_row} before anything is compared, because the check covers one epic.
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

    /** The refusal of a population that holds a row of another epic. */
    public static final String FOREIGN_POPULATION_ROW = "foreign_population_row";

    /** The recovery an overlap refusal names. */
    public static final String RECOVERY = "re-cut the plans or declare the ordering";

    /** The recovery an undeclarable-surface refusal names. */
    public static final String UNDECLARED_RECOVERY = "declare a tracked path or module";

    /** The recovery a foreign-population-row refusal names. */
    public static final String FOREIGN_RECOVERY = "hand in the rows of this epic's queue";

    /**
     * @param candidate  the row to write, its declared surface not yet resolved
     * @param population the epic's identity and the rows the caller read from its queue, terminal rows included
     * @param view       the workspace the surfaces are resolved against
     * @return {@link Outcome.Admitted} when the write may proceed, or the refusal naming its plans and paths
     */
    public static Outcome check(EpicQueueRow candidate, EpicPopulation population, WorkspaceView view) {
        Objects.requireNonNull(candidate, "candidate");
        Objects.requireNonNull(population, "population");
        Objects.requireNonNull(view, "view");
        var foreign = population.foreignMembers();
        if (!foreign.isEmpty()) {
            var plans = new TreeSet<String>();
            for (var member : foreign) {
                plans.add(member.row().planId());
            }
            return new Outcome.Refused(FOREIGN_POPULATION_ROW, List.copyOf(plans), Set.of());
        }
        return switch (DeclaredSurface.resolve(view, candidate.declaredSurface())) {
            case DeclaredSurface.Undeclared(String refusal, Set<String> entries) ->
                new Outcome.Refused(refusal, List.of(candidate.planId()), entries);
            case DeclaredSurface.Resolved(DeclaredSurface candidateSurface) ->
                checkAgainst(candidateSurface, candidate, population.rows(), view);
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
            if (!isMember(graph, candidate, row)) {
                continue;
            }
            switch (DeclaredSurface.resolve(view, row.declaredSurface())) {
                case DeclaredSurface.Undeclared(_, Set<String> entries) -> {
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

    private static boolean isMember(Map<String, Set<String>> graph, EpicQueueRow candidate, EpicQueueRow row) {
        return !row.planId().equals(candidate.planId())
                && row.status().partition() == EpicQueueRow.Partition.LIVE
                && !ordered(graph, candidate.planId(), row.planId())
                && !ordered(graph, row.planId(), candidate.planId());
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

    /**
     * @param rows   the epic's rows, whose {@code prerequisites} are the ordering
     * @param first  one plan of the epic
     * @param second another plan of the epic
     * @return whether one of the two depends, transitively over {@code prerequisites}, on the other, so the two
     *         surfaces cannot race
     */
    static boolean orderedEitherWay(List<EpicQueueRow> rows, String first, String second) {
        return dependsOn(rows, first, second) || dependsOn(rows, second, first);
    }

    /**
     * @param rows  the epic's rows, whose {@code prerequisites} are the ordering
     * @param plan  one plan of the epic
     * @param other another plan of the epic
     * @return whether the first depends, transitively over {@code prerequisites}, on the other
     */
    static boolean dependsOn(List<EpicQueueRow> rows, String plan, String other) {
        var graph = new HashMap<String, Set<String>>();
        for (var row : rows) {
            graph.put(row.planId(), new TreeSet<>(row.prerequisites()));
        }
        return ordered(graph, plan, other);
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
         * @param refusal the refusal code, {@code surface_overlap}, {@code surface_undeclared} or
         *                {@code foreign_population_row}
         * @param plans   every plan the refusal names, sorted: the overlapping plans and the member rows whose surface
         *                cannot be evaluated, or the candidate for its own undeclarable surface, or the rows of another
         *                epic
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
                if (SURFACE_OVERLAP.equals(refusal)) {
                    return RECOVERY;
                }
                return FOREIGN_POPULATION_ROW.equals(refusal) ? FOREIGN_RECOVERY : UNDECLARED_RECOVERY;
            }
        }
    }
}
