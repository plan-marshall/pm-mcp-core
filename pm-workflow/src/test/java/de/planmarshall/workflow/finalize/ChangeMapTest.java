/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.finalize;

import static de.planmarshall.workflow.finalize.ChangeMapFixtures.answered;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.asked;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.decided;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.measured;
import static de.planmarshall.workflow.finalize.ChangeMapFixtures.unresolved;
import static org.easymock.EasyMock.anyInt;
import static org.easymock.EasyMock.anyObject;
import static org.easymock.EasyMock.anyString;
import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.getCurrentArgument;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.IgnoredPathSource;
import de.planmarshall.core.discovery.ModuleCrawl;
import de.planmarshall.core.discovery.ModuleDiscoverySnapshot;
import de.planmarshall.core.discovery.ModuleEdge;
import de.planmarshall.core.discovery.ModuleEdgeSource;
import de.planmarshall.core.discovery.ModuleEdgeSource.Edges;
import de.planmarshall.core.discovery.ModuleGraph;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.Result;
import de.planmarshall.core.spi.WorktreeGitRead.RevisionTree;
import de.planmarshall.core.store.DeciderKind;
import de.planmarshall.core.store.QuestionRecord.Reversibility;
import de.planmarshall.core.store.ReferencesRecord.RealizedRename;
import de.planmarshall.core.store.SanityTeamFiles;
import de.planmarshall.core.store.SanityTeamFiles.DependenciesReading;
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.workflow.finalize.ChangeMap.Reach;
import de.planmarshall.workflow.finalize.ChangeMap.State;
import de.planmarshall.workflow.finalize.ChangeMapDelta.ThirdParty;
import de.planmarshall.workflow.sanity.DependenciesStep;
import de.planmarshall.workflow.sanity.SanityRun;

/**
 * The change map is computed without a model from the two trees, the realized footprint, the offline dependency
 * listing and the plan's decision records, and is a result with a state, never a gate (PM-WF-30). A map that claimed
 * to be complete over a tree it could not read, or a reach that read as empty where it was not computed, would
 * mislead the reader of the review. The trees are fixture directories: the base is served through an EasyMock double
 * of the worktree-read port's tree-at-a-revision read, the edges through a double of the edge port and the listing
 * through a double of the sanity check's port, so no git repository, no build and no store is read. The module
 * names, coordinates and fact keys are the contract of the fixture and of the result.
 */
@EnableGeneratorController
@DisplayName("Change map of a plan")
class ChangeMapTest {

    private static final List<String> BASE_MODULES = List.of("app", "lib", "util", "web", "legacy");
    private static final List<ModuleEdge> BASE_EDGES = List.of(new ModuleEdge("app", "lib"),
            new ModuleEdge("lib", "util"), new ModuleEdge("web", "lib"), new ModuleEdge("app", "legacy"));
    private static final List<ModuleEdge> HEAD_EDGES = List.of(new ModuleEdge("app", "lib"),
            new ModuleEdge("app", "fresh"), new ModuleEdge("web", "lib"));

    @TempDir
    Path temp;

    private Path baseFixture;
    private Path worktree;
    private String baseRef;
    private String planId;
    private int scratchCount;

    @BeforeEach
    void directories() throws IOException {
        baseFixture = Files.createDirectory(temp.resolve("base-fixture"));
        worktree = Files.createDirectory(temp.resolve("worktree"));
        baseRef = Generators.letterStrings(7, 12).next();
        planId = "plan-" + Generators.integers(1, 9999).next();
        for (var module : BASE_MODULES) {
            npmModule(baseFixture, module);
        }
        for (var module : List.of("app", "lib", "util", "web", "fresh")) {
            npmModule(worktree, module);
        }
    }

    private static void npmModule(Path root, String name) throws IOException {
        write(root, name + "/package.json", "{ \"name\": \"" + name + "\" }");
    }

