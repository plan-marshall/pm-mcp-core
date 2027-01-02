/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.execute;

import static de.planmarshall.workflow.engine.ReplanFixtures.AT;
import static de.planmarshall.workflow.engine.ReplanFixtures.PLAN;
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.cuioss.test.juli.LogAsserts;
import de.cuioss.test.juli.TestLogLevel;
import de.cuioss.test.juli.junit5.EnableTestLogger;
import de.planmarshall.core.spi.PlanWorktrees;
import de.planmarshall.core.spi.PlanWorktrees.Outcome;
import de.planmarshall.core.spi.PlanWorktrees.PlanWorktree;
import de.planmarshall.core.store.WorkflowStatusCodec;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.execute.WorktreeInit.Action;
import de.planmarshall.workflow.execute.WorktreeInit.Failed;
import de.planmarshall.workflow.execute.WorktreeInit.Ready;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/**
 * The worktree initialisation of {@code execute.worktree-init} ({@link WorktreeInit}) over an EasyMock double of the
 * worktree port: the worktree and its record {@code worktree_path} agree after a stop at either point, and no second
 * branch is created.
 */
@EnableGeneratorController
@EnableTestLogger
@DisplayName("Worktree initialisation")
class WorktreeInitTest {

    @TempDir
    Path base;

    private ReplanFixtures plan;

    private PlanWorktrees worktrees;

    private String branch;

    private String baseRef;

