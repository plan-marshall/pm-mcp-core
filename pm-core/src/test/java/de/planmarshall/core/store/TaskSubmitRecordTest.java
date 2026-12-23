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

import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.PlanTaskRecord.Disposition;
import de.planmarshall.core.store.PlanTaskRecord.DispositionBy;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Snapshots;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.PlanTaskRecord.VerificationState;
import de.planmarshall.core.store.TaskSnapshot.Entry;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.core.testing.generators.OwnCallGenerator;

/**
 * What a submit leaves in the plan-task record (PM-WF-11, PM-IMPL-7): the own call with the bounds of the schema
 * {@code own-call}, the held submit of a task in progress, the verification state and the recorded own calls of a
 * completed task, the end snapshot of an infeasible task, the order of the ends that chooses the predecessor, and the
 * change set a task answers for.
 */
@EnableGeneratorController
@DisplayName("what a submit leaves in the task record")
class TaskSubmitRecordTest {

    private static final String SCHEMA = "de/planmarshall/core/store/task-record.schema.json";
    private static final Path FILE = Path.of("tasks/TASK-001.json");

    private Instant at;
    private String pathA;
    private String pathB;

    @BeforeEach
    void drawData() {
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var name = Generators.letterStrings(3, 10).next();
        pathA = "a/" + name + ".java";
        pathB = "b/" + name + ".java";
    }

    private static String hex(int length) {
        var hex = new StringBuilder();
        for (var index = 0; index < length; index++) {
            hex.append(Integer.toHexString(Generators.integers(0, 15).next()));
        }
        return hex.toString();
    }

    private static String text(int length) {
        return Generators.letterStrings(length, length).next();
    }

    // The task and deliverable ids follow the grammar of their records (TASK-NNN, D<n>).
    private static PlanTaskRecord.PlanTaskRecordBuilder task(String taskId, Status status) {
        return PlanTaskRecord.builder()
                .taskId(taskId)
                .deliverableId("D1")
                .title(Generators.letterStrings(5, 20).next())
                .profile(Profile.IMPLEMENTATION)
                .status(status)
                .dependsOn(List.of())
                .derivationDependsOn(List.of())
                .skills(List.of())
                .targetFiles(List.of())
                .steps(List.of(Step.builder().stepNumber(1).description(Generators.letterStrings(5, 20).next())
                        .status(StepStatus.PENDING).build()));
    }

    private Disposition disposition() {
        return Disposition.builder().by(DispositionBy.WORKER).reason(Generators.letterStrings(12, 30).next())
                .evidence(Generators.letterStrings(12, 30).next()).recordedAt(at).build();
    }

    private TaskSubmit.TaskSubmitBuilder held(TaskSnapshot end) {
        return TaskSubmit.builder().end(end).worktreeSha(hex(64)).ownCalls(List.of()).submittedAt(at);
    }

    @Nested
    @DisplayName("an own call")
    class Calls {

        // The bounds are the contract of the schema own-call: 10..500, 1..200, one to four options.
        @ParameterizedTest(name = "call of {0} characters accepted: {1}")
        @CsvSource({"9,false", "10,true", "500,true", "501,false"})
        @DisplayName("holds its call and its reason to 10 to 500 characters, at each edge")
        void boundsTheCallAndTheReason(int length, boolean accepted) {
            var call = OwnCallGenerator.design().call(text(length));
            var reason = OwnCallGenerator.design().reason(text(length));

            if (accepted) {
                assertAll("The text at its edge",
                        () -> assertEquals(length, call.build().call().length(), "The call keeps its length"),
                        () -> assertEquals(length, reason.build().reason().length(),
                                "The reason keeps its length"));
            } else {
                assertAll("The text beyond its edge",
                        () -> assertTrue(assertThrows(IllegalArgumentException.class, call::build,
                                        "A call beyond its bounds is refused").getMessage().contains("'call'"),
                                "The refusal names the member call"),
                        () -> assertTrue(assertThrows(IllegalArgumentException.class, reason::build,
                                        "A reason beyond its bounds is refused").getMessage().contains("'reason'"),
                                "The refusal names the member reason"));
            }
        }

