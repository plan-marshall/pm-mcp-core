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
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.EpicRegisterItem.Origin;
import de.planmarshall.core.store.EpicRegisterItem.OriginKind;
import de.planmarshall.core.store.EpicRegisterItem.Register;
import de.planmarshall.core.store.EpicRegisterItem.State;
import de.planmarshall.core.store.EpicRegisterItem.Trigger;
import de.planmarshall.core.store.EpicRegisterItem.TriggerKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The register item's record and codec keep parity with the schema file {@code register-item.schema.json}: the codec's
 * members and required members are the file's in order, every enumeration is the file's closed set, the identifier
 * patterns are the file's character for character, the statement, rule and drop-reason bounds are asserted in both
 * directions, the nested objects are closed, and every document the codec writes validates.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// each assertion builds the value under test in the assertion, by design
@DisplayName("Epic register item schema parity")
class EpicRegisterItemSchemaParityTest {

    /** The class-path location of the schema file is the contract. */
    private static final String SCHEMA = "de/planmarshall/core/store/register-item.schema.json";

    private static final Instant AT = Instant.parse("2026-12-11T09:00:00Z");

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static Pattern pattern(String member) {
        return Pattern.compile(String.valueOf(SchemaParity.member(schema(), member).get("pattern")));
    }

    private static EpicRegisterItem item() {
        return CoreGenerators.epicRegisterItems().next();
    }

    private static EpicRegisterItem.EpicRegisterItemBuilder copyOf(EpicRegisterItem item) {
        return EpicRegisterItem.builder()
                .formatVersion(item.formatVersion())
                .itemId(item.itemId())
                .register(item.register())
                .statement(item.statement())
                .rules(item.rules())
                .origin(item.origin())
                .state(item.state())
                .dropReason(item.dropReason())
                .trigger(item.trigger())
                .promotedTo(item.promotedTo())
                .openedAt(item.openedAt())
                .updatedAt(item.updatedAt());
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        var schema = schema();

        assertAll("the members",
                () -> assertEquals(EpicRegisterItemCodec.MEMBERS, SchemaParity.properties(schema),
                        "the codec members are the file's in order"),
                () -> assertEquals(EpicRegisterItemCodec.REQUIRED, SchemaParity.required(schema),
                        "the required members are the file's in order"),
                () -> assertEquals(EpicRegisterItemCodec.ORIGIN_MEMBERS,
                        SchemaParity.properties(SchemaParity.object(SchemaParity.member(schema, "origin"))),
                        "the origin members are the file's in order"),
                () -> assertEquals(EpicRegisterItemCodec.DISPOSITION_ORIGIN_MEMBERS, SchemaParity.properties(
                                SchemaParity.object(SchemaParity.member(schema, "disposition_origin"))),
                        "the disposition origin members are the file's"),
                () -> assertEquals(EpicRegisterItemCodec.DISPOSITION_ORIGIN_MEMBERS, SchemaParity.required(
                                SchemaParity.object(SchemaParity.member(schema, "disposition_origin"))),
                        "every disposition origin member is required"));
    }

