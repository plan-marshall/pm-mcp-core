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
 * Domain Extensions § One Mechanism: every shipped catalogue resource of this module and every schema the module's
 * validators read by class path name is named in the module's native-image resource configuration, so the native binary
 * can read it in place.
 */
@DisplayName("Catalogue native-image registration")
class CatalogueNativeImageTest {

    private static final String CATALOGUES = "src/main/resources/catalogues";
    private static final String RESOURCE_CONFIG = "src/main/resources/META-INF/native-image/de.planmarshall/"
            + "pm-core-catalogues/resource-config.json";
    private static final List<String> SCHEMAS = List.of(
            "de/planmarshall/core/buildsystem/build-system-v1.schema.json",
            "de/planmarshall/core/domain/domain-descriptor-v1.schema.json",
            "de/planmarshall/core/store/job-record.schema.json");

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
        var missing = unregistered(resources, includes());

        assertFalse(resources.isEmpty(), "The shipped catalogue population is not empty");
        assertTrue(missing.isEmpty(), "Every shipped catalogue resource is registered");
    }

    @Test
    @DisplayName("every schema the module's validators read is named in the native-image resource configuration")
    void everySchemaIsRegistered() throws Exception {
        var missing = unregistered(SCHEMAS, includes());

        assertTrue(missing.isEmpty(), "Every schema the module's validators read is registered");
    }

    @Test
    @DisplayName("matched control: a registered resource passes and an unregistered one is reported")
    void registeredResourcePassesAndUnregisteredIsReported() throws Exception {
        var includes = includes();
        var registered = unregistered(List.of("catalogues/review-bots.json"), includes);
        var unregistered = unregistered(List.of("catalogues/not-shipped.json"), includes);

        assertTrue(registered.isEmpty(), "A registered resource is not reported missing");
        assertTrue(unregistered.contains("catalogues/not-shipped.json"),
                "An unregistered resource is reported missing");
    }

    private static List<String> unregistered(List<String> resources, List<String> includes) {
        var missing = new ArrayList<String>();
        for (var resource : resources) {
            if (includes.stream().noneMatch(pattern -> Pattern.compile(pattern).matcher(resource).matches())) {
                missing.add(resource);
            }
        }
        return missing;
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
    @DisplayName("every resource include names an existing shipped catalogue or schema resource")
    void everyIncludeNamesAShippedResource() throws Exception {
        var resources = new ArrayList<String>();
        try (var entries = Files.list(Path.of(CATALOGUES))) {
            entries.filter(path -> path.toString().endsWith(".json")).sorted()
                    .forEach(path -> resources.add("catalogues/" + path.getFileName()));
        }
        resources.addAll(SCHEMAS);
        var stale = includes().stream().filter(pattern -> resources.stream()
                .noneMatch(Pattern.compile(pattern).asMatchPredicate())).toList();

        assertTrue(stale.isEmpty(), "Every include matches a shipped catalogue or schema");
    }

    private static List<String> includes() throws IOException {
        var config = SchemaResource.object(SchemaResource.parse(
                Files.readString(Path.of(RESOURCE_CONFIG), StandardCharsets.UTF_8)));
        var resources = SchemaResource.object(config.get("resources"));
        return SchemaResource.array(resources.get("includes")).stream()
                .map(entry -> String.valueOf(SchemaResource.object(entry).get("pattern"))).toList();
    }
}
