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
import org.junit.jupiter.params.provider.EnumSource;

import de.planmarshall.core.SchemaResource;
import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.store.PlanTaskRecord.Profile;
import de.planmarshall.core.store.PlanTaskRecord.Snapshots;
import de.planmarshall.core.store.PlanTaskRecord.Status;
import de.planmarshall.core.store.PlanTaskRecord.Step;
import de.planmarshall.core.store.PlanTaskRecord.StepStatus;
import de.planmarshall.core.store.TaskSnapshot.Entry;
import de.planmarshall.core.store.TaskSnapshot.State;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The task snapshot (PM-IMPL-7) and the {@code snapshot} member of the plan-task record: the changed paths of a task
 * against the previous task's end snapshot, the unavailable snapshot that is never an empty one, the round trip of
 * the persisted member against {@code task-record.schema.json}, the refusal of a malformed member, the previous end
 * snapshot read back from the persisted records, and the completion that writes the end snapshot once.
 */
@EnableGeneratorController
@DisplayName("Task snapshot")
@SuppressWarnings("java:S5778") // the lambdas name the refused call; hoisting its arguments hides the case
class TaskSnapshotTest {

    private static final String SCHEMA = "de/planmarshall/core/store/task-record.schema.json";

    // The members a submit leaves; TaskSubmitRecordTest proves their place in the schema's order.
    private static final List<String> SUBMIT_MEMBERS = List.of("submit", "verification_state", "own_calls");

    private Instant at;
    private String pathA;
    private String pathB;
    private String pathC;

    @BeforeEach
    void drawData() {
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        var name = Generators.letterStrings(3, 10).next();
        pathA = "a/" + name + ".java";
        pathB = "b/" + name + ".java";
        pathC = "c/" + name + ".java";
    }

