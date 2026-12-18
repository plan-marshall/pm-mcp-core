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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.Builder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.role.corpus.ImportedItem.Grading;
import de.planmarshall.core.role.corpus.ImportedItem.GradingMethod;
import de.planmarshall.core.role.corpus.ImportedItem.Input;
import de.planmarshall.core.role.corpus.ImportedItem.Origin;
import de.planmarshall.core.role.corpus.ImportedItem.Provenance;
import de.planmarshall.core.role.corpus.ImportedItem.Review;
import de.planmarshall.core.role.corpus.ImportedItem.ReviewStatus;
import de.planmarshall.core.role.corpus.ImportedItem.RubricItem;
import de.planmarshall.core.role.corpus.ImportedItem.Target;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.StoreRefusal.Outcome;

/**
 * An imported item (PM-WORK-6): the corpus item format, tightened, written deterministically in the order of the
 * schema and read back in exactly that shape; a refusal names the file. Every test runs under a default locale with
 * non-Latin digits, so the numbers of a document and of a refusal must be ASCII digits.
 */
@EnableGeneratorController
@ExtendWith(NonLatinDigits.class)
@DisplayName("Imported item codec")
class ImportedItemCodecTest {

    private static final Path FILE = Path.of("/cache/items/screening/sample-set/q-1.json");
    private static final URI REPOSITORY = URI.create("https://github.com/example/sample-set");
    // static: only the commit both fixture items carry and read back unchanged
    private static final String COMMIT = "%040x".formatted(Generators.longs().next());
    // static: only the canary both fixture items carry and read back unchanged
    private static final String CANARY = "canary-" + "%016x".formatted(Generators.longs().next());
    private static final JsonValue ANSWER_SCHEMA =
            JsonValue.parse("{\"type\": \"object\"}".getBytes(StandardCharsets.UTF_8));
    // static: only the group of the open fixture item, read back from that same item
    private static final String GROUP = Generators.letterStrings(5, 20).next();
    // static: only the note of the open fixture item, read back from that same item
    private static final String CONTAMINATION = Generators.letterStrings(10, 40).next();

    /** A closed item with only the required members. */
    static ImportedItem closedItem() {
        return new ImportedItem("screening/sample-set/q-1", "screening/sample-set", "screening", "sample question",
                List.of(), null, new Input("Which holds?", "Subject: logic", List.of("first", "second"), null),
                new Target("first", "the first holds", List.of(), List.of(), false),
                new Grading(GradingMethod.EXACT_CHOICE, null, null),
                new Provenance(LocalDate.of(2026, 10, 14), new Origin(REPOSITORY, COMMIT, "data/test.csv", 2),
                        List.of("2026-10-14: generated from row 2 of data/test.csv")),
                new Review(ReviewStatus.DRAFT, null, null, null), null, CANARY);
    }

    /** An open item with every optional member. */
    static ImportedItem openItem() {
        return new ImportedItem("review/sample-set/q-7", "review/sample-set", "review", "open question",
                List.of("imported", "review"), GROUP,
                new Input("Review the change.", "diff --git a b", null, ANSWER_SCHEMA),
                new Target("report the defect", "one defect is seeded", List.of("name the defect"),
                        List.of(new RubricItem("d1", "the off-by-one")), true),
                new Grading(GradingMethod.RUBRIC_ITEMS, "strict judge", new BigDecimal("0.75")),
                new Provenance(LocalDate.of(2026, 10, 14), new Origin(REPOSITORY, COMMIT, "data/big.jsonl", 7),
                        List.of("2026-10-14: generated", "2026-10-15: reviewed")),
                new Review(ReviewStatus.CONFIRMED, "operator", LocalDate.of(2026, 10, 15), "checked"), CONTAMINATION,
                CANARY);
    }

    private static String text(ImportedItem item) {
        return new String(ImportedItemCodec.write(item), StandardCharsets.UTF_8);
    }

    private static StoreRefusal refusalOf(String document) {
        var bytes = document.getBytes(StandardCharsets.UTF_8);
        return assertThrows(StoreRefusal.class, () -> ImportedItemCodec.read(FILE, bytes),
                "a document that is no item is refused");
    }

