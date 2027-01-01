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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.DecompositionDraft.Row;
import de.planmarshall.core.store.DecompositionDraft.Run;
import de.planmarshall.core.store.EpicHeader.Workstream;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The decomposition draft's record and codec keep parity with the schema file {@code decomposition-draft.schema.json}
 * of {@code store-schemas/04}: the codec's members and required members are the file's in order, every nested object's
 * members are its item's in order, the run enumeration is the file's closed set, the format version is its constant,
 * the patterns are the file's character for character, and every document the codec writes validates.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Decomposition draft schema parity")
class DecompositionDraftSchemaParityTest {

    /** The class-path locations of the schema files are the contract. */
    private static final String DRAFT = "de/planmarshall/core/store/decomposition-draft.schema.json";
    private static final String INTENT = "de/planmarshall/core/store/epic-intent-v1.schema.json";
    private static final String QUEUE_ROW = "de/planmarshall/core/store/queue-row.schema.json";

    private static Map<?, ?> schema() {
        return SchemaParity.load(DRAFT);
    }

    private static Map<?, ?> itemSchema(String member) {
        return SchemaParity.object(SchemaParity.member(schema(), member).get("items"));
    }

    private static Pattern itemPattern(String member, String itemMember) {
        return Pattern.compile(String.valueOf(SchemaParity.member(itemSchema(member), itemMember).get("pattern")));
    }

    private static DecompositionDraft draft() {
        var suffix = "%d".formatted(Generators.integers(1_000, 999_999).next());
        var path = "pm-core/src/main/java/de/planmarshall/core/store/"
                + CoreGenerators.lowerCaseWords(3, 12).next() + ".java";
        var claim = CoreGenerators.lowerCaseWords(3, 12).next();
        return DecompositionDraft.builder()
                .formatVersion(DecompositionDraft.FORMAT_VERSION)
                .revision(Generators.integers(0, 1_000_000).next())
                .run(Run.FIRST)
                .instruction(Generators.letterStrings(10, 40).next())
                .intent(CoreGenerators.epicIntents().next())
                .rows(List.of(Row.builder()
                        .planId("plan-" + suffix)
                        .replaces(null)
                        .workstreamId("ws-" + suffix)
                        .prerequisites(List.of())
                        .declaredSurface(new EpicQueueRow.DeclaredSurface(List.of(path), List.of()))
                        .specSection("plan-" + suffix)
                        .doneWhen(Generators.letterStrings(10, 60).next())
                        .editedByOperator(true)
                        .origin(CoreGenerators.chatOrigins().next())
                        .build()))
                // The Claim Labels heading and bullet syntax is contract data.
                .sections(Map.of("plan-" + suffix, "### Claim Labels\n\n- OBSERVED: " + claim))
                .workstreams(List.of(new Workstream("ws-" + suffix, Generators.letterStrings(5, 30).next(), 1)))
                .dropped(List.of())
                .operatorDropped(List.of())
                .updatedAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .build();
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        var schema = schema();

        assertAll("the members",
                () -> assertFalse(SchemaParity.properties(schema).isEmpty(), "the file declares its members"),
                () -> assertEquals(DecompositionDraftCodec.MEMBERS, SchemaParity.properties(schema),
                        "the codec members are the file's in order"),
                () -> assertEquals(DecompositionDraftCodec.REQUIRED, SchemaParity.required(schema),
                        "the required members are the file's in order"),
                () -> assertEquals(DecompositionDraftCodec.ROW_MEMBERS, SchemaParity.properties(itemSchema("rows")),
                        "the row members are the file's in order"),
                () -> assertEquals(DecompositionDraftCodec.ROW_MEMBERS, SchemaParity.required(itemSchema("rows")),
                        "every row member is required"),
                () -> assertEquals(ChatOriginJson.MEMBERS,
                        SchemaParity.properties(SchemaParity.member(itemSchema("rows"), "origin")),
                        "the origin members are the file's in order"),
                () -> assertEquals(ChatOriginJson.MEMBERS,
                        SchemaParity.required(SchemaParity.member(itemSchema("rows"), "origin")),
                        "every origin member is required"),
                () -> assertEquals(DecompositionDraftCodec.WORKSTREAM_MEMBERS,
                        SchemaParity.properties(itemSchema("workstreams")),
                        "the workstream members are the file's in order"));
    }

