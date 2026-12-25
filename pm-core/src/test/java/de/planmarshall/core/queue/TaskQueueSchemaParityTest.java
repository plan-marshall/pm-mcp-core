/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.queue;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.networknt.schema.Schema;
import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.queue.ActivityEntry.LinkRelation;
import de.planmarshall.core.queue.ActivityEntry.Source;
import de.planmarshall.core.queue.ActivityEntry.StopReason;
import de.planmarshall.core.queue.QueueTaskRecord.AttemptEnd;
import de.planmarshall.core.queue.QueueTaskRecord.ConsultationStatus;
import de.planmarshall.core.queue.QueueTaskRecord.ContinuationForm;
import de.planmarshall.core.queue.QueueTaskRecord.DeliveredTo;
import de.planmarshall.core.queue.QueueTaskRecord.FallbackReason;
import de.planmarshall.core.queue.QueueTaskRecord.LostReason;
import de.planmarshall.core.queue.QueueTaskRecord.Outcome;
import de.planmarshall.core.queue.QueueTaskRecord.ScopeType;
import de.planmarshall.core.queue.QueueTaskRecord.SignalAction;
import de.planmarshall.core.queue.QueueTaskRecord.SignalName;
import de.planmarshall.core.queue.QueueTaskRecord.Status;
import de.planmarshall.core.queue.QueueTaskRecord.TaskClass;

