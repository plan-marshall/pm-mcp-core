/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.architecture.DerivationMerge;
import de.planmarshall.core.discovery.GradleDiscoveryOutputParser;
import de.planmarshall.core.discovery.MavenDiscoveryOutputParser;
import de.planmarshall.core.domain.DiscoveryJobOutput.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The build-system Axis-C resolvers (Domain Extensions § Four-Axis Domain Architecture; § Server-Owned Module
 * Discovery): {@code maven} and {@code gradle} read the module's parsed discovery job output, {@code npm} and
 * {@code pyproject} join the descriptors' declared dependencies against the discovered members, an absent or failed
 * discovery output is {@code NOT_RUN} with its reason, an undeclared dependency yields no edge, and an edge found by
 * two resolvers carries both ids through {@link DerivationMerge}.
 * <p>
 * The ids, paths, coordinates and expected edges of the ported cases are the contract of
 * {@code ported/architecture/build-system-cases.txt}: Maven, npm and pyproject are ported from the originals, Gradle is
 * derived by hand because no original Gradle resolver exists. Every other test generates its module ids, coordinates,
 * published names and directory names; the build-system names, the job keys, the settings file name, the formats of a
 * declared dependency and the log and source texts are the contract and stay literal.
 */
@EnableGeneratorController
@DisplayName("Build-system edge resolvers")
class BuildSystemEdgeResolversTest {

    private static final String CASES = "/ported/architecture/build-system-cases.txt";

    /** The descriptor hash is not read by these resolvers; a 64-character digest is the record's wire shape. */
    private static final String DESCRIPTOR_HASH = "0".repeat(64);

    private static final DerivationMerge MERGE = new DerivationMerge();

