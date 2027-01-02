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
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.store.ReviewDraft.DraftedRow;
import de.planmarshall.core.store.ReviewDraft.Item;
import de.planmarshall.core.store.ReviewDraft.Proposal;
import de.planmarshall.core.store.ReviewDraft.Proposal.Kind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The review draft's record and codec keep parity with the schema file {@code review-draft.schema.json} of
 * {@code store-schemas/04}: the codec's members and required members are the file's in order, every nested object's
 * members are its item's in order, the enumerations are the file's closed sets, the identifier patterns are the file's
 * character for character, the bounds of the rationale, reason, statement, rules and drafted row are asserted in both
 * directions, and every document the codec writes validates.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Review draft schema parity")
class ReviewDraftSchemaParityTest {

    /** The class-path location of the schema file is the contract. */
    private static final String SCHEMA = "de/planmarshall/core/store/review-draft.schema.json";

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static Map<?, ?> item() {
        return SchemaParity.object(SchemaParity.member(schema(), "items").get("items"));
    }

    private static Map<?, ?> proposal() {
        return SchemaParity.object(SchemaParity.member(item(), "proposal"));
    }

    private static Map<?, ?> disposition() {
        return SchemaParity.object(SchemaParity.member(item(), "disposition"));
    }

    private static Map<?, ?> proposedChange() {
        return SchemaParity.object(SchemaParity.member(schema(), "proposed_change"));
    }

    private static Map<?, ?> row() {
        return SchemaParity.object(SchemaParity.member(disposition(), "row"));
    }

    private static Map<?, ?> declaredSurface() {
        return SchemaParity.object(SchemaParity.member(row(), "declared_surface"));
    }

    private static Map<?, ?> trigger() {
        return SchemaParity.object(SchemaParity.member(disposition(), "trigger"));
    }

    private static String text(int minLength, int maxLength) {
        return Generators.letterStrings(minLength, maxLength).next();
    }

    private static DraftedRow rowValue() {
        var suffix = Generators.integers(1_000, 999_000).next();
        return DraftedRow.builder()
                .planId("plan-" + suffix)
                .workstreamId("ws-" + suffix)
                .prerequisites(List.of())
                .declaredSurface(new EpicQueueRow.DeclaredSurface(
                        List.of("pm-core/src/main/java/de/planmarshall/core/store/"
                                + CoreGenerators.lowerCaseWords(3, 12).next() + ".java"), List.of()))
                .specSection("plan-" + suffix)
                .doneWhen(text(10, 60))
                // The Claim Labels heading and bullet syntax is contract data.
                .sectionText("### Claim Labels\n\n- OBSERVED: " + CoreGenerators.lowerCaseWords(3, 12).next())
                .build();
    }

    private static String reviewed() {
        return EpicRegisterItemCodec.version(CoreGenerators.epicRegisterItems().next());
    }

    private static ReviewDraft draft() {
        var suffix = Generators.integers(1_000, 999_000).next();
        var rationale = text(5, 50);
        var items = List.of(
                new Item("EI-" + suffix, new Proposal(Kind.KEEP, rationale), ReviewDraft.Disposition.keep(),
                        reviewed(), CoreGenerators.chatOrigins().next()),
                new Item("EI-" + (suffix + 1), new Proposal(Kind.DROP, rationale),
                        ReviewDraft.Disposition.drop(text(5, 50)), reviewed(), null),
                new Item("EI-" + (suffix + 2), new Proposal(Kind.PROMOTE, rationale),
                        ReviewDraft.Disposition.promote(rowValue()), reviewed(), null),
                new Item("EI-" + (suffix + 3), new Proposal(Kind.MOVE_TO_WATCHES, rationale),
                        ReviewDraft.Disposition.edit(text(10, 60), List.of(text(1, 100))), reviewed(), null),
                new Item("EI-" + (suffix + 4), new Proposal(Kind.KEEP, rationale),
                        ReviewDraft.Disposition.moveToWatches(
                                new Trigger(TriggerKind.LANDING, "plan-" + suffix, List.of())), reviewed(), null),
                Item.undecided("EI-" + (suffix + 5), new Proposal(Kind.KEEP, rationale)));
        return ReviewDraft.builder()
                .formatVersion(ReviewDraft.FORMAT_VERSION)
                .revision(Generators.longs(0, 1_000_000L).next())
                .register(Register.FINDINGS)
                .items(items)
                .updatedAt(Instant.ofEpochSecond(Generators.longs(0, 2_000_000_000L).next()))
                .build();
    }

