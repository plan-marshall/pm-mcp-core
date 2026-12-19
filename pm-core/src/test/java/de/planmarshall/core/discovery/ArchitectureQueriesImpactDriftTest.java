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
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.DomainCatalog;
import de.planmarshall.core.domain.EdgeDerivationAxis;
import de.planmarshall.core.domain.NonRunReason;
import de.planmarshall.core.domain.RawEdge;
import de.planmarshall.core.domain.ResolverExecutionResult;
import de.planmarshall.core.domain.ResolverStatus;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonList;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;

/**
 * The impact and drift queries (Domain Extensions § Architecture Query Resources, {@code impact} and {@code drift}):
 * the impact closure contains the reverse dependents and every repository-wide test module, an uncertifiable drift
 * comparison is {@code indeterminate} and never {@code changed}, an empty graph over two or more modules makes the
 * impact {@code indeterminate}, and a read of an unenrolled project is refused with the closed outcome.
 */
@EnableGeneratorController
@DisplayName("Architecture queries: impact and drift")
class ArchitectureQueriesImpactDriftTest {

    private static String moduleId() {
        return Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT);
    }

    private static DiscoveredModuleFacts module(String id, String path, Set<String> files, String descriptorHash) {
        return DiscoveredModuleFacts.builder()
                .moduleId(id)
                .path(path)
                .packaging("jar")
                .declaredDependencies(List.of())
                .buildSystems(Set.of("maven"))
                .testDirectoryPresent(true)
                .files(files)
                .coordinates(Map.of("maven", "de.planmarshall:" + id))
                .parent(null)
                .componentRefs(List.of())
                .descriptorHash(descriptorHash)
                .build();
    }

    private static BuildMapReader.Reading reading() {
        var routes = new LinkedHashMap<String, List<BuildMapEntry>>();
        routes.put("java", List.of(new BuildMapEntry(
                new BuildMapRoute("services/*/src/main/*", BuildMapRole.PRODUCTION), BuildClass.COMPILE)));
        return new BuildMapReader.Reading.Read(new BuildMap(routes));
    }

    private static ArchitectureQueries queries(Path root, List<DiscoveredModuleFacts> modules,
            List<ResolverExecutionResult> results, JsonValue snapshotValue,
            ArchitectureQueries.EnrolmentCheck enrolment) {
        return queries(root, modules, results, snapshotValue, enrolment, FileInventorySource.of(Set.of(), Set.of()));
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
            List<ResolverExecutionResult> results, JsonValue snapshotValue,
            ArchitectureQueries.EnrolmentCheck enrolment, FileInventorySource source) {
        return queries(root, modules, results, snapshotValue, enrolment, source, reading());
    }

    private static ArchitectureQueries queries(Path root, List<DiscoveredModuleFacts> modules,
            List<ResolverExecutionResult> results, JsonValue snapshotValue,
            ArchitectureQueries.EnrolmentCheck enrolment, FileInventorySource source,
            BuildMapReader.Reading buildMapReading) {
        var ids = modules.stream().map(DiscoveredModuleFacts::moduleId).collect(Collectors.toSet());
        var roots = new LinkedHashMap<String, String>();
        modules.forEach(module -> roots.put(module.path(), module.moduleId()));
        return new ArchitectureQueries(ArchitectureQueries.Inputs.builder()
                .projectRoot(root)
                .modules(modules)
                .derivation(new DerivationMerge().merge(ids, withDefaultResolvers(results)))
                .owningModule(OwningModule.of(roots,
                        new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of())))
                .buildMapReading(buildMapReading)
                .fileInventorySource(source)
                .domainCatalog(DomainCatalog.of(List.of()))
                .snapshotValue(snapshotValue)
                .enrolment(enrolment)
                .build());
    }

    private static BuildMapReader.Reading verificationReading() {
        var routes = new LinkedHashMap<String, List<BuildMapEntry>>();
        routes.put("java", List.of(
                new BuildMapEntry(new BuildMapRoute("services/*/src/main/*", BuildMapRole.PRODUCTION),
                        BuildClass.COMPILE),
                new BuildMapEntry(new BuildMapRoute("services/*/src/test/*", BuildMapRole.TEST),
                        BuildClass.MODULE_TESTS)));
        return new BuildMapReader.Reading.Read(new BuildMap(routes));
    }

    private static JsonValue snapshotValue(DiscoveredModuleFacts module) {
        var snapshot = new ModuleDiscoverySnapshot("b".repeat(64), List.of(module), List.of());
        return ModuleDiscoveryFact.value(snapshot);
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

    private static final JsonValue EMPTY_SNAPSHOT = new JsonValue.JsonObject(Map.of());

    @Nested
    @DisplayName("of the impact closure")
    class ImpactQuery {

        @Test
        @DisplayName("contains the reverse dependents and every repository-wide test module")
        void containsReverseDependentsAndRepositoryWideTests(@TempDir Path root) {
            var coreId = moduleId();
            var appId = moduleId();
            var namingId = moduleId();
            var modules = List.of(
                    module(coreId, "services/" + coreId, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(appId, "services/" + appId, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(namingId, "services/" + namingId, Set.of("pom.xml", "src/test/java"), "a".repeat(64)));
            var results = List.of(ResolverExecutionResult.ran("maven", List.of(new RawEdge(appId, coreId, null))));
            var source = FileInventorySource.of(Set.of(
                    "services/" + coreId + "/src/main/java/Core.java",
                    "services/" + appId + "/src/main/java/App.java",
                    "services/" + namingId + "/src/test/java/NamingTest.java"), Set.of());

            var result = queries(root, modules, results, EMPTY_SNAPSHOT, () -> true, source)
                    .impact(List.of(coreId));

            var answered = answered(result);
            var closure = answered.value();
            assertAll("The impact closure covers dependents and whole-tree tests",
                    () -> assertEquals(Set.of(coreId, appId, namingId), Set.copyOf(closure.closure()),
                            "The closure holds both modules and the whole-tree test"),
                    () -> assertTrue(closure.reverseDependents().contains(appId),
                            "The transitive reverse dependent is listed"),
                    () -> assertTrue(closure.repositoryWideTestModules().contains(namingId),
                            "The whole-tree test is listed from tracked"),
                    () -> assertTrue(answered.provenance().stream()
                                    .anyMatch(entry -> "file_listing".equals(entry.source())),
                            "The impact answer names the tracked listing source"),
                    () -> assertFalse(closure.verification().commands().isEmpty(),
                            "The closure derives a verification command set"));
        }

        @Test
        @DisplayName("recognizes a repository-wide test module from the tracked listing")
        void containsRepositoryWideTestFromTrackedListing(@TempDir Path root) {
            var coreId = moduleId();
            var namingId = moduleId();
            var modules = List.of(
                    module(coreId, "services/" + coreId, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(namingId, "services/" + namingId, Set.of("pom.xml", "src/test/java"), "a".repeat(64)));
            var results = List.of(ResolverExecutionResult.ran("maven",
                    List.of(new RawEdge(namingId, coreId, null))));
            var source = FileInventorySource.of(
                    Set.of("services/" + coreId + "/src/main/java/Core.java",
                            "services/" + namingId + "/src/test/java/NamingTest.java"), Set.of());

            var closure = answered(queries(root, modules, results, EMPTY_SNAPSHOT, () -> true, source)
                    .impact(List.of(coreId))).value();

            assertAll("The tracked listing supplies the whole-tree test module",
                    () -> assertTrue(closure.repositoryWideTestModules().contains(namingId),
                            "The whole-tree test module is recognized from tracked"),
                    () -> assertTrue(closure.closure().contains(namingId),
                            "The whole-tree test module is in the closure"));
        }

        @Test
        @DisplayName("excludes a requested seed module from the reverse dependents")
        void excludesSeedsFromReverseDependents(@TempDir Path root) {
            var coreId = moduleId();
            var appId = moduleId();
            var modules = List.of(
                    module(coreId, "services/" + coreId, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(appId, "services/" + appId, Set.of("pom.xml", "src/main/java"), "a".repeat(64)));
            var results = List.of(ResolverExecutionResult.ran("maven", List.of(new RawEdge(appId, coreId, null))));
            var source = FileInventorySource.of(Set.of(
                    "services/" + coreId + "/src/main/java/Core.java",
                    "services/" + appId + "/src/main/java/App.java"), Set.of());

            var closure = answered(queries(root, modules, results, EMPTY_SNAPSHOT, () -> true, source)
                    .impact(List.of(coreId, appId))).value();

            assertAll("A requested module is not its own reverse dependent",
                    () -> assertFalse(closure.reverseDependents().contains(appId),
                            "The requested dependent is not listed as a reverse dependent"),
                    () -> assertEquals(List.of(coreId, appId).stream().sorted().toList(),
                            closure.modules().stream().sorted().toList(),
                            "Both requested modules are in the modules list"));
        }

        @Test
        @DisplayName("answers indeterminate when a nonempty graph still misses a failed resolver's edges")
        void answersIndeterminateForAFailedResolver(@TempDir Path root) {
            var coreId = moduleId();
            var appId = moduleId();
            var modules = List.of(
                    module(coreId, "services/" + coreId, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(appId, "services/" + appId, Set.of("pom.xml", "src/main/java"), "a".repeat(64)));
            var results = List.of(
                    ResolverExecutionResult.ran("maven", List.of(new RawEdge(appId, coreId, null))),
                    ResolverExecutionResult.builder()
                            .resolverId("project-script")
                            .status(ResolverStatus.ERROR)
                            .nonRunReason(NonRunReason.NONE)
                            .diagnosticMessage("the enrolled edge resolver failed")
                            .edges(List.of())
                            .notes(List.of())
                            .build());

            var result = queries(root, modules, results, EMPTY_SNAPSHOT, () -> true).impact(List.of(coreId));

            var indeterminate = indeterminate(result);
            assertAll("A partial graph makes the impact indeterminate",
                    () -> assertEquals(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON, indeterminate.reason(),
                            "The answer names the unknown-edges reason"),
                    () -> assertTrue(indeterminate.resolverReports().stream()
                                    .anyMatch(report -> "project-script".equals(report.resolverId())
                                            && report.status() == ResolverStatus.ERROR),
                            "The answer carries the failed resolver report"));
        }

        @Test
        @DisplayName("answers indeterminate when the module graph is empty over two or more modules")
        void answersIndeterminateOverAnEmptyGraph(@TempDir Path root) {
            var first = moduleId();
            var second = moduleId();
            var modules = List.of(
                    module(first, "services/" + first, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(second, "services/" + second, Set.of("pom.xml", "src/main/java"), "a".repeat(64)));
            var results = List.of(
                    ResolverExecutionResult.ran("maven", List.of()),
                    ResolverExecutionResult.notRun("lsp", NonRunReason.ABSENT, "the language-server milestone"));

            var result = queries(root, modules, results, EMPTY_SNAPSHOT, () -> true).impact(List.of(first));

            var indeterminate = indeterminate(result);
            assertAll("The impact over an empty multi-module graph is indeterminate",
                    () -> assertEquals(ModuleGraph.EMPTY_GRAPH_REASON, indeterminate.reason(),
                            "The answer names the empty-graph reason"),
                    () -> assertTrue(indeterminate.resolverReports().stream()
                                    .anyMatch(report -> "lsp".equals(report.resolverId())),
                            "The answer carries the resolver status reports"));
        }

        @Test
        @DisplayName("refuses a read of an unenrolled project")
        void refusesUnenrolled(@TempDir Path root) {
            var first = moduleId();
            var modules = List.of(module(first, "services/" + first, Set.of("pom.xml", "src/main/java"),
                    "a".repeat(64)));
            var result = queries(root, modules, List.of(ResolverExecutionResult.ran("maven", List.of())),
                    EMPTY_SNAPSHOT, () -> false).impact(List.of(first));

            assertInstanceOf(QueryResult.Refused.class, result, "The unenrolled impact read is refused");
        }

        @Test
        @DisplayName("answers indeterminate when the tracked listing is incomplete")
        void answersIndeterminateForAnIncompleteListing(@TempDir Path root) {
            var coreId = moduleId();
            var modules = List.of(module(coreId, "services/" + coreId, Set.of("pom.xml", "src/main/java"),
                    "a".repeat(64)));
            var incomplete = new FileInventorySource(Set.of("services/" + coreId + "/src/main/java/Core.java"),
                    Set.of(), false);

            var result = queries(root, modules, List.of(ResolverExecutionResult.ran("maven", List.of())),
                    EMPTY_SNAPSHOT, () -> true, incomplete).impact(List.of(coreId));

            var indeterminate = indeterminate(result);
            assertAll("An incomplete listing is indeterminate with its cause",
                    () -> assertTrue(indeterminate.reason().startsWith(
                                    ArchitectureQueries.FILE_LISTING_INCOMPLETE_REASON),
                            "The answer names the incomplete-listing cause"),
                    () -> assertTrue(indeterminate.reason().contains("tracked file listing"),
                            "The reason carries the incomplete listing's cause"),
                    () -> assertTrue(indeterminate.provenance().stream()
                                    .anyMatch(entry -> "file_listing".equals(entry.fact())
                                            && "file_listing".equals(entry.source())),
                            "The answer names the tracked listing fact and source"));
        }

        @Test
        @DisplayName("answers indeterminate for the impact footprint over an incomplete listing")
        void impactFootprintIndeterminateForIncompleteListing(@TempDir Path root) {
            var coreId = moduleId();
            var path = "services/" + coreId;
            var modules = List.of(module(coreId, path, Set.of("pom.xml", "src/main/java"), "a".repeat(64)));
            var incomplete = new FileInventorySource(Set.of(path + "/src/main/java/Core.java"), Set.of(), false);

            var indeterminate = indeterminate(queries(root, modules,
                    List.of(ResolverExecutionResult.ran("maven", List.of())), EMPTY_SNAPSHOT, () -> true, incomplete)
                    .impactFootprint(List.of(path + "/src/main/java/Core.java")));

            assertTrue(indeterminate.reason().startsWith(ArchitectureQueries.FILE_LISTING_INCOMPLETE_REASON),
                    "The footprint over an incomplete listing is indeterminate");
        }

        @Test
        @DisplayName("derives the verification from the tracked listing for a module without probe files")
        void derivesVerificationFromTheTrackedListing(@TempDir Path root) {
            var coreId = moduleId();
            var corePath = "services/" + coreId;
            var modules = List.of(module(coreId, corePath, Set.of(), "a".repeat(64)));
            var source = FileInventorySource.of(Set.of(corePath + "/src/main/java/Core.java"), Set.of());

            var closure = answered(queries(root, modules,
                    List.of(ResolverExecutionResult.ran("maven", List.of())), EMPTY_SNAPSHOT, () -> true, source,
                    verificationReading()).impact(List.of(coreId))).value();

            assertTrue(closure.verification().commands().contains(command("java", coreId, "compile")),
                    "The tracked listing supplies the verification path");
        }

        @Test
        @DisplayName("answers the sentinel over a generated large listing within the time bound")
        void answersLargeListingWithinTimeBound(@TempDir Path root) {
            var moduleCount = 1_500;
            var pathCount = 250_000;
            var modules = new ArrayList<DiscoveredModuleFacts>(moduleCount);
            for (var index = 0; index < moduleCount; index++) {
                modules.add(module("m" + index, "services/m" + index, Set.of("pom.xml", "src/main/java"),
                        "a".repeat(64)));
            }
            var tracked = new LinkedHashSet<String>(pathCount + 1);
            for (var index = 0; index < pathCount; index++) {
                tracked.add("services/m" + (index % moduleCount) + "/src/main/java/File" + index + ".java");
            }
            var sentinel = "services/m" + (moduleCount - 1) + "/src/test/java/ArchTest.java";
            tracked.add(sentinel);
            var source = FileInventorySource.of(Set.copyOf(tracked), Set.of());
            var withoutSentinel = new LinkedHashSet<>(tracked);
            withoutSentinel.remove(sentinel);
            var controlSource = FileInventorySource.of(Set.copyOf(withoutSentinel), Set.of());
            var results = List.of(ResolverExecutionResult.ran("maven",
                    List.of(new RawEdge("m1", "m0", null))));
            var withSentinel = queries(root, List.copyOf(modules), results, EMPTY_SNAPSHOT, () -> true, source);
            var withoutSentinelQueries = queries(root, List.copyOf(modules), results, EMPTY_SNAPSHOT, () -> true,
                    controlSource);

            var closure = assertTimeoutPreemptively(Duration.ofSeconds(3),
                    () -> answered(withSentinel.impact(List.of("m0"))).value(),
                    "The impact closure must be linear in the tracked listing");
            var control = assertTimeoutPreemptively(Duration.ofSeconds(3),
                    () -> answered(withoutSentinelQueries.impact(List.of("m0"))).value(),
                    "The control impact closure must be linear too");

            assertAll("The large listing yields the sentinel",
                    () -> assertTrue(closure.repositoryWideTestModules().contains("m" + (moduleCount - 1)),
                            "The sentinel test module is in the closure"),
                    () -> assertFalse(control.repositoryWideTestModules().contains("m" + (moduleCount - 1)),
                            "Without the sentinel file the module is not selected"));
        }

        @Test
        @DisplayName("answers the closure of the impact footprint")
        void impactFootprintClosure(@TempDir Path root) {
            var coreId = moduleId();
            var appId = moduleId();
            var path = "services/" + coreId;
            var modules = List.of(
                    module(coreId, path, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(appId, "services/" + appId, Set.of("pom.xml", "src/main/java"), "a".repeat(64)));
            var results = List.of(ResolverExecutionResult.ran("maven",
                    List.of(new RawEdge(appId, coreId, null))));
            var source = FileInventorySource.of(Set.of(path + "/src/main/java/Core.java",
                    "services/" + appId + "/src/main/java/App.java"), Set.of());

            var closure = answered(queries(root, modules, results, EMPTY_SNAPSHOT, () -> true, source)
                    .impactFootprint(List.of(path + "/src/main/java/Core.java"))).value();

            assertEquals(Set.of(coreId, appId), Set.copyOf(closure.closure()),
                    "Closure holds the owning module and dependent");
        }

        @Test
        @DisplayName("answers indeterminate for the footprint over an empty multi-module graph")
        void impactFootprintIndeterminateForAnEmptyGraph(@TempDir Path root) {
            var coreId = moduleId();
            var appId = moduleId();
            var path = "services/" + coreId;
            var modules = List.of(
                    module(coreId, path, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(appId, "services/" + appId, Set.of("pom.xml", "src/main/java"), "a".repeat(64)));
            var source = FileInventorySource.of(Set.of(path + "/src/main/java/Core.java"),
                    Set.of());

            var indeterminate = indeterminate(queries(root, modules,
                    List.of(ResolverExecutionResult.ran("maven", List.of())), EMPTY_SNAPSHOT, () -> true, source)
                    .impactFootprint(List.of(path + "/src/main/java/Core.java")));

            assertEquals(ModuleGraph.EMPTY_GRAPH_REASON, indeterminate.reason(),
                    "An empty graph makes footprint indeterminate");
        }

        @Test
        @DisplayName("refuses the impact footprint of an unenrolled project with the closed code")
        void impactFootprintUnenrolled(@TempDir Path root) {
            var coreId = moduleId();
            var path = "services/" + coreId;
            var modules = List.of(module(coreId, path, Set.of("pom.xml", "src/main/java"), "a".repeat(64)));
            var source = FileInventorySource.of(Set.of(path + "/src/main/java/Core.java"), Set.of());

            var refused = assertInstanceOf(QueryResult.Refused.class,
                    queries(root, modules, List.of(ResolverExecutionResult.ran("maven", List.of())),
                            EMPTY_SNAPSHOT, () -> false, source)
                            .impactFootprint(List.of(path + "/src/main/java/Core.java")),
                    "An unenrolled footprint is refused");

            assertEquals(QueryResult.Refused.PROJECT_NOT_ENROLLED, refused.code(),
                    "The refusal carries the closed project-not-enrolled code");
        }

        @Test
        @DisplayName("refuses the impact derivation when the build map read is refused")
        void impactRefusesARefusedBuildMap(@TempDir Path root) {
            var coreId = moduleId();
            var modules = List.of(module(coreId, "services/" + coreId, Set.of("pom.xml", "src/main/java"),
                    "a".repeat(64)));
            var refusal = new BuildMapRefusal(BuildMapRefusal.Code.UNSEEDED, BuildMapReader.RELATIVE_PATH,
                    "the build map is absent");
            var source = FileInventorySource.of(Set.of("services/" + coreId + "/src/main/java/Core.java"),
                    Set.of());

            var result = queries(root, modules, List.of(ResolverExecutionResult.ran("maven", List.of())),
                    EMPTY_SNAPSHOT, () -> true, source, new BuildMapReader.Reading.Refused(refusal))
                    .impact(List.of(coreId));

            var refused = assertInstanceOf(QueryResult.Refused.class, result,
                    "A refused build map refuses the impact derivation");
            assertEquals(BuildMapRefusal.Code.UNSEEDED.wire(), refused.code(),
                    "The impact refusal carries the build-map refusal code");
        }

        @Test
        @DisplayName("refuses the impact footprint derivation when the build map read is refused")
        void impactFootprintRefusesARefusedBuildMap(@TempDir Path root) {
            var coreId = moduleId();
            var path = "services/" + coreId;
            var modules = List.of(module(coreId, path, Set.of("pom.xml", "src/main/java"), "a".repeat(64)));
            var refusal = new BuildMapRefusal(BuildMapRefusal.Code.INVALID, BuildMapReader.RELATIVE_PATH,
                    "the build map is malformed");
            var source = FileInventorySource.of(Set.of(path + "/src/main/java/Core.java"), Set.of());

            var result = queries(root, modules, List.of(ResolverExecutionResult.ran("maven", List.of())),
                    EMPTY_SNAPSHOT, () -> true, source, new BuildMapReader.Reading.Refused(refusal))
                    .impactFootprint(List.of(path + "/src/main/java/Core.java"));

            var refused = assertInstanceOf(QueryResult.Refused.class, result,
                    "A refused build map refuses the impact footprint derivation");
            assertEquals(BuildMapRefusal.Code.INVALID.wire(), refused.code(),
                    "The footprint refusal carries the build-map refusal code");
        }

        @Test
        @DisplayName("a root module is not a whole-tree test module for a submodule test")
        void rootModuleDoesNotOwnSubmoduleTest() {
            var rootId = moduleId();
            var serviceId = moduleId();
            var rootModule = module(rootId, ".", Set.of("pom.xml", "src/main/java"), "a".repeat(64));
            var serviceModule = module(serviceId, "services/" + serviceId, Set.of("pom.xml", "src/test/java"),
                    "a".repeat(64));
            var tracked = Set.of("src/main/java/Root.java",
                    "services/" + serviceId + "/src/test/java/NamingTest.java");

            var repositoryWide = ImpactClosure.repositoryWideTestModules(List.of(rootModule, serviceModule), tracked);

            assertAll("The nested module owns its whole-tree test source",
                    () -> assertEquals(List.of(serviceId), repositoryWide,
                            "The root module is not listed as repository-wide"),
                    () -> assertTrue(ImpactClosure.isRepositoryWideTestModule(serviceModule,
                                    List.of(rootModule, serviceModule), tracked),
                            "The nested module is listed as repository-wide"));
        }

        @Test
        @DisplayName("an impact over the root module derives no command for a nested module")
        void rootImpactDoesNotDeriveNestedModuleCommand(@TempDir Path root) {
            var rootId = moduleId();
            var serviceId = moduleId();
            var servicePath = "services/" + serviceId;
            var modules = List.of(
                    module(rootId, ".", Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(serviceId, servicePath, Set.of("pom.xml", "src/main/java"), "a".repeat(64)));
            var results = List.of(ResolverExecutionResult.ran("maven",
                    List.of(new RawEdge(rootId, serviceId, null))));
            var source = FileInventorySource.of(Set.of("src/main/java/Root.java",
                    servicePath + "/src/main/java/Service.java"), Set.of());

            var closure = answered(queries(root, modules, results, EMPTY_SNAPSHOT, () -> true, source)
                    .impact(List.of(rootId))).value();
            var serviceCommand = command("java", serviceId, "compile");

            assertAll("The nested module's tracked paths stay outside the root closure",
                    () -> assertEquals(List.of(rootId), closure.closure(),
                            "The closure holds the root module alone"),
                    () -> assertFalse(closure.verification().commands().contains(serviceCommand),
                            "The nested module contributes no command"));
        }

        @Test
        @DisplayName("seeds, reverse dependents and whole-tree tests each contribute their commands")
        void verificationIsAssertedByContent(@TempDir Path root) {
            var coreId = moduleId();
            var appId = moduleId();
            var namingId = moduleId();
            var corePath = "services/" + coreId;
            var appPath = "services/" + appId;
            var namingPath = "services/" + namingId;
            var modules = List.of(
                    module(coreId, corePath, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(appId, appPath, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(namingId, namingPath, Set.of("pom.xml", "src/test/java"), "a".repeat(64)));
            var results = List.of(ResolverExecutionResult.ran("maven",
                    List.of(new RawEdge(appId, coreId, null))));
            var source = FileInventorySource.of(Set.of(
                    corePath + "/src/main/java/Core.java",
                    appPath + "/src/main/java/App.java",
                    namingPath + "/src/test/java/NamingTest.java"), Set.of());
            var full = answered(queries(root, modules, results, EMPTY_SNAPSHOT, () -> true, source,
                    verificationReading()).impact(List.of(coreId))).value();
            var rootEntry = Map.of(corePath, coreId, appPath, appId, namingPath, namingId);
            var owning = OwningModule.of(rootEntry,
                    new PathAttributionMerge.AttributionTable(List.of(), List.of(), List.of()));
            var seedOnly = ((DeriveVerification.Outcome.Derived) DeriveVerification.derive(verificationReading(),
                    owning, List.of(corePath + "/src/main/java/Core.java"), Set.of(), Map.of())).plan();
            var direct = ((DeriveVerification.Outcome.Derived) DeriveVerification.derive(verificationReading(),
                    owning, List.of(corePath + "/src/main/java/Core.java",
                            appPath + "/src/main/java/App.java",
                            namingPath + "/src/test/java/NamingTest.java"), Set.of(), Map.of())).plan();
            var withoutDependentEdge = answered(
                    queries(root, modules, List.of(ResolverExecutionResult.ran("maven",
                                    List.of(new RawEdge(namingId, coreId, null)))),
                            EMPTY_SNAPSHOT, () -> true, source, verificationReading())
                            .impact(List.of(coreId))).value();
            var withoutTestFile = answered(
                    queries(root, modules, results, EMPTY_SNAPSHOT, () -> true,
                            FileInventorySource.of(Set.of(corePath + "/src/main/java/Core.java",
                                    appPath + "/src/main/java/App.java",
                                    namingPath + "/src/main/java/Unrelated.java"), Set.of()),
                            verificationReading()).impact(List.of(coreId))).value();
            var seedCommand = command("java", coreId, "compile");
            var dependentCommand = command("java", appId, "compile");
            var wholeTreeTestCommand = command("java", namingId, "module-tests");

            assertAll("The impact verification reads its paths from the tracked listing",
                    () -> assertTrue(full.verification().commands().contains(seedCommand),
                            "The seed contributes its compile command"),
                    () -> assertTrue(full.verification().commands().contains(dependentCommand),
                            "The reverse dependent contributes its compile command"),
                    () -> assertTrue(full.verification().commands().contains(wholeTreeTestCommand),
                            "Whole-tree test contributes module-tests"),
                    () -> assertFalse(seedOnly.commands().contains(dependentCommand),
                            "A seed-only mutant lacks the reverse dependent's command"),
                    () -> assertFalse(seedOnly.commands().contains(wholeTreeTestCommand),
                            "Seed-only mutant lacks whole-tree test command"),
                    () -> assertEquals(Set.copyOf(full.verification().commands()),
                            Set.copyOf(direct.commands()),
                            "Closure commands equal direct commands over paths"),
                    () -> assertFalse(withoutTestFile.verification().commands().contains(wholeTreeTestCommand),
                            "Without the test file its command is absent"),
                    () -> assertFalse(withoutTestFile.closure().contains(namingId),
                            "Without tracked test file it is not closure"),
                    () -> assertFalse(withoutDependentEdge.verification().commands().contains(dependentCommand),
                            "Without dependent edge its command is absent"));
        }

        @Test
        @DisplayName("refuses an impact request that names no module")
        void refusesAnEmptyImpactRequest(@TempDir Path root) {
            var id = moduleId();
            var modules = List.of(module(id, "services/" + id, Set.of("pom.xml", "src/main/java"),
                    "a".repeat(64)));
            var source = FileInventorySource.of(Set.of("services/" + id + "/src/main/java/Core.java"), Set.of());

            var result = queries(root, modules, List.of(ResolverExecutionResult.ran("maven", List.of())),
                    EMPTY_SNAPSHOT, () -> true, source).impact(List.of());

            var refused = assertInstanceOf(QueryResult.Refused.class, result,
                    "An empty impact request is refused");
            assertEquals("empty_impact_request", refused.code(),
                    "The refusal names empty_impact_request");
        }

        @Test
        @DisplayName("honours the repository-wide test override in both directions")
        void honoursTheRepositoryWideTestOverride(@TempDir Path root) throws Exception {
            var seedId = moduleId();
            var forcedId = moduleId();
            var excludedId = moduleId();
            var conventionId = moduleId();
            var seedPath = "services/" + seedId;
            var forcedPath = "services/" + forcedId;
            var excludedPath = "services/" + excludedId;
            var conventionPath = "services/" + conventionId;
            var modules = List.of(
                    module(seedId, seedPath, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(forcedId, forcedPath, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(excludedId, excludedPath, Set.of("pom.xml", "src/test/java"), "a".repeat(64)),
                    module(conventionId, conventionPath, Set.of("pom.xml", "src/test/java"), "a".repeat(64)));
            writeEnrichment(root, forcedId, forcedPath, ",\n  \"repository_wide_test_module\": true");
            writeEnrichment(root, excludedId, excludedPath, ",\n  \"repository_wide_test_module\": false");
            var results = List.of(ResolverExecutionResult.ran("maven",
                    List.of(new RawEdge(conventionId, seedId, null))));
            var source = FileInventorySource.of(Set.of(
                    seedPath + "/src/main/java/Seed.java",
                    excludedPath + "/src/test/java/NamingTest.java",
                    conventionPath + "/src/test/java/ArchTest.java"), Set.of());

            var answer = answered(queries(root, modules, results,
                    EMPTY_SNAPSHOT, () -> true, source).impact(List.of(seedId)));
            var closure = answer.value();

            assertAll("The enrichment override decides the repository-wide test module",
                    () -> assertTrue(closure.repositoryWideTestModules().contains(forcedId),
                            "The override true selects a module without a suffix test"),
                    () -> assertFalse(closure.repositoryWideTestModules().contains(excludedId),
                            "The override false excludes a module with a suffix test"),
                    () -> assertTrue(closure.repositoryWideTestModules().contains(conventionId),
                            "An absent override keeps the suffix convention"),
                    () -> assertTrue(answer.provenance().stream()
                                    .anyMatch(entry -> "repository_wide_override".equals(entry.fact())
                                            && "enrichment_files".equals(entry.source())),
                            "The impact answer names the enrichment source"));
        }

        @Test
        @DisplayName("selects the module carrying the test, not the module holding the standard (PM-WATCH-EXT-10)")
        void selectsTheModuleCarryingTheTest() {
            var standardId = moduleId();
            var checkerId = moduleId();
            var standardPath = "services/" + standardId;
            var checkerPath = "services/" + checkerId;
            var modules = List.of(
                    module(standardId, standardPath, Set.of("pom.xml", "src/main/java"), "a".repeat(64)),
                    module(checkerId, checkerPath, Set.of("pom.xml", "src/test/java"), "a".repeat(64)));
            var tracked = Set.of(
                    standardPath + "/src/main/java/NamingStandard.java",
                    checkerPath + "/src/test/java/NamingTest.java");

            var repositoryWide = ImpactClosure.repositoryWideTestModules(modules, tracked);

            assertAll("The module with the checking test is selected",
                    () -> assertEquals(List.of(checkerId), repositoryWide,
                            "The module carrying the test is the repository-wide module"),
                    () -> assertFalse(repositoryWide.contains(standardId),
                            "The module holding the standard is not selected"));
        }

        private static void writeEnrichment(Path root, String moduleId, String modulePath, String extra)
                throws IOException {
            var file = root.resolve(".marshall/project-architecture").resolve(moduleId).resolve("enriched.json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{\n  \"format_version\": 1,\n  \"module_path\": \"" + modulePath
                    + "\",\n  \"responsibility\": \"does things\"" + extra + "\n}", StandardCharsets.UTF_8);
        }

        private static VerificationPlan.Command command(String domain, String module, String verb) {
            return VerificationPlan.Command.builder()
                    .domain(domain)
                    .scope(VerificationPlan.Scope.MODULE)
                    .module(module)
                    .verb(verb)
                    .kind(VerificationPlan.Kind.BUILD)
                    .build();
        }
    }

    @Nested
    @DisplayName("of the drift report")
    class DriftQuery {

        @Test
        @DisplayName("reports an uncertifiable comparison indeterminate and never changed")
        void reportsUncertifiableComparisonIndeterminate(@TempDir Path root) {
            var id = moduleId();
            var snapshotModule = module(id, "services/" + id, Set.of("pom.xml", "src/main/java"), "a".repeat(64));
            var changedFiles = module(id, "services/" + id,
                    Set.of("pom.xml", "src/main/java", "build.gradle"), "a".repeat(64));

            var answered = answered(queries(root, List.of(changedFiles),
                    List.of(ResolverExecutionResult.ran("maven", List.of())), snapshotValue(snapshotModule),
                    () -> true).drift());
            var report = answered.value();

            assertAll("A non-digest fact difference is indeterminate",
                    () -> assertTrue(report.changed().isEmpty(),
                            "The module is never certified changed without a digest"),
                    () -> assertEquals(1, report.indeterminate().size(),
                            "The module lands in the indeterminate list"),
                    () -> assertEquals(id, report.indeterminate().getFirst().module(),
                            "The indeterminate entry names the module"),
                    () -> assertTrue(report.indeterminate().getFirst().reason().contains("files"),
                            "The indeterminate reason names the uncertified fact"),
                    () -> assertFalse(answered.provenance().isEmpty(),
                            "The drift answer names its provenance"));
        }

        @Test
        @DisplayName("reports a snapshot with job_facts indeterminate as an uncertifiable fact")
        void reportsJobFactsIndeterminate(@TempDir Path root) {
            var id = moduleId();
            var current = module(id, "services/" + id, Set.of("pom.xml", "src/main/java"), "a".repeat(64));
            var base =
                    (JsonObject) snapshotValue(current);
            var moduleValue = (JsonObject) ((JsonList) base.get("modules").orElseThrow()).elements().getFirst();
            var members = new LinkedHashMap<>(moduleValue.members());
            var jobValue = new JsonObject(Map.of(
                    "cache_key", new JsonString("a".repeat(64)),
                    "outcome", new JsonString("ran"),
                    "reported", new JsonValue.JsonBoolean(true),
                    "plugins", new JsonList(List.of(new JsonString("org.example:plugin")))));
            members.put("job_facts", new JsonObject(Map.of("maven.modules",
                    new JsonObject(Map.of("job_id", new JsonString("b-0000000000000000"),
                            "value", jobValue)))));
            var snapshotMembers = new LinkedHashMap<>(base.members());
            snapshotMembers.put("modules", new JsonList(List.of(new JsonObject(members))));
            var valueWithJobFacts = new JsonObject(snapshotMembers);

            var report = answered(queries(root, List.of(current),
                    List.of(ResolverExecutionResult.ran("maven", List.of())), valueWithJobFacts, () -> true)
                    .drift()).value();

            assertAll("Discovery job facts are never certified unchanged",
                    () -> assertTrue(report.changed().isEmpty(),
                            "The module is not certified changed on job facts"),
                    () -> assertEquals(1, report.indeterminate().size(),
                            "The module lands in the indeterminate list"),
                    () -> assertEquals("the snapshot carries job_facts beyond the descriptor digest",
                            report.indeterminate().getFirst().reason(),
                            "The reason states the job_facts wording"));
        }

        @Test
        @DisplayName("reports a snapshot-only module indeterminate")
        void reportsASnapshotOnlyModuleIndeterminate(@TempDir Path root) {
            var id = moduleId();
            var extraId = moduleId();
            var current = module(id, "services/" + id, Set.of("pom.xml", "src/main/java"), "a".repeat(64));
            var extra = module(extraId, "services/" + extraId, Set.of("pom.xml", "src/main/java"), "a".repeat(64));
            var snapshot = new ModuleDiscoverySnapshot("b".repeat(64), List.of(current, extra), List.of());

            var report = answered(queries(root, List.of(current),
                    List.of(ResolverExecutionResult.ran("maven", List.of())),
                    ModuleDiscoveryFact.value(snapshot), () -> true).drift()).value();

            assertAll("A module the crawl no longer discovers is indeterminate",
                    () -> assertTrue(report.changed().isEmpty(), "Nothing is certified changed"),
                    () -> assertTrue(report.indeterminate().stream()
                                    .anyMatch(entry -> entry.module().equals(extraId)
                                            && entry.reason().contains("the crawl did not discover")),
                            "Snapshot-only module lands indeterminate"));
        }

        @Test
        @DisplayName("reports every module indeterminate when the snapshot carries no modules array")
        void reportsASnapshotWithoutModulesArray(@TempDir Path root) {
            var id = moduleId();
            var current = module(id, "services/" + id, Set.of("pom.xml", "src/main/java"), "a".repeat(64));

            var report = answered(queries(root, List.of(current),
                    List.of(ResolverExecutionResult.ran("maven", List.of())), EMPTY_SNAPSHOT, () -> true)
                    .drift()).value();

            assertAll("A snapshot without modules cannot certify a module",
                    () -> assertTrue(report.changed().isEmpty(), "Nothing is certified changed"),
                    () -> assertEquals(1, report.indeterminate().size(),
                            "The module lands in the indeterminate list"),
                    () -> assertEquals(id, report.indeterminate().getFirst().module(),
                            "The indeterminate entry names the module"),
                    () -> assertTrue(report.indeterminate().getFirst().reason().contains("no modules array"),
                            "The reason names the missing modules array"));
        }

        @Test
        @DisplayName("reports no change for a byte-identical baseline and a changed hash as changed")
        void reportsAByteIdenticalBaselineAndAChangedHash(@TempDir Path root) {
            var id = moduleId();
            var baseline = module(id, "services/" + id, Set.of("pom.xml", "src/main/java"), "a".repeat(64));
            var changedHash = module(id, "services/" + id, Set.of("pom.xml", "src/main/java"), "c".repeat(64));

            var identical = answered(queries(root, List.of(baseline),
                    List.of(ResolverExecutionResult.ran("maven", List.of())), snapshotValue(baseline),
                    () -> true).drift()).value();
            var changed = answered(queries(root, List.of(changedHash),
                    List.of(ResolverExecutionResult.ran("maven", List.of())), snapshotValue(baseline),
                    () -> true).drift()).value();

            assertAll("The descriptor hash comparison",
                    () -> assertTrue(identical.changed().isEmpty(),
                            "A byte-identical baseline reports no changed module"),
                    () -> assertTrue(identical.indeterminate().isEmpty(),
                            "A byte-identical baseline reports nothing indeterminate"),
                    () -> assertEquals(List.of(id), changed.changed(),
                            "A different descriptor hash certifies the module changed"));
        }
    }
}
