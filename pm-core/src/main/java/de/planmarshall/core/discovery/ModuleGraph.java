/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import de.planmarshall.core.architecture.DerivationMerge.DerivationMergeResult;
import de.planmarshall.core.architecture.DerivationMerge.MergedDependencyEdge;
import de.planmarshall.core.architecture.DerivationMerge.ResolverStatusReport;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.EdgeDerivationAxis;
import de.planmarshall.core.domain.NonRunReason;
import de.planmarshall.core.domain.ResolverStatus;

/**
 * The merged Axis-C dependency graph of a project and its read-only queries (Domain Extensions § Architecture Query
 * Resources, {@code graph} and {@code neighbours/{module_id}}): the merged edges with their {@code resolverIds}
 * provenance, the topological layers, the direct upstream dependencies and the direct downstream consumers.
 * <p>
 * An empty edge set is a measured answer only for a single-module project. With at least two modules and zero edges
 * the graph is {@code indeterminate} carrying the resolver status reports (PM-WATCH-EXT-5, the Empty Graph rule):
 * every gate reading the graph treats that answer as indeterminate, never as a clean empty edge set.
 *
 * @since 0.1
 */
public final class ModuleGraph {

    /** The reason stated when the graph is empty over two or more modules. */
    public static final String EMPTY_GRAPH_REASON = "empty_graph_is_not_clean";

    /** The reason stated when a resolver that may contribute edges did not run cleanly. */
    public static final String GRAPH_EDGES_UNKNOWN_REASON = "graph_edges_unknown";

    /**
     * One topological layer of the graph: the modules whose dependencies are all in the earlier layers, ordered by
     * module id.
     *
     * @param modules the module ids of the layer
     * @since 0.1
     */
    public record Layer(List<String> modules) {

        /**
         * @throws NullPointerException if the modules are {@code null}
         */
        public Layer {
            modules = List.copyOf(Objects.requireNonNull(modules));
        }
    }

    /**
     * The graph payload: the merged edges and the topological layers.
     *
     * @param edges  the merged edges, ordered by {@code (from, to)}
     * @param layers the topological layers, dependencies first
     * @since 0.1
     */
    public record GraphView(List<MergedDependencyEdge> edges, List<Layer> layers) {

        /**
         * @throws NullPointerException if the edges or the layers are {@code null}
         */
        public GraphView {
            edges = List.copyOf(Objects.requireNonNull(edges));
            layers = List.copyOf(Objects.requireNonNull(layers));
        }
    }

