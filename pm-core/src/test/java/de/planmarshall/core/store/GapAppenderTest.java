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
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.easymock.CaptureType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The append of a gap record and the transition written beside it, over a real scope store: both commit together in
 * either order, and a transaction that is not committed leaves neither.
 */
@EnableGeneratorController
@DisplayName("Gap appender")
class GapAppenderTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path base;

    private JournalScope scope;
    private WorkflowStatusStore store;
    private WorkflowStatus before;
    private WorkflowStatus reached;

    @BeforeEach
    void createPlan() throws IOException {
        scope = JournalScope.plan(base, "project-" + CoreGenerators.lowerCaseWords(3, 20).next(),
                "plan-" + CoreGenerators.lowerCaseWords(3, 20).next());
        Files.createDirectories(scope.journalFile().getParent());
        store = new WorkflowStatusStore(scope);
        var plan = ReplanRecordTest.read(WorkflowStatusCodecTest.WORKSPACE).toBuilder()
                .scopeType(JournalScopeType.PLAN).scopeId(scope.scopeId()).phase("phase-6-finalize").build();
        inTransaction(true, transaction -> store.write(transaction, plan));
        before = store.read().orElseThrow();
        reached = before.withState("finalize." + CoreGenerators.lowerCaseWords(3, 20).next());
    }

    private void inTransaction(boolean commit, Consumer<ScopeTransaction> work) {
        try (var lock = new RecordingLockManager().openTransaction()) {
            lock.acquire(scope.lockKey());
            var transaction = ScopeTransaction.open(lock, scope,
                    AuditSinkDoubles.capturing(newCapture(CaptureType.ALL)), CLOCK);
            work.accept(transaction);
            if (commit) {
                transaction.commit();
            }
        }
    }

    private WorkflowStatus stored() {
        return store.read().orElseThrow();
    }

    @Test
    @DisplayName("a second gap is appended after the first")
    void appendsInOrder() {
        var first = CoreGenerators.gapRecords().next();
        var second = CoreGenerators.gapRecords().next();

        inTransaction(true, transaction -> GapAppender.append(transaction, first));
        inTransaction(true, transaction -> GapAppender.append(transaction, second));

        assertEquals(before.withGaps(List.of(first, second)), stored(), "the gaps should stand in their order");
    }

    @Test
    @DisplayName("a gap and the transition it explains commit together, whichever is written first")
    void composesWithTheTransition() {
        var first = CoreGenerators.gapRecords().next();
        var second = CoreGenerators.gapRecords().next();

        inTransaction(true, transaction -> {
            GapAppender.append(transaction, first);
            store.writeTransition(transaction, before, reached);
            GapAppender.append(transaction, second);
        });

        assertEquals(reached.withGaps(List.of(first, second)), stored(), "both writes should be stored");
    }

    @Test
    @DisplayName("a stop before the commit leaves neither the gap nor the transition")
    void rollbackLeavesNeither() {
        inTransaction(false, transaction -> {
            GapAppender.append(transaction, CoreGenerators.gapRecords().next());
            store.writeTransition(transaction, before, reached);
        });

        assertEquals(before, stored(), "the stored status should be unchanged");
    }

    @Test
    @DisplayName("a transition keeps every record member another part of the transaction changed")
    void keepsTheRecordMembers() {
        var replan = CoreGenerators.replanRecords().next();
        var followUp = CoreGenerators.followUpRecords().next();
        var trigger = CoreGenerators.replanTriggers().next();
        var path = "/" + Generators.letterStrings(3, 20).next();
        var charged = before.loopBackIteration() + 1;

        inTransaction(true, transaction -> {
            store.update(transaction, status -> status.toBuilder().loopBackIteration(charged)
                    .outlineLoopBacks(status.outlineLoopBacks() + 1).build().withReplans(List.of(replan)).withFollowUps(List.of(followUp))
                    .withReplanPending(trigger).withWorktreePath(path));
            IdentifierCounters.allocate(IdentifierCounters.Kind.REPLAN_ID, transaction);
            store.writeTransition(transaction, before, reached);
        });

        var stored = stored();
        assertAll(
                () -> assertEquals(reached.state(), stored.state(), "the transition should be stored"),
                () -> assertEquals(List.of(replan), stored.replans(), "the re-planning record should be kept"),
                () -> assertEquals(List.of(followUp), stored.followUps(), "the follow-up should be kept"),
                () -> assertEquals(trigger, stored.replanPending(), "the pending trigger should be kept"),
                () -> assertEquals(charged, stored.loopBackIteration(), "the charged loop-back should be kept"),
                () -> assertEquals(before.outlineLoopBacks() + 1, stored.outlineLoopBacks(),
                        "the outline loop-back should be kept"),
                () -> assertEquals(path, stored.worktreePath(), "the worktree path should be kept"),
                () -> assertTrue(stored.counters().next(IdentifierCounters.Kind.REPLAN_ID) > 1,
                        "the allocated counter should be kept"));
    }

    @Test
    @DisplayName("a transition is refused over another staged change and over a member both sides changed")
    void refusesAConflict() {
        var mine = before.withWorktreePath("/" + Generators.letterStrings(3, 9).next());
        var theirs = "/" + Generators.letterStrings(10, 20).next();

        inTransaction(false, transaction -> {
            store.update(transaction, status -> status.withState("finalize.other"));
            assertThrows(IllegalArgumentException.class, () -> store.writeTransition(transaction, before, reached),
                    "another staged position should be refused");
            assertThrows(IllegalArgumentException.class, () -> store.writeTransition(transaction, before, before),
                    "a transition that moved nothing is no exception");
        });
        inTransaction(false, transaction -> {
            store.update(transaction, status -> status.withWorktreePath(theirs));
            assertThrows(IllegalArgumentException.class, () -> store.writeTransition(transaction, before, mine),
                    "a member changed twice should be refused");
        });
    }

    @Test
    @DisplayName("a transition that moved nothing writes nothing and answers the staged status")
    void unmovedTransitionAnswersTheStagedStatus() {
        var gap = CoreGenerators.gapRecords().next();
        var answered = new ArrayList<WorkflowStatus>();

        inTransaction(false, transaction -> answered.add(store.writeTransition(transaction, before, before)));
        inTransaction(true, transaction -> {
            GapAppender.append(transaction, gap);
            answered.add(store.writeTransition(transaction, before, before));
        });

        assertAll(
                () -> assertEquals(List.of(before, before.withGaps(List.of(gap))), answered,
                        "the answer should be what the store holds"),
                () -> assertEquals(answered.getLast(), stored(), "the gap should be stored"));
    }

    @Test
    @DisplayName("a gap in a scope that is no plan is refused")
    void refusesAnotherScope() throws Exception {
        scope = JournalScope.workspace(base, "project-" + CoreGenerators.lowerCaseWords(3, 20).next());
        Files.createDirectories(scope.journalFile().getParent());
        store = new WorkflowStatusStore(scope);
        var gap = CoreGenerators.gapRecords().next();

        inTransaction(false, transaction -> {
            store.write(transaction, ReplanRecordTest.read(WorkflowStatusCodecTest.WORKSPACE));
            assertThrows(IllegalArgumentException.class, () -> GapAppender.append(transaction, gap),
                    "a workspace should hold no gap");
        });
    }
}
