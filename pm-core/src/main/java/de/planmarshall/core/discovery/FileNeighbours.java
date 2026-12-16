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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.architecture.DerivationMerge.ResolverStatusReport;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.ResolverStatus;

/**
 * The file-level neighbours of one repository-relative file (Domain Extensions § Architecture Query Resources,
 * {@code files/{+path}/neighbours}): its paired test or production file by the owning build system's source-set
 * convention ({@code none} when there is none), the descriptor of its owning module and the modules adjacent to that
 * module in the module graph (its direct upstream dependencies and direct downstream consumers). No import scanning is
 * performed: the answer is the same for every language.
 * <p>
 * The source-set convention is the owning build system's: Maven pairs {@code src/main/java/...} with
 * {@code src/test/java/...} and Gradle pairs {@code src/main/<language>/...} with {@code src/test/<language>/...} or
 * {@code src/integrationTest/<language>/...}. The paired candidate exists only when the owning module's discovered
 * files carry it; otherwise the pair is {@code none}. Where the module graph is {@code indeterminate} (two or more
 * modules with zero edges) or the owning module's edges are unknown (for a build system of the module its Axis-C
 * resolver has no {@code RAN} report — the {@code markdown} resolver for {@code marshall-plugin}, the
 * {@code documentation} and {@code markdown} resolvers for {@code documentation}, the build system's own resolver for
 * the others — the signal of a discovery job that could not run), the adjacent-modules part is
 * {@link QueryResult.Indeterminate}, never an empty set, with the reason {@link #MODULE_EDGES_UNKNOWN_REASON} or the
 * graph's empty-graph reason and the resolver status reports.
 *
 * @param path             the repository-relative file path
 * @param owningModule     the descriptor of the file's owning module
 * @param pairedFile       the paired test or production file, or {@code null} when there is none
 * @param adjacentModules  the adjacent modules, or the indeterminate answer of the graph
 * @since 0.1
 */
