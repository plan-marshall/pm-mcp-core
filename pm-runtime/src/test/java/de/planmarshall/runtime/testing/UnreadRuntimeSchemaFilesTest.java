/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.testing;

import static java.util.stream.Collectors.toCollection;
import static java.util.stream.Collectors.toSet;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.MalformedInputException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;

/**
 * The schema files of this module that neither a codec nor a parity test reads. ADR 018 places a codec-less block
 * beside the store that holds it, and every such file is still a schema a reader will rely on, so each one is pinned
 * here by the rules a reader relies on: it parses with duplicate members refused, every {@code required} name is a
 * member of {@code properties} (of the same object or of an enclosing one), every local {@code $ref} resolves, its
 * {@code $id} is an {@code https} URI that no other schema file of the module repeats, the top-level object is closed,
 * and {@code format_version} is the constant {@code 1} wherever the file declares it.
 * <p>
 * The table is derived rather than copied: the {@code *.schema.json} files below {@code src/main/resources} of
 * {@code pm-runtime} minus the files a parity test reads must equal the table's keys, and a file's name may occur in no
 * other {@code src/test/java} source and in no {@code src/test/resources} file except the deviation pin of the credential
 * file under {@code credentials}. A plan that builds a reader therefore moves its file out of the table, and a new schema
 * file that nothing reads cannot go unlisted. The naming guard matches the bare file name as a substring: a text block in
 * a {@code .java} source is scanned because the whole file text is read, and a name assembled at run time from pieces is
 * out of its reach. A matched control runs the same checks over deliberately broken documents, so a check that stopped
 * reporting cannot pass as a green run.
 */
@DisplayName("The unread runtime schema files are well-formed")
class UnreadRuntimeSchemaFilesTest {

    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final Path TEST_SOURCES = Path.of("src/test/java");
    private static final Path TEST_RESOURCES = Path.of("src/test/resources");
    private static final String BASE = "de/planmarshall/runtime";

    /** The schema files a parity test reads; they are not cases of this class. */
    private static final Set<String> TESTED = Set.of(
            BASE + "/config/machine-config.schema.json",
            BASE + "/config/provider-v1.schema.json",
            BASE + "/credentials/credential-file.schema.json",
            BASE + "/launch/harnesses.schema.json",
            BASE + "/credentials/credential-store-move.schema.json",
            BASE + "/job/launch-report.schema.json",
            BASE + "/job/project-script-input-v1.schema.json",
            BASE + "/kit/kit-epic-selection.schema.json",
            BASE + "/kit/kit-registry.schema.json",
            BASE + "/kit/kit-vocabulary.schema.json",
            BASE + "/lsp/language-server-v1.schema.json");

    /**
     * The test classes that may name an unread schema file, as paths below {@code src/test/java}: this class lists
     * every file, the deviation pin names its own file to assert the difference between the file store and the
     * schema, and the per-kind format-version pin names every schema of the module to pin its version and digest (it
     * reads bytes and asserts no schema semantics), as does its list of first digests among the test resources. None is a parity test, so a parity test built by a later plan
     * still moves its file out of the table.
     */
    private static final Set<String> NAMING_ALLOWED = Set.of(
            BASE + "/testing/UnreadRuntimeSchemaFilesTest.java",
            BASE + "/credentials/CredentialFileSchemaDeviationTest.java",
            BASE + "/config/ConfigFileKindPinTest.java");
    private static final String FIRST_DIGESTS = "schema-first-digests.txt";

    /**
     * @param owner         who builds the reader the file waits for: a roadmap item, a named plan, an owner outside
     *                      this repository, or {@code none yet}
     * @param specification the specification part and lines that state the store
     * @param note          what the row owes where the file declares no {@code format_version}, otherwise empty
     */
    record Unread(String owner, String specification, String note) {
    }

    /** The files no codec and no parity test reads, with the row each one owes. */
    private static final Map<String, Unread> UNREAD = unreadTable();