    private PlanWorktree worktree;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
        worktrees = createStrictMock(PlanWorktrees.class);
        branch = "feature/" + ExecuteTestData.text();
        baseRef = ExecuteTestData.commit();
        plan.update(status -> status.withMainSha(baseRef));
        worktree = new PlanWorktree(ExecuteTestData.absolutePath(), branch);
    }

    private WorktreeInit.Outcome run() {
        return run(new WorktreeInit.AtBase());
    }

    private WorktreeInit.Outcome run(WorktreeInit.Start start) {
        var input = new WorktreeInit.Input(PLAN, branch, start);
        return plan.committed(transaction -> WorktreeInit.run(plan.scope(), transaction, input, worktrees));
    }

    private void expectCreation() {
        expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
        expect(worktrees.branchExists(branch)).andReturn(new Outcome.Done<>(false));
        expect(worktrees.create(PLAN, branch, baseRef)).andReturn(new Outcome.Done<>(worktree));
        expectPlanningTreeGone();
    }

    /** Directory layout: planning-<plan id> is the planning tree of the plan. */
    private void expectPlanningTreeGone() {
        expect(worktrees.discardDetached("planning-" + PLAN)).andReturn(new Outcome.Done<>(true));
    }

    private void expectKept() {
        expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.of(worktree)));
        expectPlanningTreeGone();
    }

    @Test
    @DisplayName("creates the branch and the worktree at main_sha, records worktree_path and lets the planning tree go")
    void firstCreation() {
        expectCreation();
        replay(worktrees);

        var ready = assertInstanceOf(Ready.class, run(), "The first entry ends ready");

        verify(worktrees);
        assertAll("The first creation",
                () -> assertEquals(Action.CREATED, ready.action(), "The worktree is created"),
                () -> assertEquals(worktree.path(), ready.worktreePath(), "The outcome names the path"),
                () -> assertEquals(worktree.path(), plan.status().worktreePath(), "The status records the path"));
    }

    @Test
    @DisplayName("adopts the worktree a stop between its creation and the record left behind, with no second branch")
    void stopBetweenWorktreeAndRecord() {
        expectCreation();
        expectKept();
        replay(worktrees);
        var input = new WorktreeInit.Input(PLAN, branch, new WorktreeInit.AtBase());
        var stopped = plan.open(AT);
        WorktreeInit.run(plan.scope(), stopped, input, worktrees);
        var recordedAtTheStop = plan.status().worktreePath();

        var ready = assertInstanceOf(Ready.class, run(), "The retry ends ready");

        verify(worktrees);
        assertAll("The retry after the stop",
                () -> assertNull(recordedAtTheStop, "The stopped transaction recorded nothing"),
                () -> assertEquals(Action.ADOPTED, ready.action(), "The unrecorded worktree is adopted"),
                () -> assertEquals(worktree.path(), plan.status().worktreePath(), "The status records the path"));
    }

    @Test
    @DisplayName("keeps the recorded worktree after a stop between the record and the end of the state")
    void stopBetweenRecordAndEnd() {
        expectCreation();
        expectKept();
        replay(worktrees);
        run();
        var recorded = plan.status();

        var ready = assertInstanceOf(Ready.class, run(), "The retry ends ready");

        verify(worktrees);
        assertAll("The retry after the record",
                () -> assertEquals(Action.KEPT, ready.action(), "The recorded worktree is kept"),
                () -> assertEquals(recorded.worktreePath(), plan.status().worktreePath(),
                        "The recorded path is unchanged"));
    }

    @Test
    @DisplayName("adopts the kept worktree at a re-entry after loop_back_outline and changes nothing")
    void reentryAdoptsAndChangesNothing() {
        plan.update(status -> status.withWorktreePath(worktree.path()));
        expectKept();
        replay(worktrees);
        var before = plan.status();

        var ready = assertInstanceOf(Ready.class, run(), "The re-entry ends ready");

        verify(worktrees);
        assertAll("The re-entry",
                () -> assertEquals(Action.KEPT, ready.action(), "The kept worktree is adopted as it is"),
                () -> assertEquals(before, plan.status(), "The status is the one before the re-entry"));
    }

    @Test
    @DisplayName("recreates a deleted worktree from the plan's branch, never from a second branch")
    void deletedWorktreeIsRecreatedFromTheBranch() {
        plan.update(status -> status.withWorktreePath(worktree.path()));
        expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
        expect(worktrees.branchExists(branch)).andReturn(new Outcome.Done<>(true));
        expect(worktrees.restore(PLAN, branch)).andReturn(new Outcome.Done<>(worktree));
        expectPlanningTreeGone();
        replay(worktrees);

        var ready = assertInstanceOf(Ready.class, run(), "The entry ends ready");

        verify(worktrees);
        assertAll("The recreated worktree",
                () -> assertEquals(Action.RECREATED, ready.action(), "The worktree is recreated"),
                () -> assertEquals(worktree.path(), plan.status().worktreePath(), "The status records the path"));
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.WORKTREE_RECREATED.resolveIdentifierString());
    }

    @Test
    @DisplayName("replaces a recorded path that is not the worktree's, so the record follows the worktree")
    void staleRecordFollowsTheWorktree() {
        plan.update(status -> status.withWorktreePath(ExecuteTestData.absolutePath()));
        expectKept();
        replay(worktrees);

        var ready = assertInstanceOf(Ready.class, run(), "The entry ends ready");

        assertAll("The stale record",
                () -> assertEquals(Action.ADOPTED, ready.action(), "The worktree is adopted"),
                () -> assertEquals(worktree.path(), plan.status().worktreePath(), "The status records its path"));
    }

    @Test
    @DisplayName("refuses a worktree of another branch (worktree_branch_mismatch) and records nothing")
    void worktreeOfAnotherBranchIsRefused() {
        var foreign = new PlanWorktree(worktree.path(), "feature/" + ExecuteTestData.text() + "-other");
        expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.of(foreign)));
        replay(worktrees);

        var failed = assertInstanceOf(Failed.class, run(), "The entry should fail");

        verify(worktrees);
        assertAll("The foreign worktree",
                () -> assertEquals(WorktreeInit.BRANCH_MISMATCH, failed.reason(), "The reason is the mismatch"),
                () -> assertNull(plan.status().worktreePath(), "No worktree path is recorded"));
    }

    @Test
    @DisplayName("refuses a recorded worktree whose branch is gone too (plan_branch_missing), never a new branch")
    void recordWithoutBranchIsRefused() {
        plan.update(status -> status.withWorktreePath(worktree.path()));
        expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
        expect(worktrees.branchExists(branch)).andReturn(new Outcome.Done<>(false));
        replay(worktrees);

        var failed = assertInstanceOf(Failed.class, run(), "The entry should fail");

        verify(worktrees);
        assertEquals(WorktreeInit.BRANCH_MISSING, failed.reason(), "The reason is the missing branch");
    }

    @Test
    @DisplayName("starts the branch of a land plan at its captured snapshot, which has no planning tree")
    void landPlanStartsAtItsSnapshot() {
        var snapshot = ExecuteTestData.commit();
        expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
        expect(worktrees.branchExists(branch)).andReturn(new Outcome.Done<>(false));
        expect(worktrees.create(PLAN, branch, snapshot)).andReturn(new Outcome.Done<>(worktree));
        replay(worktrees);

        var outcome = plan.committed(transaction -> WorktreeInit.run(plan.scope(), transaction,
                new WorktreeInit.Input(PLAN, branch, new WorktreeInit.AtSnapshot(snapshot)), worktrees));

        verify(worktrees);
        assertEquals(new Ready(worktree.path(), Action.CREATED), outcome, "The branch starts at the snapshot");
    }

    @Test
    @DisplayName("a land plan without its snapshot has no start, never the base")
    void landPlanWithoutSnapshot() {
        assertThrows(NullPointerException.class, () -> new WorktreeInit.AtSnapshot(null),
                "The missing snapshot is refused");
    }

    @Test
    @DisplayName("a preserved ref that is gone, or that cannot be read, creates nothing and leaves the planning tree")
    void preservedRefWithoutCommit() {
        var ref = "refs/pm-mcp/splits/" + PLAN + "/1";
        var reason = ExecuteTestData.text();
        for (var answer : List.of(new Outcome.Done<>(Optional.<String>empty()),
                new Outcome.Failed<Optional<String>>(reason))) {
            expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
            expect(worktrees.branchExists(branch)).andReturn(new Outcome.Done<>(false));
            expect(worktrees.commitOf(ref)).andReturn(answer);
        }
        replay(worktrees);
        var start = new WorktreeInit.AtPreservedRef(ref);

        var gone = run(start);
        var unread = run(start);

        verify(worktrees);
        assertAll("The ref without a commit",
                () -> assertEquals(new Failed("preserved_ref_missing"), gone, "A missing ref has its own reason"),
                () -> assertEquals(new Failed(reason), unread, "A failure of git is passed on"),
                () -> assertNull(plan.status().worktreePath(), "No worktree path is recorded"));
    }

    @Test
    @DisplayName("leaves the worktree of the plan 'planning-<plan id>' alone, which has the name of the planning tree")
    void worktreeOfANamesake() throws Exception {
        var name = "planning-" + PLAN;
        var store = new WorkflowStatusStore(plan.scope().ofPlan(name)).store();
        Files.createDirectories(store.getParent());
        Files.write(store, WorkflowStatusCodec.write(plan.status().toBuilder().scopeId(name)
                .worktreePath("/project/.marshall/local/worktrees/" + name).build()));
        expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.of(worktree)));
        replay(worktrees);

        assertInstanceOf(Ready.class, run(), "The entry ends ready");

        verify(worktrees);
    }

    @Test
    @DisplayName("a planning tree that cannot be removed is logged and does not hold the plan")
    void planningTreeStays() {
        var reason = ExecuteTestData.text();
        expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.of(worktree)));
        expect(worktrees.discardDetached("planning-" + PLAN)).andReturn(new Outcome.Failed<>(reason));
        replay(worktrees);

        var ready = assertInstanceOf(Ready.class, run(), "The entry ends ready");

        assertEquals(worktree.path(), ready.worktreePath(), "The plan goes on in its worktree");
        LogAsserts.assertSingleLogMessagePresentContaining(TestLogLevel.WARN,
                WorkflowLogMessages.WARN.PLANNING_TREE_KEPT.resolveIdentifierString());
    }

    @Test
    @DisplayName("refuses a plan without main_sha (base_not_stamped): its branch has nowhere to start")
    void unstampedPlanIsRefused() {
        plan.update(status -> status.toBuilder().retained(Map.of()).build());
        expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
        expect(worktrees.branchExists(branch)).andReturn(new Outcome.Done<>(false));
        replay(worktrees);

        var failed = assertInstanceOf(Failed.class, run(), "The entry should fail");

        verify(worktrees);
        assertEquals("base_not_stamped", failed.reason(), "The reason is the missing base stamp");
    }

    /** The port operation that fails. */
    enum FailingCall {
        FIND, BRANCH_EXISTS, CREATE, RESTORE
    }

    @ParameterizedTest
    @EnumSource(FailingCall.class)
    @DisplayName("returns the failure of the port as its reason and records no worktree path")
    void portFailureIsReturned(FailingCall failing) {
        var reason = ExecuteTestData.text();
        switch (failing) {
            case FIND -> expect(worktrees.find(PLAN)).andReturn(new Outcome.Failed<>(reason));
            case BRANCH_EXISTS -> {
                expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
                expect(worktrees.branchExists(branch)).andReturn(new Outcome.Failed<>(reason));
            }
            case CREATE -> {
                expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
                expect(worktrees.branchExists(branch)).andReturn(new Outcome.Done<>(false));
                expect(worktrees.create(PLAN, branch, baseRef)).andReturn(new Outcome.Failed<>(reason));
            }
            case RESTORE -> {
                expect(worktrees.find(PLAN)).andReturn(new Outcome.Done<>(Optional.empty()));
                expect(worktrees.branchExists(branch)).andReturn(new Outcome.Done<>(true));
                expect(worktrees.restore(PLAN, branch)).andReturn(new Outcome.Failed<>(reason));
            }
        }
        replay(worktrees);

        var failed = assertInstanceOf(Failed.class, run(), "The entry should fail");

        verify(worktrees);
        assertAll("The failed port call",
                () -> assertEquals(reason, failed.reason(), "The reason is the port's failure"),
                () -> assertNull(plan.status().worktreePath(), "No worktree path is recorded"));
    }
}
