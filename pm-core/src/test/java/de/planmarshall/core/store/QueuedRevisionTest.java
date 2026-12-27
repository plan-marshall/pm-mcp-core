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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.QueuedRevision.Applies;
import de.planmarshall.core.store.QueuedRevision.Subject;
import de.planmarshall.core.store.QueuedRevision.SubjectKind;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The queued revision of a plan and the two status members of the chat on a plan (PM-WF-24, PM-WF-17): the record's
 * closed values, the member {@code queued_revision} of the status document with its round trip and its refusals, the
 * member {@code outline_gate_passed} that is set by the place and never taken back, and the infeasible tasks a
 * re-planning has answered. The member names, the message keys and the phase and state ids are the contract of
 * {@code status.schema.json} and of the State Catalogue.
 */
@EnableGeneratorController
@DisplayName("The queued revision and the passed outline gate of the status document")
class QueuedRevisionTest {

    private static final Path FILE = Path.of("status.json");

    private static final String AFTER_TASK = "{\"chat_id\":\"chat-1\",\"turn_id\":\"turn-4\","
            + "\"subject\":{\"kind\":\"decision\",\"id\":\"D-0007\"},"
            + "\"applies\":{\"key\":\"chat.applies.after_task\",\"args\":{\"task_id\":\"TASK-002\"}}}";

    private static final String ON_START = "{\"chat_id\":\"chat-1\",\"turn_id\":\"turn-4\","
            + "\"subject\":{\"kind\":\"plan\",\"id\":\"queue-plan\"},"
            + "\"applies\":{\"key\":\"chat.applies.on_start\",\"args\":{}}}";

    /** The canonical form of a plan status in the authoring state of the deep lane, with the members under test. */
    private static String document(String state, String members) {
        return "{\"format_version\":1,\"scope_type\":\"plan\",\"scope_id\":\"queue-plan\","
                + "\"created_at\":\"2026-12-22T09:00:00Z\",\"phase_entered_at\":\"2026-12-22T10:00:00Z\","
                + "\"pause\":null,"
                + "\"phase\":\"phase-3-outline\",\"terminal_reason\":null,\"instance_version\":null,"
                + "\"setup_aspect\":null,\"state\":\"" + state + "\",\"call_stack\":[],\"slots\":{},"
                + "\"loop_back_iteration\":0,\"retry_counters\":{},\"commit_attempt_caps\":null,"
                + "\"outline_loop_backs\":0,\"outline_review_revisions\":0," + members
                + "\"policy_counters\":{},\"waiver_requests\":[],"
                + "\"active_jobs\":{},\"active_job\":null,\"active_tasks\":{},\"pending_condition\":null,"
                + "\"updated_at\":\"2026-12-22T10:04:00Z\"}";
    }

    private static String queuedDocument(String queued) {
        return document("outline.deep", "").replace("\"active_jobs\":{}",
                "\"queued_revision\":" + queued + ",\"active_jobs\":{}");
    }

    private static WorkflowStatus read(String fixture) {
        return WorkflowStatusCodec.read(FILE, fixture.getBytes(UTF_8));
    }

    private static String written(WorkflowStatus status) {
        return new String(WorkflowStatusCodec.write(status), UTF_8);
    }

    @Nested
    @DisplayName("the record")
    class Record {

        @Test
        @DisplayName("names its chat and turn, and no other")
        void namesItsChatAndTurn() {
            var chat = Generators.letterStrings(4, 12).next();
            var turn = Generators.letterStrings(4, 12).next();
            var queued = new QueuedRevision(chat, turn, new Subject(SubjectKind.PLAN, "queue-plan"),
                    Applies.onStart());

            assertAll(
                    () -> assertTrue(queued.names(chat, turn), "the record names its own chat and turn"),
                    () -> assertFalse(queued.names(chat, turn + "x"), "another turn is not the record's"),
                    () -> assertFalse(queued.names(chat + "x", turn), "another chat is not the record's"));
        }