    private static void assertUnreadable(StoreRefusal refusal, String detail) {
        assertAll(
                () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(), "the refusal outcome is UNREADABLE"),
                () -> assertEquals(FILE, refusal.file(), "the refusal names the file"),
                () -> assertTrue(refusal.getMessage().startsWith(FILE.toString()),
                        "the refusal message starts with the file"),
                () -> assertTrue(refusal.getMessage().contains(detail), "the refusal message names what is wrong"));
    }

    @Nested
    @DisplayName("round trip")
    class RoundTrip {

        static Stream<Arguments> items() {
            return Stream.of(Arguments.of("closed item, required members only", closedItem()),
                    Arguments.of("open item, every optional member", openItem()));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("items")
        @DisplayName("a written item reads back equal and writes again byte for byte")
        void byteForByte(String name, ImportedItem item) {
            var written = ImportedItemCodec.write(item);

            var reread = ImportedItemCodec.read(FILE, written);

            assertAll(
                    () -> assertEquals(item, reread, "the item is read back equal"),
                    () -> assertArrayEquals(written, ImportedItemCodec.write(reread),
                            "the item is written again byte for byte"));
        }

        @Test
        @DisplayName("the members are written in the order of the schema")
        void schemaOrder() {
            var text = text(openItem());

            var order = List.of("\"$schema\" :", "\"schema_version\" :", "\"id\" :", "\"topic\" :", "\"role\" :", "\"title\" :",
                    "\"tags\" :", "\"group\" :", "\"input\" :", "\"target\" :", "\"grading\" :", "\"provenance\" :",
                    "\"review\" :", "\"contamination\" :", "\"canary\" :");
            for (var index = 1; index < order.size(); index++) {
                var before = order.get(index - 1);
                var after = order.get(index);
                assertTrue(text.indexOf(before) < text.indexOf(after), "each member is written before the next one");
            }
        }

        @Test
        @DisplayName("an optional member without a value is not written")
        void optionalMembersAbsent() {
            var text = text(closedItem());

            assertAll(
                    () -> assertFalse(text.contains("\"tags\""), "the absent tags member is not written"),
                    () -> assertFalse(text.contains("\"group\""), "the absent group member is not written"),
                    () -> assertFalse(text.contains("\"contamination\""),
                            "the absent contamination member is not written"),
                    () -> assertFalse(text.contains("\"alternatives\""),
                            "the absent alternatives member is not written"),
                    () -> assertFalse(text.contains("\"items\""), "the absent items member is not written"),
                    () -> assertFalse(text.contains("\"expected_empty\""),
                            "the absent expected_empty member is not written"),
                    () -> assertFalse(text.contains("\"judge\""), "the absent judge member is not written"),
                    () -> assertFalse(text.contains("\"pass_threshold\""),
                            "the absent pass_threshold member is not written"),
                    () -> assertFalse(text.contains("\"by\""), "the absent review by member is not written"),
                    () -> assertFalse(text.contains("\"answer_schema\""),
                            "the absent answer_schema member is not written"),
                    () -> assertFalse(text.contains("null"), "no member of the item is written as null"),
                    () -> assertTrue(text.contains("\"kind\" : \"fetched\""),
                            "the provenance kind is written as fetched"));
        }

        @Test
        @DisplayName("the answer schema of an open item is written inside the input")
        void answerSchemaWritten() {
            var text = text(openItem());

            assertTrue(text.contains("\"answer_schema\" : {\"type\": \"object\"}"),
                    "the answer schema is written inside the input");
        }
    }

    @Nested
    @DisplayName("the schema version and the declared members")
    class DeclaredMembers {

        @Test
        @DisplayName("another schema version is refused")
        void otherSchemaVersion() {
            assertUnreadable(refusalOf(text(closedItem()).replace("\"schema_version\" : 1", "\"schema_version\" : 2")),
                    "'schema_version' 2 is not 1");
        }

        @Test
        @DisplayName("the item names the item schema by its id, and a document without $schema is read")
        void schemaId() {
            var text = text(closedItem());

            assertAll(
                    () -> assertTrue(text.contains("\"$schema\" : \"" + CorpusValidator.ITEM_SCHEMA_ID + "\""),
                            "the document names the item schema by its id"),
                    () -> assertEquals(closedItem(), ImportedItemCodec.read(FILE,
                                    text.replaceFirst("\"\\$schema\" : \"[^\"]*\",\\s*", "").getBytes(StandardCharsets.UTF_8)),
                            "a document without $schema reads back to the item"));
        }

        @Test
        @DisplayName("a $schema that is no id of the item schema is refused")
        void otherSchemaId() {
            assertUnreadable(refusalOf(text(closedItem()).replace(CorpusValidator.ITEM_SCHEMA_ID,
                    "../../schema/verification-item.schema.json")), "'$schema' must be");
        }

        @Test
        @DisplayName("a missing schema version is refused")
        void missingSchemaVersion() {
            assertUnreadable(refusalOf(text(closedItem()).replace("\"schema_version\" : 1,", "")),
                    "'schema_version' is missing");
        }

        @Test
        @DisplayName("a document that is no object is refused")
        void notAnObject() {
            assertUnreadable(refusalOf("[]"), "not a JSON object");
        }

        @Test
        @DisplayName("an undeclared member is refused")
        void undeclared() {
            assertUnreadable(refusalOf(text(closedItem()).replace("\"canary\"", "\"origin\" : \"g\",\n  \"canary\"")),
                    "undeclared field 'origin'");
        }

        @Test
        @DisplayName("an answer_schema outside the input is refused")
        void answerSchemaUndeclared() {
            assertUnreadable(refusalOf(text(closedItem())
                    .replace("\"rationale\" :", "\"answer_schema\" : null,\n  \"rationale\" :")),
                    "undeclared field 'answer_schema'");
        }

        @Test
        @DisplayName("a member twice is refused")
        void twice() {
            assertUnreadable(refusalOf(text(closedItem()).replace("\"role\"", "\"role\" : \"x\",\n  \"role\"")),
                    "field 'role' twice");
        }

        @Test
        @DisplayName("a missing required member is refused")
        void missing() {
            assertUnreadable(refusalOf(text(closedItem()).replace("\"title\" : \"sample question\",", "")),
                    "field 'title' of the item is missing");
        }

        @Test
        @DisplayName("content after the document is refused")
        void contentAfterDocument() {
            assertUnreadable(refusalOf(text(closedItem()) + "{}"), "content after the document");
        }

        @Test
        @DisplayName("a document that is no JSON is refused")
        void notJson() {
            var refusal = refusalOf(text(closedItem()).replace("\"topic\" :", "\"topic\" ::"));

            assertAll(
                    () -> assertUnreadable(refusal, "line"),
                    () -> assertTrue(Pattern.compile("\\(line [0-9]+, column [0-9]+\\)").matcher(refusal.getMessage())
                            .find(), "the refusal message names the line and column"));
        }
    }

    static Stream<Arguments> tightenedValues() {
        return Stream.of(
                Arguments.of("another provenance kind", "\"kind\" : \"fetched\"", "\"kind\" : \"extracted\"",
                        "'kind' must be 'fetched'"),
                Arguments.of("present but empty tags", "\"role\" : \"screening\",",
                        "\"role\" : \"screening\", \"tags\" : [],", "'tags' is present but empty"),
                Arguments.of("a null for the choices", "\"choices\" : [ \"first\", \"second\" ]",
                        "\"choices\" : null", "'choices' must be an array"),
                Arguments.of("expected_empty false", "\"rationale\" : \"the first holds\"",
                        "\"rationale\" : \"the first holds\", \"expected_empty\" : false",
                        "'expected_empty' is present but not true"),
                Arguments.of("present but empty rubric items", "\"rationale\" : \"the first holds\"",
                        "\"rationale\" : \"the first holds\", \"items\" : []", "'items' is present but empty"),
                Arguments.of("a repository over http", "https://github.com/example/sample-set",
                        "http://gitlab.com/example/sample-set", "'repository'"),
                Arguments.of("a repository with user information", "https://github.com/example/sample-set",
                        "https://user@gitlab.com/example/sample-set", "'repository'"),
                Arguments.of("a short commit", COMMIT, "0123456", "'commit'"),
                Arguments.of("a title longer than 120 characters", "\"title\" : \"sample question\"",
                        "\"title\" : \"" + "t".repeat(121) + "\"", "'title' is longer than 120 characters"),
                Arguments.of("a line 0", "\"line\" : 2", "\"line\" : 0", "'line' is outside 1 to 2147483647: 0"),
                Arguments.of("a line -1", "\"line\" : 2", "\"line\" : -1", "'line' is outside 1 to 2147483647: -1"),
                Arguments.of("a negative line that wraps to 1 as an int", "\"line\" : 2", "\"line\" : -4294967295",
                        "'line' is outside 1 to 2147483647: -4294967295"),
                Arguments.of("a line beyond int", "\"line\" : 2", "\"line\" : 2147483648",
                        "'line' is outside 1 to 2147483647: 2147483648"),
                Arguments.of("a missing line", ",\n      \"line\" : 2", "", "field 'line' of the origin is missing"),
                Arguments.of("an id outside its topic", "\"id\" : \"screening/sample-set/q-1\"",
                        "\"id\" : \"screening/other/q-1\"", "is not an item of the topic"),
                Arguments.of("an empty history", "\"history\" : [ \"2026-10-14: generated from row 2 of data/test.csv\" ]",
                        "\"history\" : [ ]", "'history' must have at least one entry"),
                Arguments.of("a date in another shape", "\"created\" : \"2026-10-14\"", "\"created\" : \"20261014\"",
                        "'created'"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("tightenedValues")
    @DisplayName("a value outside the tightened format is refused naming the file")
    void tightenedValue(String name, String original, String replacement, String detail) {
        var text = text(closedItem());
        assertTrue(text.contains(original), "the fixture carries the value the case replaces");

        assertUnreadable(refusalOf(text.replace(original, replacement)), detail);
    }

    @Test
    @DisplayName("a malformed answer_schema becomes a refusal, not a thrown MalformedJson")
    void malformedAnswerSchema() {
        var text = text(openItem()).replace("\"answer_schema\" : {\"type\": \"object\"}",
                "\"answer_schema\" : {\"type\": \"object\", \"type\": \"object\"}");

        assertUnreadable(refusalOf(text),
                "'answer_schema' is not one JSON value: the member 'type' is named twice");
    }

    static Stream<Arguments> nonObjectAnswerSchemas() {
        return Stream.of(Arguments.of("a string", "\"not-an-object\""),
                Arguments.of("a number", "7"),
                Arguments.of("a boolean", "true"),
                Arguments.of("an array", "[ \"a\" ]"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("nonObjectAnswerSchemas")
    @DisplayName("an answer_schema that is no object is refused naming the file")
    void nonObjectAnswerSchema(String name, String value) {
        var text = text(openItem()).replace("\"answer_schema\" : {\"type\": \"object\"}",
                "\"answer_schema\" : " + value);

        assertUnreadable(refusalOf(text), "'answer_schema' must be an object or null");
    }

    @Nested
    @DisplayName("the group and the contamination note")
    class GroupAndContamination {

        private static List<String> itemSchemaErrors(String document) {
            JsonValue schema;
            try (var in = ImportedItemCodec.class.getResourceAsStream("imported-item.schema.json")) {
                assertNotNull(in, "the item schema lies beside its codec");
                schema = JsonValue.parse(in.readAllBytes());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return SchemaSubset.validate(JsonValue.parse(document.getBytes(StandardCharsets.UTF_8)), schema);
        }

        @Test
        @DisplayName("both present are written directly after the tags and the review and read back")
        void present() {
            var text = text(openItem());

            var reread = ImportedItemCodec.read(FILE, text.getBytes(StandardCharsets.UTF_8));

            assertAll(
                    () -> assertTrue(text.contains("\"group\" : \"" + GROUP + "\""), "the group member is written"),
                    () -> assertTrue(text.contains("\"contamination\" : \"" + CONTAMINATION + "\""),
                            "the contamination note is written"),
                    () -> assertTrue(text.indexOf("\"tags\" :") < text.indexOf("\"group\" :")
                            && text.indexOf("\"group\" :") < text.indexOf("\"input\" :"),
                            "the group is written between tags and input"),
                    () -> assertTrue(text.indexOf("\"review\" :") < text.indexOf("\"contamination\" :")
                            && text.indexOf("\"contamination\" :") < text.indexOf("\"canary\" :"),
                            "the note is written between review and canary"),
                    () -> assertEquals(GROUP, reread.group(), "the group is read back"),
                    () -> assertEquals(CONTAMINATION, reread.contamination(),
                            "the contamination note is read back"));
        }

        @Test
        @DisplayName("absent ones read as null")
        void absent() {
            var item = ImportedItemCodec.read(FILE, ImportedItemCodec.write(closedItem()));

            assertAll(
                    () -> assertNull(item.group(), "an absent group reads as null"),
                    () -> assertNull(item.contamination(), "an absent contamination note reads as null"));
        }

        static Stream<Arguments> writtenItems() {
            return Stream.of(Arguments.of("with the members", openItem()),
                    Arguments.of("without the members", closedItem()));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("writtenItems")
        @DisplayName("a written item is accepted by the item schema")
        void schemaAccepts(String name, ImportedItem item) {
            assertEquals(List.of(), itemSchemaErrors(text(item)),
                    "a written item is accepted by the item schema");
        }

        static Stream<Arguments> malformedValues() {
            return Stream.of(
                    Arguments.of("a null group", "\"group\" : \"" + GROUP + "\"", "\"group\" : null",
                            "'group' must be a string"),
                    Arguments.of("a group that is a number", "\"group\" : \"" + GROUP + "\"", "\"group\" : 7",
                            "'group' must be a string"),
                    Arguments.of("a group of a line feed only", "\"group\" : \"" + GROUP + "\"",
                            "\"group\" : \"\\n\"", "'group' must hold a character other than a line feed"),
                    Arguments.of("an empty group", "\"group\" : \"" + GROUP + "\"", "\"group\" : \"\"",
                            "'group' must hold a character other than a line feed"),
                    Arguments.of("a null contamination note", "\"contamination\" : \"" + CONTAMINATION + "\"",
                            "\"contamination\" : null", "'contamination' must be a string"),
                    Arguments.of("a contamination note that is a list",
                            "\"contamination\" : \"" + CONTAMINATION + "\"", "\"contamination\" : [ \"a\" ]",
                            "'contamination' must be a string"),
                    Arguments.of("a contamination note of a line feed only",
                            "\"contamination\" : \"" + CONTAMINATION + "\"", "\"contamination\" : \"\\n\"",
                            "'contamination' must hold a character other than a line feed"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("malformedValues")
        @DisplayName("a value outside its format is refused by the codec and by the item schema")
        void malformed(String name, String original, String replacement, String detail) {
            var text = text(openItem());
            assertTrue(text.contains(original), "the fixture carries the value the case replaces");
            var document = text.replace(original, replacement);

            assertAll(
                    () -> assertUnreadable(refusalOf(document), detail),
                    () -> assertFalse(itemSchemaErrors(document).isEmpty(), "the item schema refuses it"));
        }
    }

    @Nested
    @DisplayName("the answer schema of the input")
    class AnswerSchema {

        /** An input with the given answer schema. */
        private static Input input(JsonValue answerSchema) {
            return new Input("Which holds?", "Subject: logic", List.of("first", "second"), answerSchema);
        }

        static Stream<Arguments> nonObjectValues() {
            return Stream.of(
                    Arguments.of("a string", new JsonValue.JsonString("not-an-object")),
                    Arguments.of("a number", new JsonValue.JsonNumber(new BigDecimal("7"), true)),
                    Arguments.of("a boolean", new JsonValue.JsonBoolean(true)),
                    Arguments.of("an array", new JsonValue.JsonList(List.of(new JsonValue.JsonString("a")))),
                    Arguments.of("a JSON null", new JsonValue.JsonNull()));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("nonObjectValues")
        @DisplayName("an answer schema that is no object and no null is refused at construction")
        void nonObjectRefused(String name, JsonValue answerSchema) {
            var refused = assertThrows(IllegalArgumentException.class, () -> input(answerSchema),
                    "an answer schema that is no object is refused");

            assertEquals("'answer_schema' must be an object or null: " + answerSchema.toJson(), refused.getMessage(),
                    "the refusal names the offending answer schema");
        }

        @Test
        @DisplayName("a JSON object and a null are accepted")
        void objectAndNullAccepted() {
            assertAll(
                    () -> assertEquals(ANSWER_SCHEMA, input(ANSWER_SCHEMA).answerSchema(),
                            "the answer schema object is accepted"),
                    () -> assertNull(input(null).answerSchema(), "a null answer schema reads as null"));
        }
    }

    /** One string member of the imported item: its value at the bound, one code point over, and its refusal. */
    @Builder
    record Bound(String name, String original, String atBound, String overBound, String refusal) {
    }

    static Stream<Bound> boundedValues() {
        var idPrefix = "screening/sample-set/";
        return Stream.of(
                new Bound("id", "\"id\" : \"screening/sample-set/q-1\"",
                        "\"id\" : \"" + idPrefix + "a".repeat(256 - idPrefix.length()) + "\"",
                        "\"id\" : \"" + idPrefix + "a".repeat(257 - idPrefix.length()) + "\"",
                        "'id' is longer than 256 characters"),
                new Bound("title", "\"title\" : \"sample question\"", "\"title\" : \"" + "t".repeat(120) + "\"",
                        "\"title\" : \"" + "t".repeat(121) + "\"", "'title' is longer than 120 characters"),
                new Bound("commit", "\"commit\" : \"" + COMMIT + "\"", "\"commit\" : \"" + "a".repeat(40) + "\"",
                        "\"commit\" : \"" + "a".repeat(41) + "\"", "'commit' is longer than 40 characters"),
                new Bound("path", "\"path\" : \"data/test.csv\"", "\"path\" : \"" + "a".repeat(1024) + "\"",
                        "\"path\" : \"" + "a".repeat(1025) + "\"", "'path' is longer than 1024 characters"),
                new Bound("repository", "\"repository\" : \"https://github.com/example/sample-set\"",
                        "\"repository\" : \"https://h.test/" + "p".repeat(2033) + "\"",
                        "\"repository\" : \"https://h.test/" + "p".repeat(2034) + "\"",
                        "'repository' is longer than 2048 characters"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("boundedValues")
    @DisplayName("a value of exactly the bound reads and one code point over is refused for its length")
    void boundedValue(Bound bound) {
        var fixture = text(closedItem());
        assertTrue(fixture.contains(bound.original()), "the fixture carries the value the case bounds");
        var atBound = fixture.replace(bound.original(), bound.atBound());

        var read = ImportedItemCodec.read(FILE, atBound.getBytes(StandardCharsets.UTF_8));

        assertAll(
                () -> assertEquals(atBound, text(read), "the value at the bound round-trips unchanged"),
                () -> assertUnreadable(refusalOf(fixture.replace(bound.original(), bound.overBound())),
                        bound.refusal()));
    }

    @Test
    @DisplayName("a topic one code point over its bound is refused for its length, before its pattern")
    void topicOverItsBound() {
        var document = text(closedItem()).replace("\"topic\" : \"screening/sample-set\"",
                "\"topic\" : \"" + "a".repeat(257) + "\"");

        assertUnreadable(refusalOf(document), "'topic' is longer than 256 characters");
    }

    /** The fixture item moved below a topic of five characters, with a slug of the given length. */
    private static String withSlug(int slugLength) {
        var slug = "b".repeat(slugLength);
        return text(closedItem())
                .replace("\"id\" : \"screening/sample-set/q-1\"", "\"id\" : \"aaaaa/" + slug + "\"")
                .replace("\"topic\" : \"screening/sample-set\"", "\"topic\" : \"aaaaa\"");
    }

    @Test
    @DisplayName("a slug of 250 characters reads, its item id at the bound of 256")
    void slugAtItsBound() {
        var document = withSlug(250);

        var read = ImportedItemCodec.read(FILE, document.getBytes(StandardCharsets.UTF_8));

        assertAll(
                () -> assertEquals(250, read.slug().length(), "the slug of the item has 250 characters"),
                () -> assertEquals(document, text(read), "the item at the bound round-trips unchanged"));
    }

    @Test
    @DisplayName("a slug of 251 characters composes an id over 256 and is refused")
    void slugOverItsBound() {
        assertUnreadable(refusalOf(withSlug(251)), "'id' is longer than 256 characters");
    }

    @Test
    @DisplayName("an over-long malformed repository is refused by its length, not echoed")
    void overLongMalformedRepository() {
        var malformed = "https://h.test/" + "p q".repeat(700);
        var document = text(closedItem()).replace("\"repository\" : \"https://github.com/example/sample-set\"",
                "\"repository\" : \"" + malformed + "\"");

        var refusal = refusalOf(document);

        assertAll(
                () -> assertUnreadable(refusal, "'repository' is longer than 2048 characters"),
                () -> assertFalse(refusal.getMessage().contains("p q".repeat(100)),
                        "the refusal does not echo the URI"));
    }

    @Test
    @DisplayName("a group of line feeds only is echoed cut to its first 256 characters")
    void echoedGroupIsCut() {
        var refused = assertThrows(IllegalArgumentException.class,
                () -> ImportedItem.requireText("\n".repeat(300), "group"), "line feeds only are refused");

        assertAll(
                () -> assertTrue(refused.getMessage().contains("\n".repeat(256)),
                        "the echo keeps the first 256 characters"),
                () -> assertFalse(refused.getMessage().contains("\n".repeat(257)),
                        "the echo holds no more than 256 characters"));
    }
}
