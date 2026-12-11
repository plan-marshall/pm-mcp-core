/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.domain.NonRunReason;
import de.planmarshall.core.domain.ResolverException;
import de.planmarshall.core.domain.ResolverExecutionResult;
import de.planmarshall.core.domain.ResolverStatus;
import de.planmarshall.core.domain.WorkspaceDiscoveryContext;

/**
 * The provenance-preserving merge of the Axis-C edge derivations (Domain Extensions § Edge Derivation Merge, rules 1 to 8).
 * <p>
 * The merge is the only place that decides what an edge is worth: a resolver is invoked by its explicit id, the union of
 * one directed edge is idempotent, and every candidate the merge drops is recorded as a {@code merge: } note on the
 * producing resolver's report, so a drop is never silent and never confusable with a note of the producer itself.
 * <p>
 * A resolver that cannot run is never mistaken for a clean scan: {@link ResolverStatus#NOT_RUN} and
 * {@link ResolverStatus#NOT_DISPATCHED} carry their {@link NonRunReason}, {@link ResolverStatus#ERROR} carries the
 * sanitised failure, and every one of them reports zero edges. Two runs over the same input serialise byte-identically:
 * every map is a {@link TreeMap}, the merged edges are sorted by {@code (from, to)} and the reports by resolver id.
 * <p>
 * The merge itself never throws on a producer's output. {@link #invoke(ResolverCall, WorkspaceDiscoveryContext)} is the
 * one adapter from a resolver call to a result, folding a thrown {@link ResolverException} into an
 * {@link ResolverStatus#ERROR} report while the siblings still contribute.
 *
 * @since 0.1
 */
public final class DerivationMerge {

    private static final String MERGE_NOTE = MergeDiagnostics.NOTE;

    /**
     * One merged directed edge (Domain Extensions § Edge Derivation Merge, rule 2).
     *
     * @param fromModule       the module the edge starts at
     * @param toModule         the module the edge points at
     * @param resolverIds      the sorted union of the contributing resolver ids
     * @param detailsByResolver the producer details per contributing resolver, ordered by resolver id
     */
    @Builder
    public record MergedDependencyEdge(String fromModule, String toModule, List<String> resolverIds,
    Map<String, List<String>> detailsByResolver) {

        /**
         * @throws NullPointerException if a member is {@code null}
         */
        public MergedDependencyEdge {
            Objects.requireNonNull(fromModule, "fromModule");
            Objects.requireNonNull(toModule, "toModule");
            resolverIds = List.copyOf(new TreeSet<>(Objects.requireNonNull(resolverIds, "resolverIds")));
            detailsByResolver = orderedDetails(detailsByResolver);
        }
    }

    /**
     * One resolver's report inside the merge result (Domain Extensions § Edge Derivation Merge, rules 3 to 7).
     *
     * @param resolverId           the resolver id the report belongs to
     * @param status               the resolver's status
     * @param nonRunReason         why the resolver did not run; {@code NONE} when it ran
     * @param diagnosticMessage    what the resolver observed; {@code null} where it states nothing
     * @param contributedEdgeCount the distinct accepted {@code (from, to)} pairs the resolver contributed
     * @param notes                the resolver's own notes, followed by the {@code merge: } drop notes
     */
    @Builder
    public record ResolverStatusReport(String resolverId, ResolverStatus status, NonRunReason nonRunReason,
    @Nullable String diagnosticMessage, int contributedEdgeCount, List<String> notes) {

        /**
         * @throws NullPointerException     if a member other than the diagnostic message is {@code null}
         * @throws IllegalArgumentException if the contributed edge count is negative
         */
        public ResolverStatusReport {
            Objects.requireNonNull(resolverId, "resolverId");
            Objects.requireNonNull(status, "status");
            Objects.requireNonNull(nonRunReason, "nonRunReason");
            if (contributedEdgeCount < 0) {
                throw new IllegalArgumentException(
                        "A resolver contributes no negative edge count: " + contributedEdgeCount);
            }
            notes = List.copyOf(Objects.requireNonNull(notes, "notes"));
        }

        /** @return whether the resolver was dispatched, which excludes {@link ResolverStatus#NOT_DISPATCHED} */
        public boolean dispatched() {
            return status != ResolverStatus.NOT_DISPATCHED;
        }
    }