        @ParameterizedTest(name = "{0} options of {1} characters accepted: {2}")
        @CsvSource({"0,5,false", "1,1,true", "4,200,true", "5,5,false", "2,201,false", "2,0,false"})
        @DisplayName("holds one to four options of 1 to 200 characters, at each edge")
        void boundsTheOptions(int count, int length, boolean accepted) {
            var options = new ArrayList<String>();
            for (var index = 0; index < count; index++) {
                options.add(text(length));
            }
            var call = OwnCallGenerator.design().options(options);

            if (accepted) {
                assertEquals(options, call.build().options(), "The options at their edge are kept");
            } else {
                assertTrue(assertThrows(IllegalArgumentException.class, call::build,
                                "Options beyond their bounds are refused").getMessage().contains("'options"),
                        "The refusal names the member options");
            }
        }

        // The identifier forms are the contract: AC-, CN-, NG-, DC- of the intent record, D<n> of the outline.
        @ParameterizedTest(name = "touches {0}")
        @ValueSource(strings = {"AC-1", "CN-12", "NG-3", "DC-9999", "D4"})
        @DisplayName("touches the items of the intent record and the deliverables")
        void touchesTheDeclaredIdentifiers(String identifier) {
            var call = OwnCallGenerator.design().touches(List.of(identifier)).build();

            assertAll("The touched identifier",
                    () -> assertEquals(List.of(identifier), call.touches(), "The identifier is kept"),
                    () -> assertEquals(identifier.startsWith("DC-"), !call.touchedDecisions().isEmpty(),
                            "Only a DC identifier names a decision"),
                    () -> assertEquals(identifier.startsWith("D") && !identifier.contains("-"),
                            OwnCall.deliverableNumber(identifier).isPresent(),
                            "Only a D identifier names a deliverable"));
        }

        @ParameterizedTest(name = "touches {0}")
        @ValueSource(strings = {"AN-1", "DF-2", "AC-", "ac-1", "TASK-001", "4", ""})
        @DisplayName("refuses an identifier of another form, and one named twice")
        void refusesAnotherIdentifier(String identifier) {
            var other = OwnCallGenerator.design().touches(List.of(identifier));
            var twice = OwnCallGenerator.design().touches(List.of("AC-1", "AC-1"));

            assertAll("The refused touches",
                    () -> assertTrue(assertThrows(IllegalArgumentException.class, other::build,
                                    "An identifier of another form is refused").getMessage().contains("'touches'"),
                            "The refusal names the member touches"),
                    () -> assertThrows(IllegalArgumentException.class, twice::build,
                            "An identifier named twice is refused"));
        }

        @ParameterizedTest(name = "a shortcut without {0}")
        @ValueSource(strings = {"site", "limit", "ends_when"})
        @DisplayName("of the kind shortcut requires its site, its limit and its ending condition")
        void shortcutRequiresItsMembers(String member) {
            var shortcut = OwnCallGenerator.shortcut(pathA);
            switch (member) {
                case "site" -> shortcut.site(null);
                case "limit" -> shortcut.limit(null);
                default -> shortcut.endsWhen(null);
            }

            assertTrue(assertThrows(IllegalArgumentException.class, shortcut::build,
                            "A shortcut lacking a member is refused").getMessage().contains("'" + member + "'"),
                    "The refusal names the missing member");
        }

        @Test
        @DisplayName("of the kind shortcut names a path with a line, and a design call carries none of the three")
        void shortcutSiteAndDesign() {
            var shortcut = OwnCallGenerator.shortcut(pathA).build();
            var noLine = OwnCallGenerator.shortcut(pathA).site(pathA);
            var lineZero = OwnCallGenerator.shortcut(pathA).site(pathA + ":0");
            var designWithLimit = OwnCallGenerator.design().limit(text(5));
            var design = CoreGenerators.ownCalls().next();

            assertAll("The site and the design call",
                    () -> assertEquals(Optional.of(pathA), shortcut.sitePath(), "The site's path is read back"),
                    () -> assertThrows(IllegalArgumentException.class, noLine::build,
                            "A site without a line is refused"),
                    () -> assertThrows(IllegalArgumentException.class, lineZero::build,
                            "A site at line zero is refused"),
                    () -> assertThrows(IllegalArgumentException.class, designWithLimit::build,
                            "A design call carries no limit"),
                    () -> assertTrue(design.sitePath().isEmpty(), "A design call has no site"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new OwnCall.Recorded("D-1", design), "A decision id has four digits"));
        }
    }

