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
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.config.ConfigFileReader;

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
 * schema is itself a failure. The reason of the exemptions is guarded as well: a class of this module's
 * {@code src/main} that uses the accessor (a call, a method reference, a read of its field), names an exempt schema
 * outside the two name-only files, or opens a class-path resource in one of those files is a failure.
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
    private static final String ACCESSOR_OWNER = "ConfigFileReader.java";
    private static final Pattern ACCESSOR_NAME = Pattern.compile("\\bschemaResource\\b");
    /**
     * Contract fixture: the occurrences of the accessor's name that are its own declaration in
     * {@code ConfigFileReader} (the field, the constructor parameter, the assignment's two sides, the accessor and
     * its return). Any further occurrence there, and any occurrence in another class, is a use.
     */
    private static final long ACCESSOR_DECLARATION_TOKENS = 6;
    /**
     * Contract fixture: the {@code src/main} files that name an exempt schema, each as a value and never as a
     * resource it opens: the enum constants of {@code ConfigFileReader.Kind} and the owner labels of
     * {@code CompiledDefaults}.
     */
    private static final List<String> NAME_ONLY_FILES = List.of("CompiledDefaults.java", ACCESSOR_OWNER);
    private static final Pattern RESOURCE_LOADER = Pattern.compile("getResource|getSystemResource|ClassLoader");

    /**
     * The resource names of the schemas the scan finds and no {@code src/main} class loads, each with the reason it
     * is not registered. The names are derived from {@code ConfigFileReader.Kind}: every kind names its schema as
     * the value of its accessor, and {@code CompiledDefaults} names the same files as owner labels; neither opens
     * the resource.
     */
    private static final Map<String, String> EXEMPT_SCHEMAS = Arrays.stream(ConfigFileReader.Kind.values())
            .collect(Collectors.toMap(ConfigFileReader.Kind::schemaResource, _ -> ACCESSOR_ONLY,
                    (first, _) -> first, TreeMap::new));

    /**
     * The closed list of the schema literals in {@code src/main} that name no file of this module, each with the
     * source that holds it. The one entry is {@code CompiledDefaults.MACHINE_CONFIG_SCHEMA}, the owner label of the
     * schema {@code pm-runtime} ships. A further one is a misspelled or moved schema until it is listed here with
     * its reason.
     */
    private static final List<String> UNSHIPPED_LITERALS =
            List.of("CompiledDefaults.java: de/planmarshall/core/config/machine-config.schema.json");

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

    @Test
    @DisplayName("a schema literal that names no shipped file is accepted only from the closed list")
    void unshippedLiteralsAreTheClosedList() throws Exception {
        var unshipped = unshippedLiterals(Path.of(SOURCES), Path.of(RESOURCES));

        assertEquals(UNSHIPPED_LITERALS, unshipped, "Only the listed literals name no shipped schema");
    }

    @Test
    @DisplayName("negative control: a planted literal that names no shipped file is reported, a shipped one is not")
    void plantedUnshippedLiteralIsReported(@TempDir Path planted) throws Exception {
        // the package, the file names and the two spellings of a literal are the shapes the scan reads
        var sources = Files.createDirectories(planted.resolve("java/de/planmarshall/core/planted"));
        var resources = Files.createDirectories(planted.resolve("resources/de/planmarshall/core/planted"));
        Files.writeString(resources.resolve("shipped-v1.schema.json"), "{}");
        Files.writeString(sources.resolve("Planted.java"), """
                package de.planmarshall.core.planted;

                final class Planted {
                    static final String SHIPPED = "shipped-v1.schema.json";
                    static final String MISSPELLED = "shiped-v1.schema.json";
                    static final String ELSEWHERE = "de/planmarshall/core/other/shipped-v1.schema.json";
                }
                """);

        var unshipped = unshippedLiterals(planted.resolve("java"), planted.resolve("resources"));

        assertEquals(List.of("Planted.java: de/planmarshall/core/other/shipped-v1.schema.json",
                        "Planted.java: de/planmarshall/core/planted/shiped-v1.schema.json"), unshipped,
                "The two literals without a file are reported");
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
    @DisplayName("no src/main class reads the accessor or loads a schema that is exempt as read by tests only")
    void noMainSourceBreaksTheReasonOfTheExemptions() throws Exception {
        var breaches = new ArrayList<String>();
        var naming = new TreeSet<String>();
        try (var sources = Files.walk(Path.of(SOURCES))) {
            for (var file : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                var name = file.getFileName().toString();
                var text = Files.readString(file);
                breaches.addAll(exemptionBreaches(name, text, EXEMPT_SCHEMAS.keySet()));
                if (namesAnExemptSchema(text, EXEMPT_SCHEMAS.keySet())) {
                    naming.add(name);
                }
            }
        }

        assertAll("The reason of the accessor-only exemptions",
                () -> assertEquals(NAME_ONLY_FILES, List.copyOf(naming),
                        "The name-only files are the ones that name them"),
                () -> assertEquals(List.of(), breaches, "No src/main source reads or loads an exempt schema"));
    }

    static Stream<Arguments> plantedBreaches() {
        var schema = "\"de/planmarshall/core/config/config-project.schema.json\"";
        return Stream.of(
                Arguments.of("an ordinary call", "Planted.java", "var name = kind.schemaResource();",
                        "Planted.java: uses the accessor's name 1 time(s), its declaration accounts for 0"),
                Arguments.of("a method reference", "Planted.java", "kinds.map(Kind::schemaResource).toList();",
                        "Planted.java: uses the accessor's name 1 time(s), its declaration accounts for 0"),
                Arguments.of("a call with whitespace", "Planted.java", "kind . schemaResource ();",
                        "Planted.java: uses the accessor's name 1 time(s), its declaration accounts for 0"),
                Arguments.of("a use beside the declaration", ACCESSOR_OWNER,
                        "schemaResource ".repeat((int) ACCESSOR_DECLARATION_TOKENS) + "open(schemaResource);",
                        ACCESSOR_OWNER + ": uses the accessor's name 7 time(s), its declaration accounts for 6"),
                Arguments.of("a literal in another class", "Planted.java", "var label = " + schema + ";",
                        "Planted.java: names an exempt schema outside the name-only files"),
                Arguments.of("a load in a name-only file", "CompiledDefaults.java",
                        "var in = getClass().getResourceAsStream(" + schema + ");",
                        "CompiledDefaults.java: names an exempt schema and opens a class-path resource"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("plantedBreaches")
    @DisplayName("negative control: a planted read of the accessor or load of an exempt schema is reported")
    void plantedBreachIsReported(String label, String fileName, String text, String expected) {
        var breaches = exemptionBreaches(fileName, text, EXEMPT_SCHEMAS.keySet());

        assertEquals(List.of(expected), breaches, "The planted source is reported as a breach");
    }

    @Test
    @DisplayName("matched control: a name-only file that names an exempt schema as a label is not reported")
    void labelInNameOnlyFileIsNotReported() {
        var text = "private static final String PROJECT_SCHEMA = \"config-project.schema.json\";";

        var breaches = exemptionBreaches("CompiledDefaults.java", text, EXEMPT_SCHEMAS.keySet());

        assertEquals(List.of(), breaches, "A label in a name-only file is no breach");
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

    private static boolean namesAnExemptSchema(String text, Collection<String> exemptNames) {
        return exemptNames.stream().map(name -> name.substring(name.lastIndexOf('/') + 1)).anyMatch(text::contains);
    }

    /**
     * What makes the reason of the exemptions false in one source of {@code src/main}: a use of the accessor's name
     * beyond its declaration (a call, a method reference, a read of the field), an exempt schema named outside the
     * name-only files, or a name-only file that also opens a class-path resource.
     */
    private static List<String> exemptionBreaches(String fileName, String text, Collection<String> exemptNames) {
        var breaches = new ArrayList<String>();
        long tokens = ACCESSOR_NAME.matcher(text).results().count();
        long declared = ACCESSOR_OWNER.equals(fileName) ? ACCESSOR_DECLARATION_TOKENS : 0;
        if (tokens != declared) {
            breaches.add(fileName + ": uses the accessor's name " + tokens + " time(s), its declaration accounts for "
                    + declared);
        }
        if (namesAnExemptSchema(text, exemptNames)) {
            if (!NAME_ONLY_FILES.contains(fileName)) {
                breaches.add(fileName + ": names an exempt schema outside the name-only files");
            } else if (RESOURCE_LOADER.matcher(text).find()) {
                breaches.add(fileName + ": names an exempt schema and opens a class-path resource");
            }
        }
        return breaches;
    }

    /** @return every schema literal of the sources that resolves to no file below the resources, with its file */
    private static List<String> unshippedLiterals(Path sourceRoot, Path resourceRoot) throws IOException {
        var unshipped = new TreeSet<String>();
        try (var sources = Files.walk(sourceRoot)) {
            for (var file : sources.filter(path -> path.toString().endsWith(".java")).toList()) {
                var text = Files.readString(file);
                var packageName = PACKAGE.matcher(text);
                var packagePath = packageName.find() ? packageName.group(1).replace('.', '/') : "";
                var matcher = SCHEMA_LITERAL.matcher(text);
                while (matcher.find()) {
                    var literal = matcher.group(1);
                    var resolved = literal.contains("/") ? literal : packagePath + "/" + literal;
                    if (!Files.isRegularFile(resourceRoot.resolve(resolved))) {
                        unshipped.add(file.getFileName() + ": " + resolved);
                    }
                }
            }
        }
        return List.copyOf(unshipped);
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
