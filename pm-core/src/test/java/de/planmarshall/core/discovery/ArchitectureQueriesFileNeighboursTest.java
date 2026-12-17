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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
 * The file-level neighbours query (Domain Extensions § Architecture Query Resources,
 * {@code files/{+path}/neighbours}): a production file answers its paired test file and a test file its production
 * file by the source-set convention of two build systems, a file without a pair answers {@code none}, an unattributed
 * path answers the closed outcome and an empty module graph over two or more modules makes the adjacent-modules part
 * {@code indeterminate}.
 */
@EnableGeneratorController
@DisplayName("Architecture queries: file-level neighbours")
class ArchitectureQueriesFileNeighboursTest {

    private static String moduleId() {
        return Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT);
    }

    private static DiscoveredModuleFacts module(String id, String path, Set<String> buildSystems, Set<String> files) {
        return DiscoveredModuleFacts.builder()
                .moduleId(id)
                .path(path)
                .packaging("jar")
                .declaredDependencies(List.of())
                .buildSystems(buildSystems)
                .testDirectoryPresent(true)
                .files(files)
                .coordinates(Map.of())
                .parent(null)
                .componentRefs(List.of())
                .descriptorHash("a".repeat(64))
                .build();
    }

    private static ArchitectureQueries queries(Path root, List<DiscoveredModuleFacts> modules,
            List<ResolverExecutionResult> results) {
        return queries(root, modules, results, FileInventorySource.of(Set.of(), Set.of()));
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
            List<ResolverExecutionResult> results, FileInventorySource source) {
        var ids = modules.stream().map(DiscoveredModuleFacts::moduleId).collect(Collectors.toSet());
        var roots = new LinkedHashMap<String, String>();
        modules.forEach(module -> roots.put(module.path(), module.moduleId()));
        return new ArchitectureQueries(ArchitectureQueries.Inputs.builder()
                .projectRoot(root)
                .modules(modules)
                .derivation(new DerivationMerge().merge(ids, withDefaultResolvers(results)))
                .owningModule(OwningModule.of(roots,
                        new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of())))
                .buildMapReading(new BuildMapReader.Reading.Read(new BuildMap(Map.of())))
                .fileInventorySource(source)
                .domainCatalog(DomainCatalog.of(List.of()))
                .snapshotValue(new JsonValue.JsonObject(Map.of()))
                .enrolment(() -> true)
                .build());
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

    @Nested
    @DisplayName("of the paired file")
    class PairedFile {

        @Test
        @DisplayName("answers the paired test and production files for Maven and Gradle modules")
        void answersPairsAcrossBuildSystems(@TempDir Path root) {
            var mavenId = moduleId();
            var gradleId = moduleId();
            var mavenPath = "services/" + mavenId;
            var gradlePath = "libs/" + gradleId;
            var modules = List.of(
                    module(mavenId, mavenPath, Set.of("maven"), Set.of("pom.xml", "src/main/java", "src/test/java")),
                    module(gradleId, gradlePath, Set.of("gradle"),
                            Set.of("settings.gradle", "src/main/kotlin", "src/test/kotlin")));
            var source = FileInventorySource.of(Set.of(
                    mavenPath + "/src/main/java/X.java", mavenPath + "/src/test/java/XTest.java",
                    gradlePath + "/src/main/kotlin/Y.kt", gradlePath + "/src/test/kotlin/YTest.kt"), Set.of());
            var queries = queries(root, modules, List.of(), source);

            var mavenProduction = answered(queries.fileNeighbours(
                    mavenPath + "/src/main/java/X.java")).value();
            var mavenTest = answered(queries.fileNeighbours(mavenPath + "/src/test/java/XTest.java")).value();
            var gradleProduction = answered(queries.fileNeighbours(
                    gradlePath + "/src/main/kotlin/Y.kt")).value();
            var gradleTest = answered(queries.fileNeighbours(
                    gradlePath + "/src/test/kotlin/YTest.kt")).value();

            assertAll("The source-set convention pairs both build systems",
                    () -> assertEquals(mavenPath + "/src/test/java/XTest.java", mavenProduction.pairedFileAnswer(),
                            "The Maven production file pairs its test"),
                    () -> assertEquals(mavenPath + "/src/main/java/X.java", mavenTest.pairedFileAnswer(),
                            "The Maven test file pairs its production file"),
                    () -> assertEquals(gradlePath + "/src/test/kotlin/YTest.kt",
                            gradleProduction.pairedFileAnswer(),
                            "The Gradle production file pairs its test"),
                    () -> assertEquals(gradlePath + "/src/main/kotlin/Y.kt", gradleTest.pairedFileAnswer(),
                            "The Gradle test file pairs its production file"));
        }

        @Test
        @DisplayName("pairs a Gradle production file with its integrationTest file when no unit test exists")
        void answersAGradleIntegrationTestPair(@TempDir Path root) {
            var id = moduleId();
            var path = "libs/" + id;
            var modules = List.of(module(id, path, Set.of("gradle"),
                    Set.of("settings.gradle", "src/main/kotlin", "src/integrationTest/kotlin")));
            var source = FileInventorySource.of(Set.of(
                    path + "/src/main/kotlin/Z.kt", path + "/src/integrationTest/kotlin/ZTest.kt"), Set.of());

            var neighbours = answered(queries(root, modules, List.of(), source)
                    .fileNeighbours(path + "/src/main/kotlin/Z.kt")).value();

            assertEquals(path + "/src/integrationTest/kotlin/ZTest.kt", neighbours.pairedFileAnswer(),
                    "The Gradle production file pairs its integration test");
        }

        @Test
        @DisplayName("pairs through the tracked listing and normalizes a dot-relative path")
        void pairsThroughTheTrackedListingAndNormalizes(@TempDir Path root) {
            var id = moduleId();
            var path = "services/" + id;
            var modules = List.of(module(id, path, Set.of("maven"), Set.of("pom.xml", "src/main/java")));
            var source = FileInventorySource.of(Set.of(path + "/src/main/java/X.java",
                    path + "/src/test/java/XTest.java"), Set.of());

            var production = answered(queries(root, modules, List.of(), source)
                    .fileNeighbours("./" + path + "/src/main/java/X.java")).value();
            var test = answered(queries(root, modules, List.of(), source)
                    .fileNeighbours("./" + path + "/src/test/java/XTest.java")).value();

            assertAll("The tracked listing pairs and the spelling is normalized",
                    () -> assertEquals(path + "/src/test/java/XTest.java", production.pairedFileAnswer(),
                            "The tracked listing supplies the paired test file"),
                    () -> assertEquals(path + "/src/main/java/X.java", test.pairedFileAnswer(),
                            "The tracked listing supplies the paired production file"));
        }

        @Test
        @DisplayName("keeps the module-relative candidate unstripped for a module path named src")
        void keepsModuleRelativeCandidateForSrcModule(@TempDir Path root) {
            var id = moduleId();
            var path = "src";
            var modules = List.of(module(id, path, Set.of("maven"), Set.of("pom.xml", "src/main/java")));
            var source = FileInventorySource.of(Set.of("src/src/main/java/X.java", "src/src/test/java/XTest.java"),
                    Set.of());

            var neighbours = answered(queries(root, modules, List.of(), source)
                    .fileNeighbours(path + "/src/main/java/X.java")).value();

            assertEquals(path + "/src/test/java/XTest.java", neighbours.pairedFileAnswer(),
                    "The src module pairs its test through the tracked listing");
        }

        @Test
        @DisplayName("keeps Maven integration-test paths unpaired in the reverse direction")
        void keepsMavenIntegrationTestPathsUnpaired(@TempDir Path root) {
            var id = moduleId();
            var path = "services/" + id;
            var modules = List.of(module(id, path, Set.of("maven"),
                    Set.of("pom.xml", "src/main/java", "src/integrationTest/java")));
            var source = FileInventorySource.of(Set.of(
                    path + "/src/main/java/X.java", path + "/src/integrationTest/java/XTest.java"), Set.of());

            var integrationTest = answered(queries(root, modules, List.of(), source)
                    .fileNeighbours(path + "/src/integrationTest/java/XTest.java")).value();

            assertEquals("none", integrationTest.pairedFileAnswer(),
                    "A Maven integrationTest path has no production pair");
        }

        @Test
        @DisplayName("answers indeterminate when the tracked listing is incomplete")
        void answersIndeterminateForAnIncompleteListing(@TempDir Path root) {
            var id = moduleId();
            var path = "services/" + id;
            var modules = List.of(module(id, path, Set.of("maven"), Set.of("pom.xml", "src/main/java")));
            var incomplete = new FileInventorySource(Set.of(path + "/src/main/java/X.java"), Set.of(), false);

            var result = queries(root, modules, List.of(), incomplete)
                    .fileNeighbours(path + "/src/main/java/X.java");

            var indeterminate = indeterminate(result);
            assertAll("An incomplete listing leaves the file neighbours indeterminate",
                    () -> assertEquals(ArchitectureQueries.FILE_LISTING_INCOMPLETE_REASON, indeterminate.reason(),
                            "The answer names the incomplete-listing cause"),
                    () -> assertTrue(indeterminate.provenance().stream()
                                    .anyMatch(entry -> "file_listing".equals(entry.fact())),
                            "The answer names the tracked listing source"));
        }

        @Test
        @DisplayName("names the source of its paired-file, owning-module and adjacency facts")
        void namesItsSources(@TempDir Path root) {
            var id = moduleId();
            var path = "services/" + id;
            var modules = List.of(module(id, path, Set.of("maven"), Set.of("pom.xml", "src/main/java")));
            var source = FileInventorySource.of(Set.of(path + "/src/main/java/X.java"), Set.of());

            var answer = answered(queries(root, modules, List.of(), source)
                    .fileNeighbours(path + "/src/main/java/X.java"));

            assertAll("The file-neighbours answer names its sources",
                    () -> assertTrue(answer.provenance().contains(
                                    new QueryResult.Provenance("paired_file", "file_listing")),
                            "The paired file names the tracked listing"),
                    () -> assertTrue(answer.provenance().contains(
                                    new QueryResult.Provenance("owning_module", "module_discovery")),
                            "The owning module names the module discovery facts"),
                    () -> assertTrue(answer.provenance().contains(
                                    new QueryResult.Provenance("adjacent_modules", "derivation_merge")),
                            "The adjacency names the derivation merge"));
        }

        @Test
        @DisplayName("answers none for a file without a paired file")
        void answersNoneForAFileWithoutAPair(@TempDir Path root) {
            var id = moduleId();
            var path = "services/" + id;
            var modules = List.of(module(id, path, Set.of("maven"), Set.of("pom.xml", "src/main/java")));
            var source = FileInventorySource.of(Set.of(path + "/src/main/java/Lonely.java"), Set.of());

            var neighbours = answered(queries(root, modules, List.of(), source)
                    .fileNeighbours(path + "/src/main/java/Lonely.java")).value();

            assertAll("A file without a pair answers none",
                    () -> assertEquals("none", neighbours.pairedFileAnswer(),
                            "The paired-file answer is none"),
                    () -> assertNull(neighbours.pairedFile(), "No paired file is carried"));
        }
    }

    @Nested
    @DisplayName("of the owning module and adjacency")
    class OwnershipAndAdjacency {

        @Test
        @DisplayName("answers the owning module descriptor and the adjacent modules with provenance")
        void answersOwnerAndAdjacent(@TempDir Path root) {
            var firstId = moduleId();
            var secondId = moduleId();
            var firstPath = "services/" + firstId;
            var secondPath = "services/" + secondId;
            var modules = List.of(
                    module(firstId, firstPath, Set.of("maven"), Set.of("pom.xml", "src/main/java")),
                    module(secondId, secondPath, Set.of("maven"), Set.of("pom.xml", "src/main/java")));
            var results = List.of(ResolverExecutionResult.ran("maven",
                    List.of(new RawEdge(firstId, secondId, null))));

            var response = answered(queries(root, modules, results)
                    .fileNeighbours(firstPath + "/src/main/java/X.java"));
            var neighbours = response.value();
            var adjacent = answered(neighbours.adjacentModules()).value();

            assertAll("The owning module and its adjacent module",
                    () -> assertEquals(firstId, neighbours.owningModule().moduleId(),
                            "The descriptor names the owning module"),
                    () -> assertEquals(firstPath, neighbours.owningModule().path(),
                            "The descriptor names the owning module path"),
                    () -> assertEquals(1, adjacent.size(), "The adjacent module is one neighbour"),
                    () -> assertEquals(secondId, adjacent.getFirst().moduleId(),
                            "The direct dependency is the adjacent module"),
                    () -> assertEquals(List.of("maven"), adjacent.getFirst().resolverIds(),
                            "The adjacent module carries resolver provenance"),
                    () -> assertFalse(response.provenance().isEmpty(),
                            "The neighbours answer names its provenance"));
        }

        @Test
        @DisplayName("makes adjacency indeterminate when the owning module's edges are unknown")
        void makesAdjacencyIndeterminateForUnknownEdges(@TempDir Path root) {
            var firstId = moduleId();
            var secondId = moduleId();
            var firstPath = "services/" + firstId;
            var modules = List.of(
                    module(firstId, firstPath, Set.of("maven"), Set.of("pom.xml", "src/main/java")),
                    module(secondId, "services/" + secondId, Set.of("maven"), Set.of("pom.xml", "src/main/java")));
            var results = List.of(
                    ResolverExecutionResult.ran("project-script", List.of(new RawEdge(firstId, secondId, null))),
                    ResolverExecutionResult.notRun("maven", NonRunReason.FAILED_TO_START,
                            "the maven discovery job could not run"));
            var neighbours = answered(queries(root, modules, results)
                    .fileNeighbours(firstPath + "/src/main/java/X.java")).value();

            var indeterminate = indeterminate(neighbours.adjacentModules());
            assertAll("Unknown owning-module edges make adjacency indeterminate",
                    () -> assertEquals(FileNeighbours.MODULE_EDGES_UNKNOWN_REASON, indeterminate.reason(),
                            "The adjacency names the unknown-edges reason"),
                    () -> assertTrue(indeterminate.resolverReports().stream()
                                    .anyMatch(report -> "maven".equals(report.resolverId())
                                            && report.status() == ResolverStatus.NOT_RUN),
                            "The adjacency carries the not-run resolver report"));
        }

        @Test
        @DisplayName("makes adjacency indeterminate when a failing project-script resolver could add edges")
        void makesAdjacencyIndeterminateForAFailedProjectScript(@TempDir Path root) {
            var firstId = moduleId();
            var secondId = moduleId();
            var thirdId = moduleId();
            var firstPath = "services/" + firstId;
            var modules = List.of(
                    module(firstId, firstPath, Set.of("maven"), Set.of("pom.xml", "src/main/java")),
                    module(secondId, "services/" + secondId, Set.of("maven"), Set.of("pom.xml", "src/main/java")),
                    module(thirdId, "services/" + thirdId, Set.of("maven"), Set.of("pom.xml", "src/main/java")));
            var results = List.of(
                    ResolverExecutionResult.ran("maven", List.of(new RawEdge(firstId, secondId, null))),
                    ResolverExecutionResult.builder()
                            .resolverId("project-script")
                            .status(ResolverStatus.ERROR)
                            .nonRunReason(NonRunReason.NONE)
                            .diagnosticMessage("the enrolled edge resolver failed")
                            .edges(List.of())
                            .notes(List.of())
                            .build());

            var neighbours = answered(queries(root, modules, results)
                    .fileNeighbours(firstPath + "/src/main/java/X.java")).value();

            var indeterminate = indeterminate(neighbours.adjacentModules());
            assertAll("A failed project-script resolver leaves adjacency indeterminate",
                    () -> assertEquals(FileNeighbours.MODULE_EDGES_UNKNOWN_REASON, indeterminate.reason(),
                            "The adjacency names the unknown-edges reason"),
                    () -> assertTrue(indeterminate.resolverReports().stream()
                                    .anyMatch(report -> "project-script".equals(report.resolverId())
                                            && report.status() == ResolverStatus.ERROR),
                            "The adjacency carries the failed resolver report"));
        }

        @Test
        @DisplayName("answers the closed unattributed outcome for a path no source owns")
        void answersUnattributed(@TempDir Path root) {
            var id = moduleId();
            var path = "outside/" + id + "/X.java";
            var modules = List.of(module(id, "services/" + id, Set.of("maven"), Set.of()));

            var result = queries(root, modules, List.of()).fileNeighbours(path);

            var unattributed = assertInstanceOf(QueryResult.Unattributed.class, result,
                    "A path of no owner is unattributed");
            assertEquals(path, unattributed.path(), "The unattributed path is echoed");
        }

        @Test
        @DisplayName("answers the adjacency of a marshall-plugin module through the markdown resolver")
        void answersMarshallPluginAdjacency(@TempDir Path root) {
            var pluginId = moduleId();
            var targetId = moduleId();
            var pluginPath = "plugins/" + pluginId;
            var targetPath = "plugins/" + targetId;
            var modules = List.of(
                    module(pluginId, pluginPath, Set.of("marshall-plugin"), Set.of()),
                    module(targetId, targetPath, Set.of("documentation"), Set.of()));
            var results = List.of(ResolverExecutionResult.ran("markdown",
                    List.of(new RawEdge(pluginId, targetId, null))));

            var neighbours = answered(queries(root, modules, results)
                    .fileNeighbours(pluginPath + "/README.md")).value();
            var adjacent = answered(neighbours.adjacentModules()).value();

            assertAll("A marshall-plugin module's edges come from the markdown resolver",
                    () -> assertEquals(1, adjacent.size(), "The plugin module has one adjacent module"),
                    () -> assertEquals(targetId, adjacent.getFirst().moduleId(),
                            "The component reference target is the adjacent module"));
        }

        @Test
        @DisplayName("makes the adjacent-modules part indeterminate over an empty multi-module graph")
        void makesAdjacencyIndeterminate(@TempDir Path root) {
            var firstId = moduleId();
            var secondId = moduleId();
            var firstPath = "services/" + firstId;
            var modules = List.of(
                    module(firstId, firstPath, Set.of("maven"), Set.of("pom.xml", "src/main/java")),
                    module(secondId, "services/" + secondId, Set.of("maven"), Set.of("pom.xml", "src/main/java")));
            var results = List.of(
                    ResolverExecutionResult.ran("maven", List.of()),
                    ResolverExecutionResult.notRun("lsp", NonRunReason.ABSENT, "the language-server milestone"));

            var neighbours = answered(queries(root, modules, results)
                    .fileNeighbours(firstPath + "/src/main/java/X.java")).value();

            var indeterminate = indeterminate(neighbours.adjacentModules());
            assertAll("Empty graph over two modules makes adjacency indeterminate",
                    () -> assertEquals(ModuleGraph.EMPTY_GRAPH_REASON, indeterminate.reason(),
                            "The adjacency names the empty-graph reason"),
                    () -> assertTrue(indeterminate.resolverReports().stream()
                                    .anyMatch(report -> "lsp".equals(report.resolverId())),
                            "The adjacency carries the resolver status reports"));
        }
    }
}
