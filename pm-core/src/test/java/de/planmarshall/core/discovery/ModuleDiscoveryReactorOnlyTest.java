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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.build.IgnoredPathSource;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * The module set rule over reactor-only trees and git-ignored untracked paths (Domain Extensions § The Module Set Rule,
 * Live Crawl; PM-EXT-3, PM-WATCH-EXT-49): a descriptor below a test root, a fixture directory or build output is a
 * module only when a reactor names it, and an ignored untracked path is not crawled.
 */
@DisplayName("Module discovery reactor-only trees and ignored paths")
class ModuleDiscoveryReactorOnlyTest {

    private static final String PYPROJECT_WITH_TESTS = """
            [project]
            name = "root"
            [tool.pytest.ini_options]
            testpaths = ["tests"]
            """;

    private static IgnoredPathSource sourceOf(List<String> ignoredPaths) {
        IgnoredPathSource source = createMock(IgnoredPathSource.class);
        try {
            expect(source.ignoredPaths()).andReturn(ignoredPaths);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(source);
        return source;
    }

    private static IgnoredPathSource unreadableSource(String reason) {
        IgnoredPathSource source = createMock(IgnoredPathSource.class);
        try {
            expect(source.ignoredPaths()).andThrow(new IOException(reason));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(source);
        return source;
    }

    private static IgnoredPathSource throwingSource(RuntimeException failure) {
        IgnoredPathSource source = createMock(IgnoredPathSource.class);
        try {
            expect(source.ignoredPaths()).andThrow(failure);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(source);
        return source;
    }

    private static IgnoredPathSource nullSource() {
        IgnoredPathSource source = createMock(IgnoredPathSource.class);
        try {
            expect(source.ignoredPaths()).andReturn(null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        replay(source);
        return source;
    }

    private static ModuleDiscoverySnapshot discover(Path root, List<String> ignoredPaths) {
        var source = sourceOf(ignoredPaths);
        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, source);
        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "An enrolled root is discovered");
        return ((DiscoveryOutcome.Discovered) outcome).snapshot();
    }

    private static ModuleDiscoverySnapshot discover(Path repoRoot, Path projectRoot, List<String> ignoredPaths) {
        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(repoRoot, Set.of()), projectRoot,
                sourceOf(ignoredPaths));
        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "A confined nested root is discovered");
        return ((DiscoveryOutcome.Discovered) outcome).snapshot();
    }

    private static boolean hasModuleAt(ModuleDiscoverySnapshot snapshot, String path) {
        return snapshot.modules().stream().anyMatch(module -> module.path().equals(path));
    }

    @Test
    @DisplayName("a pyproject test root holding Maven, Gradle, npm and pyproject fixture reactors yields the root alone")
    void rootHoldingFixtureReactorsYieldsRootAlone(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", PYPROJECT_WITH_TESTS);
        DiscoveryFixtures.file(root, "tests/maven/pom.xml", """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>fixture-maven</artifactId>
                  <version>0.1.0</version>
                  <packaging>pom</packaging>
                  <modules><module>child</module></modules>
                </project>
                """);
        DiscoveryFixtures.file(root, "tests/maven/child/pom.xml", """
                <project><groupId>g</groupId><artifactId>fixture-child</artifactId><version>1</version></project>
                """);
        DiscoveryFixtures.file(root, "tests/gradle/settings.gradle",
                "rootProject.name = 'fixture-gradle'\ninclude 'child'\n");
        DiscoveryFixtures.file(root, "tests/gradle/child/settings.gradle", "rootProject.name = 'child'\n");
        DiscoveryFixtures.file(root, "tests/npm/package.json",
                "{ \"name\": \"fixture-npm\", \"workspaces\": [\"child\"] }");
        DiscoveryFixtures.file(root, "tests/npm/child/package.json", "{ \"name\": \"fixture-npm-child\" }");
        DiscoveryFixtures.file(root, "tests/pyproject/pyproject.toml",
                "[project]\nname = \"fixture-py\"\n[tool.uv.workspace]\nmembers = [\"child\"]\n");
        DiscoveryFixtures.file(root, "tests/pyproject/child/pyproject.toml",
                "[project]\nname = \"fixture-py-child\"\n");
        DiscoveryFixtures.file(root, ".opencode/package.json", "{ \"name\": \"harness-package\" }");

        var snapshot = discover(root, List.of(".opencode/"));

        assertAll(
                () -> assertEquals(1, snapshot.modules().size(), "The root module is discovered alone"),
                () -> assertTrue(snapshot.module("root").isPresent(), "The pyproject root module is discovered"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/maven"), "The Maven fixture reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/gradle"), "The Gradle fixture reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/npm"), "The npm fixture reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/pyproject"),
                        "The pyproject fixture reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/maven/child"),
                        "The member of the excluded Maven reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/gradle/child"),
                        "The member of the excluded Gradle reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/npm/child"),
                        "The member of the excluded npm reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/pyproject/child"),
                        "The member of the excluded pyproject reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, ".opencode"), "The ignored harness package is not crawled"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "tests/maven/pom.xml".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The excluded Maven descriptor names its test root"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "tests/gradle/settings.gradle".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The excluded Gradle descriptor names its test root"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "tests/npm/package.json".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The excluded npm descriptor names its test root"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "tests/pyproject/pyproject.toml".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The excluded pyproject descriptor names its test root"));
    }

    @Test
    @DisplayName("an excluded Maven reactor keeps its member out")
    void excludedMavenReactorKeepsItsMemberOut(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", PYPROJECT_WITH_TESTS);
        DiscoveryFixtures.file(root, "tests/maven/pom.xml", """
                <project><groupId>g</groupId><artifactId>reactor</artifactId><version>1</version>
                <modules><module>child</module></modules></project>
                """);
        DiscoveryFixtures.file(root, "tests/maven/child/pom.xml",
                "<project><groupId>g</groupId><artifactId>child</artifactId><version>1</version></project>");

        var snapshot = discover(root, List.of());

        assertAll("The Maven reactor member is excluded with the reactor",
                () -> assertFalse(hasModuleAt(snapshot, "tests/maven"), "The reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/maven/child"), "Its member is excluded"));
    }

    @Test
    @DisplayName("an excluded Gradle reactor keeps its member out")
    void excludedGradleReactorKeepsItsMemberOut(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", PYPROJECT_WITH_TESTS);
        DiscoveryFixtures.file(root, "tests/gradle/settings.gradle", "rootProject.name = 'r'\ninclude 'child'\n");
        DiscoveryFixtures.file(root, "tests/gradle/child/settings.gradle", "rootProject.name = 'child'\n");

        var snapshot = discover(root, List.of());

        assertAll("The Gradle reactor member is excluded with the reactor",
                () -> assertFalse(hasModuleAt(snapshot, "tests/gradle"), "The reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/gradle/child"), "Its member is excluded"));
    }

    @Test
    @DisplayName("an excluded npm reactor keeps its member out")
    void excludedNpmReactorKeepsItsMemberOut(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", PYPROJECT_WITH_TESTS);
        DiscoveryFixtures.file(root, "tests/npm/package.json",
                "{ \"name\": \"r\", \"workspaces\": [\"child\"] }");
        DiscoveryFixtures.file(root, "tests/npm/child/package.json", "{ \"name\": \"child\" }");

        var snapshot = discover(root, List.of());

        assertAll("The npm reactor member is excluded with the reactor",
                () -> assertFalse(hasModuleAt(snapshot, "tests/npm"), "The reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/npm/child"), "Its member is excluded"));
    }

    @Test
    @DisplayName("an excluded pyproject reactor keeps its member out")
    void excludedPyprojectReactorKeepsItsMemberOut(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", PYPROJECT_WITH_TESTS);
        DiscoveryFixtures.file(root, "tests/pyproject/pyproject.toml",
                "[project]\nname = \"r\"\n[tool.uv.workspace]\nmembers = [\"child\"]\n");
        DiscoveryFixtures.file(root, "tests/pyproject/child/pyproject.toml",
                "[project]\nname = \"child\"\n");

        var snapshot = discover(root, List.of());

        assertAll("The pyproject reactor member is excluded with the reactor",
                () -> assertFalse(hasModuleAt(snapshot, "tests/pyproject"), "The reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/pyproject/child"), "Its member is excluded"));
    }

    @Test
    @DisplayName("a reactor outside the tree still names its Maven member below a test root")
    void reactorOutsideTheTreeNamesItsMavenMember(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", """
                <project><groupId>g</groupId><artifactId>root</artifactId><version>1</version>
                <packaging>pom</packaging><modules><module>src/test/mvn</module></modules></project>
                """);
        DiscoveryFixtures.file(root, "src/test/mvn/pom.xml",
                "<project><groupId>g</groupId><artifactId>mvn</artifactId><version>1</version></project>");

        var snapshot = discover(root, List.of());

        assertTrue(hasModuleAt(snapshot, "src/test/mvn"), "The outside reactor names its Maven member");
    }

    @Test
    @DisplayName("a reactor outside the tree still names its Gradle member below a test root")
    void reactorOutsideTheTreeNamesItsGradleMember(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "settings.gradle", "rootProject.name = 'root'\ninclude 'src/test/grd'\n");
        DiscoveryFixtures.file(root, "src/test/grd/build.gradle", "// grd\n");

        var snapshot = discover(root, List.of());

        assertTrue(hasModuleAt(snapshot, "src/test/grd"), "The outside reactor names its Gradle member");
    }

    @Test
    @DisplayName("a reactor outside the tree still names its npm member below a test root")
    void reactorOutsideTheTreeNamesItsNpmMember(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "package.json",
                "{ \"name\": \"root\", \"workspaces\": [\"src/test/web\"] }");
        DiscoveryFixtures.file(root, "src/test/web/package.json", "{ \"name\": \"web\" }");

        var snapshot = discover(root, List.of());

        assertTrue(hasModuleAt(snapshot, "src/test/web"), "The outside reactor names its npm member");
    }

    @Test
    @DisplayName("a reactor outside the tree still names its pyproject member below a test root")
    void reactorOutsideTheTreeNamesItsPyprojectMember(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml",
                "[project]\nname = \"root\"\n[tool.uv.workspace]\nmembers = [\"src/test/py\"]\n");
        DiscoveryFixtures.file(root, "src/test/py/pyproject.toml", "[project]\nname = \"py\"\n");

        var snapshot = discover(root, List.of());

        assertTrue(hasModuleAt(snapshot, "src/test/py"), "The outside reactor names its pyproject member");
    }

    @Test
    @DisplayName("a Maven src/test*/ descriptor is excluded with a test-root diagnostic")
    void mavenSrcTestDescriptorIsExcluded(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>reactor</artifactId>
                  <version>0.1.0</version>
                  <packaging>pom</packaging>
                  <modules><module>one</module></modules>
                </project>
                """);
        DiscoveryFixtures.file(root, "one/pom.xml", """
                <project><groupId>g</groupId><artifactId>one</artifactId><version>1</version></project>
                """);
        DiscoveryFixtures.file(root, "src/testFixtures/fixture/pom.xml", """
                <project><groupId>g</groupId><artifactId>fixture</artifactId><version>1</version></project>
                """);

        var snapshot = discover(root, List.of());

        assertAll(
                () -> assertTrue(hasModuleAt(snapshot, "one"), "The ordinary module is discovered"),
                () -> assertFalse(hasModuleAt(snapshot, "src/testFixtures/fixture"),
                        "The src/test* fixture is no module"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "src/testFixtures/fixture/pom.xml".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The src/test* exclusion names its tree kind"));
    }

    @Test
    @DisplayName("a fixture directory is excluded and names its tree kind")
    void fixtureDirectoryIsExcluded(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", "[project]\nname = \"root\"\n");
        DiscoveryFixtures.file(root, "fixtures/package.json", "{ \"name\": \"fixture-package\" }");

        var snapshot = discover(root, List.of());

        assertAll(
                () -> assertFalse(hasModuleAt(snapshot, "fixtures"), "The fixture directory is no module"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "fixtures/package.json".equals(diagnostic.path())
                                        && diagnostic.message().contains("fixture directory")),
                        "The exclusion names the fixture directory"));
    }

    @Test
    @DisplayName("a fixture reactor a reactor names is still a module")
    void namedFixtureReactorIsStillAModule(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", PYPROJECT_WITH_TESTS);
        DiscoveryFixtures.file(root, "pom.xml", """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>reactor</artifactId>
                  <version>0.1.0</version>
                  <packaging>pom</packaging>
                  <modules><module>tests/maven</module></modules>
                </project>
                """);
        DiscoveryFixtures.file(root, "tests/maven/pom.xml", """
                <project><groupId>g</groupId><artifactId>fixture-maven</artifactId><version>1</version></project>
                """);

        var snapshot = discover(root, List.of());

        assertTrue(hasModuleAt(snapshot, "tests/maven"),
                "A reactor names the fixture reactor below the test root");
    }

    @Test
    @DisplayName("a git-ignored Gradle include is not a module of the snapshot")
    void ignoredGradleIncludeIsNotAModule(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "settings.gradle", "rootProject.name = 'root'\ninclude 'generated', 'service'\n");
        DiscoveryFixtures.file(root, "generated/build.gradle", "// generated\n");
        DiscoveryFixtures.file(root, "service/build.gradle", "// service\n");

        var snapshot = discover(root, List.of("generated/"));

        assertAll(
                () -> assertTrue(hasModuleAt(snapshot, "service"), "The ordinary Gradle include is a module"),
                () -> assertFalse(hasModuleAt(snapshot, "generated"), "The ignored Gradle include is no module"));
    }

    @Test
    @DisplayName("an npm descriptor below a Maven test root is excluded with a test-root diagnostic")
    void npmDescriptorBelowMavenTestRootIsExcluded(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", """
                <project><groupId>g</groupId><artifactId>root</artifactId><version>1</version></project>
                """);
        DiscoveryFixtures.file(root, "src/test/resources/web/package.json", "{ \"name\": \"web-fixture\" }");

        var snapshot = discover(root, List.of());

        assertAll(
                () -> assertTrue(snapshot.module("root").isPresent(), "The Maven root module is discovered"),
                () -> assertFalse(hasModuleAt(snapshot, "src/test/resources/web"),
                        "The npm fixture below the test root is no module"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "src/test/resources/web/package.json".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The excluded npm descriptor names its test root"));
    }

    @Test
    @DisplayName("git-ignored documentation roots, files and plugin bundles are not modules")
    void ignoredDocumentationAndPluginTreesAreNotModules(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "docs/guide.adoc", "the guide\n");
        DiscoveryFixtures.file(root, "README.adoc", "readme\n");
        DiscoveryFixtures.file(root, "marketplace/.claude-plugin/marketplace.json", """
                { "name": "plan-marshall", "plugins": [ { "name": "bundle", "source": "./bundles/b" } ] }
                """);
        DiscoveryFixtures.file(root, "marketplace/bundles/b/.claude-plugin/plugin.json",
                "{ \"name\": \"bundle\" }");

        var snapshot = discover(root, List.of("docs/", "README.adoc", "marketplace/bundles/b/"));

        assertTrue(snapshot.modules().isEmpty(),
                "Ignored documentation and bundle paths yield no module");
    }

    @Test
    @DisplayName("an untracked path git does not ignore is still a module")
    void untrackedUnignoredPathIsStillAModule(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", "[project]\nname = \"root\"\n");
        DiscoveryFixtures.file(root, "scratch/package.json", "{ \"name\": \"scratch-package\" }");

        var snapshot = discover(root, List.of(".opencode/"));

        assertTrue(hasModuleAt(snapshot, "scratch"),
                "An untracked path the source does not list is still a module");
    }

    @Test
    @DisplayName("unreadable ignored paths walk every path and record a diagnostic naming the cause")
    void unreadableIgnoredPathsAreDiagnosed(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", "[project]\nname = \"root\"\n");
        DiscoveryFixtures.file(root, ".opencode/package.json", "{ \"name\": \"harness-package\" }");
        var failing = unreadableSource("git status failed");

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, failing);
        var snapshot = ((DiscoveryOutcome.Discovered) outcome).snapshot();

        assertAll(
                () -> assertTrue(snapshot.module("root").isPresent(),
                        "The crawl still discovers the root module"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> diagnostic.message().contains("the ignored paths cannot be read")
                                        && diagnostic.message().contains("git status failed")),
                        "Diagnostic names unreadable ignored cause"));
    }

    @Test
    @DisplayName("a source that throws an unchecked exception yields the unreadable diagnostic")
    void throwingSourceIsDiagnosed(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", "[project]\nname = \"root\"\n");
        var throwing = throwingSource(new IllegalStateException("git status exploded"));

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, throwing);
        var snapshot = ((DiscoveryOutcome.Discovered) outcome).snapshot();

        assertAll("A throwing source does not abort the crawl",
                () -> assertTrue(snapshot.module("root").isPresent(), "The root module is still discovered"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> diagnostic.message().contains("the ignored paths cannot be read")
                                        && diagnostic.message().contains("git status exploded")),
                        "The diagnostic names the thrown cause"));
    }

    @Test
    @DisplayName("a source that returns null yields the unreadable diagnostic")
    void nullSourceIsDiagnosed(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", "[project]\nname = \"root\"\n");
        var returningNull = nullSource();

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, returningNull);
        var snapshot = ((DiscoveryOutcome.Discovered) outcome).snapshot();

        assertAll("A null source does not abort the crawl",
                () -> assertTrue(snapshot.module("root").isPresent(), "The root module is still discovered"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> diagnostic.message()
                                        .contains("the ignored paths cannot be read")),
                        "The diagnostic names the null result"));
    }

    @Test
    @DisplayName("a nested project root rebases repository-relative ignored paths")
    void nestedProjectRootRebasesRepositoryRelativePaths(@TempDir Path repo) throws Exception {
        var project = repo.resolve("sub");
        DiscoveryFixtures.file(project, "pyproject.toml", "[project]\nname = \"sub\"\n");
        DiscoveryFixtures.file(project, ".opencode/package.json", "{ \"name\": \"harness-package\" }");
        DiscoveryFixtures.file(project, "settings.gradle", "rootProject.name = 'sub'\ninclude 'build'\n");
        DiscoveryFixtures.file(project, "build/build.gradle", "// build\n");

        var snapshot = discover(repo, project, List.of("sub/.opencode/", "build/"));
        var withProjectPath = discover(repo, project, List.of("sub/.opencode/", "sub/build/"));

        assertAll("Repository-relative ignored paths are rebased to the nested project root",
                () -> assertFalse(hasModuleAt(snapshot, ".opencode"),
                        "The repository-relative sub/.opencode path ignores .opencode"),
                () -> assertTrue(hasModuleAt(snapshot, "build"),
                        "A root-level build/ does not skip sub/build"),
                () -> assertFalse(hasModuleAt(withProjectPath, "build"),
                        "A sub/build/ path skips sub/build"));
    }

    @Test
    @DisplayName("a testdata fixture directory is excluded")
    void testdataDirectoryIsExcluded(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", "[project]\nname = \"root\"\n");
        DiscoveryFixtures.file(root, "testdata/package.json", "{ \"name\": \"fixture-package\" }");

        var snapshot = discover(root, List.of());

        assertAll("The testdata directory is excluded",
                () -> assertFalse(hasModuleAt(snapshot, "testdata"), "testdata is no module"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "testdata/package.json".equals(diagnostic.path())
                                        && diagnostic.message().contains("fixture directory")),
                        "The exclusion names the fixture directory"));
    }

    @Test
    @DisplayName("a Gradle src/test tree is excluded")
    void gradleSrcTestTreeIsExcluded(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "settings.gradle", "rootProject.name = 'root'\ninclude 'app'\n");
        DiscoveryFixtures.file(root, "app/settings.gradle", "rootProject.name = 'app'\n");
        DiscoveryFixtures.file(root, "app/src/test/fixture/settings.gradle", "rootProject.name = 'fixture'\n");

        var snapshot = discover(root, List.of());

        assertAll("The Gradle src/test tree is excluded",
                () -> assertTrue(hasModuleAt(snapshot, "app"), "The ordinary module is discovered"),
                () -> assertFalse(hasModuleAt(snapshot, "app/src/test/fixture"),
                        "The Gradle src/test fixture is no module"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "app/src/test/fixture/settings.gradle".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The exclusion names the test root: " + snapshot.diagnostics()));
    }

    @Test
    @DisplayName("case variants of the fixture and build-output names are excluded")
    void caseVariantsAreExcluded(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", "[project]\nname = \"root\"\n");
        DiscoveryFixtures.file(root, "Fixtures/package.json", "{ \"name\": \"fixture-package\" }");
        DiscoveryFixtures.file(root, "Target/pom.xml",
                "<project><groupId>g</groupId><artifactId>t</artifactId><version>1</version></project>");
        DiscoveryFixtures.file(root, "Out/package.json", "{ \"name\": \"out-package\" }");

        var snapshot = discover(root, List.of());

        assertAll("The segment names match case-insensitively",
                () -> assertFalse(hasModuleAt(snapshot, "Fixtures"), "The Fixtures directory is no module"),
                () -> assertFalse(hasModuleAt(snapshot, "Target"), "The Target directory is no module"),
                () -> assertFalse(hasModuleAt(snapshot, "Out"), "The Out directory is no module"));
    }

    @Test
    @DisplayName("a case variant of the module test root is excluded")
    void caseVariantTestRootIsExcluded(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml",
                "<project><groupId>g</groupId><artifactId>root</artifactId><version>1</version></project>");
        DiscoveryFixtures.file(root, "Src/Test/web/package.json", "{ \"name\": \"web-fixture\" }");

        var snapshot = discover(root, List.of());

        assertAll("The test root matches case-insensitively",
                () -> assertTrue(hasModuleAt(snapshot, "."), "The root module is discovered"),
                () -> assertFalse(hasModuleAt(snapshot, "Src/Test/web"), "The case variant is no module"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "Src/Test/web/package.json".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The exclusion names the test root"));
    }

    @Test
    @DisplayName("an included member of a fixture reactor stays out")
    void includedMemberOfAFixtureReactorStaysOut(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "settings.gradle",
                "rootProject.name = 'root'\ninclude 'fixtures/r'\n");
        DiscoveryFixtures.file(root, "fixtures/r/settings.gradle",
                "rootProject.name = 'r'\ninclude 'child'\n");
        DiscoveryFixtures.file(root, "fixtures/r/child/settings.gradle", "rootProject.name = 'child'\n");

        var snapshot = discover(root, List.of());

        assertAll("The included child of a fixture reactor stays out",
                () -> assertTrue(hasModuleAt(snapshot, "."), "The root module is discovered"),
                () -> assertTrue(hasModuleAt(snapshot, "fixtures/r"), "The fixture reactor is named by the root"),
                () -> assertFalse(hasModuleAt(snapshot, "fixtures/r/child"),
                        "The included child is no module"));
    }

    @Test
    @DisplayName("a descriptorless included member of a fixture reactor stays out")
    void descriptorlessIncludedMemberOfAFixtureReactorStaysOut(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "settings.gradle", "rootProject.name = 'root'\ninclude 'fixtures/r'\n");
        DiscoveryFixtures.file(root, "fixtures/r/settings.gradle", "rootProject.name = 'r'\ninclude 'child'\n");
        DiscoveryFixtures.directory(root, "fixtures/r/child");

        var snapshot = discover(root, List.of());

        assertAll("The descriptorless included child of a fixture reactor stays out",
                () -> assertTrue(hasModuleAt(snapshot, "."), "The root module is discovered"),
                () -> assertTrue(hasModuleAt(snapshot, "fixtures/r"), "The fixture reactor is named by the root"),
                () -> assertFalse(hasModuleAt(snapshot, "fixtures/r/child"),
                        "The descriptorless child is no module"));
    }

    @Test
    @DisplayName("a descriptorless Gradle include survives an excluded descriptor of another build system")
    void descriptorlessGradleIncludeSurvives(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "settings.gradle", "rootProject.name = 'root'\ninclude 'service'\n");
        DiscoveryFixtures.file(root, "package.json", "{ \"name\": \"root\" }");
        DiscoveryFixtures.file(root, "service/package.json", "{ \"name\": \"service\" }");

        var snapshot = discover(root, List.of());

        assertAll("The Gradle include keeps the service module",
                () -> assertTrue(hasModuleAt(snapshot, "service"), "The service module is discovered"),
                () -> assertTrue(snapshot.module("service").orElseThrow().hasBuildSystem("gradle"),
                        "The service module carries the Gradle attribution"));
    }
}