    private static ReviewDraft.ReviewDraftBuilder copyOf(ReviewDraft draft) {
        return ReviewDraft.builder().formatVersion(draft.formatVersion()).revision(draft.revision())
                .register(draft.register()).items(draft.items()).proposedChange(draft.proposedChange())
                .updatedAt(draft.updatedAt());
    }

    private static ReviewDraft withProposedChange() {
        var draft = draft();
        var item = draft.items().stream().filter(candidate -> candidate.disposition() == null).findFirst()
                .orElse(draft.items().getFirst());
        return draft.propose(item.itemId(), ReviewDraft.Disposition.keep(), draft.updatedAt().plusSeconds(1));
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        assertAll("the members",
                () -> assertEquals(ReviewDraftCodec.MEMBERS, SchemaParity.properties(schema()),
                        "the codec members are the file's in order"),
                () -> assertEquals(ReviewDraftCodec.REQUIRED, SchemaParity.required(schema()),
                        "the required members are the file's in order"),
                () -> assertEquals(ReviewDraftCodec.ITEM_MEMBERS, SchemaParity.properties(item()),
                        "the item members are the file's in order"),
                () -> assertEquals(ReviewDraftCodec.ITEM_MEMBERS, SchemaParity.required(item()),
                        "every item member is required"),
                () -> assertEquals(ChatOriginJson.MEMBERS,
                        SchemaParity.properties(SchemaParity.object(SchemaParity.member(item(), "origin"))),
                        "the origin members are the file's in order"),
                () -> assertEquals(ChatOriginJson.MEMBERS,
                        SchemaParity.required(SchemaParity.object(SchemaParity.member(item(), "origin"))),
                        "every origin member is required"),
                () -> assertEquals(ReviewDraftCodec.PROPOSED_CHANGE_MEMBERS,
                        SchemaParity.properties(proposedChange()),
                        "the proposed change members are the file's in order"),
                () -> assertEquals(ReviewDraftCodec.PROPOSED_CHANGE_MEMBERS,
                        SchemaParity.required(proposedChange()),
                        "every proposed change member is required"),
                () -> assertEquals(ReviewDraftCodec.PROPOSAL_MEMBERS, SchemaParity.properties(proposal()),
                        "the proposal members are the file's in order"),
                () -> assertEquals(ReviewDraftCodec.DISPOSITION_MEMBERS, SchemaParity.properties(disposition()),
                        "the disposition members are the file's in order"),
                () -> assertEquals(ReviewDraftCodec.ROW_MEMBERS, SchemaParity.properties(row()),
                        "the drafted row members are the file's in order"),
                () -> assertEquals(ReviewDraftCodec.DECLARED_SURFACE_MEMBERS,
                        SchemaParity.properties(declaredSurface()), "the surface members are the file's in order"),
                () -> assertEquals(ReviewDraftCodec.TRIGGER_MEMBERS, SchemaParity.properties(trigger()),
                        "the trigger members are the file's in order"));
    }