    @Nested
    @DisplayName("the held submit")
    class Held {

        @Test
        @DisplayName("holds a measured snapshot, a digest or its failure, at most ten own calls and a job id")
        void validatesItsFacts() {
            var end = TaskSnapshot.measured(List.of(new Entry(pathA, hex(64))), at);
            var eleven = new ArrayList<OwnCall>();
            for (var index = 0; index < 11; index++) {
                eleven.add(CoreGenerators.ownCalls().next());
            }
            var unavailableEnd = held(TaskSnapshot.unavailable(text(8), at));
            var jobId = "b-" + hex(16);

            var intent = held(end).build();
            assertAll("The facts of a held submit",
                    () -> assertTrue(held(end).build().job().isEmpty(), "An intent names no job"),
                    () -> assertEquals(Optional.of(jobId), held(end).build().boundTo(jobId).job(),
                            "A bound submit names its job"),
                    () -> assertThrows(IllegalArgumentException.class, () -> intent.boundTo("x-1"),
                            "Another form is no job id"),
                    () -> assertThrows(IllegalArgumentException.class, unavailableEnd::build,
                            "An unavailable snapshot is never held"),
                    () -> assertThrows(IllegalArgumentException.class, held(end).ownCalls(eleven)::build,
                            "Eleven own calls are refused"),
                    () -> assertThrows(IllegalArgumentException.class, held(end).worktreeSha("unavailable")::build,
                            "An unavailable digest names its failure"),
                    () -> assertThrows(IllegalArgumentException.class, held(end).worktreeSha("abc")::build,
                            "A digest is a full SHA-256"));
        }

        @ParameterizedTest(name = "status {0}")
        @EnumSource(Status.class)
        @DisplayName("belongs to a task in progress alone, and the acceptance members to a completed one")
        void belongsToItsStatus(Status status) {
            var end = TaskSnapshot.measured(List.of(), at);
            var withSubmit = task("TASK-001", status).submit(held(end).build());
            var withState = task("TASK-001", status).verificationState(VerificationState.PASSED);
            var withCalls = task("TASK-001", status).ownCalls(List.of());
            if (status == Status.INFEASIBLE || status == Status.REMOVED) {
                List.of(withSubmit, withState, withCalls).forEach(builder -> builder.disposition(disposition()));
            }
            var accepted = status == Status.COMPLETED || status == Status.REMOVED;

            assertAll("The members by status",
                    () -> assertEquals(status == Status.IN_PROGRESS, builds(withSubmit),
                            "Only a task in progress holds a submit"),
                    () -> assertEquals(accepted, builds(withState),
                            "Only a completed task has a verification state"),
                    () -> assertEquals(accepted, builds(withCalls),
                            "Only a completed task has recorded own calls"));
        }

        private static boolean builds(PlanTaskRecord.PlanTaskRecordBuilder builder) {
            try {
                builder.build();
                return true;
            } catch (IllegalArgumentException _) {
                return false;
            }
        }

        @Test
        @DisplayName("round-trips with its own calls against the schema, and is dropped when the task ends")
        void roundTripsAndIsDropped() {
            var end = TaskSnapshot.measured(List.of(new Entry(pathA, hex(64))), at);
            var failure = ChangeLedgerRecord.WorktreeShaFailure.builder().command(List.of("git", "status"))
                    .failure(ChangeLedgerRecord.WorktreeShaFailure.FailureKind.EXIT_CODE).exitCode(128).build();
            var calls = List.of(CoreGenerators.ownCalls().next(),
                    OwnCallGenerator.shortcut(pathA).touches(List.of("AC-1", "D2")).build());
            var intent = task("TASK-001", Status.IN_PROGRESS)
                    .submit(held(end).worktreeSha("unavailable").worktreeShaFailure(failure).ownCalls(calls).build())
                    .build();
            var bound = intent.withSubmit(intent.submit().boundTo("b-" + hex(16)));
            var schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));

