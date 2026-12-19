/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.spi.JobStarter.JobKind;
import de.planmarshall.core.spi.JobStarter.StartRequest;
import de.planmarshall.core.spi.JobStarter.StartResult;
import de.planmarshall.core.spi.PendingEntryReader.EntryRead;
import de.planmarshall.core.spi.QuestionRecordReader.QuestionRead;
import de.planmarshall.core.spi.QuestionRecordReader.ReadRequest;
import de.planmarshall.core.spi.QueueTaskCreator.CreateRequest;
import de.planmarshall.core.spi.QueueTaskCreator.Created;
import de.planmarshall.core.store.EntryId;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The values of the engine ports (PM-IMPL-5, PM-ARCH-4): the identifier grammars of what a started job and a created
 * queue task return, and the tri-state reads of a question record and of a pending entry record. A question record that
 * cannot be read must stay distinguishable from an open one, otherwise a broken store would be taken for a question
 * still awaiting its answer and the state would rest forever; a pending entry record that cannot be read must stay
 * distinguishable from a live one, otherwise a broken store would be taken for a bootstrap that can be addressed.
 */
@EnableGeneratorController
// S5778 presumes a checked exception; the builder chains inside the assertions are the values under test.
@SuppressWarnings("java:S5778")
@DisplayName("Engine ports of the core SPI")
class EnginePortsTest {

    // static: an arbitrary 16-digit hex id, only embedded and compared with itself.
    private static final String JOB_ID_HEX = "%016x".formatted(Generators.longs().next());

    // static: an arbitrary scope id, only carried through the requests.
    private static final String SCOPE_ID = "p" + CoreGenerators.lowerCaseWords(3, 10).next();

