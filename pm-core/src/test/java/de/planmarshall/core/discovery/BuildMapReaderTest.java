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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;

/**
 * The fail-closed read of {@code .marshall/config/build-map.json} (Domain Extensions § Fail-Closed Read Invariant): an
 * absent file is {@code build_map_unseeded}, malformed JSON, another format version and an entry of an unknown role or
 * class are {@code build_map_invalid}, and a valid map reads to its routes. The document shape is the schema
 * {@code config-build-map.schema.json}, so the member names, the codes and the closed vocabularies are written literally
 * in the fixtures.
 */
@DisplayName("The build map reader")
class BuildMapReaderTest {

    private static final String MAP = ".marshall/config/build-map.json";

    private static Path mapFile(Path root) {
        return root.resolve(MAP);
    }

    private static BuildMapReader.Reading read(Path root) {
        return BuildMapReader.read(root, mapFile(root));
    }

    private static BuildMap mapOf(BuildMapReader.Reading reading) {
        return assertInstanceOf(BuildMapReader.Reading.Read.class, reading,
                "A well-formed map is read to its routes").map();
    }

    private static BuildMapRefusal refusalOf(BuildMapReader.Reading reading) {
        return assertInstanceOf(BuildMapReader.Reading.Refused.class, reading,
                "A map that violates the schema is refused").refusal();
    }

    @Nested
    @DisplayName("of a well-formed file")
    class WellFormed {

        @Test
        @DisplayName("reads the routes of every domain in the document's order")
        void readsTheRoutes(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, MAP, """
                    {
                      "format_version": 1,
                      "routes": {
                        "maven": [
                          { "glob": "pom.xml", "role": "config", "build_class": "verify" },
                          { "glob": "src/main/java/*", "role": "production", "build_class": "compile" }
                        ],
                        "documentation": [
                          { "glob": "doc/*.adoc", "role": "production", "build_class": "none" }
                        ]
                      }
                    }
                    """);

            var map = mapOf(read(root));

            assertAll("The valid map reads to its routes",
                    () -> assertEquals(List.of("maven", "documentation"), List.copyOf(map.routes().keySet()),
                            "The domains keep the document's order"),
                    () -> assertEquals(3, map.entries().size(), "Every entry of the map is read"),
                    () -> assertEquals("src/main/java/*", map.routes().get("maven").get(1).glob(),
                            "An entry carries its glob"),
                    () -> assertEquals(BuildMapRole.PRODUCTION, map.routes().get("maven").get(1).role(),
                            "An entry carries its role"),
                    () -> assertEquals(BuildClass.COMPILE, map.routes().get("maven").get(1).buildClass(),
                            "An entry carries its build class"),
                    () -> assertEquals(BuildClass.NONE, map.routes().get("documentation").get(0).buildClass(),
                            "A none entry is read as none"));
        }

        @Test
        @DisplayName("reads an empty routes object as no route")
        void readsAnEmptyRoutesObject(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, MAP, "{ \"format_version\": 1, \"routes\": {} }");

