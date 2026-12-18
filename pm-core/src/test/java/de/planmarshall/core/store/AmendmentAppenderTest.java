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

import static de.planmarshall.core.store.QuestionRecordCodecTest.json;
import static de.planmarshall.core.store.QuestionRecordCodecTest.text;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.easymock.EasyMock.newCapture;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The typed status member {@code amendments} and its appender (Store Schemas § Workflow State Store): the amendment
 * round-trips through {@code WorkflowStatusCodec}, a source outside the amendment subset is refused naming it, and the
 * appender takes the next {@code A-<n>} from the allocator's {@code amendment_id} counter and refuses a
 * {@code supersedes} the status does not hold.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778") // the builder chains inside the assertions are the values under test
@DisplayName("Amendment appender")
class AmendmentAppenderTest {

    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 20).next();
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path base;

    private JournalScope scope;
    private WorkflowStatusStore store;
    private RecordingLockManager locks;
    private AuditSink audit;
    private Instant at;

    @BeforeEach
    void createScope() throws IOException {
        scope = JournalScope.plan(base, PROJECT, "plan-" + CoreGenerators.lowerCaseWords(3, 20).next());
        Files.createDirectories(scope.journalFile().getParent());
        store = new WorkflowStatusStore(scope);
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
        at = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_900_000_000L).next());
    }

    private WorkflowStatus status() {
        return WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                .scopeType(JournalScopeType.PLAN).scopeId(scope.scopeId()).build();
    }

    private void writeStatus(WorkflowStatus status) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            store.write(write, status);
            write.commit();
        }
    }

    private Amendment append(AmendmentAppender.Draft draft) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            var amendment = AmendmentAppender.append(write, draft);
            write.commit();
            return amendment;
        }
    }

    private AmendmentAppender.Draft draft(DeciderKind source, String supersedes) {
        return AmendmentAppender.Draft.builder()
                .at(at)
                .phase("phase-5-execute")
                .source(source)
                .questionId("Q-" + "%03d".formatted(Generators.integers(1, 999).next()))
                .text(text(2))
                .supersedes(supersedes)
                .changes(List.of("AC-1", "DC-2"))
                .build();
    }

    @Test
    @DisplayName("an amendment round-trips through the codec, with its nullable members kept as null")
    void amendmentRoundTrips() {
        var amendment = Amendment.builder().amendmentId("A-1").at(at).phase("phase-3-outline")
                .source(DeciderKind.OPERATOR).questionId(null).text(text(2)).supersedes(null).changes(null)
                .build();
        var status = status().withAmendments(List.of(amendment));

        var written = new String(WorkflowStatusCodec.write(status), UTF_8);
        var read = WorkflowStatusCodec.read(WorkflowStatusCodecTest.FILE, written.getBytes(UTF_8));

        assertAll(
                () -> assertEquals(List.of(amendment), read.amendments(),
                        "the amendment should round-trip through the codec"),
                () -> assertTrue(written.contains("\"amendments\":[{\"amendment_id\":\"A-1\",\"at\":\""
                                + at + "\",\"phase\":\"phase-3-outline\",\"source\":\"operator\","
                                + "\"question_id\":null,\"text\":"),
                        "the amendment members should be written in schema order"),
                () -> assertTrue(written.contains("\"supersedes\":null,\"changes\":null"),
                        "the nullable members should be written as null"));
    }

    @Test
    @DisplayName("a source outside the amendment subset is refused by the codec naming it")
    void sourceOutsideSubsetIsRefused() {
        var document = WorkflowStatusCodecTest.WORKSPACE.replace("\"retry_counters\":{}",
                "\"amendments\":[{\"amendment_id\":\"A-1\",\"at\":\"" + at
                        + "\",\"phase\":\"phase-5-execute\",\"source\":\"server_rule\",\"question_id\":null,"
                        + "\"text\":" + json(text(2)) + ",\"supersedes\":null,\"changes\":null}],"
                        + "\"retry_counters\":{}");
        var refusal = assertThrows(StoreRefusal.class,
                () -> WorkflowStatusCodecTest.read(document), "server_rule should be refused as an amendment source");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("server_rule"),
                        "the refusal should name the refused value"),
                () -> assertTrue(DeciderKind.INTENT_SUBSET.contains(DeciderKind.OPERATOR),
                        "the amendment admits the operator kind"));
    }

    @Test
    @DisplayName("the appender takes A-1, A-2 in order through the amendment_id counter")
    void appenderTakesIdsInOrder() {
        writeStatus(status());

        var first = append(draft(DeciderKind.OPERATOR, null));
        var second = append(draft(DeciderKind.QUORUM, null));
        var read = store.read().orElseThrow();

        assertAll(
                () -> assertEquals("A-1", first.amendmentId(), "the first amendment takes A-1"),
                () -> assertEquals("A-2", second.amendmentId(), "the second amendment takes A-2"),
                () -> assertEquals(List.of(first, second), read.amendments(),
                        "the status holds both amendments in order"),
                () -> assertEquals(2, read.counters().counter(IdentifierCounters.Kind.AMENDMENT_ID),
                        "the amendment_id counter is counted in the status"));
    }

    @Test
    @DisplayName("the appender refuses a supersedes the status does not hold")
    void supersedesMustBeHeld() {
        writeStatus(status());

        var refusal = assertThrows(IllegalArgumentException.class,
                () -> append(draft(DeciderKind.OPERATOR, "A-9")),
                "a supersedes the status does not hold should be refused");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("A-9"),
                        "the refusal should name the missing amendment"),
                () -> assertTrue(store.read().orElseThrow().amendments().isEmpty(),
                        "the refused append should add no amendment"));
    }

    @Test
    @DisplayName("a supersedes the status holds names the previous amendment and the next id follows it")
    void supersedesHeldAmendment() {
        writeStatus(status());
        var first = append(draft(DeciderKind.ROLE, null));

        var second = append(draft(DeciderKind.OPERATOR, first.amendmentId()));

        assertAll(
                () -> assertEquals(first.amendmentId(), second.supersedes(),
                        "the superseding amendment should name the one it replaces"),
                () -> assertEquals(List.of(first, second), store.read().orElseThrow().amendments(),
                        "the status holds the superseding amendment beside the first"));
    }

    @Test
    @DisplayName("a rolled-back append leaves the amendment and its counter unchanged")
    void rollbackLeavesAmendmentUnchanged() {
        writeStatus(status());

        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            assertEquals("A-1", AmendmentAppender.append(write, draft(DeciderKind.OPERATOR, null)).amendmentId(),
                    "the append should allocate A-1");
            // closed without commit: the rollback
        }
        var afterRollback = store.read().orElseThrow();
        var committed = append(draft(DeciderKind.OPERATOR, null));

        assertAll(
                () -> assertTrue(afterRollback.amendments().isEmpty(),
                        "the rollback should leave no amendment"),
                () -> assertEquals(0, afterRollback.counters()
                                .counter(IdentifierCounters.Kind.AMENDMENT_ID),
                        "the rollback should leave the counter unchanged"),
                () -> assertEquals("A-1", committed.amendmentId(),
                        "the next committed amendment takes A-1 again"));
    }

    @Test
    @DisplayName("a status holding the next amendment id already refuses a duplicate amendment")
    void duplicateAmendmentIdIsRefused() {
        var existing = Amendment.builder().amendmentId("A-1").at(at).phase("phase-5-execute")
                .source(DeciderKind.OPERATOR).questionId(null).text(text(2)).supersedes(null).changes(null).build();
        writeStatus(status().withAmendments(List.of(existing)));

        var refusal = assertThrows(IllegalStateException.class,
                () -> append(draft(DeciderKind.OPERATOR, null)),
                "an amendment id the status holds already should be refused");

        assertAll(
                () -> assertTrue(refusal.getMessage().contains("A-1"),
                        "the refusal should name the duplicate amendment"),
                () -> assertEquals(List.of(existing), store.read().orElseThrow().amendments(),
                        "the refused append should add no amendment"));
    }

    @Test
    @DisplayName("an amendment composes with a status transition in one transaction")
    void amendmentComposesWithStatusTransition() {
        writeStatus(status());

        Amendment amendment;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            store.update(write, status -> status.withState("finalize.settle-commit"));
            amendment = AmendmentAppender.append(write, draft(DeciderKind.OPERATOR, null));
            write.commit();
        }
        var read = store.read().orElseThrow();

        assertAll(
                () -> assertEquals("finalize.settle-commit", read.state(),
                        "the status transition should survive the amendment"),
                () -> assertEquals(List.of(amendment), read.amendments(),
                        "the amendment should commit beside the transition"),
                () -> assertEquals(1, read.counters().counter(IdentifierCounters.Kind.AMENDMENT_ID),
                        "the counter should commit beside the transition"));
    }
}
