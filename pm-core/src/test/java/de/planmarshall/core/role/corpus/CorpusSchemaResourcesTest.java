/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.role.corpus;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;
import de.planmarshall.core.role.corpus.JsonValue.JsonString;

/**
 * The schema resource of the imported item format (PM-WORK-6): every item the codec writes is valid against it, and
 * it is closed at every level and uses only the keyword subset the corpus validator evaluates. The schemas of the
 * source formats are checked the same way in the repository {@code pm-mcp-verification}.
 */
// Every datum in this class is a contract: the shared corpus fixtures, their wire names and the schema keywords.
@DisplayName("Corpus schema resources")
class CorpusSchemaResourcesTest {

    private static final String IMPORTED_SCHEMA = "imported-item.schema.json";
    private static final String ITEM_SCHEMA = "verification-item.schema.json";

    /** The validation keywords the corpus validator evaluates. */
    private static final Set<String> SUBSET = Set.of("type", "required", "additionalProperties", "properties",
            "items", "enum", "const", "pattern", "minItems", "maxLength", "minimum", "maximum");

    /** The annotation keywords that carry no validation. */
    private static final Set<String> ANNOTATIONS = Set.of("$schema", "$id", "title", "description");

    /** The member whose value is a literal JSON Schema, not a record of the corpus formats. */
    private static final String ANSWER_SCHEMA_MEMBER = "answer_schema";


