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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.ReferencesRecord.Derived;
import de.planmarshall.core.store.ReferencesRecord.RealizedState;
import de.planmarshall.core.store.ReferencesRecord.State;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * {@link ReferencesStore} writes {@code references.json} through the plan's transaction: the initial record, the
 * refusal of a declared-file change after {@code outline.gate}, the one sanctioned re-derive entry for its two
 * callers, and the realized capture that leaves the declared and derived members unchanged.
 */
@EnableGeneratorController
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
        AuditSink audit = createNiceMock(AuditSink.class);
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

    private ReferencesRecord record(List<String> declared) {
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
        var written = inTransaction(write -> store.write(write, record(declared),
                ReferencesStore.GateState.BEFORE_OUTLINE_GATE));
        return assertInstanceOf(ReferencesStore.Written.class, written, "The seed write should be accepted")
                .record();
    }

    @Test
    @DisplayName("writes the initial record and reads it back")
    void writesInitialRecord() {
        var seeded = seed(List.of("a.java"));

        assertAll("The initial record",
                () -> assertEquals(seeded, store.snapshot().orElseThrow(), "The record reads back"),
                () -> assertTrue(Files.exists(store.store()), "The store file exists"));
    }

    @Test
    @DisplayName("refuses a declared-file change after the gate and accepts an unchanged declared set")
    void refusesDeclaredChangeAfterGate() {
        seed(List.of("a.java"));

        var refused = inTransaction(write -> store.write(write, record(List.of("a.java", "b.java")),
                ReferencesStore.GateState.AFTER_OUTLINE_GATE));
        var accepted = inTransaction(write -> store.write(write,
                guideWith(record(List.of("a.java")), List.of("realized.java")),
                ReferencesStore.GateState.AFTER_OUTLINE_GATE));

        assertAll("The declared-file refusal",
                () -> assertEquals("declared_files_immutable",
                        assertInstanceOf(ReferencesStore.Refused.class, refused, "The change is refused").detail(),
                        "The refusal names the immutable declared files"),
                () -> assertEquals(List.of("a.java"), store.snapshot().orElseThrow().declaredFiles(),
                        "The stored declared files are unchanged"),
                () -> assertInstanceOf(ReferencesStore.Written.class, accepted,
                        "A write keeping declared files is accepted"));
    }

    private static ReferencesRecord guideWith(ReferencesRecord record, List<String> realizedFiles) {
        return record.withRealized(realizedFiles, List.of(), record.realizedState());
    }

    @Test
    @DisplayName("accepts the re-derive entry for both sanctioned callers")
    void acceptsBothRederiveCallers() {
        seed(List.of("a.java"));

        var replan = inTransaction(write -> store.rederiveDeclaredFiles(write, record(List.of("a.java", "b.java")),
                ReferencesStore.RederiveOrigin.REPLAN_APPLY));
        var regate = inTransaction(write -> store.rederiveDeclaredFiles(write, record(List.of("c.java")),
                ReferencesStore.RederiveOrigin.REGATE_AFTER_LOOP_BACK));

        assertAll("The re-derive entry",
                () -> assertInstanceOf(ReferencesStore.Written.class, replan,
                        "replan.apply may re-derive the declared files"),
                () -> assertInstanceOf(ReferencesStore.Written.class, regate,
                        "The re-gate after a loop-back may re-derive the declared files"),
                () -> assertEquals(List.of("c.java"), store.snapshot().orElseThrow().declaredFiles(),
                        "The re-derived declared files are stored"));
    }

    @Test
    @DisplayName("persists the realized capture and leaves the declared and derived members unchanged")
    void persistsCapture() {
        var seeded = seed(List.of("a.java"));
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
