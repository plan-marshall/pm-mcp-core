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
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    private static ModuleDiscoverySnapshot discover(Path root, List<String> ignoredPaths) {
        var source = IgnoredPathSource.of(ignoredPaths);
        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, source);
        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "An enrolled root is discovered");
        return ((DiscoveryOutcome.Discovered) outcome).snapshot();
    }

    private static boolean hasModuleAt(ModuleDiscoverySnapshot snapshot, String path) {
        return snapshot.modules().stream().anyMatch(module -> module.path().equals(path));
    }

    @Test
    @DisplayName("a pyproject test root holding Maven, Gradle and npm fixture reactors yields the root alone")
    void rootHoldingFixtureReactorsYieldsRootAlone(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", PYPROJECT_WITH_TESTS);
        DiscoveryFixtures.file(root, "tests/maven/pom.xml", """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>fixture-maven</artifactId>
                  <version>0.1.0</version>
                </project>
                """);
        DiscoveryFixtures.file(root, "tests/gradle/settings.gradle", "rootProject.name = 'fixture-gradle'\n");
        DiscoveryFixtures.file(root, "tests/npm/package.json", "{ \"name\": \"fixture-npm\" }");
        DiscoveryFixtures.file(root, ".opencode/package.json", "{ \"name\": \"harness-package\" }");

        var snapshot = discover(root, List.of(".opencode/"));

        assertAll(
                () -> assertEquals(1, snapshot.modules().size(), "The root module is discovered alone"),
                () -> assertTrue(snapshot.module("root").isPresent(), "The pyproject root module is discovered"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/maven"), "The Maven fixture reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/gradle"), "The Gradle fixture reactor is excluded"),
                () -> assertFalse(hasModuleAt(snapshot, "tests/npm"), "The npm fixture reactor is excluded"),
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
                        "The excluded npm descriptor names its test root"));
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
    @DisplayName("a tracked path a .gitignore matches is still a module")
    void trackedIgnoredPathIsStillAModule(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", "[project]\nname = \"root\"\n");
        DiscoveryFixtures.file(root, ".gitignore", "generated/\n");
        DiscoveryFixtures.file(root, "generated/package.json", "{ \"name\": \"generated-package\" }");

        var snapshot = discover(root, List.of(".opencode/"));

        assertTrue(hasModuleAt(snapshot, "generated"),
                "Tracked path not listed ignored stays module");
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
        var failing = IgnoredPathSource.unreadable("git status failed");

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
}