    static String resource(String name) {
        try (var in = CorpusSchemaResourcesTest.class.getResourceAsStream(name)) {
            assertNotNull(in, "the schema resource exists beside the package");
            return new String(in.readAllBytes(), UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<?> validate(String schemaName, byte[] document) {
        var schema = SchemaValidation.compile(resource(schemaName));
        return SchemaValidation.validate(schema, new String(document, UTF_8));
    }

    /** @return each violation of the document followed by the document, so a failure shows what was validated */
    private static List<String> violationsIn(String schemaName, byte[] document) {
        var text = new String(document, UTF_8);
        return validate(schemaName, document).stream().map(violation -> violation + " in " + text).toList();
    }

    static Stream<Arguments> writtenDocuments() {
        return Stream.of(
                Arguments.of("closed imported item", IMPORTED_SCHEMA,
                        ImportedItemCodec.write(ImportedItemCodecTest.closedItem())),
                Arguments.of("open imported item with a group and a contamination note", IMPORTED_SCHEMA,
                        ImportedItemCodec.write(ImportedItemCodecTest.openItem())),
                Arguments.of("closed imported item against the item schema", ITEM_SCHEMA,
                        ImportedItemCodec.write(ImportedItemCodecTest.closedItem())),
                Arguments.of("open imported item against the item schema", ITEM_SCHEMA,
                        ImportedItemCodec.write(ImportedItemCodecTest.openItem())));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("writtenDocuments")
    @DisplayName("a document a codec writes is valid against its schema resource")
    void writtenDocumentIsValid(String name, String schemaName, byte[] document) {
        assertEquals(List.of(), violationsIn(schemaName, document), "the written document has no schema violation");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"source-manifest.schema.json", "source-overlay.schema.json"})
    @DisplayName("pm-core carries no schema of the source formats, which only the unshipped import reads")
    void noSourceSchemaShipped(String name) {
        assertNull(ImportedItemCodec.class.getResource(name), "the schema of a source format is no resource of pm-core");
    }

    @Test
    @DisplayName("the item schema carries the id the validator and the codec name, and both schemas require it in $schema")
    void schemaIdIsOne() {
        var item = (JsonObject) JsonValue.parse(resource(ITEM_SCHEMA).getBytes(UTF_8));
        var imported = (JsonObject) JsonValue.parse(resource(IMPORTED_SCHEMA).getBytes(UTF_8));

        assertAll(
                () -> assertEquals(new JsonString(CorpusValidator.ITEM_SCHEMA_ID), item.get("$id").orElseThrow(),
                        "the $id of the item schema"),
                () -> assertEquals(new JsonString(CorpusValidator.ITEM_SCHEMA_ID), constOf(item),
                        "the $schema of an item is the $id of the item schema"),
                () -> assertEquals(new JsonString(CorpusValidator.ITEM_SCHEMA_ID), constOf(imported),
                        "the $schema of an imported item is that $id"));
    }

    private static JsonValue constOf(JsonObject schema) {
        var properties = (JsonObject) schema.get("properties").orElseThrow();
        return ((JsonObject) properties.get("$schema").orElseThrow()).get("const").orElseThrow();
    }

    @Nested
    @DisplayName("the validator is a real verdict")
    class Controls {

        @Test
        @DisplayName("an imported item of another provenance kind is rejected")
        void itemOtherKind() {
            var text = new String(ImportedItemCodec.write(ImportedItemCodecTest.closedItem()), UTF_8)
                    .replace("\"fetched\"", "\"extracted\"");

            assertFalse(validate(IMPORTED_SCHEMA, text.getBytes(UTF_8)).isEmpty(),
                    "an item of another provenance kind is rejected");
        }

        @Test
        @DisplayName("an imported item with an empty contamination note is rejected")
        void emptyContamination() {
            var item = new String(ImportedItemCodec.write(ImportedItemCodecTest.closedItem()), UTF_8)
                    .replace("\"canary\"", "\"contamination\" : \"\",\n  \"canary\"");

            assertFalse(validate(IMPORTED_SCHEMA, item.getBytes(UTF_8)).isEmpty(),
                    "an item with an empty contamination is rejected");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {IMPORTED_SCHEMA})
    @DisplayName("a schema uses only the keyword subset, and is closed at every level apart from a literal answer schema")
    void keywordSubsetAndClosed(String schemaName) throws Exception {
        var problems = new ArrayList<String>();
        try (var parser = new JsonFactory().createParser(resource(schemaName))) {
            parser.nextToken();
            walk(parser, "$", problems);
        }

        assertEquals(List.of(), problems, "a schema uses only the supported keyword subset");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {IMPORTED_SCHEMA})
    @DisplayName("every string member a non-trivial pattern matches carries a maxLength")
    void everyPatternedStringHasABound(String schemaName) {
        var unbounded = stringSchemas(schemaName).entrySet().stream()
                .filter(entry -> patternOf(entry.getValue()) != null
                        && !LITERAL_PATTERN.equals(patternOf(entry.getValue()))
                        && maxLengthOf(entry.getValue()).isEmpty())
                .map(Map.Entry::getKey)
                .toList();

        assertEquals(List.of(), unbounded, "a string with a non-trivial pattern and no maxLength");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {IMPORTED_SCHEMA})
    @DisplayName("the literal pattern . carries no bound")
    void literalPatternIsUnbounded(String schemaName) {
        var bounded = stringSchemas(schemaName).entrySet().stream()
                .filter(entry -> LITERAL_PATTERN.equals(patternOf(entry.getValue()))
                        && maxLengthOf(entry.getValue()).isPresent())
                .map(Map.Entry::getKey)
                .toList();

        assertEquals(List.of(), bounded, "a literal pattern with a maxLength");
    }

    @Test
    @DisplayName("a member with a non-trivial pattern and no bound is reported, so a member added without one fails")
    void unboundedPatternReported() {
        var sample = "{\"type\": \"object\", \"properties\": {"
                + "\"a\": {\"type\": \"string\", \"pattern\": \"x\"},"
                + "\"b\": {\"type\": \"array\", \"items\": {\"type\": \"string\", \"pattern\": \"y\"}},"
                + "\"c\": {\"type\": \"string\", \"pattern\": \".\"},"
                + "\"d\": {\"type\": \"string\", \"pattern\": \"z\", \"maxLength\": 4}}}";
        var schemas = stringSchemasOf(JsonValue.parse(sample.getBytes(UTF_8)));

        assertAll(
                () -> assertEquals(List.of("$.a", "$.b[]"), schemas.keySet().stream()
                        .filter(path -> patternOf(schemas.get(path)) != null
                                && !LITERAL_PATTERN.equals(patternOf(schemas.get(path)))
                                && maxLengthOf(schemas.get(path)).isEmpty())
                        .toList(), "the patterned members without a bound"),
                () -> assertEquals(List.of("$.d"), schemas.keySet().stream()
                        .filter(path -> maxLengthOf(schemas.get(path)).isPresent())
                        .toList(), "the members that carry a bound"));
    }

    @Test
    @DisplayName("an object schema that names no property is rejected when it is not closed")
    void objectSchemaWithoutPropertiesIsRejected() throws Exception {
        assertFalse(problemsOf("{\"type\": \"object\"}").isEmpty(),
                "an unclosed object schema is rejected");
    }

    /** The literal pattern of the members that admit any text: the schema's {@code .}. */
    private static final String LITERAL_PATTERN = ".";

    /** @return the string schemas of a schema resource, by path, as {@code properties} and {@code items} nest them */
    private static Map<String, JsonObject> stringSchemas(String schemaName) {
        return stringSchemasOf(JsonValue.parse(resource(schemaName).getBytes(UTF_8)));
    }

    /**
     * @param schema a schema document
     * @return the string schemas below it, by path, each with the {@code pattern} or {@code maxLength} it carries
     */
    private static Map<String, JsonObject> stringSchemasOf(JsonValue schema) {
        var found = new LinkedHashMap<String, JsonObject>();
        collect(schema, "$", found);
        return found;
    }

    private static void collect(JsonValue schema, String path, Map<String, JsonObject> found) {
        if (!(schema instanceof JsonObject object)) {
            return;
        }
        if (object.get("pattern").isPresent() || object.get("maxLength").isPresent()) {
            found.put(path, object);
        }
        if (object.get("properties").orElse(null) instanceof JsonObject properties) {
            properties.members().forEach((name, child) -> collect(child, path + "." + name, found));
        }
        object.get("items").ifPresent(items -> collect(items, path + "[]", found));
    }

    /** @return the pattern of a schema member, or {@code null} when it carries none */
    private static String patternOf(JsonObject schema) {
        return schema.get("pattern").orElse(null) instanceof JsonString(var pattern) ? pattern : null;
    }

    /** @return the maxLength of a schema member; empty when it carries none */
    private static Optional<JsonValue> maxLengthOf(JsonObject schema) {
        return schema.get("maxLength");
    }

    @Test
    @DisplayName("a literal answer schema is left open")
    void literalAnswerSchemaIsLeftOpen() throws Exception {
        var closedRecord = "{\"type\": \"object\", \"additionalProperties\": false, \"properties\": "
                + "{ \"answer_schema\": { \"type\": \"object\" } }}";

        assertEquals(List.of(), problemsOf(closedRecord), "a literal answer schema is left open");
    }

    private static List<String> problemsOf(String schema) throws Exception {
        var problems = new ArrayList<String>();
        try (var parser = new JsonFactory().createParser(schema.getBytes(UTF_8))) {
            parser.nextToken();
            walk(parser, "$", problems);
        }
        return problems;
    }

    /**
     * Walks one schema object, positioned on its start; reports a foreign keyword and an object schema that is not
     * closed — whether it enumerates properties or only admits an object. The value of an {@code answer_schema} member
     * is a literal JSON Schema the corpus holds as an opaque slot, not a record of the format, so it is left open by
     * design: the walk does not descend into it, and its keywords are not held to the subset.
     */
    private static void walk(JsonParser parser, String path, List<String> problems) throws IOException {
        var keywords = new HashSet<String>();
        var closed = false;
        var objectType = false;
        while (parser.nextToken() == JsonToken.FIELD_NAME) {
            var keyword = parser.currentName();
            keywords.add(keyword);
            var token = parser.nextToken();
            if (!SUBSET.contains(keyword) && !ANNOTATIONS.contains(keyword)) {
                problems.add(path + ": keyword '" + keyword + "' is outside the subset");
            }
            switch (keyword) {
                case "properties" -> {
                    while (parser.nextToken() == JsonToken.FIELD_NAME) {
                        var property = parser.currentName();
                        parser.nextToken();
                        if (ANSWER_SCHEMA_MEMBER.equals(property)) {
                            parser.skipChildren();
                        } else {
                            walk(parser, path + "." + property, problems);
                        }
                    }
                }
                case "items" -> walk(parser, path + "[]", problems);
                case "additionalProperties" -> closed = token == JsonToken.VALUE_FALSE;
                case "type" -> {
                    if (token == JsonToken.START_ARRAY) {
                        while (parser.nextToken() != JsonToken.END_ARRAY) {
                            objectType |= "object".equals(parser.getText());
                        }
                    } else {
                        objectType = "object".equals(parser.getText());
                    }
                }
                default -> parser.skipChildren();
            }
        }
        if ((objectType || keywords.contains("properties")) && !closed) {
            problems.add(path + ": an object schema without additionalProperties false");
        }
    }
}
