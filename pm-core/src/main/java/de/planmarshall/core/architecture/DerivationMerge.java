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

import de.planmarshall.core.domain.DiagnosticText;
import de.planmarshall.core.domain.NonRunReason;
import de.planmarshall.core.domain.RawEdge;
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
 * every map is a {@link TreeMap}, the merged edges are sorted by {@code (from, to)} and the reports by resolver id, so
 * two runs over the same input serialise byte-identically while every resolver id is unique. A duplicate id keeps the
 * first registration, so which of two colliding registrations survives is the caller's order; that is the one place the
 * result depends on it.
 * <p>
 * The merge itself never throws on a producer's output. {@link #invoke(ResolverCall, WorkspaceDiscoveryContext)} is the
 * one adapter from a resolver call to a result, folding a thrown {@link ResolverException}, a thrown unchecked
 * {@link RuntimeException}, a {@code null} result and a result of another resolver id into an
 * {@link ResolverStatus#ERROR} report with a single-line, sanitised and bounded note while the siblings still
 * contribute.
 *
 * @since 0.1
 */
public final class DerivationMerge {

    private static final String MERGE_NOTE = MergeDiagnostics.NOTE;

    /** The order of the merged edges and of every edge-keyed map. */
    private static final Comparator<EdgeKey> EDGE_KEY_ORDER =
            Comparator.comparing(EdgeKey::from).thenComparing(EdgeKey::to);

    /** The direction of one candidate edge, the key the merge unions by. */
    private record EdgeKey(String from, String to) {
    }

    /** The admission of one candidate: its key, or the note that states why the merge dropped it. */
    private record CandidateAdmission(@Nullable EdgeKey key, @Nullable String note) {

        static CandidateAdmission admitted(EdgeKey key) {
            return new CandidateAdmission(key, null);
        }

        static CandidateAdmission dropped(String note) {
            return new CandidateAdmission(null, note);
        }
    }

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
     * Invokes one resolver and folds its failure into an {@link ResolverStatus#ERROR} result (rule 5): a thrown
     * {@link ResolverException}, a thrown unchecked {@link RuntimeException}, a {@code null} result and a result of
     * another resolver id each answer an {@code ERROR} result under the called resolver's id, with a single-line,
     * sanitised and bounded note and zero edges. The result counts as dispatched; the merge never aborts.
     * <p>
     * The catch of {@code RuntimeException} is the last-resort handler the specification names (Domain Extensions §
     * Edge Derivation Merge, rule 5); it never reaches {@code Throwable}, so an {@code Error} is not contained.
     *
     * @param call    the resolver call to invoke
     * @param context the workspace the resolver reads
     * @return the resolver's own result, or the error result that stands for its failure
     */
    @SuppressWarnings({"java:S112", "java:S2583"}) // the specification names the RuntimeException handler and the null return check (rule 5)
    public static ResolverExecutionResult invoke(ResolverCall call, WorkspaceDiscoveryContext context) {
        Objects.requireNonNull(call, "call");
        Objects.requireNonNull(context, "context");
        var resolverId = call.resolverId();
        ResolverExecutionResult result;
        try {
            result = call.deriveEdges(context);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (ResolverException exception) {
            return error(resolverId, "deriveEdges() failed: " + sanitize(exception));
        } catch (RuntimeException failure) {
            return error(resolverId, "deriveEdges() failed: " + MergeDiagnostics.sanitize(failure));
        }
        if (result == null) {
            return error(resolverId, "deriveEdges() returned null");
        }
        if (!resolverId.equals(result.resolverId())) {
            return error(resolverId, "deriveEdges() returned result of resolver id '"
                    + MergeDiagnostics.echo(result.resolverId()) + "' instead of '"
                    + MergeDiagnostics.echo(resolverId) + "'");
        }
        return result;
    }

    private static ResolverExecutionResult error(String resolverId, String detail) {
        return new ResolverExecutionResult(resolverId, ResolverStatus.ERROR, NonRunReason.NONE, null, List.of(),
                List.of(DiagnosticText.sanitize(MERGE_NOTE + detail)));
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

        Map<EdgeKey, TreeSet<String>> provenance = new TreeMap<>(EDGE_KEY_ORDER);
        Map<EdgeKey, Map<String, TreeSet<String>>> details = new TreeMap<>(EDGE_KEY_ORDER);
        Map<String, ResolverStatusReport> reports = new TreeMap<>();
        Map<String, List<String>> duplicateNotes = new TreeMap<>();

        for (var result : results) {
            if (reports.containsKey(result.resolverId())) {
                duplicateNotes.computeIfAbsent(result.resolverId(), id -> new ArrayList<>())
                        .add(MERGE_NOTE + "dropped duplicate registration of resolver id '"
                                + MergeDiagnostics.echo(result.resolverId())
                                + "' (status " + result.status() + ") - the first registration wins");
            } else {
                reports.put(result.resolverId(), register(result, knownModules, provenance, details));
            }
        }
        duplicateNotes.forEach((id, extra) -> reports.computeIfPresent(id, (ignored, report) -> withNotes(report, extra)));

        List<MergedDependencyEdge> mergedEdges = provenance.entrySet().stream()
                .map(entry -> new MergedDependencyEdge(entry.getKey().from(), entry.getKey().to(),
                        List.copyOf(entry.getValue()), detailsOf(details.get(entry.getKey()))))
                .toList();

        var dispatched = (int) reports.values().stream().filter(ResolverStatusReport::dispatched).count();
        return new DerivationMergeResult(mergedEdges, List.copyOf(reports.values()), dispatched);
    }

    /**
     * Registers one resolver result: its own report, with the candidates it contributes folded into the merge's maps.
     *
     * @param result       the resolver result
     * @param knownModules the discovered module ids
     * @param provenance   the contributing resolver ids per edge key, accumulated
     * @param details      the producer details per edge key and resolver id, accumulated
     * @return the resolver's report
     */
    private static ResolverStatusReport register(ResolverExecutionResult result, Set<String> knownModules,
            Map<EdgeKey, TreeSet<String>> provenance, Map<EdgeKey, Map<String, TreeSet<String>>> details) {
        List<String> notes = new ArrayList<>(result.notes());
        if (result.status() != ResolverStatus.RAN) {
            if (!result.edges().isEmpty()) {
                notes.add(MERGE_NOTE + "dropped " + result.edges().size()
                        + " candidate(s) of a resolver that did not run (status " + result.status() + ")");
            }
            return new ResolverStatusReport(result.resolverId(), result.status(), result.nonRunReason(),
                    result.diagnosticMessage(), 0, List.copyOf(notes));
        }
        Set<EdgeKey> contributed = new TreeSet<>(EDGE_KEY_ORDER);
        for (var edge : result.edges()) {
            var admission = admit(edge, knownModules);
            if (admission.key() == null) {
                notes.add(admission.note());
            } else {
                contributed.add(admission.key());
                foldIn(admission.key(), result.resolverId(), edge, provenance, details);
            }
        }
        return new ResolverStatusReport(result.resolverId(), ResolverStatus.RAN, NonRunReason.NONE,
                result.diagnosticMessage(), contributed.size(), List.copyOf(notes));
    }

    /**
     * @param edge         the candidate the resolver submitted
     * @param knownModules the discovered module ids
     * @return the admitted edge key, or the note that states why the candidate is dropped
     */
    private static CandidateAdmission admit(RawEdge edge, Set<String> knownModules) {
        if (edge.fromModule() == null || edge.toModule() == null) {
            return CandidateAdmission.dropped(MERGE_NOTE + "dropped malformed candidate "
                    + MergeDiagnostics.echo(String.valueOf(edge))
                    + " - not a (from, to) pair of module names");
        }
        if (edge.fromModule().equals(edge.toModule())) {
            return CandidateAdmission.dropped(MERGE_NOTE + "dropped self-edge ("
                    + MergeDiagnostics.echo(edge.fromModule()) + " -> "
                    + MergeDiagnostics.echo(edge.toModule()) + ") - a module does not depend on itself");
        }
        List<String> unknown = new ArrayList<>();
        if (!knownModules.contains(edge.fromModule())) {
            unknown.add(MergeDiagnostics.echo(edge.fromModule()));
        }
        if (!knownModules.contains(edge.toModule())) {
            unknown.add(MergeDiagnostics.echo(edge.toModule()));
        }
        if (!unknown.isEmpty()) {
            return CandidateAdmission.dropped(MERGE_NOTE + "dropped edge ("
                    + MergeDiagnostics.echo(edge.fromModule()) + " -> "
                    + MergeDiagnostics.echo(edge.toModule())
                    + ") - unknown module endpoint(s): " + String.join(", ", unknown));
        }
        return CandidateAdmission.admitted(new EdgeKey(edge.fromModule(), edge.toModule()));
    }

    /**
     * Folds one admitted candidate into the merge's maps.
     *
     * @param key        the admitted edge key
     * @param resolverId the producing resolver id
     * @param edge       the candidate, which may carry a producer detail
     * @param provenance the contributing resolver ids per edge key, accumulated
     * @param details    the producer details per edge key and resolver id, accumulated
     */
    private static void foldIn(EdgeKey key, String resolverId, RawEdge edge,
            Map<EdgeKey, TreeSet<String>> provenance, Map<EdgeKey, Map<String, TreeSet<String>>> details) {
        provenance.computeIfAbsent(key, ignored -> new TreeSet<>()).add(resolverId);
        if (edge.detail() != null && !edge.detail().isBlank()) {
            details.computeIfAbsent(key, ignored -> new TreeMap<>())
                    .computeIfAbsent(resolverId, id -> new TreeSet<>())
                    .add(edge.detail());
        }
    }

    /**
     * @param report the surviving report of a duplicated resolver id
     * @param extra  the notes that name the dropped duplicate
     * @return the report with the extra notes appended after its own
     */
    private static ResolverStatusReport withNotes(ResolverStatusReport report, List<String> extra) {
        List<String> notes = new ArrayList<>(report.notes());
        notes.addAll(extra);
        return new ResolverStatusReport(report.resolverId(), report.status(), report.nonRunReason(),
                report.diagnosticMessage(), report.contributedEdgeCount(), List.copyOf(notes));
    }

    /**
     * @param perResolver the producer details per resolver id, or {@code null} where the edge carries none
     * @return the details ordered by resolver id, unmodifiable; empty where the edge carries none
     */
    private static Map<String, List<String>> detailsOf(@Nullable Map<String, TreeSet<String>> perResolver) {
        var ordered = new TreeMap<String, List<String>>();
        if (perResolver != null) {
            perResolver.forEach((resolverId, lines) -> ordered.put(resolverId, List.copyOf(lines)));
        }
        return Collections.unmodifiableSortedMap(ordered);
    }
}
