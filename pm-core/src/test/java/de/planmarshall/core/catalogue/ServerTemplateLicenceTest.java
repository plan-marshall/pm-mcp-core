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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.catalogue.CatalogueFinding.Code;
import de.planmarshall.core.kit.LicenceReadFrom;
import de.planmarshall.core.profile.JsonNode;

/**
 * The licence a server template states of its server. The members and the values of {@code read_from} are the contract:
 * Domain Extensions § Local MCP Server Templates lists them.
 */
@EnableGeneratorController
@DisplayName("The licence of a server template")
class ServerTemplateLicenceTest {

    private static final String LICENCE = """
            {"name":"%s","notice":%s,"reserved_name":%s,"read_from":"%s"}""";

    @TempDir
    Path base;

    private static String name() {
        return Generators.letterStrings(3, 12).next();
    }

    private static String licence(String name) {
        return LICENCE.formatted(name, "null", "null", "artefact");
    }

    @ParameterizedTest
    @EnumSource(LicenceReadFrom.class)
    @DisplayName("a licence of each read_from is valid and read back whole")
    void readsTheLicenceBack(LicenceReadFrom readFrom) throws Exception {
        var expected = new TemplateLicence(name(), name(), name(), readFrom);
        var json = LICENCE.formatted(expected.name(), '"' + expected.notice() + '"',
                '"' + expected.reservedName() + '"', readFrom.wireName());

        var catalogue = ServerTemplateLevels.patched(base, "\"licence\":" + json, Set.of());

        assertAll("The stated licence",
                () -> assertEquals(List.of(), catalogue.refused(), "the record is not refused"),
                () -> assertEquals(expected, ServerTemplateCatalogue.find(catalogue, ServerTemplateLevels.TEMPLATE_ID)
                        .orElseThrow().licence(), "the licence is read back"));
    }

    @Test
    @DisplayName("a licence of null is valid and says that it is not stated")
    void readsALicenceThatIsNotStated() {
        var catalogue = ServerTemplateLevels.release(base, ServerTemplateLevels.completeRecord("[]", "null"), Set.of());

        assertAll("The licence that is not stated",
                () -> assertEquals(List.of(), catalogue.refused(), "the record is not refused"),
                () -> assertNull(ServerTemplateCatalogue.find(catalogue, ServerTemplateLevels.TEMPLATE_ID)
                        .orElseThrow().licence(), "the template states no licence"));
    }

    @Test
    @DisplayName("a record without the member is refused at the member")
    void refusesARecordWithoutTheMember() {
        var members = new HashMap<>(ServerTemplateLevels.completeRecord("[]", "null").members());
        members.remove("licence");

        var violation = ServerTemplateCatalogue.validate(JsonNode.object(members), Set.of());

        assertEquals("/licence", violation.map(CatalogueValidator.Violation::pointer).orElse("valid"),
                "the absent member is refused at its pointer");
    }

    static Stream<Arguments> refusedLicences() {
        return Stream.of(
                Arguments.of("\"Apache-2.0\"", "/licence"),
                Arguments.of(LICENCE.formatted("n", "null", "null", "website"), "/licence/read_from"),
                Arguments.of("{\"notice\":null,\"reserved_name\":null,\"read_from\":\"artefact\"}", "/licence/name"),
                Arguments.of("{\"name\":null,\"notice\":null,\"reserved_name\":null,\"read_from\":\"artefact\"}",
                        "/licence/name"),
                Arguments.of(licence("  "), "/licence/name"),
                Arguments.of(licence("n".repeat(257)), "/licence/name"),
                Arguments.of(LICENCE.formatted("n", "\"\"", "null", "artefact"), "/licence/notice"),
                Arguments.of(LICENCE.formatted("n", "7", "null", "artefact"), "/licence/notice"),
                Arguments.of(LICENCE.formatted("n", "null", "\" \"", "artefact"), "/licence/reserved_name"),
                Arguments.of("{\"name\":\"n\",\"reserved_name\":null,\"read_from\":\"artefact\"}", "/licence/notice"),
                Arguments.of(licence("n").replace("{", "{\"url\":\"x\","), "/licence/url"));
    }

    @ParameterizedTest(name = "{1}: {0}")
    @MethodSource("refusedLicences")
    @DisplayName("a licence outside the closed form is refused at its pointer and the level below holds")
    void refusesTheLicence(String licence, String pointer) throws Exception {
        var catalogue = ServerTemplateLevels.patched(base, "\"licence\":" + licence, Set.of());
        var findings = catalogue.refused();

        assertAll("The refused licence",
                () -> assertEquals(List.of(Code.CATALOGUE_RECORD_INVALID),
                        findings.stream().map(CatalogueFinding::code).toList(), "the record is invalid, once"),
                () -> assertTrue(String.valueOf(findings.getFirst().pointer()).endsWith(pointer),
                        "the pointer names the member"),
                () -> assertEquals(ServerTemplateLevels.RELEASE_VERSION, ServerTemplateLevels.version(catalogue),
                        "the record of the level below stays in force"));
    }

    @Test
    @DisplayName("two records that differ in the licence alone have different digests")
    void theLicenceEntersTheDigest() {
        var name = name();
        var first = ServerTemplateLevels.release(base, ServerTemplateLevels.completeRecord("[]", licence(name)), Set.of());
        var second = ServerTemplateLevels.release(base, ServerTemplateLevels.completeRecord("[]", licence(name + "x")),
                Set.of());

        assertNotEquals(ServerTemplateCatalogue.pin(first.records().getFirst()),
                ServerTemplateCatalogue.pin(second.records().getFirst()), "another licence has another digest");
    }
}
