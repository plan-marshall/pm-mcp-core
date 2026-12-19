/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;

/**
 * The differential test of the enrichment schema and its Java reader (Domain Extensions § Configuration File Kinds,
 * Architecture enrichment; ADR core-architecture/007): the same documents are fed to {@link EnrichmentFile} and to the
 * JSON Schema of {@code enriched.schema.json}, and both must agree on accept and refuse. The documents are derived from
 * the schema itself, so a property, required member, enum or nested item a schema change adds is exercised without an
 * edit here; the parity holds for the keywords the reader derives (properties, types, enum, const, required,
 * additionalProperties and items) on their supported type combinations, while a keyword the reader ignores
 * ({@code minLength}, {@code pattern}, {@code minItems}) or a keyword/type combination it does not support (for example
 * {@code const} on a boolean-typed node) is not exercised and the reader would not enforce it.
 */
@EnableGeneratorController
@DisplayName("The enrichment file schema and reader agree")
class EnrichmentFileSchemaParityTest {

    private static Map<?, ?> schema;

    private static Schema compiled;

    @BeforeAll
    static void loadSchema() {
        schema = SchemaResource.load(EnrichmentFile.SCHEMA);
        compiled = SchemaValidation.compile(SchemaResource.text(EnrichmentFile.SCHEMA));
    }

    private static String module() {
        return Generators.letterStrings(6, 10).next().toLowerCase(Locale.ROOT);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> properties(Map<?, ?> node) {
        return (Map<String, Object>) node.get("properties");
    }

    private static Object sampleValue(String name, Map<?, ?> property, String module) {
        if (property.containsKey("const")) {
            return property.get("const");
        }
        var type = String.valueOf(property.get("type"));
        return switch (type) {
            case "string" -> {
                if ("module_path".equals(name)) {
                    yield module;
                }
                if (property.get("enum") instanceof List<?> values && !values.isEmpty()) {
                    yield values.getFirst();
                }
                yield "value";
            }
            case "boolean" -> Boolean.TRUE;
            case "integer", "number" -> 1;
            case "array" -> {
                var items = (Map<?, ?>) property.get("items");
                yield new ArrayList<>(List.of(sampleValue(name + "Item", items, module)));
            }
            case "object" -> sampleObject(property, module);
            default -> throw new IllegalStateException("The schema carries an unknown type " + type);
        };
    }

    private static Map<String, Object> sampleObject(Map<?, ?> node, String module) {
        var value = new LinkedHashMap<String, Object>();
        properties(node).forEach((name, property) -> value.put(name,
                sampleValue(name, (Map<?, ?>) property, module)));
        return value;
    }

    private static String json(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String text) {
            return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
        }
        if (value instanceof Map<?, ?> map) {
            var entries = new ArrayList<String>();
            map.forEach((key, item) -> entries.add(json(String.valueOf(key)) + ": " + json(item)));
            return "{" + String.join(", ", entries) + "}";
        }
        if (value instanceof List<?> list) {
            var entries = new ArrayList<String>();
            list.forEach(item -> entries.add(json(item)));
            return "[" + String.join(", ", entries) + "]";
        }
        return String.valueOf(value);
    }

    private static Map<String, Object> validDocument(String module) {
        var document = new LinkedHashMap<String, Object>();
        properties(schema).forEach((name, property) -> document.put(name,
                sampleValue(name, (Map<?, ?>) property, module)));
        return document;
    }

    private static boolean schemaAccepts(String document) {
        return SchemaValidation.validate(compiled, document).isEmpty();
    }

    private static boolean readerAccepts(Path root, String module, String document) throws IOException {
        var file = root.resolve(EnrichmentFile.relativePath(module));
        Files.createDirectories(file.getParent());
        Files.writeString(file, document, StandardCharsets.UTF_8);
        return EnrichmentFile.read(root, module, module) instanceof EnrichmentFile.Reading.Present;
    }

    private static void assertBothAgree(Path root, String module, String label, String document) throws IOException {
        var acceptedBySchema = schemaAccepts(document);
        var acceptedByReader = readerAccepts(root, module, document);
        assertAll(label, () -> assertEquals(acceptedBySchema, acceptedByReader, "Schema and reader agree"));
    }

    private static Object wrongTypedValue(Map<?, ?> property) {
        var type = String.valueOf(property.get("type"));
        if ("null".equals(type) && property.containsKey("const")) {
            return "not-the-const";
        }
        return switch (type) {
            case "string" -> 42;
            case "boolean" -> "not-a-boolean";
            case "integer", "number" -> "not-a-number";
            case "array" -> "not-an-array";
            case "object" -> 42;
            default -> throw new IllegalStateException("The schema carries an unknown type " + type);
        };
    }

    @Test
    @DisplayName("agrees on numeric spellings of format_version 1")
    void agreesOnNumericFormatVersionSpellings(@TempDir Path root) {
        var module = module();
        var valid = json(validDocument(module));

        assertAll("The schema and reader agree on numeric spellings",
                () -> assertBothAgree(root, module, "format_version 1.0",
                        valid.replace("\"format_version\": 1", "\"format_version\": 1.0")),
                () -> assertBothAgree(root, module, "format_version 1e0",
                        valid.replace("\"format_version\": 1", "\"format_version\": 1e0")));
    }

