/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;

/**
 * The two sanity-check team files {@code .marshall/sanity/dependencies.json} and {@code .marshall/sanity/markers.json}
 * (Phase Workflows § Sanity Check, Storage; Domain Extensions § Configuration File Kinds, Sanity-check files): absent
 * files hold nothing, a written file reads back and satisfies its closed schema, and one refusing fixture per rule of
 * each schema is refused {@code config_invalid} naming its file and rule. Both kinds carry the {@code refuse_lifecycle}
 * consequence class.
 */
@EnableGeneratorController
@DisplayName("The sanity-check team files")
class SanityTeamFilesTest {

    private static String word() {
        return Generators.letterStrings(4, 8).next();
    }

    private static Path write(Path root, String fileName, String content) throws Exception {
        var file = root.resolve(SanityTeamFiles.RELATIVE_DIRECTORY).resolve(fileName);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    private static SanityTeamFiles.Refusal markersRefusal(Path root, String content) throws Exception {
        write(root, SanityTeamFiles.MARKERS_FILE, content);
        var reading = SanityTeamFiles.readMarkers(root);
        var refused = assertInstanceOf(SanityTeamFiles.MarkersReading.Refused.class, reading,
                "The invalid markers file is refused");
        return refused.refusal();
    }

    private static SanityTeamFiles.Refusal dependenciesRefusal(Path root, String content) throws Exception {
        write(root, SanityTeamFiles.DEPENDENCIES_FILE, content);
        var reading = SanityTeamFiles.readDependencies(root);
        var refused = assertInstanceOf(SanityTeamFiles.DependenciesReading.Refused.class, reading,
                "The invalid dependencies file is refused");
        return refused.refusal();
    }

    @Test
    @DisplayName("an absent file holds nothing for either kind")
    void absentFileHoldsNothing(@TempDir Path root) {
        var dependencies = SanityTeamFiles.readDependencies(root);
        var markers = SanityTeamFiles.readMarkers(root);

        assertAll("An absent team file holds nothing",
                () -> assertInstanceOf(SanityTeamFiles.DependenciesReading.Absent.class, dependencies,
                        "An absent dependencies file is absent"),
                () -> assertInstanceOf(SanityTeamFiles.MarkersReading.Absent.class, markers,
                        "An absent markers file is absent"));
    }

    @Test
    @DisplayName("a written dependencies baseline round-trips through its reader")
    void writtenDependenciesRoundTrip(@TempDir Path root) {
        var module = word();
        var coordinate = SanityTeamFiles.Coordinate.builder().group(word()).artifact(word()).version("1.0.0")
                .scope("compile").build();
        var baseline = new SanityTeamFiles.Dependencies(Map.of(module, List.of(coordinate)));

        SanityTeamFiles.writeDependencies(root, baseline);
        var reading = SanityTeamFiles.readDependencies(root);

        var present = assertInstanceOf(SanityTeamFiles.DependenciesReading.Present.class, reading,
                "The written baseline is present");
        assertAll("The baseline round-trips",
                () -> assertEquals(baseline, present.dependencies(), "The baseline reads back equal"),
                () -> assertTrue(Files.exists(root.resolve(SanityTeamFiles.RELATIVE_DIRECTORY)
                        .resolve(SanityTeamFiles.DEPENDENCIES_FILE)), "The baseline file exists"));
    }

    @Test
    @DisplayName("a written accepted-markers file round-trips through its reader")
    void writtenMarkersRoundTrip(@TempDir Path root) {
        var markers = new SanityTeamFiles.Markers(Set.of("TODO", "@Disabled"));

        SanityTeamFiles.writeMarkers(root, markers);
        var reading = SanityTeamFiles.readMarkers(root);

        var present = assertInstanceOf(SanityTeamFiles.MarkersReading.Present.class, reading,
                "The written markers are present");
        assertAll("The markers round-trip",
                () -> assertEquals(markers, present.markers(), "The markers read back equal"),
                () -> assertTrue(present.markers().accepts("@Disabled"), "The accepted marker is accepted"));
    }

    @Test
    @DisplayName("both schema files are closed at the document level")
    void schemaFilesAreClosed() {
        var dependencies = SchemaResource.load(SanityTeamFiles.DEPENDENCIES_SCHEMA);
        var markers = SchemaResource.load(SanityTeamFiles.MARKERS_SCHEMA);

        assertAll("Both schemas are closed",
                () -> assertEquals(Boolean.FALSE, dependencies.get("additionalProperties"),
                        "the dependencies schema is closed"),
                () -> assertEquals(Boolean.FALSE, markers.get("additionalProperties"),
                        "the markers schema is closed"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"format_version\": 1.0, \"accepted\": []}",
            "{\"format_version\": 1e0, \"accepted\": []}"})
    @DisplayName("schema-valid numeric spellings of version 1 are accepted")
    void numericVersionSpellingsAreAccepted(String document, @TempDir Path root) throws Exception {
        write(root, SanityTeamFiles.MARKERS_FILE, document);
        var schema = SchemaValidation.compile(SchemaResource.text(SanityTeamFiles.MARKERS_SCHEMA));

        var reading = SanityTeamFiles.readMarkers(root);

        assertAll("The numeric spelling of version 1 is accepted",
                () -> assertInstanceOf(SanityTeamFiles.MarkersReading.Present.class, reading,
                        "the numeric spelling of version 1 is accepted"),
                () -> assertTrue(SchemaValidation.validate(schema, document).isEmpty(),
                        "the document validates against the schema"));
    }

    @Test
    @DisplayName("the writer refuses an oversized document before replacing the previous file")
    void writerRefusesOversizedDocument(@TempDir Path root) {
        SanityTeamFiles.writeMarkers(root, new SanityTeamFiles.Markers(Set.of("TODO")));
        var oversized = new SanityTeamFiles.Markers(Set.of("a".repeat((int) SanityTeamFiles.MAX_BYTES)));

        assertAll("The oversized document is refused and the previous file stays",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SanityTeamFiles.writeMarkers(root, oversized),
                        "the oversized document is refused before writing"),
                () -> assertInstanceOf(SanityTeamFiles.MarkersReading.Present.class,
                        SanityTeamFiles.readMarkers(root), "the previous markers stay readable"));
    }

    @Test
    @DisplayName("the serialized documents satisfy their closed schemas")
    void serializedDocumentsSatisfyTheirSchemas() {
        var baseline = new SanityTeamFiles.Dependencies(Map.of(word(),
                List.of(SanityTeamFiles.Coordinate.builder().group("com.example").artifact("lib").version("1.0.0")
                        .scope("compile").build())));
        var markers = new SanityTeamFiles.Markers(Set.of("TODO", "@Disabled"));
        var dependenciesSchema = SchemaValidation.compile(SchemaResource.text(SanityTeamFiles.DEPENDENCIES_SCHEMA));
        var markersSchema = SchemaValidation.compile(SchemaResource.text(SanityTeamFiles.MARKERS_SCHEMA));

        assertAll("The written documents satisfy their schemas",
                () -> assertTrue(SchemaValidation.validate(dependenciesSchema,
                                SanityTeamFiles.serializeDependencies(baseline)).isEmpty(),
                        "the writer's document satisfies its schema"),
                () -> assertTrue(SchemaValidation.validate(markersSchema,
                                SanityTeamFiles.serializeMarkers(markers)).isEmpty(),
                        "the markers document satisfies its schema"));
    }

    static Stream<Arguments> refusingDependencies() {
        return Stream.of(
                Arguments.of("malformed document", "{", SanityTeamFiles.MALFORMED_DOCUMENT),
                Arguments.of("empty document", "   ", SanityTeamFiles.EMPTY_DOCUMENT),
                Arguments.of("missing format version", "{\"modules\": {}}", SanityTeamFiles.MISSING_FORMAT_VERSION),
                Arguments.of("unknown format version", "{\"format_version\": 2, \"modules\": {}}",
                        SanityTeamFiles.UNKNOWN_FORMAT_VERSION),
                Arguments.of("non-integer format version", "{\"format_version\": \"1\", \"modules\": {}}",
                        SanityTeamFiles.UNKNOWN_FORMAT_VERSION),
                Arguments.of("undeclared root member", "{\"format_version\": 1, \"modules\": {}, \"extra\": 1}",
                        SanityTeamFiles.UNDECLARED_MEMBER),
                Arguments.of("missing modules", "{\"format_version\": 1}", SanityTeamFiles.MISSING_MEMBER),
                Arguments.of("modules wrong type", "{\"format_version\": 1, \"modules\": []}",
                        SanityTeamFiles.WRONG_MEMBER_TYPE),
                Arguments.of("module not an object", "{\"format_version\": 1, \"modules\": {\"m\": []}}",
                        SanityTeamFiles.WRONG_MEMBER_TYPE),
                Arguments.of("undeclared module member",
                        "{\"format_version\": 1, \"modules\": {\"m\": {\"coordinates\": [], \"x\": 1}}}",
                        SanityTeamFiles.UNDECLARED_MEMBER),
                Arguments.of("missing coordinates", "{\"format_version\": 1, \"modules\": {\"m\": {}}}",
                        SanityTeamFiles.MISSING_MEMBER),
                Arguments.of("coordinates wrong type",
                        "{\"format_version\": 1, \"modules\": {\"m\": {\"coordinates\": {}}}}",
                        SanityTeamFiles.WRONG_MEMBER_TYPE),
                Arguments.of("coordinate not an object",
                        "{\"format_version\": 1, \"modules\": {\"m\": {\"coordinates\": [1]}}}",
                        SanityTeamFiles.WRONG_MEMBER_TYPE),
                Arguments.of("missing coordinate scope",
                        "{\"format_version\": 1, \"modules\": {\"m\": {\"coordinates\": "
                                + "[{\"group\": \"g\", \"artifact\": \"a\", \"version\": \"1\"}]}}}",
                        SanityTeamFiles.MISSING_MEMBER),
                Arguments.of("undeclared coordinate member",
                        "{\"format_version\": 1, \"modules\": {\"m\": {\"coordinates\": "
                                + "[{\"group\": \"g\", \"artifact\": \"a\", \"version\": \"1\", \"scope\": \"\", "
                                + "\"x\": 1}]}}}",
                        SanityTeamFiles.UNDECLARED_MEMBER),
                Arguments.of("coordinate group wrong type",
                        "{\"format_version\": 1, \"modules\": {\"m\": {\"coordinates\": "
                                + "[{\"group\": 1, \"artifact\": \"a\", \"version\": \"1\", \"scope\": \"\"}]}}}",
                        SanityTeamFiles.WRONG_MEMBER_TYPE),
                Arguments.of("blank coordinate group",
                        "{\"format_version\": 1, \"modules\": {\"m\": {\"coordinates\": "
                                + "[{\"group\": \"\", \"artifact\": \"a\", \"version\": \"1\", \"scope\": \"\"}]}}}",
                        SanityTeamFiles.BLANK_VALUE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusingDependencies")
    @DisplayName("a refusing dependencies fixture per rule of the schema is refused config_invalid")
    void refusingDependenciesFixture(String label, String document, String rule, @TempDir Path root)
            throws Exception {
        var refusal = dependenciesRefusal(root, document);
        var schema = SchemaValidation.compile(SchemaResource.text(SanityTeamFiles.DEPENDENCIES_SCHEMA));

        assertAll("The dependencies refusal names file, rule and code",
                () -> assertEquals(SanityTeamFiles.CONFIG_INVALID, refusal.code(),
                        "the refusal carries config_invalid"),
                () -> assertEquals(rule, refusal.rule(), "the refusal names the schema rule"),
                () -> assertEquals(SanityTeamFiles.RELATIVE_DIRECTORY + "/" + SanityTeamFiles.DEPENDENCIES_FILE,
                        refusal.file(), "the refusal names the refused file"),
                () -> assertTrue(document.isBlank() || "{".equals(document)
                        || !SchemaValidation.validate(schema, document).isEmpty(),
                        "the refusing document is rejected by the schema"));
    }

    static Stream<Arguments> refusingMarkers() {
        return Stream.of(
                Arguments.of("malformed document", "{", SanityTeamFiles.MALFORMED_DOCUMENT),
                Arguments.of("empty document", "   ", SanityTeamFiles.EMPTY_DOCUMENT),
                Arguments.of("missing format version", "{\"accepted\": []}", SanityTeamFiles.MISSING_FORMAT_VERSION),
                Arguments.of("unknown format version", "{\"format_version\": 2, \"accepted\": []}",
                        SanityTeamFiles.UNKNOWN_FORMAT_VERSION),
                Arguments.of("undeclared root member",
                        "{\"format_version\": 1, \"accepted\": [], \"extra\": 1}",
                        SanityTeamFiles.UNDECLARED_MEMBER),
                Arguments.of("missing accepted", "{\"format_version\": 1}", SanityTeamFiles.MISSING_MEMBER),
                Arguments.of("accepted wrong type", "{\"format_version\": 1, \"accepted\": {}}",
                        SanityTeamFiles.WRONG_MEMBER_TYPE),
                Arguments.of("accepted entry wrong type", "{\"format_version\": 1, \"accepted\": [1]}",
                        SanityTeamFiles.WRONG_MEMBER_TYPE),
                Arguments.of("blank accepted entry", "{\"format_version\": 1, \"accepted\": [\"\"]}",
                        SanityTeamFiles.BLANK_VALUE),
                Arguments.of("out-of-range number", "{\"format_version\": 35e222222222222222222222222, "
                        + "\"accepted\": []}", SanityTeamFiles.MALFORMED_DOCUMENT));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusingMarkers")
    @DisplayName("a refusing markers fixture per rule of the schema is refused config_invalid")
    void refusingMarkersFixture(String label, String document, String rule, @TempDir Path root) throws Exception {
        var refusal = markersRefusal(root, document);
        var schema = SchemaValidation.compile(SchemaResource.text(SanityTeamFiles.MARKERS_SCHEMA));

        assertAll("The markers refusal names file, rule and code",
                () -> assertEquals(SanityTeamFiles.CONFIG_INVALID, refusal.code(),
                        "the refusal carries config_invalid"),
                () -> assertEquals(rule, refusal.rule(), "the refusal names the schema rule"),
                () -> assertEquals(SanityTeamFiles.RELATIVE_DIRECTORY + "/" + SanityTeamFiles.MARKERS_FILE,
                        refusal.file(), "the refusal names the refused file"),
                () -> assertTrue(document.isBlank() || "{".equals(document)
                        || !SchemaValidation.validate(schema, document).isEmpty(),
                        "the refusing fixture is rejected by the schema"));
    }

    @Test
    @DisplayName("an oversized team file is refused")
    void oversizedTeamFileIsRefused(@TempDir Path root) throws Exception {
        var document = "{\"format_version\": 1, \"accepted\": [\"" + "a".repeat(
                (int) SanityTeamFiles.MAX_BYTES) + "\"]}";

        var refusal = markersRefusal(root, document);

        assertEquals(SanityTeamFiles.OVERSIZED_DOCUMENT, refusal.rule(), "an oversized file is refused");
    }

    @Test
    @DisplayName("a non-regular team file is refused")
    void nonRegularTeamFileIsRefused(@TempDir Path root) throws Exception {
        var file = root.resolve(SanityTeamFiles.RELATIVE_DIRECTORY).resolve(SanityTeamFiles.DEPENDENCIES_FILE);
        Files.createDirectories(file);

        var reading = SanityTeamFiles.readDependencies(root);

        var refused = assertInstanceOf(SanityTeamFiles.DependenciesReading.Refused.class, reading,
                "The directory is refused as a team file");
        assertEquals(SanityTeamFiles.NOT_REGULAR_FILE, refused.refusal().rule(),
                "a non-regular file is refused");
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("a team file symlinked outside the project root is refused")
    void outsideProjectRootIsRefused(@TempDir Path root, @TempDir Path outside) throws Exception {
        var target = outside.resolve("other.json");
        Files.writeString(target, "{\"format_version\": 1, \"accepted\": []}", StandardCharsets.UTF_8);
        var link = root.resolve(SanityTeamFiles.RELATIVE_DIRECTORY).resolve(SanityTeamFiles.MARKERS_FILE);
        Files.createDirectories(link.getParent());
        Files.createSymbolicLink(link, target);

        var reading = SanityTeamFiles.readMarkers(root);

        var refused = assertInstanceOf(SanityTeamFiles.MarkersReading.Refused.class, reading,
                "The outside symlink is refused as a team file");
        assertEquals(SanityTeamFiles.OUTSIDE_PROJECT_ROOT, refused.refusal().rule(),
                "a path outside the project root is refused");
    }

    @Test
    @DisplayName("both sanity team file kinds carry the refuse_lifecycle label")
    void kindsCarryRefuseLifecycle() {
        assertAll("Both sanity kinds carry the label",
                () -> assertEquals("refuse_lifecycle",
                        SanityTeamFiles.Kind.DEPENDENCIES.consequenceClass().wireName(),
                        "the dependencies kind carries the label"),
                () -> assertEquals("refuse_lifecycle",
                        SanityTeamFiles.Kind.MARKERS.consequenceClass().wireName(),
                        "the markers kind carries the label"),
                () -> assertFalse(SanityTeamFiles.Kind.DEPENDENCIES.fileName().isBlank(),
                        "the dependencies kind names its file"));
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("a team file symlinked to a file inside the project root is refused, never read")
    void insideSymlinkIsRefused(@TempDir Path root) throws Exception {
        var target = root.resolve("secret.json");
        Files.writeString(target, "{\"format_version\": 1, \"accepted\": []}", StandardCharsets.UTF_8);
        var link = root.resolve(SanityTeamFiles.RELATIVE_DIRECTORY).resolve(SanityTeamFiles.MARKERS_FILE);
        Files.createDirectories(link.getParent());
        Files.createSymbolicLink(link, Path.of("../../secret.json"));

        var reading = SanityTeamFiles.readMarkers(root);

        var refused = assertInstanceOf(SanityTeamFiles.MarkersReading.Refused.class, reading,
                "The inside symlink is refused as a team file");
        assertEquals(SanityTeamFiles.NOT_REGULAR_FILE, refused.refusal().rule(),
                "a symbolic link is not a regular team file");
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("both writers refuse a linked ancestor directory inside the project root")
    void writersRefuseLinkedDirectoriesInsideRoot(@TempDir Path root) throws Exception {
        var first = Files.createDirectories(root.resolve("first"));
        var realMarshall = Files.createDirectories(first.resolve("real-marshall/sanity"));
        Files.createSymbolicLink(first.resolve(".marshall"), Path.of("real-marshall"));
        var second = Files.createDirectories(root.resolve("second"));
        var realSanity = Files.createDirectories(second.resolve("inside-sanity"));
        Files.createDirectories(second.resolve(".marshall"));
        Files.createSymbolicLink(second.resolve(".marshall/sanity"), Path.of("../inside-sanity"));
        var markers = new SanityTeamFiles.Markers(Set.of("TODO"));

        var markersRefused = assertThrows(IllegalArgumentException.class,
                () -> SanityTeamFiles.writeMarkers(first, markers),
                "the writer refuses a linked .marshall directory");
        var dependencies = new SanityTeamFiles.Dependencies(Map.of());
        var dependenciesRefused = assertThrows(IllegalArgumentException.class,
                () -> SanityTeamFiles.writeDependencies(second, dependencies),
                "the writer refuses a linked sanity directory");

        assertAll("The writers reject both inside-root directory links",
                () -> assertFalse(Files.exists(realMarshall.resolve("markers.json")),
                        "no markers file is written through the link"),
                () -> assertFalse(Files.exists(realSanity.resolve("dependencies.json")),
                        "no dependencies file is written through the link"),
                () -> assertFalse(markersRefused.getMessage().isBlank(),
                        "the markers refusal names the link"),
                () -> assertFalse(dependenciesRefused.getMessage().isBlank(),
                        "the dependencies refusal names the link"));
    }

    @Test
    @DisplayName("a malformed-document refusal never carries the document's content")
    void malformedRefusalCarriesNoContent(@TempDir Path root) throws Exception {
        var secret = "SECRET_TOKEN_" + word();
        var refusal = markersRefusal(root, "{\"format_version\": 1, \"accepted\": [\"" + secret);

        assertAll("The malformed refusal names no content",
                () -> assertEquals(SanityTeamFiles.MALFORMED_DOCUMENT, refusal.rule(),
                        "the refusal rule is malformed_document"),
                () -> assertFalse(refusal.detail().contains(secret), "the detail carries no file content"));
    }

    @Test
    @DisplayName("the size boundary is accepted at MAX_BYTES and refused one byte over")
    void sizeBoundaryIsEnforced(@TempDir Path root) throws Exception {
        var base = "{\"format_version\": 1, \"accepted\": []}";
        var exact = base + " ".repeat((int) SanityTeamFiles.MAX_BYTES - base.length());
        var over = exact + " ";
        var acceptedRoot = root.resolve("exact");
        var overRoot = root.resolve("over");
        write(acceptedRoot, SanityTeamFiles.MARKERS_FILE, exact);
        write(overRoot, SanityTeamFiles.MARKERS_FILE, over);
        var schema = SchemaValidation.compile(SchemaResource.text(SanityTeamFiles.MARKERS_SCHEMA));

        var accepted = SanityTeamFiles.readMarkers(acceptedRoot);
        var refused = SanityTeamFiles.readMarkers(overRoot);

        assertAll("The size boundary follows MAX_BYTES",
                () -> assertInstanceOf(SanityTeamFiles.MarkersReading.Present.class, accepted,
                        "a document of exactly MAX_BYTES is accepted"),
                () -> assertEquals(SanityTeamFiles.OVERSIZED_DOCUMENT,
                        assertInstanceOf(SanityTeamFiles.MarkersReading.Refused.class, refused,
                                "one byte over MAX_BYTES is refused").refusal().rule(),
                        "the over-size refusal names oversized_document"),
                () -> assertTrue(SchemaValidation.validate(schema, exact).isEmpty(),
                        "the document at the limit validates against its schema"),
                () -> assertTrue(SchemaValidation.validate(schema, over).isEmpty(),
                        "the over-size document is valid; the reader bounds it"));
    }

    @Test
    @DisplayName("the dependencies baseline writes one coordinate per line")
    void baselineWritesOneCoordinatePerLine(@TempDir Path root) throws Exception {
        var first = SanityTeamFiles.Coordinate.builder().group(word()).artifact(word()).version("1.0.0")
                .scope("compile").build();
        var second = SanityTeamFiles.Coordinate.builder().group(word()).artifact(word()).version("2.0.0")
                .scope("test").build();
        var baseline = new SanityTeamFiles.Dependencies(Map.of(word(), List.of(first, second)));

        SanityTeamFiles.writeDependencies(root, baseline);

        var lines = Files.readAllLines(root.resolve(SanityTeamFiles.RELATIVE_DIRECTORY)
                .resolve(SanityTeamFiles.DEPENDENCIES_FILE), StandardCharsets.UTF_8);
        var coordinateLines = lines.stream().filter(line -> line.contains("\"group\"")).toList();
        assertAll("Each coordinate occupies its own line",
                () -> assertEquals(2, coordinateLines.size(), "one line per coordinate"),
                () -> assertTrue(coordinateLines.stream().allMatch(line -> line.contains("\"artifact\"")),
                        "each coordinate line carries one coordinate"));
    }

    @Test
    @DisplayName("a blank coordinate or accepted marker is refused by the value types")
    void blankValuesAreRefused() {
        var coordinateBuilder = SanityTeamFiles.Coordinate.builder().group("").artifact("a").version("1").scope("");
        var blankMarkers = Set.of("");
        assertAll("Blank values are refused",
                () -> assertThrows(IllegalArgumentException.class, coordinateBuilder::build,
                        "a blank coordinate group is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new SanityTeamFiles.Markers(blankMarkers),
                        "a blank accepted marker is refused"));
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("the writer refuses a sanity directory symlinked outside the project root")
    void writerRefusesOutsideDirectory(@TempDir Path root, @TempDir Path outside) throws Exception {
        var directory = root.resolve(SanityTeamFiles.RELATIVE_DIRECTORY);
        Files.createDirectories(directory.getParent());
        Files.createSymbolicLink(directory, outside);
        var markers = new SanityTeamFiles.Markers(Set.of("TODO"));

        assertAll("The writer refuses an outside directory",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SanityTeamFiles.writeMarkers(root, markers),
                        "the writer refuses an outside directory"),
                () -> assertFalse(Files.exists(outside.resolve(SanityTeamFiles.MARKERS_FILE)),
                        "nothing is written outside the root"));
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    @DisplayName("the writer refuses a marshall directory symlinked outside the project root")
    void writerRefusesOutsideMarshallDirectory(@TempDir Path root, @TempDir Path outside) throws Exception {
        Files.createSymbolicLink(root.resolve(".marshall"), outside);
        var markers = new SanityTeamFiles.Markers(Set.of("TODO"));

        assertAll("The writer refuses an outside marshall directory",
                () -> assertThrows(IllegalArgumentException.class,
                        () -> SanityTeamFiles.writeMarkers(root, markers),
                        "the writer refuses an outside marshall directory"),
                () -> assertFalse(Files.exists(outside.resolve("sanity")),
                        "nothing is created outside the root"));
    }

    @Test
    @DisplayName("bytes read elsewhere parse by the same schema and size bound (the rule codes are the contract)")
    void parsesBytesReadElsewhere() {
        var baseline = new SanityTeamFiles.Dependencies(Map.of("pm-core", List.of(SanityTeamFiles.Coordinate
                .builder().group("org.example").artifact("lib").version("1.0").scope("compile").build())));
        var bytes = SanityTeamFiles.serializeDependencies(baseline).getBytes(StandardCharsets.UTF_8);

        var present = SanityTeamFiles.parseDependencies(bytes);
        var malformed = SanityTeamFiles.parseDependencies("{ broken".getBytes(StandardCharsets.UTF_8));
        var oversized = SanityTeamFiles.parseDependencies(new byte[(int) SanityTeamFiles.MAX_BYTES + 1]);

        assertAll("The bytes parse like the file",
                () -> assertEquals(new SanityTeamFiles.DependenciesReading.Present(baseline), present,
                        "a valid document is present"),
                () -> assertEquals(SanityTeamFiles.MALFORMED_DOCUMENT,
                        ((SanityTeamFiles.DependenciesReading.Refused) malformed).refusal().rule(),
                        "a malformed document is refused"),
                () -> assertEquals(SanityTeamFiles.OVERSIZED_DOCUMENT,
                        ((SanityTeamFiles.DependenciesReading.Refused) oversized).refusal().rule(),
                        "an oversized document is refused"),
                () -> assertEquals(".marshall/sanity/dependencies.json",
                        ((SanityTeamFiles.DependenciesReading.Refused) oversized).refusal().file(),
                        "the refusal names the baseline file"));
    }
}
