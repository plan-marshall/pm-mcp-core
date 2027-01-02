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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.ReportEvent.Event;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The report event's record and codec keep parity with the schema file {@code report-event.schema.json}: the codec's
 * members and required members are the file's in order, the members each event requires are the file's conditional
 * {@code required} lists, every enumeration is the file's closed set, the patterns are the file's character for
 * character, the nested {@code from} and {@code text} objects are closed, and every document the codec writes
 * validates against the file (PM-WF-21).
 */
@EnableGeneratorController
@DisplayName("Report event schema parity")
class ReportEventSchemaParityTest {

    /** The class-path location of the schema file is the contract. */
    private static final String SCHEMA = "de/planmarshall/core/store/report-event.schema.json";

    private static Map<?, ?> schema() {
        return SchemaParity.load(SCHEMA);
    }

    private static Map<?, ?> definition(String name) {
        return SchemaParity.object(SchemaParity.object(schema().get("$defs")).get(name));
    }

    private static Pattern projectIdPattern() {
        var from = SchemaParity.member(schema(), "from");
        return Pattern.compile(String.valueOf(SchemaParity.object(SchemaParity.object(from.get("properties"))
                .get("project_id")).get("pattern")));
    }

    /** @return the members each event requires, read from the file's {@code allOf} conditions */
    private static Map<String, List<String>> requiredByEvent() {
        var required = new LinkedHashMap<String, List<String>>();
        for (var condition : SchemaParity.array(schema().get("allOf"))) {
            var ifPart = SchemaParity.object(SchemaParity.object(condition).get("if"));
            var event = SchemaParity.object(SchemaParity.object(ifPart.get("properties")).get("event")).get("const");
            var thenPart = SchemaParity.object(SchemaParity.object(condition).get("then"));
            required.put(String.valueOf(event), SchemaParity.required(thenPart));
        }
        return required;
    }

    @Test
    @DisplayName("the codec's members and required members are the file's, in schema order")
    void members() {
        var schema = schema();

        assertAll("the members",
                () -> assertEquals(ReportEventCodec.MEMBERS, SchemaParity.properties(schema),
                        "the codec members are the file's in order"),
                () -> assertEquals(ReportEventCodec.REQUIRED, SchemaParity.required(schema),
                        "the required members are the file's in order"),
                () -> assertEquals(ReportEventCodec.FROM_MEMBERS,
                        SchemaParity.properties(SchemaParity.member(schema, "from")),
                        "the origin members are the file's in order"),
                () -> assertEquals(ReportEventCodec.TEXT_MEMBERS,
                        SchemaParity.properties(definition("text")),
                        "the text members are the file's in order"));
    }

    @Test
    @DisplayName("the members each event requires are the file's conditional lists")
    void perEventRequiredMembers() {
        var expected = new LinkedHashMap<String, List<String>>();
        requiredByEvent().forEach(expected::put);
        var recorded = new LinkedHashMap<String, List<String>>();
        ReportEventCodec.REQUIRED_BY_EVENT.forEach((event, required) ->
                recorded.put(event.wireName(), required));

        assertEquals(expected, recorded, "the per-event required members are the file's");
    }

    @Test
    @DisplayName("the schema and its nested objects are closed")
    void closed() {
        var schema = schema();

        assertAll("the closed schema",
                () -> assertEquals(Boolean.FALSE, schema.get("additionalProperties"),
                        "the event object is closed"),
                () -> assertEquals(Boolean.FALSE,
                        SchemaParity.member(schema, "from").get("additionalProperties"),
                        "the origin object is closed"),
                () -> assertEquals(Boolean.FALSE, definition("text").get("additionalProperties"),
                        "the text object is closed"));
    }

    @Test
    @DisplayName("the codec's members are reported against a changed file, and the reverse")
    void memberNegativeControls() {
        var document = ReportEventCodec.MEMBERS;

        assertAll("the member comparison",
                () -> assertTrue(SchemaParity.withFileOnly(document, schema(), "synthetic_member")
                        .contains("file-only:synthetic_member"), "a member only the file has is reported"),
                () -> assertTrue(SchemaParity.withRecordOnly(document, schema(), "subject")
                        .contains("record-only:subject"), "a member only the record has is reported"));
    }

