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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.role.corpus.CorpusViolation.Rule;
import de.planmarshall.core.role.corpus.JsonValue.JsonObject;

/**
 * The corpus validator (PM-WORK-6) over a corpus the test writes into a temporary directory, never copied from the
 * product's content: a valid corpus with two items and a context file reports nothing, and each rule of the items has a
 * fixture that breaks it alone and reports exactly its violation. The rules of the public sources are the source
 * validator's, which only the local verification runs.
 */
// The contract of this class is the item schema, the item fields, the fixture corpus it writes and the violation
// details.
@DisplayName("Corpus validator")
class CorpusValidatorTest {

    private static final String ITEM_A = "screening/topic/item-a";
    private static final String ITEM_B = "review/topic/item-b";
    private static final String NESTED_SOURCES_ITEM = "screening/sources/q-1";
    private static final String KIT_ITEM = "kit-item/pair-a";
    private static final String COMMIT = "0123456789abcdef0123456789abcdef01234567";
    private static final String SOURCE_FILE = "data/test.csv";

    /** An item id one code point over the schema's bound of 256: {@code "screening/"} and 243 letters, then the slug. */
    private static final String ID_OVER_BOUND = "screening/" + "a".repeat(243) + "/q-1";

    private static final List<String> ITEM_MEMBERS = itemMembers();

    @TempDir
    Path base;

    private Fixture fixture;

    /** The corpus root and the cache root of one test, with the writers of their files. */
    record Fixture(Path corpus, Path cache) {

        void write(String relative, byte[] content) throws IOException {
            var file = corpus.resolve(relative);
            Files.createDirectories(file.getParent());
            Files.write(file, content);
        }

        void write(String relative, String content) throws IOException {
            write(relative, content.getBytes(UTF_8));
        }

        void item(Map<String, Object> item) throws IOException {
            write(item.get("id") + ".json", json(item));
        }

        void generated(Map<String, Object> item) throws IOException {
            var file = cache.resolve(CorpusValidator.ITEMS).resolve(item.get("id") + ".json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, json(item));
        }

        void delete(String relative) throws IOException {
            Files.delete(corpus.resolve(relative));
        }
    }

    /** Changes the valid fixture so that it breaks one rule. */
    @FunctionalInterface
    interface Mutation {
        void apply(Fixture fixture) throws IOException;
    }

    @BeforeEach
    void validCorpus() throws IOException {
        fixture = new Fixture(base.resolve("corpus"), base.resolve("cache"));
        fixture.write("context/rules.md", "# Rules\n\nAnswer with yes or no.\n");
        fixture.item(closedItem());
        fixture.item(rubricItem());
    }

    private List<CorpusViolation> validate() {
        return new CorpusValidator(fixture.corpus()).validate(fixture.cache().resolve(CorpusValidator.ITEMS));
    }

    static Map<String, Object> closedItem() {
        var item = itemFrame(ITEM_A, "screening");
        item.put("tags", List.of("closed"));
        item.put("input", map("question", "Is the sky blue?", "facts", "The sky at noon.", "choices",
                List.of("yes", "no"), "context", List.of("context/rules.md")));
        item.put("target", map("answer", "yes", "rationale", "the sky is blue at noon"));
        item.put("grading", map("method", "exact_choice"));
        return reorder(item);
    }

    /** A valid item in a topic with a {@code sources} segment below the corpus root, which holds items. */
    static Map<String, Object> nestedSourcesItem() {
        var item = closedItem();
        item.put("id", NESTED_SOURCES_ITEM);
        item.put("topic", "screening/sources");
        return item;
    }

    /** A valid item of the topic {@code kit-item}, whose own {@code topic} field names the screener's prompt. */
    static Map<String, Object> kitItem(String role) {
        var item = closedItem();
        item.put("id", KIT_ITEM);
        item.put("topic", "kit-item");
        item.put("role", role);
        return item;
    }

    static Map<String, Object> rubricItem() {
        var item = itemFrame(ITEM_B, "review");
        item.put("input", map("question", "Review the change.", "facts", "A diff."));
        item.put("target", map("rationale", "one defect", "items",
                List.of(map("id", "d1", "description", "the missing null check"))));
        item.put("grading", map("method", "rubric_items", "pass_threshold", 0.5));
        return reorder(item);
    }