    @Nested
    @DisplayName("JobStarter")
    class JobStarterTest {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"b-0123456789abcdef", "c-ffffffffffffffff", "g-0000000000000000",
                "p-a1b2c3d4e5f60789"})
        @DisplayName("a job_id of the four kinds the port starts is accepted")
        void acceptsJobIdOfStartableKind(String jobId) {
            var started = new StartResult.Started(jobId);

            assertEquals(jobId, started.jobId(), "started job_id is the one given");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"l-0123456789abcdef", "x-0123456789abcdef", "b-0123456789ABCDEF",
                "b-0123456789abcde", "b-0123456789abcdef0", "b0123456789abcdef", "qt-0123456789abcdef", ""})
        @DisplayName("a job_id outside ^[bcgp]-[0-9a-f]{16}$ is refused")
        void refusesJobIdOutsideGrammar(String jobId) {
            var thrown = assertThrows(IllegalArgumentException.class, () -> new StartResult.Started(jobId),
                    "job_id outside the grammar is refused");

            assertEquals("job_id does not match ^[bcgp]-[0-9a-f]{16}$: " + jobId, thrown.getMessage(),
                    "the refusal names the offending job_id");
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({"b, BUILD, build", "c, CI, ci", "g, GIT, git", "p, PROJECT_SCRIPT, project_script"})
        @DisplayName("the prefix of the job_id names the kind of the started job")
        void prefixNamesKind(char prefix, JobKind expected, String wireName) {
            var started = new StartResult.Started(prefix + "-" + JOB_ID_HEX);

            assertAll(
                    () -> assertEquals(expected, started.kind(), "kind derives from the job_id prefix"),
                    () -> assertEquals(prefix, expected.prefix(), "kind reports its job_id prefix"),
                    () -> assertEquals(wireName, expected.wireName(),
                            "wireName is the lowercase form of the kind"));
        }

        @Test
        @DisplayName("the kinds are the four the port starts, worker jobs excluded")
        void kindsAreTheFourStartable() {
            var names = Arrays.stream(JobKind.values()).map(JobKind::wireName).toList();

            assertEquals(List.of("build", "ci", "git", "project_script"), names,
                    "the four startable kinds in wire order");
        }

        @Test
        @DisplayName("a prefix that names no kind of the port is refused")
        void refusesUnknownPrefix() {
            assertThrows(IllegalArgumentException.class, () -> JobKind.ofPrefix('l'),
                    "prefix l names no startable kind");
        }

        @Test
        @DisplayName("a refusal is a value carrying its reason, a blank reason is refused")
        void refusalIsAValue() {
            var reason = Generators.letterStrings(5, 20).next();
            var starter = (JobStarter) request -> new StartResult.Refused(reason);

            var result = starter.start(StartRequest.builder().scopeId(SCOPE_ID).stateId("build.verify")
                    .primitiveId("build.run").build());

            assertAll(
                    () -> assertEquals(reason, assertInstanceOf(StartResult.Refused.class, result,
                                    "the starter answers a refused StartResult").reason(),
                            "the refused value carries the reason"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new StartResult.Refused(" "),
                            "a blank refusal reason is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new StartResult.Refused(null),
                            "a null refusal reason is refused"));
        }

        @Test
        @DisplayName("the request names the scope, state and primitive; blank identifiers are refused")
        void requestValidation() {
            var workspace = StartRequest.builder().stateId("setup.build").primitiveId("build.run").build();

            assertAll(
                    () -> assertNull(workspace.scopeId(), "a null scope is carried through the request"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StartRequest.builder().stateId("").primitiveId("build.run").build(),
                            "a blank state name is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StartRequest.builder().stateId("setup.build").primitiveId(" ").build(),
                            "a blank primitive name is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> StartRequest.builder().stateId(null).primitiveId("build.run").build(),
                            "a null state name is refused"));
        }

        @Test
        @DisplayName("the request carries its argument map, empty when unset, and refuses an explicit null map")
        void requestArguments() {
            var name = CoreGenerators.lowerCaseWords(1, 8).next();
            var value = CoreGenerators.lowerCaseWords(3, 20).next();
            var empty = StartRequest.builder().stateId("setup.build").primitiveId("build.run").build();
            var directNull = assertThrows(NullPointerException.class,
                    () -> new StartRequest(null, "setup.build", "build.run", null),
                    "the constructor refuses a null argument map");
            var builderNull = assertThrows(NullPointerException.class,
                    () -> StartRequest.builder().stateId("setup.build").primitiveId("build.run")
                            .arguments((Map<String, String>) null),
                    "the builder refuses a null argument map");

            assertAll(
                    () -> assertTrue(empty.arguments().isEmpty(), "an unset map is empty"),
                    () -> assertNotNull(directNull.getMessage(), "the constructor refusal carries a message"),
                    () -> assertNotNull(builderNull.getMessage(), "the builder refusal carries a message"),
                    () -> assertEquals(Map.of(name, value), StartRequest.builder().stateId("setup.build")
                                    .primitiveId("build.run").argument(name, value).build().arguments(),
                            "the map carries the named argument"),
                    () -> assertThrows(UnsupportedOperationException.class,
                            () -> empty.arguments().put(name, value), "the argument map is unmodifiable"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StartRequest.builder().stateId("setup.build").primitiveId("build.run")
                                    .argument("Bad-Name", value).build(),
                            "an argument name outside the grammar is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StartRequest.builder().stateId("setup.build").primitiveId("build.run")
                                    .argument(name, "").build(),
                            "an empty argument value is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StartRequest.builder().stateId("setup.build").primitiveId("build.run")
                                    .argument(name, "bad\u0001value").build(),
                            "a non-printable argument value is refused"));
        }

        @Test
        @DisplayName("the argument grammar accepts its exact boundaries and refuses one past each (boundary contract)")
        void requestArgumentBoundaries() {
            // contract: 4096 characters is the value bound and 32 characters the name bound
            var maxValue = "v".repeat(4096);
            var overValue = "v".repeat(4097);
            var maxName = "n" + "a".repeat(31);
            var overName = maxName + "b";

            assertAll(
                    () -> assertEquals(4096, StartRequest.ARGUMENT_VALUE_MAX,
                            "the argument value bound is 4096"),
                    () -> assertDoesNotThrow(() -> StartRequest.builder().stateId("setup.build")
                                    .primitiveId("build.run").argument("value", maxValue).build(),
                            "a value of 4096 characters is accepted"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StartRequest.builder().stateId("setup.build").primitiveId("build.run")
                                    .argument("value", overValue).build(),
                            "a value of 4097 characters is refused"),
                    () -> assertDoesNotThrow(() -> StartRequest.builder().stateId("setup.build")
                                    .primitiveId("build.run").argument(maxName, "value").build(),
                            "a 32-character name is accepted"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> StartRequest.builder().stateId("setup.build").primitiveId("build.run")
                                    .argument(overName, "value").build(),
                            "a 33-character name is refused"));
        }

        @Test
        @DisplayName("a duplicate argument name given through the builder keeps the last value")
        void duplicateArgumentNameKeepsLastValue() {
            var name = CoreGenerators.lowerCaseWords(1, 8).next();
            var first = CoreGenerators.lowerCaseWords(3, 20).next();
            var second = CoreGenerators.lowerCaseWords(3, 20).next();

            var arguments = StartRequest.builder().stateId("setup.build").primitiveId("build.run")
                    .argument(name, first).argument(name, second).build().arguments();

            assertEquals(Map.of(name, second), arguments, "a duplicate name keeps the last value");
        }
    }

    @Nested
    @DisplayName("QueueTaskCreator")
    class QueueTaskCreatorTest {

        @Test
        @DisplayName("a queue_task_id of ^qt-[0-9a-f]{16}$ is accepted")
        void acceptsQueueTaskId() {
            var created = assertDoesNotThrow(() -> new Created("qt-" + JOB_ID_HEX),
                    "a well-formed queue_task_id is accepted");

            assertEquals("qt-" + JOB_ID_HEX, created.queueTaskId(), "the created id is the value passed in");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"qt-0123456789ABCDEF", "qt-0123456789abcde", "qt-0123456789abcdef0",
                "q-0123456789abcdef", "b-0123456789abcdef", "qt0123456789abcdef", ""})
        @DisplayName("a queue_task_id outside ^qt-[0-9a-f]{16}$ is refused")
        void refusesQueueTaskIdOutsideGrammar(String queueTaskId) {
            var thrown = assertThrows(IllegalArgumentException.class, () -> new Created(queueTaskId),
                    "a queue_task_id outside the grammar is refused");

            assertEquals("queue_task_id does not match ^qt-[0-9a-f]{16}$: " + queueTaskId,
                    thrown.getMessage(), "the refusal quotes the bad queue_task_id");
        }

        @Test
        @DisplayName("a test double creates one task per request and keys it by the entity")
        void createsOneTaskPerEntity() {
            var requests = new ArrayList<CreateRequest>();
            QueueTaskCreator creator = request -> {
                requests.add(request);
                return new Created("qt-%016x".formatted(requests.size()));
            };

            var first = creator.create(new CreateRequest(SCOPE_ID, "plan.review", "TASK-001",
                    "review-code"));
            var second = creator.create(new CreateRequest(SCOPE_ID, "plan.review", "TASK-002",
                    "review-code"));

            assertAll(
                    () -> assertEquals(List.of("TASK-001", "TASK-002"),
                            requests.stream().map(CreateRequest::entityKey).toList(),
                            "requests keep the order of the entities"),
                    () -> assertNotEquals(first.queueTaskId(), second.queueTaskId(),
                            "each request gets a fresh queue_task_id"));
        }

        @Test
        @DisplayName("blank state, entity or role is refused in the request")
        void requestValidation() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new CreateRequest(null, " ", "TASK-001", "review-code"),
                            "a blank state name is refused in a create request"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new CreateRequest(null, "plan.review", "", "review-code"),
                            "a blank entity key is refused in a create request"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new CreateRequest(null, "plan.review", "TASK-001", ""),
                            "a blank role name is refused in a create request"),
                    () -> assertThrows(NullPointerException.class,
                            () -> new CreateRequest(null, "plan.review", "TASK-001", null),
                            "a null role name is refused in a create request"));
        }
    }

    @Nested
    @DisplayName("QuestionRecordReader")
    class QuestionRecordReaderTest {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"Q-001", "Q-999999", "Q-0042"})
        @DisplayName("a question_id of ^Q-[0-9]{3,6}$ is accepted")
        void acceptsQuestionId(String questionId) {
            var request = new ReadRequest(SCOPE_ID, questionId);

            assertEquals(questionId, request.questionId(), "the request keeps the question_id it was given");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"Q-01", "Q-1234567", "q-001", "Q001", "Q-00a", ""})
        @DisplayName("a question_id outside ^Q-[0-9]{3,6}$ is refused")
        void refusesQuestionIdOutsideGrammar(String questionId) {
            var thrown = assertThrows(IllegalArgumentException.class,
                    () -> new ReadRequest(null, questionId),
                    "a question_id outside the grammar is refused");

            assertEquals("question_id does not match ^Q-[0-9]{3,6}$: " + questionId,
                    thrown.getMessage(), "the refusal quotes the bad question_id");
        }

        @Test
        @DisplayName("the read has three distinct results: open, resolved with its outcome, unreadable")
        void readIsTriState() {
            var unreadableReason = Generators.letterStrings(10, 40).next();
            var records = Map.<String, QuestionRead>of(
                    "Q-001", new QuestionRead.Open(),
                    "Q-002", new QuestionRead.Resolved("answered"),
                    "Q-003", new QuestionRead.Unreadable(unreadableReason));
            QuestionRecordReader reader = request -> records.get(request.questionId());

            var routes = List.of("Q-001", "Q-002", "Q-003").stream()
                    .map(id -> route(reader.read(new ReadRequest(SCOPE_ID, id))))
                    .toList();

            assertEquals(List.of("rest", "take answered", "could not read"), routes,
                    "open, resolved and unreadable route distinctly");
        }

        @Test
        @DisplayName("an unreadable record is never equal to an open one")
        void unreadableIsNotOpen() {
            QuestionRead unreadable = new QuestionRead.Unreadable(Generators.letterStrings(5, 20).next());

            assertAll(
                    () -> assertNotEquals(new QuestionRead.Open(), unreadable,
                            "an unreadable record differs from an open one"),
                    () -> assertEquals(new QuestionRead.Open(), new QuestionRead.Open(),
                            "open records are equal to each other"));
        }

        @Test
        @DisplayName("a blank outcome or reason is refused")
        void blankComponentsAreRefused() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new QuestionRead.Resolved(""),
                            "a blank resolved outcome is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new QuestionRead.Unreadable(" "),
                            "a blank unreadable reason is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new QuestionRead.Resolved(null),
                            "a null resolved outcome is refused"));
        }

        private static String route(QuestionRead read) {
            return switch (read) {
                case QuestionRead.Open _ -> "rest";
                case QuestionRead.Resolved resolved -> "take " + resolved.outcome();
                case QuestionRead.Unreadable _ -> "could not read";
            };
        }
    }

    @Nested
    @DisplayName("PendingEntryReader")
    class PendingEntryReaderTest {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ent-0123abcd", "ent-0123456789abcdef0123456789abcdef"})
        @DisplayName("the request carries the typed entry_id, of 8 to 32 hex digits")
        void carriesTypedEntryId(String value) {
            var entryId = new EntryId(value);

            var request = new PendingEntryReader.ReadRequest(entryId);

            assertEquals(entryId, request.entryId(), "the request carries the typed entry_id");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"ent-0123abc", "ent-0123456789abcdef0123456789abcdef0", "ent-0123ABCD", "TASK-001"})
        @DisplayName("a string outside the entry_id grammar never becomes the entry of a request")
        void noRequestForUncheckedString(String value) {
            assertAll(
                    () -> assertTrue(EntryId.parse(value).isEmpty(), "an invalid entry_id yields no entry"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new EntryId(value),
                            "the constructor refuses that entry_id"));
        }

        @Test
        @DisplayName("a null entry_id is refused")
        void refusesNullEntryId() {
            assertThrows(NullPointerException.class, () -> new PendingEntryReader.ReadRequest(null),
                    "a null entry_id never reaches the reader");
        }

        @Test
        @DisplayName("the read has three distinct results: live with its kind, deleted, unreadable")
        void readIsTriState() {
            var unreadableReason = Generators.letterStrings(10, 40).next();
            var records = Map.<String, EntryRead>of(
                    "ent-0000000a", new EntryRead.Live("plan"),
                    "ent-0000000b", new EntryRead.Live("epic"),
                    "ent-0000000c", new EntryRead.Deleted(),
                    "ent-0000000d", new EntryRead.Unreadable(unreadableReason));
            PendingEntryReader reader = request -> records.get(request.entryId().value());

            var routes = List.of("ent-0000000a", "ent-0000000b", "ent-0000000c", "ent-0000000d").stream()
                    .map(id -> route(reader.read(new PendingEntryReader.ReadRequest(new EntryId(id)))))
                    .toList();

            assertEquals(List.of("live plan", "live epic", "deleted", "could not read"), routes,
                    "live, deleted and unreadable route distinctly");
        }

        @Test
        @DisplayName("an unreadable or deleted record is never equal to a live one")
        void unreadableAndDeletedAreNotLive() {
            EntryRead live = new EntryRead.Live("plan");

            assertAll(
                    () -> assertNotEquals(live, new EntryRead.Unreadable(Generators.letterStrings(5, 20).next()),
                            "an unreadable entry differs from a live one"),
                    () -> assertNotEquals(live, new EntryRead.Deleted(), "a deleted entry differs from a live one"),
                    () -> assertEquals(new EntryRead.Deleted(), new EntryRead.Deleted(),
                            "two deleted entries are equal"),
                    () -> assertEquals(live, new EntryRead.Live("plan"), "a live entry equals its recreated twin"));
        }

        @Test
        @DisplayName("a blank or null kind or reason is refused")
        void blankComponentsAreRefused() {
            assertAll(
                    () -> assertThrows(IllegalArgumentException.class, () -> new EntryRead.Live(""),
                            "a blank live kind is refused"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new EntryRead.Unreadable(" "),
                            "a blank unreadable reason is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new EntryRead.Live(null),
                            "a null live kind is refused"),
                    () -> assertThrows(NullPointerException.class, () -> new EntryRead.Unreadable(null),
                            "a null unreadable reason is refused"));
        }

        private static String route(EntryRead read) {
            return switch (read) {
                case EntryRead.Live live -> "live " + live.kind();
                case EntryRead.Deleted _ -> "deleted";
                case EntryRead.Unreadable _ -> "could not read";
            };
        }
    }

    @Nested
    @DisplayName("WorkflowClock")
    class WorkflowClockTest {

        @Test
        @DisplayName("a test double drives time deterministically")
        void doubleDrivesTime() {
            var first = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
            var second = Instant.ofEpochSecond(Generators.longs(1_600_000_000L, 1_900_000_000L).next());
            var instants = new ArrayList<>(List.of(first, second));
            WorkflowClock clock = instants::removeFirst;

            assertAll(
                    () -> assertEquals(first, clock.now(), "the clock returns the first queued instant"),
                    () -> assertEquals(second, clock.now(), "the clock then returns the second instant"));
        }
    }
}
