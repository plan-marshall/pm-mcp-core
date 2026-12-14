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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.CleanupEvent.Channel;
import de.planmarshall.core.store.CleanupEvent.Decision;
import de.planmarshall.core.store.CleanupEvent.DurationSource;
import de.planmarshall.core.store.CleanupEvent.Event;
import de.planmarshall.core.store.CleanupEvent.ItemRef;
import de.planmarshall.core.store.CleanupEvent.Kind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The cleanup event's record and codec keep parity with the schema file {@code cleanup-event.schema.json}: the codec's
 * members and required members are the file's in order, the members each event requires are the file's conditional
 * {@code required} lists, every enumeration is the file's closed set, the patterns are the file's character for
 * character, the nested item and item-reference objects are closed, and every document the codec writes validates
 * against the file (PM-ARCH-10).
 */
@EnableGeneratorController
@DisplayName("Cleanup event schema parity")
class CleanupEventSchemaParityTest {

    /** The class-path location of the schema file is the contract. */
    private static final String SCHEMA = "de/planmarshall/core/store/cleanup-event.schema.json";

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static Map<?, ?> definition(String name) {
        return SchemaParity.object(SchemaParity.object(schema().get("$defs")).get(name));
    }

    private static Map<?, ?> itemsSchema() {
        return SchemaParity.object(SchemaParity.member(schema(), "items"));
    }

    private static Map<?, ?> itemProperties() {
        return SchemaParity.object(SchemaParity.object(itemsSchema().get("items")).get("properties"));
    }

    /** @return the members each event requires, read from the file's {@code allOf} conditions */
    private static Map<String, List<String>> requiredByEvent() {
        var required = new LinkedHashMap<String, List<String>>();
        for (var condition : SchemaParity.array(schema().get("allOf"))) {
            var ifPart = SchemaParity.object(SchemaParity.object(condition).get("if"));
            var event = SchemaParity.object(SchemaParity.object(ifPart.get("properties")).get("event"));
            var thenPart = SchemaParity.object(SchemaParity.object(condition).get("then"));
            var thenRequired = SchemaParity.required(thenPart);
            if (event.get("const") != null) {
                addRequired(required, String.valueOf(event.get("const")), thenRequired);
            } else {
                for (var value : SchemaParity.array(event.get("enum"))) {
                    addRequired(required, String.valueOf(value), thenRequired);
                }
            }
        }
        return required;
    }

    private static void addRequired(Map<String, List<String>> required, String event, List<String> members) {
        var list = required.computeIfAbsent(event, ignored -> new ArrayList<>());
        for (var member : members) {
            if (!list.contains(member)) {
                list.add(member);
            }
        }
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        var schema = schema();

        assertAll("the members",
                () -> assertEquals(CleanupEventCodec.MEMBERS, SchemaParity.properties(schema),
                        "the codec members are the file's in order"),
                () -> assertEquals(CleanupEventCodec.REQUIRED, SchemaParity.required(schema),
                        "the required members are the file's in order"),
                () -> assertEquals(CleanupEventCodec.ITEM_REF_MEMBERS,
                        SchemaParity.properties(definition("item_ref")),
                        "the item reference members are the file's in order"),
                () -> assertEquals(CleanupEventCodec.ITEM_REF_REQUIRED, SchemaParity.required(definition("item_ref")),
                        "the item reference required members are the file's"),
                () -> assertEquals(CleanupEventCodec.ITEM_MEMBERS, SchemaParity.members(itemProperties()),
                        "the item members are the file's in order"),
                () -> assertEquals(CleanupEventCodec.ITEM_REQUIRED,
                        SchemaParity.required(SchemaParity.object(itemsSchema().get("items"))),
                        "the item required members are the file's"));
    }

    @Test
    @DisplayName("the members each event requires are the file's conditional lists")
    void perEventRequiredMembers() {
        var recorded = new LinkedHashMap<String, List<String>>();
        CleanupEventCodec.REQUIRED_BY_EVENT.forEach((event, required) -> recorded.put(event.wireName(), required));

        assertEquals(requiredByEvent(), recorded, "the per-event required members are the file's");
    }

    @Test
    @DisplayName("the schema and its nested objects are closed")
    void closed() {
        var schema = schema();

        assertAll("the closed schema",
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the event object is closed"),
                () -> assertEquals(Boolean.FALSE, definition("item_ref").get("additionalProperties"),
                        "the item reference object is closed"),
                () -> assertEquals(Boolean.FALSE, SchemaParity.object(itemsSchema().get("items"))
                        .get("additionalProperties"), "the item object is closed"));
    }

