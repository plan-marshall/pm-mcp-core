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

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.build.IgnoredPathSource;
import de.planmarshall.core.discovery.ModuleCrawl.CrawledTree;
import de.planmarshall.core.discovery.ModuleCrawl.TwoTrees;
import de.planmarshall.core.discovery.ModuleCrawl.Unreadable;
import de.planmarshall.core.discovery.ModuleEdgeSource.Edges;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.spi.WorktreeGitRead.Result;
import de.planmarshall.core.spi.WorktreeGitRead.RevisionTree;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The crawl of the change map runs the module discovery over the tree at the base revision, served from the git
 * objects through the worktree-read port and never checked out, and over the worktree (PM-WF-30, PM-EXT-3). Reading
 * the base through a second crawl that differs from the live one would draw edges that do not exist, and a parse
 * failure on one side would show a module as removed; checking the base out would destroy the plan's uncommitted
 * state. The fixture trees (a Maven and an npm module graph) are the contract; the tree read and the edge source are
 * EasyMock doubles of the two ports, so no git repository is read.
 */
@EnableGeneratorController
@DisplayName("Module crawl over two trees")
class ModuleCrawlTest {

    private static final String BROKEN_POM = "<project><artifactId>core";

    @TempDir
    Path temp;

    private Path baseFixture;
    private Path worktree;
    private Path scratch;
    private String baseRef;
    private final List<String> contentRequests = new ArrayList<>();

    @BeforeEach
    void directories() throws IOException {
        baseFixture = DiscoveryFixtures.directory(temp, "base-fixture");
        worktree = DiscoveryFixtures.directory(temp, "worktree");
        scratch = DiscoveryFixtures.directory(temp, "scratch");
        baseRef = Generators.letterStrings(7, 12).next();
    }

    private static void polyglot(Path root) throws IOException {
        DiscoveryFixtures.file(root, "pom.xml", """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>reactor</artifactId>
                  <packaging>pom</packaging>
                  <modules><module>core</module></modules>
                </project>
                """);
        DiscoveryFixtures.file(root, "core/pom.xml", """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>core</artifactId>
                  <version>0.1.0</version>
                </project>
                """);
        DiscoveryFixtures.file(root, "core/src/main/java/A.java", "class A {}");
        DiscoveryFixtures.file(root, "core/src/test/java/ATest.java", "class ATest {}");
        DiscoveryFixtures.file(root, "ui/package.json",
                "{ \"name\": \"ui\", \"dependencies\": { \"lib\": \"1.0.0\" } }");
        DiscoveryFixtures.file(root, "lib/package.json", "{ \"name\": \"lib\" }");
        DiscoveryFixtures.file(root, "README.adoc", "= Fixture\n");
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

    private static ModuleEdgeSource edges(Edges answer) {
        ModuleEdgeSource source = createMock(ModuleEdgeSource.class);
        expect(source.edges(anyObject())).andReturn(answer).anyTimes();
        replay(source);
        return source;
    }

    private static List<String> filesOf(Path root) throws IOException {
        try (var walk = Files.walk(root)) {
            return walk.filter(Files::isRegularFile)
                    .map(file -> root.relativize(file).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        }
    }

    private RevisionTree treeOf(Path fixture) throws IOException {
        return treeOf(fixture, List.of());
    }

    private RevisionTree treeOf(Path fixture, List<String> entriesNotRead) throws IOException {
        RevisionTree tree = createMock(RevisionTree.class);
        expect(tree.paths()).andReturn(filesOf(fixture)).anyTimes();
        expect(tree.entriesNotRead()).andReturn(entriesNotRead).anyTimes();
        expect(tree.content(anyString(), anyInt())).andAnswer(() -> {
            String path = getCurrentArgument(0);
            contentRequests.add(path);
            return Result.of(Files.readAllBytes(fixture.resolve(path)));
        }).anyTimes();
        replay(tree);
        return tree;
    }

    private WorktreeGitRead serving(Result<RevisionTree> tree) {
        WorktreeGitRead git = createStrictMock(WorktreeGitRead.class);
        expect(git.treeAt(baseRef)).andReturn(tree);
        replay(git);
        return git;
    }

    private ModuleCrawl.Request.RequestBuilder request(WorktreeGitRead git) {
        return ModuleCrawl.Request.builder()
                .roots(new WorkspaceRoots(worktree, Set.of()))
                .projectRoot(worktree)
                .ignoredPaths(noIgnoredPaths())
                .git(git)
                .baseRef(baseRef)
                .scratchDirectory(scratch)
                .edgeSource(edges(Edges.of(List.of())));
    }

    private TwoTrees crawled(ModuleCrawl.Request request) {
        var outcome = ModuleCrawl.crawl(request);
        assertInstanceOf(TwoTrees.class, outcome, "Both trees should be crawled");
        return (TwoTrees) outcome;
    }

    private static ModuleDiscoverySnapshot diskCrawl(Path root) {
        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, noIgnoredPaths());
        return ((DiscoveryOutcome.Discovered) outcome).snapshot();
    }

    private static Map<String, String> stateOf(Path root) throws IOException {
        var state = new TreeMap<String, String>();
        try (var walk = Files.walk(root)) {
            for (var path : walk.toList()) {
                state.put(root.relativize(path).toString(),
                        Files.isDirectory(path) ? "directory"
                                : Files.size(path) + "@" + Files.getLastModifiedTime(path).toMillis());
            }
        }
        return state;
    }

    @Nested
    @DisplayName("The base tree from git objects")
    class BaseTree {

        @Test
        @DisplayName("equals the crawl of the same fixture directory read from disk")
        void equalsTheDiskCrawl() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            assertAll(
                    () -> assertEquals(diskCrawl(baseFixture), trees.base().snapshot(),
                            "The base crawl should equal the disk crawl"),
                    () -> assertEquals(diskCrawl(worktree), trees.head().snapshot(),
                            "The head crawl should equal the live crawl"),
                    () -> assertEquals(Set.of("reactor", "core", "ui", "lib"), moduleIds(trees.base()),
                            "The base should hold the four fixture modules"));
        }

        @Test
        @DisplayName("calls only the tree read on the port and leaves the worktree as it was")
        void writesNothingToTheWorktree() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            DiscoveryFixtures.file(worktree, "core/src/main/java/Uncommitted.java", "class Uncommitted {}");
            var git = serving(Result.of(treeOf(baseFixture)));
            var before = stateOf(worktree);

            crawled(request(git).build());

            verify(git);
            assertEquals(before, stateOf(worktree), "The worktree should be unchanged by the crawl");
        }

