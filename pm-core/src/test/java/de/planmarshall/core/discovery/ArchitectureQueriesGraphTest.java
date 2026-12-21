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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.architecture.DerivationMerge;
import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.DomainCatalog;
import de.planmarshall.core.domain.EdgeDerivationAxis;
import de.planmarshall.core.domain.NonRunReason;
import de.planmarshall.core.domain.RawEdge;
import de.planmarshall.core.domain.ResolverExecutionResult;
import de.planmarshall.core.domain.ResolverStatus;
import de.planmarshall.core.role.corpus.JsonValue;

/**
 * The graph and module-neighbours queries (Domain Extensions § Architecture Query Resources): a fixture graph answers
 * its edges with their {@code resolverIds} and its topological layers, two modules with zero edges answer
 * {@code indeterminate} carrying the resolver status reports, a single-module project with zero edges answers an empty
 * edge set, and an unknown module id answers the closed not-found outcome.
 */
@EnableGeneratorController
@DisplayName("Architecture queries: graph and module neighbours")
class ArchitectureQueriesGraphTest {

    private static final String LSP_REASON = "the language-server milestone has not shipped";

    private static String moduleId() {
        return Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT);
    }

    private static DiscoveredModuleFacts module(String id) {
        return DiscoveredModuleFacts.builder()
                .moduleId(id)
                .path(id)
                .packaging("jar")
                .declaredDependencies(List.of())
                .buildSystems(Set.of("maven"))
                .testDirectoryPresent(false)
                .files(Set.of())
                .coordinates(Map.of())
                .parent(null)
                .componentRefs(List.of())
                .descriptorHash("a".repeat(64))
                .build();
    }

    private static List<ResolverExecutionResult> withDefaultResolvers(List<ResolverExecutionResult> results) {
        var present = results.stream().map(ResolverExecutionResult::resolverId).collect(Collectors.toSet());
        var completed = new ArrayList<>(results);
        for (var resolver : EdgeDerivationAxis.all()) {
            if (!present.contains(resolver.resolverId())) {
                completed.add(ResolverExecutionResult.ran(resolver.resolverId(), List.of()));
            }
        }
        return List.copyOf(completed);
    }

    private static ArchitectureQueries queries(Path root, List<DiscoveredModuleFacts> modules,
            List<ResolverExecutionResult> results) {
        return queries(root, modules, results, EdgeDerivationAxis::all);
    }

    private static ArchitectureQueries queries(Path root, List<DiscoveredModuleFacts> modules,
            List<ResolverExecutionResult> results, Supplier<List<EdgeDerivationAxis>> resolverSource) {
        var ids = modules.stream().map(DiscoveredModuleFacts::moduleId).collect(Collectors.toSet());
        var derivation = new DerivationMerge().merge(ids, withDefaultResolvers(results));
        var roots = new LinkedHashMap<String, String>();
        modules.forEach(module -> roots.put(module.path(), module.moduleId()));
        return new ArchitectureQueries(ArchitectureQueries.Inputs.builder()
                .projectRoot(root)
                .modules(modules)
                .derivation(derivation)
                .owningModule(OwningModule.of(roots,
                        new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of())))
                .buildMapReading(new BuildMapReader.Reading.Read(new BuildMap(Map.of())))
                .fileInventorySource(FileInventorySource.of(Set.of(), Set.of()))
                .domainCatalog(DomainCatalog.of(List.of()))
                .snapshotValue(new JsonValue.JsonObject(Map.of()))
                .enrolment(() -> true)
                .build(), resolverSource);
    }

    @Test
    @DisplayName("answers a query over many modules while fetching the resolver list once")
    void answersManyModuleQueryWithTheBuiltResolverList(@TempDir Path root) {
        var modules = new ArrayList<DiscoveredModuleFacts>();
        for (var index = 0; index < 12; index++) {
            modules.add(module(moduleId()));
        }
        var results = List.of(ResolverExecutionResult.ran("maven",
                List.of(new RawEdge(modules.get(1).moduleId(), modules.get(0).moduleId(), null))));
        var constructions = Collections.newSetFromMap(new IdentityHashMap<EdgeDerivationAxis, Boolean>());
        var baseline = EdgeDerivationAxis.all();
        constructions.addAll(baseline);
        var fetches = new AtomicInteger();
        Supplier<List<EdgeDerivationAxis>> counting = () -> {
            fetches.incrementAndGet();
            var resolvers = EdgeDerivationAxis.all();
            constructions.addAll(resolvers);
            return resolvers;
        };

        var result = queries(root, modules, results, counting).graph();

        assertAll("A many-module query fetches the resolver list once",
                () -> assertInstanceOf(QueryResult.Answered.class, result,
                        "The many-module graph query answers"),
                () -> assertEquals(1, fetches.get(),
                        "The graph query fetches the resolver list once"),
                () -> assertEquals(baseline.size(), constructions.size(),
                        "No resolver is constructed again by the query"));
    }

    @Test
    @DisplayName("consults the supplied resolver list instead of building its own resolvers")
    void consultsSuppliedResolverList(@TempDir Path root) {
        var core = moduleId();
        var app = moduleId();
        var modules = List.of(module(core), module(app));
        var results = List.of(
                ResolverExecutionResult.ran("maven", List.of(new RawEdge(app, core, null))),
                ResolverExecutionResult.builder()
                        .resolverId("project-script")
                        .status(ResolverStatus.ERROR)
                        .nonRunReason(NonRunReason.NONE)
                        .diagnosticMessage(Generators.letterStrings(10, 20).next())
                        .edges(List.of())
                        .notes(List.of())
                        .build());
        var onlyMaven = EdgeDerivationAxis.all().stream()
                .filter(resolver -> "maven".equals(resolver.resolverId()))
                .toList();

        var result = queries(root, modules, results, () -> onlyMaven).graph();

        assertInstanceOf(QueryResult.Answered.class, result,
                "Only the supplied resolvers are consulted by graph()");
    }

    @SuppressWarnings("unchecked") // JUnit keeps the payload generic after the runtime sealed-class check
    private static <T> QueryResult.Answered<T> answered(QueryResult<T> result) {
        return (QueryResult.Answered<T>) assertInstanceOf(QueryResult.Answered.class, result,
                "The query answers a value");
    }

    @SuppressWarnings("unchecked") // JUnit keeps the payload generic after the runtime sealed-class check
    private static <T> QueryResult.Indeterminate<T> indeterminate(QueryResult<T> result) {
        return (QueryResult.Indeterminate<T>) assertInstanceOf(QueryResult.Indeterminate.class, result,
                "The query answers indeterminate");
    }

    @SuppressWarnings("unchecked") // JUnit keeps the payload generic after the runtime sealed-class check
    private static <T> QueryResult.NotFound<T> notFound(QueryResult<T> result) {
        return (QueryResult.NotFound<T>) assertInstanceOf(QueryResult.NotFound.class, result,
                "The query answers not found");
    }

    @Nested
    @DisplayName("of the merged graph")
    class GraphQuery {

        @Test
        @DisplayName("answers edges with resolverIds, provenance and topological layers")
        void answersEdgesAndLayers(@TempDir Path root) {
            var core = moduleId();
            var app = moduleId();
            var web = moduleId();
            var modules = List.of(module(core), module(app), module(web));
            var results = List.of(
                    ResolverExecutionResult.ran("maven", List.of(new RawEdge(app, core, null),
                            new RawEdge(web, core, null))),
                    ResolverExecutionResult.ran("documentation", List.of(new RawEdge(app, core, null))));

            var result = queries(root, modules, results).graph();

            var answered = answered(result);
            var graph = answered.value();
            assertAll("The graph answers edges and layers",
                    () -> assertEquals(2, graph.edges().size(), "Both merged edges are listed"),
                    () -> assertEquals(List.of("documentation", "maven"),
                            graph.edges().stream().filter(edge -> edge.fromModule().equals(app)).findFirst()
                                    .orElseThrow().resolverIds(),
                            "The edge carries the union of its resolver ids"),
                    () -> assertEquals(List.of(core), graph.layers().get(0).modules(),
                            "The dependency sits in the first layer"),
                    () -> assertEquals(List.of(app, web).stream().sorted().toList(),
                            graph.layers().get(1).modules(),
                            "The dependents sit in the next layer"),
                    () -> assertTrue(answered.provenance().stream()
                                    .anyMatch(entry -> "derivation_merge".equals(entry.source())),
                            "The answer names the merge provenance"));
        }

        @Test
        @DisplayName("answers indeterminate with resolver reports over two modules and no edge")
        void answersIndeterminateOverAnEmptyGraph(@TempDir Path root) {
            var first = moduleId();
            var second = moduleId();
            var modules = List.of(module(first), module(second));
            var results = List.of(
                    ResolverExecutionResult.ran("maven", List.of()),
                    ResolverExecutionResult.notRun("lsp", NonRunReason.ABSENT, LSP_REASON));

            var result = queries(root, modules, results).graph();

            var indeterminate = indeterminate(result);
            assertAll("An empty graph over two modules is not clean",
                    () -> assertEquals(ModuleGraph.EMPTY_GRAPH_REASON, indeterminate.reason(),
                            "The answer names the empty-graph reason"),
                    () -> assertTrue(indeterminate.resolverReports().stream()
                                    .anyMatch(report -> "lsp".equals(report.resolverId())
                                            && report.status() == ResolverStatus.NOT_RUN
                                            && LSP_REASON.equals(report.diagnosticMessage())),
                            "The resolver status reports travel with the answer"),
                    () -> assertNotEquals(0, indeterminate.resolverReports().size(),
                            "The reports are not an empty list"));
        }

        @Test
        @DisplayName("answers an empty edge set for a single-module project")
        void answersAnEmptyGraphForASingleModule(@TempDir Path root) {
            var only = moduleId();
            var modules = List.of(module(only));
            var results = List.of(ResolverExecutionResult.ran("maven", List.of()));

            var graph = answered(queries(root, modules, results).graph()).value();

            assertAll("A single-module empty graph is measured",
                    () -> assertTrue(graph.edges().isEmpty(), "The single-module graph holds no edge"),
                    () -> assertEquals(List.of(only), graph.layers().getFirst().modules(),
                            "The lone module is its own layer"));
        }

        @Test
        @DisplayName("computes the layers of a 10 000-module chain in linear time")
        void computesAChainLinearly() {
            var size = 10_000;
            var ids = new ArrayList<String>(size);
            var edges = new ArrayList<DerivationMerge.MergedDependencyEdge>(size - 1);
            for (var index = 0; index < size; index++) {
                ids.add("m" + index);
            }
            for (var index = 0; index < size - 1; index++) {
                edges.add(DerivationMerge.MergedDependencyEdge.builder()
                        .fromModule("m" + index)
                        .toModule("m" + (index + 1))
                        .resolverIds(List.of("maven"))
                        .detailsByResolver(Map.of())
                        .build());
            }
            var graph = ModuleGraph.of(Set.copyOf(ids), edges, List.of());

            var layers = assertTimeoutPreemptively(Duration.ofSeconds(10), graph::layers,
                    "The layer computation must be linear in the nodes and edges");

            assertAll("The chain yields one layer per module",
                    () -> assertEquals(size, layers.size(), "The chain has one layer per module"),
                    () -> assertEquals(List.of("m" + (size - 1)), layers.getFirst().modules(),
                            "The dependency at the end of the chain is first"),
                    () -> assertEquals(List.of("m0"), layers.getLast().modules(),
                            "The root of the chain is last"));
        }

        @Test
        @DisplayName("answers graph_edges_unknown when a resolver failed and a clean graph otherwise")
        void answersIndeterminateForAFailedResolver(@TempDir Path root) {
            var core = moduleId();
            var app = moduleId();
            var modules = List.of(module(core), module(app));
            var diagnostic = Generators.letterStrings(10, 20).next();
            var failed = ResolverExecutionResult.builder()
                    .resolverId("project-script")
                    .status(ResolverStatus.ERROR)
                    .nonRunReason(NonRunReason.NONE)
                    .diagnosticMessage(diagnostic)
                    .edges(List.of())
                    .notes(List.of())
                    .build();
            var withFailure = queries(root, modules, List.of(
                    ResolverExecutionResult.ran("maven", List.of(new RawEdge(app, core, null))), failed));
            var clean = queries(root, modules, List.of(
                    ResolverExecutionResult.ran("maven", List.of(new RawEdge(app, core, null))),
                    ResolverExecutionResult.ran("project-script", List.of())));

            var indeterminate = indeterminate(withFailure.graph());
            var answered = answered(clean.graph());
            assertAll("A failed resolver makes the graph indeterminate",
                    () -> assertEquals(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON, indeterminate.reason(),
                            "The graph names the unknown-edges reason"),
                    () -> assertTrue(indeterminate.resolverReports().stream()
                                    .anyMatch(report -> "project-script".equals(report.resolverId())
                                            && report.status() == ResolverStatus.ERROR),
                            "The graph carries the failed resolver report"),
                    () -> assertFalse(answered.value().edges().isEmpty(),
                            "The clean matched control answers the graph"));
        }

        @Test
        @DisplayName("reports an adjacent module whose facts are unknown instead of dropping it")
        void reportsAnUnknownAdjacentModule() {
            var ownerId = moduleId();
            var ghostId = moduleId();
            var owner = module(ownerId);
            var edge = DerivationMerge.MergedDependencyEdge.builder()
                    .fromModule(ownerId)
                    .toModule(ghostId)
                    .resolverIds(List.of("maven"))
                    .detailsByResolver(Map.of())
                    .build();
            var derivation = new DerivationMerge().merge(Set.of(ownerId),
                    withDefaultResolvers(List.of(ResolverExecutionResult.ran("maven", List.of()))));
            var graph = ModuleGraph.of(Set.of(ownerId), List.of(edge), derivation.resolverReports());

            var resolved = assertInstanceOf(QueryResult.Answered.class,
                    FileNeighbours.resolve(ownerId + "/src/main/java/X.java", owner, graph,
                            Map.of(ownerId, owner), derivation.resolverReports(), Set.of()),
                    "The file neighbours are answered");
            var fileNeighbours = assertInstanceOf(FileNeighbours.class, resolved.value(),
                    "The answer carries the file neighbours");

            var indeterminate = indeterminate(fileNeighbours.adjacentModules());
            assertTrue(indeterminate.reason().startsWith("adjacent_module_unknown"),
                    "The unknown adjacent module is reported, not dropped");
        }

        @Test
        @DisplayName("refuses a read of an unenrolled project")
        void refusesAnUnenrolledProject(@TempDir Path root) {
            var only = moduleId();
            var modules = List.of(module(only));
            var queries = new ArchitectureQueries(ArchitectureQueries.Inputs.builder()
                    .projectRoot(root)
                    .modules(modules)
                    .derivation(new DerivationMerge().merge(Set.of(only),
                            List.of(ResolverExecutionResult.ran("maven", List.of()))))
                    .owningModule(OwningModule.of(Map.of(only, only),
                            new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of())))
                    .buildMapReading(new BuildMapReader.Reading.Read(new BuildMap(Map.of())))
                    .fileInventorySource(FileInventorySource.of(Set.of(), Set.of()))
                    .domainCatalog(DomainCatalog.of(List.of()))
                    .snapshotValue(new JsonValue.JsonObject(Map.of()))
                    .enrolment(() -> false)
                    .build());

            assertInstanceOf(QueryResult.Refused.class, queries.graph(),
                    "An unenrolled read of the graph is refused");
        }
    }

    @Nested
    @DisplayName("of the module neighbours")
    class NeighboursQuery {

        @Test
        @DisplayName("answers direct upstream and downstream neighbours with resolver provenance")
        void answersDirectNeighbours(@TempDir Path root) {
            var core = moduleId();
            var app = moduleId();
            var web = moduleId();
            var modules = List.of(module(core), module(app), module(web));
            var results = List.of(ResolverExecutionResult.ran("maven",
                    List.of(new RawEdge(app, core, null), new RawEdge(web, core, null))));

            var neighboursAnswer = answered(queries(root, modules, results).neighbours(core));
            var neighbours = neighboursAnswer.value();

            assertAll("The direct neighbours of the core module",
                    () -> assertFalse(neighboursAnswer.provenance().isEmpty(),
                            "The neighbours answer names its provenance"),
                    () -> assertTrue(neighbours.upstream().isEmpty(),
                            "No module is a dependency of the core module"),
                    () -> assertEquals(Set.of(app, web),
                            neighbours.downstream().stream().map(ModuleGraph.Neighbour::moduleId)
                                    .collect(Collectors.toSet()),
                            "Both consumers are downstream neighbours"),
                    () -> assertTrue(neighbours.downstream().stream()
                                    .allMatch(neighbour -> neighbour.resolverIds().equals(List.of("maven"))),
                            "Each neighbour carries its resolver provenance"));
        }

        @Test
        @DisplayName("answers graph_edges_unknown for neighbours when a resolver failed and clean neighbours otherwise")
        void answersIndeterminateForAFailedResolver(@TempDir Path root) {
            var core = moduleId();
            var app = moduleId();
            var modules = List.of(module(core), module(app));
            var diagnostic = Generators.letterStrings(10, 20).next();
            var failed = ResolverExecutionResult.builder()
                    .resolverId("project-script")
                    .status(ResolverStatus.ERROR)
                    .nonRunReason(NonRunReason.NONE)
                    .diagnosticMessage(diagnostic)
                    .edges(List.of())
                    .notes(List.of())
                    .build();
            var withFailure = queries(root, modules, List.of(
                    ResolverExecutionResult.ran("maven", List.of(new RawEdge(app, core, null))), failed));
            var clean = queries(root, modules, List.of(
                    ResolverExecutionResult.ran("maven", List.of(new RawEdge(app, core, null))),
                    ResolverExecutionResult.ran("project-script", List.of())));

            var indeterminate = indeterminate(withFailure.neighbours(core));
            var answered = answered(clean.neighbours(core));
            assertAll("A failed resolver makes the neighbours indeterminate",
                    () -> assertEquals(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON, indeterminate.reason(),
                            "The neighbours name the unknown-edges reason"),
                    () -> assertTrue(indeterminate.resolverReports().stream()
                                    .anyMatch(report -> "project-script".equals(report.resolverId())
                                            && report.status() == ResolverStatus.ERROR),
                            "The neighbours carry the failed resolver report"),
                    () -> assertEquals(1, answered.value().downstream().size(),
                            "The clean matched control answers the neighbours"));
        }

        @Test
        @DisplayName("answers the closed not-found outcome for an unknown module id")
        void answersNotFound(@TempDir Path root) {
            var known = moduleId();
            var unknown = moduleId();
            var modules = List.of(module(known));
            var results = List.of(ResolverExecutionResult.ran("maven", List.of()));

            var notFound = notFound(queries(root, modules, results).neighbours(unknown));

            assertAll("An unknown module id is closed not-found",
                    () -> assertEquals(unknown, notFound.subject(), "The unknown module id is echoed"),
                    () -> assertEquals("module_not_found", notFound.code(),
                            "The closed outcome code is module_not_found"));
        }
    }
}