    /** An item in the imported format, as an import writes it below a cache root. */
    static Map<String, Object> importedItem(String id) {
        var item = itemFrame(id, "screening");
        item.put("tags", List.of("imported"));
        item.put("input", map("question", "Is water dry?", "facts", "", "choices", List.of("no", "yes")));
        item.put("target", map("answer", "no", "rationale", "water is wet"));
        item.put("grading", map("method", "label"));
        item.put("provenance", map("kind", "fetched", "created", "2026-10-14", "origin",
                map("repository", "https://github.com/example/alpha", "commit", COMMIT, "path", SOURCE_FILE, "line", 2),
                "history", List.of("2026-10-14: generated from line 2 of the source alpha.")));
        return reorder(item);
    }

    private static Map<String, Object> itemFrame(String id, String role) {
        var item = new LinkedHashMap<String, Object>();
        item.put("schema_version", 1);
        item.put("id", id);
        item.put("topic", id.substring(0, id.lastIndexOf('/')));
        item.put("role", role);
        item.put("title", "item " + id);
        item.put("provenance", map("kind", "written", "created", "2026-10-14", "history",
                List.of("2026-10-14: written for the corpus.")));
        item.put("review", map("status", "confirmed", "by", "operator", "date", "2026-10-14"));
        item.put("canary", CorpusFields.CANARY);
        return item;
    }

    /** @return the members of an item in the order of the item format: the properties of the imported item schema */
    private static List<String> itemMembers() {
        var schema = (JsonObject) JsonValue.parse(
                resource("imported-item.schema.json"));
        return List.copyOf(((JsonObject) schema.get("properties").orElseThrow()).members().keySet());
    }

    /**
     * Puts the members in the order of the item format; a member the item schema does not list is kept after them, so
     * the validator sees it and can refuse it.
     */
    private static Map<String, Object> reorder(Map<String, Object> item) {
        var ordered = new LinkedHashMap<String, Object>();
        for (var key : ITEM_MEMBERS) {
            if (item.containsKey(key)) {
                ordered.put(key, item.get(key));
            }
        }
        item.forEach(ordered::putIfAbsent);
        return ordered;
    }

    @Test
    @DisplayName("the fixture order follows the item schema and keeps a member the schema does not list, after the rest")
    void reorderKeepsUnlistedMembers() {
        var item = new LinkedHashMap<String, Object>();
        item.put("unlisted", "kept");
        item.put("canary", CorpusFields.CANARY);
        item.put("id", ITEM_A);

        var ordered = reorder(item);

        assertAll(
                () -> assertEquals(List.of("id", "canary", "unlisted"), List.copyOf(ordered.keySet()),
                        "the schema order comes first, unlisted after"),
                () -> assertEquals("kept", ordered.get("unlisted"), "an unlisted member keeps its value"));
    }

    private static Map<String, Object> map(Object... members) {
        var map = new LinkedHashMap<String, Object>();
        for (var index = 0; index < members.length; index += 2) {
            map.put((String) members[index], members[index + 1]);
        }
        return map;
    }

    /** @return the item with the member at the dotted path set; {@code null} removes it */
    @SuppressWarnings("unchecked")
    static Map<String, Object> with(Map<String, Object> item, String path, Object value) {
        var names = path.split("\\.");
        var parent = item;
        for (var index = 0; index < names.length - 1; index++) {
            parent = (Map<String, Object>) parent.get(names[index]);
        }
        if (value == null) {
            parent.remove(names[names.length - 1]);
        } else {
            parent.put(names[names.length - 1], value);
        }
        return item;
    }

    static String json(Object value) {
        return switch (value) {
            case null -> "null";
            case Map<?, ?> map -> map.entrySet().stream()
                    .map(member -> json(member.getKey()) + ":" + json(member.getValue()))
                    .collect(Collectors.joining(",", "{", "}"));
            case List<?> list -> list.stream().map(CorpusValidatorTest::json).collect(Collectors.joining(",", "[", "]"));
            case String string -> "\"" + string.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
            default -> value.toString();
        };
    }