    @Test
    @DisplayName("the events and the channels are the file's closed sets")
    void enumerations() {
        var channel = SchemaParity.member(schema(), "channel");

        assertAll("the enumerations",
                () -> assertEquals(SchemaParity.wireNames(Event.values(), Event::wireName),
                        SchemaParity.enumOf(schema(), "event"), "the events are the file's"),
                () -> assertEquals(SchemaParity.wireNames(ReportChannel.values(), ReportChannel::wireName),
                        SchemaParity.values(channel), "the channels are the file's"));
    }

    @Test
    @DisplayName("the format version is the file's constant")
    void formatVersion() {
        assertEquals(ReportEvent.FORMAT_VERSION,
                SchemaParity.bound(SchemaParity.member(schema(), "format_version"), "const"),
                "the record's format version is the file's");
    }

    @Test
    @DisplayName("the identifier and key patterns are the file's, character for character")
    void patterns() {
        assertAll("the patterns",
                () -> assertEquals(definition("report_id").get("pattern"), ReportId.FORM.pattern(),
                        "the definition's report id pattern is the file's"),
                () -> assertEquals(projectIdPattern().pattern(), ReportFrom.IDENTIFIER.pattern(),
                        "the origin id pattern is the file's"),
                () -> assertEquals(String.valueOf(SchemaParity.object(SchemaParity.object(definition("text")
                                .get("properties")).get("key")).get("pattern")), ReportText.KEY_FORM.pattern(),
                        "the subject key pattern is the file's"));
    }

    @Test
    @DisplayName("a text argument map holds the free object the file declares")
    void textArgumentsAreAFreeObject() {
        var args = SchemaParity.object(SchemaParity.object(definition("text").get("properties")).get("args"));

        assertAll("the arguments",
                () -> assertEquals("object", args.get("type"), "the arguments are an object"),
                () -> assertFalse(args.containsKey("properties"), "the arguments declare no fixed member"),
                () -> assertFalse(args.containsKey("additionalProperties"), "the arguments stay open"));
    }

    @Test
    @DisplayName("every document the codec writes validates")
    void writtenDocumentsAreValid() {
        var report = CoreGenerators.reportEvents().next();
        var read = ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(Event.READ)
                .at(Instant.parse("2026-12-12T10:00:00Z")).reportIds(List.of(ReportId.of(1)))
                .channel(ReportChannel.CLI).deviceId(null).build();
        var unread = read.toBuilder().event(Event.UNREAD).build();
        var deleted = ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(Event.DELETED)
                .at(Instant.parse("2026-12-12T11:00:00Z")).reportIds(List.of(ReportId.of(1)))
                .jobId("cln-0001").lastReportId(ReportId.of(1)).build();
        var machine = ReportEvent.builder().formatVersion(ReportEvent.FORMAT_VERSION).event(Event.REPORT)
                .at(Instant.parse("2026-12-12T12:00:00Z")).reportId(ReportId.of(9))
                .kind(ReportKind.SYSTEM_CLEANUP_DUE)
                .from(ReportFrom.machine())
                .subject(new ReportText("report.subject.system_cleanup_due", Map.of()))
                .body(new ReportText("report.body.system_cleanup_due", Map.of()))
                .createdAt(Instant.parse("2026-12-12T12:00:00Z"))
                .sentAt(Instant.parse("2026-12-12T12:00:01Z"))
                .detail("state/cleanup.jsonl")
                .build();
        var validator = SchemaValidation.compile(SchemaResource.text(SCHEMA));

        assertAll("the written documents",
                () -> assertValid(validator, ReportEventCodec.write(report)),
                () -> assertValid(validator, ReportEventCodec.write(read)),
                () -> assertValid(validator, ReportEventCodec.write(unread)),
                () -> assertValid(validator, ReportEventCodec.write(deleted)),
                () -> assertValid(validator, ReportEventCodec.write(machine)));
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        List<String> violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }
}