    @Test
    @DisplayName("the codec's members are reported against a changed file, and the reverse")
    void memberNegativeControls() {
        var document = DecompositionDraftCodec.MEMBERS;

        assertAll("the member comparison",
                () -> assertTrue(SchemaParity.withFileOnly(document, schema(), "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(document, schema(), "sections")
                        .contains("record-only:sections"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("every enumeration is the file's closed set")
    void enumerations() {
        var schema = schema();

        assertAll("the enumerations",
                () -> assertEquals(SchemaParity.wireNames(Run.values(), Run::wireName),
                        SchemaParity.enumOf(schema, "run"), "the runs are the file's closed set"));
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersion() {
        assertEquals(DecompositionDraft.FORMAT_VERSION,
                SchemaParity.bound(SchemaParity.member(schema(), "format_version"), "const"),
                "the record's format version is the file's");
    }

    @Test
    @DisplayName("the identifier patterns are the file's, character for character")
    void patterns() {
        assertAll("the patterns",
                () -> assertEquals(itemPattern("rows", "plan_id").pattern(), EpicQueueRow.PLAN_ID.pattern(),
                        "the row plan_id pattern is the file's"),
                () -> assertEquals(Pattern.compile(String.valueOf(SchemaParity.object(
                                SchemaParity.member(schema(), "operator_dropped").get("items")).get("pattern")))
                                .pattern(), EpicQueueRow.PLAN_ID.pattern(),
                        "the operator_dropped pattern uses the plan id grammar"),
                () -> assertEquals(itemPattern("rows", "spec_section").pattern(), EpicQueueRow.SPEC_SECTION.pattern(),
                        "the spec_section pattern is the file's"));
    }

    @Test
    @DisplayName("the operator_dropped member records the plan ids the operator dropped")
    void operatorDroppedMember() {
        var schema = schema();
        var operatorDropped = SchemaParity.member(schema, "operator_dropped");

        assertAll("the operator_dropped member",
                () -> assertTrue(SchemaParity.required(schema).contains("operator_dropped"),
                        "the operator_dropped is required"),
                () -> assertEquals("array", operatorDropped.get("type"), "the member is an array"));
    }

    @Test
    @DisplayName("the bounds are the file's")
    void bounds() {
        var valid = draft();
        var instruction = SchemaParity.member(schema(), "instruction");
        var row = itemSchema("rows");
        var doneWhen = SchemaParity.member(row, "done_when");
        var workstream = itemSchema("workstreams");
        var title = SchemaParity.member(workstream, "title");
        var order = SchemaParity.member(workstream, "order");

        assertAll("the bounds",
                () -> assertDoesNotThrow(() -> copyOf(valid)
                                .instruction("x".repeat(SchemaParity.bound(instruction, "maxLength"))).build(),
                        "an instruction at the ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(valid).instruction("x".repeat(
                                SchemaParity.bound(instruction, "maxLength") + 1)).build(),
                        "an instruction above the ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(valid).rows(List.of(Row.builder().planId(valid.rows().getFirst().planId())
                                .workstreamId(valid.rows().getFirst().workstreamId())
                                .prerequisites(List.of())
                                .declaredSurface(valid.rows().getFirst().declaredSurface())
                                .specSection(valid.rows().getFirst().specSection())
                                .doneWhen("x".repeat(SchemaParity.bound(doneWhen, "maxLength") + 1))
                                .build())).build(),
                        "a done_when above the ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(valid).workstreams(List.of(new Workstream(valid.workstreams().getFirst()
                                        .workstreamId(), "x".repeat(SchemaParity.bound(title, "maxLength") + 1),
                                valid.workstreams().getFirst().order()))).build(),
                        "a workstream title above the ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(valid).workstreams(List.of(new Workstream(valid.workstreams().getFirst()
                                        .workstreamId(), valid.workstreams().getFirst().title(),
                                SchemaParity.bound(order, "maximum") + 1))).build(),
                        "a workstream order above the ceiling is refused"));
    }

    @Test
    @DisplayName("every document the codec writes validates, with both references resolved")
    void writtenDocumentsAreValid() {
        var validator = validator();

        assertAll("the written documents",
                () -> assertValid(validator, DecompositionDraftCodec.write(draft())),
                () -> assertValid(validator, DecompositionDraftCodec.write(withoutOrigin(draft()))),
                () -> assertValid(validator, DecompositionDraftCodec.write(copyOf(draft()).intent(null)
                        .instruction(null).run(Run.AGAIN).operatorDropped(List.of("plan-123456")).build())));
    }

    private static DecompositionDraft withoutOrigin(DecompositionDraft draft) {
        var row = draft.rows().getFirst();
        return copyOf(draft).rows(List.of(Row.builder().planId(row.planId()).replaces(row.replaces())
                .workstreamId(row.workstreamId()).prerequisites(row.prerequisites())
                .declaredSurface(row.declaredSurface()).specSection(row.specSection()).doneWhen(row.doneWhen())
                .editedByOperator(row.editedByOperator()).origin(null).build())).build();
    }

    @Test
    @DisplayName("the schema admits a row's origin only as the closed chat form or null")
    void originIsTheClosedChatFormOrNull() {
        var validator = validator();
        // The members and id forms are the wire format of the schema file.
        var origin = "{\"kind\":\"chat\",\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":\"t-0001\"}";
        var written = new String(DecompositionDraftCodec.write(withoutOrigin(draft())), UTF_8);

        assertAll("the row's origin",
                () -> assertTrue(written.contains("\"origin\":null"), "a row without a chat writes a null"),
                () -> assertTrue(violations(validator, written.replace("\"origin\":null", "\"origin\":" + origin))
                        .isEmpty(), "the closed chat form passes"),
                () -> assertFalse(violations(validator, written.replace(",\"origin\":null", "")).isEmpty(),
                        "a row without the member violates it"),
                () -> assertFalse(violations(validator, written.replace("\"origin\":null", "\"origin\":true"))
                        .isEmpty(), "a boolean origin violates the schema"),
                () -> assertFalse(violations(validator, written.replace("\"origin\":null", "\"origin\":"
                        + origin.replace("\"chat\"", "\"operator\""))).isEmpty(), "another origin kind violates it"),
                () -> assertFalse(violations(validator, written.replace("\"origin\":null", "\"origin\":"
                                + origin.replace(",\"turn_id\":\"t-0001\"", ""))).isEmpty(),
                        "an origin without a turn violates it"));
    }

    private static List<String> violations(Schema validator, String document) {
        return SchemaValidation.validate(validator, document).stream().map(Object::toString).toList();
    }

    private static DecompositionDraft.DecompositionDraftBuilder copyOf(DecompositionDraft draft) {
        return DecompositionDraft.builder()
                .formatVersion(draft.formatVersion())
                .revision(draft.revision())
                .run(draft.run())
                .instruction(draft.instruction())
                .intent(draft.intent())
                .rows(draft.rows())
                .sections(draft.sections())
                .workstreams(draft.workstreams())
                .dropped(draft.dropped())
                .operatorDropped(draft.operatorDropped())
                .updatedAt(draft.updatedAt());
    }

    private static Schema validator() {
        return SchemaValidation.compileResolving(
                Map.of(id(INTENT), SchemaResource.text(INTENT), id(QUEUE_ROW), SchemaResource.text(QUEUE_ROW)),
                SchemaResource.text(DRAFT));
    }

    private static String id(String resource) {
        return String.valueOf(SchemaParity.load(resource).get("$id"));
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        var violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }
}