        @Test
        @DisplayName("reads the content of descriptors and documents only")
        void readsOnlyTheContentTheCrawlReads() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture)));

            crawled(request(git).build());

            assertAll(
                    () -> assertTrue(contentRequests.contains("core/pom.xml"),
                            "A descriptor's content should be read"),
                    () -> assertTrue(contentRequests.contains("README.adoc"),
                            "A document's content should be read"),
                    () -> assertFalse(contentRequests.contains("core/src/main/java/A.java"),
                            "A source file's content should not be read"),
                    () -> assertEquals(0, Files.size(scratch.resolve("core/src/main/java/A.java")),
                            "A source file should be written empty"));
        }

        @Test
        @DisplayName("crawls a nested project at its repository-relative path")
        void crawlsANestedProject() throws Exception {
            polyglot(baseFixture.resolve("engine"));
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).projectPath("engine").build());

            assertEquals(diskCrawl(baseFixture.resolve("engine")), trees.base().snapshot(),
                    "The nested base crawl should equal the disk crawl");
        }

        @Test
        @DisplayName("crawls a project the base does not hold yet as an empty tree")
        void crawlsAnAbsentNestedProject() throws Exception {
            DiscoveryFixtures.file(baseFixture, "README.adoc", "= Other\n");
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).projectPath("engine").build());

            assertTrue(trees.base().snapshot().modules().isEmpty(),
                    "A project absent at the base should have no module");
        }
    }

    private static Set<String> moduleIds(CrawledTree tree) {
        var ids = new TreeSet<String>();
        tree.snapshot().modules().forEach(module -> ids.add(module.moduleId()));
        return ids;
    }

    @Nested
    @DisplayName("Edges and diagnostics")
    class EdgesAndDiagnostics {

        @Test
        @DisplayName("marks a Maven module edges_partial and an npm module not")
        void marksMavenModulesPartial() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            assertAll(
                    () -> assertEquals(Set.of("reactor", "core"), trees.base().edgesPartial(),
                            "The Maven modules of the base are partial"),
                    () -> assertEquals(Set.of("reactor", "core"), trees.head().edgesPartial(),
                            "The Maven modules of the head are partial"));
        }

        @Test
        @DisplayName("takes the npm edges from the edge source and drops an edge to no module")
        void takesNpmEdgesFromTheSource() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture)));
            var source = edges(Edges.of(List.of(new ModuleEdge("ui", "lib"), new ModuleEdge("ui", "ghost"),
                    new ModuleEdge("lib", "lib"), new ModuleEdge("ui", "lib"))));

            var trees = crawled(request(git).edgeSource(source).build());

            assertAll(
                    () -> assertEquals(List.of(new ModuleEdge("ui", "lib")), trees.base().edges(),
                            "The base should hold the one npm edge"),
                    () -> assertEquals(List.of(new ModuleEdge("ui", "lib")), trees.head().edges(),
                            "The head should hold the one npm edge"),
                    () -> assertNull(trees.head().edgeFailure(), "A derived read has no failure"));
        }

        @Test
        @DisplayName("marks every module edges_partial when the edge source fails")
        void marksEveryModulePartialOnAFailedSource() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture)));
            var reason = Generators.letterStrings(5, 20).next();

            var trees = crawled(request(git).edgeSource(edges(Edges.failed(reason))).build());

            assertAll(
                    () -> assertEquals(Set.of("reactor", "core", "ui", "lib"), trees.head().edgesPartial(),
                            "Every module should be partial"),
                    () -> assertTrue(trees.head().edges().isEmpty(), "A failed source gives no edge"),
                    () -> assertEquals(reason, trees.head().edgeFailure(), "The failure should be named"));
        }

        @Test
        @DisplayName("names a descriptor unparsable at the base and keeps its module")
        void namesADescriptorUnparsableAtTheBase() throws Exception {
            polyglot(baseFixture);
            DiscoveryFixtures.file(baseFixture, "core/pom.xml", BROKEN_POM);
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            var failed = trees.base().failedDescriptors();
            assertAll(
                    () -> assertEquals(List.of("core/pom.xml"),
                            failed.stream().map(DiscoveryDiagnostic::path).distinct().toList(),
                            "The broken descriptor should be named"),
                    () -> assertFalse(failed.getFirst().message().isBlank(),
                            "The diagnostic should carry its message"),
                    () -> assertTrue(moduleIds(trees.base()).contains("core"),
                            "The module of a broken descriptor stays"),
                    () -> assertTrue(trees.head().failedDescriptors().isEmpty(),
                            "The intact head names no descriptor"));
        }

        @Test
        @DisplayName("names a descriptor unparsable in the worktree")
        void namesADescriptorUnparsableAtTheHead() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            DiscoveryFixtures.file(worktree, "core/pom.xml", BROKEN_POM);
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            assertAll(
                    () -> assertEquals(List.of("core/pom.xml"), trees.head().failedDescriptors().stream()
                                    .map(DiscoveryDiagnostic::path).distinct().toList(),
                            "The broken head descriptor should be named"),
                    () -> assertTrue(trees.base().failedDescriptors().isEmpty(),
                            "The intact base names no descriptor"));
        }

        @Test
        @DisplayName("does not name the note of a descriptor that is no module")
        void ignoresTheNoteOfANonModuleDescriptor() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            DiscoveryFixtures.file(worktree, "core/target/classes/pom.xml", BROKEN_POM);
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            assertAll(
                    () -> assertFalse(trees.head().snapshot().diagnostics().isEmpty(),
                            "The crawl should note the excluded descriptor"),
                    () -> assertTrue(trees.head().failedDescriptors().isEmpty(),
                            "An excluded descriptor is no failed module"));
        }

        @Test
        @DisplayName("does not name an excluded descriptor whose directory holds a module of another build system")
        void ignoresAnExcludedDescriptorBesideAModule() throws Exception {
            for (var root : List.of(baseFixture, worktree)) {
                polyglot(root);
                DiscoveryFixtures.file(root, "package.json", "{ \"name\": \"root\" }");
                DiscoveryFixtures.file(root, "core/package.json", "{ \"name\": \"tooling\" }");
            }
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            assertAll(
                    () -> assertTrue(trees.head().snapshot().diagnostics().stream()
                                    .anyMatch(diagnostic -> "core/package.json".equals(diagnostic.path())
                                            && diagnostic.kind() == DiscoveryDiagnostic.Kind.NO_MODULE),
                            "The excluded descriptor is noted as no module"),
                    () -> assertTrue(trees.head().failedDescriptors().isEmpty(),
                            "A note of no module is no failed descriptor"),
                    () -> assertTrue(trees.base().failedDescriptors().isEmpty(),
                            "The base names no failed descriptor either"),
                    () -> assertTrue(moduleIds(trees.head()).contains("core"), "The Maven module stays a module"));
        }

        @Test
        @DisplayName("still names a descriptor that does not parse beside the excluded one")
        void namesTheUnparsableDescriptorBesideAnExcludedOne() throws Exception {
            for (var root : List.of(baseFixture, worktree)) {
                polyglot(root);
                DiscoveryFixtures.file(root, "package.json", "{ \"name\": \"root\" }");
                DiscoveryFixtures.file(root, "core/package.json", "{ \"name\": \"tooling\" }");
            }
            DiscoveryFixtures.file(worktree, "core/pom.xml", BROKEN_POM);
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            assertEquals(List.of("core/pom.xml"), trees.head().failedDescriptors().stream()
                    .map(DiscoveryDiagnostic::path).distinct().toList(), "Only the unparsable descriptor is named");
        }

        @Test
        @DisplayName("marks a documentation and a plugin-bundle module edges_partial for a source that covers neither")
        void marksUncoveredBuildSystemsPartial() throws Exception {
            for (var root : List.of(baseFixture, worktree)) {
                crossReferenced(root);
            }
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            assertAll(
                    () -> assertEquals(Set.of("documentation", "bundle"), trees.head().edgesPartial(),
                            "The uncovered modules of the head are partial"),
                    () -> assertEquals(Set.of("documentation", "bundle"), trees.base().edgesPartial(),
                            "The uncovered modules of the base are partial"));
        }

        @Test
        @DisplayName("takes the cross-reference edges of a source that covers documentation and plugin bundles")
        void takesTheEdgesOfACoveringSource() throws Exception {
            for (var root : List.of(baseFixture, worktree)) {
                crossReferenced(root);
            }
            var git = serving(Result.of(treeOf(baseFixture)));
            var source = edges(Edges.of(List.of(new ModuleEdge("documentation", "bundle")),
                    Set.of("npm", "pyproject", "documentation", "marshall-plugin")));

            var trees = crawled(request(git).edgeSource(source).build());

            assertAll(
                    () -> assertTrue(trees.head().edgesPartial().isEmpty(), "A covered module is not partial"),
                    () -> assertEquals(List.of(new ModuleEdge("documentation", "bundle")), trees.head().edges(),
                            "The cross-reference edge is taken"));
        }

        @Test
        @DisplayName("carries the submodules and symbolic links the base tree names and does not read")
        void carriesTheEntriesTheBaseDoesNotRead() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture, List.of("vendor/lib", "link"))));

            var trees = crawled(request(git).build());

            assertAll(
                    () -> assertEquals(List.of("link", "vendor/lib"), trees.base().entriesNotRead(),
                            "The base names its unread entries in order"),
                    () -> assertTrue(trees.head().entriesNotRead().isEmpty(),
                            "The worktree crawl reads the disk and names none"));
        }

        @Test
        @DisplayName("names the directory of a descriptor that is a symbolic link as unread (fixture paths)")
        void namesTheDirectoryOfAnUnreadDescriptor() throws Exception {
            polyglot(baseFixture);
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture, List.of("a/package.json", "docs/link"))));

            var trees = crawled(request(git).build());

            assertEquals(List.of("a", "a/package.json", "docs/link"), trees.base().entriesNotRead(),
                    "The module directory of the link is unread");
        }

        @Test
        @DisplayName("names the unread entries of a nested project relative to its root (fixture paths)")
        void rebasesTheUnreadEntriesToTheProject() throws Exception {
            polyglot(baseFixture.resolve("sub"));
            polyglot(worktree.resolve("sub"));
            var git = serving(Result.of(treeOf(baseFixture, List.of("sub/vendor", "other/link", "subx"))));

            var trees = crawled(request(git).projectRoot(worktree.resolve("sub")).projectPath("sub").build());

            assertEquals(List.of("vendor"), trees.base().entriesNotRead(),
                    "Only the entries below the project are named, relative to it");
        }

        @Test
        @DisplayName("names the project root when the project itself lies below an unread entry (fixture paths)")
        void namesTheRootBelowAnUnreadEntry() throws Exception {
            polyglot(worktree.resolve("ext/sub"));
            var git = serving(Result.of(treeOf(baseFixture, List.of("ext"))));

            var trees = crawled(request(git).projectRoot(worktree.resolve("ext/sub")).projectPath("ext/sub").build());

            assertEquals(List.of("."), trees.base().entriesNotRead(),
                    "A project below a submodule is unread as a whole");
        }
    }

    private static void crossReferenced(Path root) throws IOException {
        DiscoveryFixtures.file(root, "doc/guide.adoc", "the guide\n");
        DiscoveryFixtures.file(root, "marketplace/.claude-plugin/marketplace.json", """
                { "name": "plan-marshall", "plugins": [ { "name": "bundle", "source": "./bundles/b" } ] }
                """);
        DiscoveryFixtures.file(root, "marketplace/bundles/b/.claude-plugin/plugin.json", """
                { "name": "bundle", "description": "the bundle" }
                """);
    }

    @Nested
    @DisplayName("An unreadable side")
    class UnreadableSide {

        @Test
        @DisplayName("answers the base as unreadable when the tree read fails")
        void answersAFailedTreeRead() throws Exception {
            polyglot(worktree);
            var reason = Generators.letterStrings(5, 20).next();
            var git = serving(Result.failed(reason));

            var outcome = ModuleCrawl.crawl(request(git).build());

            assertEquals(new Unreadable(ModuleCrawl.BASE_SIDE, reason), outcome,
                    "A failed tree read is an unreadable base");
        }

        @Test
        @DisplayName("answers the base as unreadable when a descriptor blob cannot be read")
        void answersAFailedBlobRead() throws Exception {
            polyglot(worktree);
            RevisionTree tree = createMock(RevisionTree.class);
            expect(tree.paths()).andReturn(List.of("pom.xml")).anyTimes();
            expect(tree.entriesNotRead()).andReturn(List.of()).anyTimes();
            expect(tree.content("pom.xml", ModuleCrawl.CONTENT_LIMIT)).andReturn(Result.failed("no such object"));
            replay(tree);
            var git = serving(Result.of(tree));

            var outcome = ModuleCrawl.crawl(request(git).build());

            assertEquals(new Unreadable(ModuleCrawl.BASE_SIDE, "pom.xml: no such object"), outcome,
                    "A failed blob read is an unreadable base");
        }

        @ParameterizedTest
        @ValueSource(strings = {"../escape/pom.xml", "/absolute/pom.xml", "core/../../pom.xml", "", "core//pom.xml",
                ".git/config", "a\\b/pom.xml"})
        @DisplayName("refuses a tree path that is no plain repository-relative path (the paths are the contract)")
        void refusesAPathOutsideTheRepository(String path) throws Exception {
            polyglot(worktree);
            RevisionTree tree = createMock(RevisionTree.class);
            expect(tree.paths()).andReturn(List.of(path)).anyTimes();
            expect(tree.entriesNotRead()).andReturn(List.of()).anyTimes();
            replay(tree);
            var git = serving(Result.of(tree));

            var outcome = ModuleCrawl.crawl(request(git).build());

            assertAll(
                    () -> assertInstanceOf(Unreadable.class, outcome, "An escaping path is an unreadable base"),
                    () -> assertEquals(List.of(), filesOf(temp.resolve("scratch")),
                            "No file should be written for the path"),
                    () -> assertFalse(Files.exists(temp.resolve("escape")), "Nothing is written outside"));
        }

        @Test
        @DisplayName("answers the head as unreadable when the project root is outside the workspace roots")
        void answersARefusedHead() throws Exception {
            polyglot(baseFixture);
            var elsewhere = DiscoveryFixtures.directory(temp, "elsewhere");
            var git = serving(Result.of(treeOf(baseFixture)));

            var outcome = ModuleCrawl.crawl(request(git).projectRoot(elsewhere).build());

            assertAll(
                    () -> assertInstanceOf(Unreadable.class, outcome, "A refused root is an unreadable head"),
                    () -> assertEquals(ModuleCrawl.HEAD_SIDE, ((Unreadable) outcome).side(),
                            "The unreadable side should be the head"));
        }
    }

    @Nested
    @DisplayName("The scratch directory")
    class ScratchDirectory {

        private WorktreeGitRead untouched() {
            WorktreeGitRead git = createStrictMock(WorktreeGitRead.class);
            replay(git);
            return git;
        }

        @Test
        @DisplayName("is refused inside the worktree before the port is called")
        void isRefusedInsideTheWorktree() throws Exception {
            var inside = DiscoveryFixtures.directory(worktree, "scratch");
            var git = untouched();
            var request = request(git).scratchDirectory(inside).build();

            assertThrows(IllegalArgumentException.class, () -> ModuleCrawl.crawl(request),
                    "A scratch directory in the worktree is refused");
            verify(git);
        }

        @Test
        @DisplayName("is refused in the worktree beside a nested project and in a live worktree")
        void isRefusedBesideANestedProject() throws Exception {
            var project = DiscoveryFixtures.directory(worktree, "engine");
            var beside = DiscoveryFixtures.directory(worktree, "scratch");
            var linked = DiscoveryFixtures.directory(temp, "linked");
            var inLinked = DiscoveryFixtures.directory(linked, "scratch");
            var git = untouched();
            var nested = request(git).projectRoot(project).scratchDirectory(beside).build();
            var relative = request(git).projectRoot(Path.of("engine"))
                    .scratchDirectory(DiscoveryFixtures.directory(project, "scratch")).build();
            var live = request(git).roots(new WorkspaceRoots(worktree, Set.of(linked))).scratchDirectory(inLinked)
                    .build();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> ModuleCrawl.crawl(nested),
                            "A scratch directory beside the project is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> ModuleCrawl.crawl(relative),
                            "A scratch directory in a relative project is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> ModuleCrawl.crawl(live),
                            "A scratch directory in a live worktree is refused"));
            verify(git);
        }

        @Test
        @DisplayName("is refused when it contains the worktree")
        void isRefusedAroundTheWorktree() {
            var git = untouched();
            var request = request(git).scratchDirectory(temp).build();

            assertThrows(IllegalArgumentException.class, () -> ModuleCrawl.crawl(request),
                    "A scratch directory around the worktree is refused");
        }

        @Test
        @DisplayName("is refused when it is not empty")
        void isRefusedWhenNotEmpty() throws Exception {
            DiscoveryFixtures.file(scratch, "left-over.txt", "x");
            var git = untouched();
            var request = request(git).build();

            assertThrows(IllegalArgumentException.class, () -> ModuleCrawl.crawl(request),
                    "A scratch directory with content is refused");
        }

        @Test
        @DisplayName("is refused when it is no directory")
        void isRefusedWhenMissing() {
            var git = untouched();
            var request = request(git).scratchDirectory(temp.resolve("missing")).build();

            assertThrows(IllegalArgumentException.class, () -> ModuleCrawl.crawl(request),
                    "A missing scratch directory is refused");
        }
    }

    @Nested
    @DisplayName("The paths the crawl trusts")
    class TrustedPaths {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"../outside", "/absolute", "sub/", "sub/../other", ".git", "a\\b"})
        @DisplayName("refuses a project path that is no plain relative path before the port is called (path forms)")
        void refusesAProjectPath(String projectPath) {
            WorktreeGitRead git = createStrictMock(WorktreeGitRead.class);
            replay(git);

            var outcome = ModuleCrawl.crawl(request(git).projectPath(projectPath).build());

            assertEquals(new Unreadable(ModuleCrawl.BASE_SIDE, "the project path is refused: " + projectPath),
                    outcome, "The project path should be refused");
            verify(git);
        }

        @Test
        @DisplayName("takes no more of a blob than the size the live crawl refuses plus one byte")
        void takesNoMoreThanTheLimit() throws Exception {
            polyglot(worktree);
            var asked = new ArrayList<Integer>();
            RevisionTree tree = createMock(RevisionTree.class);
            expect(tree.paths()).andReturn(List.of("pom.xml")).anyTimes();
            expect(tree.entriesNotRead()).andReturn(List.of()).anyTimes();
            expect(tree.content(anyString(), anyInt())).andAnswer(() -> {
                asked.add(getCurrentArgument(1));
                return Result.of(new byte[ModuleCrawl.CONTENT_LIMIT + 7]);
            });
            replay(tree);
            var git = serving(Result.of(tree));

            crawled(request(git).build());

            assertAll(
                    () -> assertEquals(List.of(ModuleCrawl.CONTENT_LIMIT), asked,
                            "The port should be asked for the limit"),
                    () -> assertEquals(ModuleCrawl.CONTENT_LIMIT, Files.size(scratch.resolve("pom.xml")),
                            "A longer answer is cut at the limit"));
        }

        @Test
        @DisplayName("names a marketplace manifest unparsable at the base (the manifest path is the contract)")
        void namesAnUnparsableMarketplaceManifest() throws Exception {
            polyglot(baseFixture);
            DiscoveryFixtures.file(baseFixture, "marketplace/.claude-plugin/marketplace.json", "{ broken");
            polyglot(worktree);
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            assertEquals(List.of("marketplace/.claude-plugin/marketplace.json"),
                    trees.base().failedDescriptors().stream().map(DiscoveryDiagnostic::path).distinct().toList(),
                    "The broken manifest should be named");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"pom.xml", "sub/package.json", "ui/tsconfig.json", "doc/guide.adoc", "README.md",
                "plugin/.claude-plugin/plugin.json"})
        @DisplayName("reads the content of a descriptor, a tsconfig, a document and a plugin manifest (fixture paths)")
        void readsTheContentTheCrawlReads(String path) {
            assertTrue(ModuleCrawl.readsContent(path), "The crawl reads the content of this file");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"src/data.json", "core/src/main/java/A.java", "notes.txt"})
        @DisplayName("writes every other file empty (fixture paths)")
        void readsNoOtherContent(String path) {
            assertFalse(ModuleCrawl.readsContent(path), "The crawl reads no content of this file");
        }

        @Test
        @DisplayName("marks a Gradle subproject edges_partial on both sides")
        void marksGradleModulesPartial() throws Exception {
            for (var root : List.of(baseFixture, worktree)) {
                DiscoveryFixtures.file(root, "settings.gradle.kts", "include(\"app\")\n");
                DiscoveryFixtures.file(root, "app/src/Main.kt", "fun main() {}");
            }
            var git = serving(Result.of(treeOf(baseFixture)));

            var trees = crawled(request(git).build());

            assertAll(
                    () -> assertTrue(trees.base().edgesPartial().contains("app"),
                            "The Gradle module of the base is partial"),
                    () -> assertTrue(trees.head().edgesPartial().contains("app"),
                            "The Gradle module of the head is partial"));
        }
    }

    @Nested
    @DisplayName("The values")
    class Values {

        @Test
        @DisplayName("order edges by their source and then their target")
        void orderEdges() {
            var sorted = new TreeSet<>(List.of(new ModuleEdge("b", "a"), new ModuleEdge("a", "c"),
                    new ModuleEdge("a", "b")));

            assertEquals(List.of(new ModuleEdge("a", "b"), new ModuleEdge("a", "c"), new ModuleEdge("b", "a")),
                    List.copyOf(sorted), "Edges should order by source, then target");
        }

        @Test
        @DisplayName("refuse an edge without a module and a failed read with edges")
        void refuseBrokenValues() {
            var edge = List.of(new ModuleEdge("a", "b"));
            Set<String> none = Set.of();
            var npm = Set.of("npm");
            List<ModuleEdge> noEdge = List.of();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new ModuleEdge(" ", "b"),
                            "A blank source module is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new ModuleEdge("a", ""),
                            "An empty target module is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Edges(edge, "failed", none),
                            "A failed read with edges is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Edges(noEdge, "failed", npm),
                            "A failed read with build systems is refused"),
                    () -> assertEquals(ModuleEdgeSource.DESCRIPTOR_BUILD_SYSTEMS, Edges.of(edge).buildSystems(),
                            "A plain answer covers npm and pyproject"),
                    () -> assertTrue(Edges.of(edge).readable(), "A derived read should be readable"),
                    () -> assertFalse(Edges.failed("x").readable(), "A failed read is not readable"));
        }

        @Test
        @DisplayName("default an absent project path to the repository root")
        void defaultTheProjectPath() {
            WorktreeGitRead git = createMock(WorktreeGitRead.class);

            assertEquals("", request(git).build().projectPath(), "An absent project path is the root");
        }
    }
}