    /**
     * The result of one merge (Domain Extensions § Edge Derivation Merge, rule 7).
     *
     * @param edges                   the merged edges, sorted by {@code (from, to)}
     * @param resolverReports         the per-resolver reports, sorted by resolver id
     * @param dispatchedResolverCount the number of resolvers that were dispatched, which excludes the
     *                                {@link ResolverStatus#NOT_DISPATCHED} reports
     */
    public record DerivationMergeResult(List<MergedDependencyEdge> edges, List<ResolverStatusReport> resolverReports,
    int dispatchedResolverCount) {

        /**
         * @throws NullPointerException     if a member is {@code null}
         * @throws IllegalArgumentException if the dispatched resolver count is negative
         */
        public DerivationMergeResult {
            edges = List.copyOf(Objects.requireNonNull(edges, "edges")).stream()
                    .sorted(Comparator.comparing(MergedDependencyEdge::fromModule)
                            .thenComparing(MergedDependencyEdge::toModule))
                    .toList();
            resolverReports = List.copyOf(Objects.requireNonNull(resolverReports, "resolverReports")).stream()
                    .sorted(Comparator.comparing(ResolverStatusReport::resolverId))
                    .toList();
            if (dispatchedResolverCount < 0) {
                throw new IllegalArgumentException(
                        "A merge dispatches no negative resolver count: " + dispatchedResolverCount);
            }
        }
    }

    /**
     * Invokes one resolver and folds its failure into an {@link ResolverStatus#ERROR} result (rule 5): the note carries
     * the simple class name and the message, single-line and bounded, and never a stack trace. The result counts as
     * dispatched; the merge never aborts.
     *
     * @param call    the resolver call to invoke
     * @param context the workspace the resolver reads
     * @return the resolver's own result, or the error result that stands for its thrown failure
     */
    public static ResolverExecutionResult invoke(ResolverCall call, WorkspaceDiscoveryContext context) {
        Objects.requireNonNull(call, "call");
        Objects.requireNonNull(context, "context");
        try {
            return call.deriveEdges(context);
        } catch (ResolverException exception) {
            return new ResolverExecutionResult(call.resolverId(), ResolverStatus.ERROR, NonRunReason.NONE, null,
                    List.of(), List.of(MERGE_NOTE + "deriveEdges() failed: " + sanitize(exception)));
        }
    }

    /**
     * @param exception the failure of a resolver
     * @return the simple class name and the single-line message, bounded to 200 characters, never a stack trace
     */
    static String sanitize(ResolverException exception) {
        return MergeDiagnostics.sanitize(exception);
    }

