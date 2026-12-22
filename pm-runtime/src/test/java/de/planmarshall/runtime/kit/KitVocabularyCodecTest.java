/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

import static de.planmarshall.runtime.kit.KitItemFixtures.id;
import static de.planmarshall.runtime.kit.KitItemFixtures.technology;
import static de.planmarshall.runtime.kit.KitSchemaCheck.member;
import static de.planmarshall.runtime.kit.KitSchemaCheck.violations;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.domain.WhenPredicate;
import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The closed document {@code kit/vocabulary.json} (PM-SKILL-6) and its parity with {@code kit-vocabulary.schema.json}:
 * the operator's technologies and aliases are read back as written, and what the codec refuses by shape the schema
 * refuses too. The member names are contracts; names, globs and dependencies are generated.
 */
@EnableGeneratorController
@DisplayName("Kit vocabulary codec")
class KitVocabularyCodecTest {

    private static final String SCHEMA = "de/planmarshall/runtime/kit/kit-vocabulary.schema.json";
    private static final Path FILE = Path.of("vocabulary.json");

    private static OperatorTechnology everyPredicate(String name) {
        return technology(name).toBuilder().detectionRule(new WhenPredicate("maven", "jar", "pom", "org.example:lib",
                "web/**", "Dockerfile")).build();
    }

    private static KitVocabularyCodec.Document document(OperatorTechnology... technologies) {
        return KitVocabularyCodec.Document.of(List.of(technologies), Map.of("alias-of", technologies[0].name()), 5L);
    }

    private static KitVocabularyCodec.Document read(String document) {
        return KitVocabularyCodec.read(FILE, document.getBytes(UTF_8));
    }

    @Test
    @DisplayName("technologies with every predicate, their globs and the aliases survive a round trip")
    void roundTrip() {
        var document = document(everyPredicate(id("t")), technology(id("u")));

        var written = KitVocabularyCodec.write(document);

        assertAll(
                () -> assertEquals(document, KitVocabularyCodec.read(FILE, written), "the document is read back"),
                () -> assertArrayEquals(written, KitVocabularyCodec.write(KitVocabularyCodec.read(FILE, written)),
                        "a second write changes no byte"));
    }

    static Stream<Arguments> refusedDocuments() {
        return Stream.of(
                Arguments.of("an undeclared technology member", "\"ecosystem\": ", "\"extra\": 1, \"ecosystem\": "),
                Arguments.of("an undeclared predicate", "\"dependency_contains\": ", "\"language\": "),
                Arguments.of("a blank predicate", "\"dependency_contains\": \"",
                        "\"file_exists\": \" \", \"dependency_contains\": \""),
                Arguments.of("a missing parent", "\"parent\": \"java\", ", ""),
                Arguments.of("a missing detection rule", "\"detection_rule\": ", "\"rule\": "),
                Arguments.of("an ecosystem outside its grammar", "\"ecosystem\": \"java\"",
                        "\"ecosystem\": \"Java!\""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedDocuments")
    @DisplayName("a technology that breaks its closed shape is refused by the codec and by the schema")
    void refused(String name, String member, String replacement) {
        var technology = technology(id("t"));
        var valid = JsonValue.parse(KitVocabularyCodec.write(KitVocabularyCodec.Document.of(List.of(technology),
                Map.of(), 1L)));
        var broken = valid.toJson().replace(member, replacement);
        assertNotEquals(valid.toJson(), broken, "the case must change the valid document");
        var brokenEntry = member(JsonValue.parse(broken.getBytes(UTF_8)), "technologies", technology.name());

        assertAll(
                () -> assertThrows(StoreRefusal.class, () -> read(broken), "the codec should refuse the document"),
                () -> assertFalse(violations(SCHEMA, "technology", brokenEntry).isEmpty(),
                        "the schema should refuse the technology"));
    }

    @Test
    @DisplayName("a concern named twice is refused, as the schema's uniqueItems says")
    void concernTwice() {
        var valid = new String(KitVocabularyCodec.write(document(technology(id("t")))), UTF_8);
        var broken = valid.replace("\"concerns\":[\"data\"]", "\"concerns\":[\"data\",\"data\"]");
        assertNotEquals(valid, broken, "the case must change the valid document");

        assertAll(
                () -> assertThrows(StoreRefusal.class, () -> read(broken), "a repeated concern should be refused"),
                () -> assertEquals(JsonValue.parse("true".getBytes(UTF_8)), member(KitSchemaCheck.root(SCHEMA), "$defs",
                        "technology", "properties", "concerns", "uniqueItems"), "the schema says the same"));
    }

    @Test
    @DisplayName("a technology whose rule names no predicate would match every module and is refused")
    void emptyRule() {
        var refusal = assertThrows(StoreRefusal.class, () -> read("""
                        {"format_version":1,"revision":1,"technologies":{"jpa":{"ecosystem":"java","parent":"java",
                         "concerns":[],"detection_rule":{},"file_globs":[]}},"aliases":{}}"""),
                "an empty rule should be refused");

        assertTrue(refusal.getMessage().contains("technology_without_detection_rule"),
                "the refusal names the missing rule");
    }

    @Test
    @DisplayName("a written vocabulary is valid and has exactly the schema's members")
    void parity() {
        var technology = everyPredicate(id("t"));
        var written = JsonValue.parse(KitVocabularyCodec.write(document(technology)));
        var entry = member(written, "technologies", technology.name());

        assertAll(
                () -> assertEquals(List.of(), violations(SCHEMA, written), "the vocabulary is valid"),
                () -> assertEquals(List.of(), violations(SCHEMA, "technology", entry), "the technology is valid"),
                () -> assertEquals(KitSchemaCheck.names(SCHEMA, "properties"),
                        List.copyOf(((JsonObject) written).members().keySet()), "the members are the schema's"),
                () -> assertEquals(KitSchemaCheck.strings(SCHEMA, "required"),
                        KitSchemaCheck.names(SCHEMA, "properties"), "every member is required"),
                () -> assertEquals(KitSchemaCheck.names(SCHEMA, "$defs", "technology", "properties"),
                        List.copyOf(((JsonObject) entry).members().keySet()),
                        "the technology members are the schema's"),
                () -> assertEquals(KitSchemaCheck.names(SCHEMA, "$defs", "technology", "properties",
                                "detection_rule", "properties"),
                        List.copyOf(((JsonObject) member(entry, "detection_rule")).members().keySet()),
                        "the predicates are the schema's"));
    }
}