    private static void write(Path root, String path, String content) throws IOException {
        var file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static List<String> filesOf(Path root) throws IOException {
        try (var walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .map(file -> root.relativize(file).toString().replace('\\', '/')).sorted().toList();
        }
    }

    private static IgnoredPathSource noIgnoredPaths() {
        IgnoredPathSource source = createMock(IgnoredPathSource.class);
        try {
            expect(source.ignoredPaths()).andReturn(List.of()).anyTimes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(source);
        return source;
    }

    /** The edges of the fixture: those of the head for a snapshot that holds the added module, else the base's. */
    private static ModuleEdgeSource fixtureEdges() {
        ModuleEdgeSource source = createMock(ModuleEdgeSource.class);
        expect(source.edges(anyObject())).andAnswer(() -> {
            ModuleDiscoverySnapshot snapshot = getCurrentArgument(0);
            var head = snapshot.modules().stream().anyMatch(module -> "fresh".equals(module.moduleId()));
            return Edges.of(head ? HEAD_EDGES : BASE_EDGES);
        }).anyTimes();
        replay(source);
        return source;
    }

    private static ModuleEdgeSource edges(Edges answer) {
        ModuleEdgeSource source = createMock(ModuleEdgeSource.class);
        expect(source.edges(anyObject())).andReturn(answer).anyTimes();
        replay(source);
        return source;
    }

    private final List<String> baseEntriesNotRead = new ArrayList<>();

    private RevisionTree baseTree() throws IOException {
        RevisionTree tree = createMock(RevisionTree.class);
        expect(tree.paths()).andReturn(filesOf(baseFixture)).anyTimes();
        expect(tree.entriesNotRead()).andReturn(List.copyOf(baseEntriesNotRead)).anyTimes();
        expect(tree.content(anyString(), anyInt())).andAnswer(() -> {
            String path = getCurrentArgument(0);
            return Result.of(Files.readAllBytes(baseFixture.resolve(path)));
        }).anyTimes();
        replay(tree);
        return tree;
    }

    private WorktreeGitRead git(int reads) throws IOException {
        WorktreeGitRead git = createStrictMock(WorktreeGitRead.class);
        expect(git.treeAt(baseRef)).andReturn(Result.of(baseTree())).times(reads);
        replay(git);
        return git;
    }

    private ModuleCrawl.Request crawl(WorktreeGitRead git, ModuleEdgeSource edgeSource) throws IOException {
        var scratch = Files.createDirectory(temp.resolve("scratch-" + scratchCount++));
        return ModuleCrawl.Request.builder().roots(new WorkspaceRoots(worktree, Set.of())).projectRoot(worktree)
                .ignoredPaths(noIgnoredPaths()).git(git).baseRef(baseRef).scratchDirectory(scratch)
                .edgeSource(edgeSource).build();
    }

    private ChangeMap.Input.InputBuilder input(ModuleCrawl.Request crawl) {
        return ChangeMap.Input.builder().crawl(crawl)
                .footprint(measured(List.of("lib/src/index.js", "fresh/package.json", "README.adoc"), List.of()))
                .dependencyListing(listing(new SanityRun.Listing(List.of(), null), 1))
                .baseline(new DependenciesReading.Present(SanityTeamFiles.Dependencies.empty())).planId(planId)
                .questions(List.of())
                .decisionLog(List.of());
    }

    private static SanityRun.DependencyListing listing(SanityRun.Listing answer, int times) {
        SanityRun.DependencyListing port = createStrictMock(SanityRun.DependencyListing.class);
        expect(port.list()).andReturn(answer).times(times);
        replay(port);
        return port;
    }

    private static SanityRun.Listing listed(String module, String group, String artifact, String version) {
        return new SanityRun.Listing(List.of(new SanityRun.ModuleListing(module,
                        List.of(SanityRun.ListedCoordinate.builder().group(group).artifact(artifact).version(version)
                                .scope("compile").plugin(false).build()))),
                null);
    }

    private static DependenciesReading baseline(String module, String group, String artifact, String version) {
        return new DependenciesReading.Present(dependencies(module, group, artifact, version));
    }

    private static SanityTeamFiles.Dependencies dependencies(String module, String group, String artifact,
            String version) {
        return new SanityTeamFiles.Dependencies(Map.of(module, List.of(SanityTeamFiles.Coordinate.builder()
                .group(group).artifact(artifact).version(version).scope("compile").build())));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> changeMap(ChangeMap map) {
        return (Map<String, Object>) map.asFacts().get(ChangeMap.FACT_NAME);
    }

    @Nested
    @DisplayName("A complete map")
    class Complete {

        @Test
        @DisplayName("carries the delta, the reach and the hard-to-undo decisions as the change_map facts")
        void carriesTheFacts() throws Exception {
            var git = git(1);
            var before = filesOf(worktree);
            var input = input(crawl(git, fixtureEdges()))
                    .dependencyListing(listing(listed("app", "org.a", "x", "2.0"), 1))
                    .baseline(baseline("app", "org.a", "x", "1.0"))
                    .questions(List.of(asked("Q-001", "Q-001", Reversibility.COSTLY, "Replace the JSON library"),
                            answered("Q-001", "D-0001", "replace")))
                    .decisionLog(List.of(decided("D-0001", DeciderKind.OPERATOR, "replace")))
                    .build();

            var map = ChangeMap.compute(input);

            var expected = Map.ofEntries(
                    Map.entry("state", "complete"),
                    Map.entry("modules_added", List.of("fresh")),
                    Map.entry("modules_removed", List.of("legacy")),
                    Map.entry("modules_not_comparable", List.of()),
                    Map.entry("edges_added", List.of(Map.of("from", "app", "to", "fresh"))),
                    Map.entry("edges_removed", List.of(Map.of("from", "app", "to", "legacy"),
                            Map.of("from", "lib", "to", "util"))),
                    Map.entry("edges_partial", List.of()),
                    Map.entry("third_party_added", List.of()),
                    Map.entry("third_party_removed", List.of()),
                    Map.entry("replaced", List.of(Map.of("module", "app", "scope", "compile", "removed",
                            "org.a:x:1.0", "added", "org.a:x:2.0"))),
                    Map.entry("reach", Map.of("computed", true, "touched_total", 2, "touched",
                            List.of("fresh", "lib"), "dependents_total", 2, "dependents", List.of("app", "web"))),
                    Map.entry("hard_to_undo", List.of(Map.of("reversibility", "costly", "title",
                            "Replace the JSON library", "option", "replace", "decider", "operator", "uri",
                            "pm://plan/" + planId + "/questions#Q-001"))));
            assertAll(
                    () -> assertEquals(Map.of("change_map", expected), map.asFacts(),
                            "The facts should hold the whole result"),
                    () -> assertNull(map.cause(), "A complete map carries no cause"),
                    () -> assertEquals(before, filesOf(worktree), "The worktree should be left as it was"));
            verify(git);
        }

        @Test
        @DisplayName("counts a renamed path on both sides and a path below the project path")
        void countsRenamesAndTheProjectPath() throws Exception {
            var footprint = measured(List.of("sub/web/index.js", "app/outside-the-project.js"),
                    List.of(new RealizedRename("sub/util/old.js", "sub/app/new.js")));
            for (var module : List.of("app", "lib", "util", "web", "fresh")) {
                npmModule(worktree.resolve("sub"), module);
            }
            for (var module : BASE_MODULES) {
                npmModule(baseFixture.resolve("sub"), module);
            }
            var crawl = crawl(git(1), fixtureEdges());
            var scoped = ModuleCrawl.Request.builder().roots(crawl.roots()).projectRoot(worktree.resolve("sub"))
                    .ignoredPaths(crawl.ignoredPaths()).git(crawl.git()).baseRef(baseRef)
                    .scratchDirectory(crawl.scratchDirectory()).edgeSource(crawl.edgeSource()).projectPath("sub")
                    .build();

            var map = ChangeMap.compute(input(scoped).footprint(footprint).build());

            assertAll(
                    () -> assertEquals(State.COMPLETE, map.state(), "The scoped map should be complete"),
                    () -> assertEquals(List.of("app", "util", "web"), map.reach().touched(),
                            "Both ends of a rename are touched"),
                    () -> assertEquals(0, map.reach().dependentsTotal(),
                            "No other module depends on the touched ones"));
        }

        @Test
        @DisplayName("names the dependents as not computed where the edges of another module are not all known")
        void namesPartialDependents() throws Exception {
            write(worktree, "core/pom.xml", """
                    <project>
                      <groupId>de.planmarshall</groupId>
                      <artifactId>core</artifactId>
                      <version>0.1.0</version>
                    </project>
                    """);
            write(baseFixture, "core/pom.xml", Files.readString(worktree.resolve("core/pom.xml")));
            var footprint = measured(List.of("lib/src/index.js"), List.of());

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).footprint(footprint).build());

            assertAll(
                    () -> assertEquals(State.COMPLETE, map.state(), "A Maven module keeps the map complete"),
                    () -> assertEquals(List.of("lib"), map.reach().touched(), "Only the npm module is touched"),
                    () -> assertEquals(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON,
                            map.reach().dependentsNotComputed(), "Unknown edges are never no dependents"),
                    () -> assertFalse(changeMap(map).get("reach").toString().contains("dependents_total"),
                            "The facts carry no dependents count"));
        }

        @Test
        @DisplayName("counts no dependent where the edge source measured that no module depends on another")
        void countsNoDependentOverNoEdge() throws Exception {
            var map = ChangeMap.compute(input(crawl(git(1), edges(Edges.of(List.of())))).build());

            assertAll(
                    () -> assertNull(map.reach().dependentsNotComputed(), "A measured empty answer is computed"),
                    () -> assertEquals(0, map.reach().dependentsTotal(), "No module depends on the touched ones"),
                    () -> assertEquals(2, map.reach().touchedTotal(), "The touched modules are still counted"));
        }

        @Test
        @DisplayName("names at most 20 modules of the reach and counts them all")
        void capsTheNames() throws Exception {
            var touched = new ArrayList<String>();
            for (var index = 10; index < 35; index++) {
                npmModule(worktree, "m" + index);
                touched.add("m" + index + "/index.js");
            }

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).footprint(measured(touched,
                    List.of())).build());

            assertAll(
                    () -> assertEquals(25, map.reach().touchedTotal(), "Every touched module is counted"),
                    () -> assertEquals(ChangeMap.MAX_REACH_NAMES, map.reach().touched().size(),
                            "The names stop at the cap"),
                    () -> assertEquals("m10", map.reach().touched().getFirst(), "The names are ordered"));
        }
    }

    @Nested
    @DisplayName("Two trees compared without false differences")
    class FalseDifferences {

        @Test
        @DisplayName("is complete with its reach over a Maven directory that holds an excluded package.json")
        void isCompleteBesideAnExcludedDescriptor() throws Exception {
            for (var root : List.of(baseFixture, worktree)) {
                write(root, "package.json", "{ \"name\": \"root\" }");
                write(root, "core/pom.xml", """
                        <project>
                          <groupId>de.planmarshall</groupId>
                          <artifactId>core</artifactId>
                          <version>0.1.0</version>
                        </project>
                        """);
                write(root, "core/package.json", "{ \"name\": \"tooling\" }");
            }
            var footprint = measured(List.of("core/src/main/java/A.java"), List.of());

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).footprint(footprint).build());

            assertAll(
                    () -> assertEquals(State.COMPLETE, map.state(), "An excluded descriptor keeps the map complete"),
                    () -> assertTrue(map.delta().failedDescriptors().isEmpty(), "No descriptor failed"),
                    () -> assertEquals(List.of("core"), map.reach().touched(), "The reach names the Maven module"));
        }

        @Test
        @DisplayName("reports a module inside a submodule and one whose descriptor is a link as not comparable")
        void reportsModulesBelowUnreadEntriesAsNotComparable() throws Exception {
            // The worktree crawl reads a descriptor through a symbolic link; the tree of git objects holds the link
            // without content and names it as an entry it does not read.
            npmModule(worktree, "vendor/inner");
            npmModule(worktree, "linked");
            baseEntriesNotRead.addAll(List.of("vendor", "linked/package.json"));

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(List.of("linked", "vendor-inner"), map.delta().modulesNotComparable(),
                            "Both modules are not comparable"),
                    () -> assertEquals(List.of("fresh"), map.delta().modulesAdded(),
                            "Only the module both sides can see is added"),
                    () -> assertEquals(State.COMPLETE, map.state(), "The map stays complete"));
        }

        /** How the documentation folder stands on one side: absent, a real folder, or a link to {@code content}. */
        private enum Docs {
            ABSENT, REAL, LINKED
        }

        private void docs(Path root, Docs docs) throws IOException {
            write(root, "content/guide.adoc", "= Guide\n");
            switch (docs) {
                case REAL -> write(root, "docs/guide.adoc", "= Guide\n");
                case LINKED -> {
                    if (root.equals(worktree)) {
                        Files.createSymbolicLink(root.resolve("docs"), root.resolve("content"));
                    } else {
                        baseEntriesNotRead.add("docs");
                    }
                }
                case ABSENT -> {
                    // The project has no documentation folder on this side.
                }
            }
        }

        @ParameterizedTest(name = "{0} at the base, {1} at the head, with a root README: {2}")
        @CsvSource({"LINKED, LINKED, false", "LINKED, LINKED, true", "ABSENT, LINKED, false", "ABSENT, LINKED, true",
                "LINKED, ABSENT, false", "LINKED, ABSENT, true", "REAL, LINKED, false", "LINKED, REAL, false"})
        @DisplayName("names a documentation folder behind a link as not comparable, never as added or removed")
        void namesALinkedDocumentationFolder(Docs base, Docs head, boolean readme) throws Exception {
            docs(baseFixture, base);
            docs(worktree, head);
            if (readme) {
                write(baseFixture, "README.adoc", "= Project\n");
                write(worktree, "README.adoc", "= Project\n");
            }

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(List.of("documentation"), map.delta().modulesNotComparable(),
                            "The linked folder is named once"),
                    () -> assertEquals(List.of("fresh"), map.delta().modulesAdded(), "No documentation is added"),
                    () -> assertEquals(List.of("legacy"), map.delta().modulesRemoved(),
                            "No documentation is removed"),
                    () -> assertEquals(State.COMPLETE, map.state(), "The map stays complete"));
        }

        @Test
        @DisplayName("adds a real new documentation folder (control)")
        void addsARealDocumentationFolder() throws Exception {
            docs(baseFixture, Docs.ABSENT);
            docs(worktree, Docs.REAL);

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(List.of("documentation", "fresh"), map.delta().modulesAdded(),
                            "The new documentation folder is added"),
                    () -> assertTrue(map.delta().modulesNotComparable().isEmpty(), "Every module is comparable"));
        }

        @Test
        @DisplayName("says nothing of a documentation link that yields no module and still stands (control)")
        void ignoresALinkWithoutDocumentation() throws Exception {
            Files.createDirectories(worktree.resolve("empty"));
            Files.createSymbolicLink(worktree.resolve("docs"), worktree.resolve("empty"));
            baseEntriesNotRead.add("docs");

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertTrue(map.delta().modulesNotComparable().isEmpty(), "A link without documentation is not named");
        }

        @Test
        @DisplayName("compares the documentation of a real docs folder beside a doc link to it (control)")
        void comparesARealFolderBesideALink() throws Exception {
            docs(baseFixture, Docs.REAL);
            docs(worktree, Docs.REAL);
            Files.createSymbolicLink(worktree.resolve("doc"), worktree.resolve("docs"));
            baseEntriesNotRead.add("doc");

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertTrue(map.delta().modulesNotComparable().isEmpty(), "Both sides show the folder at one path");
        }

        @Test
        @DisplayName("compares a docs folder that is also an npm module beside a doc link to it")
        void comparesAMergedFolderBesideALink() throws Exception {
            for (var root : List.of(baseFixture, worktree)) {
                docs(root, Docs.REAL);
                write(root, "docs/package.json", "{ \"name\": \"site\" }");
            }
            Files.createSymbolicLink(worktree.resolve("doc"), worktree.resolve("docs"));
            baseEntriesNotRead.add("doc");

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(List.of(), map.delta().modulesNotComparable(), "Both sides hold the module"),
                    () -> assertEquals(List.of("fresh"), map.delta().modulesAdded(), "The module is not added"),
                    () -> assertEquals(List.of("legacy"), map.delta().modulesRemoved(), "The module is not removed"));
        }

        @Test
        @DisplayName("names a bundle that is also an npm module as not comparable when a link takes its place")
        void namesAMergedBundleBehindALink() throws Exception {
            marketplace(baseFixture, true);
            marketplace(worktree, true);
            for (var place : List.of("marketplace/bundles/linked/", "shared/linked/")) {
                write(baseFixture, place + ".claude-plugin/plugin.json", "{ \"name\": \"linked\" }");
                write(baseFixture, place + "package.json", "{ \"name\": \"linked\" }");
            }
            write(worktree, "shared/linked/package.json", "{ \"name\": \"linked\" }");
            Files.createSymbolicLink(worktree.resolve("marketplace/bundles/linked"),
                    worktree.resolve("shared/linked"));

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(1, map.delta().modulesNotComparable().size(), "The replaced bundle is named"),
                    () -> assertEquals(List.of("legacy"), map.delta().modulesRemoved(), "No bundle is removed"));
        }

        @Test
        @DisplayName("names a removed docs link with its path where the head gives the name to another module")
        void namesARemovedLinkBesideAModuleOfItsName() throws Exception {
            docs(baseFixture, Docs.LINKED);
            docs(worktree, Docs.ABSENT);
            write(worktree, "site/package.json", "{ \"name\": \"documentation\" }");

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(List.of("documentation (docs)"), map.delta().modulesNotComparable(),
                            "The removed link carries its path"),
                    () -> assertEquals(List.of("documentation", "fresh"), map.delta().modulesAdded(),
                            "The new module keeps its name"));
        }

        @Test
        @DisplayName("names a linked bundle of the base with its path where the head gives its name to another module")
        void namesALinkedBundleBesideAModuleOfItsName() throws Exception {
            marketplace(baseFixture, true);
            baseEntriesNotRead.add("marketplace/bundles/linked");
            marketplace(worktree, false);
            write(worktree, "site/package.json", "{ \"name\": \"linked\" }");

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(List.of("linked (marketplace/bundles/linked)"),
                            map.delta().modulesNotComparable(), "The bundle of the base carries its path"),
                    () -> assertEquals(List.of("fresh", "linked"), map.delta().modulesAdded(),
                            "The new module keeps its name"));
        }

        @Test
        @DisplayName("names the bundles of a marketplace manifest that is a link as not comparable")
        void namesTheBundlesOfALinkedManifest() throws Exception {
            marketplace(worktree, false);
            var manifest = worktree.resolve("marketplace/.claude-plugin/marketplace.json");
            Files.move(manifest, worktree.resolve("manifest.json"));
            Files.createSymbolicLink(manifest, worktree.resolve("manifest.json"));
            baseEntriesNotRead.add("marketplace/.claude-plugin/marketplace.json");

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(List.of("kept"), map.delta().modulesNotComparable(),
                            "The linked bundle is named"),
                    () -> assertEquals(List.of("fresh"), map.delta().modulesAdded(), "No kept bundle is added"));
        }

        private static void marketplace(Path root, boolean withLinked) throws IOException {
            write(root, "marketplace/.claude-plugin/marketplace.json", """
                    { "name": "plan-marshall", "plugins": [ { "name": "kept", "source": "./bundles/kept" }%s ] }
                    """.formatted(withLinked ? ", { \"name\": \"linked\", \"source\": \"./bundles/linked\" }" : ""));
            write(root, "marketplace/bundles/kept/.claude-plugin/plugin.json", "{ \"name\": \"kept\" }");
            write(root, "shared/linked/.claude-plugin/plugin.json", "{ \"name\": \"linked\" }");
        }

        @ParameterizedTest(name = "linked at the base: {0}, at the head: {1}")
        @CsvSource({"true, true", "false, true", "true, false"})
        @DisplayName("names a bundle folder behind a link as not comparable, never as added or removed")
        void namesALinkedBundleFolder(boolean base, boolean head) throws Exception {
            marketplace(baseFixture, base);
            marketplace(worktree, head);
            if (base) {
                baseEntriesNotRead.add("marketplace/bundles/linked");
            }
            if (head) {
                Files.createSymbolicLink(worktree.resolve("marketplace/bundles/linked"),
                        worktree.resolve("shared/linked"));
            }

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(List.of("linked"), map.delta().modulesNotComparable(),
                            "The linked bundle is named once"),
                    () -> assertEquals(List.of("fresh"), map.delta().modulesAdded(), "No kept bundle is added"),
                    () -> assertEquals(List.of("legacy"), map.delta().modulesRemoved(), "No bundle is removed"),
                    () -> assertEquals(Optional.empty(), map.delta().partialCause(), "No descriptor failed"),
                    () -> assertTrue(map.delta().edgesPartial().stream().noneMatch(id -> id.contains("(")),
                            "The place of the link is no module of its own"),
                    () -> assertEquals(State.COMPLETE, map.state(), "The map stays complete"));
        }

        @Test
        @DisplayName("marks a bundle that gains a component reference edges_partial for a source without them")
        void marksABundleWithANewReferencePartial() throws Exception {
            for (var root : List.of(baseFixture, worktree)) {
                write(root, "marketplace/.claude-plugin/marketplace.json", """
                        { "name": "plan-marshall", "plugins": [ { "name": "bundle", "source": "./bundles/b" },
                          { "name": "other", "source": "./bundles/o" } ] }
                        """);
                write(root, "marketplace/bundles/o/.claude-plugin/plugin.json", "{ \"name\": \"other\" }");
            }
            write(baseFixture, "marketplace/bundles/b/.claude-plugin/plugin.json", "{ \"name\": \"bundle\" }");
            write(worktree, "marketplace/bundles/b/.claude-plugin/plugin.json",
                    "{ \"name\": \"bundle\", \"dependencies\": [\"other\"] }");

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(Set.of("bundle", "other"), map.delta().edgesPartial(),
                            "The bundles stand under edges_partial"),
                    () -> assertTrue(map.delta().edgesAdded().stream().noneMatch(edge -> "bundle".equals(edge.from())),
                            "No edge of the bundle is stated without a source for it"),
                    () -> assertEquals(ModuleGraph.GRAPH_EDGES_UNKNOWN_REASON, map.reach().dependentsNotComputed(),
                            "The dependents are not computed over unknown edges"));
        }
    }

    @Nested
    @DisplayName("A result that names every change it found")
    class EveryChange {

        private static final Map<String, Object> NEW_LIBRARY = Map.of("module", "app", "scope", "compile",
                "coordinate", "org.n:fresh-lib:1.0");

        private static SanityRun.Listing listedTwo() {
            var coordinates = List.of(
                    SanityRun.ListedCoordinate.builder().group("org.k").artifact("kept").version("1.0")
                            .scope("compile").plugin(false).build(),
                    SanityRun.ListedCoordinate.builder().group("org.n").artifact("fresh-lib").version("1.0")
                            .scope("compile").plugin(false).build());
            return new SanityRun.Listing(List.of(new SanityRun.ModuleListing("app", coordinates)), null);
        }

        @Test
        @DisplayName("names the library of a plan that only adds one in the facts (the fact keys are the contract)")
        void namesAnAddedLibrary() throws Exception {
            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges()))
                    .dependencyListing(listing(listedTwo(), 1))
                    .baseline(baseline("app", "org.k", "kept", "1.0")).build());

            assertAll(
                    () -> assertEquals(State.COMPLETE, map.state(), "An added library keeps the map complete"),
                    () -> assertEquals(List.of(NEW_LIBRARY), changeMap(map).get("third_party_added"),
                            "The facts name the added library"),
                    () -> assertEquals(List.of(), changeMap(map).get("third_party_removed"),
                            "The facts name no removed library"),
                    () -> assertFalse(map.isEmpty(), "A map with an added library is not empty"));
        }

        @Test
        @DisplayName("names the library of a plan that only removes one in the facts (the fact keys are the contract)")
        void namesARemovedLibrary() throws Exception {
            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges()))
                    .dependencyListing(listing(new SanityRun.Listing(
                            List.of(new SanityRun.ModuleListing("app", List.of())), null), 1))
                    .baseline(baseline("app", "org.k", "kept", "1.0")).build());

            assertAll(
                    () -> assertEquals(List.of(Map.of("module", "app", "scope", "compile", "coordinate",
                                    "org.k:kept:1.0")), changeMap(map).get("third_party_removed"),
                            "The facts name the removed library"),
                    () -> assertEquals(List.of(), changeMap(map).get("third_party_added"),
                            "The facts name no added library"));
        }

        @Test
        @DisplayName("shows a library the plan's own commit accepted into the worktree's baseline")
        void showsALibraryAcceptedByThePlansOwnCommit() throws Exception {
            write(baseFixture, ".marshall/sanity/dependencies.json", SanityTeamFiles.serializeDependencies(
                    dependencies("app", "org.k", "kept", "1.0")));
            SanityTeamFiles.writeDependencies(worktree, DependenciesStep.accepted(listedTwo()));
            var git = git(2);

            var map = ChangeMap.compute(input(crawl(git, fixtureEdges()))
                    .dependencyListing(listing(listedTwo(), 1))
                    .baseline(ThirdParty.baselineAt(git, baseRef, null)).build());

            assertAll(
                    () -> assertEquals(List.of(NEW_LIBRARY), changeMap(map).get("third_party_added"),
                            "The accepted library is still in the map"),
                    () -> assertEquals(new DependenciesReading.Present(DependenciesStep.accepted(listedTwo())),
                            SanityTeamFiles.readDependencies(worktree),
                            "The worktree's baseline already holds the library"));
            verify(git);
        }

        @Test
        @DisplayName("names the third-party part as not computed for a base without a baseline, never as all added")
        void namesTheThirdPartyPartAsNotComputed() throws Exception {
            var git = git(2);

            var map = ChangeMap.compute(input(crawl(git, fixtureEdges()))
                    .dependencyListing(listing(listedTwo(), 1))
                    .baseline(ThirdParty.baselineAt(git, baseRef, null)).build());

            assertAll(
                    () -> assertEquals(ThirdParty.NO_BASELINE_AT_BASE, changeMap(map).get("third_party_not_computed"),
                            "The facts name why the part is not computed"),
                    () -> assertFalse(changeMap(map).containsKey("third_party_added"),
                            "No library is stated as added"),
                    () -> assertFalse(changeMap(map).containsKey("replaced"), "No pair is stated as replaced"),
                    () -> assertEquals(State.COMPLETE, map.state(), "A base without a baseline is no failed read"),
                    () -> assertTrue(map.reach().computed(), "The reach is still computed"),
                    () -> assertFalse(map.isEmpty(), "A part that is not computed is not an empty map"));
        }

        @Test
        @DisplayName("names the Maven modules of a repository in edges_partial (the fact key is the contract)")
        void namesMavenModulesInEdgesPartial() throws Exception {
            for (var root : List.of(baseFixture, worktree)) {
                write(root, "core/pom.xml", """
                        <project>
                          <groupId>de.planmarshall</groupId>
                          <artifactId>core</artifactId>
                          <version>0.1.0</version>
                        </project>
                        """);
            }

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertEquals(List.of("core"), changeMap(map).get("edges_partial"),
                    "The facts name the module whose edges are not all known");
        }

        @Test
        @DisplayName("names hard_to_undo as not computed with the cause when a log could not be read")
        void namesHardToUndoAsNotComputed() throws Exception {
            var reason = Generators.letterStrings(5, 30).next();

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).logsUnreadable(reason).build());

            assertAll(
                    () -> assertEquals("the question or the decision log could not be read: " + reason,
                            changeMap(map).get("hard_to_undo_not_computed"), "The facts name the cause"),
                    () -> assertFalse(changeMap(map).containsKey("hard_to_undo"),
                            "An unread log is never an empty list"),
                    () -> assertEquals(State.COMPLETE, map.state(), "The trees are still compared"),
                    () -> assertFalse(map.isEmpty(), "Decisions that are not computed are not an empty map"));
        }

        @Test
        @DisplayName("gives the dependencies step an item for the removed side of a replaced coordinate")
        void givesTheStepAnItemForTheRemovedSide() throws Exception {
            var worktreeBaseline = dependencies("app", "org.a", "x", "1.0");
            var resolved = listed("app", "org.a", "x", "2.0");

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges()))
                    .dependencyListing(listing(resolved, 1))
                    .baseline(new DependenciesReading.Present(worktreeBaseline)).build());
            var step = new DependenciesStep().run(SanityRun.Input.builder()
                    .git(new SanityRun.GitInput(List.of(), List.of(), null)).baseline(worktreeBaseline)
                    .markers(SanityTeamFiles.Markers.empty()).ledger(new SanityRun.LedgerInput(List.of(), null))
                    .redactionValues(List.of()).dependencyListing(listing(resolved, 1)).build());

            var replaced = map.delta().replaced().getFirst();
            assertAll(
                    () -> assertEquals("org.a:x:1.0", replaced.removed(), "The map shows the removed side"),
                    () -> assertTrue(step.items().stream().anyMatch(item ->
                                    DependenciesStep.KIND_REMOVED.equals(item.kind())
                                            && item.evidence().contains(replaced.removed())),
                            "The removed side is an item of the step"),
                    () -> assertTrue(step.items().stream().anyMatch(item ->
                                    DependenciesStep.KIND_ADDED.equals(item.kind())
                                            && item.evidence().contains(replaced.added())),
                            "The added side is an item of the step"));
        }

        @Test
        @DisplayName("is empty when both trees and the build are the same and no decision is hard to undo")
        void isEmptyWithoutAChange() throws Exception {
            Files.delete(worktree.resolve("fresh/package.json"));
            npmModule(worktree, "legacy");

            var map = ChangeMap.compute(input(crawl(git(1), edges(Edges.of(BASE_EDGES)))).build());

            assertAll(
                    () -> assertEquals(State.COMPLETE, map.state(), "The same trees give a complete map"),
                    () -> assertTrue(map.isEmpty(), "A map without a change is empty"));
        }

        @Test
        @DisplayName("stays empty beside a module whose edges are not all known, as every Maven module is")
        void staysEmptyBesideUnknownEdges() {
            var delta = ChangeMapDelta.withoutTrees(ThirdParty.unchanged()).toBuilder()
                    .edgesPartial(Set.of(Generators.letterStrings(3, 10).next())).build();
            var reach = Reach.builder().touchedTotal(0).touched(List.of()).dependentsTotal(0).dependents(List.of())
                    .dependentsNotComputed("the edges of a module are not all known").build();

            var map = new ChangeMap(State.COMPLETE, delta, reach, List.of(), null, null);

            assertTrue(map.isEmpty(), "Unknown edges alone are no change to show");
        }

        @Test
        @DisplayName("refuses a baseline that is a symbolic link at base_ref, never as absent (contract code)")
        void refusesABaselineThatIsALink() {
            var path = ".marshall/sanity/dependencies.json";
            RevisionTree tree = createMock(RevisionTree.class);
            expect(tree.paths()).andReturn(List.of()).anyTimes();
            expect(tree.entriesNotRead()).andReturn(List.of(path)).anyTimes();
            replay(tree);
            WorktreeGitRead git = createMock(WorktreeGitRead.class);
            expect(git.treeAt(baseRef)).andReturn(Result.of(tree));
            replay(git);

            var reading = ThirdParty.baselineAt(git, baseRef, null);

            var refused = assertInstanceOf(DependenciesReading.Refused.class, reading,
                    "A baseline behind a link is not read");
            assertEquals(ThirdParty.UNREADABLE_AT_BASE, refused.refusal().rule(), "The refusal names the rule");
        }

        @Test
        @DisplayName("is partial when the baseline of the base cannot be read (the rule code is the contract)")
        void isPartialOnAnUnreadableBaseline() throws Exception {
            write(baseFixture, ".marshall/sanity/dependencies.json", "{ broken");
            var reason = Generators.letterStrings(5, 30).next();
            WorktreeGitRead failing = createMock(WorktreeGitRead.class);
            expect(failing.treeAt(baseRef)).andReturn(Result.failed(reason));
            replay(failing);
            var git = git(2);

            var malformed = ChangeMap.compute(input(crawl(git, fixtureEdges()))
                    .baseline(ThirdParty.baselineAt(git, baseRef, "")).build());
            var unreadable = ThirdParty.baselineAt(failing, baseRef, "sub");

            assertAll(
                    () -> assertEquals(State.PARTIAL, malformed.state(), "A refused baseline makes the map partial"),
                    () -> assertTrue(String.valueOf(malformed.cause()).startsWith("third-party dependencies not read: "
                                    + "the dependencies baseline at base_ref is refused: "
                                    + ".marshall/sanity/dependencies.json: malformed_document: "),
                            "The cause names the refused baseline"),
                    () -> assertEquals(new DependenciesReading.Refused(new SanityTeamFiles.Refusal(
                                    "sub/.marshall/sanity/dependencies.json", ThirdParty.UNREADABLE_AT_BASE, reason)),
                            unreadable, "A failed tree read is refused with its reason"));
        }

        @Test
        @DisplayName("names a refused baseline of a project below the root with its whole path (contract codes)")
        void namesARefusedBaselineWithItsProjectPath() {
            var path = "sub/.marshall/sanity/dependencies.json";
            RevisionTree tree = createMock(RevisionTree.class);
            expect(tree.paths()).andReturn(List.of(path)).anyTimes();
            expect(tree.entriesNotRead()).andReturn(List.of()).anyTimes();
            expect(tree.content(path, (int) SanityTeamFiles.MAX_BYTES + 1))
                    .andReturn(Result.of("{ broken".getBytes(StandardCharsets.UTF_8)));
            replay(tree);
            WorktreeGitRead git = createMock(WorktreeGitRead.class);
            expect(git.treeAt(baseRef)).andReturn(Result.of(tree));
            replay(git);

            var reading = ThirdParty.baselineAt(git, baseRef, "sub");

            var refused = assertInstanceOf(DependenciesReading.Refused.class, reading,
                    "A malformed baseline is refused");
            assertAll(
                    () -> assertEquals(path, refused.refusal().file(), "The refusal names the path that was read"),
                    () -> assertEquals("malformed_document", refused.refusal().rule(),
                            "The rule of the parser is kept"));
        }

        @Test
        @DisplayName("refuses a baseline blob git cannot read and one above the size bound (contract codes)")
        void refusesAnUnreadableOrOversizedBlob() {
            var path = "sub/.marshall/sanity/dependencies.json";
            var reason = Generators.letterStrings(5, 30).next();
            RevisionTree tree = createMock(RevisionTree.class);
            expect(tree.paths()).andReturn(List.of(path)).anyTimes();
            expect(tree.entriesNotRead()).andReturn(List.of()).anyTimes();
            expect(tree.content(path, (int) SanityTeamFiles.MAX_BYTES + 1)).andReturn(Result.failed(reason));
            expect(tree.content(path, (int) SanityTeamFiles.MAX_BYTES + 1))
                    .andReturn(Result.of(new byte[(int) SanityTeamFiles.MAX_BYTES + 1]));
            replay(tree);
            WorktreeGitRead git = createMock(WorktreeGitRead.class);
            expect(git.treeAt(baseRef)).andReturn(Result.of(tree)).times(2);
            replay(git);

            var unreadable = ThirdParty.baselineAt(git, baseRef, "sub");
            var oversized = ThirdParty.baselineAt(git, baseRef, "sub");

            assertAll(
                    () -> assertEquals(new DependenciesReading.Refused(new SanityTeamFiles.Refusal(path,
                            ThirdParty.UNREADABLE_AT_BASE, reason)), unreadable, "A failed blob read is refused"),
                    () -> assertInstanceOf(DependenciesReading.Refused.class, oversized,
                            "An oversized blob is refused"),
                    () -> assertEquals(SanityTeamFiles.OVERSIZED_DOCUMENT,
                            ((DependenciesReading.Refused) oversized).refusal().rule(),
                            "The refusal names the size rule"));
        }
    }

    @Nested
    @DisplayName("A recomputation")
    class Recomputation {

        @Test
        @DisplayName("reads the listing again, so a dependency a finalize commit removes is in the next map")
        void readsTheListingAgain() throws Exception {
            SanityRun.DependencyListing listing = createStrictMock(SanityRun.DependencyListing.class);
            expect(listing.list()).andReturn(listed("app", "org.a", "x", "1.0"));
            expect(listing.list()).andReturn(new SanityRun.Listing(
                    List.of(new SanityRun.ModuleListing("app", List.of())), null));
            replay(listing);
            var git = git(2);
            var edgeSource = fixtureEdges();
            var accepted = baseline("app", "org.a", "x", "1.0");

            var entry = ChangeMap.compute(input(crawl(git, edgeSource)).dependencyListing(listing)
                    .baseline(accepted).build());
            Files.delete(worktree.resolve("fresh/package.json"));
            var afterSettle = ChangeMap.compute(input(crawl(git, edgeSource)).dependencyListing(listing)
                    .baseline(accepted).build());

            assertAll(
                    () -> assertTrue(entry.delta().thirdPartyRemoved().isEmpty(),
                            "The entry map removes no dependency"),
                    () -> assertEquals(List.of("org.a:x:1.0"), afterSettle.delta().thirdPartyRemoved().stream()
                                    .map(ChangeMapDelta.Coordinate::text).toList(),
                            "The removed dependency reaches the map"),
                    () -> assertEquals(List.of("fresh"), entry.delta().modulesAdded(),
                            "The entry map adds the module"),
                    () -> assertTrue(afterSettle.delta().modulesAdded().isEmpty(),
                            "The next map reads the worktree again"));
            verify(listing, git);
        }
    }

    @Nested
    @DisplayName("A map that is not complete")
    class NotComplete {

        @Test
        @DisplayName("is indeterminate with its cause when the footprint is not measured, and still a result")
        void isIndeterminateWithoutAFootprint() throws Exception {
            var reason = Generators.letterStrings(5, 30).next();

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).footprint(unresolved(reason))
                    .build());

            assertAll(
                    () -> assertEquals(State.INDETERMINATE, map.state(), "The state should be indeterminate"),
                    () -> assertEquals("the realized footprint is not measured: " + reason, map.cause(),
                            "The cause should carry the reason"),
                    () -> assertEquals("indeterminate", changeMap(map).get("state"),
                            "The facts should carry the state"),
                    () -> assertEquals(map.cause(), changeMap(map).get("cause"),
                            "The facts should carry the cause"),
                    () -> assertEquals(Map.of("computed", false, "not_computed", map.cause()),
                            changeMap(map).get("reach"), "The reach is not computed, never empty"),
                    () -> assertEquals(List.of("fresh"), map.delta().modulesAdded(),
                            "The delta of the trees is still stated"));
        }

        @Test
        @DisplayName("is indeterminate when the base tree cannot be read")
        void isIndeterminateWithoutTheBaseTree() throws Exception {
            var reason = Generators.letterStrings(5, 30).next();
            WorktreeGitRead git = createStrictMock(WorktreeGitRead.class);
            expect(git.treeAt(baseRef)).andReturn(Result.failed(reason));
            replay(git);

            var map = ChangeMap.compute(input(crawl(git, fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(State.INDETERMINATE, map.state(), "An unread tree is indeterminate"),
                    () -> assertEquals("the tree at base_ref could not be read: " + reason, map.cause(),
                            "The cause should name the side"),
                    () -> assertTrue(map.delta().modulesAdded().isEmpty(), "No module is stated as added"),
                    () -> assertFalse(map.reach().computed(), "The reach should not be computed"));
        }

        @Test
        @DisplayName("is partial and never shows a module as removed when a base descriptor does not parse")
        void isPartialOnABrokenDescriptor() throws Exception {
            write(baseFixture, "legacy/package.json", "{ \"name\": ");

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(State.PARTIAL, map.state(), "A failed descriptor makes the map partial"),
                    () -> assertEquals(List.of(), changeMap(map).get("modules_removed"),
                            "The unparsed module is never removed"),
                    () -> assertTrue(String.valueOf(map.cause())
                                    .startsWith("descriptor not parsed at base_ref: legacy/package.json: "),
                            "The cause should name the descriptor"),
                    () -> assertEquals(Reach.notComputed("the map is partial"), map.reach(),
                            "A partial map computes no reach"));
        }

        @Test
        @DisplayName("is partial when the offline listing or the edge source fails")
        void isPartialOnAFailedPort() throws Exception {
            var reason = Generators.letterStrings(5, 30).next();

            var noListing = ChangeMap.compute(input(crawl(git(1), fixtureEdges()))
                    .dependencyListing(listing(SanityRun.Listing.failed(reason), 1)).build());
            var noEdges = ChangeMap.compute(input(crawl(git(1), edges(Edges.failed(reason)))).build());

            assertAll(
                    () -> assertEquals(State.PARTIAL, noListing.state(), "A failed listing makes it partial"),
                    () -> assertEquals("third-party dependencies not read: " + reason, noListing.cause(),
                            "The cause should name the listing"),
                    () -> assertEquals(State.PARTIAL, noEdges.state(), "A failed edge source makes it partial"),
                    () -> assertTrue(noEdges.delta().edgesAdded().isEmpty(), "No edge is stated as added"));
        }
    }

    @Nested
    @DisplayName("The result as a value")
    class Values {

        private final ChangeMapDelta delta = ChangeMapDelta.withoutTrees(ThirdParty.unchanged());

        @Test
        @DisplayName("refuses a complete map with a cause and another map without one")
        void refusesAMismatchedCause() {
            List<String> none = List.of();
            List<HardToUndo.Entry> noDecision = List.of();
            var computed = new Reach(null, 0, none, 0, none, null);
            var notComputed = Reach.notComputed("cause");

            // The one-letter values are fixture values: the refusals do not read them.
            var oneDecision = List.of(HardToUndo.Entry.builder().reversibility(Reversibility.COSTLY).title("t")
                    .optionTaken("o").uri("u").build());
            List<ChangeMapDelta.Coordinate> noCoordinate = List.of();
            var oneCoordinate = List.of(new ChangeMapDelta.Coordinate("m", "g", "a", "1", ""));

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChangeMap(State.COMPLETE, delta, computed, noDecision, "cause", null),
                            "A complete map carries no cause"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChangeMap(State.PARTIAL, delta, notComputed, noDecision, null, null),
                            "A partial map carries its cause"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChangeMap(State.INDETERMINATE, delta, computed, noDecision, "cause", null),
                            "Only a complete map computes a reach"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChangeMap(State.COMPLETE, delta, computed, oneDecision, null, "unreadable"),
                            "Decisions not computed are not listed"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ThirdParty(noCoordinate, noCoordinate, "failed", "not compared"),
                            "A read either failed or was not compared"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ThirdParty(oneCoordinate, noCoordinate, null, "not compared"),
                            "A read not compared carries no coordinate"),
                    () -> assertEquals(new ThirdParty(List.of(), List.of(), null, null), ThirdParty.unchanged(),
                            "An unchanged read carries nothing"));
        }

        @Test
        @DisplayName("refuses a reach with more names than its total or with modules it did not compute")
        void refusesAnInconsistentReach() {
            var one = List.of("a");
            List<String> none = List.of();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Reach(null, 0, one, 0, none, null),
                            "The names never exceed the total"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Reach(null, 0, none, 0, one, null),
                            "The dependents never exceed the total"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Reach("reason", 1, one, 0, none, null),
                            "A reach not computed names no module"));
        }
    }

    @Nested
    @DisplayName("The map as review context")
    class Blocking {

        @Test
        @DisplayName("is read by its section, the review facts and the completion report: no gate and no step names it")
        void isReadByNoGate() throws Exception {
            var sources = Path.of("src/main/java");
            List<String> readers;
            try (var walk = Files.walk(sources)) {
                readers = walk.filter(Files::isRegularFile)
                        .filter(file -> !file.getFileName().toString().startsWith("ChangeMap"))
                        .filter(file -> !"package-info.java".equals(file.getFileName().toString()))
                        .filter(ChangeMapTest::namesTheMap)
                        .map(file -> sources.relativize(file).toString().replace('\\', '/')).sorted().toList();
            }

            assertEquals(List.of("de/planmarshall/workflow/finalize/SelfReviewFacts.java",
                            "de/planmarshall/workflow/report/CompletionSections.java",
                            "de/planmarshall/workflow/report/PlanCompletionReport.java"), readers,
                    "Only the review facts and the report read the map");
        }
    }

    private static boolean namesTheMap(Path file) {
        try {
            var text = Files.readString(file, StandardCharsets.UTF_8);
            return text.contains("ChangeMap") || text.contains(ChangeMap.FACT_NAME);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