            var intentDocument = PlanTaskCodec.write(intent);
            var boundDocument = PlanTaskCodec.write(bound);
            var written = new String(boundDocument, StandardCharsets.UTF_8);
            var otherBoundary = written.replace("\"boundary\":\"within\"", "\"boundary\":\"empty_diff\"");

            var otherBoundaryBytes = otherBoundary.getBytes(StandardCharsets.UTF_8);
            // The members are the contract of the schema: a failure without a command is no failure record.
            var emptyCommand = written.replace("\"command\":[\"git\",\"status\"]", "\"command\":[]")
                    .getBytes(StandardCharsets.UTF_8);
            var designWithSite = written.replace("\"kind\":\"design\",\"site\":null",
                    "\"kind\":\"design\",\"site\":\"a/b:1\"");
            var longSite = written.replace("\"site\":\"" + pathA + ":", "\"site\":\"" + "a".repeat(501) + ":");
            assertAll("The held submit in the record",
                    () -> assertEquals(intent, PlanTaskCodec.read(FILE, intentDocument),
                            "The intent without a job round-trips"),
                    () -> assertEquals(bound, PlanTaskCodec.read(FILE, boundDocument),
                            "The bound submit round-trips"),
                    () -> assertTrue(SchemaValidation.validate(schema, written).isEmpty(),
                            "The written record passes its schema"),
                    () -> assertTrue(SchemaValidation.validate(schema,
                                    new String(intentDocument, StandardCharsets.UTF_8)).isEmpty(),
                            "The intent passes its schema"),
                    () -> assertEquals("submit", SchemaParity.members(boundDocument).getLast(),
                            "The submit member is written last"),
                    () -> assertFalse(SchemaValidation.validate(schema, otherBoundary).isEmpty(),
                            "The schema refuses another boundary verdict"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> PlanTaskCodec.read(FILE, otherBoundaryBytes),
                            "The codec refuses another boundary verdict"),
                    () -> assertThrows(StoreRefusal.class, () -> PlanTaskCodec.read(FILE, emptyCommand),
                            "A failure without a command is refused"),
                    () -> assertNotEquals(written, designWithSite, "The design call was given a site"),
                    () -> assertFalse(SchemaValidation.validate(schema, designWithSite).isEmpty(),
                            "The schema refuses a design call with a site"),
                    () -> assertNotEquals(written, longSite, "The shortcut was given a long site"),
                    () -> assertFalse(SchemaValidation.validate(schema, longSite).isEmpty(),
                            "The schema refuses a site over its bound"),
                    () -> assertTrue(bound.complete(end).heldSubmit().isEmpty(),
                            "Completing drops the held submit"),
                    () -> assertTrue(bound.infeasible(disposition(), end).heldSubmit().isEmpty(),
                            "An infeasible end drops the held submit"),
                    () -> assertTrue(bound.withSubmit(null).heldSubmit().isEmpty(), "A release drops the hold"));
        }

        @Test
        @DisplayName("becomes the acceptance: the verification state and the own calls with their decision ids")
        void acceptanceRoundTrips() {
            var end = TaskSnapshot.measured(List.of(new Entry(pathA, hex(64))), at);
            // D-0001 is the first identifier of the decision log's grammar D-<n>.
            var recorded = List.of(new OwnCall.Recorded("D-0001", OwnCallGenerator.shortcut(pathA).build()),
                    new OwnCall.Recorded("D-0002", CoreGenerators.ownCalls().next()));
            var inProgress = task("TASK-001", Status.IN_PROGRESS).submit(held(end).build()).build();

            var completed = inProgress.complete(end, VerificationState.UNVERIFIED, recorded)
                    .withEndOrderAfter(List.of());
            var document = PlanTaskCodec.write(completed);
            var written = new String(document, StandardCharsets.UTF_8);
            var schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var extraMember = written.replace("\"decision_id\":\"D-0001\"",
                    "\"decision_id\":\"D-0001\",\"note\":\"x\"");

            var extraMemberBytes = extraMember.getBytes(StandardCharsets.UTF_8);
            assertAll("The acceptance in the record",
                    () -> assertEquals(completed, PlanTaskCodec.read(FILE, document),
                            "The completed record round-trips"),
                    () -> assertTrue(SchemaValidation.validate(schema, written).isEmpty(),
                            "The completed record passes its schema"),
                    () -> assertEquals(Optional.of(VerificationState.UNVERIFIED), completed.verified(),
                            "The record says unverified"),
                    () -> assertEquals(Optional.of(recorded), completed.recordedOwnCalls(),
                            "The own calls keep their decision ids"),
                    () -> assertEquals(List.of("snapshot", "verification_state", "own_calls"),
                            SchemaParity.members(document).subList(SchemaParity.members(document).size() - 3,
                                    SchemaParity.members(document).size()),
                            "The acceptance members follow the snapshot"),
                    () -> assertEquals(1, completed.endOrder(), "The first end has the order one"),
                    () -> assertFalse(SchemaValidation.validate(schema, extraMember).isEmpty(),
                            "The schema refuses an undeclared member"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> PlanTaskCodec.read(FILE, extraMemberBytes),
                            "The codec refuses an undeclared member"),
                    () -> assertTrue(task("TASK-002", Status.COMPLETED).build().verified().isEmpty(),
                            "A record without the state says nothing"));
        }

        @ParameterizedTest(name = "profile {0}")
        @EnumSource(Profile.class)
        @DisplayName("needs a verification command for the implementing and testing profiles alone")
        void commandRequiredByProfile(Profile profile) {
            var requires = switch (profile) {
                case IMPLEMENTATION, MODULE_TESTING, INTEGRATION_TESTING -> true;
                case DOCUMENTATION, VERIFICATION -> false;
            };

            assertEquals(requires, task("TASK-001", Status.IN_PROGRESS).profile(profile).build()
                    .requiresVerificationCommand(), "The profile decides whether a command is needed");
        }
    }

    @Nested
    @DisplayName("the end of a task")
    class Ends {

        @TempDir
        Path base;

        private JournalScope scope;
        private RecordingLockManager locks;

        private void commit(Consumer<ScopeTransaction> write) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                var scopeTransaction = ScopeTransaction.open(transaction, scope,
                        AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)),
                        Clock.fixed(at, ZoneOffset.UTC));
                write.accept(scopeTransaction);
                scopeTransaction.commit();
            }
        }

        /** Runs the action in a transaction that stages nothing and is therefore not committed. */
        private void uncommitted(Consumer<ScopeTransaction> action) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(scope.lockKey());
                action.accept(ScopeTransaction.open(transaction, scope,
                        AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)), Clock.fixed(at, ZoneOffset.UTC)));
            }
        }

        private PlanTaskRecord stored(String taskId) throws IOException {
            var file = scope.resolve(PlanTaskWriter.storePath(taskId));
            return PlanTaskCodec.read(file, Files.readAllBytes(file));
        }

        private void open(PlanTaskRecord... tasks) throws IOException {
            scope = JournalScope.plan(base, "project-" + CoreGenerators.lowerCaseWords(3, 10).next(),
                    "plan-" + CoreGenerators.lowerCaseWords(3, 10).next());
            Files.createDirectories(scope.journalFile().getParent());
            Files.createDirectories(scope.pathBase().resolve("tasks"));
            locks = new RecordingLockManager();
            commit(transaction -> {
                for (var task : tasks) {
                    transaction.replace(PlanTaskWriter.storePath(task.taskId()), PlanTaskCodec.write(task));
                }
            });
        }

        @Test
        @DisplayName("as infeasible records its end snapshot in the ending transaction and round-trips")
        void infeasibleRecordsItsEndSnapshot() throws Exception {
            var start = TaskSnapshot.measured(List.of(), at);
            var end = TaskSnapshot.measured(List.of(new Entry(pathA, hex(64))), at.plusSeconds(60));
            var inProgress = task("TASK-001", Status.IN_PROGRESS).build().withStartSnapshot(start);
            open(inProgress);
            var results = new ArrayList<Optional<PlanTaskRecord>>();

            commit(transaction -> results.add(PlanTaskWriter.end(transaction, inProgress,
                    inProgress.infeasible(disposition(), end), List.of(inProgress))));
            var readBack = stored("TASK-001");
            var schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));

            assertAll("The infeasible end",
                    () -> assertEquals(Status.INFEASIBLE, readBack.status(), "The stored task is infeasible"),
                    () -> assertEquals(Optional.of(end), readBack.endSnapshot(),
                            "The end snapshot is stored with the end"),
                    () -> assertEquals(start, readBack.snapshot().start(), "The start snapshot is kept"),
                    () -> assertEquals(1, readBack.endOrder(), "The end is placed among the ends"),
                    () -> assertEquals(results.getFirst().orElseThrow(), readBack,
                            "The staged record is the stored one"),
                    () -> assertTrue(SchemaValidation.validate(schema,
                                    new String(PlanTaskCodec.write(readBack), StandardCharsets.UTF_8)).isEmpty(),
                            "The infeasible record passes its schema"));
        }

        @Test
        @DisplayName("is ordered by the ending transactions: a clock set back does not choose another predecessor")
        void aClockSetBackDoesNotChooseAnotherPredecessor() throws Exception {
            var first = task("TASK-001", Status.IN_PROGRESS).build();
            var second = task("TASK-002", Status.IN_PROGRESS).build();
            var third = task("TASK-003", Status.IN_PROGRESS).build();
            open(first, second, third);
            var endOfFirst = TaskSnapshot.measured(List.of(new Entry(pathA, hex(64))), at);
            var endOfSecond = TaskSnapshot.measured(List.of(new Entry(pathB, hex(64))), at.minusSeconds(3_600));

            commit(transaction -> PlanTaskWriter.end(transaction, first, first.complete(endOfFirst),
                    List.of(first, second, third)));
            var afterFirst = List.of(stored("TASK-001"), second, third);
            commit(transaction -> PlanTaskWriter.end(transaction, second, second.complete(endOfSecond),
                    afterFirst));
            var restarted = List.of(stored("TASK-001"), stored("TASK-002"), stored("TASK-003"));

            assertAll("The predecessor of the third task",
                    () -> assertEquals(2, stored("TASK-002").endOrder(), "The second end has the order two"),
                    () -> assertEquals(Optional.of(endOfSecond),
                            PlanTaskRecord.previousEndSnapshot(restarted, "TASK-003"),
                            "The task that ended last is the predecessor"),
                    () -> assertTrue(endOfSecond.takenAt().isBefore(endOfFirst.takenAt()),
                            "The later end carries the earlier instant"));
        }

        @Test
        @DisplayName("is staged once, and a hold is staged only over the record the caller read")
        void holdAndEndCheckTheDurableRecord() throws Exception {
            var inProgress = task("TASK-001", Status.IN_PROGRESS).build();
            open(inProgress);
            var end = TaskSnapshot.measured(List.of(new Entry(pathA, hex(64))), at);
            var held = inProgress.withSubmit(held(end).build());
            var results = new ArrayList<Optional<PlanTaskRecord>>();

            commit(transaction -> results.add(PlanTaskWriter.hold(transaction, inProgress, held)));
            uncommitted(transaction -> results.add(PlanTaskWriter.hold(transaction, inProgress, held)));
            uncommitted(transaction -> results.add(PlanTaskWriter.end(transaction, inProgress,
                    inProgress.complete(end), List.of(inProgress))));
            uncommitted(transaction -> results.add(PlanTaskWriter.durable(transaction, "TASK-001")));

            assertAll("The hold over the durable record",
                    () -> assertEquals(Optional.of(held), results.getFirst(), "The first hold is staged"),
                    () -> assertTrue(results.get(1).isEmpty(), "A hold over a stale record stages nothing"),
                    () -> assertTrue(results.get(2).isEmpty(), "An end over a stale record stages nothing"),
                    () -> assertEquals(Optional.of(held), results.get(3), "The durable record keeps the hold"),
                    () -> assertEquals(held, stored("TASK-001"), "The stored record is the held one"));
        }

        @Test
        @DisplayName("refuses an ended record of another task, one that is not terminal, and one without a snapshot")
        void refusesAnotherEndedRecord() throws Exception {
            var inProgress = task("TASK-001", Status.IN_PROGRESS).build();
            var other = task("TASK-002", Status.IN_PROGRESS).build();
            open(inProgress, other);
            var end = TaskSnapshot.measured(List.of(), at);
            var tasks = List.of(inProgress, other);
            var otherEnded = other.complete(end);
            var bare = inProgress.complete();
            var failures = new ArrayList<Class<?>>();

            uncommitted(transaction -> {
                failures.add(assertThrows(IllegalArgumentException.class,
                        () -> PlanTaskWriter.end(transaction, inProgress, otherEnded, tasks),
                        "An end of another task is refused").getClass());
                failures.add(assertThrows(IllegalArgumentException.class,
                        () -> PlanTaskWriter.end(transaction, inProgress, inProgress, tasks),
                        "A record that did not end is refused").getClass());
                failures.add(assertThrows(IllegalArgumentException.class,
                        () -> PlanTaskWriter.end(transaction, inProgress, bare, tasks),
                        "An end without a snapshot is refused").getClass());
                failures.add(assertThrows(IllegalArgumentException.class,
                        () -> PlanTaskWriter.hold(transaction, inProgress, otherEnded),
                        "A hold with an ended record is refused").getClass());
            });

            assertAll("The refused writes",
                    () -> assertEquals(4, failures.size(), "Each of the four writes is refused"),
                    () -> assertEquals(inProgress, stored("TASK-001"), "The stored record is unchanged"));
        }
    }

    @Nested
    @DisplayName("the change set of a task")
    class ChangeSets {

        @Test
        @DisplayName("is measured from its own start: a change between two tasks is neither task's, but unattributed")
        void aChangeBetweenTwoTasksIsUnattributed() {
            var digestA = hex(64);
            var digestB = hex(64);
            var between = "between/" + Generators.letterStrings(3, 10).next();
            var endOfFirst = TaskSnapshot.measured(List.of(new Entry(pathA, digestA)), at);
            var startOfSecond = TaskSnapshot.measured(
                    List.of(new Entry(pathA, digestA), new Entry(between, hex(64))), at.plusSeconds(60));
            var endOfSecond = TaskSnapshot.measured(List.of(new Entry(pathA, digestA),
                            new Entry(between, startOfSecond.entries().get(1).digest()), new Entry(pathB, digestB)),
                    at.plusSeconds(120));
            var first = task("TASK-001", Status.COMPLETED).snapshot(new Snapshots(null, endOfFirst, 1)).build();
            var second = task("TASK-002", Status.IN_PROGRESS).build().withStartSnapshot(startOfSecond);
            var tasks = List.of(first, second);

            var ofFirst = TaskChangeSet.of(tasks, first, endOfFirst);
            var ofSecond = TaskChangeSet.of(tasks, second, endOfSecond);

            assertAll("The change sets of the two tasks",
                    () -> assertEquals(Optional.of(List.of(pathA)), ofFirst.changed(),
                            "The first task answers for its own path"),
                    () -> assertEquals(Optional.of(List.of(pathB)), ofSecond.changed(),
                            "The second task answers for its own path"),
                    () -> assertEquals(Optional.of(List.of(between)), ofSecond.unattributed(),
                            "The path changed between them is unattributed"),
                    () -> assertEquals(Optional.of(List.of()), ofFirst.unattributed(),
                            "Nothing before the first task is unattributed"));
        }

        @Test
        @DisplayName("of an ended task is measured against the end before its own, never against a later end")
        void anEndedTaskIsNotMeasuredAgainstALaterEnd() {
            var digestA = hex(64);
            var endOfFirst = TaskSnapshot.measured(List.of(new Entry(pathA, digestA)), at);
            var endOfSecond = TaskSnapshot.measured(List.of(new Entry(pathA, digestA), new Entry(pathB, hex(64))),
                    at.plusSeconds(60));
            var first = task("TASK-001", Status.COMPLETED).snapshot(new Snapshots(null, endOfFirst, 1)).build();
            var second = task("TASK-002", Status.COMPLETED).snapshot(new Snapshots(null, endOfSecond, 2)).build();
            var tasks = List.of(first, second);

            var ofFirst = TaskChangeSet.of(tasks, first, endOfFirst);
            var ofSecond = TaskChangeSet.of(tasks, second, endOfSecond);

            assertAll("The change sets of two ended tasks",
                    () -> assertEquals(Optional.of(List.of(pathA)), ofFirst.changed(),
                            "The first end is measured against the base"),
                    () -> assertEquals(Optional.of(List.of(pathB)), ofSecond.changed(),
                            "The second end is measured against the first"),
                    () -> assertEquals(Optional.empty(), PlanTaskRecord.previousEndSnapshot(tasks, "TASK-001"),
                            "No task ended before the first"));
        }

        @Test
        @DisplayName("of a task without a start snapshot keeps the measure against the predecessor's end")
        void withoutAStartKeepsThePredecessorsMeasure() {
            var digestA = hex(64);
            var endOfFirst = TaskSnapshot.measured(List.of(new Entry(pathA, digestA)), at);
            var endOfSecond = TaskSnapshot.measured(List.of(new Entry(pathA, digestA), new Entry(pathB, hex(64))),
                    at.plusSeconds(60));
            var first = task("TASK-001", Status.COMPLETED).snapshot(new Snapshots(null, endOfFirst, 1)).build();
            var second = task("TASK-002", Status.IN_PROGRESS).build();

            var changeSet = TaskChangeSet.of(List.of(first, second), second, endOfSecond);

            assertAll("The change set without a start",
                    () -> assertEquals(Optional.of(List.of(pathB)), changeSet.changed(),
                            "The paths since the predecessor's end are the task's"),
                    () -> assertEquals(Optional.of(List.of()), changeSet.unattributed(),
                            "Nothing is unattributed without a start"));
        }

        @Test
        @DisplayName("is unknown, never empty, where a snapshot it is measured from is unavailable")
        void unknownWhereASnapshotIsUnavailable() {
            var unavailable = TaskSnapshot.unavailable(text(8), at);
            var measured = TaskSnapshot.measured(List.of(new Entry(pathA, hex(64))), at.plusSeconds(60));
            var first = task("TASK-001", Status.COMPLETED).snapshot(new Snapshots(null, unavailable, 1)).build();
            var started = task("TASK-002", Status.IN_PROGRESS).build().withStartSnapshot(measured);
            var unstarted = task("TASK-003", Status.IN_PROGRESS).build();
            var lostStart = task("TASK-004", Status.IN_PROGRESS).build().withStartSnapshot(unavailable);
            var tasks = List.of(first, started, unstarted, lostStart);

            assertAll("The unknown halves",
                    () -> assertEquals(Optional.of(List.of()), TaskChangeSet.of(tasks, started, measured).changed(),
                            "A measured start measures the task"),
                    () -> assertTrue(TaskChangeSet.of(tasks, started, measured).unattributed().isEmpty(),
                            "An unavailable predecessor leaves it unknown"),
                    () -> assertTrue(TaskChangeSet.of(tasks, unstarted, measured).changed().isEmpty(),
                            "Without a start the predecessor decides"),
                    () -> assertTrue(TaskChangeSet.of(tasks, lostStart, measured).changed().isEmpty(),
                            "An unavailable start leaves the task unknown"),
                    () -> assertTrue(TaskChangeSet.of(tasks, started, unavailable).changed().isEmpty(),
                            "An unavailable end leaves the task unknown"));
        }
    }
}