    private static Map<String, List<String>> cases() {
        String text;
        try (InputStream stream = BuildSystemEdgeResolversTest.class.getResourceAsStream(CASES)) {
            if (stream == null) {
                throw new IllegalStateException("the fixture is absent: " + CASES);
            }
            text = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("the fixture cannot be read: " + CASES, e);
        }
        var parsed = new TreeMap<String, List<String>>();
        for (var line : text.lines().toList()) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            var separator = line.indexOf('=');
            parsed.computeIfAbsent(line.substring(0, separator), ignored -> new ArrayList<>())
                    .add(line.substring(separator + 1));
        }
        return parsed;
    }

    private static List<String> values(String key) {
        return cases().getOrDefault(key, List.of());
    }

    private static String value(String key) {
        var values = values(key);
        if (values.size() != 1) {
            throw new IllegalStateException("the fixture expects one value for " + key + " but has " + values);
        }
        return values.getFirst();
    }

    /** @return a generated lower-case name behind a prefix that keeps two names of one test distinct and ordered */
    private static String name(String prefix) {
        return prefix + CoreGenerators.lowerCaseWords(3, 8).next();
    }

    /** @return a Maven {@code groupId:artifactId} of a generated group */
    private static String coordinate(String artifactId) {
        return name("g") + "." + name("o") + ":" + artifactId;
    }

    private static DiscoveredModuleFacts module(String moduleId, String path, Set<String> buildSystems,
            Map<String, String> coordinates, List<String> declaredDependencies) {
        return module(moduleId, path, buildSystems, coordinates, declaredDependencies, Set.of());
    }

    private static DiscoveredModuleFacts module(String moduleId, String path, Set<String> buildSystems,
            Map<String, String> coordinates, List<String> declaredDependencies, Set<String> files) {
        return DiscoveredModuleFacts.builder()
                .moduleId(moduleId)
                .path(path)
                .declaredDependencies(declaredDependencies)
                .buildSystems(buildSystems)
                .testDirectoryPresent(false)
                .files(files)
                .coordinates(coordinates)
                .componentRefs(List.of())
                .descriptorHash(DESCRIPTOR_HASH)
                .build();
    }

    private static DiscoveredModuleFacts mavenModule(String moduleId, String coordinate, List<String> dependencies) {
        return module(moduleId, moduleId, Set.of("maven"), Map.of("maven", coordinate), dependencies);
    }

    private static DiscoveryJobOutput jobOutput(List<String> moduleDependencies) {
        return DiscoveryJobOutput.builder()
                .outcome(Outcome.RAN)
                .reported(true)
                .moduleDependencies(moduleDependencies)
                .build();
    }

    private static WorkspaceDiscoveryContext context(Path root, List<DiscoveredModuleFacts> modules,
            Map<String, Map<String, DiscoveryJobOutput>> jobFacts) {
        return WorkspaceDiscoveryContext.builder()
                .repositoryRoot(root)
                .modules(modules)
                .jobFacts(jobFacts)
                .edgeResolverJobs(List.of())
                .build();
    }

    private static List<String> edgeStrings(ResolverExecutionResult result) {
        return result.edges().stream()
                .map(edge -> edge.fromModule() + "->" + edge.toModule())
                .toList();
    }

    private static List<String> caseEdges(String resolverId) {
        return values(resolverId + ".edge");
    }

    @Nested
    @DisplayName("the resolver identity")
    class Identity {

        @Test
        @DisplayName("each of the four resolvers stamps its own id")
        void stampsItsOwnId() {
            assertAll("The resolver ids",
                    () -> assertEquals(value("maven.id"), new MavenEdgeResolver().resolverId(),
                            "The maven resolver stamps maven"),
                    () -> assertEquals(value("gradle.id"), new GradleEdgeResolver().resolverId(),
                            "The gradle resolver stamps gradle"),
                    () -> assertEquals(value("npm.id"), new NpmEdgeResolver().resolverId(),
                            "The npm resolver stamps npm"),
                    () -> assertEquals(value("pyproject.id"), new PyprojectEdgeResolver().resolverId(),
                            "The pyproject resolver stamps pyproject"));
        }
    }

    @Nested
    @DisplayName("the maven resolver")
    class Maven {

        @Test
        @DisplayName("derives the ported expected edges from the discovery job output")
        void derivesThePortedEdges() {
            var modules = List.of(
                    mavenModule("core-module", "com.example:core-module", List.of()),
                    mavenModule("auth-service", "com.example:auth-service", List.of()),
                    mavenModule("user-service", "com.example:user-service", List.of()));
            var jobFacts = Map.of(
                    "core-module", Map.of("maven.modules", jobOutput(List.of())),
                    "auth-service", Map.of("maven.modules",
                            jobOutput(List.of("com.example:core-module"))),
                    "user-service", Map.of("maven.modules",
                            jobOutput(List.of("com.example:core-module", "com.example:auth-service"))));
            var context = context(Path.of("."), modules, jobFacts);

            var result = new MavenEdgeResolver().deriveEdges(context);

            assertAll("The maven join over the ported fixture",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The resolver status is RAN"),
                    () -> assertEquals(NonRunReason.NONE, result.nonRunReason(), "The non-run reason is NONE"),
                    () -> assertEquals(value("maven.id"), result.resolverId(), "The resolver id is maven"),
                    () -> assertEquals(caseEdges("maven"), edgeStrings(result),
                            "The edges are the ported expected edges"));
        }

        @Test
        @DisplayName("omits an ambiguous coordinate and reports the collision")
        void omitsAnAmbiguousCoordinate() {
            var modules = List.of(
                    mavenModule("services-auth", "com.example:auth-service", List.of()),
                    mavenModule("legacy-auth", "com.example:auth-service", List.of()),
                    mavenModule("core", "com.example:core-module", List.of()),
                    mavenModule("user-service", "com.example:user-service", List.of()));
            var jobFacts = Map.of(
                    "services-auth", Map.of("maven.modules", jobOutput(List.of())),
                    "legacy-auth", Map.of("maven.modules", jobOutput(List.of())),
                    "core", Map.of("maven.modules", jobOutput(List.of())),
                    "user-service", Map.of("maven.modules",
                            jobOutput(List.of("com.example:auth-service", "com.example:core-module"))));
            var context = context(Path.of("."), modules, jobFacts);

            var result = new MavenEdgeResolver().deriveEdges(context);

            assertAll("The ambiguous coordinate of the maven join",
                    () -> assertEquals(values("maven.ambiguousEdge"), edgeStrings(result),
                            "Only the unambiguous edge survives"),
                    () -> assertEquals(List.of(value("maven.ambiguousNote")), result.notes(),
                            "The collision is reported once"));
        }

        @Test
        @DisplayName("does not read the bare template key as a discovery output")
        void bareTemplateKeyIsNotRead() {
            var library = name("a");
            var consumer = name("b");
            var libraryCoordinate = coordinate(library);
            var modules = List.of(mavenModule(library, libraryCoordinate, List.of()),
                    mavenModule(consumer, coordinate(consumer), List.of()));
            var jobFacts = Map.of(
                    library, Map.of("modules", jobOutput(List.of())),
                    consumer, Map.of("modules", jobOutput(List.of(libraryCoordinate))));

            var result = new MavenEdgeResolver().deriveEdges(context(Path.of("."), modules, jobFacts));

            assertAll("The bare modules key",
                    () -> assertEquals(ResolverStatus.NOT_RUN, result.status(), "The bare key is no output"),
                    () -> assertEquals(NonRunReason.ABSENT, result.nonRunReason(), "The output is absent"),
                    () -> assertTrue(result.edges().isEmpty(), "No edge is derived from a bare key"));
        }
    }

    @Nested
    @DisplayName("the gradle resolver")
    class Gradle {

        @Test
        @DisplayName("derives the hand-derived expected edges from the discovery job output")
        void derivesTheHandDerivedEdges() {
            var modules = List.of(
                    module("root", ".", Set.of("gradle"), Map.of("gradle", "."), List.of()),
                    module("app", "app", Set.of("gradle"), Map.of("gradle", "app"), List.of()),
                    module("lib", "lib", Set.of("gradle"), Map.of("gradle", "lib"), List.of()));
            var jobFacts = Map.of(
                    "root", Map.of("gradle.modules", jobOutput(List.of(":lib"))),
                    "app", Map.of("gradle.modules", jobOutput(List.of(":lib"))),
                    "lib", Map.of("gradle.modules", jobOutput(List.of())));
            var context = context(Path.of("."), modules, jobFacts);

            var result = new GradleEdgeResolver().deriveEdges(context);

            assertAll("The gradle join over the hand-derived fixture",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The resolver status is RAN"),
                    () -> assertEquals(value("gradle.id"), result.resolverId(), "The resolver id is gradle"),
                    () -> assertEquals(caseEdges("gradle"), edgeStrings(result),
                            "The edges are the hand-derived expected edges"));
        }

        @Test
        @DisplayName("joins each module by its Gradle build-relative project path")
        void joinsByBuildRelativeProjectPath() {
            var root = name("a");
            var rootLib = name("b");
            var servicesApp = name("c");
            var servicesLib = name("d");
            var servicesRoot = name("e");
            var lib = name("l");
            var services = name("s");
            var nestedApp = services + "/" + name("p");
            var nestedLib = services + "/" + lib;
            var modules = List.of(
                    module(root, ".", Set.of("gradle"), Map.of("gradle", "."), List.of(),
                            Set.of("settings.gradle")),
                    module(rootLib, lib, Set.of("gradle"), Map.of("gradle", lib), List.of()),
                    module(servicesRoot, services, Set.of("gradle"), Map.of("gradle", services), List.of(),
                            Set.of("settings.gradle")),
                    module(servicesApp, nestedApp, Set.of("gradle"), Map.of("gradle", nestedApp), List.of()),
                    module(servicesLib, nestedLib, Set.of("gradle"), Map.of("gradle", nestedLib), List.of()));
            var jobFacts = Map.of(
                    root, Map.of("gradle.modules", jobOutput(List.of(":" + lib))),
                    rootLib, Map.of("gradle.modules", jobOutput(List.of())),
                    servicesRoot, Map.of("gradle.modules", jobOutput(List.of(":" + lib))),
                    servicesApp, Map.of("gradle.modules", jobOutput(List.of(":" + lib))),
                    servicesLib, Map.of("gradle.modules", jobOutput(List.of())));

            var result = new GradleEdgeResolver().deriveEdges(context(Path.of("."), modules, jobFacts));

            assertAll("The Gradle join of the nested build",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The resolver status is RAN"),
                    () -> assertEquals(List.of(root + "->" + rootLib, servicesApp + "->" + servicesLib,
                                    servicesRoot + "->" + servicesLib), edgeStrings(result),
                            "The edges come from each build's own project paths"));
        }
    }

    @Nested
    @DisplayName("the npm resolver")
    class Npm {

        @Test
        @DisplayName("derives the ported expected edges from declared dependencies")
        void derivesThePortedEdges() {
            var modules = List.of(
                    module("@sample/monorepo", ".", Set.of("npm"), Map.of("npm", "@sample/monorepo"),
                            List.of("@sample/core@workspace:*")),
                    module("@sample/core", "packages/core", Set.of("npm"), Map.of("npm", "@sample/core"),
                            List.of()),
                    module("@sample/api", "packages/api", Set.of("npm"), Map.of("npm", "@sample/api"),
                            List.of("@sample/core@workspace:*", "unnamed@*", "zod@^3.0.0")),
                    module("@sample/cli", "packages/cli", Set.of("npm"), Map.of("npm", "@sample/cli"),
                            List.of("@SAMPLE/API@^1.0.0", "@sample/core@workspace:*", "tslib@^2.0.0")),
                    module("unnamed", "packages/unnamed", Set.of("npm"), Map.of(),
                            List.of("@sample/core@workspace:*")));
            var context = context(Path.of("."), modules, Map.of());

            var result = new NpmEdgeResolver().deriveEdges(context);

            assertAll("The npm name join over the ported fixture",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The resolver status is RAN"),
                    () -> assertEquals(value("npm.id"), result.resolverId(), "The resolver id is npm"),
                    () -> assertEquals(caseEdges("npm"), edgeStrings(result),
                            "The edges are the ported expected edges"),
                    () -> assertTrue(result.notes().isEmpty(), "External dependencies yield no note"));
        }
    }

    @Nested
    @DisplayName("the pyproject resolver")
    class Pyproject {

        @Test
        @DisplayName("derives the ported expected edges from declared dependencies")
        void derivesThePortedEdges() {
            var modules = List.of(
                    module("default", ".", Set.of("pyproject"), Map.of("pyproject", "sample-platform"),
                            List.of("sample-api>=1", "sample-core>=1", "toolbox>=1", "requests>=2")),
                    module("sample_api", "packages/api", Set.of("pyproject"), Map.of("pyproject", "sample-api"),
                            List.of("sample-core>=1")),
                    module("sample_core", "packages/core", Set.of("pyproject"),
                            Map.of("pyproject", "sample-core"), List.of()),
                    module("sample_cli", "packages/cli", Set.of("pyproject"), Map.of("pyproject", "sample-cli"),
                            List.of("Sample_API>=1", "sample.core[extra]>=1")),
                    module("toolbox", "packages/toolbox", Set.of("pyproject"), Map.of(), List.of()));
            var context = context(Path.of("."), modules, Map.of());

            var result = new PyprojectEdgeResolver().deriveEdges(context);

            assertAll("The pyproject name join over the ported fixture",
                    () -> assertEquals(ResolverStatus.RAN, result.status(), "The resolver status is RAN"),
                    () -> assertEquals(value("pyproject.id"), result.resolverId(), "The resolver id is pyproject"),
                    () -> assertEquals(caseEdges("pyproject"), edgeStrings(result),
                            "The edges are the ported expected edges"),
                    () -> assertTrue(result.notes().isEmpty(), "External dependencies yield no note"));
        }
    }

    @Nested
    @DisplayName("the absent and failed discovery output")
    class NonRun {

        @Test
        @DisplayName("an absent discovery output is NOT_RUN with ABSENT and zero edges")
        void absentOutputIsNotRunAbsent() {
            var moduleId = name("m");
            var mavenContext = context(Path.of("."),
                    List.of(mavenModule(moduleId, coordinate(moduleId), List.of())), Map.of());
            var gradleContext = context(Path.of("."),
                    List.of(module(moduleId, moduleId, Set.of("gradle"), Map.of("gradle", moduleId), List.of())),
                    Map.of());

            assertAll("An absent discovery output",
                    () -> assertNotRun(new MavenEdgeResolver().deriveEdges(mavenContext), NonRunReason.ABSENT,
                            "The maven output is absent"),
                    () -> assertNotRun(new GradleEdgeResolver().deriveEdges(gradleContext), NonRunReason.ABSENT,
                            "The gradle output is absent"));
        }

        @ParameterizedTest(name = "{0} maps to its explicit reason")
        @EnumSource(value = Outcome.class, names = "RAN", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("maps a non-ran outcome to its explicit non-run reason")
        void mapsANonRanOutcome(Outcome outcome) {
            var expected = switch (outcome) {
                case RAN -> throw new IllegalArgumentException("The parameter source excludes RAN");
                case FAILED_TO_START, REFUSED -> NonRunReason.FAILED_TO_START;
                case TIMEOUT -> NonRunReason.TIMEOUT;
            };
            var moduleId = name("m");
            var modules = List.of(mavenModule(moduleId, coordinate(moduleId), List.of()));
            var jobFacts = Map.of(moduleId, Map.of("maven.modules",
                    DiscoveryJobOutput.builder().outcome(outcome).reported(false).build()));

            var result = new MavenEdgeResolver().deriveEdges(context(Path.of("."), modules, jobFacts));

            assertNotRun(result, expected, "The outcome maps to its explicit reason");
        }

        @Test
        @DisplayName("treats a subproject reported false by a root-only Gradle run as absent")
        void unreportedGradleSubprojectIsNotRunAbsent() {
            var root = name("a");
            var subproject = name("b");
            var modules = List.of(
                    module(root, ".", Set.of("gradle"), Map.of("gradle", "."), List.of()),
                    module(subproject, subproject, Set.of("gradle"), Map.of("gradle", subproject), List.of()));
            var jobFacts = Map.of(
                    root, Map.of("gradle.modules", jobOutput(List.of())),
                    subproject, Map.of("gradle.modules", DiscoveryJobOutput.builder()
                            .outcome(Outcome.RAN).reported(false).build()));

            var result = new GradleEdgeResolver().deriveEdges(context(Path.of("."), modules, jobFacts));

            assertNotRun(result, NonRunReason.ABSENT, "A module the output did not report is absent");
        }

        @Test
        @DisplayName("gives empty collections when the builder omits job facts or edge resolver jobs")
        void builderOmittingCollectionsGivesEmptyOnes() {
            var context = WorkspaceDiscoveryContext.builder()
                    .repositoryRoot(Path.of("."))
                    .modules(List.of())
                    .build();

            assertAll("The omitted collections",
                    () -> assertTrue(context.jobFacts().isEmpty(), "The job facts are an empty map"),
                    () -> assertTrue(context.edgeResolverJobs().isEmpty(), "The edge resolver jobs are empty"));
        }

        @Test
        @DisplayName("a build system without a discovered module is NOT_RUN with ABSENT")
        void buildSystemWithoutAModule() {
            var moduleId = name("m");
            var context = context(Path.of("."),
                    List.of(mavenModule(moduleId, coordinate(moduleId), List.of())), Map.of());

            assertAll("The npm and pyproject resolvers without their module",
                    () -> assertNotRun(new NpmEdgeResolver().deriveEdges(context), NonRunReason.ABSENT,
                            "No npm module is attributed"),
                    () -> assertNotRun(new PyprojectEdgeResolver().deriveEdges(context), NonRunReason.ABSENT,
                            "No pyproject module is attributed"));
        }

        private void assertNotRun(ResolverExecutionResult result, NonRunReason reason, String message) {
            assertAll(message,
                    () -> assertEquals(ResolverStatus.NOT_RUN, result.status(), "The status is NOT_RUN"),
                    () -> assertEquals(reason, result.nonRunReason(), "The non-run reason is explicit"),
                    () -> assertTrue(result.edges().isEmpty(), "A non-run resolver carries zero edges"));
        }
    }

    @Nested
    @DisplayName("across the resolvers")
    class Across {

        @Test
        @DisplayName("an edge found by two resolvers carries both ids through the merge")
        void edgeFoundByTwoResolversCarriesBothIds() {
            var libId = name("l");
            var appId = name("a");
            var lib = module(libId, libId, Set.of("npm", "pyproject"),
                    Map.of("npm", libId + "-pkg", "pyproject", libId + "-dist"), List.of());
            var app = module(appId, appId, Set.of("npm", "pyproject"),
                    Map.of("npm", appId + "-pkg", "pyproject", appId + "-dist"),
                    List.of(libId + "-pkg@workspace:*", libId + "-dist>=1"));
            var context = context(Path.of("."), List.of(app, lib), Map.of());

            var merged = MERGE.merge(Set.of(app.moduleId(), lib.moduleId()), List.of(
                    new NpmEdgeResolver().deriveEdges(context),
                    new PyprojectEdgeResolver().deriveEdges(context)));

            assertAll("The provenance of a shared edge",
                    () -> assertEquals(1, merged.edges().size(), "The two resolvers yield one edge"),
                    () -> assertEquals(List.of(appId, libId),
                            List.of(merged.edges().getFirst().fromModule(), merged.edges().getFirst().toModule()),
                            "The edge runs from app to lib"),
                    () -> assertEquals(List.of("npm", "pyproject"), merged.edges().getFirst().resolverIds(),
                            "The edge carries both resolver ids"));
        }

        @Test
        @DisplayName("two modules publishing one name yield no edge and a note per resolver")
        void ambiguousNameYieldsNoEdgeAndNote() {
            var firstId = name("a");
            var secondId = name("b");
            var consumerId = name("c");
            var scope = "@" + name("o") + "/";
            var sharedPackage = scope + name("s");
            var sharedDistribution = name("s") + "-dist";
            var first = module(firstId, firstId, Set.of("npm", "pyproject"),
                    Map.of("npm", sharedPackage, "pyproject", sharedDistribution), List.of());
            var second = module(secondId, secondId, Set.of("npm", "pyproject"),
                    Map.of("npm", sharedPackage, "pyproject", sharedDistribution), List.of());
            var consumer = module(consumerId, consumerId, Set.of("npm", "pyproject"),
                    Map.of("npm", scope + name("c"), "pyproject", name("c") + "-dist"),
                    List.of(sharedPackage + "@*", sharedDistribution + ">=1"));
            var context = context(Path.of("."), List.of(first, second, consumer), Map.of());

            var npmResult = new NpmEdgeResolver().deriveEdges(context);
            var pyprojectResult = new PyprojectEdgeResolver().deriveEdges(context);

            assertAll("The ambiguous published name",
                    () -> assertTrue(npmResult.edges().isEmpty(),
                            "The npm ambiguous name yields no edge"),
                    () -> assertTrue(npmResult.notes().stream()
                                    .anyMatch(note -> note.startsWith("ambiguous name " + sharedPackage)),
                            "The npm note names the colliding name"),
                    () -> assertTrue(pyprojectResult.edges().isEmpty(),
                            "The pyproject ambiguous name yields no edge"),
                    () -> assertTrue(pyprojectResult.notes().stream()
                                    .anyMatch(note -> note.startsWith("ambiguous name " + sharedDistribution)),
                            "The pyproject note names the colliding name"));
        }

        @Test
        @DisplayName("an import and a string that looks like a dependency yield no edge")
        void importAndStringFixtureYieldsNoEdge(@TempDir Path root) throws Exception {
            var appId = name("a");
            var libId = name("l");
            var libCoordinate = coordinate(libId);
            writeFixture(root, appId, libId, libCoordinate);
            var moduleNames = Set.of("maven", "gradle", "npm", "pyproject");
            var app = module(appId, appId, moduleNames,
                    Map.of("maven", coordinate(appId), "gradle", appId, "npm", appId + "-pkg",
                            "pyproject", appId + "-dist"),
                    List.of());
            var lib = module(libId, libId, moduleNames,
                    Map.of("maven", libCoordinate, "gradle", libId, "npm", libId + "-pkg",
                            "pyproject", libId + "-dist"),
                    List.of());
            var jobFacts = Map.of(
                    appId, Map.of("maven.modules", jobOutput(List.of()),
                            "gradle.modules", jobOutput(List.of())),
                    libId, Map.of("maven.modules", jobOutput(List.of()),
                            "gradle.modules", jobOutput(List.of())));
            var context = context(root, List.of(app, lib), jobFacts);

            var results = List.of(
                    new MavenEdgeResolver().deriveEdges(context),
                    new GradleEdgeResolver().deriveEdges(context),
                    new NpmEdgeResolver().deriveEdges(context),
                    new PyprojectEdgeResolver().deriveEdges(context));

            assertAll("No resolver reads an import or a string as a dependency",
                    () -> assertEquals(4, results.size(), "All four resolvers answered"),
                    () -> assertTrue(results.stream().allMatch(result -> result.edges().isEmpty()),
                            "Every resolver derived zero edges"),
                    () -> assertTrue(results.stream()
                                    .allMatch(result -> result.status() == ResolverStatus.RAN),
                            "Every resolver ran as a measured empty scan"));
        }

        // Contract: the source texts, each an import and a string that only look like a dependency on the library.
        private void writeFixture(Path root, String appId, String libId, String libCoordinate) throws IOException {
            var app = root.resolve(appId);
            Files.createDirectories(app.resolve("src/main/java"));
            Files.writeString(app.resolve("src/main/java/Example.java"), """
                    import %s.Lib;
                    class Example { String s = "%s"; }
                    """.formatted(libCoordinate.replace(':', '.'), libCoordinate), StandardCharsets.UTF_8);
            Files.writeString(app.resolve("main.py"), """
                    import %s
                    name = "%s-dist"
                    """.formatted(libId, libId), StandardCharsets.UTF_8);
            Files.writeString(app.resolve("index.js"), """
                    import x from '@sample/%s';
                    const y = "%s-pkg";
                    """.formatted(libId, libId), StandardCharsets.UTF_8);
            var lib = root.resolve(libId);
            Files.createDirectories(lib);
            Files.writeString(lib.resolve("main.py"), "value = 1\n", StandardCharsets.UTF_8);
        }
    }

    @Nested
    @DisplayName("a module whose dependencies the parser did not read")
    class UnreadDependencies {

        // Contract: a Maven log whose tree of app is cut off by the end of the output after its first branch.
        @Test
        @DisplayName("makes the maven resolver answer NOT_RUN, never RAN with missing edges")
        void unreadMavenTreeIsNotRun() {
            var lib = name("l");
            var app = name("a");
            var libCoordinate = coordinate(lib);
            var appCoordinate = coordinate(app);
            var outputs = MavenDiscoveryOutputParser.parse("""
                    [INFO] --- dependency:3.11.0:tree (default-cli) @ %s ---
                    [INFO] %s:jar:1.0
                    [INFO]\s
                    [INFO] --- dependency:3.11.0:tree (default-cli) @ %s ---
                    [INFO] %s:jar:1.0
                    [INFO] +- org.slf4j:slf4j-api:jar:2.0.18:compile
                    """.formatted(lib, libCoordinate, app, appCoordinate));
            var modules = List.of(mavenModule(lib, libCoordinate, List.of()),
                    mavenModule(app, appCoordinate, List.of()));
            var jobFacts = Map.of(lib, Map.of("maven.modules", outputs.get(libCoordinate)),
                    app, Map.of("maven.modules", outputs.get(appCoordinate)));

            var result = new MavenEdgeResolver().deriveEdges(context(Path.of("."), modules, jobFacts));

            assertAll("The maven resolver over an unread tree",
                    () -> assertEquals(ResolverStatus.NOT_RUN, result.status(), "An unread tree is no clean scan"),
                    () -> assertEquals(NonRunReason.ABSENT, result.nonRunReason(), "The output of the module is absent"),
                    () -> assertTrue(result.edges().isEmpty(), "No edge is derived from a part"));
        }

        // Contract: a Gradle log whose build names :lib and prints no dependency report for it.
        @Test
        @DisplayName("makes the gradle resolver answer NOT_RUN, never RAN with missing edges")
        void unreadGradleReportIsNotRun() {
            var lib = name("l");
            var outputs = GradleDiscoveryOutputParser.parse("""
                    > Task :%s:properties

                    ------------------------------------------------------------
                    Project ':%s'
                    ------------------------------------------------------------

                    BUILD SUCCESSFUL in 1s
                    """.formatted(lib, lib));
            var modules = List.of(module(lib, lib, Set.of("gradle"), Map.of("gradle", lib), List.of()));
            var jobFacts = Map.of(lib, Map.of("gradle.modules", outputs.get(":" + lib)));

            var result = new GradleEdgeResolver().deriveEdges(context(Path.of("."), modules, jobFacts));

            assertEquals(ResolverStatus.NOT_RUN, result.status(), "An unread report is no clean scan");
        }
    }
}