    private static Map<String, Unread> unreadTable() {
        Map<String, Unread> table = new TreeMap<>();
        table.put(BASE + "/job/log-parser-facts-v1.schema.json",
                new Unread("the project_script job type (roadmap.adoc:443)",
                        "domain-extensions/05-recipes-and-extension-points.adoc:154-159",
                        "the facts sub-document of the job output declares no format_version"));
        table.put(BASE + "/job/project-script-output-v1.schema.json",
                new Unread("the project_script job type (roadmap.adoc:443)",
                        "domain-extensions/05-recipes-and-extension-points.adoc:144-148", ""));
        table.put(BASE + "/launch/host-tools.schema.json",
                new Unread("none yet", "store-schemas/12-machine-stores.adoc:110-121", ""));
        table.put(BASE + "/launch/install-records.schema.json",
                new Unread("none yet", "store-schemas/12-machine-stores.adoc:179-188", ""));
        table.put(BASE + "/security/web-devices.schema.json",
                new Unread("the device store of Milestone 11 (roadmap.adoc:763)",
                        "store-schemas/12-machine-stores.adoc:247-256", ""));
        table.put(BASE + "/start/login-environment.schema.json",
                new Unread("PLAN-V2-146", "store-schemas/12-machine-stores.adoc:210-218", ""));
        table.put(BASE + "/start/runtime.schema.json",
                new Unread("outside this repository: SocketBinding writes it, RuntimeRecord reads it",
                        "store-schemas/12-machine-stores.adoc:190-198", ""));
        table.put(BASE + "/start/upgrade.schema.json",
                new Unread("none yet", "store-schemas/12-machine-stores.adoc:200-208", ""));
        return Collections.unmodifiableMap(table);
    }