    @Test
    @DisplayName("the codec's members are reported against a changed file, and the reverse")
    void memberNegativeControls() {
        var document = ReviewDraftCodec.MEMBERS;

        assertAll("the member comparison",
                () -> assertTrue(SchemaParity.withFileOnly(document, schema(), "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(document, schema(), "items")
                        .contains("record-only:items"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("every enumeration is the file's closed set")
    void enumerations() {
        assertAll("the enumerations",
                () -> assertEquals(SchemaParity.wireNames(Register.values(), Register::wireName),
                        SchemaParity.enumOf(schema(), "register"), "the registers are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Kind.values(), Kind::wireName),
                        SchemaParity.enumOf(proposal(), "kind"), "the proposal kinds are the file's"),
                () -> assertEquals(SchemaParity.wireNames(ReviewDraft.Disposition.Kind.values(),
                                ReviewDraft.Disposition.Kind::wireName),
                        SchemaParity.enumOf(disposition(), "kind"), "the disposition kinds are the file's"),
                () -> assertEquals(SchemaParity.wireNames(TriggerKind.values(), TriggerKind::wireName),
                        SchemaParity.enumOf(trigger(), "kind"), "the trigger kinds are the file's"));
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersion() {
        assertEquals(ReviewDraft.FORMAT_VERSION,
                SchemaParity.bound(SchemaParity.member(schema(), "format_version"), "const"),
                "the record's format version is the file's");
    }

    @Test
    @DisplayName("the identifier patterns are the file's, character for character")
    void patterns() {
        var rowSchema = row();
        assertAll("the patterns",
                () -> assertEquals(pattern(SchemaParity.member(item(), "item_id")), ReviewDraft.ITEM_ID.pattern(),
                        "the item_id pattern is the file's"),
                () -> assertEquals(pattern(SchemaParity.member(rowSchema, "plan_id")), ReviewDraft.PLAN_ID.pattern(),
                        "the row plan_id pattern is the file's"),
                () -> assertEquals(pattern(SchemaParity.object(SchemaParity.member(rowSchema, "prerequisites")
                        .get("items"))), ReviewDraft.PLAN_ID.pattern(),
                        "the prerequisite pattern is the plan id grammar"),
                () -> assertEquals(pattern(SchemaParity.member(rowSchema, "workstream_id")),
                        ReviewDraft.WORKSTREAM_ID.pattern(), "the workstream pattern is the file's"),
                () -> assertEquals(pattern(SchemaParity.member(rowSchema, "spec_section")),
                        ReviewDraft.SECTION_ANCHOR.pattern(), "the section anchor pattern is the file's"),
                () -> assertEquals(pattern(SchemaParity.member(trigger(), "plan_id")), ReviewDraft.PLAN_ID.pattern(),
                        "the trigger plan_id pattern is the file's"));
    }

    @Test
    @DisplayName("the rationale, reason, statement, rules and row bounds are the file's")
    void bounds() {
        var rationale = SchemaParity.member(proposal(), "rationale");
        var reason = SchemaParity.member(disposition(), "reason");
        var statement = SchemaParity.member(disposition(), "statement");
        var rules = SchemaParity.member(disposition(), "rules");
        var ruleItem = SchemaParity.object(rules.get("items"));
        var rowSchema = row();
        var doneWhen = SchemaParity.member(rowSchema, "done_when");
        var sectionText = SchemaParity.member(rowSchema, "section_text");

        assertAll("the bounds",
                () -> assertEquals(400, SchemaParity.bound(ruleItem, "maxLength"),
                        "the review draft rules bound is 400"),
                () -> assertEquals(512, EpicRegisterItem.RULE_MAX_LENGTH,
                        "the register item's rules bound stays 512"),
                () -> assertDoesNotThrow(() -> new Proposal(Kind.KEEP,
                                "x".repeat(SchemaParity.bound(rationale, "maxLength"))),
                        "a rationale at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new Proposal(Kind.KEEP, "x".repeat(SchemaParity.bound(rationale, "maxLength") + 1)),
                        "a rationale above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new Proposal(Kind.KEEP, ""),
                        "an empty rationale below the floor is refused"),
                () -> assertDoesNotThrow(() -> ReviewDraft.Disposition.drop(
                                "x".repeat(SchemaParity.bound(reason, "maxLength"))),
                        "a drop reason at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class, () -> ReviewDraft.Disposition.drop(
                                "x".repeat(SchemaParity.bound(reason, "maxLength") + 1)),
                        "a drop reason above the file's ceiling is refused"),
                () -> assertEquals(ReviewDraft.REASON_MAX_LENGTH, SchemaParity.bound(reason, "maxLength"),
                        "the drop reason ceiling is the record's"),
                () -> assertEquals(1, SchemaParity.bound(reason, "minLength"),
                        "the drop reason floor is the schema's"),
                () -> assertThrows(IllegalArgumentException.class, () -> ReviewDraft.Disposition.drop(""),
                        "an empty drop reason below the floor is refused"),
                () -> assertDoesNotThrow(() -> ReviewDraft.Disposition.edit(
                                "x".repeat(SchemaParity.bound(statement, "maxLength")), List.of(text(1, 100))),
                        "an edit statement at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class, () -> ReviewDraft.Disposition.edit(
                                "x".repeat(SchemaParity.bound(statement, "maxLength") + 1), List.of(text(1, 100))),
                        "an edit statement above the file's ceiling is refused"),
                () -> assertEquals(1, SchemaParity.bound(statement, "minLength"),
                        "the edit statement floor is the schema's"),
                () -> assertDoesNotThrow(() -> ReviewDraft.Disposition.edit(text(1, 50),
                                List.of("x".repeat(SchemaParity.bound(ruleItem, "maxLength")))),
                        "an edit rule at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class, () -> ReviewDraft.Disposition.edit(text(1, 50),
                                List.of("x".repeat(SchemaParity.bound(ruleItem, "maxLength") + 1))),
                        "an edit rule above the file's ceiling is refused"),
                () -> assertDoesNotThrow(() -> rowCopy().doneWhen(
                                "x".repeat(SchemaParity.bound(doneWhen, "maxLength"))).build(),
                        "a drafted row done_when at the ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class, () -> rowCopy().doneWhen(
                                "x".repeat(SchemaParity.bound(doneWhen, "maxLength") + 1)).build(),
                        "a drafted row done_when above the ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> rowCopy().doneWhen(
                                "x".repeat(SchemaParity.bound(doneWhen, "minLength") - 1)).build(),
                        "a drafted row done_when below the floor is refused"),
                () -> assertEquals(65536, SchemaParity.bound(sectionText, "maxLength"),
                        "the drafted section ceiling is the section bound"),
                () -> assertDoesNotThrow(() -> rowCopy().sectionText(
                                "x".repeat(SchemaParity.bound(sectionText, "maxLength"))).build(),
                        "a drafted section at the ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class, () -> rowCopy().sectionText(
                                "x".repeat(SchemaParity.bound(sectionText, "maxLength") + 1)).build(),
                        "a drafted section above the ceiling is refused"));
    }