    /**
     * Merges the reports of the resolvers of one workspace (rules 1 to 7).
     *
     * @param knownModules the module ids discovery found; an edge naming another module is dropped and reported
     * @param results      the resolver results, in any order
     * @return the merged edges and the per-resolver reports, both in their specified order
     */
    public DerivationMergeResult merge(Set<String> knownModules, List<ResolverExecutionResult> results) {
        Objects.requireNonNull(knownModules, "knownModules");
        Objects.requireNonNull(results, "results");

        record EdgeKey(String from, String to) implements Comparable<EdgeKey> {

            @Override
            public int compareTo(EdgeKey other) {
                var byFrom = from.compareTo(other.from);
                return byFrom != 0 ? byFrom : to.compareTo(other.to);
            }
        }

        Map<EdgeKey, TreeSet<String>> provenance = new TreeMap<>();
        Map<EdgeKey, Map<String, TreeSet<String>>> details = new TreeMap<>();
        Map<String, ResolverStatusReport> reports = new TreeMap<>();
        Map<String, List<String>> duplicateNotes = new TreeMap<>();

        for (var result : results) {
            if (reports.containsKey(result.resolverId())) {
                duplicateNotes.computeIfAbsent(result.resolverId(), id -> new ArrayList<>())
                        .add(MERGE_NOTE + "dropped duplicate registration of resolver id '" + result.resolverId()
                                + "' (status " + result.status() + ") - the first registration wins");
                continue;
            }
            List<String> notes = new ArrayList<>(result.notes());
            if (result.status() != ResolverStatus.RAN) {
                if (!result.edges().isEmpty()) {
                    notes.add(MERGE_NOTE + "dropped " + result.edges().size()
                            + " candidate(s) of a resolver that did not run (status " + result.status() + ")");
                }
                reports.put(result.resolverId(), new ResolverStatusReport(result.resolverId(), result.status(),
                        result.nonRunReason(), result.diagnosticMessage(), 0, List.copyOf(notes)));
                continue;
            }
            Set<EdgeKey> contributed = new TreeSet<>();
            for (var edge : result.edges()) {
                if (edge.fromModule() == null || edge.toModule() == null) {
                    notes.add(MERGE_NOTE + "dropped malformed candidate " + edge
                            + " - not a (from, to) pair of module names");
                    continue;
                }
                if (edge.fromModule().equals(edge.toModule())) {
                    notes.add(MERGE_NOTE + "dropped self-edge (" + edge.fromModule() + " -> " + edge.toModule()
                            + ") - a module does not depend on itself");
                    continue;
                }
                List<String> unknown = new ArrayList<>();
                if (!knownModules.contains(edge.fromModule())) {
                    unknown.add(edge.fromModule());
                }
                if (!knownModules.contains(edge.toModule())) {
                    unknown.add(edge.toModule());
                }
                if (!unknown.isEmpty()) {
                    notes.add(MERGE_NOTE + "dropped edge (" + edge.fromModule() + " -> " + edge.toModule()
                            + ") - unknown module endpoint(s): " + String.join(", ", unknown));
                    continue;
                }
                var key = new EdgeKey(edge.fromModule(), edge.toModule());
                contributed.add(key);
                provenance.computeIfAbsent(key, ignored -> new TreeSet<>()).add(result.resolverId());
                if (edge.detail() != null && !edge.detail().isBlank()) {
                    details.computeIfAbsent(key, ignored -> new TreeMap<>())
                            .computeIfAbsent(result.resolverId(), id -> new TreeSet<>())
                            .add(edge.detail());
                }
            }
            reports.put(result.resolverId(), new ResolverStatusReport(result.resolverId(), ResolverStatus.RAN,
                    NonRunReason.NONE, result.diagnosticMessage(), contributed.size(), List.copyOf(notes)));
        }

        duplicateNotes.forEach((id, extra) -> reports.computeIfPresent(id, (ignored, report) -> {
            List<String> notes = new ArrayList<>(report.notes());
            notes.addAll(extra);
            return new ResolverStatusReport(report.resolverId(), report.status(), report.nonRunReason(),
                    report.diagnosticMessage(), report.contributedEdgeCount(), List.copyOf(notes));
        }));

        List<MergedDependencyEdge> mergedEdges = provenance.entrySet().stream()
                .map(entry -> {
                    var key = entry.getKey();
                    Map<String, List<String>> detailsByResolver = new TreeMap<>();
                    details.getOrDefault(key, Map.of())
                            .forEach((resolverId, lines) -> detailsByResolver.put(resolverId, List.copyOf(lines)));
                    return new MergedDependencyEdge(key.from(), key.to(), List.copyOf(entry.getValue()),
                            detailsByResolver);
                })
                .toList();

        var dispatched = (int) reports.values().stream().filter(ResolverStatusReport::dispatched).count();

        return new DerivationMergeResult(mergedEdges, List.copyOf(reports.values()), dispatched);
    }

    /**
     * @param details the producer details per resolver id, in any order
     * @return the same details ordered by resolver id, unmodifiable, with each line list unmodifiable
     */
    private static Map<String, List<String>> orderedDetails(Map<String, List<String>> details) {
        var ordered = new TreeMap<String, List<String>>();
        Objects.requireNonNull(details, "detailsByResolver")
                .forEach((resolverId, lines) -> ordered.put(resolverId, List.copyOf(lines)));
        return Collections.unmodifiableSortedMap(ordered);
    }
}
