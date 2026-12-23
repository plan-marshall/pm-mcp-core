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
import java.util.Set;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
import de.planmarshall.core.store.WorkspaceRoots;
import de.planmarshall.workflow.finalize.ChangeMap.Reach;
import de.planmarshall.workflow.finalize.ChangeMap.State;
import de.planmarshall.workflow.finalize.ChangeMapDelta.ThirdParty;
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
                .baseline(SanityTeamFiles.Dependencies.empty()).planId(planId).questions(List.of())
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

    private static SanityTeamFiles.Dependencies baseline(String module, String group, String artifact,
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

            var expected = Map.of(
                    "state", "complete",
                    "modules_added", List.of("fresh"),
                    "modules_removed", List.of("legacy"),
                    "edges_added", List.of(Map.of("from", "app", "to", "fresh")),
                    "edges_removed", List.of(Map.of("from", "app", "to", "legacy"),
                            Map.of("from", "lib", "to", "util")),
                    "replaced", List.of(Map.of("module", "app", "scope", "compile", "removed", "org.a:x:1.0",
                            "added", "org.a:x:2.0")),
                    "reach", Map.of("computed", true, "touched_total", 2, "touched", List.of("fresh", "lib"),
                            "dependents_total", 2, "dependents", List.of("app", "web")),
                    "hard_to_undo", List.of(Map.of("reversibility", "costly", "title",
                            "Replace the JSON library", "option", "replace", "decider", "operator", "uri",
                            "pm://plan/" + planId + "/questions#Q-001")));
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
        @DisplayName("reports a module inside a submodule and one behind a symbolic link as not comparable")
        void reportsModulesBelowUnreadEntriesAsNotComparable() throws Exception {
            npmModule(worktree, "vendor/inner");
            npmModule(worktree, "linked");
            baseEntriesNotRead.addAll(List.of("vendor", "linked"));

            var map = ChangeMap.compute(input(crawl(git(1), fixtureEdges())).build());

            assertAll(
                    () -> assertEquals(List.of("linked", "vendor-inner"), map.delta().modulesNotComparable(),
                            "Both modules are not comparable"),
                    () -> assertEquals(List.of("fresh"), map.delta().modulesAdded(),
                            "Only the module both sides can see is added"),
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

        private final ChangeMapDelta delta = ChangeMapDelta.withoutTrees(new ThirdParty(List.of(), List.of(), null));

        @Test
        @DisplayName("refuses a complete map with a cause and another map without one")
        void refusesAMismatchedCause() {
            List<String> none = List.of();
            List<HardToUndo.Entry> noDecision = List.of();
            var computed = new Reach(null, 0, none, 0, none, null);
            var notComputed = Reach.notComputed("cause");

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChangeMap(State.COMPLETE, delta, computed, noDecision, "cause"),
                            "A complete map carries no cause"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChangeMap(State.PARTIAL, delta, notComputed, noDecision, null),
                            "A partial map carries its cause"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new ChangeMap(State.INDETERMINATE, delta, computed, noDecision, "cause"),
                            "Only a complete map computes a reach"));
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
        @DisplayName("is read by no class outside its own: no gate and no step names ChangeMap or change_map")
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

            assertEquals(List.of(), readers, "No class of the engine reads the change map");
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