@Builder
public record FileNeighbours(String path, ModuleDescriptor owningModule, @Nullable String pairedFile,
QueryResult<List<AdjacentModule>> adjacentModules) {

    /** The reason stated when the owning module's edges are unknown because its discovery job could not run. */
    public static final String MODULE_EDGES_UNKNOWN_REASON = "module_edges_unknown";

    private static final String MAVEN = "maven";

    private static final String GRADLE = "gradle";

    private static final String NPM = "npm";

    private static final String PYPROJECT = "pyproject";

    private static final String DOCUMENTATION = "documentation";

    private static final String MARSHALL_PLUGIN = "marshall-plugin";

    private static final String MARKDOWN = "markdown";

    private static final String SOURCE_MAIN = "src/main/";

    private static final String SOURCE_TEST = "src/test/";

    private static final String SOURCE_INTEGRATION_TEST = "src/integrationTest/";

    private static final String TEST_SUFFIX = "Test";

    /** The Axis-C resolver ids that derive the edges of one build system. */
    private static final Map<String, Set<String>> BUILD_SYSTEM_RESOLVERS = Map.of(MAVEN, Set.of(MAVEN),
            GRADLE, Set.of(GRADLE), NPM, Set.of(NPM), PYPROJECT, Set.of(PYPROJECT),
            DOCUMENTATION, Set.of(DOCUMENTATION, MARKDOWN), MARSHALL_PLUGIN, Set.of(MARKDOWN));

    /**
     * @throws NullPointerException if a required member is {@code null}
     */
    public FileNeighbours {
        Objects.requireNonNull(path);
        Objects.requireNonNull(owningModule);
        Objects.requireNonNull(adjacentModules);
    }

    /**
     * The descriptor of one module: its id and repository-relative path.
     *
     * @param moduleId the module id
     * @param path     the repository-relative module path
     * @since 0.1
     */
    public record ModuleDescriptor(String moduleId, String path) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public ModuleDescriptor {
            Objects.requireNonNull(moduleId);
            Objects.requireNonNull(path);
        }
    }

    /**
     * One module adjacent to the owning module with the resolver ids of its edges.
     *
     * @param moduleId    the adjacent module id
     * @param path        the repository-relative path of the adjacent module
     * @param resolverIds the sorted resolver ids of the merged edges
     * @since 0.1
     */
    public record AdjacentModule(String moduleId, String path, List<String> resolverIds) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public AdjacentModule {
            Objects.requireNonNull(moduleId);
            Objects.requireNonNull(path);
            resolverIds = List.copyOf(Objects.requireNonNull(resolverIds));
        }
    }

    /**
     * @return the paired file's answer: its path, or {@code none} when there is no paired file
     */
    public String pairedFileAnswer() {
        return pairedFile == null ? "none" : pairedFile;
    }

    /**
     * Resolves the file-level neighbours of one attributed path.
     *
     * @param path            the repository-relative file path
     * @param module          the owning module's discovered facts
     * @param graph           the merged module graph
     * @param byId            the discovered modules keyed by module id
     * @param resolverReports the Axis-C resolver status reports
     * @return the neighbours
     */
    public static QueryResult<FileNeighbours> resolve(String path, DiscoveredModuleFacts module, ModuleGraph graph,
            Map<String, DiscoveredModuleFacts> byId, List<ResolverStatusReport> resolverReports) {
        Objects.requireNonNull(path);
        Objects.requireNonNull(module);
        Objects.requireNonNull(graph);
        Objects.requireNonNull(byId);
        Objects.requireNonNull(resolverReports);
        var paired = pairedFile(path, module).orElse(null);
        var descriptor = new ModuleDescriptor(module.moduleId(), module.path());
        var adjacent = adjacent(module, graph, byId, resolverReports);
        return new QueryResult.Answered<>(new FileNeighbours(path, descriptor, paired, adjacent), provenance());
    }

    @SuppressWarnings("unchecked") // the graph's answer carries a List<ModuleGraph.Neighbour>, read as an Object
    private static QueryResult<List<AdjacentModule>> adjacent(DiscoveredModuleFacts module, ModuleGraph graph,
            Map<String, DiscoveredModuleFacts> byId, List<ResolverStatusReport> resolverReports) {
        if (edgesUnknown(module, resolverReports)) {
            return new QueryResult.Indeterminate<>(MODULE_EDGES_UNKNOWN_REASON, provenance(), resolverReports);
        }
        var result = graph.adjacentModules(module.moduleId());
        return switch (result) {
            case QueryResult.Answered<?>(var value, var provenance) -> {
                var neighbours = (List<ModuleGraph.Neighbour>) value;
                var mapped = new ArrayList<AdjacentModule>();
                for (var neighbour : neighbours) {
                    var facts = byId.get(neighbour.moduleId());
                    if (facts != null) {
                        mapped.add(new AdjacentModule(neighbour.moduleId(), facts.path(), neighbour.resolverIds()));
                    }
                }
                yield new QueryResult.Answered<>(List.copyOf(mapped), provenance);
            }
            case QueryResult.Indeterminate<?>(var reason, var provenance, var reports) ->
                new QueryResult.Indeterminate<List<AdjacentModule>>(reason, provenance, reports);
            case QueryResult.NotFound<?>(var subject, var provenance) ->
                new QueryResult.NotFound<List<AdjacentModule>>(subject, provenance);
            case QueryResult.Unattributed<?>(var unattributedPath, var provenance) ->
                new QueryResult.Unattributed<List<AdjacentModule>>(unattributedPath, provenance);
            case QueryResult.Refused<?>(var code, var reason, var provenance) ->
                new QueryResult.Refused<List<AdjacentModule>>(code, reason, provenance);
        };
    }

    private static boolean edgesUnknown(DiscoveredModuleFacts module, List<ResolverStatusReport> resolverReports) {
        for (var buildSystem : module.buildSystems()) {
            var resolverIds = BUILD_SYSTEM_RESOLVERS.getOrDefault(buildSystem, Set.of());
            if (resolverIds.isEmpty()) {
                return true;
            }
            for (var resolverId : resolverIds) {
                var report = resolverReports.stream().filter(candidate -> candidate.resolverId().equals(resolverId))
                        .findFirst();
                if (report.isEmpty() || report.get().status() != ResolverStatus.RAN) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Optional<String> pairedFile(String path, DiscoveredModuleFacts module) {
        var maven = module.hasBuildSystem(MAVEN);
        var gradle = module.hasBuildSystem(GRADLE);
        if (!maven && !gradle) {
            return Optional.empty();
        }
        var modulePrefix = modulePrefix(module.path());
        var relative = path.startsWith(modulePrefix) ? path.substring(modulePrefix.length()) : path;
        var candidates = new ArrayList<String>();
        productionToTest(relative, gradle).forEach(candidates::add);
        testToProduction(relative, gradle).ifPresent(candidates::add);
        for (var candidate : candidates) {
            if (existsInModule(module, modulePrefix, candidate)) {
                return Optional.of(modulePrefix + candidate);
            }
        }
        return Optional.empty();
    }

    private static List<String> productionToTest(String relative, boolean gradle) {
        var candidates = new ArrayList<String>();
        swapSourceSet(relative, SOURCE_MAIN, SOURCE_TEST, gradle).map(FileNeighbours::addTestSuffix)
                .ifPresent(candidates::add);
        if (gradle) {
            swapSourceSet(relative, SOURCE_MAIN, SOURCE_INTEGRATION_TEST, gradle)
                    .map(FileNeighbours::addTestSuffix).ifPresent(candidates::add);
        }
        return candidates;
    }

    private static Optional<String> testToProduction(String relative, boolean gradle) {
        return swapSourceSet(relative, SOURCE_TEST, SOURCE_MAIN, gradle)
                .or(() -> swapSourceSet(relative, SOURCE_INTEGRATION_TEST, SOURCE_MAIN, gradle))
                .map(FileNeighbours::removeTestSuffix);
    }

    private static Optional<String> swapSourceSet(String relative, String from, String to, boolean gradle) {
        var index = relative.startsWith(from) ? 0 : relative.indexOf("/" + from);
        if (index < 0) {
            return Optional.empty();
        }
        var prefix = index == 0 ? "" : relative.substring(0, index + 1);
        var rest = relative.substring(prefix.length() + from.length());
        var slash = rest.indexOf('/');
        if (slash <= 0) {
            return Optional.empty();
        }
        var language = rest.substring(0, slash);
        if (!gradle && !"java".equals(language)) {
            return Optional.empty();
        }
        return Optional.of(prefix + to + rest);
    }

    private static String addTestSuffix(String relative) {
        var slash = relative.lastIndexOf('/');
        var directory = slash < 0 ? "" : relative.substring(0, slash + 1);
        var name = relative.substring(slash + 1);
        var dot = name.lastIndexOf('.');
        var stem = dot <= 0 ? name : name.substring(0, dot);
        var extension = dot <= 0 ? "" : name.substring(dot);
        if (stem.endsWith(TEST_SUFFIX)) {
            return relative;
        }
        return directory + stem + TEST_SUFFIX + extension;
    }

    private static String removeTestSuffix(String relative) {
        var slash = relative.lastIndexOf('/');
        var directory = slash < 0 ? "" : relative.substring(0, slash + 1);
        var name = relative.substring(slash + 1);
        var dot = name.lastIndexOf('.');
        var stem = dot <= 0 ? name : name.substring(0, dot);
        var extension = dot <= 0 ? "" : name.substring(dot);
        if (!stem.endsWith(TEST_SUFFIX) || stem.length() <= TEST_SUFFIX.length()) {
            return relative;
        }
        return directory + stem.substring(0, stem.length() - TEST_SUFFIX.length()) + extension;
    }

    private static boolean existsInModule(DiscoveredModuleFacts module, String modulePrefix, String candidate) {
        var relative = candidate.startsWith(modulePrefix) ? candidate.substring(modulePrefix.length()) : candidate;
        return module.files().contains(relative);
    }

    private static String modulePrefix(String modulePath) {
        if (modulePath.isBlank() || ".".equals(modulePath)) {
            return "";
        }
        var normalized = modulePath.replace('\\', '/');
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        return normalized.endsWith("/") ? normalized : normalized + "/";
    }

    private static List<QueryResult.Provenance> provenance() {
        return List.of(new QueryResult.Provenance("owning_module", "module_discovery"),
                new QueryResult.Provenance("paired_file", "source_set_convention"),
                new QueryResult.Provenance("adjacent_modules", "derivation_merge"));
    }
}