    private static String digest() {
        var hex = new StringBuilder();
        for (var index = 0; index < 64; index++) {
            hex.append(Integer.toHexString(Generators.integers(0, 15).next()));
        }
        return hex.toString();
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

    @Nested
    @DisplayName("the changed paths of a task")
    class ChangedPaths {

        @Test
        @DisplayName("of two tasks in turn are disjoint: each lists only what changed since the previous end")
        void twoTasksInTurnAreAttributedDisjointly() {
            var digestA = digest();
            var endOfFirst = TaskSnapshot.measured(List.of(new Entry(pathA, digestA)), at);
            var endOfSecond = TaskSnapshot.measured(List.of(new Entry(pathA, digestA), new Entry(pathB, digest())),
                    at.plusSeconds(60));

            var first = endOfFirst.changedPathsSince(null);
            var second = endOfSecond.changedPathsSince(endOfFirst);

            assertAll("The two tasks",
                    () -> assertEquals(Optional.of(List.of(pathA)), first,
                            "The first task changed its path against the base"),
                    () -> assertEquals(Optional.of(List.of(pathB)), second,
                            "The second task lists only its own path"));
        }

        @Test
        @DisplayName("name a path whose content changed again, was deleted, or returned to the base")
        void contentChangeDeletionAndReturnToBaseAreChanges() {
            var previous = TaskSnapshot.measured(
                    List.of(new Entry(pathA, digest()), new Entry(pathB, digest()), new Entry(pathC, digest())), at);
            var end = TaskSnapshot.measured(List.of(new Entry(pathA, digest()), new Entry(pathB, null)),
                    at.plusSeconds(60));

            var changed = end.changedPathsSince(previous);

            assertEquals(Optional.of(List.of(pathA, pathB, pathC)), changed,
                    "Each of the three paths differs from the previous end");
        }

        @Test
        @DisplayName("are a present, empty list for a task that changed nothing")
        void nothingChangedIsAPresentEmptyList() {
            var previous = TaskSnapshot.measured(List.of(new Entry(pathA, digest())), at);
            var end = TaskSnapshot.measured(previous.entries(), at.plusSeconds(60));

            var changed = end.changedPathsSince(previous);

            assertAll("A task that changed nothing",
                    () -> assertTrue(changed.isPresent(), "The changed paths are measured"),
                    () -> assertTrue(changed.orElseThrow().isEmpty(), "The measured list is empty"));
        }

        @Test
        @DisplayName("are unknown, not empty, when this or the previous snapshot could not be taken")
        void unavailableSnapshotIsNeverAnEmptyDiff() {
            var reason = Generators.letterStrings(8, 30).next();
            var unavailable = TaskSnapshot.unavailable(reason, at);
            var measured = TaskSnapshot.measured(List.of(), at.plusSeconds(60));

            assertAll("An unavailable snapshot",
                    () -> assertEquals(State.UNAVAILABLE, unavailable.state(), "The state is unavailable"),
                    () -> assertEquals(reason, unavailable.reason(), "The snapshot carries its reason"),
                    () -> assertFalse(unavailable.measured(), "An unavailable snapshot is not measured"),
                    () -> assertTrue(unavailable.changedPathsSince(null).isEmpty(),
                            "Its own changed paths are unknown"),
                    () -> assertTrue(measured.changedPathsSince(unavailable).isEmpty(),
                            "Paths against an unavailable end are unknown"));
        }

        @Test
        @DisplayName("are sorted whatever the order the entries were given in")
        void entriesAreSortedByPath() {
            var snapshot = TaskSnapshot.measured(List.of(new Entry(pathC, digest()), new Entry(pathA, null)), at);

            assertEquals(List.of(pathA, pathC), snapshot.entries().stream().map(Entry::path).toList(),
                    "The entries are sorted by path");
        }
    }

    @Nested
    @DisplayName("a malformed snapshot is refused")
    class Malformed {

        @Test
        @DisplayName("by the record: the invariants of the two states")
        void recordInvariants() {
            var entry = new Entry(pathA, digest());

            assertAll("The record refuses",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new TaskSnapshot(State.MEASURED, "reason", List.of(), at),
                            "A measured snapshot carries no reason"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new TaskSnapshot(State.UNAVAILABLE, null, List.of(), at),
                            "An unavailable snapshot needs its reason"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> new TaskSnapshot(State.UNAVAILABLE, "reason", List.of(entry), at),
                            "An unavailable snapshot has no entry"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> TaskSnapshot.measured(List.of(entry, new Entry(pathA, null)), at),
                            "A path is listed once in a snapshot"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Entry(pathA, "abc"),
                            "A digest is a full SHA-256 in hex"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Entry("", null),
                            "An entry names a non-empty path"),
                    () -> assertEquals(" ", new Entry(" ", null).path(),
                            "A blank file name is a path like another"),
                    () -> assertThrows(IllegalArgumentException.class, () -> new Snapshots(null, null),
                            "The member carries one of its halves"));
        }

        @ParameterizedTest(name = "status {0}")
        @EnumSource(Status.class)
        @DisplayName("by the task record: an end snapshot only on a task that ended (completed, infeasible, removed)")
        void endSnapshotOnlyOnAnEndedTask(Status status) {
            var end = TaskSnapshot.measured(List.of(), at);
            var builder = task("TASK-001", status).snapshot(new Snapshots(null, end));
            var admitted = switch (status) {
                case COMPLETED, INFEASIBLE, REMOVED -> true;
                case PENDING, IN_PROGRESS -> false;
            };
            if (status == Status.INFEASIBLE || status == Status.REMOVED) {
                builder.disposition(PlanTaskRecord.Disposition.builder().by(PlanTaskRecord.DispositionBy.WORKER)
                        .reason(Generators.letterStrings(12, 30).next())
                        .evidence(Generators.letterStrings(12, 30).next()).recordedAt(at).build());
            }

            if (admitted) {
                assertEquals(end, builder.build().snapshot().end(), "The status carries an end snapshot");
            } else {
                assertThrows(IllegalArgumentException.class, builder::build,
                        "An end snapshot needs a task that ended");
            }
        }

        @Test
        @DisplayName("by the codec and the schema: unsorted entries, a reason on a measured snapshot, a short digest")
        void codecAndSchemaRefuse() {
            var completed = task("TASK-001", Status.COMPLETED).snapshot(new Snapshots(null,
                    TaskSnapshot.measured(List.of(new Entry(pathA, digest()), new Entry(pathB, null)), at))).build();
            var schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));

            var written = new String(PlanTaskCodec.write(completed), StandardCharsets.UTF_8);
            var unsorted = written.replace(pathA, "<swap>").replace(pathB, pathA).replace("<swap>", pathB);
            var withReason = written.replaceFirst("\"reason\"\\s*:\\s*null", "\"reason\":\"a reason\"");
            var shortDigest = written.replaceFirst("\"digest\"\\s*:\\s*\"[0-9a-f]{64}\"", "\"digest\":\"abc\"");
            var file = Path.of("tasks/TASK-001.json");

