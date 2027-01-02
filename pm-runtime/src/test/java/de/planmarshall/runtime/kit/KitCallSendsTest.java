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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.role.corpus.JsonValue;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;

/**
 * What a call to a remote server sends (Kits § What a Call Sends): the host of its URL and, per tool, the names of the
 * parameters of the recorded input schema, the required ones marked, derived from the schema alone. The rule of an
 * unattended update compares the parameter names of every recorded tool.
 */
@EnableGeneratorController
@DisplayName("Kit call sends")
class KitCallSendsTest {

    private static String word() {
        return KitItemFixtures.word();
    }

    private static KitTool tool(String name, String description, String schema) {
        return KitTool.builder().name(name).description(description)
                .inputSchema((JsonObject) JsonValue.parse(schema.getBytes(UTF_8))).build();
    }

    private static KitTool tool(String schema) {
        return tool("open", word(), schema);
    }

    @Test
    @DisplayName("the host and the top-level parameter names with their required mark are derived")
    void hostAndParameters() {
        var host = word() + ".example";
        var schema = "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
                + "\"url\":{\"type\":\"string\"},\"depth\":{\"type\":\"integer\"},"
                + "\"filter\":{\"type\":\"object\",\"properties\":{\"nested\":{\"type\":\"string\"}}}},"
                + "\"required\":[\"url\"]}";

        var sends = KitCallSends.of("https://" + host + "/mcp", List.of(tool(schema)));

        var tool = sends.tools().getFirst();
        assertAll(
                () -> assertEquals(host, sends.host(), "the host of the address is shown"),
                () -> assertEquals("open", tool.tool(), "the tool is named by its fetched name"),
                () -> assertEquals(List.of(new KitCallSends.Parameter("url", true),
                                new KitCallSends.Parameter("depth", false),
                                new KitCallSends.Parameter("filter", false)),
                        tool.parameters(), "the top-level parameter names carry their required mark"),
                () -> assertFalse(tool.admitsUnnamed(),
                        "a closed schema admits no member it does not name"),
                () -> assertTrue(tool.parameters().stream().noneMatch(parameter -> "nested".equals(parameter.name())),
                        "a nested object's member is no call parameter"));
    }

    @Test
    @DisplayName("a schema that admits unnamed members is shown as such and never as an empty list")
    void unnamedMembersNeverAnEmptyList() {
        var byReference = KitCallSends.of("https://a.example/", List.of(tool("{\"$ref\":\"#/$defs/x\"}")));
        var bareObject = KitCallSends.of("https://a.example/", List.of(tool("{\"type\":\"object\"}")));
        var openObject = KitCallSends.of("https://a.example/",
                List.of(tool("{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"string\"}}}")));
        var patterned = KitCallSends.of("https://a.example/", List.of(tool(
                "{\"type\":\"object\",\"additionalProperties\":false,\"patternProperties\":{"
                        + "\"^x-\":{\"type\":\"string\"}}}")));
        var composed = KitCallSends.of("https://a.example/", List.of(tool(
                "{\"allOf\":[{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"string\"}}}]}")));

        assertAll(
                () -> assertTrue(byReference.tools().getFirst().admitsUnnamed(),
                        "a reference is not enumerated and admits unnamed members"),
                () -> assertTrue(bareObject.tools().getFirst().admitsUnnamed(),
                        "a bare object admits unnamed members"),
                () -> assertTrue(openObject.tools().getFirst().admitsUnnamed(),
                        "an open object admits unnamed members beside the named ones"),
                () -> assertTrue(patterned.tools().getFirst().admitsUnnamed(),
                        "patternProperties admit unnamed members"),
                () -> assertTrue(composed.tools().getFirst().admitsUnnamed(),
                        "a composed schema admits members it does not name"),
                () -> assertEquals(List.of(new KitCallSends.Parameter("a", false)),
                        openObject.tools().getFirst().parameters(), "the named parameters stay listed"));
    }

