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
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;

/**
 * Domain Extensions § One Mechanism: every shipped catalogue resource of this module and every schema a class of the
 * module's {@code src/main} loads by class path name is named in the module's native-image resource configuration, so
 * the native binary can read it in place. The schema list is derived by scanning {@code src/main/java} for
 * {@code *.schema.json} literals; a literal that names no resource of this module (such as
 * {@code CompiledDefaults.MACHINE_CONFIG_SCHEMA}, the owner label of {@code pm-runtime}'s schema) is not a resource of
 * this module and is skipped.
 * <p>
 * The scan cannot tell a literal a class loads from one a class only names. A schema the scan finds and no
 * {@code src/main} class loads is exempt from the registration through {@link #EXEMPT_SCHEMAS}, which maps its resource
 * name to the reason; every other schema the scan finds stays owed, so the guard is red for an unregistered schema
 * that carries no exemption. An exemption that names no shipped schema, carries no reason or names a registered
 * schema is itself a failure, and so is a class of this module's {@code src/main} that reads the accessor the
 * exemptions' reason calls test-only.
 */
@DisplayName("Catalogue native-image registration")
class CatalogueNativeImageTest {

    private static final String CATALOGUES = "src/main/resources/catalogues";
    private static final String SOURCES = "src/main/java";
    private static final String RESOURCES = "src/main/resources";
    private static final String RESOURCE_CONFIG = "src/main/resources/META-INF/native-image/de.planmarshall/"
            + "pm-core-catalogues/resource-config.json";
    private static final Pattern SCHEMA_LITERAL = Pattern.compile("\"([^\"\\n]+\\.schema\\.json)\"");
    private static final Pattern PACKAGE = Pattern.compile("(?m)^package\\s+([a-zA-Z0-9_.]+);");
    private static final String ACCESSOR_ONLY =
            "read through the public accessor Kind.schemaResource() by tests only";
    /** A read of the accessor or of its field from outside the enum's own constructor assignment. */
    private static final Pattern ACCESSOR_READ = Pattern.compile("(?<!this)\\.schemaResource\\b");
    private static final Pattern ACCESSOR_DECLARATION = Pattern.compile("String\\s+schemaResource\\s*\\(\\s*\\)");

    /**
     * Contract fixture: the resource names of the schemas the scan finds and no {@code src/main} class loads, each
     * with the reason it is not registered. {@code ConfigFileReader.Kind} names the three configuration schemas as
     * the value of its accessor and {@code CompiledDefaults} as owner labels; neither opens the resource.
     */
    private static final Map<String, String> EXEMPT_SCHEMAS = new TreeMap<>(Map.of(
            "de/planmarshall/core/config/config-project.schema.json", ACCESSOR_ONLY,
            "de/planmarshall/core/config/config-workflow.schema.json", ACCESSOR_ONLY,
            "de/planmarshall/core/config/local-config.schema.json", ACCESSOR_ONLY));

    @Test
    @DisplayName("every shipped catalogue resource is named in the native-image resource configuration")
    void everyShippedCatalogueIsRegistered() throws Exception {
        var resources = shippedCatalogues();
        var missing = unregistered(resources, includes());

        assertFalse(resources.isEmpty(), "The shipped catalogue population is not empty");
        assertTrue(missing.isEmpty(), "Every shipped catalogue resource is registered");
    }

    @Test
    @DisplayName("every schema literal in src/main names a registered resource unless it is exempt with a reason")
    void everyLoadedSchemaIsRegistered() throws Exception {
        var loaded = loadedSchemas(EXEMPT_SCHEMAS);
        var missing = unregistered(loaded, includes());

        assertFalse(loaded.isEmpty(), "The derived schema population is not empty");
        assertTrue(missing.isEmpty(), "Every loaded schema is registered");
    }

    static Stream<String> exemptSchemas() {
        return EXEMPT_SCHEMAS.keySet().stream();
    }