    /**
     * One directly adjacent module with the resolver ids that produced the edge.
     *
     * @param moduleId    the adjacent module id
     * @param resolverIds the sorted resolver ids of the edge
     * @since 0.1
     */
    public record Neighbour(String moduleId, List<String> resolverIds) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Neighbour {
            Objects.requireNonNull(moduleId);
            resolverIds = List.copyOf(new TreeSet<>(Objects.requireNonNull(resolverIds)));
        }
    }

    /**
     * The neighbours payload of one module: its direct upstream dependencies and its direct downstream consumers.
     *
     * @param moduleId  the module id
     * @param upstream  the direct dependencies, ordered by module id
     * @param downstream the direct consumers, ordered by module id
     * @since 0.1
     */
    public record NeighboursView(String moduleId, List<Neighbour> upstream, List<Neighbour> downstream) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public NeighboursView {
            Objects.requireNonNull(moduleId);
            upstream = List.copyOf(Objects.requireNonNull(upstream));
            downstream = List.copyOf(Objects.requireNonNull(downstream));
        }
    }

    private final List<String> moduleIds;
    private final List<MergedDependencyEdge> edges;
    private final List<ResolverStatusReport> resolverReports;

    private ModuleGraph(List<String> moduleIds, List<MergedDependencyEdge> edges,
            List<ResolverStatusReport> resolverReports) {
        this.moduleIds = List.copyOf(moduleIds);
        this.edges = edges.stream()
                .sorted(Comparator.comparing(MergedDependencyEdge::fromModule)
                        .thenComparing(MergedDependencyEdge::toModule))
                .toList();
        this.resolverReports = resolverReports.stream()
                .sorted(Comparator.comparing(ResolverStatusReport::resolverId))
                .toList();
    }

    /**
     * @param modules the discovered modules
     * @param result  the merge result of the Axis-C resolvers
     * @return the graph over those modules and edges
     */
    public static ModuleGraph of(List<DiscoveredModuleFacts> modules, DerivationMergeResult result) {
        Objects.requireNonNull(modules);
        Objects.requireNonNull(result, "result");
        return of(modules.stream().map(DiscoveredModuleFacts::moduleId).collect(Collectors.toSet()),
                result.edges(), result.resolverReports());
    }

    /**
     * @param moduleIds       the known module ids
     * @param edges           the merged edges
     * @param resolverReports the resolver status reports
     * @return the graph over those modules and edges
     */
    public static ModuleGraph of(Set<String> moduleIds, List<MergedDependencyEdge> edges,
            List<ResolverStatusReport> resolverReports) {
        Objects.requireNonNull(moduleIds, "moduleIds");
        Objects.requireNonNull(edges);
        Objects.requireNonNull(resolverReports, "resolverReports");
        return new ModuleGraph(new ArrayList<>(new TreeSet<>(moduleIds)), List.copyOf(edges),
                List.copyOf(resolverReports));
    }

    /**
     * @return whether there are at least two modules and no merged edge (the Empty Graph rule)
     */
    public boolean isEmptyOverMultipleModules() {
        return moduleIds.size() >= 2 && edges.isEmpty();
    }

    /** @return the merged edges, ordered by {@code (from, to)} */
    public List<MergedDependencyEdge> edges() {
        return edges;
    }

    /** @return the resolver status reports, ordered by resolver id */
    public List<ResolverStatusReport> resolverReports() {
        return resolverReports;
    }

    /**
     * @return the topological layers, dependencies first, each layer ordered by module id; a cycle closes in one
     *         final layer with the remaining modules sorted
     */
    public List<Layer> layers() {
        var dependents = new HashMap<String, List<String>>();
        var remainingDependencies = dependencyCounts(moduleIds, edges, dependents);
        var ready = new TreeSet<String>();
        for (var moduleId : moduleIds) {
            if (remainingDependencies.get(moduleId) == 0) {
                ready.add(moduleId);
            }
        }
        var remaining = new TreeSet<>(moduleIds);
        var layers = new ArrayList<Layer>();
        while (!ready.isEmpty()) {
            var layer = List.copyOf(ready);
            layers.add(new Layer(layer));
            ready.clear();
            releaseLayer(layer, dependents, remainingDependencies, ready, remaining);
        }
        if (!remaining.isEmpty()) {
            layers.add(new Layer(List.copyOf(remaining)));
        }
        return List.copyOf(layers);
    }

    private static Map<String, Integer> dependencyCounts(List<String> moduleIds, List<MergedDependencyEdge> edges,
            Map<String, List<String>> dependents) {
        var remainingDependencies = new HashMap<String, Integer>();
        for (var moduleId : moduleIds) {
            remainingDependencies.put(moduleId, 0);
        }
        for (var edge : edges) {
            if (remainingDependencies.containsKey(edge.fromModule())
                    && remainingDependencies.containsKey(edge.toModule())) {
                remainingDependencies.merge(edge.fromModule(), 1, Integer::sum);
                dependents.computeIfAbsent(edge.toModule(), ignored -> new ArrayList<>()).add(edge.fromModule());
            }
        }
        return remainingDependencies;
    }

    private static void releaseLayer(List<String> layer, Map<String, List<String>> dependents,
            Map<String, Integer> remainingDependencies, Set<String> ready, Set<String> remaining) {
        for (var moduleId : layer) {
            remaining.remove(moduleId);
            for (var dependent : dependents.getOrDefault(moduleId, List.of())) {
                if (remainingDependencies.merge(dependent, -1, Integer::sum) == 0) {
                    ready.add(dependent);
                }
            }
        }
    }

    /**
     * Answers the merged graph and its topological layers.
     *
     * @return the graph payload, or the indeterminate answer with the resolver status reports
     */
    public QueryResult<GraphView> graph() {
        if (isEmptyOverMultipleModules()) {
            return new QueryResult.Indeterminate<>(EMPTY_GRAPH_REASON, provenance(), resolverReports);
        }
        return new QueryResult.Answered<>(new GraphView(edges, layers()), provenance());
    }

    /**
     * Answers the direct upstream and downstream neighbours of one module with resolver provenance.
     *
     * @param moduleId the module id
     * @return the neighbours, the closed not-found outcome, or the indeterminate answer
     */
    public QueryResult<NeighboursView> neighbours(String moduleId) {
        Objects.requireNonNull(moduleId);
        if (!moduleIds.contains(moduleId)) {
            return new QueryResult.NotFound<>(moduleId, provenance());
        }
        if (isEmptyOverMultipleModules()) {
            return new QueryResult.Indeterminate<>(EMPTY_GRAPH_REASON, provenance(), resolverReports);
        }
        var upstream = edges.stream().filter(edge -> edge.fromModule().equals(moduleId))
                .map(edge -> new Neighbour(edge.toModule(), edge.resolverIds())).toList();
        var downstream = edges.stream().filter(edge -> edge.toModule().equals(moduleId))
                .map(edge -> new Neighbour(edge.fromModule(), edge.resolverIds())).toList();
        return new QueryResult.Answered<>(new NeighboursView(moduleId, upstream, downstream), provenance());
    }

    /**
     * Answers the modules adjacent to one module: its direct upstream dependencies and its direct downstream
     * consumers, each adjacent module once with the union of the resolver ids across both directions.
     *
     * @param moduleId the module id
     * @return the adjacent modules, the closed not-found outcome, or the indeterminate answer
     */
    public QueryResult<List<Neighbour>> adjacentModules(String moduleId) {
        Objects.requireNonNull(moduleId);
        if (!moduleIds.contains(moduleId)) {
            return new QueryResult.NotFound<>(moduleId, provenance());
        }
        if (isEmptyOverMultipleModules()) {
            return new QueryResult.Indeterminate<>(EMPTY_GRAPH_REASON, provenance(), resolverReports);
        }
        return new QueryResult.Answered<>(adjacentTo(moduleId), provenance());
    }

    /**
     * @param moduleId the module id
     * @return the adjacent modules of one known module, each once with the union of the resolver ids, ordered by
     *         module id; empty for a module the graph does not know
     */
    List<Neighbour> adjacentTo(String moduleId) {
        if (!moduleIds.contains(moduleId)) {
            return List.of();
        }
        Map<String, Set<String>> producers = new TreeMap<>();
        for (var edge : edges) {
            if (edge.fromModule().equals(moduleId)) {
                producers.computeIfAbsent(edge.toModule(), ignored -> new TreeSet<>()).addAll(edge.resolverIds());
            }
            if (edge.toModule().equals(moduleId)) {
                producers.computeIfAbsent(edge.fromModule(), ignored -> new TreeSet<>()).addAll(edge.resolverIds());
            }
        }
        return producers.entrySet().stream()
                .map(entry -> new Neighbour(entry.getKey(), List.copyOf(entry.getValue()))).toList();
    }

    /**
     * @return the transitive reverse dependents of the given modules: the modules that depend on a module of the set,
     *         directly or through another reverse dependent, excluding the given modules themselves
     */
    public Set<String> transitiveReverseDependents(Set<String> roots) {
        Objects.requireNonNull(roots, "roots");
        var dependents = new TreeSet<String>();
        var frontier = new TreeSet<>(roots);
        while (!frontier.isEmpty()) {
            var next = new TreeSet<String>();
            for (var edge : edges) {
                if (frontier.contains(edge.toModule()) && !roots.contains(edge.fromModule())
                        && dependents.add(edge.fromModule())) {
                    next.add(edge.fromModule());
                }
            }
            frontier = next;
        }
        return Collections.unmodifiableSet(dependents);
    }

    /** @return the module ids the graph knows, ordered */
    public List<String> moduleIds() {
        return moduleIds;
    }

    /**
     * Answers whether every Axis-C resolver whose scope may cover the module has a clean report: a {@link
     * ResolverStatus#RAN} report, or a {@link ResolverStatus#NOT_RUN} report with {@link NonRunReason#ABSENT} for a
     * resolver whose absent prerequisite proves it has no edge in this workspace.
     *
     * @param module          the discovered module facts
     * @param resolverReports the resolver status reports
     * @return whether the evidence for the module's edges is complete
     */
    static boolean edgesKnownFor(DiscoveredModuleFacts module, List<ResolverStatusReport> resolverReports) {
        return edgesKnownFor(module, resolverReports, EdgeDerivationAxis.all());
    }

    static boolean edgesKnownFor(DiscoveredModuleFacts module, List<ResolverStatusReport> resolverReports,
            List<EdgeDerivationAxis> resolvers) {
        Objects.requireNonNull(resolvers, "resolvers");
        for (var resolver : resolvers) {
            if (resolver.mayDeriveEdgesFor(module) && !resolverReportIsClean(resolver, resolverReports)) {
                return false;
            }
        }
        return true;
    }

    private static boolean resolverReportIsClean(EdgeDerivationAxis resolver,
            List<ResolverStatusReport> resolverReports) {
        var report = resolverReports.stream().filter(candidate -> candidate.resolverId()
                .equals(resolver.resolverId())).findFirst();
        if (report.isEmpty()) {
            return false;
        }
        var status = report.get();
        return status.status() == ResolverStatus.RAN
                || (status.status() == ResolverStatus.NOT_RUN && status.nonRunReason() == NonRunReason.ABSENT
                && resolver.absentIsClean());
    }

    /**
     * @param modules         the discovered modules
     * @param resolverReports the resolver status reports
     * @return whether the edge evidence is complete for every discovered module
     */
    static boolean allEdgesKnown(List<DiscoveredModuleFacts> modules, List<ResolverStatusReport> resolverReports) {
        return allEdgesKnown(modules, resolverReports, EdgeDerivationAxis::all);
    }

    static boolean allEdgesKnown(List<DiscoveredModuleFacts> modules, List<ResolverStatusReport> resolverReports,
            Supplier<List<EdgeDerivationAxis>> resolverSource) {
        var resolvers = Objects.requireNonNull(resolverSource, "resolverSource").get();
        return modules.stream().allMatch(module -> edgesKnownFor(module, resolverReports, resolvers));
    }

    private static List<QueryResult.Provenance> provenance() {
        return List.of(new QueryResult.Provenance("edges", "derivation_merge"),
                new QueryResult.Provenance("resolver_status", "derivation_merge"),
                new QueryResult.Provenance("modules", "module_discovery"));
    }
}