    @Test
    @DisplayName("the nested objects are closed")
    void nestedObjectsAreClosed() {
        assertAll("the nested objects",
                () -> assertEquals(Boolean.FALSE, schema().get("additionalProperties"),
                        "the review draft object is closed"),
                () -> assertEquals(Boolean.FALSE, item().get("additionalProperties"), "the item object is closed"),
                () -> assertEquals(Boolean.FALSE, proposedChange().get("additionalProperties"),
                        "the proposed change object is closed"),
                () -> assertEquals(Boolean.FALSE, proposal().get("additionalProperties"), "the proposal is closed"),
                () -> assertEquals(Boolean.FALSE, disposition().get("additionalProperties"),
                        "the disposition is closed"),
                () -> assertEquals(Boolean.FALSE, row().get("additionalProperties"), "the drafted row is closed"),
                () -> assertEquals(Boolean.FALSE, declaredSurface().get("additionalProperties"),
                        "the declared surface is closed"),
                () -> assertEquals(Boolean.FALSE, trigger().get("additionalProperties"), "the trigger is closed"));
    }

    @Test
    @DisplayName("every document the codec writes validates")
    void writtenDocumentsAreValid() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));

        assertAll("the written documents",
                () -> assertValid(validator, ReviewDraftCodec.write(draft())),
                () -> assertValid(validator, ReviewDraftCodec.write(withProposedChange())),
                () -> assertValid(validator, ReviewDraftCodec.write(CoreGenerators.reviewDrafts().next())),
                () -> assertValid(validator, ReviewDraftCodec.write(copyOf(draft()).items(List.of()).build())));
    }

    @Test
    @DisplayName("the schema enforces each disposition kind's payload and trigger fields")
    void dispositionAndTriggerPayloadsAreEnforced() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));

        assertAll("the kind-specific schema rules",
                () -> assertFalse(violations(validator, "{\"kind\":\"drop\"}").isEmpty(),
                        "a drop without a reason violates the schema"),
                () -> assertFalse(violations(validator, "{\"kind\":\"promote\",\"row\":null}").isEmpty(),
                        "a promote with a null row violates the schema"),
                () -> assertFalse(violations(validator, "{\"kind\":\"edit\",\"statement\":\"text\"}").isEmpty(),
                        "an edit without rules violates the schema"),
                () -> assertFalse(violations(validator, "{\"kind\":\"move_to_watches\"}").isEmpty(),
                        "a move without a trigger violates the schema"),
                () -> assertFalse(violations(validator, "{\"kind\":\"keep\",\"reason\":\"why\"}").isEmpty(),
                        "a keep with a reason violates the schema"),
                () -> assertTrue(violations(validator, "{\"kind\":\"drop\",\"reason\":\"why\"}").isEmpty(),
                        "a drop with a reason passes the schema"),
                () -> assertTrue(violations(validator, "{\"kind\":\"keep\"}").isEmpty(),
                        "a keep without payload passes the schema"),
                () -> assertFalse(violations(validator,
                        "{\"kind\":\"move_to_watches\",\"trigger\":{\"kind\":\"landing\",\"paths\":[\"src\"]}}")
                        .isEmpty(), "a landing trigger with paths violates the schema"),
                () -> assertFalse(violations(validator,
                        "{\"kind\":\"move_to_watches\",\"trigger\":{\"kind\":\"base_advanced\",\"plan_id\":\"plan-one\"}}")
                        .isEmpty(), "a base_advanced trigger with plan_id violates it"),
                () -> assertTrue(violations(validator,
                                "{\"kind\":\"move_to_watches\",\"trigger\":{\"kind\":\"landing\"}}").isEmpty(),
                        "a landing trigger without paths passes the schema"),
                () -> assertTrue(violations(validator,
                        "{\"kind\":\"move_to_watches\",\"trigger\":{\"kind\":\"base_advanced\",\"paths\":[\"src\"]}}")
                        .isEmpty(), "a base advance with paths passes the schema"));
    }

    @Test
    @DisplayName("the proposed change schema holds one item and the previous and proposed dispositions")
    void proposedChangeSchemaRules() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        var valid = "{\"item_id\":\"EI-1\",\"previous\":null,\"proposed\":{\"kind\":\"keep\"}}";
        var previousEdit = "{\"item_id\":\"EI-1\",\"previous\":null,\"proposed\":"
                + "{\"kind\":\"edit\",\"statement\":\"text\",\"rules\":[\"one\"]}}";

        assertAll("the proposed change schema",
                () -> assertTrue(violationsWithProposedChange(validator, "null").isEmpty(),
                        "a null proposed change passes the schema"),
                () -> assertTrue(violationsWithProposedChange(validator, valid).isEmpty(),
                        "a keep proposal passes the schema"),
                () -> assertTrue(violationsWithProposedChange(validator, previousEdit).isEmpty(),
                        "an edit proposal passes the schema"),
                () -> assertFalse(violationsWithProposedChange(validator,
                                "{\"item_id\":\"EI-1\",\"proposed\":{\"kind\":\"keep\"}}").isEmpty(),
                        "a proposed change without previous violates the schema"),
                () -> assertFalse(violationsWithProposedChange(validator,
                                "{\"item_id\":\"EI-1\",\"previous\":null,\"proposed\":null}").isEmpty(),
                        "a null proposed disposition violates the schema"),
                () -> assertFalse(violationsWithProposedChange(validator,
                        "{\"item_id\":\"EI-1\",\"previous\":null,\"proposed\":{\"kind\":\"drop\"}}")
                        .isEmpty(), "a drop proposal without a reason violates the schema"),
                () -> assertFalse(violationsWithProposedChange(validator,
                        "{\"item_id\":\"EI-1\",\"previous\":null,\"proposed\":{\"kind\":\"keep\"},"
                                + "\"extra\":true}").isEmpty(), "an unknown proposed change member fails"));
    }

    private static List<String> violationsWithProposedChange(Schema validator, String proposedChange) {
        var suffix = Generators.integers(1_000, 999_000).next();
        var document = """
                {"format_version":1,"revision":1,"register":"findings","items":[{"item_id":"EI-%d",\
                "proposal":{"kind":"keep","rationale":"%s"},"disposition":null,"reviewed_version":null,"origin":null}],\
                "proposed_change":%s,"updated_at":"2026-12-16T09:00:00Z"}""".formatted(suffix, text(5, 50),
                proposedChange);
        return SchemaValidation.validate(validator, document).stream().map(Object::toString).toList();
    }

    @Test
    @DisplayName("the schema forbids a watches draft with a move_to_watches disposition")
    void watchesDraftRefusesMoveToWatchesInSchema() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));

        assertAll("the watches register schema rule",
                () -> assertFalse(violations(validator, "watches",
                                "{\"kind\":\"move_to_watches\",\"trigger\":{\"kind\":\"landing\"}}").isEmpty(),
                        "a watches draft cannot move to the watches"),
                () -> assertTrue(violations(validator, "watches", "null").isEmpty(),
                        "a watches draft accepts an undecided item"),
                () -> assertTrue(violations(validator, "watches", "{\"kind\":\"keep\"}").isEmpty(),
                        "a watches draft accepts a keep disposition"),
                () -> assertTrue(violations(validator, "findings",
                                "{\"kind\":\"move_to_watches\",\"trigger\":{\"kind\":\"landing\"}}").isEmpty(),
                        "a findings draft accepts a move to the watches"));
    }

    private static List<String> violations(Schema validator, String disposition) {
        return violations(validator, "findings", disposition);
    }

    private static List<String> violations(Schema validator, String register, String disposition) {
        var reviewedVersion = "null".equals(disposition) ? "null" : "\"sha256:" + "0".repeat(64) + "\"";
        return violations(validator, register, disposition, reviewedVersion, "null");
    }

    private static List<String> violations(Schema validator, String register, String disposition, String reviewedVersion,
            String origin) {
        var suffix = Generators.integers(1_000, 999_000).next();
        var rationale = text(5, 50);
        var document = """
                {"format_version":1,"revision":1,"register":"%s","items":[{"item_id":"EI-%d",\
                "proposal":{"kind":"keep","rationale":"%s"},"disposition":%s,"reviewed_version":%s,"origin":%s}],\
                "proposed_change":null,"updated_at":"2026-12-16T09:00:00Z"}""".formatted(register, suffix, rationale,
                disposition, reviewedVersion, origin);
        return SchemaValidation.validate(validator, document).stream().map(Object::toString).toList();
    }

    @Test
    @DisplayName("the schema ties the reviewed version and the chat origin to the disposition")
    void reviewedVersionAndOriginFollowTheDisposition() {
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));
        // The members and id forms are the wire format of the schema file.
        var keep = "{\"kind\":\"keep\"}";
        var reviewed = "\"sha256:" + "0".repeat(64) + "\"";
        var origin = "{\"kind\":\"chat\",\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":\"t-0001\"}";

        assertAll("the reviewed version and the origin",
                () -> assertTrue(violations(validator, "findings", keep, reviewed, origin).isEmpty(),
                        "a decided item with version and origin passes"),
                () -> assertFalse(violations(validator, "findings", keep, "null", "null").isEmpty(),
                        "a decided item without a version violates it"),
                () -> assertFalse(violations(validator, "findings", "null", reviewed, "null").isEmpty(),
                        "an undecided item with a version violates it"),
                () -> assertFalse(violations(validator, "findings", "null", "null", origin).isEmpty(),
                        "an undecided item with an origin violates it"),
                () -> assertFalse(violations(validator, "findings", keep, reviewed, "true").isEmpty(),
                        "a boolean origin violates the schema"),
                () -> assertFalse(violations(validator, "findings", keep, reviewed,
                        origin.replace("\"chat\"", "\"operator\"")).isEmpty(), "another origin kind violates it"),
                () -> assertFalse(violations(validator, "findings", keep, reviewed,
                                origin.replace(",\"turn_id\":\"t-0001\"", "")).isEmpty(),
                        "an origin without a turn violates it"));
    }

    private static DraftedRow.DraftedRowBuilder rowCopy() {
        var row = rowValue();
        return DraftedRow.builder().planId(row.planId()).workstreamId(row.workstreamId())
                .prerequisites(row.prerequisites()).declaredSurface(row.declaredSurface())
                .specSection(row.specSection()).doneWhen(row.doneWhen()).sectionText(row.sectionText());
    }

    private static String pattern(Map<?, ?> declaration) {
        return Pattern.compile(String.valueOf(declaration.get("pattern"))).pattern();
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        var violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }
}
