/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.catalogue;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;

/**
 * Domain Extensions § One Mechanism: every shipped catalogue resource of this module is named in the module's
 * native-image resource configuration, so the native binary can read it in place.
 */
@DisplayName("Catalogue native-image registration")
class CatalogueNativeImageTest {

    private static final String CATALOGUES = "src/main/resources/catalogues";
    private static final String RESOURCE_CONFIG = "src/main/resources/META-INF/native-image/de.planmarshall/"
            + "pm-core-catalogues/resource-config.json";
    /** PLAN-AR-15 deliverable 2(d): this catalogue's registration is owed to plan-marshall-mcp. */
    private static final List<String> OWED_OUTSIDE = List.of("catalogues/build-systems.json");

    @Test
    @DisplayName("every shipped catalogue resource is named in the native-image resource configuration")
    void everyShippedCatalogueIsRegistered() throws Exception {
        var root = Path.of(CATALOGUES);
        assertTrue(Files.isDirectory(root), "The module ships a catalogues directory");
        var resources = new ArrayList<String>();
        try (var entries = Files.list(root)) {
            entries.filter(path -> path.toString().endsWith(".json")).sorted()
                    .forEach(path -> resources.add("catalogues/" + path.getFileName()));
        }
        var included = includes();
        var missing = new ArrayList<String>();
        for (var resource : resources) {
            if (OWED_OUTSIDE.contains(resource)) {
                continue;
            }
            if (included.stream().noneMatch(pattern -> Pattern.compile(pattern).matcher(resource)
                    .matches())) {
                missing.add(resource);
            }
        }

        assertFalse(resources.isEmpty(), "The shipped catalogue population is not empty");
        assertTrue(missing.isEmpty(), "Every shipped catalogue resource is registered: " + missing);
    }

    @Test
    @DisplayName("the server-template catalogue resource is named in the resource configuration")
    void serverTemplateCatalogueIsRegistered() throws Exception {
        var included = includes();

        assertTrue(included.stream().anyMatch(pattern -> Pattern.compile(pattern)
                        .matcher("catalogues/server-templates.json").matches()),
                "server-templates.json is named in the resource config");
    }

    @Test
    @DisplayName("every resource include names an existing shipped catalogue")
    void everyIncludeNamesAShippedCatalogue() throws Exception {
        var resources = new ArrayList<String>();
        try (var entries = Files.list(Path.of(CATALOGUES))) {
            entries.filter(path -> path.toString().endsWith(".json")).sorted()
                    .forEach(path -> resources.add("catalogues/" + path.getFileName()));
        }
        var stale = includes().stream().filter(pattern -> resources.stream()
                .noneMatch(Pattern.compile(pattern).asMatchPredicate())).toList();

        assertTrue(stale.isEmpty(), "Every resource include matches a shipped catalogue: " + stale);
    }

    private static List<String> includes() throws IOException {
        var config = SchemaResource.object(SchemaResource.parse(
                Files.readString(Path.of(RESOURCE_CONFIG), StandardCharsets.UTF_8)));
        var resources = SchemaResource.object(config.get("resources"));
        return SchemaResource.array(resources.get("includes")).stream()
                .map(entry -> String.valueOf(SchemaResource.object(entry).get("pattern"))).toList();
    }
}