    @Test
    @DisplayName("the codec's members are reported against a changed file, and the reverse")
    void memberNegativeControls() {
        var document = EpicRegisterItemCodec.MEMBERS;

        assertAll("the member comparison",
                () -> assertTrue(SchemaParity.withFileOnly(document, schema(), "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(document, schema(), "statement")
                        .contains("record-only:statement"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("every enumeration is the file's closed set")
    void enumerations() {
        var schema = schema();
        var origin = SchemaParity.object(SchemaParity.member(schema, "origin"));
        var trigger = SchemaParity.object(SchemaParity.member(schema, "trigger"));

        assertAll("the enumerations",
                () -> assertEquals(SchemaParity.wireNames(Register.values(), Register::wireName),
                        SchemaParity.enumOf(schema, "register"), "the registers are the file's"),
                () -> assertEquals(SchemaParity.wireNames(State.values(), State::wireName),
                        SchemaParity.enumOf(schema, "state"), "the states are the file's"),
                () -> assertEquals(SchemaParity.wireNames(OriginKind.values(), OriginKind::wireName),
                        SchemaParity.enumOf(origin, "kind"), "the origin kinds are the file's"),
                () -> assertEquals(SchemaParity.wireNames(TriggerKind.values(), TriggerKind::wireName),
                        SchemaParity.enumOf(trigger, "kind"), "the trigger kinds are the file's"));
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersion() {
        assertEquals(EpicRegisterItem.FORMAT_VERSION,
                SchemaParity.bound(SchemaParity.member(schema(), "format_version"), "const"),
                "the record's format version is the file's");
    }

    @Test
    @DisplayName("the identifier patterns are the file's, character for character")
    void patterns() {
        var trigger = SchemaParity.object(SchemaParity.member(schema(), "trigger"));

        assertAll("the patterns",
                () -> assertEquals(pattern("item_id").pattern(), EpicRegisterItem.ITEM_ID.pattern(),
                        "the record's item_id pattern is the file's"),
                () -> assertEquals(pattern("promoted_to").pattern(), EpicRegisterItem.PLAN_ID.pattern(),
                        "the record's promoted_to pattern is the file's"),
                () -> assertEquals(Pattern.compile(String.valueOf(SchemaParity.member(trigger, "plan_id").get("pattern")))
                                .pattern(), EpicRegisterItem.PLAN_ID.pattern(),
                        "the trigger's plan_id pattern is the file's"));
    }

    @Test
    @DisplayName("the statement, rule and drop-reason bounds are the file's")
    void bounds() {
        var item = item();
        var statement = SchemaParity.member(schema(), "statement");
        var rules = SchemaParity.member(schema(), "rules");
        var ruleItem = SchemaParity.object(rules.get("items"));
        var dropReason = SchemaParity.member(schema(), "drop_reason");

        assertAll("the bounds",
                () -> assertDoesNotThrow(() -> copyOf(item)
                                .statement("x".repeat(SchemaParity.bound(statement, "maxLength"))).build(),
                        "a statement at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(item).statement("x".repeat(SchemaParity.bound(statement, "maxLength") + 1))
                                .build(), "a statement above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(item).statement("x".repeat(SchemaParity.bound(statement, "minLength") - 1))
                                .build(), "a statement below the file's floor is refused"),
                () -> assertDoesNotThrow(() -> copyOf(item)
                                .rules(List.of("x".repeat(SchemaParity.bound(ruleItem, "maxLength")))).build(),
                        "a rule at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(item).rules(List.of("x".repeat(SchemaParity.bound(ruleItem, "maxLength") + 1)))
                                .build(), "a rule above the file's ceiling is refused"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(item).rules(List.of("x".repeat(SchemaParity.bound(ruleItem, "minLength") - 1)))
                                .build(), "a rule below the file's floor is refused"),
                () -> assertDoesNotThrow(() -> copyOf(item).state(State.DROPPED)
                                .dropReason("x".repeat(SchemaParity.bound(dropReason, "maxLength"))).build(),
                        "a drop reason at the file's ceiling is accepted"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> copyOf(item).state(State.DROPPED)
                                .dropReason("x".repeat(SchemaParity.bound(dropReason, "maxLength") + 1)).build(),
                        "a drop reason above the file's ceiling is refused"),
                () -> assertEquals(512, SchemaParity.bound(ruleItem, "maxLength"),
                        "the rule bound is the submit's 512"));
    }

    @Test
    @DisplayName("the nested objects are closed")
    void nestedObjectsAreClosed() {
        var schema = schema();
        var origin = SchemaParity.object(SchemaParity.member(schema, "origin"));
        var trigger = SchemaParity.object(SchemaParity.member(schema, "trigger"));

        assertAll("the nested objects",
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the register item object is closed"),
                () -> assertEquals(Boolean.FALSE, origin.get("additionalProperties"), "the origin is closed"),
                () -> assertEquals(Boolean.FALSE, trigger.get("additionalProperties"), "the trigger is closed"),
                () -> assertFalse(SchemaParity.member(schema, "drop_reason").containsKey("properties"),
                        "the drop reason is a plain string"));
    }

    @Test
    @DisplayName("every document the codec writes validates")
    void writtenDocumentsAreValid() {
        var finding = item();
        var watch = EpicRegisterItem.builder().formatVersion(1).itemId("EI-2").register(Register.WATCHES)
                .statement("A watch").rules(List.of("PM-WF-15")).origin(new Origin(OriginKind.LANDING, "plan-one"))
                .state(State.OPEN)
                .trigger(new Trigger(TriggerKind.BASE_ADVANCED, null, List.of("pm-core/src/main/java")))
                .openedAt(AT).updatedAt(AT).build();
        var dropped = copyOf(finding).state(State.DROPPED).dropReason("fixed already").build();
        var promoted = copyOf(finding).state(State.PROMOTED).promotedTo("plan-two").build();
        var kept = copyOf(finding).state(State.KEPT).build();
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));

        assertAll("the written documents",
                () -> assertValid(validator, EpicRegisterItemCodec.write(finding)),
                () -> assertValid(validator, EpicRegisterItemCodec.write(watch)),
                () -> assertValid(validator, EpicRegisterItemCodec.write(dropped)),
                () -> assertValid(validator, EpicRegisterItemCodec.write(promoted)),
                () -> assertValid(validator, EpicRegisterItemCodec.write(kept)));
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        List<String> violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }
}
