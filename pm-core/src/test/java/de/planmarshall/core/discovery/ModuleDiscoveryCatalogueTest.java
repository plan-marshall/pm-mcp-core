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
        var record = SchemaResource.text("buildsystem/build-system.json")
                .replace("\"build_system_id\": \"maven\"", "\"build_system_id\": \"mvnd\"");
        var catalogue = "{\"format_version\":1,\"records\":[" + record + "],\"retired\":[]}";
        var records = BuildSystemRecords.parse(catalogue.getBytes(UTF_8), "build-systems.json",
                BuildSystemRecords.compiledRegistries());

        var outcome = ModuleDiscovery.discover(new WorkspaceRoots(root, Set.of()), root, List::of, records);

        assertInstanceOf(DiscoveryOutcome.Discovered.class, outcome, "The enrolled root is discovered");
        var module = ((DiscoveryOutcome.Discovered) outcome).snapshot().module("app").orElseThrow();
        assertAll(
                () -> assertTrue(module.hasBuildSystem("mvnd"), "The module carries the record id"),
                () -> assertFalse(module.hasBuildSystem("maven"), "The module carries no compiled parser id"));
    }
}