        @Test
        @DisplayName("the builder builds the constructor's value")
        void builderBuildsTheRecord() {
            var subject = new Subject(SubjectKind.DECISION, "D-0001");
            var applies = Applies.afterTask("TASK-001");
            var chat = Generators.letterStrings(4, 12).next();
            var turn = Generators.letterStrings(4, 12).next();

            var built = QueuedRevision.builder().chatId(chat).turnId(turn).subject(subject).applies(applies).build();

            assertEquals(new QueuedRevision(chat, turn, subject, applies), built, "the builder builds the record");
        }

        @Test
        @DisplayName("refuses a blank id, an unknown key and a task named for the wrong key")
        void refusesValuesOutsideTheSchema() {
            var subject = new Subject(SubjectKind.PLAN, "queue-plan");
            var applies = Applies.onStart();

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new QueuedRevision(" ", "turn-1", subject, applies), "a blank chat id is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new QueuedRevision("chat-1", "", subject, applies), "a blank turn id is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Subject(SubjectKind.PLAN, " "),
                            "a blank subject id is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Applies("chat.applies.later", null), "an unknown key is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Applies(QueuedRevision.AFTER_TASK, null), "after_task names its task"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Applies(QueuedRevision.ON_START, "TASK-001"), "on_start names no task"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new Applies(QueuedRevision.AFTER_TASK, "task-1"), "the task id has its grammar"));
        }
    }

    @Nested
    @DisplayName("the member queued_revision")
    class Member {

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.store.QueuedRevisionTest#queuedForms")
        @DisplayName("round-trips byte for byte in both forms of the point it applies at")
        void roundTrips(String caseName, String queued, String key) {
            var status = read(queuedDocument(queued));

            var stored = written(status);

            assertAll(
                    () -> assertEquals(key, status.queued().orElseThrow().applies().key(),
                            "the key of the point is read"),
                    () -> assertTrue(stored.contains("\"queued_revision\":" + queued),
                            "the member is written as it was read"),
                    () -> assertEquals(status, read(stored), "the written document reads the same status"),
                    () -> assertEquals(stored, written(read(stored)), "the written document keeps its bytes"));
        }

        @Test
        @DisplayName("is absent while no revision waits, and a stored null reads as none")
        void absentWhileNoneWaits() {
            var none = read(document("outline.deep", ""));
            var storedNull = read(queuedDocument("null"));

            assertAll(
                    () -> assertTrue(none.queued().isEmpty(), "an absent member reads as no queued revision"),
                    () -> assertTrue(storedNull.queued().isEmpty(), "a stored null reads as no queued revision"),
                    () -> assertFalse(written(none).contains("queued_revision"), "no member is written for none"),
                    () -> assertFalse(written(read(queuedDocument(AFTER_TASK)).withQueuedRevision(null))
                            .contains("queued_revision"), "a cleared revision leaves no member"),
                    () -> assertFalse(written(read(queuedDocument(AFTER_TASK))).contains("chat_open"),
                            "chat_open is derived and never stored"));
        }

        @Test
        @DisplayName("status.schema.json accepts what the codec writes and binds the arguments to the key")
        void schemaBindsTheArgumentsToTheKey() {
            var schema = SchemaValidation.compile(SchemaResource.text("de/planmarshall/core/store/status.schema.json"));
            var afterTask = written(read(queuedDocument(AFTER_TASK)));
            var onStart = written(read(queuedDocument(ON_START)));
            var taskMissing = afterTask.replace("{\"task_id\":\"TASK-002\"}", "{}");
            var taskSurplus = onStart.replace("\"args\":{}", "\"args\":{\"task_id\":\"TASK-002\"}");

            assertAll(
                    () -> assertEquals(List.of(), SchemaValidation.validate(schema, afterTask),
                            "the after_task form matches the schema"),
                    () -> assertEquals(List.of(), SchemaValidation.validate(schema, onStart),
                            "the on_start form matches the schema"),
                    () -> assertNotEquals(afterTask, taskMissing, "the fixture without a task differs"),
                    () -> assertFalse(SchemaValidation.validate(schema, taskMissing).isEmpty(),
                            "after_task without its task is refused"),
                    () -> assertNotEquals(onStart, taskSurplus, "the fixture with a task differs"),
                    () -> assertFalse(SchemaValidation.validate(schema, taskSurplus).isEmpty(),
                            "on_start with a task is refused"));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("de.planmarshall.core.store.QueuedRevisionTest#refusals")
        @DisplayName("a queued revision outside the schema is refused")
        void refusals(String caseName, String queued) {
            var fixture = queuedDocument(queued);

            assertThrows(StoreRefusal.class, () -> read(fixture), "the member outside the schema is refused");
        }

        @Test
        @DisplayName("is the plan's: another scope refuses it")
        void planScopeOnly() {
            var workspace = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder();
            var queued = read(queuedDocument(ON_START)).queuedRevision();
            var queueing = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                    .queuedRevision(queued);

            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, queueing::build,
                            "a workspace queues no revision"),
                    () -> assertFalse(workspace.queuedRevision(null).outlineGatePassed(true).build()
                            .outlineGatePassed(), "a workspace has no outline gate to pass"));
        }
    }

    static Stream<Arguments> queuedForms() {
        return Stream.of(Arguments.of("after the task that runs", AFTER_TASK, "chat.applies.after_task"),
                Arguments.of("on the start of a paused plan", ON_START, "chat.applies.on_start"));
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of("an unknown subject kind", AFTER_TASK.replace("\"decision\"", "\"epic\"")),
                Arguments.of("an unknown key", AFTER_TASK.replace("chat.applies.after_task", "chat.applies.now")),
                Arguments.of("a missing turn", AFTER_TASK.replace("\"turn_id\":\"turn-4\",", "")),
                Arguments.of("a stored chat_open", AFTER_TASK.replace("{\"chat_id\"", "{\"chat_open\":true,\"chat_id\"")),
                Arguments.of("an undeclared subject member",
                        AFTER_TASK.replace("\"id\":\"D-0007\"", "\"id\":\"D-0007\",\"title\":\"x\"")),
                Arguments.of("a missing subject id", AFTER_TASK.replace(",\"id\":\"D-0007\"", "")),
                Arguments.of("an undeclared argument", ON_START.replace("\"args\":{}", "\"args\":{\"phase\":\"x\"}")),
                Arguments.of("a task for on_start", ON_START.replace("\"args\":{}", "\"args\":{\"task_id\":\"TASK-001\"}")),
                Arguments.of("an undeclared applies member",
                        ON_START.replace("\"args\":{}", "\"args\":{},\"at\":\"x\"")),
                Arguments.of("missing arguments", ON_START.replace(",\"args\":{}", "")),
                Arguments.of("no object", "\"chat-1\""));
    }

    @Nested
    @DisplayName("the member outline_gate_passed")
    class OutlineGate {

        @Test
        @DisplayName("is set by a place behind the gate and kept when the plan returns to its authoring state")
        void keptAfterTheReturnToAuthoring() {
            var review = read(document("outline.review", ""));

            var returned = review.toBuilder().state("outline.deep").build();
            var stored = written(returned);

            assertAll(
                    () -> assertTrue(review.outlineGatePassed(), "the review is behind the gate"),
                    () -> assertTrue(returned.outlineGatePassed(), "the returned plan still says so"),
                    () -> assertFalse(returned.reachedBehindOutlineGate(), "its place alone does not say it"),
                    () -> assertTrue(stored.contains("\"outline_gate_passed\":true"), "the member is written"),
                    () -> assertTrue(read(stored).outlineGatePassed(), "the member is read back"),
                    () -> assertEquals(stored, written(read(stored)), "the document round-trips"));
        }

        @Test
        @DisplayName("matched control: a deep plan that never reached the gate carries no member")
        void absentBeforeTheGate() {
            var authoring = read(document("outline.deep", ""));

            assertAll(
                    () -> assertFalse(authoring.outlineGatePassed(), "the gate is still ahead"),
                    () -> assertFalse(written(authoring).contains("outline_gate_passed"),
                            "no member is written before the gate"));
        }

        @Test
        @DisplayName("is omitted where the place says it already, so a stored document keeps its bytes")
        void omittedWhereThePlaceSaysIt() {
            var review = read(document("outline.review", ""));

            assertAll(
                    () -> assertTrue(review.outlineGatePassed(), "the review is behind the gate"),
                    () -> assertFalse(written(review).contains("outline_gate_passed"),
                            "the member is omitted where the place says it"),
                    () -> assertTrue(read(written(review)).outlineGatePassed(),
                            "the gate is derived again on read"));
        }

        @Test
        @DisplayName("a stored false is read and never takes a passed gate back")
        void storedFalse() {
            var beforeGate = read(document("outline.deep", "\"outline_gate_passed\":false,"));
            var behindGate = read(document("outline.review", "\"outline_gate_passed\":false,"));

            assertAll(
                    () -> assertFalse(beforeGate.outlineGatePassed(), "false before the gate stays false"),
                    () -> assertTrue(behindGate.outlineGatePassed(), "the place behind the gate sets it"));
        }
    }

    @Nested
    @DisplayName("the member post_run_only")
    class PostRunOnly {

        @Test
        @DisplayName("is written where it is true, read back, and kept through every later status")
        void writtenAndKept() {
            var handedBack = read(document("outline.deep", "")).toBuilder().postRunOnly(true).build();
            var stored = written(handedBack);
            var later = read(stored).toBuilder().state("outline.review").build();

            assertAll(
                    () -> assertTrue(stored.contains("\"post_run_only\":true"), "the member is written"),
                    () -> assertTrue(read(stored).postRunOnly(), "the member is read back"),
                    () -> assertTrue(later.postRunOnly(), "a later status still says it"),
                    () -> assertEquals(stored, written(read(stored)), "the document round-trips"));
        }

        @Test
        @DisplayName("matched control: a plan in its run carries no member, and a workspace never says it")
        void absentInTheRun() {
            var running = read(document("outline.deep", ""));
            var workspace = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                    .postRunOnly(true).build();

            assertAll(
                    () -> assertFalse(running.postRunOnly(), "a plan in its run is not post-run only"),
                    () -> assertFalse(written(running).contains("post_run_only"), "no member is written in the run"),
                    () -> assertFalse(read(document("outline.deep", "\"post_run_only\":false,")).postRunOnly(),
                            "a stored false is read as false"),
                    () -> assertFalse(workspace.postRunOnly(), "a workspace has no post-run band"));
        }
    }

    @Nested
    @DisplayName("the infeasible tasks a re-planning has answered")
    class AnsweredInfeasible {

        private static ReplanRecord judged(String evidenceKey, ReplanRecord.Outcome outcome) {
            var trigger = CoreGenerators.replanTriggers().next(ReplanTrigger.Kind.INFEASIBLE).toBuilder()
                    .evidenceKey(evidenceKey).build();
            return CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.TASK).toBuilder().trigger(trigger)
                    .outcome(outcome).build();
        }

        private static WorkflowStatus withReplans(ReplanRecord... replans) {
            var numbered = new ArrayList<ReplanRecord>();
            for (var replan : replans) {
                numbered.add(replan.toBuilder().replanId("RP-" + (numbered.size() + 1)).build());
            }
            return read(document("outline.deep", "")).toBuilder().phase("phase-5-execute").state("execute.step")
                    .replans(List.copyOf(numbered)).build();
        }

        @Test
        @DisplayName("are the tasks of every infeasible trigger that ended done or reentered")
        void answeredByDoneAndReentered() {
            var status = withReplans(judged("TASK-001,TASK-004", ReplanRecord.Outcome.REENTERED),
                    judged("TASK-007", ReplanRecord.Outcome.DONE));

            assertEquals(Set.of("TASK-001", "TASK-004", "TASK-007"), status.infeasibleAnswers().revised(),
                    "every task of both keys is answered");
        }

        @Test
        @DisplayName("matched control: a handed back re-planning and another trigger answer nothing")
        void otherExitsAnswerNothing() {
            var merge = CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.TASK).toBuilder()
                    .trigger(CoreGenerators.replanTriggers().next(ReplanTrigger.Kind.MERGE_CONFLICT))
                    .outcome(ReplanRecord.Outcome.REENTERED).build();
            var status = withReplans(judged("TASK-002", ReplanRecord.Outcome.HAND_BACK), merge,
                    CoreGenerators.replanRecords().next(ReplanRecord.DecidedBy.OPERATOR));

            assertEquals(InfeasibleAnswers.none(), status.infeasibleAnswers(), "no infeasible task is answered");
        }
    }
}
