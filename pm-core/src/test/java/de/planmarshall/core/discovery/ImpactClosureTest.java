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
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.architecture.PathAttributionMerge;
import de.planmarshall.core.domain.DiscoveredModuleFacts;

/**
 * The repository-wide test-module selection of the impact closure (Domain Extensions § Architecture Query Resources,
 * {@code impact}): the selection is linear in the modules and tracked paths.
 */
@EnableGeneratorController
@DisplayName("The impact closure's repository-wide test selection")
class ImpactClosureTest {

    private static String moduleId() {
        return Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT);
    }

    private static DiscoveredModuleFacts module(String id, String path) {
        return DiscoveredModuleFacts.builder()
                .moduleId(id)
                .path(path)
                .packaging("jar")
                .declaredDependencies(List.of())
                .buildSystems(Set.of("maven"))
                .testDirectoryPresent(true)
                .files(Set.of())
                .coordinates(Map.of())
                .parent(null)
                .componentRefs(List.of())
                .descriptorHash("a".repeat(64))
                .build();
    }

    @Test
    @DisplayName("selects the sentinel over many modules and many tracked paths within the time bound")
    void selectsTheSentinelLinearly() {
        var moduleCount = 200;
        var pathCount = 15_000;
        var modules = new ArrayList<DiscoveredModuleFacts>(moduleCount);
        for (var index = 0; index < moduleCount; index++) {
            var id = "m" + index;
            modules.add(module(id, "services/" + id));
        }
        var tracked = new LinkedHashSet<String>(pathCount + 1);
        for (var index = 0; index < pathCount; index++) {
            var moduleIndex = index % moduleCount;
            tracked.add("services/m" + moduleIndex + "/src/main/java/File" + index + ".java");
        }
        var sentinel = "services/m" + (moduleCount - 1) + "/src/test/java/NamingTest.java";
        tracked.add(sentinel);

        var repositoryWide = assertTimeoutPreemptively(Duration.ofSeconds(3),
                () -> ImpactClosure.repositoryWideTestModules(List.copyOf(modules), Set.copyOf(tracked)),
                "Selection must be linear in modules and paths");

        assertEquals(List.of("m" + (moduleCount - 1)), repositoryWide,
                "The module carrying the suffix test is the sentinel");
    }

    @Test
    @DisplayName("preserves significant whitespace in module path identities")
    void preservesSignificantWhitespaceInModulePaths() {
        var id = moduleId();
        var module = module(id, " app");
        var tracked = Set.of(" app/test/NamingTest.java");

        var repositoryWide = ImpactClosure.repositoryWideTestModules(List.of(module), tracked);

        assertAll("A module path with a leading space keeps its identity",
                () -> assertTrue(repositoryWide.contains(id),
                        "The module with the leading space is selected"),
                () -> assertTrue(ImpactClosure.isRepositoryWideTestModule(module, List.of(module), tracked),
                        "The predicate selects the module with the leading space"));
    }

    @Test
    @DisplayName("attributes a claimed test path to the claimed module, not the enclosing module")
    void attributesAClaimedTestPathToTheClaimedModule() {
        var rootId = moduleId();
        var appId = moduleId();
        var fixturesId = moduleId();
        var modules = List.of(
                module(rootId, "."),
                module(appId, "services/app"),
                module(fixturesId, "fixtures"));
        var table = new PathAttributionMerge.AttributionTable(
                List.of(new PathAttributionMerge.ActivePathClaim("services/app/fixtures", fixturesId,
                        List.of("docs"))),
                List.of(), List.of());
        var roots = new LinkedHashMap<String, String>();
        roots.put(".", rootId);
        roots.put("services/app", appId);
        roots.put("fixtures", fixturesId);
        var owning = OwningModule.of(roots, table);
        var tracked = Set.of("services/app/fixtures/src/test/java/NamingTest.java");

        var repositoryWide = ImpactClosure.repositoryWideTestModules(modules, tracked, null, owning);

        assertAll("The path claim decides the owner of the test path",
                () -> assertTrue(repositoryWide.contains(fixturesId),
                        "The claimed module is selected as repository-wide"),
                () -> assertFalse(repositoryWide.contains(appId),
                        "The enclosing module is not selected"),
                () -> assertFalse(repositoryWide.contains(rootId),
                        "The root module is not selected"));
    }
}