    @Test
    @DisplayName("every exemption names a shipped schema and carries a non-blank reason")
    void everyExemptionNamesAShippedSchemaWithAReason() throws Exception {
        var shipped = shippedSchemas();
        var notShipped = EXEMPT_SCHEMAS.keySet().stream().filter(name -> !shipped.contains(name)).toList();
        var withoutReason = EXEMPT_SCHEMAS.entrySet().stream().filter(entry -> entry.getValue().isBlank())
                .map(Map.Entry::getKey).toList();

        assertAll("The exemptions of the registration guard",
                () -> assertFalse(EXEMPT_SCHEMAS.isEmpty(), "The exemption population is not empty"),
                () -> assertTrue(notShipped.isEmpty(), "Every exempt name is a shipped schema"),
                () -> assertTrue(withoutReason.isEmpty(), "Every exemption carries a non-blank reason"));
    }

    @Test
    @DisplayName("no class of src/main reads the accessor whose schemas are exempt as read by tests only")
    void noMainClassReadsTheAccessorOfTheExemptSchemas() throws Exception {
        var readers = new ArrayList<String>();
        var declarations = new ArrayList<String>();
        try (var sources = Files.walk(Path.of(SOURCES))) {
            for (var file : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                var text = Files.readString(file);
                if (ACCESSOR_DECLARATION.matcher(text).find()) {
                    declarations.add(file.getFileName().toString());
                }
                if (ACCESSOR_READ.matcher(text).find()) {
                    readers.add(file.getFileName().toString());
                }
            }
        }

        assertAll("The reason of the accessor-only exemptions",
                () -> assertEquals(List.of("ConfigFileReader.java"), declarations,
                        "The accessor is declared in ConfigFileReader"),
                () -> assertEquals(List.of(), readers, "No src/main class reads the accessor"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("exemptSchemas")
    @DisplayName("negative control: a schema whose exemption is dropped is reported as unregistered")
    void droppedExemptionIsReported(String exempt) throws Exception {
        var reduced = new TreeMap<>(EXEMPT_SCHEMAS);
        reduced.remove(exempt);
        var includes = includes();

        assertAll("The exemption of " + exempt,
                () -> assertFalse(unregistered(loadedSchemas(EXEMPT_SCHEMAS), includes).contains(exempt),
                        "An exempt schema is not reported missing"),
                () -> assertTrue(unregistered(loadedSchemas(reduced), includes).contains(exempt),
                        "A schema without its exemption is reported"));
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

    @Test
    @DisplayName("negative control: a loaded schema left out of the configuration is reported")
    void loadedSchemaWithoutRegistrationIsReported() throws Exception {
        var loaded = loadedSchemas(EXEMPT_SCHEMAS);
        var first = loaded.getFirst();
        var includes = includes();
        var firstPattern = Pattern.compile(includes.stream()
                .filter(pattern -> Pattern.compile(pattern).matcher(first).matches())
                .findFirst().orElseThrow());
        var reduced = includes.stream().filter(pattern -> !firstPattern.pattern().equals(pattern)).toList();

        assertTrue(unregistered(loaded, reduced).contains(first),
                "A loaded schema with no include is reported");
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

    private static List<String> loadedSchemas(Map<String, String> exemptions) throws IOException {
        var schemas = new TreeSet<String>();
        try (var sources = Files.walk(Path.of(SOURCES))) {
            for (var file : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                var text = Files.readString(file);
                var packageName = PACKAGE.matcher(text);
                var packagePath = packageName.find() ? packageName.group(1).replace('.', '/') : "";
                var matcher = SCHEMA_LITERAL.matcher(text);
                while (matcher.find()) {
                    var literal = matcher.group(1);
                    var resolved = literal.contains("/") ? literal : packagePath + "/" + literal;
                    if (!exemptions.containsKey(resolved) && Files.isRegularFile(Path.of(RESOURCES, resolved))) {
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