    @Test
    @DisplayName("agrees on a valid document and on every schema-derived refusal")
    void agreesOnDerivedDocuments(@TempDir Path root) throws Exception {
        var module = module();
        var valid = validDocument(module);

        assertBothAgree(root, module, "the valid document", json(valid));

        properties(schema).forEach((name, property) -> {
            var wrongType = new LinkedHashMap<>(valid);
            wrongType.put(name, wrongTypedValue((Map<?, ?>) property));
            try {
                assertBothAgree(root, module, "wrong type of " + name, json(wrongType));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            if (((Map<?, ?>) property).get("enum") instanceof List<?>) {
                var invalidEnum = new LinkedHashMap<>(valid);
                invalidEnum.put(name, "not-in-the-enumeration");
                try {
                    assertBothAgree(root, module, "invalid enum of " + name, json(invalidEnum));
                } catch (IOException e) {
                    throw new IllegalStateException(e);
                }
            }
        });

        var required = (List<?>) schema.get("required");
        for (var name : required) {
            var missing = new LinkedHashMap<>(valid);
            missing.remove(String.valueOf(name));
            assertBothAgree(root, module, "missing required member " + name, json(missing));
        }

        var undeclared = new LinkedHashMap<>(valid);
        undeclared.put("unexpected", true);
        assertBothAgree(root, module, "an undeclared member", json(undeclared));

        for (var topLevel : List.of("[]", "\"text\"", "42", "true", "null")) {
            assertBothAgree(root, module, "a non-object top level " + topLevel, topLevel);
        }
    }

    @Test
    @DisplayName("agrees on every schema-derived key_packages refusal")
    void agreesOnKeyPackagesRefusals(@TempDir Path root) throws Exception {
        var module = module();
        var valid = validDocument(module);
        @SuppressWarnings("unchecked")
        var itemNode = (Map<?, ?>) ((Map<?, ?>) properties(schema).get("key_packages")).get("items");
        var entry = sampleObject(itemNode, module);

        @SuppressWarnings("unchecked")
        var itemProperties = (Map<String, Object>) itemNode.get("properties");
        itemProperties.forEach((name, property) -> {
            var wrongType = new LinkedHashMap<>(entry);
            wrongType.put(name, wrongTypedValue((Map<?, ?>) property));
            var document = new LinkedHashMap<>(valid);
            document.put("key_packages", List.of(wrongType));
            try {
                assertBothAgree(root, module, "key_packages wrong type of " + name, json(document));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });

        var required = (List<?>) itemNode.get("required");
        for (var name : required) {
            var missing = new LinkedHashMap<>(entry);
            missing.remove(String.valueOf(name));
            var document = new LinkedHashMap<>(valid);
            document.put("key_packages", List.of(missing));
            assertBothAgree(root, module, "key_packages missing " + name, json(document));
        }

        var undeclaredEntry = new LinkedHashMap<>(entry);
        undeclaredEntry.put("unexpected", true);
        var undeclaredDocument = new LinkedHashMap<>(valid);
        undeclaredDocument.put("key_packages", List.of(undeclaredEntry));
        assertBothAgree(root, module, "key_packages undeclared member", json(undeclaredDocument));

        var nonStringComponent = new LinkedHashMap<>(entry);
        nonStringComponent.put("components", List.of(42));
        var componentsDocument = new LinkedHashMap<>(valid);
        componentsDocument.put("key_packages", List.of(nonStringComponent));
        assertBothAgree(root, module, "key_packages non-string component", json(componentsDocument));

        var nonObjectEntry = new LinkedHashMap<>(valid);
        nonObjectEntry.put("key_packages", List.of("not-an-object"));
        assertBothAgree(root, module, "key_packages non-object entry", json(nonObjectEntry));
    }

    @Test
    @DisplayName("the valid schema-derived document is accepted by both")
    void validDocumentIsAccepted(@TempDir Path root) {
        var module = module();
        var document = json(validDocument(module));

        assertAll("The schema-derived valid document is accepted",
                () -> assertTrue(schemaAccepts(document), "The JSON Schema accepts the document"),
                () -> assertTrue(readerAccepts(root, module, document), "The reader accepts the document"),
                () -> assertFalse(schemaAccepts("{\"format_version\": 1}"),
                        "The schema refuses an incomplete document"),
                () -> assertInstanceOf(EnrichmentFile.Reading.Refused.class,
                        refusedOf(root, module), "The reader refuses an incomplete document"));
    }

    private static EnrichmentFile.Reading refusedOf(Path root, String module) throws IOException {
        var file = root.resolve(EnrichmentFile.relativePath(module));
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"format_version\": 1}", StandardCharsets.UTF_8);
        return EnrichmentFile.read(root, module, module);
    }
}