            assertTrue(mapOf(read(root)).entries().isEmpty(), "An empty map carries no route");
        }
    }

    @Nested
    @DisplayName("of an absent file")
    class AbsentFile {

        @Test
        @DisplayName("refuses with build_map_unseeded")
        void refusesAsUnseeded(@TempDir Path root) {
            var refusal = refusalOf(read(root));

            assertEquals(BuildMapRefusal.Code.UNSEEDED, refusal.code(),
                    "An absent map is the unseeded refusal");
        }
    }

    @Nested
    @DisplayName("of a file that violates the schema")
    class InvalidFile {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.discovery.BuildMapReaderTest#invalidDocuments")
        @DisplayName("refuses a document that breaks the closed schema")
        void refusesAnInvalidDocument(String name, String document, @TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, MAP, document);

            assertRefusedAsInvalid(root);
        }

        @Test
        @DisplayName("refuses a path that is a directory instead of the file")
        void refusesADirectory(@TempDir Path root) throws Exception {
            DiscoveryFixtures.directory(root, MAP);

            assertRefusedAsInvalid(root);
        }

        @Test
        @DisplayName("refuses a document larger than the reader's bound")
        void refusesAnOversizedDocument(@TempDir Path root) throws Exception {
            DiscoveryFixtures.file(root, MAP, " ".repeat(1024 * 1024 + 1));

            var refusal = refusalOf(read(root));

            assertAll("The reader's own bound refuses the document",
                    () -> assertEquals(BuildMapRefusal.Code.INVALID, refusal.code(),
                            "The oversized document is the invalid refusal"),
                    () -> assertTrue(refusal.diagnostic().contains("exceeds"),
                            "The diagnostic names the reader's own bound"));
        }
    }

    /** @return one argument triple per schema violation that is a complete document */
    static Stream<Arguments> invalidDocuments() {
        return Stream.of(
                Arguments.of("malformed JSON", "{ \"format_version\": 1, \"routes\": "),
                Arguments.of("a document that is no object", "[]"),
                Arguments.of("another format version", "{ \"format_version\": 2, \"routes\": {} }"),
                Arguments.of("no format version", "{ \"routes\": {} }"),
                Arguments.of("no routes", "{ \"format_version\": 1 }"),
                Arguments.of("an unknown document member", "{ \"format_version\": 1, \"routes\": {}, \"extra\": true }"),
                Arguments.of("a domain key outside the pattern", entry("Maven", "compile")),
                Arguments.of("a one-letter domain key", entry("a", "verify")),
                Arguments.of("a domain value that is no array", "{ \"format_version\": 1, \"routes\": "
                        + "{ \"maven\": {} } }"),
                Arguments.of("an unknown role", """
                        { "format_version": 1, "routes": { "maven": [
                          { "glob": "pom.xml", "role": "documentation", "build_class": "verify" } ] } }
                        """),
                Arguments.of("an unknown build class", """
                        { "format_version": 1, "routes": { "maven": [
                          { "glob": "pom.xml", "role": "config", "build_class": "package" } ] } }
                        """),
                Arguments.of("an entry without a build class", """
                        { "format_version": 1, "routes": { "maven": [
                          { "glob": "pom.xml", "role": "config" } ] } }
                        """),
                Arguments.of("an additional entry member", """
                        { "format_version": 1, "routes": { "maven": [
                          { "glob": "pom.xml", "role": "config", "build_class": "verify", "note": "x" } ] } }
                        """),
                Arguments.of("a recursive glob", """
                        { "format_version": 1, "routes": { "maven": [
                          { "glob": "**/pom.xml", "role": "config", "build_class": "verify" } ] } }
                        """),
                Arguments.of("a blank glob", """
                        { "format_version": 1, "routes": { "maven": [
                          { "glob": "", "role": "config", "build_class": "verify" } ] } }
                        """),
                Arguments.of("a glob longer than the schema admits", """
                        { "format_version": 1, "routes": { "maven": [
                          { "glob": "%s", "role": "config", "build_class": "verify" } ] } }
                        """.formatted("a".repeat(257))));
    }

    private static void assertRefusedAsInvalid(Path root) {
        var refusal = refusalOf(read(root));

        assertAll("A schema violation is the invalid refusal",
                () -> assertEquals(BuildMapRefusal.Code.INVALID, refusal.code(),
                        "The violation is refused as build_map_invalid"),
                () -> assertTrue(refusal.diagnostic().contains(MAP),
                        "The diagnostic names the file it could not read"));
    }

    private static String entry(String domain, String buildClass) {
        return """
                { "format_version": 1, "routes": { "%s": [
                  { "glob": "pom.xml", "role": "config", "build_class": "%s" } ] } }
                """.formatted(domain, buildClass);
    }
}
