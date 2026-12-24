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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.JsonGenerator;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.StoreRefusal.Outcome;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The re-planning members of a plan's status document (PM-WF-17): the pending trigger, the re-planning records and
 * the follow-up records are read strictly, so a value outside their schemas is refused with its member named, and a
 * document of a newer format is refused before any of them is read.
 */
// The contract of this class is the wire form of the three members: the documents below are golden documents of the
// schemas replan-record.schema.json and follow-up-record.schema.json, and the details are the reader's refusals.
@EnableGeneratorController
@DisplayName("Re-planning members of the status document")
class ReplanRecordTest {

    /** The trigger of a trial merge that conflicted in twelve files (golden document). */
    static final String TRIGGER = "{\"kind\":\"merge_conflict\",\"evidence_key\":\"" + "a".repeat(40) + ".."
            + "b".repeat(40) + "\",\"checkpoint\":\"finalize.merge-sync\",\"phase\":\"phase-6-finalize\","
            + "\"base_sha\":\"" + "a".repeat(40) + "\",\"head_sha\":\"" + "b".repeat(40) + "\","
            + "\"measurement\":{\"conflicted_files\":12,\"conflict_min_files\":10},\"evidence_uri\":null,"
            + "\"raised_at\":\"2026-10-12T10:02:00Z\"}";

    /** The record of a re-planning the task decided (golden document). */
    static final String TASK_RECORD = "{\"replan_id\":\"RP-1\",\"trigger\":" + TRIGGER + ",\"decided_by\":\"task\","
            + "\"chat\":null,\"queue_task_id\":\"qt-0123456789abcdef\",\"fallback_reason\":null,"
            + "\"action\":\"defer_to_follow_up_plan\",\"reentry\":null,\"rationale\":\"the base moved the module\","
            + "\"deliverables\":[{\"deliverable_id\":\"D1\",\"change\":\"kept\"},"
            + "{\"deliverable_id\":\"D2\",\"change\":\"deferred\"}],\"new_task_ids\":[\"TASK-007\"],"
            + "\"follow_up_ids\":[\"FU-1\"],\"prerequisite\":null,\"split_ref\":null,\"instance_version\":4,"
            + "\"outcome\":\"reentered\",\"recorded_at\":\"2026-10-12T10:03:00Z\"}";

    /** The chat of a revision the operator accepted, with the chat and the turn of the proposal (golden document). */
    static final String CHAT = "{\"queue_task_id\":\"qt-0123456789abcdef\",\"channel\":\"web\","
            + "\"device_id\":\"dev-0123456789ab\",\"chat_id\":\"chat-0123456789abcdef\",\"turn_id\":\"t-0001\"}";

    /** The record of a revision the operator accepted in a chat (golden document). */
    static final String OPERATOR_RECORD = TASK_RECORD.replace("\"trigger\":" + TRIGGER + ",\"decided_by\":\"task\","
            + "\"chat\":null,\"queue_task_id\":\"qt-0123456789abcdef\"", "\"trigger\":null,\"decided_by\":\"operator\","
            + "\"chat\":" + CHAT + ",\"queue_task_id\":null");

    private static String operatorChat(String chat) {
        return document(OPERATOR_MEMBERS.replace(CHAT, chat));
    }

    /** The follow-up plan that record moved a deliverable to (golden document). */
    static final String FOLLOW_UP = "{\"follow_up_id\":\"FU-1\",\"replan_id\":\"RP-1\",\"kind\":\"deferred\","
            + "\"title\":\"The moved module\",\"scope\":\"Deliver the module the base moved.\","
            + "\"deliverables\":[{\"deliverable_id\":\"D2\",\"title\":\"The module\"}],\"split_ref\":null,"
            + "\"epic_row\":null,\"recorded_at\":\"2026-10-12T10:03:00Z\"}";

    /** The members of a plan the operator revised in a chat: no pending trigger and the operator's record. */
    static final String OPERATOR_MEMBERS = "\"replans\":[" + OPERATOR_RECORD + "],\"follow_ups\":[" + FOLLOW_UP + "]";

    /** The three members as they follow {@code waiver_requests} in a plan's status document. */
    static final String MEMBERS = "\"replan_pending\":" + TRIGGER + ",\"replans\":[" + TASK_RECORD
            + "],\"follow_ups\":[" + FOLLOW_UP + "]";