    static Stream<String> unreadFiles() {
        assertFalse(UNREAD.isEmpty(), "the unread table should name at least one file");
        return UNREAD.keySet().stream().sorted();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadFiles")
    @DisplayName("the file parses with duplicate members refused")
    void parsesWithoutDuplicateMembers(String resource) {
        assertEquals(List.of(), parseViolations(SchemaResource.text(resource)),
                "the file should parse as strict JSON");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadFiles")
    @DisplayName("every required name is declared in the file")
    void requiredNamesAreDeclared(String resource) {
        assertEquals(List.of(), requiredViolations(SchemaResource.load(resource)),
                "every required name should be declared");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadFiles")
    @DisplayName("every local reference resolves")
    void localReferencesResolve(String resource) {
        assertEquals(List.of(), referenceViolations(SchemaResource.load(resource)),
                "every local reference should resolve");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadFiles")
    @DisplayName("the id is an https URI")
    void idsAreHttpsUris(String resource) {
        assertEquals(List.of(), idViolations(SchemaResource.load(resource)),
                "the id should be an https URI");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadFiles")
    @DisplayName("the top-level object is closed")
    void topLevelObjectIsClosed(String resource) {
        assertEquals(List.of(), closedViolations(SchemaResource.load(resource)),
                "the top-level object should be closed");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadFiles")
    @DisplayName("format_version is version 1 where the file declares it")
    void formatVersionStaysOne(String resource) {
        var schema = SchemaResource.load(resource);
        var row = UNREAD.get(resource);

        assertAll(
                () -> assertEquals(List.of(), formatVersionViolations(schema),
                        "format_version should be the constant one"),
                () -> assertEquals(declaresFormatVersion(schema), row.note().isEmpty(),
                        "a file without format_version says so in its row"));
    }

    @Test
    @DisplayName("the declared ids are unique across every schema file")
    void idsAreUnique() throws Exception {
        var seen = new HashSet<String>();
        var duplicates = new TreeSet<String>();
        for (var resource : allSchemaFiles()) {
            if (SchemaResource.load(resource).get("$id") instanceof String id && !seen.add(id)) {
                duplicates.add(id);
            }
        }

        assertEquals(Set.of(), duplicates, "the schema ids should be unique across the module");
    }

    @Test
    @DisplayName("the table lists every schema file that no test reads")
    void tableCoversEveryUnreadFile() throws Exception {
        var shipped = allSchemaFiles();
        var listed = new TreeSet<>(UNREAD.keySet());
        listed.addAll(TESTED);

        assertEquals(shipped, listed, "a file that gains a reader moves out of the table");
    }

    @Test
    @DisplayName("every tested file is named by another test source")
    void testedFilesAreReadByAnotherTestClass() throws Exception {
        var sources = testSources();

        var missing = TESTED.stream()
                .filter(resource -> !occursIn(sources, fileName(resource)))
                .collect(toCollection(TreeSet::new));

        assertEquals(Set.of(), missing, "each tested file should occur in a test source");
    }

    @Test
    @DisplayName("no unread file is named by any other test source")
    void unreadFilesAreNamedByNoTestClass() throws Exception {
        var sources = testSources();

        var named = UNREAD.keySet().stream()
                .filter(resource -> occursIn(sources, fileName(resource)))
                .collect(toCollection(TreeSet::new));

        assertEquals(Set.of(), named, "an unread file should occur in no other source");
    }

    @Test
    @DisplayName("the matched control reports every broken document")
    void matchedControlReportsBrokenDocuments() {
        var valid = "{\"required\": [\"format_version\"], "
                + "\"properties\": {\"format_version\": {\"const\": 1}}, \"additionalProperties\": false}";
        var duplicateMember = "{\"kept\": true, \"kept\": false}";
        var undeclaredRequired = "{\"required\": [\"absent\"], \"properties\": {}}";
        var danglingReference = "{\"properties\": {\"item\": {\"$ref\": \"#/$defs/absent\"}}}";
        var resolvingReference = "{\"$defs\": {\"item\": {}}, "
                + "\"properties\": {\"item\": {\"$ref\": \"#/$defs/item\"}}}";
        var otherFormatVersion = "{\"required\": [\"format_version\"], "
                + "\"properties\": {\"format_version\": {\"const\": 2}}, \"additionalProperties\": false}";
        var fractionalFormatVersion = "{\"required\": [\"format_version\"], "
                + "\"properties\": {\"format_version\": {\"const\": 1.5}}, \"additionalProperties\": false}";
        var openObject = "{\"additionalProperties\": true}";
        var emptyTokenReference = "{\"$defs\": {\"item\": {}}, "
                + "\"properties\": {\"item\": {\"$ref\": \"#/$defs/item/\"}}}";
        var validId = "{\"$id\": \"https://cuioss.de/plan-marshall-mcp/schemas/example.json\"}";
        var brokenId = "{\"$id\": \"https://cuioss.de/a b\"}";
        // Contract documents of the matched control: the four inputs that falsify one check each
        var plainHttpId = "{\"$id\": \"http://cuioss.de/plan-marshall-mcp/schemas/example.json\"}";
        var hostlessId = "{\"$id\": \"https:opaque\"}";
        var noId = "{}";
        var requiredlessFormatVersion = "{\"properties\": {\"format_version\": {\"const\": 1}}}";
        var requiredOmitsFormatVersion = "{\"required\": [\"other\"], "
                + "\"properties\": {\"format_version\": {\"const\": 1}}}";

        assertAll("the matched control",
                () -> assertEquals(List.of(),
                        parseViolations(valid), "a valid document should report nothing"),
                () -> assertEquals(List.of(),
                        requiredViolations(SchemaResource.object(SchemaResource.parse(valid))),
                        "a valid document should report nothing"),
                () -> assertEquals(List.of(),
                        closedViolations(SchemaResource.object(SchemaResource.parse(valid))),
                        "a valid document should report nothing"),
                () -> assertEquals(List.of(),
                        idViolations(SchemaResource.object(SchemaResource.parse(validId))),
                        "an https id should report nothing"),
                () -> assertEquals(1, parseViolations(duplicateMember).size(),
                        "a duplicate member should be reported"),
                () -> assertEquals(1,
                        requiredViolations(SchemaResource.object(SchemaResource.parse(undeclaredRequired))).size(),
                        "an undeclared required name should be reported"),
                () -> assertEquals(1,
                        referenceViolations(SchemaResource.object(SchemaResource.parse(danglingReference))).size(),
                        "a dangling reference should be reported"),
                () -> assertEquals(List.of(),
                        referenceViolations(SchemaResource.object(SchemaResource.parse(resolvingReference))),
                        "a resolving reference should report nothing"),
                () -> assertEquals(1,
                        referenceViolations(SchemaResource.object(SchemaResource.parse(emptyTokenReference))).size(),
                        "an empty pointer token should be reported"),
                () -> assertEquals(1,
                        idViolations(SchemaResource.object(SchemaResource.parse(brokenId))).size(),
                        "an id that is no URI should be reported"),
                () -> assertEquals(1,
                        idViolations(SchemaResource.object(SchemaResource.parse(plainHttpId))).size(),
                        "an id that is not https should be reported"),
                () -> assertEquals(1,
                        idViolations(SchemaResource.object(SchemaResource.parse(hostlessId))).size(),
                        "an id without a host should be reported"),
                () -> assertEquals(1,
                        idViolations(SchemaResource.object(SchemaResource.parse(noId))).size(),
                        "an absent id should be reported"),
                () -> assertEquals(List.of("#/required"),
                        formatVersionViolations(SchemaResource.object(SchemaResource.parse(requiredlessFormatVersion))),
                        "the top-level required omits format_version"),
                () -> assertEquals(List.of("#/required"),
                        formatVersionViolations(
                                SchemaResource.object(SchemaResource.parse(requiredOmitsFormatVersion))),
                        "a required list that omits format_version is reported"),
                () -> assertEquals(1,
                        formatVersionViolations(SchemaResource.object(SchemaResource.parse(otherFormatVersion))).size(),
                        "another constant should be reported"),
                () -> assertEquals(1,
                        formatVersionViolations(
                                SchemaResource.object(SchemaResource.parse(fractionalFormatVersion))).size(),
                        "a fractional constant should be reported"),
                () -> assertEquals(1,
                        closedViolations(SchemaResource.object(SchemaResource.parse(openObject))).size(),
                        "an open top-level object should be reported"));
    }

    static List<String> parseViolations(String json) {
        try {
            SchemaResource.parse(json);
            return List.of();
        } catch (UncheckedIOException exception) {
            var cause = exception.getCause();
            return List.of("not strict JSON: "
                    + (cause == null ? exception.getMessage() : cause.getMessage()));
        }
    }

    static List<String> requiredViolations(Map<?, ?> schema) {
        var violations = new ArrayList<String>();
        collectRequiredViolations(schema, "#", Set.of(), violations);
        return violations;
    }

    static List<String> referenceViolations(Map<?, ?> schema) {
        var violations = new ArrayList<String>();
        for (var reference : localReferences(schema)) {
            if (!resolves(schema, reference)) {
                violations.add(reference);
            }
        }
        return violations;
    }

    static List<String> idViolations(Map<?, ?> schema) {
        return schema.get("$id") instanceof String id && isHttpsUri(id)
                ? List.of()
                : List.of("#/$id");
    }

    private static boolean isHttpsUri(String value) {
        try {
            var uri = new URI(value);
            return "https".equals(uri.getScheme()) && uri.getHost() != null;
        } catch (URISyntaxException _) {
            return false;
        }
    }

    static List<String> closedViolations(Map<?, ?> schema) {
        return Boolean.FALSE.equals(schema.get("additionalProperties"))
                ? List.of()
                : List.of("#/additionalProperties");
    }

    static List<String> formatVersionViolations(Map<?, ?> schema) {
        if (!declaresFormatVersion(schema)) {
            return List.of();
        }
        var violations = new ArrayList<String>();
        var version = SchemaResource.object(SchemaResource.object(schema.get("properties")).get("format_version"));
        if (!(version.get("const") instanceof Number constant) || constant.doubleValue() != 1.0) {
            violations.add("#/properties/format_version/const");
        }
        if (!(schema.get("required") instanceof List<?> required) || !required.contains("format_version")) {
            violations.add("#/required");
        }
        return violations;
    }

    static boolean declaresFormatVersion(Map<?, ?> schema) {
        return schema.get("properties") instanceof Map<?, ?> properties
                && properties.containsKey("format_version");
    }

    private static void collectRequiredViolations(Object value, String pointer, Set<String> enclosing,
            List<String> violations) {
        switch (value) {
            case null -> {
                // a JSON null carries no declaration
            }
            case Map<?, ?> map -> {
                var declared = map.get("properties") instanceof Map<?, ?> properties
                        ? properties.keySet().stream().map(String::valueOf).collect(toSet())
                        : Set.<String>of();
                if (map.get("required") instanceof List<?> required) {
                    required.stream().map(String::valueOf)
                            .filter(name -> !declared.contains(name) && !enclosing.contains(name))
                            .forEach(name -> violations.add(pointer + "/" + name));
                }
                var inherited = new HashSet<>(enclosing);
                inherited.addAll(declared);
                map.forEach((name, child) -> collectRequiredViolations(child, pointer + "/" + name, inherited,
                        violations));
            }
            case List<?> list -> {
                for (var index = 0; index < list.size(); index++) {
                    collectRequiredViolations(list.get(index), pointer + "/" + index, enclosing, violations);
                }
            }
            default -> {
                // a scalar carries no declaration
            }
        }
    }

    private static List<String> localReferences(Object value) {
        var references = new ArrayList<String>();
        switch (value) {
            case null -> {
                // a JSON null carries no reference
            }
            case Map<?, ?> map -> map.forEach((name, child) -> {
                if ("$ref".equals(String.valueOf(name)) && child instanceof String reference
                        && reference.startsWith("#/")) {
                    references.add(reference);
                } else {
                    references.addAll(localReferences(child));
                }
            });
            case List<?> list -> list.forEach(element -> references.addAll(localReferences(element)));
            default -> {
                // a scalar carries no reference
            }
        }
        return references;
    }

    private static boolean resolves(Map<?, ?> schema, String reference) {
        Object current = schema;
        for (var token : reference.substring(2).split("/", -1)) {
            var name = token.replace("~1", "/").replace("~0", "~");
            current = switch (current) {
                case Map<?, ?> map -> map.get(name);
                case List<?> list -> element(list, name);
                default -> null;
            };
            if (current == null) {
                return false;
            }
        }
        return true;
    }

    private static Object element(List<?> list, String name) {
        try {
            var index = Integer.parseInt(name);
            return index >= 0 && index < list.size() ? list.get(index) : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static Set<String> allSchemaFiles() throws IOException {
        try (var files = Files.walk(RESOURCES)) {
            return files.filter(Files::isRegularFile)
                    .map(file -> RESOURCES.relativize(file).toString().replace('\\', '/'))
                    .filter(path -> path.endsWith(".schema.json"))
                    .collect(toCollection(TreeSet::new));
        }
    }

    private static List<String> testSources() throws IOException {
        var sources = new ArrayList<String>();
        try (var files = Files.walk(TEST_SOURCES)) {
            for (var file : files.filter(Files::isRegularFile).toList()) {
                var path = TEST_SOURCES.relativize(file).toString().replace('\\', '/');
                if (path.endsWith(".java") && !NAMING_ALLOWED.contains(path)) {
                    sources.add(Files.readString(file));
                }
            }
        }
        try (var files = Files.walk(TEST_RESOURCES)) {
            for (var file : files.filter(Files::isRegularFile)
                    .filter(file -> !FIRST_DIGESTS.equals(fileName(file.toString()))).toList()) {
                var text = textOrNull(file);
                if (text != null) {
                    sources.add(text);
                }
            }
        }
        return sources;
    }

    /** @return the file's text, or {@code null} for a binary file, which carries no name a guard could read */
    private static String textOrNull(Path file) throws IOException {
        try {
            return Files.readString(file);
        } catch (MalformedInputException _) {
            return null;
        }
    }

    private static boolean occursIn(List<String> sources, String fileName) {
        return sources.stream().anyMatch(source -> source.contains(fileName));
    }

    private static String fileName(String resource) {
        return resource.substring(resource.lastIndexOf('/') + 1);
    }
}
