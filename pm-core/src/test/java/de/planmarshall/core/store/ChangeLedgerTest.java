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
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.SchemaValidation;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.ChangeLedgerRecord.ChangeOrigin;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The change ledger (Store Schemas § Change Ledger Record): the append-only rows a freshness gate reads, each carrying
 * the working-tree digest it was observed on, or the failure of the git invocation that could not measure one, written
 * through the scope's transaction and covered by its sidecar.
 */
@EnableGeneratorController
@DisplayName("Change ledger")
class ChangeLedgerTest {

    // contract: a worktree hash is 64 hex digits; the fixed value only has to be well formed
    private static final String DIGEST = "a".repeat(64);
    // contract: a commit id is 40 hex digits; the fixed value only has to be well formed
    private static final String COMMIT = "b".repeat(40);

    @TempDir
    Path base;

    /** The store scope: a generated slug no assertion compares. */
    private String project;
    private Instant recordedAt;
    private Clock clock;
    private String plan;
    private String otherPlan;
    private String taskId;
    private String deliverableId;
    private JournalScope scope;
    private Path file;
    private ChangeLedger ledger;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createLedger() throws Exception {
        recordedAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        clock = Clock.fixed(Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next()),
                ZoneOffset.UTC);
        plan = "plan-" + CoreGenerators.lowerCaseWords(3, 10).next();
        otherPlan = "other-" + CoreGenerators.lowerCaseWords(3, 10).next();
        project = "project-" + CoreGenerators.lowerCaseWords(3, 10).next();
        taskId = "TASK-" + Generators.integers(1, 999).next();
        deliverableId = "D" + Generators.integers(1, 99).next();
        scope = JournalScope.plan(base, project, plan);
        Files.createDirectories(scope.journalFile().getParent());
        file = scope.resolve(ChangeLedger.FILE_NAME);
        ledger = new ChangeLedger(scope);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    /** Opens the scope's transaction, hands it to the write and commits it. */
    private void commit(Consumer<ScopeTransaction> write) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, scope, audit, clock);
            write.accept(scopeTransaction);
            scopeTransaction.commit();
        }
    }

    private void append(ChangeLedgerRecord row) {
        commit(transaction -> ledger.append(transaction, row));
    }

    private ScopeIntegrity.Verification verify(String relativePath) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            return ScopeIntegrity.verify(transaction, scope, relativePath, audit);
        }
    }

    private ChangeLedgerRecord changeRow() {
        return ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).changedPaths(List.of("a.txt"))
                .commitSha(COMMIT).changeOrigin(ChangeOrigin.PLAN_CHANGE).recordedAt(recordedAt).build();
    }

    private static ChangeLedgerRecord value(JsonlStoreFile.Entry<ChangeLedgerRecord> entry) {
        return switch (entry) {
            case JsonlStoreFile.Accepted<ChangeLedgerRecord> accepted -> accepted.value();
            case JsonlStoreFile.Refused<ChangeLedgerRecord> refused -> throw new AssertionError(refused.refusal());
        };
    }

    @Nested
    @DisplayName("a row")
    class Row {

        @Test
        @DisplayName("is appended with others in one transaction, in their order, and an empty append is refused")
        void appendedTogether() {
            var change = changeRow();
            var committed = change.toBuilder().kind(Kind.COMMIT).changedPaths(List.of()).changeOrigin(null).build();

            commit(transaction -> ledger.appendAll(transaction, List.of(change, committed)));

            assertAll(
                    () -> assertEquals(List.of(change, committed),
                            ledger.read().stream().map(ChangeLedgerTest::value).toList(),
                            "both rows are read back in their order"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> commit(transaction -> ledger.appendAll(transaction, List.of())),
                            "an append without a row is refused"));
        }

        @Test
        @DisplayName("is appended and read back, in the order of the append")
        void roundTrip() {
            append(changeRow());
            append(changeRow().toBuilder().changedPaths(List.of("b.txt")).build());

            var entries = ledger.read();

            assertAll("The rows are read back in append order",
                    () -> assertEquals(2, entries.size(),
                            "Both appended rows are read back"),
                    () -> assertEquals(changeRow(), value(entries.getFirst()),
                            "The first row is the first append"),
                    () -> assertEquals(List.of("b.txt"), value(entries.getLast()).changedPaths(),
                            "The last row carries its own changed path"),
                    () -> assertTrue(Files.readString(file).endsWith("\n"),
                            "The ledger file ends with a newline"));
        }

        @Test
        @DisplayName("of an unavailable digest carries how the git invocation failed")
        void unavailable() {
            var failure = new WorktreeShaFailure(List.of("git", "status"), WorktreeShaFailure.FailureKind.EXIT_CODE,
                    128, null);

            var row = ChangeLedgerRecord.builder().kind(Kind.JOB).worktreeSha("unavailable")
                    .worktreeShaVersion(1).worktreeShaFailure(failure).recordedAt(recordedAt).build();
            append(row);

            assertEquals(failure, value(ledger.read().getFirst()).worktreeShaFailure(),
                    "The row carries how the git invocation failed");
        }

        @Test
        @DisplayName("a build row names the gate it proves")
        void buildRow() {
            var row = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST).worktreeShaVersion(1)
                    .gateKind("quality-gate").buildSystem("maven").outcome(Outcome.SUCCEEDED).durationMs(1200L)
                    .jobId("b-0123456789abcdef").recordedAt(recordedAt).build();

            append(row);

            assertEquals(row, value(ledger.read().getFirst()),
                    "The build row round-trips with its gate and outcome");
        }

        @Test
        @DisplayName("a build row carries the head, the dirty paths, the test files and the failed tests")
        void buildRowDerivedFacts() {
            var testPath = "pm-core/src/test/java/" + Generators.letterStrings(3, 10).next() + ".java";
            var dirtyPath = "pm-core/src/main/java/" + Generators.letterStrings(3, 10).next() + ".java";
            var failedTest = Generators.letterStrings(3, 12).next();
            var testFile = new ChangeLedgerRecord.TestFile(testPath, "c".repeat(64));
            var row = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST).worktreeShaVersion(1)
                    .gateKind("verify").buildSystem("maven").outcome(Outcome.SUCCEEDED).head(COMMIT)
                    .dirtyPaths(List.of(dirtyPath)).testFiles(List.of(testFile))
                    .failedTests(List.of(failedTest)).recordedAt(recordedAt).build();

            append(row);

            var read = value(ledger.read().getFirst());
            assertAll("The build row carries the facts the gate derives from",
                    () -> assertEquals(COMMIT, read.head(), "the head should round-trip"),
                    () -> assertEquals(List.of(dirtyPath), read.dirtyPaths(), "the dirty paths should round-trip"),
                    () -> assertEquals(List.of(testFile), read.testFiles(), "the test files should round-trip"),
                    () -> assertEquals(List.of(failedTest), read.failedTests(), "the failed tests should round-trip"),
                    () -> assertEquals(row, read, "the build row should read back equal"));
        }

        @Test
        @DisplayName("a baseline-red row carries its proof and its expectation")
        void baselineRedRow() {
            var baseline = new ChangeLedgerRecord.Baseline("verify", COMMIT, COMMIT,
                    ChangeLedgerRecord.Baseline.ProofSource.CI_BASE_RESULT, DIGEST, List.of(DIGEST));
            var row = ChangeLedgerRecord.builder().kind(Kind.BASELINE_RED).worktreeSha(DIGEST).worktreeShaVersion(1)
                    .gateKind("verify").buildSystem("maven").outcome(Outcome.FAILED)
                    .expect(ChangeLedgerRecord.Expect.RED)
                    .expectResult(ChangeLedgerRecord.ExpectResult.EXPECTED_RED).baseline(baseline)
                    .deliverableId(deliverableId).durationMs(0L).recordedAt(recordedAt).build();

            append(row);

            assertEquals(row, value(ledger.read().getFirst()),
                    "The baseline-red row round-trips with its proof");
        }

        @Test
        @DisplayName("a task-diff row carries its task and its paths")
        void taskDiffRow() {
            var row = ChangeLedgerRecord.builder().kind(Kind.TASK_DIFF).worktreeSha(DIGEST).worktreeShaVersion(1)
                    .taskId(taskId).changedPaths(List.of("a.txt", "b.txt")).recordedAt(recordedAt).build();

            append(row);

            assertEquals(row, value(ledger.read().getFirst()),
                    "The task-diff row round-trips with its task and paths");
        }
    }

    @Nested
    @DisplayName("the scope transaction")
    class ScopeTransactionWrite {

        @Test
        @DisplayName("an appended line has a sidecar entry, as every store of the scope's transactions")
        void sidecarEntry() {
            append(changeRow());

            var digest = DigestSidecar.load(scope.sidecarFile()).digest(ChangeLedger.FILE_NAME);

            assertAll("The appended line has its sidecar entry",
                    () -> assertEquals(Optional.of(StoreDigest.of(Files.readAllBytes(file))), digest,
                            "The sidecar digest is the digest of the ledger"),
                    () -> assertFalse(Files.exists(scope.journalFile()), "the journal is closed"));
        }

        @Test
        @DisplayName("an out-of-band edit of the ledger is a Mismatch of the integrity check")
        void outOfBandEdit() throws Exception {
            append(changeRow());
            var recorded = DigestSidecar.load(scope.sidecarFile()).digest(ChangeLedger.FILE_NAME).orElseThrow();
            var edited = Files.readAllBytes(file);
            edited[edited.length - 2] = ' ';
            Files.write(file, edited);

            var outcome = verify(ChangeLedger.FILE_NAME);

            assertEquals(new ScopeIntegrity.Mismatch(ChangeLedger.FILE_NAME, recorded, StoreDigest.of(edited)),
                    outcome,
                    "The edited ledger is a mismatch of the integrity check");
        }

        @Test
        @DisplayName("a transaction of another scope is refused")
        void otherScope() throws Exception {
            var other = JournalScope.plan(base, project, otherPlan);
            Files.createDirectories(other.journalFile().getParent());

            assertThrows(IllegalArgumentException.class, () -> appendInTransactionOf(other),
                    "A transaction of another scope is refused");
        }

        /** Appends this ledger's row in a transaction of another scope. */
        private void appendInTransactionOf(JournalScope other) {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(other.lockKey());
                var scopeTransaction = ScopeTransaction.open(transaction, other, audit, clock);
                ledger.append(scopeTransaction, changeRow());
            }
        }
    }

    @Nested
    @DisplayName("the schema")
    class Schema {

        @Test
        @DisplayName("ties an unavailable digest to its failure and a baseline to the baseline_red kind")
        void refusals() {
            var unavailableWithoutFailure = ChangeLedgerRecord.builder().kind(Kind.JOB)
                    .worktreeSha("unavailable").worktreeShaVersion(1).recordedAt(recordedAt);
            var failureWithDigest = ChangeLedgerRecord.builder().kind(Kind.JOB).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).worktreeShaFailure(new WorktreeShaFailure(List.of("git", "status"),
                    WorktreeShaFailure.FailureKind.SIGNAL, null, 9))
                    .recordedAt(recordedAt);
            var taskDiffWithoutTask = ChangeLedgerRecord.builder().kind(Kind.TASK_DIFF).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).recordedAt(recordedAt);
            var taskOnAnotherKind = ChangeLedgerRecord.builder().kind(Kind.JOB).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).taskId(taskId).recordedAt(recordedAt);

            assertAll("A row outside its kind's shape is refused",
                    () -> assertThrows(IllegalArgumentException.class, unavailableWithoutFailure::build,
                            "An unavailable digest needs its failure"),
                    () -> assertThrows(IllegalArgumentException.class, failureWithDigest::build,
                            "A failure needs an unavailable digest"),
                    () -> assertThrows(IllegalArgumentException.class, taskDiffWithoutTask::build,
                            "A task-diff row needs its task"),
                    () -> assertThrows(IllegalArgumentException.class, taskOnAnotherKind::build,
                            "Only a task-diff row may name a task"));
        }

        @Test
        @DisplayName("refuses a broken digest, version, gate, job, commit, duration and baseline")
        void moreRefusals() {
            var badSha = ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha("not-a-digest")
                    .worktreeShaVersion(1).recordedAt(recordedAt);
            var badVersion = ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                    .worktreeShaVersion(2).recordedAt(recordedAt);
            var badGate = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST).worktreeShaVersion(1)
                    .gateKind("clean").recordedAt(recordedAt);
            var badJob = ChangeLedgerRecord.builder().kind(Kind.JOB).worktreeSha(DIGEST).worktreeShaVersion(1)
                    .jobId("x-0123456789abcdef").recordedAt(recordedAt);
            var probeJob = ChangeLedgerRecord.builder().kind(Kind.JOB).worktreeSha(DIGEST).worktreeShaVersion(1)
                    .jobId("v-0123456789abcdef").recordedAt(recordedAt);
            var badCommit = ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).commitSha("abc").recordedAt(recordedAt);
            var badDuration = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).durationMs(-1L).recordedAt(recordedAt);
            var baselineOnAnotherKind = ChangeLedgerRecord.builder().kind(Kind.JOB).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).recordedAt(recordedAt)
                    .baseline(new ChangeLedgerRecord.Baseline("verify", COMMIT, COMMIT,
                            ChangeLedgerRecord.Baseline.ProofSource.LOCAL_MERGE_BASE_BUILD, DIGEST, List.of(DIGEST)));
            var mismatchedBaselineGate = ChangeLedgerRecord.builder().kind(Kind.BASELINE_RED).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).gateKind("verify").buildSystem("maven").recordedAt(recordedAt)
                    .baseline(new ChangeLedgerRecord.Baseline("compile", COMMIT, COMMIT,
                            ChangeLedgerRecord.Baseline.ProofSource.LOCAL_MERGE_BASE_BUILD, DIGEST, List.of(DIGEST)));

            assertAll("A malformed row member is refused",
                    () -> assertThrows(IllegalArgumentException.class, badSha::build,
                            "A worktree sha that is no digest is refused"),
                    () -> assertThrows(IllegalArgumentException.class, badVersion::build,
                            "An unknown worktree sha version is refused"),
                    () -> assertThrows(IllegalArgumentException.class, badGate::build,
                            "A gate kind outside the vocabulary is refused"),
                    () -> assertThrows(IllegalArgumentException.class, badJob::build,
                            "A job id outside its grammar is refused"),
                    () -> assertThrows(IllegalArgumentException.class, probeJob::build,
                            "A probe job id is refused in the change ledger"),
                    () -> assertThrows(IllegalArgumentException.class, badCommit::build,
                            "A commit sha that is no digest is refused"),
                    () -> assertThrows(IllegalArgumentException.class, badDuration::build,
                            "A negative duration is refused"),
                    () -> assertThrows(IllegalArgumentException.class, baselineOnAnotherKind::build,
                            "Only a baseline-red row may carry a baseline"),
                    () -> assertThrows(IllegalArgumentException.class, mismatchedBaselineGate::build,
                            "A baseline-red row refuses a proof for another gate"));
        }

        @Test
        @DisplayName("refuses a head that is no commit and a test-file digest that is no SHA-256")
        @SuppressWarnings("java:S5778")
        // each assertThrows lambda builds the value under test, by design
        void derivedFactRefusals() {
            var testPath = Generators.letterStrings(3, 10).next() + ".java";
            assertAll("A malformed derived fact is refused",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST)
                                    .worktreeShaVersion(1).head("abc").recordedAt(recordedAt).build(),
                            "A head that is no commit is refused"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST)
                                    .worktreeShaVersion(1)
                                    .testFiles(List.of(new ChangeLedgerRecord.TestFile(testPath, "d".repeat(63))))
                                    .recordedAt(recordedAt).build(),
                            "A test-file digest that is no SHA-256 is refused"));
        }

        @Test
        @DisplayName("the codec refuses a test file without its digest and one with an undeclared member")
        @SuppressWarnings("java:S5778")
        // each assertThrows lambda invokes the codec under test, by design
        void malformedTestFileDocument() {
            var testPath = Generators.letterStrings(3, 10).next() + ".java";
            var written = new String(ChangeLedgerCodec.write(ChangeLedgerRecord.builder().kind(Kind.BUILD)
                    .worktreeSha(DIGEST).worktreeShaVersion(1)
                    .testFiles(List.of(new ChangeLedgerRecord.TestFile(testPath, "c".repeat(64))))
                    .recordedAt(recordedAt).build()), UTF_8);
            var withoutDigest = written.replace(",\"diff_digest\":\"" + "c".repeat(64) + "\"", "");
            var undeclared = written.replace("\"diff_digest\":", "\"extra\":null,\"diff_digest\":");

            assertAll("A malformed test file is refused by the codec",
                    () -> assertEquals(StoreRefusal.Outcome.UNREADABLE,
                            assertThrows(StoreRefusal.class,
                                    () -> ChangeLedgerCodec.read(Path.of("change-ledger.jsonl"),
                                            withoutDigest.getBytes(UTF_8)),
                                    "a test file without its digest should be refused").outcome(),
                            "a test file without its digest is refused"),
                    () -> assertEquals(StoreRefusal.Outcome.UNREADABLE,
                            assertThrows(StoreRefusal.class,
                                    () -> ChangeLedgerCodec.read(Path.of("change-ledger.jsonl"),
                                            undeclared.getBytes(UTF_8)),
                                    "an undeclared test-file member should be refused").outcome(),
                            "an undeclared member of a test file is refused"));
        }

        private static final String SCHEMA_RESOURCE =
                "de/planmarshall/core/store/change-ledger-record.schema.json";

        private ChangeLedgerRecord buildRow() {
            var testPath = "pm-core/src/test/java/" + Generators.letterStrings(3, 10).next() + ".java";
            return ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST).worktreeShaVersion(1)
                    .gateKind("verify").buildSystem("maven").outcome(Outcome.SUCCEEDED).head(COMMIT)
                    .dirtyPaths(List.of("dirty-" + Generators.letterStrings(3, 8).next() + ".java"))
                    .testFiles(List.of(new ChangeLedgerRecord.TestFile(testPath, "c".repeat(64))))
                    .failedTests(List.of("failure-" + Generators.letterStrings(3, 8).next()))
                    .recordedAt(recordedAt).build();
        }

        private static Map<String, Object> document(ChangeLedgerRecord row) {
            var document = new LinkedHashMap<String, Object>();
            SchemaParity.document(ChangeLedgerCodec.write(row)).forEach((name, value) ->
                    document.put(String.valueOf(name), value));
            return document;
        }

        private static ChangeLedgerRecord read(byte[] bytes) {
            return ChangeLedgerCodec.read(Path.of("change-ledger.jsonl"), bytes);
        }

        private static List<?> schemaErrors(Map<String, Object> document) {
            var schema = SchemaValidation.compile(SchemaParity.text(SchemaParity.load(SCHEMA_RESOURCE)));
            return SchemaValidation.validate(schema, SchemaParity.text(document));
        }

        @Test
        @DisplayName("modules are refused on a kind outside build and baseline_red")
        @SuppressWarnings("java:S5778")
        // each assertThrows lambda builds the value under test, by design
        void modulesRefusedOnOtherKinds() {
            var schemaDocument = document(ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).commitSha(COMMIT).changeOrigin(ChangeOrigin.PLAN_CHANGE)
                    .recordedAt(recordedAt).build());
            var withModules = withList(schemaDocument, "modules", List.of("pm-core"));

            assertAll("modules on another kind",
                    () -> assertEquals(List.of("pm-core"),
                            buildRowWith(builder -> builder.modules(List.of("pm-core"))).modules(),
                            "a build row accepts its module scope"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                                    .worktreeShaVersion(1).modules(List.of("pm-core")).recordedAt(recordedAt).build(),
                            "the record refuses modules on a change row"),
                    () -> assertThrows(StoreRefusal.class, () -> read(writeDocument(withModules)),
                            "the codec refuses modules on a change row"),
                    () -> assertEquals(List.of(), schemaErrors(schemaDocument),
                            "the unmutated change row validates"),
                    () -> assertFalse(schemaErrors(withModules).isEmpty(),
                            "the schema refuses modules on a change row"));
        }

        @Test
        @DisplayName("blank and duplicate modules are refused by record, codec and schema")
        @SuppressWarnings("java:S5778")
        // each assertThrows lambda builds the value under test, by design
        void blankAndDuplicateModulesRefused() {
            var document = withList(document(buildRow()), "modules", List.of("pm-core"));
            var blank = withList(document, "modules", List.of(" "));
            var duplicate = withList(document, "modules", List.of("pm-core", "pm-core"));

            assertAll("blank and duplicate modules",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> buildRowWith(builder -> builder.modules(List.of(" "))),
                            "the record refuses a blank module"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> buildRowWith(builder -> builder.modules(List.of("pm-core", "pm-core"))),
                            "the record refuses a duplicate module"),
                    () -> assertThrows(StoreRefusal.class, () -> read(writeDocument(blank)),
                            "the codec refuses a blank module"),
                    () -> assertThrows(StoreRefusal.class, () -> read(writeDocument(duplicate)),
                            "the codec refuses a duplicate module"),
                    () -> assertFalse(schemaErrors(blank).isEmpty(), "the schema refuses a blank module"),
                    () -> assertFalse(schemaErrors(duplicate).isEmpty(),
                            "the schema refuses a duplicate module"));
        }

        @Test
        @DisplayName("a non-build row carrying a build-only member is refused by record, codec and schema")
        @SuppressWarnings("java:S5778")
        // each assertThrows lambda builds the value under test, by design
        void nonBuildRowsRefuseBuildOnlyMembers() {
            var schemaDocument = document(ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).commitSha(COMMIT).changeOrigin(ChangeOrigin.PLAN_CHANGE)
                    .recordedAt(recordedAt).build());
            var withHead = new LinkedHashMap<>(schemaDocument);
            withHead.put("head", COMMIT);
            var withDirty = new LinkedHashMap<>(schemaDocument);
            withDirty.put("dirty_paths", List.of("a.txt"));
            var withTestFiles = new LinkedHashMap<>(schemaDocument);
            withTestFiles.put("test_files", List.of(Map.of("path", "A.java", "diff_digest", "c".repeat(64))));
            var withFailed = new LinkedHashMap<>(schemaDocument);
            withFailed.put("failed_tests", List.of("A.java:failed"));

            assertAll("build-only members are refused on another kind",
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                                    .worktreeShaVersion(1).head(COMMIT).recordedAt(recordedAt).build(),
                            "the record refuses head on a change row"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                                    .worktreeShaVersion(1).dirtyPaths(List.of("a.txt")).recordedAt(recordedAt).build(),
                            "the record refuses dirty_paths on a change row"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                                    .worktreeShaVersion(1)
                                    .testFiles(List.of(new ChangeLedgerRecord.TestFile("A.java", "c".repeat(64))))
                                    .recordedAt(recordedAt).build(),
                            "the record refuses test_files on a change row"),
                    () -> assertThrows(IllegalArgumentException.class,
                            () -> ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(DIGEST)
                                    .worktreeShaVersion(1).failedTests(List.of("A.java:failed"))
                                    .recordedAt(recordedAt).build(),
                            "the record refuses failed_tests on a change row"),
                    () -> assertThrows(StoreRefusal.class, () -> read(writeDocument(withHead)),
                            "the codec refuses head on a change row"),
                    () -> assertThrows(StoreRefusal.class, () -> read(writeDocument(withDirty)),
                            "the codec refuses dirty_paths on a change row"),
                    () -> assertThrows(StoreRefusal.class, () -> read(writeDocument(withTestFiles)),
                            "the codec refuses test_files on a change row"),
                    () -> assertThrows(StoreRefusal.class, () -> read(writeDocument(withFailed)),
                            "the codec refuses failed_tests on a change row"),
                    () -> assertEquals(List.of(), schemaErrors(schemaDocument),
                            "an unmutated change row validates against the schema"),
                    () -> assertFalse(schemaErrors(withHead).isEmpty(), "the schema refuses head on a change row"),
                    () -> assertFalse(schemaErrors(withDirty).isEmpty(),
                            "the schema refuses dirty_paths on a change row"),
                    () -> assertFalse(schemaErrors(withTestFiles).isEmpty(),
                            "the schema refuses test_files on a change row"),
                    () -> assertFalse(schemaErrors(withFailed).isEmpty(),
                            "the schema refuses failed_tests on a change row"));
        }

        @Test
        @DisplayName("a canonical gate row without build_system and a ci_check row with one are refused")
        @SuppressWarnings("java:S5778")
        // each assertThrows lambda builds the value under test, by design
        void buildSystemIsTiedToTheKindOfGate() {
            var canonicalWithout = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).gateKind("quality-gate").outcome(Outcome.SUCCEEDED)
                    .recordedAt(recordedAt);
            var ciCheckWith = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).gateKind("ci_check:build").buildSystem("maven")
                    .outcome(Outcome.SUCCEEDED).recordedAt(recordedAt);
            var canonicalDocument = withField(document(buildRow()), "gate_kind", "quality-gate");
            canonicalDocument.put("build_system", null);
            var ciDocument = withField(document(buildRow()), "gate_kind", "ci_check:build");
            ciDocument.put("build_system", "maven");

            assertAll("build_system belongs to a canonical gate alone",
                    () -> assertThrows(IllegalArgumentException.class, canonicalWithout::build,
                            "the record refuses a canonical gate row without build_system"),
                    () -> assertThrows(IllegalArgumentException.class, ciCheckWith::build,
                            "the record refuses a ci_check row with build_system"),
                    () -> assertThrows(StoreRefusal.class, () -> read(writeDocument(canonicalDocument)),
                            "the codec refuses a canonical gate row without build_system"),
                    () -> assertThrows(StoreRefusal.class, () -> read(writeDocument(ciDocument)),
                            "the codec refuses a ci_check row with build_system"),
                    () -> assertFalse(schemaErrors(canonicalDocument).isEmpty(),
                            "the schema refuses a canonical gate row without build_system"),
                    () -> assertFalse(schemaErrors(ciDocument).isEmpty(),
                            "the schema refuses a ci_check row with build_system"),
                    () -> assertEquals(List.of(), schemaErrors(document(buildRow())),
                            "an unmutated canonical row validates"));
        }

        private static Map<String, Object> withField(Map<String, Object> document, String name, Object value) {
            var copy = new LinkedHashMap<>(document);
            copy.put(name, value);
            return copy;
        }

        @Test
        @DisplayName("blank and duplicate paths are refused by record, codec and schema")
        void blankAndDuplicatePathsRefused() {
            var path = "pm-core/src/test/java/" + Generators.letterStrings(3, 10).next() + ".java";
            var digestA = "a".repeat(64);
            var digestB = "b".repeat(64);
            var row = buildRow();
            var document = document(row);
            var blankDirty = withList(document, "dirty_paths", List.of(" "));
            var duplicateDirty = withList(document, "dirty_paths", List.of("a.txt", "a.txt"));
            var blankFailed = withList(document, "failed_tests", List.of(" "));
            var duplicateFailed = withList(document, "failed_tests", List.of("f:one", "f:one"));
            var blankTestFile = withList(document, "test_files",
                    List.of(Map.of("path", " ", "diff_digest", digestA)));
            var duplicateTestFile = withList(document, "test_files",
                    List.of(Map.of("path", path, "diff_digest", digestA),
                            Map.of("path", path, "diff_digest", digestA)));
            var samePathDifferentDigest = withList(document, "test_files",
                    List.of(Map.of("path", path, "diff_digest", digestA),
                            Map.of("path", path, "diff_digest", digestB)));

            assertRecordRefusals(path, digestA, digestB);
            assertCodecRefusals(blankDirty, duplicateDirty, blankFailed, duplicateFailed, blankTestFile,
                    duplicateTestFile, samePathDifferentDigest);
            assertSchemaRefusals(blankDirty, duplicateDirty, blankFailed, duplicateFailed, blankTestFile,
                    duplicateTestFile);
        }

        private void assertRecordRefusals(String path, String digestA, String digestB) {
            assertAll("the record refuses blank and duplicate paths",
                    () -> assertThrows(IllegalArgumentException.class, () -> buildRowWith(
                            builder -> builder.dirtyPaths(List.of(" "))), "the record refuses a blank dirty path"),
                    () -> assertThrows(IllegalArgumentException.class, () -> buildRowWith(
                                    builder -> builder.dirtyPaths(List.of("a.txt", "a.txt"))),
                            "the record refuses a duplicate dirty path"),
                    () -> assertThrows(IllegalArgumentException.class, () -> buildRowWith(
                                    builder -> builder.failedTests(List.of(" "))),
                            "the record refuses a blank failed test"),
                    () -> assertThrows(IllegalArgumentException.class, () -> buildRowWith(
                                    builder -> builder.failedTests(List.of("f:one", "f:one"))),
                            "the record refuses a duplicate failed test"),
                    () -> assertThrows(IllegalArgumentException.class, () -> buildRowWith(
                                    builder -> builder.testFiles(
                                            List.of(new ChangeLedgerRecord.TestFile(" ", digestA)))),
                            "the record refuses a blank test-file path"),
                    () -> assertThrows(IllegalArgumentException.class, () -> buildRowWith(
                                    builder -> builder.testFiles(List.of(new ChangeLedgerRecord.TestFile(path, digestA),
                                            new ChangeLedgerRecord.TestFile(path, digestA)))),
                            "the record refuses a duplicate test-file path"),
                    () -> assertThrows(IllegalArgumentException.class, () -> buildRowWith(
                                    builder -> builder.testFiles(List.of(new ChangeLedgerRecord.TestFile(path, digestA),
                                            new ChangeLedgerRecord.TestFile(path, digestB)))),
                            "the record refuses one test path with two digests"));
        }

        private static void assertCodecRefusals(Map<String, Object> blankDirty, Map<String, Object> duplicateDirty,
                Map<String, Object> blankFailed, Map<String, Object> duplicateFailed,
                Map<String, Object> blankTestFile, Map<String, Object> duplicateTestFile,
                Map<String, Object> samePathDifferentDigest) {
            var blankDirtyBytes = writeDocument(blankDirty);
            var duplicateDirtyBytes = writeDocument(duplicateDirty);
            var blankFailedBytes = writeDocument(blankFailed);
            var duplicateFailedBytes = writeDocument(duplicateFailed);
            var blankTestFileBytes = writeDocument(blankTestFile);
            var duplicateTestFileBytes = writeDocument(duplicateTestFile);
            var samePathDifferentDigestBytes = writeDocument(samePathDifferentDigest);
            assertAll("the codec refuses blank and duplicate paths",
                    () -> assertThrows(StoreRefusal.class, () -> read(blankDirtyBytes),
                            "the codec refuses a blank dirty path"),
                    () -> assertThrows(StoreRefusal.class, () -> read(duplicateDirtyBytes),
                            "the codec refuses a duplicate dirty path"),
                    () -> assertThrows(StoreRefusal.class, () -> read(blankFailedBytes),
                            "the codec refuses a blank failed test"),
                    () -> assertThrows(StoreRefusal.class, () -> read(duplicateFailedBytes),
                            "the codec refuses a duplicate failed test"),
                    () -> assertThrows(StoreRefusal.class, () -> read(blankTestFileBytes),
                            "the codec refuses a blank test-file path"),
                    () -> assertThrows(StoreRefusal.class, () -> read(duplicateTestFileBytes),
                            "the codec refuses a duplicate test-file path"),
                    () -> assertThrows(StoreRefusal.class, () -> read(samePathDifferentDigestBytes),
                            "the codec refuses one test path with two digests"));
        }

        private static void assertSchemaRefusals(Map<String, Object> blankDirty, Map<String, Object> duplicateDirty,
                Map<String, Object> blankFailed, Map<String, Object> duplicateFailed,
                Map<String, Object> blankTestFile, Map<String, Object> duplicateTestFile) {
            assertAll("the schema refuses blank and duplicate paths",
                    () -> assertFalse(schemaErrors(blankDirty).isEmpty(), "the schema refuses a blank dirty path"),
                    () -> assertFalse(schemaErrors(duplicateDirty).isEmpty(),
                            "the schema refuses a duplicate dirty path"),
                    () -> assertFalse(schemaErrors(blankFailed).isEmpty(), "the schema refuses a blank failed test"),
                    () -> assertFalse(schemaErrors(duplicateFailed).isEmpty(),
                            "the schema refuses a duplicate failed test"),
                    () -> assertFalse(schemaErrors(blankTestFile).isEmpty(),
                            "the schema refuses a blank test-file path"),
                    () -> assertFalse(schemaErrors(duplicateTestFile).isEmpty(),
                            "the schema refuses a duplicate test-file row"));
        }

        private static Map<String, Object> withList(Map<String, Object> document, String name, List<?> values) {
            var copy = new LinkedHashMap<>(document);
            copy.put(name, values);
            return copy;
        }

        private static byte[] writeDocument(Map<String, Object> document) {
            return SchemaParity.text(document).getBytes(UTF_8);
        }

        private ChangeLedgerRecord buildRowWith(
                Consumer<ChangeLedgerRecord.ChangeLedgerRecordBuilder> change) {
            var builder = ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(DIGEST)
                    .worktreeShaVersion(1).gateKind("verify").buildSystem("maven").outcome(Outcome.SUCCEEDED)
                    .head(COMMIT).recordedAt(recordedAt);
            change.accept(builder);
            return builder.build();
        }

        @Test
        @DisplayName("a line that does not parse stays in the ledger and is reported with its line number")
        void refusedLine() throws Exception {
            Files.writeString(file, "{\"format_version\":1,\"kind\":\"change\"}\n" + new String(
                    ChangeLedgerCodec.write(changeRow())) + "\n");

            var entries = ledger.read();

            assertAll("A line that does not parse stays in the ledger",
                    () -> assertInstanceOf(JsonlStoreFile.Refused.class, entries.getFirst(),
                            "The unparsable line is refused in place"),
                    () -> assertEquals(1L, entries.getFirst().line(),
                            "The refused line reports its line number"),
                    () -> assertInstanceOf(JsonlStoreFile.Accepted.class, entries.getLast(),
                            "The next line stays readable"));
        }

        @Test
        @DisplayName("a line whose version does not fit an int is refused, and the next line stays readable")
        void outOfRangeVersion() throws Exception {
            Files.writeString(file, "{\"format_version\":1,\"kind\":\"change\",\"worktree_sha\":\""
                    + DIGEST + "\",\"worktree_sha_version\":4294967296,"
                    + "\"recorded_at\":\"2026-10-22T10:00:00Z\"}\n"
                    + new String(ChangeLedgerCodec.write(changeRow()), UTF_8) + "\n", UTF_8);

            var entries = ledger.read();

            assertAll("An out-of-range version is refused line by line",
                    () -> assertInstanceOf(JsonlStoreFile.Refused.class, entries.getFirst(),
                            "The line with an out-of-range version is refused"),
                    () -> assertInstanceOf(JsonlStoreFile.Accepted.class, entries.getLast(),
                            "The next line stays readable"));
        }
    }

    @Nested
    @DisplayName("construction")
    class Construction {

        @Test
        @DisplayName("the workspace ledger is the workspace's change-ledger.jsonl")
        void workspacePath() {
            var workspace = JournalScope.workspace(base, project);

            assertAll("The workspace ledger sits in the workspace directory",
                    () -> assertEquals("workspace/change-ledger.jsonl", new ChangeLedger(workspace).storePath(),
                            "The store path is the workspace-relative one"),
                    () -> assertEquals(workspace.resolve("workspace/change-ledger.jsonl"),
                            new ChangeLedger(workspace).store(),
                            "The store file resolves below the workspace"));
        }

        @Test
        @DisplayName("the lesson store has no change ledger")
        void lessonStore() {
            var lessons = JournalScope.lessons(base, project);

            assertThrows(IllegalArgumentException.class, () -> new ChangeLedger(lessons),
                    "A lesson store has no change ledger");
        }
    }
}
