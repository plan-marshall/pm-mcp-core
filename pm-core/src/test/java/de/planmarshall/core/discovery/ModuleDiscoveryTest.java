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

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.build.IgnoredPathSource;
import de.planmarshall.core.store.ConfinementOutcome;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The live crawl discovers the modules of a fixture repository of each build system, reports a malformed descriptor for
 * its module without aborting the rest, honours the live tree over a snapshot, keys the snapshot by the live descriptor
 * tree hash, starts no child process and refuses a path outside the project root through the confinement check (Domain
 * Extensions § Live Crawl, Snapshot as Cache). The fixture trees are the contract.
 */
@DisplayName("Module discovery crawl")
class ModuleDiscoveryTest {

    private static IgnoredPathSource emptySource() {
        IgnoredPathSource source = createMock(IgnoredPathSource.class);
        try {
            expect(source.ignoredPaths()).andReturn(List.of());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(source);
        return source;
    }

    private static ModuleDiscoverySnapshot discover(Path root) {
        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, emptySource());
        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "An enrolled root is discovered");
        return ((DiscoveryOutcome.Discovered) outcome).snapshot();
    }

    @Test
    @DisplayName("derives a module id from a declared name")
    void derivesModuleIdFromName() {
        assertAll(
                () -> assertEquals("scope-app", ModuleDiscovery.moduleId("@scope/app"),
                        "the scope and slash become hyphens"),
                () -> assertEquals("module-", ModuleDiscovery.moduleId(""),
                        "an empty name becomes the module id prefix"),
                () -> assertEquals("a".repeat(57), ModuleDiscovery.moduleId("a".repeat(60)),
                        "a long name is truncated to 57 characters"));
    }

    @Test
    @DisplayName("derives the root module id and its collision suffix")
    void derivesRootModuleId() {
        assertAll(
                () -> assertEquals("app", ModuleDiscovery.rootModuleId("app", Set.of("app")),
                        "the root keeps its sanitized name without collision"),
                () -> assertEquals("dup-x-078d078d-6c86edd0",
                        ModuleDiscovery.rootModuleId("dup-x-078d078d",
                                Set.of("dup-x", "dup-x-078d078d", "dup-x-078d078d-6c86edd0")),
                        "a collided root receives the suffix discovery assigns"),
                () -> assertEquals("module-", ModuleDiscovery.rootModuleId("", Set.of()),
                        "an empty name derives the module id prefix"));
    }

    @Test
    @DisplayName("the root module id agrees with discovery for colliding names")
    void rootModuleIdAgreesWithDiscovery(@TempDir Path outer) throws Exception {
        var first = Files.createDirectories(outer.resolve("first"));
        DiscoveryFixtures.file(first, "package.json",
                "{ \"name\": \"dup-x-078d078d\", \"workspaces\": [\"packages/*\"] }");
        DiscoveryFixtures.file(first, "packages/x/package.json", "{ \"name\": \"@dup/x\" }");
        DiscoveryFixtures.file(first, "packages/y/package.json", "{ \"name\": \"dup-x\" }");
        var second = Files.createDirectories(outer.resolve("second"));
        DiscoveryFixtures.file(second, "package.json", "{ \"name\": \"app\", \"workspaces\": [\"packages/*\"] }");
        DiscoveryFixtures.file(second, "packages/x/package.json", "{ \"name\": \"app-6c86edd0\" }");
        var firstModules = discover(first).modules().stream().map(module -> module.moduleId())
                .collect(Collectors.toSet());
        var secondModules = discover(second).modules().stream().map(module -> module.moduleId())
                .collect(Collectors.toSet());

        assertAll(
                () -> assertEquals("dup-x-078d078d-6c86edd0",
                        ModuleDiscovery.rootModuleId("dup-x-078d078d", firstModules),
                        "the first root id matches discovery's suffixed root"),
                () -> assertEquals("app", ModuleDiscovery.rootModuleId("app", secondModules),
                        "the second root id keeps its base without collision"));
    }

    private static String mavenPom(String artifactId, String packaging) {
        return """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>%s</artifactId>
                  <version>0.1.0</version>
                  <packaging>%s</packaging>
                </project>
                """.formatted(artifactId, packaging);
    }

    private static String reactor(String... modules) {
        var declared = new StringBuilder();
        for (var module : modules) {
            declared.append("<module>").append(module).append("</module>");
        }
        return """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>reactor</artifactId>
                  <packaging>pom</packaging>
                  <modules>%s</modules>
                </project>
                """.formatted(declared);
    }

    @Nested
    @DisplayName("of each build system")
    class PerBuildSystem {
        @Test
        @DisplayName("discovers a Maven reactor and its module packaging")
        void discoversMaven(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", """
                    <project>
                      <groupId>de.planmarshall</groupId>
                      <artifactId>reactor</artifactId>
                      <packaging>pom</packaging>
                      <modules><module>one</module></modules>
                    </project>
                    """);
            DiscoveryFixtures.file(root, "one/pom.xml", mavenPom("one", "jar"));

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("reactor").isPresent(), "The reactor module is discovered"),
                    () -> assertEquals("pom", snapshot.module("reactor").orElseThrow().packaging(),
                            "The reactor carries its packaging"),
                    () -> assertTrue(snapshot.module("one").orElseThrow().hasBuildSystem("maven"),
                            "The module is attributed the maven build system"),
                    () -> assertEquals("jar", snapshot.module("one").orElseThrow().packaging(),
                            "The module carries its packaging"));
        }

        @Test
        @DisplayName("discovers the Gradle included subprojects")
        void discoversGradle(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "settings.gradle.kts", "include(\"app\", \"lib\")\n");
            DiscoveryFixtures.directory(root, "app");
            DiscoveryFixtures.directory(root, "lib");

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("app").isPresent(), "The app subproject is discovered"),
                    () -> assertTrue(snapshot.module("app").orElseThrow().hasBuildSystem("gradle"),
                            "The app subproject is attributed gradle"),
                    () -> assertTrue(snapshot.module("lib").isPresent(), "The lib subproject is discovered"));
        }

        @Test
        @DisplayName("discovers npm workspace members")
        void discoversNpm(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "package.json", """
                    { "name": "fixture", "workspaces": ["packages/*"] }
                    """);
            DiscoveryFixtures.file(root, "packages/a/package.json", "{ \"name\": \"pkg-a\" }");
            DiscoveryFixtures.file(root, "packages/b/package.json", "{ \"name\": \"pkg-b\" }");

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("fixture").isPresent(), "The npm root is discovered"),
                    () -> assertTrue(snapshot.module("pkg-a").isPresent(), "The first workspace is discovered"),
                    () -> assertTrue(snapshot.module("pkg-b").isPresent(), "The second workspace is discovered"));
        }

        @Test
        @DisplayName("discovers a pyproject module")
        void discoversPyproject(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pyproject.toml", """
                    [project]
                    name = "fixture"
                    dependencies = ["requests"]
                    """);

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("fixture").isPresent(), "The pyproject module is discovered"),
                    () -> assertTrue(snapshot.module("fixture").orElseThrow().hasBuildSystem("pyproject"),
                            "The module is attributed pyproject"),
                    () -> assertTrue(snapshot.module("fixture").orElseThrow()
                                    .declaresDependencyContaining("requests"),
                            "The declared dependency is a module fact"));
        }

        @Test
        @DisplayName("discovers the documentation module files module-relative")
        void discoversDocumentationFilesModuleRelative(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "doc/guide.adoc", "link:reference.adoc[the reference]\n");
            DiscoveryFixtures.file(root, "doc/reference.adoc", "the reference\n");

            var documentation = discover(root).module("documentation").orElseThrow();

            assertTrue(documentation.files().contains("reference.adoc"),
                    "The reference is stored relative to the module");
        }

        @Test
        @DisplayName("keeps only references under the documentation root")
        void keepsOnlyReferencesUnderTheRoot(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "README.adoc", "the readme\n");
            DiscoveryFixtures.file(root, "doc/guide.adoc", "see link:../README.adoc[the readme]\n");

            var documentation = discover(root).module("documentation").orElseThrow();

            assertFalse(documentation.files().contains("README.adoc"),
                    "A reference outside the doc root is dropped");
        }

        @Test
        @DisplayName("records a npm test directory as the test-directory fact")
        void recordsNpmTestDirectory(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "package.json", "{ \"name\": \"fixture\" }");
            DiscoveryFixtures.directory(root, "test");

            var module = discover(root).module("fixture").orElseThrow();

            assertTrue(module.testDirectoryPresent(), "The test directory is a module fact");
        }

        @Test
        @DisplayName("sanitizes a scoped npm name into a module id")
        void sanitizesScopedName(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "package.json", "{ \"name\": \"@scope/pkg\" }");

            var module = discover(root).module("scope-pkg").orElseThrow();

            assertTrue(module.hasBuildSystem("npm"), "The sanitized npm module is discovered");
        }

        @Test
        @DisplayName("discovers the documentation and marshall-plugin modules")
        void discoversDocumentationAndPlugin(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "doc/guide.adoc", "the guide\n");
            DiscoveryFixtures.file(root, "marketplace/.claude-plugin/marketplace.json", """
                    { "name": "plan-marshall", "plugins": [ { "name": "bundle", "source": "./bundles/b" } ] }
                    """);
            DiscoveryFixtures.directory(root, "marketplace/bundles/b");

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("documentation").orElseThrow()
                            .hasBuildSystem("documentation"), "The documentation module is discovered"),
                    () -> assertTrue(snapshot.module("bundle").orElseThrow()
                            .hasBuildSystem("marshall-plugin"), "The plugin bundle is discovered"));
        }
    }

    @Nested
    @DisplayName("invariants")
    class Invariants {

        @Test
        @DisplayName("reports a malformed descriptor and discovers the rest")
        void reportsMalformedAndContinues(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor("one", "two"));
            DiscoveryFixtures.file(root, "one/pom.xml", "<project><artifactId>one</artifactId>");
            DiscoveryFixtures.file(root, "two/pom.xml", mavenPom("two", "jar"));

            var snapshot = discover(root);

            assertAll(
                    () -> assertEquals(1, snapshot.diagnostics().size(), "One descriptor is reported"),
                    () -> assertTrue(snapshot.diagnostics().getFirst().path().endsWith("one/pom.xml"),
                            "The diagnostic names the malformed descriptor"),
                    () -> assertTrue(snapshot.module("two").isPresent(), "The healthy module is discovered"),
                    () -> assertTrue(snapshot.module("one").isPresent(), "The malformed module is still named"));
        }

        @Test
        @DisplayName("a malformed readable descriptor still carries its hash")
        void malformedReadableDescriptorCarriesItsHash(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor("one"));
            DiscoveryFixtures.file(root, "one/pom.xml", "<project><artifactId>one</artifactId>");

            var module = discover(root).module("one").orElseThrow();

            assertNotEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                    module.descriptorHash(), "The malformed descriptor's hash is carried");
        }

        @Test
        @DisplayName("reports a module entry that resolves to the filesystem root by what it names, and continues")
        void reportsAHostileModuleEntryAndContinues(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor("/", "/..", "one"));
            DiscoveryFixtures.file(root, "one/pom.xml", mavenPom("one", "jar"));
            DiscoveryFixtures.file(root, "npm/second/package.json", "{ \"name\": \"second\" }");

            var snapshot = discover(root);

            assertAll("A hostile module entry is a diagnostic",
                    () -> assertEquals(List.of(
                                    "<modules> names '/', which resolves to the filesystem root, not a module",
                                    "<modules> names '/..', which resolves to the filesystem root, not a module"),
                            snapshot.diagnostics().stream().map(DiscoveryDiagnostic::message).toList(),
                            "Each hostile entry is named with its reason"),
                    () -> assertTrue(snapshot.diagnostics().stream()
                                    .allMatch(diagnostic -> "pom.xml".equals(diagnostic.path())),
                            "The reactor descriptor is reported"),
                    () -> assertTrue(snapshot.module("reactor").isPresent(),
                            "The reactor itself is still discovered"),
                    () -> assertTrue(snapshot.module("one").isPresent(),
                            "The healthy module of the same reactor is discovered"),
                    () -> assertTrue(snapshot.module("second").isPresent(),
                            "The crawl discovers its other modules"));
        }

        @Test
        @DisplayName("yields an ordinary module entry as the matched control")
        void yieldsAnOrdinaryModuleEntry(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor("one"));
            DiscoveryFixtures.file(root, "one/pom.xml", mavenPom("one", "jar"));

            var snapshot = discover(root);

            assertAll("An ordinary module entry yields its module",
                    () -> assertTrue(snapshot.module("one").isPresent(),
                            "The named module is discovered"),
                    () -> assertTrue(snapshot.diagnostics().isEmpty(),
                            "An ordinary entry yields no diagnostic"));
        }

        @Test
        @DisplayName("discovers a descriptor added after the first crawl")
        void discoversAnUncommittedDescriptor(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", mavenPom("reactor", "pom"));
            var before = discover(root);
            DiscoveryFixtures.file(root, "frontend/package.json", "{ \"name\": \"later\" }");

            var after = discover(root);

            assertAll(
                    () -> assertFalse(before.module("later").isPresent(),
                            "The first crawl does not see the later module"),
                    () -> assertTrue(after.module("later").isPresent(),
                            "The live crawl discovers the later module"));
        }

        @Test
        @DisplayName("changes the tree hash with the live descriptor content")
        void hashCoversLiveContent(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", mavenPom("reactor", "pom"));
            var before = discover(root);
            DiscoveryFixtures.file(root, "pom.xml", mavenPom("reactor", "war"));
            var after = discover(root);

            assertNotEquals(before.descriptorTreeHash(), after.descriptorTreeHash(),
                    "The tree hash changes with the live content");
        }

        @Test
        @DisplayName("merges the build systems of one module path")
        void mergesBuildSystems(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "dual/pom.xml", mavenPom("dual", "jar"));
            DiscoveryFixtures.file(root, "dual/package.json", "{ \"name\": \"dual\" }");

            var snapshot = discover(root);

            var dual = snapshot.module("dual").orElseThrow();
            assertAll(
                    () -> assertTrue(dual.hasBuildSystem("maven"), "The module is attributed maven"),
                    () -> assertTrue(dual.hasBuildSystem("npm"), "The module is attributed npm"));
        }

        @Test
        @DisplayName("refuses a path outside the project root")
        void refusesAPathOutsideTheRoot(@TempDir Path enrolled, @TempDir Path outside) {
            var outcome = ModuleDiscovery.discover(new WorkspaceRoots(enrolled, Set.of()), outside, emptySource());

            var refused = assertInstanceOf(DiscoveryOutcome.Refused.class, outcome,
                    "A path outside the root is refused");
            assertAll(
                    () -> assertEquals("path_traversal_rejected", refused.code(),
                            "The refusal carries the confinement outcome code"),
                    () -> assertEquals(ConfinementOutcome.Reason.OUTSIDE_WORKSPACE, refused.refusal().reason(),
                            "The refusal names the outside-workspace reason"));
        }

        @Test
        @DisplayName("reports a malformed npm member and discovers the rest")
        void reportsMalformedNpmMember(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "package.json", "{ \"name\": \"fixture\", \"workspaces\": [\"packages/*\"] }");
            DiscoveryFixtures.file(root, "packages/a/package.json", "{ \"name\": ");
            DiscoveryFixtures.file(root, "packages/b/package.json", "{ \"name\": \"pkg-b\" }");

            var snapshot = discover(root);

            assertAll(
                    () -> assertEquals(1, snapshot.diagnostics().size(), "One npm descriptor is reported"),
                    () -> assertTrue(snapshot.diagnostics().getFirst().path().endsWith("packages/a/package.json"),
                            "The diagnostic names the malformed member"),
                    () -> assertTrue(snapshot.module("pkg-b").isPresent(), "The healthy member is discovered"));
        }

        @Test
        @DisplayName("reports a malformed marketplace manifest and continues")
        void reportsMalformedMarketplace(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", mavenPom("reactor", "pom"));
            DiscoveryFixtures.file(root, "marketplace/.claude-plugin/marketplace.json", "{");

            var snapshot = discover(root);

            assertAll(
                    () -> assertEquals(1, snapshot.diagnostics().size(), "The manifest is reported as a diagnostic"),
                    () -> assertTrue(snapshot.module("reactor").isPresent(), "The rest of the crawl continues"));
        }

        @Test
        @DisplayName("tolerates a directory where a bundle manifest is expected")
        void toleratesDirectoryManifest(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "marketplace/.claude-plugin/marketplace.json", """
                    { "name": "plan-marshall", "plugins": [ { "name": "bundle", "source": "./bundles/b" } ] }
                    """);
            DiscoveryFixtures.directory(root, "marketplace/bundles/b/.claude-plugin/plugin.json");

            var snapshot = discover(root);

            assertTrue(snapshot.module("bundle").isPresent(),
                    "A directory where a manifest is expected does not abort");
        }

        @Test
        @DisplayName("keeps two colliding module ids distinct")
        void keepsCollidingIdsDistinct(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "package.json",
                    "{ \"name\": \"root\", \"workspaces\": [\"packages/*\"] }");
            DiscoveryFixtures.file(root, "packages/x/package.json", "{ \"name\": \"@scope/pkg\" }");
            DiscoveryFixtures.file(root, "packages/y/package.json", "{ \"name\": \"@scope/pkg\" }");

            var modules = discover(root).modules().stream().map(module -> module.moduleId()).toList();

            assertAll(
                    () -> assertEquals(3, modules.size(), "Both colliding modules are discovered"),
                    () -> assertEquals(3, modules.stream().distinct().count(), "The module ids are distinct"));
        }

        @Test
        @DisplayName("keeps long colliding ids within the schema limit")
        void keepsLongCollidingIdsWithinLimit(@TempDir Path root) throws Exception {
            var name = "a".repeat(57);
            DiscoveryFixtures.file(root, "package.json",
                    "{ \"name\": \"root\", \"workspaces\": [\"packages/*\"] }");
            DiscoveryFixtures.file(root, "packages/x/package.json", "{ \"name\": \"" + name + "\" }");
            DiscoveryFixtures.file(root, "packages/y/package.json", "{ \"name\": \"" + name + "\" }");

            var modules = discover(root).modules();

            assertAll(
                    () -> assertEquals(3, modules.size(), "Both long-named modules are discovered"),
                    () -> assertEquals(3, modules.stream().map(module -> module.moduleId()).distinct().count(),
                            "The long module ids are distinct"),
                    () -> assertTrue(modules.stream().allMatch(module -> module.moduleId().length() <= 57),
                            "Every module id fits the schema limit"));
        }

        @Test
        @DisplayName("does not invent a missing Gradle subproject")
        void doesNotInventAMissingGradleSubproject(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "settings.gradle", "include 'missing'\n");

            var snapshot = discover(root);

            assertTrue(snapshot.module("missing").isEmpty(),
                    "An include without a directory yields no module");
        }
    }

    @Test
    @DisplayName("matches a workspace glob without over-matching")
    void matchesWorkspaceGlob() {
        assertAll(
                () -> assertTrue(ModuleDiscovery.matchesGlob("packages/*", "packages/a"),
                        "A single segment matches"),
                () -> assertTrue(ModuleDiscovery.matchesGlob("./packages/*/", "packages/a"),
                        "The glob spelling is normalized"),
                () -> assertTrue(ModuleDiscovery.matchesGlob("packages/**", "packages/a/b"),
                        "A subtree of any depth matches"),
                () -> assertFalse(ModuleDiscovery.matchesGlob("packages/**", "packages"),
                        "The base of a subtree is no member"),
                () -> assertTrue(ModuleDiscovery.matchesGlob("**/x", "a/b/x"),
                        "A leading subtree matches"),
                () -> assertTrue(ModuleDiscovery.matchesGlob("packages/*", "packages/*draft"),
                        "A wildcard matches a literal star in the segment"));
    }

    @Nested
    @DisplayName("the module-set rule")
    class ModuleSetRule {

        @Test
        @DisplayName("discovers the reactor modules and no unnamed descriptor")
        void discoversReactorModulesOnly(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor("pm-core"));
            DiscoveryFixtures.file(root, "pm-core/pom.xml", mavenPom("pm-core", "jar"));
            DiscoveryFixtures.file(root, "src/guard-controls/one/pom.xml", mavenPom("fixture-one", "jar"));
            DiscoveryFixtures.file(root, "src/guard-controls/two/pom.xml", mavenPom("fixture-two", "jar"));

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("pm-core").isPresent(),
                            "The reactor module is discovered"),
                    () -> assertTrue(snapshot.module("fixture-one").isEmpty(),
                            "A guard-control fixture is no module"),
                    () -> assertTrue(snapshot.module("fixture-two").isEmpty(),
                            "The second fixture is no module"),
                    () -> assertEquals(2, snapshot.diagnostics().size(),
                            "Each excluded descriptor is a diagnostic"));
        }

        @Test
        @DisplayName("does not crawl a virtual environment")
        void doesNotCrawlAVirtualEnvironment(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, ".venv/pyvenv.cfg", "home = /usr/bin\n");
            DiscoveryFixtures.file(root, ".venv/lib/pkg/package.json", "{ \"name\": \"venv-package\" }");

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("venv-package").isEmpty(),
                            "A virtual environment is not crawled"),
                    () -> assertTrue(snapshot.diagnostics().isEmpty(),
                            "A third-party tree yields no diagnostic"));
        }

        @Test
        @DisplayName("does not crawl a node_modules tree")
        void doesNotCrawlNodeModules(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "node_modules/pkg/package.json", "{ \"name\": \"dependency\" }");

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("dependency").isEmpty(),
                            "A node_modules package is no module"),
                    () -> assertTrue(snapshot.diagnostics().isEmpty(),
                            "A node_modules tree yields no diagnostic"));
        }

        @Test
        @DisplayName("discovers a reactor module below build output and reports an unnamed one")
        void handlesBuildOutput(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor("build/generated"));
            DiscoveryFixtures.file(root, "build/generated/pom.xml", mavenPom("generated", "jar"));
            DiscoveryFixtures.file(root, "build/other/pom.xml", mavenPom("stray", "jar"));

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("generated").isPresent(),
                            "The reactor names the module below build output"),
                    () -> assertTrue(snapshot.module("stray").isEmpty(),
                            "An unnamed descriptor below build output is no module"),
                    () -> assertTrue(snapshot.diagnostics().stream()
                                    .anyMatch(diagnostic -> diagnostic.path().endsWith("build/other/pom.xml")),
                            "The unnamed build-output descriptor is a diagnostic"));
        }

        @Test
        @DisplayName("discovers a package below a Maven reactor")
        void discoversPackageBelowMaven(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", mavenPom("reactor", "pom"));
            DiscoveryFixtures.file(root, "frontend/package.json", "{ \"name\": \"frontend\" }");
            DiscoveryFixtures.file(root, "backend/pom.xml", mavenPom("backend", "jar"));

            var snapshot = discover(root);

            var frontend = snapshot.module("frontend").orElseThrow();
            assertAll(
                    () -> assertTrue(frontend.hasBuildSystem("npm"),
                            "The frontend is an npm module"),
                    () -> assertTrue(snapshot.module("backend").isEmpty(),
                            "A POM below the reactor is no module"),
                    () -> assertTrue(snapshot.module("reactor").isPresent(),
                            "The Maven root is a module"));
        }

        @Test
        @DisplayName("discovers a pyproject workspace member")
        void discoversPyprojectWorkspaceMember(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pyproject.toml", """
                    [project]
                    name = "root"
                    [tool.uv.workspace]
                    members = ["packages/*"]
                    """);
            DiscoveryFixtures.file(root, "packages/a/pyproject.toml", """
                    [project]
                    name = "member-a"
                    """);

            var snapshot = discover(root);

            assertTrue(snapshot.module("member-a").isPresent(),
                    "The reactor names the workspace member");
        }

        @Test
        @DisplayName("discovers the members of a malformed reactor")
        void discoversMembersOfAMalformedReactor(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", "<project><artifactId>reactor</artifactId>");
            DiscoveryFixtures.file(root, "one/pom.xml", mavenPom("one", "jar"));

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("one").isPresent(),
                            "The member survives the malformed reactor"),
                    () -> assertTrue(snapshot.diagnostics().stream()
                                    .anyMatch(diagnostic -> "pom.xml".equals(diagnostic.path())),
                            "The malformed reactor is a diagnostic"));
        }

        @Test
        @DisplayName("accepts a reactor module that names its POM")
        void acceptsAModuleNamingItsPom(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor("child/pom.xml"));
            DiscoveryFixtures.file(root, "child/pom.xml", mavenPom("child", "jar"));

            var snapshot = discover(root);

            assertTrue(snapshot.module("child").isPresent(),
                    "A module naming its POM is discovered");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("keeps a named child whose descriptor link dangles")
        void keepsANamedChildWithADanglingDescriptor(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", reactor("child"));
            DiscoveryFixtures.symlink(root, "child/pom.xml", root.resolve("missing.xml"));

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("child").isPresent(),
                            "The named child survives the refused read"),
                    () -> assertTrue(snapshot.diagnostics().stream()
                                    .anyMatch(diagnostic -> "child/pom.xml".equals(diagnostic.path())),
                            "The refused child descriptor is a diagnostic"));
        }

        @Test
        @DisplayName("does not crawl a third-party project root")
        void doesNotCrawlAThirdPartyRoot(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pyvenv.cfg", "home = /usr\n");
            DiscoveryFixtures.file(root, "pom.xml", mavenPom("reactor", "pom"));

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.modules().isEmpty(),
                            "A third-party root is not crawled"),
                    () -> assertFalse(snapshot.diagnostics().isEmpty(),
                            "The refused root is a diagnostic"));
        }

        @Test
        @DisplayName("reports the parse failure of an excluded reactor")
        void reportsTheParseFailureOfAnExcludedReactor(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, "pom.xml", mavenPom("reactor", "pom"));
            DiscoveryFixtures.file(root, "tools/pom.xml", "<project><artifactId>tools</artifactId>");

            var messages = discover(root).diagnostics().stream()
                    .filter(diagnostic -> "tools/pom.xml".equals(diagnostic.path()))
                    .map(DiscoveryDiagnostic::message)
                    .toList();

            assertAll(
                    () -> assertEquals(2, messages.size(), "The exclusion and the parse failure are reported"),
                    () -> assertTrue(messages.stream().anyMatch(message -> message.contains("not a module")),
                            "The exclusion is reported"),
                    () -> assertTrue(messages.stream().anyMatch(message -> message.contains("not readable Maven XML")),
                            "The parse failure is reported"));
        }
    }

    @Nested
    @DisplayName("confinement")
    class Confinement {
        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("refuses a symlinked descriptor and reads nothing")
        void refusesASymlinkedDescriptor(@TempDir Path root, @TempDir Path outside) throws Exception {
            var target = DiscoveryFixtures.file(outside, "pom.xml", mavenPom("outside-module", "jar"));
            DiscoveryFixtures.symlink(root, "one/pom.xml", target);

            var snapshot = discover(root);

            assertAll(
                    () -> assertEquals(1, snapshot.diagnostics().size(), "The escaping descriptor is a diagnostic"),
                    () -> assertTrue(snapshot.diagnostics().getFirst().path().endsWith("one/pom.xml"),
                            "The diagnostic names the escaping descriptor"),
                    () -> assertTrue(snapshot.module("outside-module").isEmpty(),
                            "No module is read from outside the root"));
        }

        @Test
        @DisplayName("refuses a descriptor larger than the bound")
        void refusesOversizedDescriptor(@TempDir Path root) throws Exception {
            var padding = "<!--" + "a".repeat(1024 * 1024) + "-->";
            DiscoveryFixtures.file(root, "big/pom.xml", """
                    <project><artifactId>bound-removed</artifactId>%s</project>
                    """.formatted(padding));

            var snapshot = discover(root);

            assertAll(
                    () -> assertEquals(1, snapshot.diagnostics().size(), "The oversized descriptor is a diagnostic"),
                    () -> assertTrue(snapshot.module("bound-removed").isEmpty(),
                            "The oversized descriptor is not parsed"),
                    () -> assertTrue(snapshot.module("big").isPresent(), "The module is named by its directory"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {".git", ".gradle", ".idea", ".plan"})
        @DisplayName("does not descend into a skipped directory")
        void skipsSkippedDirectories(String skipped, @TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, skipped + "/pom.xml", mavenPom("hidden", "jar"));

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.module("hidden").isEmpty(),
                            "A descriptor below a skipped directory is not discovered"),
                    () -> assertTrue(snapshot.diagnostics().isEmpty(),
                            "A skipped directory yields no diagnostic"));
        }

        @Test
        @DisplayName("does not repeat a refused descriptor's content in the diagnostic")
        void refusedContentStaysOutOfTheDiagnostic(@TempDir Path root) throws Exception {
            var secret = "secret-marker-";
            DiscoveryFixtures.file(root, "big/pom.xml", "<project><artifactId>big</artifactId><!--" + secret
                    + "a".repeat(1024 * 1024) + "--></project>");

            var message = discover(root).diagnostics().getFirst().message();

            assertFalse(message.contains(secret), "The refused content is not repeated");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("refuses a symlinked document and reads nothing")
        void refusesASymlinkedDocument(@TempDir Path root, @TempDir Path outside) throws Exception {
            var target = DiscoveryFixtures.file(outside, "secret.adoc", "link:inside.adoc[inside]\n");
            DiscoveryFixtures.file(root, "doc/inside.adoc", "inside\n");
            DiscoveryFixtures.symlink(root, "doc/secret.adoc", target);

            var snapshot = discover(root);

            var documentation = snapshot.module("documentation").orElseThrow();
            assertAll(
                    () -> assertTrue(snapshot.diagnostics().stream()
                                    .anyMatch(diagnostic -> diagnostic.path().endsWith("doc/secret.adoc")),
                            "The escaping document is a diagnostic"),
                    () -> assertFalse(documentation.files().contains("inside.adoc"),
                            "The escaping document is not read"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("refuses a symlinked documentation directory")
        void refusesASymlinkedDocumentationDirectory(@TempDir Path root, @TempDir Path outside) throws Exception {
            DiscoveryFixtures.file(outside, "guide.adoc", "the guide\n");
            DiscoveryFixtures.symlink(root, "doc", outside);

            var snapshot = discover(root);

            assertTrue(snapshot.diagnostics().stream().anyMatch(diagnostic -> "doc".equals(diagnostic.path())),
                    "The escaping documentation directory is a diagnostic");
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("refuses a symlinked plugin manifest and reads nothing")
        void refusesASymlinkedPluginManifest(@TempDir Path root, @TempDir Path outside) throws Exception {
            DiscoveryFixtures.file(root, "marketplace/.claude-plugin/marketplace.json", """
                    { "name": "plan-marshall", "plugins": [ { "name": "bundle", "source": "./bundles/b" } ] }
                    """);
            DiscoveryFixtures.directory(root, "marketplace/bundles/b");
            var target = DiscoveryFixtures.file(outside, "plugin.json", "{ \"name\": \"outside\" }");
            DiscoveryFixtures.symlink(root, "marketplace/bundles/b/.claude-plugin/plugin.json", target);

            var snapshot = discover(root);

            assertAll(
                    () -> assertTrue(snapshot.diagnostics().stream()
                                    .anyMatch(diagnostic -> diagnostic.path().endsWith("plugin.json")),
                            "The escaping manifest is a diagnostic"),
                    () -> assertTrue(snapshot.module("bundle").isPresent(),
                            "The bundle is still named by the marketplace"));
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("refuses a symlinked README and reads nothing")
        void refusesASymlinkedReadme(@TempDir Path root, @TempDir Path outside) throws Exception {
            var target = DiscoveryFixtures.file(outside, "README.adoc", "the readme\n");
            DiscoveryFixtures.symlink(root, "README.adoc", target);

            var snapshot = discover(root);

            assertTrue(snapshot.diagnostics().stream()
                            .anyMatch(diagnostic -> "README.adoc".equals(diagnostic.path())),
                    "The escaping README is a diagnostic");
        }
    }
}