    /** @return the canonical plan document of the codec test with the re-planning members in schema order */
    static String document(String members) {
        return WorkflowStatusCodecTest.DOCUMENT.replace("\"waiver_requests\":[],",
                "\"waiver_requests\":[]," + members + ",");
    }

    static WorkflowStatus read(String document) {
        return WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, document.getBytes(StandardCharsets.UTF_8));
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("a trigger kind outside the closed set",
                        document(MEMBERS.replace("\"kind\":\"merge_conflict\"", "\"kind\":\"base_advanced\"")),
                        "'kind'"),
                Arguments.of("a trigger without its evidence key",
                        document(MEMBERS.replace("\"evidence_key\":\"" + "a".repeat(40) + ".." + "b".repeat(40)
                                + "\",", "")),
                        "evidence_key"),
                Arguments.of("a member the trigger does not declare",
                        document(MEMBERS.replace("\"evidence_uri\":null,", "\"evidence_uri\":null,\"lane\":1,")),
                        "lane"),
                Arguments.of("a decider outside the closed set",
                        document(MEMBERS.replace("\"decided_by\":\"task\"", "\"decided_by\":\"model\"")),
                        "'decided_by'"),
                Arguments.of("an action outside the closed set",
                        document(MEMBERS.replace("\"action\":\"defer_to_follow_up_plan\"", "\"action\":\"retry\"")),
                        "'action'"),
                Arguments.of("a re-planning id outside its grammar",
                        document(MEMBERS.replace("\"replan_id\":\"RP-1\",\"trigger\"",
                                "\"replan_id\":\"R-1\",\"trigger\"")),
                        "replan_id"),
                Arguments.of("a deliverable change outside the closed set",
                        document(MEMBERS.replace("\"change\":\"deferred\"", "\"change\":\"moved\"")),
                        "'change'"),
                Arguments.of("a follow-up kind outside the closed set",
                        document(MEMBERS.replace("\"kind\":\"deferred\"", "\"kind\":\"later\"")),
                        "'kind'"),
                Arguments.of("a follow-up without its scope text",
                        document(MEMBERS.replace("\"scope\":\"Deliver the module the base moved.\",", "")),
                        "scope"),
                Arguments.of("an instance version beyond the range of an int",
                        document(MEMBERS.replace("\"instance_version\":4", "\"instance_version\":2147483648")),
                        "instance_version"),
                Arguments.of("a chat without its chat id",
                        operatorChat(CHAT.replace(",\"chat_id\":\"chat-0123456789abcdef\"", "")), "chat_id"),
                Arguments.of("a chat without its turn id",
                        operatorChat(CHAT.replace(",\"turn_id\":\"t-0001\"", "")), "turn_id"),
                Arguments.of("a chat id outside its grammar",
                        operatorChat(CHAT.replace("chat-0123456789abcdef", "chat-1")), "chat_id"),
                Arguments.of("a turn id outside its grammar",
                        operatorChat(CHAT.replace("t-0001", "turn-1")), "turn_id"),
                Arguments.of("a chat id that is a boolean",
                        operatorChat(CHAT.replace("\"chat-0123456789abcdef\"", "true")), "chat_id"),
                Arguments.of("a turn id that is null",
                        operatorChat(CHAT.replace("\"t-0001\"", "null")), "turn_id"),
                Arguments.of("a member the chat does not declare",
                        operatorChat(CHAT.replace("}", ",\"kind\":\"chat\"}")), "kind"),
                Arguments.of("a chat that is a boolean", operatorChat("true"), "chat"),
                Arguments.of("a record of the task without its trigger",
                        document(MEMBERS.replace("\"trigger\":" + TRIGGER + ",\"decided_by\"",
                                "\"trigger\":null,\"decided_by\"")),
                        "trigger"));
    }

    @Nested
    @DisplayName("read strictly")
    class ReadStrictly {

        @Test
        @DisplayName("matched control: the document with the three members in their schema form is read")
        void controlIsRead() {
            assertDoesNotThrow(() -> read(document(MEMBERS)), "the canonical members should be read");
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.store.ReplanRecordTest#refusals")
        @DisplayName("a value outside the schema of a re-planning member is refused, naming the file and the member")
        void refusedAsUnreadable(String name, String document, String detail) {
            var refusal = assertThrows(StoreRefusal.class, () -> read(document),
                    "the document should be refused by the reader");

            assertAll(
                    () -> assertEquals(Outcome.UNREADABLE, refusal.outcome(), "the refusal should be unreadable"),
                    () -> assertEquals(WorkflowStatusCodecTest.FILE, refusal.file(),
                            "the refusal should name the file read"),
                    () -> assertTrue(refusal.getMessage().contains(detail),
                            "the refusal should name the refused member"));
        }

        @Test
        @DisplayName("a stored null of the two lists reads as the empty list, as an absent member does")
        void nullListsReadEmpty() {
            var status = read(document("\"replans\":null,\"follow_ups\":null"));

            assertAll(
                    () -> assertTrue(status.replans().isEmpty(), "a null replans member reads empty"),
                    () -> assertTrue(status.followUps().isEmpty(), "a null follow_ups member reads empty"));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"{not-json}", "{\"a\":1},\"x\":{}", "[1]"})
        @DisplayName("a measurement that is not exactly one JSON object is refused at construction")
        void measurementIsOneJsonObject(String measurement) {
            var builder = CoreGenerators.replanTriggers().next().toBuilder().measurement(measurement);

            assertThrows(IllegalArgumentException.class, builder::build,
                    "a measurement that is no JSON object is refused");
        }

        @Test
        @DisplayName("a status document of a newer format is refused before a re-planning member is read")
        void newerFormatRefused() {
            var newer = document(MEMBERS.replace("\"kind\":\"merge_conflict\"", "\"kind\":\"base_advanced\""))
                    .replace("\"format_version\":1", "\"format_version\":2");

            var refusal = assertThrows(StoreRefusal.class, () -> read(newer),
                    "a newer document should be refused");

            assertEquals(Outcome.FORMAT_NEWER, refusal.outcome(), "the newer format should be reported");
        }
    }

    @Nested
    @DisplayName("typed members")
    class TypedMembers {

        @Test
        @DisplayName("the three members are read as typed values and written back byte for byte in schema order")
        void roundTripsByteForByte() {
            var document = document(MEMBERS);

            var status = read(document);

            assertAll(
                    () -> assertEquals(ReplanTrigger.Kind.MERGE_CONFLICT,
                            status.pendingReplan().orElseThrow().kind(), "the pending trigger should be typed"),
                    () -> assertEquals(ReplanRecord.Action.DEFER_TO_FOLLOW_UP_PLAN,
                            status.replan("RP-1").orElseThrow().action(), "the record's action should be typed"),
                    () -> assertEquals(FollowUpRecord.Kind.DEFERRED, status.followUps().getFirst().kind(),
                            "the follow-up's kind should be typed"),
                    () -> assertEquals(List.of(), List.copyOf(status.retained().keySet()).stream()
                                    .filter(member -> member.startsWith("replan") || "follow_ups".equals(member)).toList(),
                            "no re-planning member stays retained"),
                    () -> assertEquals(document, written(status), "the document should round-trip"));
        }

        @Test
        @DisplayName("a plan never re-planned writes none of the three members, and a stored null or [] reads as none")
        void absentWhenEmpty() {
            var stored = document("\"replan_pending\":null,\"replans\":[],\"follow_ups\":[]");

            var status = read(stored);

            assertAll(
                    () -> assertTrue(status.pendingReplan().isEmpty(), "a stored null reads as no trigger"),
                    () -> assertEquals(List.of(), status.replans(), "a stored empty list reads as no record"),
                    () -> assertEquals(WorkflowStatusCodecTest.DOCUMENT, written(status),
                            "the empty members should not be written"));
        }

        @ParameterizedTest(name = "decided by {0}")
        @EnumSource(ReplanRecord.DecidedBy.class)
        @DisplayName("a record of each decider is written in a form its schema accepts and read back equal")
        void recordPerDeciderMatchesSchema(ReplanRecord.DecidedBy decidedBy) {
            var replan = CoreGenerators.replanRecords().next(decidedBy);
            var schema = SchemaValidation.compile(SchemaResource.text(STORE + "replan-record.schema.json"));

            var status = read(WorkflowStatusCodecTest.DOCUMENT).withReplans(List.of(replan));
            var written = json(generator -> ReplanCodec.writeRecord(generator, replan));

            assertAll(
                    () -> assertEquals(List.of(), SchemaValidation.validate(schema, written),
                            "the written record should match its schema"),
                    () -> assertEquals(List.of(replan), read(written(status)).replans(),
                            "the record should be read back equal"));
        }

        @Test
        @DisplayName("a follow-up record is written in a form its schema accepts and read back equal")
        void followUpMatchesSchema() {
            var followUp = CoreGenerators.followUpRecords().next();
            var schema = SchemaValidation.compile(SchemaResource.text(STORE + "follow-up-record.schema.json"));

            var status = read(WorkflowStatusCodecTest.DOCUMENT).withFollowUps(List.of(followUp));
            var written = json(generator -> ReplanCodec.writeFollowUp(generator, followUp));

            assertAll(
                    () -> assertEquals(List.of(), SchemaValidation.validate(schema, written),
                            "the written follow-up should match its schema"),
                    () -> assertEquals(List.of(followUp), read(written(status)).followUps(),
                            "the follow-up should be read back equal"));
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(ReplanTrigger.Kind.class)
        @DisplayName("a pending trigger of each kind is written in the form the schema's trigger accepts")
        void triggerPerKindMatchesSchema(ReplanTrigger.Kind kind) {
            var trigger = CoreGenerators.replanTriggers().next(kind);
            var replan = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.FALLBACK).toBuilder()
                    .trigger(trigger).build();
            var schema = SchemaValidation.compile(SchemaResource.text(STORE + "replan-record.schema.json"));

            var status = read(WorkflowStatusCodecTest.DOCUMENT).withReplanPending(trigger)
                    .withReplans(List.of(replan));

            assertAll(
                    () -> assertEquals(List.of(),
                            SchemaValidation.validate(schema,
                                    json(generator -> ReplanCodec.writeRecord(generator, replan))),
                            "the trigger inside its record should match"),
                    () -> assertEquals(trigger, read(written(status)).pendingReplan().orElseThrow(),
                            "the pending trigger should be read back equal"));
        }
    }

    @Nested
    @DisplayName("invariants of the status")
    class Invariants {

        @Test
        @DisplayName("the re-planning members are refused outside a plan scope, in the record and in a document")
        void planScopeOnly() {
            var workspace = read(WorkflowStatusCodecTest.WORKSPACE);
            var trigger = CoreGenerators.replanTriggers().next();
            var document = WorkflowStatusCodecTest.WORKSPACE.replace("\"active_jobs\":{}",
                    "\"replan_pending\":" + TRIGGER + ",\"active_jobs\":{}");

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> workspace.withReplanPending(trigger),
                            "a workspace should hold no pending trigger"),
                    () -> assertThrows(StoreRefusal.class, () -> read(document),
                            "a workspace document with a trigger is refused"));
        }

        @Test
        @DisplayName("a re-planning id and a follow-up id are each held once")
        void idsOnce() {
            var plan = read(WorkflowStatusCodecTest.DOCUMENT);
            var replan = CoreGenerators.replanRecords().next();
            var followUp = CoreGenerators.followUpRecords().next();
            var replansTwice = List.of(replan, replan);
            var followUpsTwice = List.of(followUp, followUp);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> plan.withReplans(replansTwice), "a re-planning id twice is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> plan.withFollowUps(followUpsTwice),
                            "a follow-up id twice should be refused"));
        }

        @Test
        @DisplayName("a judged kind and key is found again, another key of the kind and another kind are not")
        void judgedByKindAndKey() {
            var replan = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.FALLBACK);
            var judged = replan.judgedTrigger().orElseThrow();
            var plan = read(WorkflowStatusCodecTest.DOCUMENT).withReplans(List.of(replan));
            var otherKind = judged.kind() == ReplanTrigger.Kind.CEILING ? ReplanTrigger.Kind.INFEASIBLE
                    : ReplanTrigger.Kind.CEILING;

            assertAll(
                    () -> assertTrue(plan.replanJudged(judged.kind(), judged.evidenceKey()),
                            "the judged situation should be found"),
                    () -> assertFalse(plan.replanJudged(judged.kind(), judged.evidenceKey() + "x"),
                            "another key of the kind is not judged"),
                    () -> assertFalse(plan.replanJudged(otherKind, judged.evidenceKey()),
                            "the key under another kind is not judged"));
        }

        @Test
        @DisplayName("the budget is charged by a task's decision and by a task that ran, never by the operator")
        void chargedRecords() {
            var task = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.TASK).toBuilder()
                    .replanId("RP-1").build();
            var fallback = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.FALLBACK).toBuilder()
                    .replanId("RP-2").build();
            var lostTask = fallback.toBuilder().replanId("RP-3").queueTaskId(task.queueTaskId()).build();
            var operator = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.OPERATOR).toBuilder()
                    .replanId("RP-4").build();

            var plan = read(WorkflowStatusCodecTest.DOCUMENT)
                    .withReplans(List.of(task, fallback, lostTask, operator));

            assertEquals(2, plan.chargedReplans(), "the task and the lost task are charged");
        }

        @Test
        @DisplayName("an operator's record round-trips the chat and the turn of the accepted proposal")
        void chatRoundTripsItsChatAndTurn() {
            var status = read(document(OPERATOR_MEMBERS));
            var chat = status.replan("RP-1").orElseThrow().chat();

            assertAll(
                    () -> assertEquals(ChatOrigin.of("chat-0123456789abcdef", "t-0001"),
                            new ChatOrigin(chat.chatId(), chat.turnId()), "the chat names the chat and the turn"),
                    () -> assertEquals("qt-0123456789abcdef", chat.queueTaskId(), "the chat names its task"),
                    () -> assertEquals(document(OPERATOR_MEMBERS), written(status),
                            "the operator's record should round-trip"));
        }

        @Test
        @DisplayName("the chat's members are the schema's in order, and the schema requires every one")
        void chatMembersAreTheSchemas() {
            var chat = SchemaParity.member(SchemaParity.load(STORE + "replan-record.schema.json"), "chat");
            var schema = SchemaValidation.compile(SchemaResource.text(STORE + "replan-record.schema.json"));

            assertAll(
                    () -> assertEquals(ReplanCodec.CHAT_MEMBERS, SchemaParity.properties(chat),
                            "the chat members are the file's in order"),
                    () -> assertEquals(ReplanCodec.CHAT_MEMBERS, SchemaParity.required(chat),
                            "every chat member is required"),
                    () -> assertEquals(List.of(), SchemaValidation.validate(schema, OPERATOR_RECORD),
                            "the operator's record matches its schema"),
                    () -> assertFalse(SchemaValidation.validate(schema,
                                    OPERATOR_RECORD.replace(",\"turn_id\":\"t-0001\"", "")).isEmpty(),
                            "a chat without a turn violates the schema"),
                    () -> assertFalse(SchemaValidation.validate(schema,
                                    OPERATOR_RECORD.replace("\"chat-0123456789abcdef\"", "true")).isEmpty(),
                            "a boolean chat id violates the schema"));
        }

        @Test
        @DisplayName("a record of the operator carries its chat and no trigger, every other record its trigger")
        void formPerDecider() {
            var operator = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.OPERATOR);
            var task = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.TASK);
            var operatorWithTrigger = operator.toBuilder().trigger(task.trigger());
            var operatorWithoutChat = operator.toBuilder().chat(null);
            var taskWithoutTrigger = task.toBuilder().trigger(null);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, operatorWithTrigger::build,
                            "an operator record with a trigger is refused"),
                    () -> assertThrows(IllegalArgumentException.class, operatorWithoutChat::build,
                            "an operator record without chat is refused"),
                    () -> assertThrows(IllegalArgumentException.class, taskWithoutTrigger::build,
                            "a task record without trigger is refused"));
        }
    }

    private static final String STORE = "de/planmarshall/core/store/";

    static String written(WorkflowStatus status) {
        return new String(WorkflowStatusCodec.write(status), StandardCharsets.UTF_8);
    }

    /** Writes one record of a re-planning member as a document of its own. */
    @FunctionalInterface
    interface RecordWriter {

        void write(JsonGenerator generator) throws IOException;
    }

    static String json(RecordWriter writer) {
        var out = new StringWriter();
        try (var generator = StrictJson.factory().createGenerator(out)) {
            writer.write(generator);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toString();
    }
}