    @Test
    @DisplayName("a scalar schema lists no parameters and malformed schemas fail closed")
    void scalarAndMalformedSchemas() {
        var scalar = KitCallSends.of("https://a.example/", List.of(tool(
                "{\"type\":\"string\",\"properties\":{\"a\":{\"type\":\"string\"}}}")));
        var malformedProperties = KitCallSends.of("https://a.example/", List.of(tool(
                "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":[]}")));
        var malformedRequired = KitCallSends.of("https://a.example/", List.of(tool(
                "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{\"a\":{}},"
                        + "\"required\":\"a\"}")));
        var conditional = KitCallSends.of("https://a.example/", List.of(tool(
                "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{\"a\":{}},"
                        + "\"dependentRequired\":{\"a\":[\"b\"]}}")));
        var emptyTypeNames = KitCallSends.of("https://a.example/", List.of(tool("{\"type\":[\"\"]}")));
        var emptyTypeList = KitCallSends.of("https://a.example/", List.of(tool("{\"type\":[]}")));
        var unknownType = KitCallSends.of("https://a.example/", List.of(tool("{\"type\":\"strange\"}")));

        assertAll(
                () -> assertTrue(scalar.tools().getFirst().parameters().isEmpty(),
                        "a scalar schema lists no parameters"),
                () -> assertFalse(scalar.tools().getFirst().admitsUnnamed(),
                        "a scalar schema admits no unspecified members"),
                () -> assertTrue(malformedProperties.tools().getFirst().admitsUnnamed(),
                        "malformed properties fail closed as unnamed members"),
                () -> assertTrue(malformedRequired.tools().getFirst().admitsUnnamed(),
                        "a malformed required list fails closed as unnamed members"),
                () -> assertTrue(conditional.tools().getFirst().admitsUnnamed(),
                        "conditional requiredness is shown as unnamed members"),
                () -> assertTrue(emptyTypeNames.tools().getFirst().admitsUnnamed(),
                        "an empty type name fails closed as unnamed members"),
                () -> assertTrue(emptyTypeList.tools().getFirst().admitsUnnamed(),
                        "an empty type list fails closed as unnamed members"),
                () -> assertTrue(unknownType.tools().getFirst().admitsUnnamed(),
                        "an unknown type name fails closed as unnamed members"));
    }

    @Test
    @DisplayName("the rule refuses an added, a removed and a renamed parameter, each alone")
    void refusesChangedNamesAlone() {
        var base = tool("{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
                + "\"a\":{\"type\":\"string\"},\"b\":{\"type\":\"integer\"}},\"required\":[\"a\"]}");

        assertAll(
                () -> assertFalse(KitCallSends.namesUnchanged(List.of(base), List.of(tool(
                                "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
                                        + "\"a\":{\"type\":\"string\"},\"b\":{\"type\":\"integer\"},"
                                        + "\"c\":{\"type\":\"string\"}},\"required\":[\"a\"]}"))),
                        "an added parameter is refused"),
                () -> assertFalse(KitCallSends.namesUnchanged(List.of(base), List.of(tool(
                                "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
                                        + "\"a\":{\"type\":\"string\"}},\"required\":[\"a\"]}"))),
                        "a removed parameter is refused"),
                () -> assertFalse(KitCallSends.namesUnchanged(List.of(base), List.of(tool(
                                "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
                                        + "\"a\":{\"type\":\"string\"},\"renamed\":{\"type\":\"integer\"}},"
                                        + "\"required\":[\"a\"]}"))),
                        "a renamed parameter is refused"));
    }

    @Test
    @DisplayName("a changed description with the same names passes the rule")
    void changedDescriptionPasses() {
        var base = tool("{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{"
                + "\"a\":{\"type\":\"string\"},\"b\":{\"type\":\"integer\"}},\"required\":[\"a\"]}");
        var changed = tool("open", word(), "{\"type\":\"object\",\"additionalProperties\":false,"
                + "\"properties\":{\"b\":{\"type\":\"integer\"},\"a\":{\"type\":\"string\"}}}");

        var sends = KitCallSends.of("https://a.example/", List.of(base));
        assertAll(
                () -> assertTrue(KitCallSends.namesUnchanged(List.of(base), List.of(changed)),
                        "the same parameter names pass the rule"),
                () -> assertTrue(sends.tools().getFirst().parameters().stream()
                                .noneMatch(parameter -> "description".equals(parameter.name())),
                        "description is no parameter"));
    }
}