    @Test
    @DisplayName("the codec's members are reported against a changed file, and the reverse")
    void memberNegativeControls() {
        var document = CleanupEventCodec.MEMBERS;

        assertAll("the member comparison",
                () -> assertTrue(SchemaParity.withFileOnly(document, schema(), "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(document, schema(), "decision")
                        .contains("record-only:decision"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("the events, decisions, channels, kinds and duration sources are the file's closed sets")
    void enumerations() {
        var schema = schema();

        assertAll("the enumerations",
                () -> assertEquals(SchemaParity.wireNames(Event.values(), Event::wireName),
                        SchemaParity.enumOf(schema, "event"), "the events are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Decision.values(), Decision::wireName),
                        SchemaParity.enumOf(schema, "decision"), "the decisions are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Channel.values(), Channel::wireName),
                        SchemaParity.enumOf(schema, "channel"), "the channels are the file's"),
                () -> assertEquals(SchemaParity.wireNames(Kind.values(), Kind::wireName),
                        SchemaParity.values(SchemaParity.object(SchemaParity.object(definition("item_ref")
                                .get("properties")).get("kind"))), "the item kinds are the file's"),
                () -> assertEquals(SchemaParity.wireNames(DurationSource.values(), DurationSource::wireName),
                        SchemaParity.values(SchemaParity.object(itemProperties().get("duration_source"))),
                        "the duration sources are the file's"));
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersion() {
        assertEquals(CleanupEvent.FORMAT_VERSION,
                SchemaParity.bound(SchemaParity.member(schema(), "format_version"), "const"),
                "the record's format version is the file's");
    }

    @Test
    @DisplayName("the identifier patterns are the file's, character for character")
    void patterns() {
        var projectId = SchemaParity.object(SchemaParity.object(definition("item_ref").get("properties"))
                .get("project_id"));

        assertAll("the patterns",
                () -> assertEquals(SchemaParity.member(schema(), "job_id").get("pattern"),
                        CleanupJobId.FORM.pattern(), "the job id pattern is the file's"),
                () -> assertEquals(String.valueOf(projectId.get("pattern")), CleanupEvent.PROJECT_ID.pattern(),
                        "the project id pattern is the file's"),
                () -> assertEquals(SchemaParity.member(schema(), "device_id").get("pattern"),
                        CleanupEvent.DEVICE_ID.pattern(), "the device id pattern is the file's"),
                () -> assertEquals(SchemaParity.member(schema(), "reason").get("pattern"),
                        CleanupEvent.REASON_FORM.pattern(), "the reason pattern is the file's"));
    }

    @Test
    @DisplayName("the item bounds are the file's lower bounds and length")
    void bounds() {
        assertAll("the bounds",
                () -> assertEquals(7, SchemaParity.bound(itemProperties().get("duration_days"), "minimum"),
                        "the duration floor is seven days"),
                () -> assertEquals(0, SchemaParity.bound(itemProperties().get("size_bytes"), "minimum"),
                        "the size floor is zero bytes"),
                () -> assertEquals(200, SchemaParity.bound(itemProperties().get("title"), "maxLength"),
                        "the title has at most 200 characters"));
    }

    @Test
    @DisplayName("every document the codec writes validates")
    void writtenDocumentsAreValid() {
        var job = CoreGenerators.cleanupEvents().next();
        var ref = new ItemRef(Kind.PLAN, "plan-alpha", "project-alpha");
        var decided = CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DECIDED)
                .jobId(CleanupJobId.of(1)).at(Instant.parse("2026-12-14T10:00:00Z")).decision(Decision.DELETE)
                .unchecked(List.of(ref)).channel(Channel.CLI).deviceId(null).build();
        var deleted = CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DELETED)
                .jobId(CleanupJobId.of(1)).at(Instant.parse("2026-12-14T10:00:01Z")).ref(ref)
                .reason("no_longer_due").build();
        var failed = CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.DELETE_FAILED)
                .jobId(CleanupJobId.of(1)).at(Instant.parse("2026-12-14T10:00:02Z")).ref(ref)
                .reason("permission_denied").build();
        var kept = CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.KEPT)
                .jobId(CleanupJobId.of(1)).at(Instant.parse("2026-12-14T10:00:03Z")).ref(ref)
                .channel(Channel.WEB).deviceId("dev-0123456789ab").build();
        var released = CleanupEvent.builder().formatVersion(CleanupEvent.FORMAT_VERSION).event(Event.RELEASED)
                .jobId(CleanupJobId.of(1)).at(Instant.parse("2026-12-14T10:00:04Z")).ref(ref)
                .channel(Channel.CLI).build();
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));

        assertAll("the written documents",
                () -> assertValid(validator, CleanupEventCodec.write(job)),
                () -> assertValid(validator, CleanupEventCodec.write(decided)),
                () -> assertValid(validator, CleanupEventCodec.write(deleted)),
                () -> assertValid(validator, CleanupEventCodec.write(failed)),
                () -> assertValid(validator, CleanupEventCodec.write(kept)),
                () -> assertValid(validator, CleanupEventCodec.write(released)));
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        List<String> violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }
}
