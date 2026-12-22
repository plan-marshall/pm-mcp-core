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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.Serial;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.easymock.CaptureType;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.store.DecisionRecord.Cause;
import de.planmarshall.core.store.DecisionRecord.Decider;
import de.planmarshall.core.store.DecisionRecord.DecisionKind;
import de.planmarshall.core.store.DecisionRecord.Event;
import de.planmarshall.core.store.DecisionRecord.Evidence;
import de.planmarshall.core.store.DecisionRecord.Measurement;
import de.planmarshall.core.store.DecisionRecord.Subject;
import de.planmarshall.core.store.DecisionRecord.SubjectKind;
import de.planmarshall.core.store.ScopeTransaction.Step;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The decision log of one scope (Store Schemas § Decision Log): an append is a target of the caller's transaction, the
 * scope-wide identifier is taken through the allocator or the highest identifier of the entry's log plus one, a
 * correction and a followed decision name a decision the log holds, the read is fail-closed and reports refused lines
 * and a torn tail, and the log and its counter commit or roll back together.
 */
@EnableGeneratorController
@SuppressWarnings("java:S5778")
// the builder chains inside the assertions are the values under test
@DisplayName("Decision log")
class DecisionLogTest {

    private static final String PROJECT = "project-" + CoreGenerators.lowerCaseWords(3, 20).next();
    private static final Instant AT = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_900_000_000L).next());
    private static final Clock CLOCK = Clock.fixed(AT, ZoneOffset.UTC);
    private static final String RATIONALE = CoreGenerators.lowerCaseWords(3, 12).next();
    private static final String CORRECTED_RATIONALE = CoreGenerators.lowerCaseWords(3, 12).next();
    private static final String HEAD = "0123456789abcdef0123456789abcdef01234567";
    private static final String DIGEST = "a".repeat(64);

    private static final class StopWrite extends RuntimeException {
        @Serial
        private static final long serialVersionUID = 1L;
        private final Step step;

        StopWrite(Step step) {
            super("stopped after " + step);
            this.step = step;
        }
    }

    @TempDir
    Path base;

    private String planId;
    private String epicId;
    private JournalScope plan;
    private JournalScope epic;
    private JournalScope workspace;
    private RecordingLockManager locks;
    private AuditSink audit;

    @BeforeEach
    void createScopes() throws IOException {
        planId = "plan-" + CoreGenerators.lowerCaseWords(3, 20).next();
        epicId = "epic-" + CoreGenerators.lowerCaseWords(3, 20).next();
        plan = JournalScope.plan(base, PROJECT, planId);
        epic = JournalScope.epic(base, PROJECT, epicId);
        workspace = JournalScope.workspace(base, PROJECT);
        Files.createDirectories(plan.journalFile().getParent());
        Files.createDirectories(epic.journalFile().getParent());
        Files.createDirectories(workspace.journalFile().getParent());
        locks = new RecordingLockManager();
        audit = AuditSinkDoubles.capturing(newCapture(CaptureType.ALL));
    }

    private WorkflowStatus statusFor(JournalScope scope) {
        var builder = WorkflowStatusCodecTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder();
        return switch (scope.type()) {
            case PLAN -> builder.scopeType(JournalScopeType.PLAN).scopeId(scope.scopeId()).build();
            case EPIC -> builder.scopeType(JournalScopeType.EPIC).scopeId(scope.scopeId()).build();
            case WORKSPACE -> builder.scopeType(JournalScopeType.WORKSPACE).scopeId(null).build();
            default -> throw new IllegalArgumentException("no status of " + scope.type());
        };
    }

    private void writeStatus(JournalScope scope, WorkflowStatus status) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            new WorkflowStatusStore(scope).write(write, status);
            write.commit();
        }
    }

    static DecisionRecord decided(String id, @Nullable String follows) {
        return DecisionRecord.builder()
                .event(Event.DECIDED)
                .decisionId(id)
                .declarationDigest(DIGEST)
                .decisionPoint("outline.change-type")
                .stateId("phase-3-outline")
                .subject(new Subject(SubjectKind.QUESTION, "Q-001"))
                .decisionKind(DecisionKind.APPROACH)
                .decider(Decider.builder().kind(DeciderKind.ROLE).role("review").build())
                .evidence(new Evidence(DIGEST, List.of("pm://plan/p/question/Q-001")))
                .options(List.of("keep"))
                .confidence(70)
                .measurements(List.of(Measurement.builder().name("overlap_paths").value(BigDecimal.valueOf(1))
                        .comparator(Measurement.Comparator.LE).threshold(BigDecimal.valueOf(2))
                        .source(Measurement.Source.UNIT).key("core.change-type").unitDigest(DIGEST).build()))
                .choice("keep")
                .reason("below_threshold")
                .rationale(RATIONALE)
                .headSha(HEAD)
                .follows(follows)
                .cause(null)
                .ref(null)
                .at(AT)
                .build();
    }

    private static DecisionRecord corrected(String id) {
        return DecisionRecord.builder()
                .event(Event.CORRECTED)
                .decisionId(id)
                .declarationDigest(null)
                .decisionPoint(null)
                .stateId(null)
                .subject(null)
                .decisionKind(null)
                .decider(Decider.builder().kind(DeciderKind.OPERATOR).build())
                .evidence(null)
                .options(null)
                .confidence(null)
                .measurements(null)
                .choice("drop")
                .reason(null)
                .rationale(CORRECTED_RATIONALE)
                .headSha(null)
                .follows(null)
                .cause(Cause.ANSWERED_DIFFERENTLY)
                .ref(null)
                .at(AT)
                .build();
    }

    private Optional<DecisionLog.Refusal> appendIn(JournalScope scope, DecisionLog log, DecisionRecord decision) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            var refusal = log.append(write, decision);
            if (refusal.isEmpty()) {
                write.commit();
            }
            return refusal;
        }
    }

    private void appendDecided(JournalScope scope, DecisionLog log, String expectedId) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var write = ScopeTransaction.open(transaction, scope, audit, CLOCK);
            var id = log.allocateDecisionId(write);
            assertEquals(expectedId, id, "the allocator should hand out the next decision id");
            assertEquals(Optional.empty(), log.append(write, decided(id, null)),
                    "the decided record should append");
            write.commit();
        }
    }

    @Test
    @DisplayName("an append writes one decided line per scope, with the identifier taken through the allocator")
    void appendPerScope() {
        writeStatus(plan, statusFor(plan));
        writeStatus(epic, statusFor(epic));
        writeStatus(workspace, statusFor(workspace));

        var planLog = new DecisionLog(plan);
        var epicLog = new DecisionLog(epic);
        var workspaceLog = new DecisionLog(workspace);
        appendDecided(plan, planLog, "D-0001");
        appendDecided(epic, epicLog, "D-0001");
        appendDecided(workspace, workspaceLog, "D-0001");

        assertAll(
                () -> assertEquals(List.of(decided("D-0001", null)), planLog.read().records(),
                        "the plan log should hold one decided line with D-0001"),
                () -> assertEquals(List.of(decided("D-0001", null)), epicLog.read().records(),
                        "the epic log should hold one decided line with D-0001"),
                () -> assertEquals(List.of(decided("D-0001", null)), workspaceLog.read().records(),
                        "the workspace log should hold one decided line with D-0001"),
                () -> assertEquals(1, new WorkflowStatusStore(plan).read().orElseThrow().counters()
                        .counter(IdentifierCounters.Kind.DECISION_ID), "the plan counter should count D-0001"),
                () -> assertEquals("workspace/decision-log.jsonl", workspaceLog.storePath(),
                        "the workspace log should lie below workspace"));
    }

    @Test
    @DisplayName("the decision log lies at the plan, epic, workspace and pending entry paths")
    void locations() {
        var entry = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        var lessons = JournalScope.lessons(base, PROJECT);

        assertAll(
                () -> assertEquals("decision-log.jsonl", new DecisionLog(plan).storePath(),
                        "the plan log should lie at its path base"),
                () -> assertEquals("decision-log.jsonl", new DecisionLog(epic).storePath(),
                        "the epic log should lie at its path base"),
                () -> assertEquals("workspace/decision-log.jsonl", new DecisionLog(workspace).storePath(),
                        "the workspace log should lie below workspace"),
                () -> assertEquals("pending/" + entry + "/decision-log.jsonl",
                        DecisionLog.ofEntry(workspace, entry).storePath(),
                        "the entry log should lie below its entry"),
                () -> assertThrows(IllegalArgumentException.class, () -> DecisionLog.ofEntry(plan, entry),
                        "an entry log of a plan should be refused"),
                () -> assertThrows(IllegalArgumentException.class, () -> new DecisionLog(lessons),
                        "the lesson store should have no decision log"));
    }

    @Test
    @DisplayName("a rolled-back transaction leaves the counter unchanged and the next allocation takes counter + 1")
    void rollbackLeavesCounterUnchanged() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);

        String rolledBack;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            rolledBack = log.allocateDecisionId(write);
            assertEquals(Optional.empty(), log.append(write, decided(rolledBack, null)),
                    "the decided record should be added to the transaction");
            // closed without commit: the rollback
        }
        var afterRollback = new WorkflowStatusStore(plan).read().orElseThrow();
        assertAll(
                () -> assertEquals("D-0001", rolledBack, "the rolled-back allocation takes the next id"),
                () -> assertEquals(0, afterRollback.counters().counter(IdentifierCounters.Kind.DECISION_ID),
                        "the rollback leaves the counter unchanged"),
                () -> assertTrue(log.read().records().isEmpty(), "the rollback leaves no decision line"),
                () -> assertNull(log.read().tornTailOffset(), "the rollback leaves no torn tail"));

        appendDecided(plan, log, "D-0001");
        appendDecided(plan, log, "D-0002");
        assertAll(
                () -> assertEquals(2, log.read().records().size(), "both committed decisions are in the log"),
                () -> assertEquals(2, new WorkflowStatusStore(plan).read().orElseThrow().counters()
                        .counter(IdentifierCounters.Kind.DECISION_ID), "the committed counter counts both ids"));
    }

    @Test
    @DisplayName("a pending entry takes the highest identifier its own log holds plus one")
    void entryTakesHighestPlusOne() throws Exception {
        var entry = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        var entryLog = DecisionLog.ofEntry(workspace, entry);
        Files.createDirectories(entryLog.store().getParent());
        var line = new String(DecisionRecordCodec.write(decided("D-0007", null)),
                UTF_8) + "\n";
        Files.writeString(entryLog.store(), line, UTF_8);

        String id;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(transaction, workspace, audit, CLOCK);
            id = entryLog.allocateDecisionId(write);
            assertEquals(Optional.empty(), entryLog.append(write, decided(id, null)),
                    "the decided record should append to the entry log");
            write.commit();
        }

        assertAll(
                () -> assertEquals("D-0008", id, "the entry should take the highest id in its log plus one"),
                () -> assertEquals(List.of(decided("D-0007", null), decided("D-0008", null)),
                        entryLog.read().records(), "the entry log should hold both lines"));
    }

    @Test
    @DisplayName("two entry allocations in one transaction take distinct consecutive ids and append together")
    void entryBatchAllocatesDistinctIds() throws Exception {
        var entry = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        var entryLog = DecisionLog.ofEntry(workspace, entry);
        Files.createDirectories(entryLog.store().getParent());

        String firstId;
        String secondId;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(transaction, workspace, audit, CLOCK);
            firstId = entryLog.allocateDecisionId(write);
            secondId = entryLog.allocateDecisionId(write);
            assertEquals(Optional.empty(), entryLog.append(write,
                            List.of(decided(firstId, null), decided(secondId, null))),
                    "both entry decisions should append in one batch");
            write.commit();
        }

        assertAll("Two entry allocations stay distinct",
                () -> assertEquals("D-0001", firstId, "the first entry allocation takes the first id"),
                () -> assertEquals("D-0002", secondId, "the second allocation reserves the next id"),
                () -> assertEquals(List.of(decided("D-0001", null), decided("D-0002", null)),
                        entryLog.read().records(), "the entry log holds both decisions"));
    }

    @Test
    @DisplayName("a corrected line naming a decision the log does not hold is refused, and nothing is appended")
    void correctedNamesHeldDecision() throws Exception {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        appendDecided(plan, log, "D-0001");
        var before = Files.readAllBytes(log.store());

        var unknown = appendIn(plan, log, corrected("D-0009"));
        var afterUnknown = Files.readAllBytes(log.store());
        var known = appendIn(plan, log, corrected("D-0001"));

        assertAll(
                () -> assertTrue(unknown.isPresent(), "a correction of an unknown decision should be refused"),
                () -> assertTrue(unknown.orElseThrow().detail().contains("D-0009"),
                        "the refusal should name the unknown decision"),
                () -> assertEquals(new String(before, UTF_8), new String(afterUnknown, UTF_8),
                        "the refused correction should append nothing"),
                () -> assertTrue(known.isEmpty(), "a correction of a held decision should be accepted"),
                () -> assertEquals(decided("D-0001", null), log.read().records().getFirst(),
                        "the decided line should stay first"),
                () -> assertEquals(corrected("D-0001"), log.read().records().getLast(),
                        "the correction should follow the decided line"));
    }

    @Test
    @DisplayName("a follows naming a decision the log does not hold is refused, and nothing is appended")
    void followsNamesHeldDecision() throws Exception {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        appendDecided(plan, log, "D-0001");
        var before = Files.readAllBytes(log.store());

        DecisionLog.Refusal refusal;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            var id = log.allocateDecisionId(write);
            assertEquals("D-0002", id, "the next id should be allocated");
            var result = log.append(write, decided("D-0002", "D-0009"));
            refusal = result.orElseThrow();
            assertFalse(write.isTarget(log.store()), "a refused append adds nothing to the transaction");
        }

        assertAll(
                () -> assertTrue(refusal.detail().contains("D-0009"),
                        "the follows refusal should name the unknown decision"),
                () -> assertEquals(new String(before, UTF_8), new String(Files.readAllBytes(log.store()), UTF_8),
                        "a refused append should append nothing"));
    }

    @Test
    @DisplayName("a log holding a refused line refuses every append, and reads report the line number")
    void failClosedRead() throws Exception {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            var id = log.allocateDecisionId(write);
            log.append(write, decided(id, null));
            write.commit();
        }
        Files.writeString(log.store(), "{not a decision record}\n", UTF_8, StandardOpenOption.APPEND);
        Files.writeString(log.store(), new String(DecisionRecordCodec.write(decided("D-0002", null)), UTF_8) + "\n",
                UTF_8, StandardOpenOption.APPEND);
        var lines = log.read();
        var refusal = appendIn(plan, log, decided("D-0003", null));

        assertAll(
                () -> assertEquals(3, lines.entries().size(), "the read should report all complete lines"),
                () -> assertEquals(1, lines.refused().size(), "the read should report the refused line"),
                () -> assertEquals(2, lines.refused().getFirst().line(), "the refused line should keep its number"),
                () -> assertEquals(List.of(decided("D-0001", null), decided("D-0002", null)), lines.records(),
                        "readable lines around the refused line stay readable"),
                () -> assertTrue(refusal.isPresent(), "a log holding a refused line should refuse the append"),
                () -> assertTrue(refusal.orElseThrow().detail().contains("refused"),
                        "the refusal should say fail-closed"));
    }

    @Test
    @DisplayName("a read reports a torn tail and refuses no line around it")
    void tornTailRead() throws Exception {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            var id = log.allocateDecisionId(write);
            log.append(write, decided(id, null));
            write.commit();
        }
        var bytesBefore = Files.readAllBytes(log.store());
        Files.write(log.store(), "{\"format_version\":1,".getBytes(UTF_8), StandardOpenOption.APPEND);

        var lines = log.read();

        assertAll(
                () -> assertEquals(bytesBefore.length, lines.tornTailOffset(),
                        "the torn tail should begin after the last complete line"),
                () -> assertEquals(List.of(decided("D-0001", null)), lines.records(),
                        "the complete lines should stay readable"),
                () -> assertTrue(lines.refused().isEmpty(), "a torn tail is no refused line"));
    }

    @Test
    @DisplayName("a decided line taking a committed id or skipping allocation is refused")
    void decidedIdMustBeAllocatedFresh() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        appendDecided(plan, log, "D-0001");

        var reused = appendIn(plan, log, decided("D-0001", null));
        var unallocated = appendIn(plan, log, decided("D-0002", null));

        assertAll(
                () -> assertTrue(reused.isPresent(), "a reused decision id should be refused"),
                () -> assertTrue(reused.orElseThrow().detail().contains("D-0001"),
                        "the reuse refusal should name the id"),
                () -> assertTrue(unallocated.isPresent(), "an unallocated decision id should be refused"),
                () -> assertTrue(unallocated.orElseThrow().detail().contains("D-0002"),
                        "the allocation refusal should name the id"),
                () -> assertEquals(List.of(decided("D-0001", null)), log.read().records(),
                        "the refused appends should add no line"));
    }

    @Test
    @DisplayName("a decided append requires an allocation in its transaction, not only a status target")
    void decidedAppendRequiresAllocationInTransaction() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            assertEquals("D-0001", log.allocateDecisionId(write), "the allocation should take D-0001");
            write.commit();
        }

        Optional<DecisionLog.Refusal> refusal;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            new WorkflowStatusStore(plan).update(write, status -> status.withState("finalize.settle-commit"));
            refusal = log.append(write, decided("D-0001", null));
        }

        assertAll(
                () -> assertTrue(refusal.isPresent(), "an append without a transaction allocation should be refused"),
                () -> assertTrue(refusal.orElseThrow().detail().contains("D-0001"),
                        "the refusal should name the unallocated decision id"),
                () -> assertTrue(log.read().records().isEmpty(), "the refused append should add no line"));
    }

    @Test
    @DisplayName("an allocation composes with a status transition in one transaction")
    void allocationComposesWithStatusTransition() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        var store = new WorkflowStatusStore(plan);
        String id;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            store.update(write, status -> status.withState("finalize.settle-commit"));
            id = log.allocateDecisionId(write);
            assertEquals(Optional.empty(), log.append(write, decided(id, null)),
                    "the decided record should append beside the transition");
            write.commit();
        }
        var status = store.read().orElseThrow();

        assertAll(
                () -> assertEquals("D-0001", id, "the allocation should take the next id"),
                () -> assertEquals("finalize.settle-commit", status.state(),
                        "the status transition should survive the allocation"),
                () -> assertEquals(1, status.counters().counter(IdentifierCounters.Kind.DECISION_ID),
                        "the counter should be counted with the transition"),
                () -> assertEquals(List.of(decided("D-0001", null)), log.read().records(),
                        "the decision line should commit with the transition"));
    }

    @Test
    @DisplayName("a batch appends a decided line and its correction in one transaction and refuses as a whole")
    void batchAppendWritesOneBlock() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        appendDecided(plan, log, "D-0001");
        var refusedBefore = Files.exists(log.store()) ? log.read().records().size() : 0;

        Optional<DecisionLog.Refusal> refused;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            assertEquals("D-0002", log.allocateDecisionId(write), "the refused batch takes the next id");
            refused = log.append(write, List.of(decided("D-0002", null), corrected("D-0009")));
            assertFalse(write.isTarget(log.store()), "a refused batch adds no log target");
        }
        var batchId = "D-0002";
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            assertEquals(batchId, log.allocateDecisionId(write), "the batch takes the next id");
            assertEquals(Optional.empty(), log.append(write, List.of(decided(batchId, "D-0001"),
                    corrected("D-0001"))), "the decided line and correction append in one block");
            write.commit();
        }

        assertAll("The batch writes both lines in one commit",
                () -> assertTrue(refused.isPresent(), "the unknown correction is refused"),
                () -> assertTrue(refused.orElseThrow().detail().contains("D-0009"),
                        "the refusal names the unknown correction"),
                () -> assertEquals(refusedBefore, log.read().records().size() - 2,
                        "the refused batch appended nothing"),
                () -> assertEquals(3, log.read().records().size(), "the log holds the earlier and the batch lines"),
                () -> assertEquals(decided("D-0002", "D-0001"), log.read().records().get(1),
                        "the decided line follows the earlier line"),
                () -> assertEquals(corrected("D-0001"), log.read().records().get(2),
                        "the correction follows in the same batch"));
    }

    @Test
    @DisplayName("an empty batch is refused and a null element is refused")
    void emptyAndNullBatchRefused() {
        var log = new DecisionLog(plan);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            assertAll("The batch refuses empty and null elements",
                    () -> assertThrows(IllegalArgumentException.class, () -> log.append(write, List.of()),
                            "an empty batch is refused"),
                    () -> assertThrows(NullPointerException.class,
                            () -> log.append(write, Arrays.asList(decided("D-0001", null), null)),
                            "a null decision is refused"));
        }
    }

    @Test
    @DisplayName("a duplicate decided identifier inside one batch is refused without adding a target")
    void duplicateDecidedIdInBatchRefused() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            assertEquals("D-0001", log.allocateDecisionId(write), "the batch allocates one decision id");
            var refusal = log.append(write, List.of(decided("D-0001", null), decided("D-0001", null)));

            assertAll("The duplicate decided id is refused before staging",
                    () -> assertTrue(refusal.isPresent(), "the duplicate decided id is refused"),
                    () -> assertTrue(refusal.orElseThrow().detail().contains("twice"),
                            "the refusal names the duplicate occurrence"),
                    () -> assertFalse(write.isTarget(log.store()), "the refused batch adds no log target"));
        }
    }

    @Test
    @DisplayName("an exhausted decision identifier capacity is refused before staging a status target")
    void exhaustedCapacityRefused() {
        writeStatus(plan, statusFor(plan).withCounters(IdentifierCounters.empty()
                .with(IdentifierCounters.Kind.DECISION_ID, 9_999_999L)));
        var log = new DecisionLog(plan);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);

            assertAll("No decision id exists past seven digits",
                    () -> assertThrows(IllegalStateException.class, () -> log.allocateDecisionId(write),
                            "allocation refuses an id beyond seven digits"),
                    () -> assertFalse(write.isTarget(new WorkflowStatusStore(plan).store()),
                            "the exhausted allocation stages no status target"));
        }
    }

    @Test
    @DisplayName("a crash between the target and the commit recovers the decision line and its counter together")
    void crashRecovery() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        var hook = (ScopeTransaction.StepHook) (step, target) -> {
            if (step == Step.JOURNAL) {
                throw new StopWrite(step);
            }
        };
        var stopped = assertThrows(StopWrite.class, () -> {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                var write = ScopeTransaction.open(transaction, plan, audit, CLOCK, hook);
                var id = log.allocateDecisionId(write);
                log.append(write, decided(id, null));
                write.commit();
            }
        }, "the commit should stop after the journal");
        assertEquals(Step.JOURNAL, stopped.step, "the stop should be after the journal only");

        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            JournalRecovery.recover(transaction, plan, audit);
        }

        assertAll(
                () -> assertEquals(List.of(decided("D-0001", null)), log.read().records(),
                        "the recovery should roll the decision line forward"),
                () -> assertEquals(1, new WorkflowStatusStore(plan).read().orElseThrow().counters()
                                .counter(IdentifierCounters.Kind.DECISION_ID),
                        "the recovery should roll the counter forward with the line"));
        assertFalse(Files.exists(plan.journalFile()), "the recovery should close the journal");
    }

    /** Stops a commit once the target of that index was applied, as a crash between two targets would. */
    private static ScopeTransaction.StepHook stopAfterApplied(int target) {
        return (step, index) -> {
            if (step == Step.APPLY && index == target) {
                throw new StopWrite(step);
            }
        };
    }

    private void recover() {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            JournalRecovery.recover(transaction, plan, audit);
        }
    }

    @Test
    @DisplayName("a crash after the log append and before the status replace rolls the pair forward")
    void crashAfterLogAppendBeforeStatusReplace() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        var store = new WorkflowStatusStore(plan);
        appendDecided(plan, log, "D-0001");
        var stateBefore = store.read().orElseThrow().state();
        var stateAfter = "state-" + CoreGenerators.lowerCaseWords(3, 12).next();

        assertThrows(StopWrite.class, () -> {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                var write = ScopeTransaction.open(transaction, plan, audit, CLOCK, stopAfterApplied(0));
                log.append(write, corrected("D-0001"));
                store.update(write, status -> status.withState(stateAfter));
                write.commit();
            }
        }, "the commit should stop after the log append");
        var linesAtCrash = log.read().records();
        var stateAtCrash = store.read().orElseThrow().state();
        recover();

        assertAll("The log line and the status change are one pair",
                () -> assertEquals(List.of(decided("D-0001", null), corrected("D-0001")), linesAtCrash,
                        "the crash should leave the appended line"),
                () -> assertEquals(stateBefore, stateAtCrash, "the crash should leave the old status"),
                () -> assertEquals(stateAfter, store.read().orElseThrow().state(),
                        "the recovery should replace the status"),
                () -> assertEquals(List.of(decided("D-0001", null), corrected("D-0001")), log.read().records(),
                        "the recovery should not append the line twice"),
                () -> assertFalse(Files.exists(plan.journalFile()), "the recovery should close the journal"));
    }

    @Test
    @DisplayName("a crash after the status replace and before the log append rolls the pair forward")
    void crashAfterStatusReplaceBeforeLogAppend() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        var store = new WorkflowStatusStore(plan);

        assertThrows(StopWrite.class, () -> {
            try (var transaction = locks.openTransaction()) {
                transaction.acquire(plan.lockKey());
                var write = ScopeTransaction.open(transaction, plan, audit, CLOCK, stopAfterApplied(0));
                var id = log.allocateDecisionId(write);
                log.append(write, decided(id, null));
                write.commit();
            }
        }, "the commit should stop after the status replace");
        var counterAtCrash = store.read().orElseThrow().counters().counter(IdentifierCounters.Kind.DECISION_ID);
        var linesAtCrash = log.read().records();
        recover();

        assertAll("The counted identifier and its line are one pair",
                () -> assertEquals(1, counterAtCrash, "the crash should leave the counted identifier"),
                () -> assertEquals(List.of(), linesAtCrash, "the crash should leave the log without the line"),
                () -> assertEquals(List.of(decided("D-0001", null)), log.read().records(),
                        "the recovery should append the counted line"),
                () -> assertEquals(1, store.read().orElseThrow().counters()
                        .counter(IdentifierCounters.Kind.DECISION_ID), "the recovery should keep the counter"));
    }

    @Test
    @DisplayName("matched control: the same pair without a crash commits both and leaves nothing to recover")
    void pairCommitsWithoutACrash() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        var store = new WorkflowStatusStore(plan);
        appendDecided(plan, log, "D-0001");
        var stateAfter = "state-" + CoreGenerators.lowerCaseWords(3, 12).next();

        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            log.append(write, corrected("D-0001"));
            store.update(write, status -> status.withState(stateAfter));
            write.commit();
        }

        assertAll(
                () -> assertEquals(stateAfter, store.read().orElseThrow().state(),
                        "the commit should replace the status"),
                () -> assertEquals(List.of(decided("D-0001", null), corrected("D-0001")), log.read().records(),
                        "the commit should append the correction"),
                () -> assertFalse(Files.exists(plan.journalFile()), "the commit should close the journal"));
    }

    @Test
    @DisplayName("a second append to one log in one transaction is refused: the log is one target of it")
    void secondAppendInOneTransactionIsRefused() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        appendDecided(plan, log, "D-0001");

        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            var id = log.allocateDecisionId(write);
            assertEquals(Optional.empty(), log.append(write, decided(id, null)),
                    "the first append of the transaction is taken");

            var refusal = assertThrows(IllegalArgumentException.class,
                    () -> log.append(write, corrected("D-0001")), "a second append should be refused");
            write.commit();

            assertTrue(refusal.getMessage().contains(DecisionLog.FILE_NAME),
                    "the refusal should name the decision log");
        }
        assertEquals(List.of(decided("D-0001", null), decided("D-0002", null)), log.read().records(),
                "only the first append should be committed");
    }

    @Test
    @DisplayName("matched control: the two lines of one transaction append as one block through the list append")
    void twoLinesOfOneTransactionAppendAsOneBlock() {
        writeStatus(plan, statusFor(plan));
        var log = new DecisionLog(plan);
        appendDecided(plan, log, "D-0001");

        try (var transaction = locks.openTransaction()) {
            transaction.acquire(plan.lockKey());
            var write = ScopeTransaction.open(transaction, plan, audit, CLOCK);
            var id = log.allocateDecisionId(write);
            assertEquals(Optional.empty(), log.append(write, List.of(decided(id, null), corrected("D-0001"))),
                    "the block of two lines should be taken");
            write.commit();
        }

        assertEquals(List.of(decided("D-0001", null), decided("D-0002", null), corrected("D-0001")),
                log.read().records(), "both lines should be committed in their order");
    }

    @Test
    @DisplayName("an entry log refuses a decided id it did not allocate or that is not after its highest id")
    void entryLogRefusesAWrongId() throws Exception {
        var entry = new EntryId("ent-%016x".formatted(Generators.longs(0, Long.MAX_VALUE).next()));
        var entryLog = DecisionLog.ofEntry(workspace, entry);
        Files.createDirectories(entryLog.store().getParent());
        Files.writeString(entryLog.store(),
                new String(DecisionRecordCodec.write(decided("D-0007", null)), UTF_8) + "\n", UTF_8);

        Optional<DecisionLog.Refusal> unallocated;
        Optional<DecisionLog.Refusal> notAfter;
        Optional<DecisionLog.Refusal> allocated;
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(workspace.lockKey());
            var write = ScopeTransaction.open(transaction, workspace, audit, CLOCK);
            var id = entryLog.allocateDecisionId(write);
            unallocated = entryLog.append(write, decided("D-0009", null));
            notAfter = entryLog.append(write, decided("D-0007", null));
            assertFalse(write.isTarget(entryLog.store()), "a refused append adds no log target");
            allocated = entryLog.append(write, decided(id, null));
            write.commit();
        }

        assertAll("An entry log takes only the id it allocated",
                () -> assertTrue(unallocated.orElseThrow().detail().contains("D-0009"),
                        "the refusal should name the unallocated id"),
                () -> assertTrue(notAfter.orElseThrow().detail().contains("D-0007"),
                        "the refusal should name the reused id"),
                () -> assertEquals(Optional.empty(), allocated, "matched control: the allocated id is taken"),
                () -> assertEquals(List.of(decided("D-0007", null), decided("D-0008", null)),
                        entryLog.read().records(), "the entry log should hold only the allocated line"));
    }

}