/**
 * The codecs keep parity with Store Schemas § Queue Task Record and § Activity Journal: the fields they read and write
 * in schema order, the fields they require, the values of every enum, the format version 1, and every document they
 * write is valid against its schema. The schemas are the files
 * {@code de/planmarshall/core/queue/queue-task.schema.json} and
 * {@code de/planmarshall/core/queue/activity-entry.schema.json} beside the codecs, read from the class path.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the schema table builds each value under test in its assertion, by design
@DisplayName("Task queue schema parity")
class TaskQueueSchemaParityTest {

    private static String taskId() {
        return "qt-" + "%016x".formatted(Generators.longs().next());
    }

    private static Map<?, ?> schema(String resourcePath) {
        return SchemaResource.load(resourcePath);
    }

    private static List<String> members(Map<?, ?> schema) {
        return SchemaResource.object(schema.get("properties")).keySet().stream().map(String::valueOf).toList();
    }

    private static List<String> required(Map<?, ?> schema) {
        return SchemaResource.array(schema.get("required")).stream().map(String::valueOf).toList();
    }

    private static Map<?, ?> member(Map<?, ?> schema, String name) {
        return SchemaResource.object(SchemaResource.object(schema.get("properties")).get(name));
    }

    private static Set<String> enumOf(Map<?, ?> schema, String name) {
        return SchemaResource.array(member(schema, name).get("enum")).stream().filter(Objects::nonNull)
                .map(String::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    /** The enum of an object member of an object member, such as {@code scope.type}. */
    private static Set<String> nestedEnum(Map<?, ?> schema, String container, String name) {
        return enumOf(member(schema, container), name);
    }

    /** The enum of a member of the items of an array member, such as {@code signals[].signal}. */
    private static Set<String> itemEnum(Map<?, ?> schema, String array, String name) {
        var items = SchemaResource.object(member(schema, array).get("items"));
        return enumOf(items, name);
    }

    private static <E extends Enum<E>> Set<String> wireNames(E[] values, Function<E, String> wireName) {
        return Arrays.stream(values).map(wireName).collect(Collectors.toUnmodifiableSet());
    }

    private static Schema validator(String resourcePath) {
        return SchemaValidation.compile(SchemaResource.text(resourcePath));
    }

    private static void assertValid(Schema validator, byte[] document) {
        var written = new String(document, UTF_8);
        var violations = SchemaValidation.validate(validator, written).stream()
                .map(violation -> violation + " in " + written).toList();

        assertEquals(List.of(), violations, "the written document has no schema violation");
    }

    @Nested
    @DisplayName("queue task record")
    class Records {

        // The class-path location of the schema file is a contract.
        private static final String SCHEMA = "de/planmarshall/core/queue/queue-task.schema.json";

        @Test
        @DisplayName("the fields of the codec are the members of the schema in schema order, the required ones too")
        void members() {
            var schema = schema(SCHEMA);

            assertAll(
                    () -> assertFalse(TaskQueueSchemaParityTest.members(schema).isEmpty(),
                            "the schema declares its members"),
                    () -> assertEquals(QueueTaskRecordCodec.FIELDS, TaskQueueSchemaParityTest.members(schema),
                            "the codec fields are the schema members in order"),
                    () -> assertEquals(QueueTaskRecordCodec.REQUIRED, required(schema),
                            "the required members are in schema order"));
        }

        @Test
        @DisplayName("the enums of the record are the closed sets of the schema")
        void enums() {
            var schema = schema(SCHEMA);

            assertAll(
                    () -> assertEquals(Set.of("work", "consultation"),
                            SchemaResource.array(member(schema, "kind").get("enum")).stream()
                                    .map(String::valueOf).collect(Collectors.toUnmodifiableSet()),
                            "the kind enum holds work and consultation"),
                    () -> assertEquals(wireNames(QueueTaskRecord.Kind.values(), QueueTaskRecord.Kind::wireName),
                            enumOf(schema, "kind"), "the kind enum matches the record kinds"),
                    () -> assertEquals(wireNames(TaskClass.values(), TaskClass::wireName),
                            enumOf(schema, "class"), "the class enum matches the task classes"),
                    () -> assertEquals(wireNames(Status.values(), Status::wireName), enumOf(schema, "status"),
                            "the status enum matches the statuses"),
                    () -> assertEquals(wireNames(Outcome.values(), Outcome::wireName), enumOf(schema, "outcome"),
                            "the outcome enum matches the outcomes"),
                    () -> assertEquals(wireNames(LostReason.values(), LostReason::wireName),
                            enumOf(schema, "reason"), "the reason enum matches the lost reasons"),
                    () -> assertEquals(wireNames(ScopeType.values(), ScopeType::wireName),
                            nestedEnum(schema, "scope", "type"),
                            "the scope type enum matches the schema"),
                    () -> assertEquals(wireNames(ContinuationForm.values(), ContinuationForm::wireName),
                            nestedEnum(schema, "continuation", "form"),
                            "the continuation form enum matches"),
                    () -> assertEquals(wireNames(FallbackReason.values(), FallbackReason::wireName),
                            nestedEnum(schema, "continuation", "fallback_reason"),
                            "the fallback reason enum matches"),
                    () -> assertEquals(wireNames(AttemptEnd.values(), AttemptEnd::wireName),
                            itemEnum(schema, "attempts", "end"),
                            "the attempt end enum matches the schema"),
                    () -> assertEquals(wireNames(SignalName.values(), SignalName::wireName),
                            itemEnum(schema, "signals", "signal"),
                            "the signal name enum matches the schema"),
                    () -> assertEquals(wireNames(SignalAction.values(), SignalAction::wireName),
                            itemEnum(schema, "signals", "action"),
                            "the signal action enum matches the schema"),
                    () -> assertEquals(wireNames(ConsultationStatus.values(), ConsultationStatus::wireName),
                            itemEnum(schema, "consultations", "status"),
                            "the consultation status enum matches"),
                    () -> assertEquals(wireNames(DeliveredTo.values(), DeliveredTo::wireName),
                            itemEnum(schema, "consultations", "delivered_to"),
                            "the delivered to enum matches the schema"));
        }

        @Test
        @DisplayName("the format version stays 1, and every written record is valid against the schema")
        void documents() {
            var validator = validator(SCHEMA);
            var askingId = taskId();
            var asking = QueueFixtures.queued(askingId)
                    .consultations(List.of(QueueFixtures.answeredConsultation(taskId())))
                    .build();
            var records = List.of(
                    QueueFixtures.queued(taskId()).build(),
                    QueueFixtures.closedSubmitted(taskId()),
                    QueueFixtures.lostAttemptsSpent(taskId()),
                    QueueFixtures.lostRoleUndefined(taskId()),
                    QueueFixtures.suspended(taskId()),
                    QueueFixtures.consultation(taskId(), askingId),
                    asking);

            assertAll(() -> assertEquals(1, ((Number) member(schema(SCHEMA), "format_version").get("const"))
                            .intValue(), "the format version constant is 1"),
                    () -> records.forEach(task -> assertValid(validator, QueueTaskRecordCodec.write(task))));
        }
    }

    @Nested
    @DisplayName("activity entry")
    class Activity {

        // The class-path location of the schema file is a contract.
        private static final String SCHEMA = "de/planmarshall/core/queue/activity-entry.schema.json";

        @Test
        @DisplayName("the fields of the codec are the members of the schema in schema order, the required ones too")
        void members() {
            var schema = schema(SCHEMA);

            assertAll(
                    () -> assertEquals(ActivityEntryCodec.FIELDS, TaskQueueSchemaParityTest.members(schema),
                            "the entry codec fields are in schema order"),
                    () -> assertEquals(ActivityEntryCodec.REQUIRED, required(schema),
                            "the entry required members are in order"));
        }

        @Test
        @DisplayName("the enums of the entry are the closed sets of the schema")
        void enums() {
            var schema = schema(SCHEMA);

            assertAll(
                    () -> assertEquals(wireNames(Source.values(), Source::wireName), enumOf(schema, "source"),
                            "the source enum matches the entry sources"),
                    () -> assertEquals(wireNames(ActivityEntry.Kind.values(), ActivityEntry.Kind::wireName),
                            enumOf(schema, "kind"), "the kind enum matches the entry kinds"),
                    () -> assertEquals(wireNames(StopReason.values(), StopReason::wireName),
                            enumOf(schema, "stop_reason"), "the stop reason enum matches the schema"),
                    () -> assertEquals(wireNames(LinkRelation.values(), LinkRelation::wireName),
                            nestedEnum(schema, "link", "rel"), "the link relation enum matches"),
                    () -> assertEquals(wireNames(SignalName.values(), SignalName::wireName),
                            nestedEnum(schema, "signal", "signal"), "the signal name enum matches the schema"),
                    () -> assertEquals(wireNames(SignalAction.values(), SignalAction::wireName),
                            nestedEnum(schema, "signal", "action"),
                            "the signal action enum matches the schema"));
        }

        @Test
        @DisplayName("an agent_started signal entry is valid against the schema")
        void agentStarted() {
            var validator = validator(SCHEMA);
            var entry = ActivityEntry.builder()
                    .seq(1)
                    .attempt(1)
                    .source(Source.SERVER)
                    .kind(ActivityEntry.Kind.SIGNAL)
                    .signal(new ActivityEntry.Signal(SignalName.AGENT_STARTED, SignalAction.RESTART))
                    .at(QueueFixtures.AT)
                    .build();

            assertValid(validator, ActivityEntryCodec.write(entry));
        }

        @Test
        @DisplayName("a tool call is valid with a call id and without one, and the id's bound is the schema's")
        void callId() {
            var validator = validator(SCHEMA);
            var entry = ActivityEntry.builder().seq(1).attempt(1).source(Source.HARNESS)
                    .kind(ActivityEntry.Kind.TOOL_CALL)
                    .tool(new ActivityEntry.Tool(Generators.letterStrings(1, 32).next(), null))
                    .at(QueueFixtures.AT).build();

            assertAll(
                    () -> assertValid(validator, ActivityEntryCodec.write(entry)),
                    () -> assertValid(validator, ActivityEntryCodec.write(
                            entry.withCallId(Generators.letterStrings(1, 32).next()))),
                    () -> assertEquals(ActivityEntry.CALL_ID_BOUND, ((Number) SchemaResource.object(
                            member(schema(SCHEMA), "call_id")).get("maxLength")).intValue(),
                            "the call id ceiling is the record's"));
        }

        @Test
        @DisplayName("a destination with a line break is refused by the schema")
        void egressLineBreakRefused() {
            var validator = validator(SCHEMA);
            var document = """
                    {"format_version":1,"seq":1,"attempt":1,"source":"server","kind":"egress","text":null,\
                    "truncated":false,"tool":null,"result":null,"path":null,"stop_reason":null,"usage":null,\
                    "link":null,"question_id":null,"signal":null,"egress":{"destination":"host:4\\n43"},\
                    "end":null,"unmapped_lines":null,"at":"2026-01-02T03:04:05Z"}""";

            assertFalse(SchemaValidation.validate(validator, document).isEmpty(),
                    "the schema refuses a destination with a line break");
        }

        @Test
        @DisplayName("the egress destination bounds are the schema's")
        void egressBounds() {
            var egress = member(schema(SCHEMA), "egress");
            var destination = SchemaResource.object(egress.get("properties")).get("destination");

            assertAll("the destination bounds are the schema's",
                    () -> assertEquals(ActivityEntry.Egress.MIN_DESTINATION,
                            ((Number) SchemaResource.object(destination).get("minLength")).intValue(),
                            "the destination floor is the schema's"),
                    () -> assertEquals(ActivityEntry.Egress.MAX_DESTINATION,
                            ((Number) SchemaResource.object(destination).get("maxLength")).intValue(),
                            "the destination ceiling is the schema's"));
        }

        @Test
        @DisplayName("a model_differs entry is valid against the schema and names the schema's bounds")
        void modelDiffers() {
            var validator = validator(SCHEMA);
            var launch = "launch-" + Generators.letterStrings(1, 32).next();
            var served = "served-" + Generators.letterStrings(1, 32).next();
            var entry = ActivityEntry.builder()
                    .seq(1)
                    .attempt(1)
                    .source(Source.SERVER)
                    .kind(ActivityEntry.Kind.MODEL_DIFFERS)
                    .launchModel(launch)
                    .servedModel(served)
                    .at(QueueFixtures.AT)
                    .build();
            var schema = schema(SCHEMA);

            assertAll(
                    () -> assertValid(validator, ActivityEntryCodec.write(entry)),
                    () -> assertEquals(ActivityEntry.MODEL_BOUND, ((Number) SchemaResource.object(
                            member(schema, "launch_model")).get("maxLength")).intValue(),
                            "the launch model ceiling is the record's"),
                    () -> assertEquals(ActivityEntry.MODEL_BOUND, ((Number) SchemaResource.object(
                            member(schema, "served_model")).get("maxLength")).intValue(),
                            "the served model ceiling is the record's"));
        }

        @Test
        @DisplayName("an egress entry is valid against the schema")
        void egress() {
            var validator = validator(SCHEMA);
            var entry = ActivityEntry.builder()
                    .seq(1)
                    .attempt(1)
                    .source(Source.SERVER)
                    .kind(ActivityEntry.Kind.EGRESS)
                    .egress(new ActivityEntry.Egress("example.test:443"))
                    .at(QueueFixtures.AT)
                    .build();

            assertValid(validator, ActivityEntryCodec.write(entry));
        }
    }
}
