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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.store.WorkspaceRoots;

/**
 * An operator build-system record attributes the modules its compiled discovery parser reads under the record's own id,
 * the id the crawl looks the module up under (Domain Extensions § Catalogues as Data, Build Systems: "a
 * Maven-compatible launcher is a record, never code").
 */
@DisplayName("Module discovery with a build-system catalogue record")
class ModuleDiscoveryCatalogueTest {

    @Test
    @DisplayName("a launcher record files its modules under the record id the crawl looks up")
    void operatorRecordFilesModulesUnderItsOwnId(@TempDir Path root) throws Exception {
        Files.writeString(root.resolve("pom.xml"), """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>app</artifactId>
                  <version>0.1.0</version>
                  <packaging>jar</packaging>
                </project>
                """);
        var entry = SchemaResource.text("buildsystem/build-system.json")
                .replace("\"build_system_id\": \"maven\"", "\"build_system_id\": \"mvnd\"");
        var records = records(entry);

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, List::of, records);

        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "The enrolled root is discovered");
        var module = ((DiscoveryOutcome.Discovered) outcome).snapshot().module("app").orElseThrow();
        assertAll(
                () -> assertTrue(module.hasBuildSystem("mvnd"), "The module carries the record id"),
                () -> assertFalse(module.hasBuildSystem("maven"), "The module carries no compiled parser id"),
                () -> assertEquals(Set.of("java"), module.ecosystems(),
                        "The discovery family gives the ecosystem"));
    }

    @Test
    @DisplayName("a launcher record id still excludes a descriptor below a test root")
    void launcherRecordIdHonoursTestRoots(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>app</artifactId>
                  <version>0.1.0</version>
                  <packaging>jar</packaging>
                </project>
                """);
        DiscoveryFixtures.file(root, "src/test/resources/pom.xml", """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>fixture</artifactId>
                  <version>0.1.0</version>
                </project>
                """);
        var entry = SchemaResource.text("buildsystem/build-system.json")
                .replace("\"build_system_id\": \"maven\"", "\"build_system_id\": \"mvnd\"");
        var records = records(entry);

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, List::of, records);

        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "The enrolled root is discovered");
        var snapshot = ((DiscoveryOutcome.Discovered) outcome).snapshot();
        assertAll(
                () -> assertEquals(1, snapshot.modules().size(), "The test-root descriptor is excluded"),
                () -> assertTrue(snapshot.module("app").isPresent(), "The root module is discovered"),
                () -> assertFalse(snapshot.module("fixture").isPresent(), "The fixture module is not discovered"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "src/test/resources/pom.xml".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The excluded descriptor names its test root"));
    }

    @Test
    @DisplayName("a disabled record contributes no descriptor and no module")
    void disabledRecordContributesNoDescriptorOrModule(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pom.xml", """
                <project>
                  <groupId>de.planmarshall</groupId>
                  <artifactId>app</artifactId>
                  <version>0.1.0</version>
                  <packaging>jar</packaging>
                </project>
                """);
        var disabled = SchemaResource.text("buildsystem/build-system.json")
                .replace("\"enabled\": true", "\"enabled\": false");
        var records = records(disabled);

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, List::of, records);

        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "The enrolled root is discovered");
        assertTrue(((DiscoveryOutcome.Discovered) outcome).snapshot().modules().isEmpty(),
                "A disabled record attributes no module");
    }

    @Test
    @DisplayName("a uv-workspace member's declared test root excludes a nested pyproject fixture")
    void uvWorkspaceMemberTestRootExcludesNestedPyprojectFixture(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", """
                [project]
                name = "workspace"
                [tool.uv.workspace]
                members = ["packages/member"]
                """);
        DiscoveryFixtures.file(root, "packages/member/pyproject.toml", """
                [project]
                name = "member"
                [tool.pytest.ini_options]
                testpaths = ["tests"]
                """);
        DiscoveryFixtures.file(root, "packages/member/tests/sample/pyproject.toml", """
                [project]
                name = "fixture"
                """);

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, List::of);

        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "The enrolled root is discovered");
        var snapshot = ((DiscoveryOutcome.Discovered) outcome).snapshot();
        assertAll(
                () -> assertTrue(snapshot.module("member").isPresent(), "The workspace member is discovered"),
                () -> assertTrue(snapshot.modules().stream()
                                .noneMatch(module -> "packages/member/tests/sample".equals(module.path())),
                        "The fixture below the member test root is excluded"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "packages/member/tests/sample/pyproject.toml"
                                        .equals(diagnostic.path()) && diagnostic.message().contains("test root")),
                        "The excluded fixture names its test root"));
    }

    @Test
    @DisplayName("a Gradle launcher record id still excludes a descriptor below a test root")
    void gradleLauncherRecordIdHonoursTestRoots(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "settings.gradle", "rootProject.name = 'app'\n");
        DiscoveryFixtures.file(root, "src/test/resources/settings.gradle", "rootProject.name = 'fixture'\n");
        var records = records(GRADLE_LAUNCHER_RECORD);

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, List::of, records);

        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "The enrolled root is discovered");
        var snapshot = ((DiscoveryOutcome.Discovered) outcome).snapshot();
        assertAll(
                () -> assertEquals(1, snapshot.modules().size(), "The test-root descriptor is excluded"),
                () -> assertTrue(snapshot.module("app").isPresent(), "The root module is discovered"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "src/test/resources/settings.gradle".equals(diagnostic.path())
                                        && diagnostic.message().contains("test root")),
                        "The excluded descriptor names its test root"));
    }

    @Test
    @DisplayName("every enabled record id of a discovery family is searched for a member's reactor")
    void everyRecordIdOfADiscoveryFamilyIsSearched(@TempDir Path root) throws Exception {
        DiscoveryFixtures.file(root, "pyproject.toml", """
                [project]
                name = "workspace"
                [tool.uv.workspace]
                members = ["packages/member"]
                """);
        DiscoveryFixtures.file(root, "packages/member/pyproject.toml", """
                [project]
                name = "member"
                [tool.pytest.ini_options]
                testpaths = ["tests"]
                """);
        DiscoveryFixtures.file(root, "packages/member/tests/sample/pyproject.toml", """
                [project]
                name = "fixture"
                """);
        var catalogue = "{\"format_version\":1,\"records\":[" + PYPROJECT_FIRST_RECORD + ","
                + PYPROJECT_SECOND_RECORD + "],\"retired\":[]}";
        var records = BuildSystemRecords.parse(catalogue.getBytes(UTF_8), "build-systems.json",
                BuildSystemRecords.compiledRegistries());

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, List::of, records);

        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "The enrolled root is discovered");
        var snapshot = ((DiscoveryOutcome.Discovered) outcome).snapshot();
        assertAll(
                () -> assertTrue(snapshot.module("member").isPresent(), "The workspace member is discovered"),
                () -> assertTrue(snapshot.diagnostics().stream()
                                .anyMatch(diagnostic -> "packages/member/tests/sample/pyproject.toml"
                                        .equals(diagnostic.path()) && diagnostic.message().contains("test root")),
                        "The second record's member test root is found"));
    }

    private static final String GRADLE_LAUNCHER_RECORD = """
            {"build_system_id":"grdl","served_domain":"gradle","classify_globs":[
             {"glob":"settings.gradle","role":"config","build_class":"verify"},
             {"glob":"settings.gradle.kts","role":"config","build_class":"verify"}],
             "wrappers":["gradlew"],"canonical_templates":{"verify":["check"]},"command_names":{},
             "discovery_templates":{"modules":["properties"]},"discovery":"gradle","log_parser":"gradle",
             "coverage_parser":"jacoco","enabled":true}
            """;

    private static final String PYPROJECT_FIRST_RECORD = """
            {"build_system_id":"pyproject-alt","served_domain":"pyproject","classify_globs":[
             {"glob":"pyproject-alt.toml","role":"config","build_class":"verify"}],
             "wrappers":[],"canonical_templates":{"verify":["-m","pytest"]},"command_names":{},
             "discovery_templates":{},"discovery":"pyproject","log_parser":"pyproject",
             "coverage_parser":"cobertura","enabled":true}
            """;

    private static final String PYPROJECT_SECOND_RECORD = """
            {"build_system_id":"uv","served_domain":"pyproject","classify_globs":[
             {"glob":"pyproject.toml","role":"config","build_class":"verify"}],
             "wrappers":[],"canonical_templates":{"verify":["-m","pytest"]},"command_names":{},
             "discovery_templates":{},"discovery":"pyproject","log_parser":"pyproject",
             "coverage_parser":"cobertura","enabled":true}
            """;

    private static BuildSystemRecords records(String entry) {
        var catalogue = "{\"format_version\":1,\"records\":[" + entry + "],\"retired\":[]}";
        return BuildSystemRecords.parse(catalogue.getBytes(UTF_8), "build-systems.json",
                BuildSystemRecords.compiledRegistries());
    }
}
