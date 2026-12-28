/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.catalogue;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaResource;

/**
 * Domain Extensions § One Mechanism: every shipped catalogue resource of {@code pm-runtime} and every schema the
 * module's {@code src/main} names by class path is named in the module's native-image resource configuration, so the
 * native binary can read it in place. The schema list is derived from the loading sites by scanning {@code src/main/java}
 * for {@code *.schema.json} literals.
 */
@DisplayName("Runtime catalogue native-image registration")
class CatalogueNativeImageTest {

    private static final String CATALOGUES = "src/main/resources/catalogues";
    private static final String SOURCES = "src/main/java";
    private static final String RESOURCES = "src/main/resources";
    private static final String RESOURCE_CONFIG = "src/main/resources/META-INF/native-image/de.planmarshall/"
            + "pm-runtime-catalogues/resource-config.json";
    private static final Pattern SCHEMA_LITERAL = Pattern.compile("\"([^\"\\n]+\\.schema\\.json)\"");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^package\\s+([a-zA-Z0-9_.]+);");

    @Test
    @DisplayName("every shipped catalogue resource is named in the native-image resource configuration")
    void everyShippedCatalogueIsRegistered() throws Exception {
        var resources = shippedCatalogues();
        var missing = unregistered(resources, includes());

        assertFalse(resources.isEmpty(), "The shipped catalogue population is not empty");
        assertTrue(missing.isEmpty(), "Every shipped catalogue resource is registered");
    }

    @Test
    @DisplayName("every schema literal in src/main names a registered resource; the module names none today, so the"
            + " scan itself is proven by the planted source")
    void everyLoadedSchemaIsRegistered() throws Exception {
        var missing = unregistered(loadedSchemas(Path.of(SOURCES), Path.of(RESOURCES)), includes());

        assertTrue(missing.isEmpty(), "Every loaded schema is registered");
    }

    @Test
    @DisplayName("the schema scan finds the literals of a planted source and reports them as unregistered")
    void scanFindsThePlantedSchemaLiterals(@TempDir Path planted) throws Exception {
        // the package, the file names and the two spellings of a literal are the shapes the scan reads
        var sources = Files.createDirectories(planted.resolve("java/de/planmarshall/runtime/planted"));
        var resources = Files.createDirectories(planted.resolve("resources/de/planmarshall/runtime/planted"));
        Files.writeString(resources.resolve("bare-v1.schema.json"), "{}");
        Files.writeString(resources.resolve("full-v1.schema.json"), "{}");
        Files.writeString(sources.resolve("Planted.java"), """
                package de.planmarshall.runtime.planted;

                final class Planted {
                    static final String BARE = "bare-v1.schema.json";
                    static final String FULL = "de/planmarshall/runtime/planted/full-v1.schema.json";
                    static final String NOT_SHIPPED = "absent-v1.schema.json";
                }
                """);
        var expected = List.of("de/planmarshall/runtime/planted/bare-v1.schema.json",
                "de/planmarshall/runtime/planted/full-v1.schema.json");

        var found = loadedSchemas(planted.resolve("java"), planted.resolve("resources"));

        assertAll("the scan over the planted source",
                () -> assertEquals(expected, found, "Both spellings of a shipped schema are found"),
                () -> assertEquals(expected, unregistered(found, includes()),
                        "A found schema without a registration is reported"));
    }

    @Test
    @DisplayName("matched control: the real listing passes and an unregistered resource is reported")
    void registeredResourcePassesAndUnregisteredIsReported() throws Exception {
        var includes = includes();
        var registered = unregistered(shippedCatalogues(), includes);
        var unregistered = unregistered(List.of("catalogues/not-shipped.json"), includes);

        assertTrue(registered.isEmpty(), "The real shipped listing is registered");
        assertTrue(unregistered.contains("catalogues/not-shipped.json"),
                "An unregistered resource is reported missing");
    }

    @Test
    @DisplayName("negative control: an unregistered loaded schema is reported")
    void unregisteredLoadedSchemaIsReported() throws Exception {
        var unregistered = unregistered(List.of("de/planmarshall/runtime/config/provider-v1.schema.json"),
                includes());

        assertTrue(unregistered.contains("de/planmarshall/runtime/config/provider-v1.schema.json"),
                "A schema loaded without a registration line is reported");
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
    @DisplayName("every include names an existing shipped catalogue or schema resource")
    void everyIncludeNamesAShippedResource() throws Exception {
        var resources = new ArrayList<String>(shippedCatalogues());
        resources.addAll(shippedSchemas());
        var stale = includes().stream().filter(pattern -> resources.stream()
                .noneMatch(Pattern.compile(pattern).asMatchPredicate())).toList();

        assertTrue(stale.isEmpty(), "Every include matches a shipped resource");
    }

    private static List<String> shippedCatalogues() throws IOException {
        var resources = new ArrayList<String>();
        try (var entries = Files.list(Path.of(CATALOGUES))) {
            entries.filter(path -> path.toString().endsWith(".json")).sorted()
                    .forEach(path -> resources.add("catalogues/" + path.getFileName()));
        }
        return resources;
    }

    private static List<String> shippedSchemas() throws IOException {
        var schemas = new ArrayList<String>();
        try (var entries = Files.walk(Path.of(RESOURCES))) {
            entries.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".schema.json"))
                    .sorted()
                    .forEach(path -> schemas.add(Path.of(RESOURCES).relativize(path).toString().replace('\\', '/')));
        }
        return schemas;
    }

    private static List<String> loadedSchemas(Path sourceRoot, Path resourceRoot) throws IOException {
        var schemas = new TreeSet<String>();
        try (var sources = Files.walk(sourceRoot)) {
            for (var file : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                var text = Files.readString(file);
                var packageName = PACKAGE.matcher(text);
                var packagePath = packageName.find() ? packageName.group(1).replace('.', '/') : "";
                var matcher = SCHEMA_LITERAL.matcher(text);
                while (matcher.find()) {
                    var literal = matcher.group(1);
                    var resolved = literal.contains("/") ? literal : packagePath + "/" + literal;
                    if (Files.isRegularFile(resourceRoot.resolve(resolved))) {
                        schemas.add(resolved);
                    }
                }
            }
        }
        return List.copyOf(schemas);
    }

    private static List<String> includes() throws IOException {
        var config = SchemaResource.object(SchemaResource.parse(
                Files.readString(Path.of(RESOURCE_CONFIG), StandardCharsets.UTF_8)));
        var resources = SchemaResource.object(config.get("resources"));
        return SchemaResource.array(resources.get("includes")).stream()
                .map(entry -> String.valueOf(SchemaResource.object(entry).get("pattern"))).toList();
    }
}
