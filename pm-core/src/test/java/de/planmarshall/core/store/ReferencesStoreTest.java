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

import static org.easymock.EasyMock.createNiceMock;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link ReferencesStore} writes {@code references.json} through the plan's transaction: the initial record, the
 * refusal of a declared-file change once the plan's status shows that {@code outline.gate} passed, the one sanctioned
 * re-derive entry for its two callers, which changes the declared and the derived files only, and the realized capture
 * that leaves the declared and derived members unchanged.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
@DisplayName("References store")
class ReferencesStoreTest {

    @TempDir
    Path base;

    private RecordingLockManager locks;
    private JournalScope scope;
    private Clock clock;
    private ReferencesStore store;

    @BeforeEach
    void setUp() throws IOException {
        locks = new RecordingLockManager();
        clock = Clock.fixed(Instant.parse("2026-12-21T10:15:30Z"), ZoneOffset.UTC);
        scope = JournalScope.plan(base, "project-" + CoreGenerators.lowerCaseWords(2, 10).next(),
                "plan-" + CoreGenerators.lowerCaseWords(2, 10).next());
        Files.createDirectories(scope.journalFile().getParent());
        store = new ReferencesStore(scope);
    }

    private <T> T inTransaction(Function<ScopeTransaction, T> action) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, auditSink(), clock);
            var result = action.apply(write);
            if (result instanceof ReferencesStore.Written) {
                write.commit();
            }
            return result;
        }
    }

    private AuditSink auditSink() {
        return createNiceMock(AuditSink.class);
    }

    private ReferencesRecord references(List<String> declared) {
        return ReferencesRecord.builder()
                .declaredFiles(declared)
                .derivedFiles(Derived.empty())
                .unplannedChanges(List.of())
                .realizedFiles(List.of())
                .realizedRenames(List.of())
                .realizedState(RealizedState.notCaptured())
                .capturedChanges(null)
                .build();
    }

    private ReferencesRecord seed(List<String> declared) {
        var written = inTransaction(write -> store.write(write, references(declared)));
        return assertInstanceOf(ReferencesStore.Written.class, written, "The seed write should be accepted")
                .references();
    }

    private WorkflowStatus status(String phase, String state, long outlineLoopBacks) {
        return WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                .scopeType(JournalScopeType.PLAN).scopeId(scope.scopeId())
                .phase(phase).state(state).outlineLoopBacks(outlineLoopBacks).build();
    }

    private void writeStatus(WorkflowStatus status) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, auditSink(), clock);
            new WorkflowStatusStore(scope).write(write, status);
            write.commit();
        }
    }

    private static String path() {
        return "pm-core/src/main/java/" + Generators.letterStrings(4, 10).next() + ".java";
    }

    private static ReferencesRecord withRealizedFiles(ReferencesRecord references, List<String> realizedFiles) {
        return references.withRealized(realizedFiles, List.of(), references.realizedState());
    }

    @Test
    @DisplayName("writes the initial record and reads it back")
    void writesInitialRecord() {
        var seeded = seed(List.of(path()));

        assertAll("The initial record",
                () -> assertEquals(seeded, store.snapshot().orElseThrow(), "The record should read back"),
                () -> assertTrue(Files.exists(store.store()), "The store file should exist"));
    }

    // The phases and state ids are the contract: the values of status.schema.json and of the State Catalogue.
    @ParameterizedTest(name = "phase {0}, state {1}, outline loop-backs {2}")
    @CsvSource({
            "phase-4-plan, plan.derive-tasks, 0",
            "phase-5-execute, execute.worktree-init, 0",
            "phase-sanity-check, sanity.entry, 0",
            "phase-6-finalize, finalize.merge-sync, 0",
            "phase-3-outline, outline.review, 0",
            "phase-3-outline, outline.route-review, 0",
            "phase-3-outline, outline.deep, 1"
    })
    @DisplayName("refuses a declared-file change once the plan's status shows the gate passed")
    void refusesDeclaredChangeByPlanState(String phase, String state, long outlineLoopBacks) {
        var declared = path();
        seed(List.of(declared));
        writeStatus(status(phase, state, outlineLoopBacks));

        var refused = inTransaction(write -> store.write(write, references(List.of(declared, path()))));
        var accepted = inTransaction(write -> store.write(write,
                withRealizedFiles(references(List.of(declared)), List.of(path()))));

        assertAll("The declared-file refusal",
                () -> assertEquals("declared_files_immutable",
                        assertInstanceOf(ReferencesStore.Refused.class, refused,
                                "The change after the gate should be refused").detail(),
                        "The refusal should name the immutable files"),
                () -> assertEquals(List.of(declared), store.snapshot().orElseThrow().declaredFiles(),
                        "The stored declared files should be unchanged"),
                () -> assertInstanceOf(ReferencesStore.Written.class, accepted,
                        "A write keeping declared files should be accepted"));
    }

    @Test
    @DisplayName("refuses a declared-file change of a light plan back at authoring after a revise of its review")
    void refusesDeclaredChangeAfterReviewRevision() {
        var declared = path();
        seed(List.of(declared));
        // The phase and state are the contract: the authoring entry of the light lane in the State Catalogue.
        writeStatus(status("phase-3-outline", "outline.light", 0).toBuilder().outlineReviewRevisions(1).build());

        var refused = inTransaction(write -> store.write(write, references(List.of(declared, path()))));

        assertAll("The refusal after a review revision",
                () -> assertEquals("declared_files_immutable",
                        assertInstanceOf(ReferencesStore.Refused.class, refused,
                                "The change after the review should be refused").detail(),
                        "The refusal should name the immutable files"),
                () -> assertEquals(List.of(declared), store.snapshot().orElseThrow().declaredFiles(),
                        "The stored declared files should be unchanged"));
    }

    @Test
    @DisplayName("refuses a declared-file change of a deep plan back at authoring after a revise of its review")
    void refusesDeclaredChangeOfDeepPlanAfterReviewRevision() {
        var declared = path();
        seed(List.of(declared));
        // The phase and states are the contract: the review and the authoring state of the deep lane. The deep lane
        // charges no outline_review_revisions, so only the status member says that the gate has passed.
        var reviewed = status("phase-3-outline", "outline.review", 0);
        writeStatus(reviewed.toBuilder().state("outline.deep").build());

        var refused = inTransaction(write -> store.write(write, references(List.of(declared, path()))));

        assertAll("The refusal of the returned deep plan",
                () -> assertEquals("declared_files_immutable",
                        assertInstanceOf(ReferencesStore.Refused.class, refused,
                                "The change after the review should be refused").detail(),
                        "The refusal should name the immutable files"),
                () -> assertEquals(List.of(declared), store.snapshot().orElseThrow().declaredFiles(),
                        "The stored declared files should be unchanged"));
    }

    @Test
    @DisplayName("accepts a declared-file change of a deep plan that has not reached the gate (matched control)")
    void acceptsDeclaredChangeOfDeepPlanBeforeGate() {
        seed(List.of(path()));
        writeStatus(status("phase-3-outline", "outline.deep", 0));
        var changed = List.of(path(), path());

        var accepted = inTransaction(write -> store.write(write, references(changed)));

        assertAll("The write of the deep plan before the gate",
                () -> assertInstanceOf(ReferencesStore.Written.class, accepted,
                        "A change before the gate should be accepted"),
                () -> assertEquals(changed, store.snapshot().orElseThrow().declaredFiles(),
                        "The changed declared files should be stored"));
    }

    @Test
    @DisplayName("refuses a declared-file change while the outline review is a calling state of the call stack")
    void refusesDeclaredChangeInsideReviewCall() {
        var declared = path();
        seed(List.of(declared));
        // The state ids are the contract: the review state of the State Catalogue calls the decision sub-workflow.
        var golden = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.DOCUMENT).callStack().getFirst();
        var frame = WorkflowStatus.CallFrame.builder().callerWorkflowId("outline").callerStateId("outline.review")
                .subworkflowId("decision").entry(golden.entry()).boundArgs(Map.of()).argSources(Map.of())
                .commandId(golden.commandId()).correlationId(golden.correlationId()).pushedAt(golden.pushedAt())
                .build();
        writeStatus(status("phase-3-outline", "decision.ask", 0).withCallStack(List.of(frame)));

        var refused = inTransaction(write -> store.write(write, references(List.of(path()))));

        assertEquals("declared_files_immutable",
                assertInstanceOf(ReferencesStore.Refused.class, refused,
                        "The change behind the gate should be refused").detail(),
                "The refusal should name the immutable files");
    }

    @Test
    @DisplayName("accepts a declared-file change while the plan's status shows the gate ahead (matched control)")
    void acceptsDeclaredChangeBeforeGate() {
        seed(List.of(path()));
        writeStatus(status("phase-3-outline", "outline.gate", 0));
        var changed = List.of(path(), path());

        var accepted = inTransaction(write -> store.write(write, references(changed)));

        assertAll("The write before the gate",
                () -> assertInstanceOf(ReferencesStore.Written.class, accepted,
                        "A change before the gate should be accepted"),
                () -> assertEquals(changed, store.snapshot().orElseThrow().declaredFiles(),
                        "The changed declared files should be stored"));
    }

    @Test
    @DisplayName("reads the gate from the status staged in the same transaction")
    void readsStagedStatus() {
        var declared = path();
        seed(List.of(declared));
        writeStatus(status("phase-3-outline", "outline.gate", 0));

        var refused = inTransaction(write -> {
            new WorkflowStatusStore(scope).write(write, status("phase-4-plan", "plan.derive-tasks", 0));
            return store.write(write, references(List.of(path())));
        });

        assertEquals("declared_files_immutable",
                assertInstanceOf(ReferencesStore.Refused.class, refused,
                        "The staged phase should refuse the change").detail(),
                "The refusal should name the immutable files");
    }

    @Test
    @DisplayName("refuses a declared-file change of a plan without a status document")
    void refusesDeclaredChangeWithoutStatus() {
        var declared = path();
        seed(List.of(declared));

        var refused = inTransaction(write -> store.write(write, references(List.of(path()))));

        assertAll("The refusal without a status",
                () -> assertEquals("plan_status_absent",
                        assertInstanceOf(ReferencesStore.Refused.class, refused,
                                "The change without a status should be refused").detail(),
                        "The refusal should name the absent status"),
                () -> assertEquals(List.of(declared), store.snapshot().orElseThrow().declaredFiles(),
                        "The stored declared files should be unchanged"));
    }

    @Test
    @DisplayName("the re-derive entry writes the declared and derived files for both sanctioned callers")
    void acceptsBothRederiveCallers() {
        var seeded = seed(List.of(path()));
        writeStatus(status("phase-5-execute", "execute.worktree-init", 0));
        var replanned = List.of(path(), path());
        var regated = List.of(path());
        var derived = new Derived(regated, List.of(), List.of(path()));

        var replan = inTransaction(write -> store.rederiveDeclaredFiles(write,
                seeded.withFootprint(replanned, Derived.empty()), ReferencesStore.RederiveOrigin.REPLAN_APPLY));
        var regate = inTransaction(write -> store.rederiveDeclaredFiles(write,
                seeded.withFootprint(regated, derived), ReferencesStore.RederiveOrigin.REGATE_AFTER_LOOP_BACK));

        var stored = store.snapshot().orElseThrow();
        assertAll("The re-derive entry",
                () -> assertInstanceOf(ReferencesStore.Written.class, replan,
                        "replan.apply should re-derive the declared files"),
                () -> assertInstanceOf(ReferencesStore.Written.class, regate,
                        "The re-gate after a loop-back should re-derive"),
                () -> assertEquals(regated, stored.declaredFiles(),
                        "The re-derived declared files should be stored"),
                () -> assertEquals(derived, stored.derivedFiles(),
                        "The re-derived derived files should be stored"));
    }

    private static ReferencesRecord.ReferencesRecordBuilder copyOf(ReferencesRecord references) {
        return ReferencesRecord.builder()
                .declaredFiles(references.declaredFiles()).derivedFiles(references.derivedFiles())
                .unplannedChanges(references.unplannedChanges()).realizedFiles(references.realizedFiles())
                .realizedRenames(references.realizedRenames()).realizedState(references.realizedState())
                .capturedChanges(references.capturedChanges());
    }

    static Stream<Arguments> recordsDifferingOutsideTheFootprint() {
        var at = Instant.parse("2026-12-21T10:15:30Z");
        UnaryOperator<ReferencesRecord> realizedFiles = seeded -> seeded.withRealized(List.of(path()), List.of(),
                seeded.realizedState());
        UnaryOperator<ReferencesRecord> realizedRenames = seeded -> seeded.withRealized(List.of(),
                List.of(new ReferencesRecord.RealizedRename(path(), path())), seeded.realizedState());
        UnaryOperator<ReferencesRecord> realizedState = seeded -> seeded.withRealized(List.of(), List.of(),
                RealizedState.unresolvedPending());
        UnaryOperator<ReferencesRecord> unplanned = seeded -> copyOf(seeded)
                .unplannedChanges(List.of(ReferencesRecord.UnplannedChange.builder().path(path())
                        .provenance(ReferencesRecord.Provenance.FINALIZE)
                        .phase(ReferencesRecord.Phase.PHASE_6_FINALIZE).recordedAt(at).build()))
                .build();
        UnaryOperator<ReferencesRecord> captured = seeded -> copyOf(seeded)
                .capturedChanges(ReferencesRecord.CapturedChanges.builder().capturedAt(at)
                        .snapshotSha("a".repeat(40)).baseRef("b".repeat(40)).paths(List.of())
                        .commitsAhead(List.of()).build())
                .build();
        // The member names are the contract: the members of references.schema.json the refusal names.
        return Stream.of(
                Arguments.of("realized_files", realizedFiles),
                Arguments.of("realized_renames", realizedRenames),
                Arguments.of("realized_state", realizedState),
                Arguments.of("unplanned_changes", unplanned),
                Arguments.of("captured_changes", captured));
    }

    @ParameterizedTest(name = "a record differing in {0}")
    @MethodSource("recordsDifferingOutsideTheFootprint")
    @DisplayName("the re-derive entry refuses a record that differs outside the declared and derived files")
    void rederiveRefusesOtherMembers(String member, UnaryOperator<ReferencesRecord> change) {
        var seeded = seed(List.of(path()));
        var next = change.apply(seeded.withFootprint(List.of(path()), Derived.empty()));

        var refused = inTransaction(write -> store.rederiveDeclaredFiles(write, next,
                ReferencesStore.RederiveOrigin.REPLAN_APPLY));

        var refusal = assertInstanceOf(ReferencesStore.Refused.class, refused,
                "A re-derive changing another member is refused");
        assertAll("The re-derive refusal",
                () -> assertEquals("rederive_changes_other_members", refusal.detail(),
                        "The refusal should name its detail code"),
                () -> assertTrue(refusal.message().endsWith("the record differs in " + member),
                        "The refusal should name the differing member"),
                () -> assertEquals(seeded, store.snapshot().orElseThrow(),
                        "The stored record should be unchanged"));
    }

    @Test
    @DisplayName("the re-derive entry keeps the stored capture and unplanned changes")
    void rederiveKeepsOtherMembers() {
        seed(List.of(path()));
        var realized = List.of(path());
        inTransaction(write -> store.persistCapture(write, realized, List.of(), RealizedState.unresolvedPending()));
        var captured = store.snapshot().orElseThrow();
        var rederived = List.of(path());

        var written = inTransaction(write -> store.rederiveDeclaredFiles(write,
                captured.withFootprint(rederived, Derived.empty()), ReferencesStore.RederiveOrigin.REPLAN_APPLY));

        assertAll("The re-derived record",
                () -> assertInstanceOf(ReferencesStore.Written.class, written,
                        "The re-derive of the two members is written"),
                () -> assertEquals(captured.withFootprint(rederived, Derived.empty()),
                        store.snapshot().orElseThrow(), "Only the footprint should differ from before"));
    }

    @Test
    @DisplayName("persists the realized capture and leaves the declared and derived members unchanged")
    void persistsCapture() {
        var seeded = seed(List.of(path()));
        var state = RealizedState.builder()
                .state(State.MEASURED)
                .baseRef("a".repeat(40))
                .baseCommitsBehind(1)
                .capturedAt(clock.instant())
                .head("b".repeat(40))
                .filesTotal(1).insertionsTotal(2).deletionsTotal(3)
                .build();

        var written = inTransaction(write -> store.persistCapture(write, List.of("changed.java"),
                List.of(new ReferencesRecord.RealizedRename("a.java", "changed.java")), state));

        var stored = store.snapshot().orElseThrow();
        assertAll("The persisted capture",
                () -> assertInstanceOf(ReferencesStore.Written.class, written, "The capture is persisted"),
                () -> assertEquals(seeded.declaredFiles(), stored.declaredFiles(),
                        "The declared files survive the capture"),
                () -> assertEquals(seeded.derivedFiles(), stored.derivedFiles(),
                        "The derived files survive the capture"),
                () -> assertEquals(List.of("changed.java"), stored.realizedFiles(),
                        "The realized files are stored"),
                () -> assertEquals(state, stored.realizedState(),
                        "The realized state is stored"));
    }

    @Test
    @DisplayName("refuses persisting a capture when no record exists")
    void refusesCaptureWithoutRecord() {
        var written = inTransaction(write -> store.persistCapture(write, List.of("changed.java"), List.of(),
                RealizedState.unresolvedPending()));

        assertEquals("references_absent",
                assertInstanceOf(ReferencesStore.Refused.class, written, "The capture is refused").detail(),
                "The refusal names the absent record");
    }
}