            assertAll("The persisted member",
                    () -> assertTrue(SchemaValidation.validate(schema, written).isEmpty(),
                            "The unchanged record passes its schema"),
                    () -> assertFalse(SchemaValidation.validate(schema, shortDigest).isEmpty(),
                            "The schema refuses a digest that is no SHA-256"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> PlanTaskCodec.read(file, shortDigest.getBytes(StandardCharsets.UTF_8)),
                            "The codec refuses a short digest"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> PlanTaskCodec.read(file, unsorted.getBytes(StandardCharsets.UTF_8)),
                            "The codec refuses unsorted entries"),
                    () -> assertThrows(StoreRefusal.class,
                            () -> PlanTaskCodec.read(file, withReason.getBytes(StandardCharsets.UTF_8)),
                            "The codec refuses a reason on a measured half"));
        }
    }

    @Nested
    @DisplayName("the snapshot member of the task record")
    class Member {

        @Test
        @DisplayName("round-trips in schema order, with both halves, an unavailable half and a deleted path")
        void roundTripsAgainstTheSchema() {
            var start = TaskSnapshot.unavailable(Generators.letterStrings(8, 30).next(), at);
            var end = TaskSnapshot.measured(List.of(new Entry(pathA, digest()), new Entry(pathB, null)),
                    at.plusSeconds(60));
            var completed = task("TASK-001", Status.COMPLETED)
                    .costSize(PlanTaskRecord.CostSize.M)
                    .predictedCostTokens(60_000L)
                    .predictedCostBasis(PlanTaskRecord.PredictedCostBasis.UNCALIBRATED)
                    .envelopeId("envelope-1")
                    .declaredPaths(List.of(pathA)).replaces("TASK-002")
                    .verification(PlanTaskRecord.Verification.builder()
                            .commands(List.of(Generators.letterStrings(5, 20).next()))
                            .criteria(List.of(Generators.letterStrings(5, 20).next())).manual(false).build())
                    .snapshot(new Snapshots(start, end)).build();

            var document = PlanTaskCodec.write(completed);
            var schema = SchemaValidation.compile(SchemaResource.text(SCHEMA));
            var violations = SchemaValidation.validate(schema, new String(document, StandardCharsets.UTF_8));
            var readBack = PlanTaskCodec.read(Path.of("tasks/TASK-001.json"), document);

            assertAll("The record with its snapshot",
                    () -> assertTrue(violations.isEmpty(), "The written record passes its schema"),
                    () -> assertEquals(completed, readBack, "The snapshot round-trips through the codec"),
                    () -> assertEquals(20, SchemaParity.members(document).size(),
                            "The full record writes all twenty members"),
                    () -> assertEquals(SchemaParity.properties(SchemaResource.load(SCHEMA)).stream()
                                    .filter(member -> !SUBMIT_MEMBERS.contains(member)).toList(),
                            SchemaParity.members(document), "The members follow the schema's order"),
                    () -> assertEquals(Optional.of(end), readBack.endSnapshot(),
                            "The end snapshot is read back"));
        }

        @Test
        @DisplayName("is absent from a record that holds none, and only the start half before the task ends")
        void absentAndStartOnly() {
            var start = TaskSnapshot.measured(List.of(), at);
            var inProgress = task("TASK-001", Status.IN_PROGRESS).build();

            var started = inProgress.withStartSnapshot(start);
            var readBack = PlanTaskCodec.read(Path.of("tasks/TASK-001.json"), PlanTaskCodec.write(started));
            var completed = started.complete(TaskSnapshot.measured(List.of(), at.plusSeconds(60)));

            assertAll("The halves of the member",
                    () -> assertFalse(SchemaParity.members(PlanTaskCodec.write(inProgress)).contains("snapshot"),
                            "A record without a snapshot omits it"),
                    () -> assertEquals(started, readBack, "The start-only member round-trips"),
                    () -> assertTrue(readBack.endSnapshot().isEmpty(), "A task in progress has no end snapshot"),
                    () -> assertEquals(start, completed.snapshot().start(),
                            "Completing keeps the start snapshot"),
                    () -> assertEquals(Status.COMPLETED, completed.status(), "The task is completed"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> task("TASK-002", Status.PENDING).build().withStartSnapshot(start),
                            "A pending task records no start snapshot"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> task("TASK-002", Status.PENDING).snapshot(new Snapshots(start, null)).build(),
                            "A pending task carries no snapshot"));
        }

        @Test
        @DisplayName("lets only the verification profile count as read-only")
        void onlyVerificationIsReadOnly() {
            assertAll("The read-only profile",
                    () -> assertTrue(Profile.VERIFICATION.readOnly(), "The verification profile is read-only"),
                    () -> assertEquals(List.of(Profile.VERIFICATION),
                            List.of(Profile.values()).stream().filter(Profile::readOnly).toList(),
                            "No other profile is read-only"));
        }
    }

    @Nested
    @DisplayName("the previous task's end snapshot")
    class PreviousEnd {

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

        private PlanTaskRecord stored(String taskId) throws IOException {
            var file = scope.resolve(PlanTaskWriter.storePath(taskId));
            return PlanTaskCodec.read(file, Files.readAllBytes(file));
        }

        private void open() throws IOException {
            scope = JournalScope.plan(base, "project-" + CoreGenerators.lowerCaseWords(3, 10).next(),
                    "plan-" + CoreGenerators.lowerCaseWords(3, 10).next());
            Files.createDirectories(scope.journalFile().getParent());
            Files.createDirectories(scope.pathBase().resolve("tasks"));
            locks = new RecordingLockManager();
        }

        @Test
        @DisplayName("is read back from the persisted records, so the second task's diff survives a restart")
        void isReadBackFromThePersistedRecords() throws Exception {
            open();
            var digestA = digest();
            var first = task("TASK-001", Status.IN_PROGRESS).build();
            var second = task("TASK-002", Status.IN_PROGRESS).build();
            commit(transaction -> {
                transaction.replace(PlanTaskWriter.storePath("TASK-001"), PlanTaskCodec.write(first));
                transaction.replace(PlanTaskWriter.storePath("TASK-002"), PlanTaskCodec.write(second));
            });
            var endOfFirst = TaskSnapshot.measured(List.of(new Entry(pathA, digestA)), at);
            commit(transaction -> PlanTaskWriter.end(transaction, first, first.complete(endOfFirst),
                    List.of(first, second)));

            var restarted = List.of(stored("TASK-001"), stored("TASK-002"));
            var previous = PlanTaskRecord.previousEndSnapshot(restarted, "TASK-002");
            var endOfSecond = TaskSnapshot.measured(List.of(new Entry(pathA, digestA), new Entry(pathB, digest())),
                    at.plusSeconds(60));

            assertAll("After the restart",
                    () -> assertEquals(Optional.of(endOfFirst), previous,
                            "The previous end is the first task's snapshot"),
                    () -> assertEquals(Optional.of(List.of(pathB)),
                            endOfSecond.changedPathsSince(previous.orElseThrow()),
                            "The second task's paths exclude the first's"),
                    () -> assertTrue(PlanTaskRecord.previousEndSnapshot(restarted, "TASK-001").isEmpty(),
                            "The first task is measured against the base"));
        }

        @Test
        @DisplayName("is the one taken last, and never the asked task's own")
        void isTheLatestOfTheOtherTasks() {
            var early = TaskSnapshot.measured(List.of(), at);
            var late = TaskSnapshot.measured(List.of(new Entry(pathA, null)), at.plusSeconds(60));
            var own = TaskSnapshot.measured(List.of(new Entry(pathB, null)), at.plusSeconds(120));
            var tasks = List.of(
                    task("TASK-001", Status.COMPLETED).snapshot(new Snapshots(null, late)).build(),
                    task("TASK-002", Status.COMPLETED).snapshot(new Snapshots(null, early)).build(),
                    task("TASK-003", Status.COMPLETED).snapshot(new Snapshots(null, own)).build(),
                    task("TASK-004", Status.PENDING).build());

            assertEquals(Optional.of(late), PlanTaskRecord.previousEndSnapshot(tasks, "TASK-003"),
                    "The latest end of another task is the previous");
        }

        @Test
        @DisplayName("is written once: a task already completed or changed in the store is not completed again")
        void completionIsWrittenOnce() throws Exception {
            open();
            var inProgress = task("TASK-001", Status.IN_PROGRESS).build();
            commit(transaction -> transaction.replace(PlanTaskWriter.storePath("TASK-001"),
                    PlanTaskCodec.write(inProgress)));
            var end = TaskSnapshot.measured(List.of(new Entry(pathA, digest())), at);
            var results = new ArrayList<Optional<PlanTaskRecord>>();

            var absent = task("TASK-009", Status.IN_PROGRESS).build();
            commit(transaction -> results.add(PlanTaskWriter.end(transaction, inProgress, inProgress.complete(end),
                    List.of(inProgress))));
            commit(transaction -> {
                results.add(PlanTaskWriter.end(transaction, inProgress,
                        inProgress.complete(TaskSnapshot.measured(List.of(), at.plusSeconds(60))),
                        List.of(inProgress)));
                results.add(PlanTaskWriter.end(transaction, absent, absent.complete(end), List.of(absent)));
                transaction.replace(PlanTaskWriter.storePath("TASK-010"),
                        PlanTaskCodec.write(task("TASK-010", Status.PENDING).build()));
            });

            assertAll("The completion",
                    () -> assertEquals(Status.COMPLETED, results.getFirst().orElseThrow().status(),
                            "The first completion is staged"),
                    () -> assertTrue(results.get(1).isEmpty(), "The second completion stages nothing"),
                    () -> assertTrue(results.get(2).isEmpty(), "An absent record is not completed"),
                    () -> assertEquals(Optional.of(end), stored("TASK-001").endSnapshot(),
                            "The stored end snapshot is the first one"));
        }
    }
}