    private static byte[] resource(String name) {
        try (var in = CorpusValidator.class.getResourceAsStream(name)) {
            assertNotNull(in, "the schema resource is on the class path");
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Nested
    @DisplayName("a valid corpus")
    class Valid {

        @Test
        @DisplayName("reports no violation")
        void valid() {
            var violations = validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }

        @Test
        @DisplayName("reports no violation without the cache root either")
        void validWithoutCache() {
            var violations = new CorpusValidator(fixture.corpus()).validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }

        @Test
        @DisplayName("an item that names the item schema by its id in $schema is accepted, with no schema in the root")
        void itemNamingTheSchemaIdAccepted() throws Exception {
            fixture.item(with(closedItem(), "$schema", CorpusValidator.ITEM_SCHEMA_ID));
            fixture.generated(with(importedItem("screening/imported/q-1"), "$schema", CorpusValidator.ITEM_SCHEMA_ID));

            var violations = validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }

        @Test
        @DisplayName("an item in the imported format below the further items directory is accepted")
        void generatedItemAccepted() throws Exception {
            fixture.generated(importedItem("screening/imported/q-1"));

            var violations = validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }

        @Test
        @DisplayName("the files below schema/ and context/ at any depth and below the root sources/ are no items")
        void noItemDirectories() throws Exception {
            fixture.write("context/notes.json", "not JSON");
            fixture.write("schema/other.json", "{\"id\":\"elsewhere\"}");
            fixture.write("screening/context/notes.json", "not JSON");
            fixture.write("review/schema/other.json", "{\"id\":\"elsewhere\"}");
            fixture.write("sources/alpha/extra.json", "[]");
            fixture.write("sources/alpha/nested/q-1.json", "not JSON");

            var violations = validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }

        @Test
        @DisplayName("a valid item below a sources directory deeper than the root is an item and accepted")
        void nestedSourcesItemAccepted() throws Exception {
            fixture.item(nestedSourcesItem());

            var violations = validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }

        // The role names are the zero_tool roles of the default roles of the Model Work Specification.
        @ParameterizedTest
        @ValueSource(strings = {"screener", "judge", "kit-labeller"})
        @DisplayName("a kit-item item of a zero_tool role is accepted")
        void kitItemOfZeroToolRoleAccepted(String role) throws Exception {
            fixture.item(kitItem(role));

            var violations = validate();

            assertEquals(List.of(), violations, "a kit-item item of a zero_tool role is valid");
        }

        @Test
        @DisplayName("an item of the generic role in a topic below kit-item names no prompt and is accepted")
        void topicBelowKitItemAccepted() throws Exception {
            var item = kitItem("worker");
            item.put("id", "kit-item/deeper/pair-a");
            item.put("topic", "kit-item/deeper");
            fixture.item(item);

            var violations = validate();

            assertEquals(List.of(), violations, "only the topic kit-item itself names the prompt");
        }

        @Test
        @DisplayName("an item of the corpus's own part fetched from a review comment, naming no row, is accepted")
        void fetchedOwnItem() throws Exception {
            fixture.item(with(closedItem(), "provenance", map("kind", "fetched", "created", "2026-10-14", "origin",
                    map("repository", "https://github.com/example/alpha", "path", "src/Main.java"), "history",
                    List.of("2026-10-14: fetched from a review comment of the repository."))));

            var violations = validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }

        @Test
        @DisplayName("a DEL before a stage-like name is written as \\u007f, as validate.py matches it, so no name")
        void delBeforeStageName() throws Exception {
            fixture.item(with(closedItem(), "tags", List.of((char) 0x7f + "E1")));

            var violations = validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }

        @Test
        @DisplayName("a group and a contamination note on an item and a generated item are accepted")
        void groupAndContaminationAccepted() throws Exception {
            fixture.item(reorder(with(with(closedItem(), "group", "topic pair"), "contamination",
                    "shares its sky with review/topic/item-b")));
            fixture.generated(reorder(with(with(importedItem("screening/imported/q-1"), "group", "alpha/q-1"),
                    "contamination", "shares its row with screening/imported/q-2")));

            var violations = validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }

        @Test
        @DisplayName("a control without rubric items is accepted")
        void control() throws Exception {
            var item = with(rubricItem(), "target.items", null);
            fixture.item(with(item, "target.expected_empty", true));

            var violations = validate();

            assertEquals(List.of(), violations, "the corpus reports no violation");
        }
    }

    static Stream<Arguments> brokenRules() {
        return Stream.of(
                Arguments.of("an item is no JSON", "screening/topic/broken", Rule.NOT_JSON,
                        (Mutation) f -> f.write("screening/topic/broken.json", "{")),
                Arguments.of("an item names a relative path as its schema", ITEM_A, Rule.SCHEMA,
                        (Mutation) f -> f.item(with(closedItem(), "$schema", "../../schema/verification-item.schema.json"))),
                Arguments.of("an item names another schema than the item schema", ITEM_A, Rule.SCHEMA,
                        (Mutation) f -> f.item(with(closedItem(), "$schema", "https://example.org/other.json"))),
                Arguments.of("an item has an undeclared member", ITEM_A, Rule.SCHEMA,
                        (Mutation) f -> f.item(with(closedItem(), "extra", 1))),
                Arguments.of("an id differs from the path", "screening/topic/item-c", Rule.ID_PATH,
                        (Mutation) f -> f.write("screening/topic/item-c.json",
                                json(with(closedItem(), "id", "screening/topic/other")))),
                Arguments.of("an item below a nested sources directory has a wrong canary", NESTED_SOURCES_ITEM,
                        Rule.CANARY, (Mutation) f -> f.item(with(nestedSourcesItem(), "canary", "another canary"))),
                Arguments.of("an item below a nested sources directory has an id that differs from its path",
                        NESTED_SOURCES_ITEM, Rule.ID_PATH, (Mutation) f -> f.write(NESTED_SOURCES_ITEM + ".json",
                                json(with(nestedSourcesItem(), "id", "screening/sources/other")))),
                Arguments.of("a topic differs from the directory", ITEM_A, Rule.TOPIC_DIRECTORY,
                        (Mutation) f -> f.item(with(closedItem(), "topic", "screening/else"))),
                Arguments.of("a generated item has the id of a corpus item", ITEM_A, Rule.DUPLICATE_ID,
                        (Mutation) f -> f.generated(with(importedItem(ITEM_A), "topic", "screening/topic"))),
                Arguments.of("the canary is wrong", ITEM_A, Rule.CANARY,
                        (Mutation) f -> f.item(with(closedItem(), "canary", "another canary"))),
                Arguments.of("a closed answer is no choice", ITEM_A, Rule.CLOSED_ANSWER,
                        (Mutation) f -> f.item(with(closedItem(), "target.answer", "maybe"))),
                Arguments.of("a closed answer without choices", ITEM_A, Rule.CLOSED_ANSWER,
                        (Mutation) f -> f.item(with(closedItem(), "input.choices", null))),
                Arguments.of("a rubric has no items and is no control", ITEM_B, Rule.RUBRIC_ITEMS,
                        (Mutation) f -> f.item(with(rubricItem(), "target.items", List.of()))),
                Arguments.of("a context file is missing", ITEM_A, Rule.CONTEXT_FILE,
                        (Mutation) f -> f.item(with(closedItem(), "input.context", List.of("context/missing.md")))),
                Arguments.of("a kit-item item names the generic role", KIT_ITEM, Rule.KIT_ITEM_ROLE,
                        (Mutation) f -> f.item(kitItem("worker"))),
                Arguments.of("a kit-item item names a read_only role", KIT_ITEM, Rule.KIT_ITEM_ROLE,
                        (Mutation) f -> f.item(kitItem("review-code"))),
                Arguments.of("a kit-item item names no role of the set", KIT_ITEM, Rule.KIT_ITEM_ROLE,
                        (Mutation) f -> f.item(kitItem("Screener"))),
                Arguments.of("a retired kit-item item names the generic role", KIT_ITEM, Rule.KIT_ITEM_ROLE,
                        (Mutation) f -> f.item(with(kitItem("worker"), "review.status", "retired"))),
                Arguments.of("a kit-item item without a role breaks the schema alone", KIT_ITEM, Rule.SCHEMA,
                        (Mutation) f -> f.item(with(kitItem("worker"), "role", null))),
                Arguments.of("a generated kit-item item names the generic role", KIT_ITEM, Rule.KIT_ITEM_ROLE,
                        (Mutation) f -> f.generated(with(with(importedItem(KIT_ITEM), "topic", "kit-item"), "role",
                                "worker"))),
                Arguments.of("the provenance names a stage", ITEM_A, Rule.TRANSIENT_NAME,
                        (Mutation) f -> f.item(with(closedItem(), "provenance.history",
                                List.of("2026-10-14: written in Stage 2.")))),
                Arguments.of("the tags name a local plan path", ITEM_B, Rule.TRANSIENT_NAME,
                        (Mutation) f -> f.item(with(rubricItem(), "tags", List.of(".plan/local")))),
                Arguments.of("the group names a stage", ITEM_A, Rule.TRANSIENT_NAME,
                        (Mutation) f -> f.item(reorder(with(closedItem(), "group", "Stage 2 pair")))),
                Arguments.of("the contamination note names a transient tool", ITEM_B, Rule.TRANSIENT_NAME,
                        (Mutation) f -> f.item(reorder(with(rubricItem(), "contamination",
                                "found by judge.py beside screening/topic/item-a")))),
                Arguments.of("an item has a group that is no string", ITEM_A, Rule.SCHEMA,
                        (Mutation) f -> f.item(reorder(with(closedItem(), "group", 7)))),
                Arguments.of("an item has a contamination note that is no string", ITEM_B, Rule.SCHEMA,
                        (Mutation) f -> f.item(reorder(with(rubricItem(), "contamination", List.of("a"))))),
                Arguments.of("a generated item has an empty group", "screening/imported/q-1", Rule.IMPORTED_ITEM,
                        (Mutation) f -> f.generated(reorder(with(importedItem("screening/imported/q-1"), "group",
                                "")))),
                Arguments.of("a generated item has an empty contamination note", "screening/imported/q-1",
                        Rule.IMPORTED_ITEM, (Mutation) f -> f.generated(reorder(with(
                                importedItem("screening/imported/q-1"), "contamination", "")))),
                Arguments.of("an imported item is stored below the corpus", ITEM_A, Rule.THIRD_PARTY_TEXT,
                        (Mutation) f -> f.item(with(importedItem(ITEM_A), "topic", "screening/topic"))),
                Arguments.of("a generated item is outside the imported format", "screening/imported/q-1",
                        Rule.IMPORTED_ITEM,
                        (Mutation) f -> f.generated(with(importedItem("screening/imported/q-1"), "tags", List.of()))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("brokenRules")
    @DisplayName("a fixture that breaks one rule reports exactly its violation")
    void brokenRule(String name, String subject, Rule rule, Mutation mutation) throws Exception {
        mutation.apply(fixture);

        var violations = validate();

        assertAll(
                () -> assertEquals(1, violations.size(), "the broken rule reports exactly one violation"),
                () -> assertEquals(subject, violations.getFirst().subject(),
                        "the violation names the broken subject"),
                () -> assertEquals(rule, violations.getFirst().rule(), "the violation names the broken rule"));
    }

    @Test
    @DisplayName("a generated item with an id over the bound breaks both the item schema and the imported item schema")
    void idOverBoundBreaksBothSchemas() throws Exception {
        fixture.generated(with(importedItem(ID_OVER_BOUND), "title", "a short title"));

        var violations = validate();

        assertAll(
                () -> assertEquals(List.of(Rule.SCHEMA, Rule.IMPORTED_ITEM),
                        violations.stream().map(CorpusViolation::rule).toList(), "both schemas refuse the id"),
                () -> assertTrue(violations.stream().allMatch(violation -> ID_OVER_BOUND.equals(violation.subject())),
                        "every violation names the item"));
    }

    @Test
    @DisplayName("a corpus root that is no directory is reported, not thrown")
    void rootIsNoDirectory() throws Exception {
        var file = Files.writeString(base.resolve("file"), "no corpus");

        var violations = new CorpusValidator(file).validate();

        assertAll(
                () -> assertEquals(1, violations.size(), "the file root reports exactly one violation"),
                () -> assertEquals(Rule.UNREADABLE, violations.getFirst().rule(),
                        "a root that is no directory is UNREADABLE"));
    }

    /**
     * A further items directory of the wrong type, or one that cannot be listed, is reported, never read as no items.
     */
    @Nested
    @DisplayName("an items entry that cannot be read as a directory")
    class WrongType {

        @Test
        @DisplayName("generated items that are a file are reported, not read as no generated items")
        void itemsIsFile() throws Exception {
            Files.createDirectories(fixture.cache());
            Files.writeString(fixture.cache().resolve(CorpusValidator.ITEMS), "no directory");

            var violations = validate();

            assertSingle(violations, CorpusValidator.ITEMS, Rule.UNREADABLE);
        }

        @Test
        @EnabledOnOs({OS.LINUX, OS.MAC})
        @DisplayName("a directory below the generated items that cannot be listed is reported under the subject items")
        void unlistableItemsDirectory() throws Exception {
            var topic = fixture.cache().resolve(CorpusValidator.ITEMS).resolve("screening");
            Files.createDirectories(topic.resolve("imported"));
            var permissions = Files.getPosixFilePermissions(topic);
            Files.setPosixFilePermissions(topic, PosixFilePermissions.fromString("-wx------"));
            try {
                var violations = validate();

                assertSingle(violations, CorpusValidator.ITEMS, Rule.UNREADABLE);
            } finally {
                Files.setPosixFilePermissions(topic, permissions);
            }
        }

        private static void assertSingle(List<CorpusViolation> violations, String subject, Rule rule) {
            assertAll(
                    () -> assertEquals(1, violations.size(), "the entry reports exactly one violation"),
                    () -> assertEquals(subject, violations.getFirst().subject(),
                            "the violation names the unreadable entry"),
                    () -> assertEquals(rule, violations.getFirst().rule(), "the violation names the expected rule"));
        }
    }

    @Test
    @DisplayName("the transient pattern finds what validate.py's finds, with Python's \\b and \\d")
    void transientPatternAsPython() {
        var found = CorpusValidator.TRANSIENT.matcher("Stage ١, éE12 xE1 -V7").results()
                .map(MatchResult::group).toList();

        assertEquals(List.of("Stage ١", "V7"), found, "the transient pattern finds both spans");
    }

    @Test
    @DisplayName("the refusal of a kit-item item names the rule, the role and the class the topic needs")
    void kitItemRoleDetail() throws Exception {
        fixture.item(kitItem("worker"));

        var violations = validate();

        assertEquals(List.of("kit-item/pair-a: [kit_item_role] the role 'worker' of a kit-item item is not zero_tool"),
                violations.stream().map(CorpusViolation::toString).toList(), "the refusal states its named reason");
    }

    @Test
    @DisplayName("a transient name is named in the detail, once per occurrence")
    void transientDetail() throws Exception {
        fixture.item(with(closedItem(), "provenance.history", List.of("2026-10-14: pulled by pull.py, see E12.")));

        var violations = validate();

        assertEquals(List.of("names a transient tool or stage: 'pull.py'",
                        "names a transient tool or stage: 'E12'"),
                violations.stream().map(CorpusViolation::detail).toList(),
                "the detail names each transient name once");
    }

    @Test
    @DisplayName("an item breaking the schema reports each violation with its path")
    void schemaDetail() throws Exception {
        fixture.item(with(with(closedItem(), "title", "t".repeat(121)), "grading.method", "vote"));

        var violations = validate();

        assertAll(
                () -> assertTrue(violations.stream().allMatch(violation -> violation.rule() == Rule.SCHEMA),
                        "every violation of the item is a schema violation"),
                () -> assertEquals(List.of("$.title: longer than 120",
                                "$.grading.method: \"vote\" not in [\"exact_choice\", \"label\", \"rubric_items\", "
                                        + "\"rubric_properties\"]"),
                        violations.stream().map(CorpusViolation::detail).toList(),
                        "each schema violation is reported with its path"));
    }
}
