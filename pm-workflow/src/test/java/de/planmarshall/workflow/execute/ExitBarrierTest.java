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

import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.FreshnessGate;
import de.planmarshall.core.build.FreshnessVerdict;
import de.planmarshall.core.discovery.BuildMap;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.spi.WorktreeGitRead;
import de.planmarshall.core.store.PlanTaskRecord;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.execute.ExitBarrier.Input;
import de.planmarshall.workflow.execute.ExitBarrier.Route;
import de.planmarshall.workflow.execute.FreshnessVerdictSource.Freshness;
import de.planmarshall.workflow.execute.FreshnessVerdictSource.State;
import de.planmarshall.workflow.plan.BuildMapRouting;
import de.planmarshall.workflow.plan.VerificationScope;

/**
 * The exit barrier of Phase 5 ({@link ExitBarrier}): the phase ends only when the pending-tasks gate with a clean
 * tree and the freshness gate agree. The status read of the tree and the freshness verdict are EasyMock doubles of
 * their ports.
 */
@EnableGeneratorController
@DisplayName("Exit barrier of the execute phase")
class ExitBarrierTest {

    private static final Freshness FRESH = new Freshness(State.FRESH, List.of());

    private WorktreeGitRead git;

    private FreshnessVerdictSource freshness;

    private String sha;

    @BeforeEach
    void createPorts() {
        git = createStrictMock(WorktreeGitRead.class);
        freshness = createStrictMock(FreshnessVerdictSource.class);
        sha = ExecuteTestData.worktreeSha();
    }

    private static PlanTaskRecord task(String id, String... dependsOn) {
        return ReplanFixtures.task(id, "D1", List.of(dependsOn));
    }

    private static PlanTaskRecord completed(String id, String... dependsOn) {
        return task(id, dependsOn).start().complete();
    }

    private static PlanTaskRecord infeasible(String id) {
        return task(id).start().infeasible(PlanTaskRecord.Disposition.builder()
                .by(PlanTaskRecord.DispositionBy.WORKER).reason(ExecuteTestData.text()).recordedAt(ReplanFixtures.AT)
                .build());
    }

    private Input.InputBuilder input(PlanTaskRecord... tasks) {
        return Input.builder().tasks(List.of(tasks)).settledInfeasible(Set.of()).sweepWorktreeSha(sha)
                .worktreeSha(sha);
    }

    private ExitBarrier.Result evaluate(Input input, String porcelain, Freshness verdict) {
        expect(git.statusPorcelain()).andReturn(WorktreeGitRead.Result.of(porcelain));
        expect(freshness.verdict(sha)).andReturn(verdict);
        replay(git, freshness);
        var result = ExitBarrier.evaluate(input, git, freshness);
        verify(git, freshness);
        return result;
    }

    /** One porcelain v1 entry of a modified path, NUL-terminated as {@code -z} writes it. */
    private static String modified(String path) {
        return " M " + path + "\0";
    }

    @Test
    @DisplayName("the barrier behind a sweep that had nothing to build passes on the gate's own verdict exempt")
    void sweepWithNothingToBuildPasses() {
        var scope = VerificationScope.of(List.of(), List.of(), createStrictMock(BuildMapRouting.class));
        var sweep = VerifySweepVerdict.of(VerifySweepVerdict.Input.builder().constituents(List.of())
                .worktreeSha(sha).ledger(List.of()).scope(scope).build(), null);
        var gate = FreshnessGate.evaluate(FreshnessGate.Input.builder().ledgerReadable(true).ledgerRows(List.of())
                .registeredNotations(Set.of()).requiredNotations(Set.of()).requiredModules(Map.of())
                .buildSystems(Set.of())
                .buildNotNecessary(scope.buildsNothing()).liveWorktreeSha(sha)
                .routePrecedence(new RoutePrecedence(new BuildMap(Map.of()))).diffPathsSinceHead(head -> List.of())
                .dirtyPathsNow(List.of()).build());

        var result = evaluate(input(completed("TASK-001")).build(), "", new Freshness(
                State.valueOf(gate.status().name()), List.of()));

        assertAll("The plan that changed nothing a module builds",
                () -> assertEquals(VerifySweepVerdict.Exit.ALL_GREEN, sweep.exit(), "The empty sweep is all green"),
                () -> assertEquals(FreshnessVerdict.Status.EXEMPT, gate.status(), "The freshness gate is exempt"),
                () -> assertEquals(Route.PASS, result.route(), "The barrier behind it passes"));
    }

    static Stream<Arguments> taskGates() {
        return Stream.of(
                Arguments.of("every task completed", List.of(completed("TASK-001"), completed("TASK-002",
                        "TASK-001")), Set.of(), Route.PASS),
                Arguments.of("a task is runnable", List.of(completed("TASK-001"), task("TASK-002", "TASK-001")),
                        Set.of(), Route.RUNNABLE_OPEN),
                Arguments.of("a task in progress and none pending", List.of(completed("TASK-001"),
                        task("TASK-002", "TASK-001").start()), Set.of(), Route.RUNNABLE_OPEN),
                Arguments.of("a pending task behind an unanswered infeasible one", List.of(infeasible("TASK-001"),
                        task("TASK-002", "TASK-001")), Set.of(), Route.NONE_RUNNABLE),
                Arguments.of("no pending task, one unanswered infeasible task", List.of(completed("TASK-001"),
                        infeasible("TASK-002")), Set.of(), Route.NONE_RUNNABLE),
                Arguments.of("no pending task, the infeasible task answered", List.of(completed("TASK-001"),
                        infeasible("TASK-002")), Set.of("TASK-002"), Route.PASS),
                Arguments.of("an answered infeasible task whose successor still waits", List.of(
                                infeasible("TASK-001"), task("TASK-002", "TASK-001")), Set.of("TASK-001"),
                        Route.GUARD_INDETERMINATE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("taskGates")
    @DisplayName("the pending-tasks gate routes from the table of task states over a clean and fresh tree")
    void tasksGateFollowsTheTable(String name, List<PlanTaskRecord> tasks, Set<String> answered, Route expected) {
        var given = Input.builder().tasks(tasks).settledInfeasible(answered).sweepWorktreeSha(sha)
                .worktreeSha(sha).build();

        var result = evaluate(given, "", FRESH);

        assertEquals(expected, result.route(), "The barrier takes the route of the table");
    }

    @Test
    @DisplayName("an answered infeasible task whose successors still wait is refused with the tasks named")
    void waitingSuccessorsAreNamed() {
        var given = input(infeasible("TASK-001"), task("TASK-002", "TASK-001"))
                .settledInfeasible(Set.of("TASK-001")).build();

        var result = evaluate(given, "", FRESH);

        assertAll("The waiting successors",
                () -> assertEquals(Route.GUARD_INDETERMINATE, result.route(), "The barrier does not pass"),
                () -> assertEquals(ExitBarrier.SUCCESSORS_WAITING, result.reason(), "The reason names the case"),
                () -> assertEquals(List.of("TASK-002"), result.tasks(), "The waiting task is named"));
    }

    @Test
    @DisplayName("a rename in the worktree column is one path, and its origin is no entry of its own")
    void renameInTheWorktreeColumn() {
        var renamed = ExecuteTestData.path();
        var after = ExecuteTestData.path();

        // " R" is the porcelain v1 status of a rename in the worktree column, followed by the origin path
        var result = evaluate(input(completed("TASK-001")).build(),
                " R " + renamed + "\0" + ExecuteTestData.path() + "\0" + modified(after), FRESH);

        assertEquals(List.of(renamed, after), result.dirtyPaths(), "The origin path is skipped");
    }

    @Test
    @DisplayName("a dirty tree with fresh evidence routes dirty, names the path and still reads the freshness gate")
    void dirtyTreeWithFreshEvidence() {
        var path = ExecuteTestData.path();
        var renamed = ExecuteTestData.path();

        var result = evaluate(input(completed("TASK-001")).build(),
                modified(path) + "R  " + renamed + "\0" + ExecuteTestData.path() + "\0", FRESH);

        assertAll("The dirty tree",
                () -> assertEquals(Route.DIRTY, result.route(), "The barrier routes dirty"),
                () -> assertEquals(List.of(path, renamed), result.dirtyPaths(), "The uncommitted paths are named"),
                () -> assertEquals(Optional.of(RemediationCause.EXIT_BARRIER), result.remediationCause(),
                        "The route writes the cause exit_barrier"));
    }

    @Test
    @DisplayName("a dirty tree is handled before open tasks and before stale evidence")
    void dirtyComesFirst() {
        var result = evaluate(input(task("TASK-001")).build(), modified(ExecuteTestData.path()),
                new Freshness(State.STALE, List.of("last_build_failed")));

        assertAll("The order of the routes",
                () -> assertEquals(Route.DIRTY, result.route(), "Dirty is routed first"),
                // last_build_failed is a stale reason of the closed list of the specification
                () -> assertEquals(List.of("last_build_failed"), result.staleReasons(),
                        "The result still carries the stale reason"));
    }

    @ParameterizedTest
    // stale reasons a rebuild clears, from the closed list of the specification
    @ValueSource(strings = {"last_build_failed", "no_successful_build", "missing_module_build",
            "tree_modified_since_build"})
    @DisplayName("a clean tree with stale or undecidable evidence a rebuild clears routes stale with its reasons")
    void cleanTreeWithStaleEvidence(String reason) {
        var state = "missing_module_build".equals(reason) ? State.UNDECIDABLE : State.STALE;

        var result = evaluate(input(completed("TASK-001")).build(), "", new Freshness(state, List.of(reason)));

        assertAll("The stale evidence",
                () -> assertEquals(Route.STALE, result.route(), "The barrier routes stale"),
                () -> assertEquals(List.of(reason), result.staleReasons(), "The stale reason is carried"),
                () -> assertTrue(result.remediationCause().isEmpty(), "No remediation cause is written"));
    }

    @ParameterizedTest
    // the reasons no sweep clears, from the closed list of the specification
    @ValueSource(strings = {"unrecognized_build_notation", "ledger_unreadable", "worktree_sha_unavailable"})
    @DisplayName("a freshness gate that cannot be read is guard_indeterminate, never a pass and never stale")
    void unreadableFreshnessGate(String reason) {
        var state = "ledger_unreadable".equals(reason) ? State.STALE : State.UNDECIDABLE;

        var result = evaluate(input(completed("TASK-001")).build(), "", new Freshness(state, List.of(reason)));

        assertAll("The unreadable freshness gate",
                () -> assertEquals(Route.GUARD_INDETERMINATE, result.route(), "The barrier is indeterminate"),
                () -> assertEquals(reason, result.reason(), "The reason is the stale reason"));
    }

    @Test
    @DisplayName("an undecidable freshness without a reason is guard_indeterminate, never a pass")
    void undecidableWithoutReason() {
        var result = evaluate(input(completed("TASK-001")).build(), "", new Freshness(State.UNDECIDABLE,
                List.of()));

        assertEquals(Route.GUARD_INDETERMINATE, result.route(), "An unexplained verdict is no pass");
    }

    @Test
    @DisplayName("a tree status that cannot be read is guard_indeterminate with the failure, never a pass")
    void unreadableTreeStatus() {
        var failure = ExecuteTestData.text();
        expect(git.statusPorcelain()).andReturn(WorktreeGitRead.Result.failed(failure));
        expect(freshness.verdict(sha)).andReturn(FRESH);
        replay(git, freshness);

        var result = ExitBarrier.evaluate(input(completed("TASK-001")).build(), git, freshness);

        verify(git, freshness);
        assertAll("The unreadable tree status",
                () -> assertEquals(Route.GUARD_INDETERMINATE, result.route(), "The barrier is indeterminate"),
                () -> assertEquals(ExitBarrier.TREE_STATUS_UNREADABLE, result.reason(), "The reason names the gate"),
                () -> assertTrue(result.dirtyPaths().isEmpty(), "No path is named dirty"));
    }

    @Test
    @DisplayName("a worktree_sha that moved after the sweep is stale even when the current tree has fresh evidence")
    void movedWorktreeShaIsStale() {
        var moved = ExecuteTestData.worktreeSha();
        expect(git.statusPorcelain()).andReturn(WorktreeGitRead.Result.of(""));
        expect(freshness.verdict(moved)).andReturn(FRESH);
        replay(git, freshness);

        var result = ExitBarrier.evaluate(input(completed("TASK-001")).worktreeSha(moved).build(), git, freshness);

        verify(git, freshness);
        assertAll("The moved tree",
                () -> assertEquals(Route.STALE, result.route(), "The barrier routes stale"),
                () -> assertEquals(List.of(ExitBarrier.TREE_MODIFIED), result.staleReasons(),
                        "The reason is the modified tree"));
    }

    @ParameterizedTest
    @DisplayName("a moved worktree_sha keeps the stale reason of the source: a failed build is no modified tree")
    // the reason codes of the freshness derivation a rebuild clears
    @ValueSource(strings = {"last_build_failed", "no_successful_build", "missing_module_build"})
    void movedWorktreeShaKeepsTheStaleReason(String reason) {
        var moved = ExecuteTestData.worktreeSha();
        expect(git.statusPorcelain()).andReturn(WorktreeGitRead.Result.of(""));
        expect(freshness.verdict(moved)).andReturn(new Freshness(State.STALE, List.of(reason)));
        replay(git, freshness);

        var result = ExitBarrier.evaluate(input(completed("TASK-001")).worktreeSha(moved).build(), git, freshness);

        verify(git, freshness);
        assertAll("The moved tree with stale evidence",
                () -> assertEquals(Route.STALE, result.route(), "The barrier routes stale"),
                () -> assertEquals(List.of(reason), result.staleReasons(), "The reason of the source is kept"));
    }

    @Test
    @DisplayName("a moved worktree_sha does not hide a ledger that cannot be read: guard_indeterminate, never stale")
    void movedWorktreeShaKeepsTheUnreadableReason() {
        var moved = ExecuteTestData.worktreeSha();
        expect(git.statusPorcelain()).andReturn(WorktreeGitRead.Result.of(""));
        // ledger_unreadable is a reason code of the freshness derivation
        expect(freshness.verdict(moved)).andReturn(new Freshness(State.STALE, List.of("ledger_unreadable")));
        replay(git, freshness);

        var result = ExitBarrier.evaluate(input(completed("TASK-001")).worktreeSha(moved).build(), git, freshness);

        verify(git, freshness);
        assertAll("The moved tree with an unreadable ledger",
                () -> assertEquals(Route.GUARD_INDETERMINATE, result.route(), "The barrier is indeterminate"),
                () -> assertEquals("ledger_unreadable", result.reason(), "The reason is the unreadable ledger"));
    }

    @Test
    @DisplayName("a worktree_sha that cannot be measured is guard_indeterminate with worktree_sha_unavailable")
    void unavailableWorktreeSha() {
        expect(git.statusPorcelain()).andReturn(WorktreeGitRead.Result.of(""));
        replay(git, freshness);

        var result = ExitBarrier.evaluate(input(completed("TASK-001")).worktreeSha(null).build(), git, freshness);

        verify(git, freshness);
        assertAll("The unmeasured tree",
                () -> assertEquals(Route.GUARD_INDETERMINATE, result.route(), "The barrier is indeterminate"),
                () -> assertEquals(ExitBarrier.SHA_UNAVAILABLE, result.reason(), "The reason is the missing hash"),
                () -> assertNull(result.remediationCause().orElse(null), "No remediation cause is written"));
    }

    @Test
    @DisplayName("the result counts the tasks of every status and lists each task that is not completed")
    void countsEveryStatus() {
        var tasks = new ArrayList<PlanTaskRecord>(List.of(completed("TASK-001"), infeasible("TASK-002"),
                task("TASK-003")));

        var result = evaluate(Input.builder().tasks(tasks).settledInfeasible(Set.of()).sweepWorktreeSha(sha)
                .worktreeSha(sha).build(), "", FRESH);

        assertAll("The reported tasks",
                () -> assertEquals(1, result.counts().get(PlanTaskRecord.Status.COMPLETED), "One task is completed"),
                () -> assertEquals(1, result.counts().get(PlanTaskRecord.Status.INFEASIBLE), "One task is counted infeasible"),
                () -> assertEquals(1, result.counts().get(PlanTaskRecord.Status.PENDING), "One task is counted pending"),
                () -> assertEquals(0, result.counts().get(PlanTaskRecord.Status.REMOVED), "No task is counted removed"),
                () -> assertEquals(List.of("TASK-002", "TASK-003"), result.unfinished().stream()
                        .map(ExitBarrier.Unfinished::taskId).toList(), "Every task not completed is listed"),
                () -> assertEquals(tasks.get(1).disposition(), result.unfinished().getFirst().disposition(),
                        "The infeasible task keeps its disposition"),
                () -> assertNotEquals(Route.PASS, result.route(), "Open work is never a pass"));
    }

    @Test
    @DisplayName("a pass still lists the answered infeasible task with its disposition")
    void passListsTheAnsweredTask() {
        var answered = infeasible("TASK-002");

        var result = evaluate(input(completed("TASK-001"), answered).settledInfeasible(Set.of("TASK-002")).build(),
                "", FRESH);

        assertAll("The pass beside an answered task",
                () -> assertEquals(Route.PASS, result.route(), "The barrier passes the plan"),
                () -> assertEquals(List.of(new ExitBarrier.Unfinished("TASK-002", PlanTaskRecord.Status.INFEASIBLE,
                        answered.disposition())), result.unfinished(), "The answered task is still reported"));
    }

    @Test
    @DisplayName("the reasons no sweep clears are exactly those of the freshness derivation, each reason decided here")
    void unclearableReasonsAreFreshnessReasons() {
        var unclearable = Arrays.stream(FreshnessVerdict.Reason.values()).filter(reason -> !sweepClears(reason))
                .map(FreshnessVerdict.Reason::wireName).collect(Collectors.toSet());

        assertEquals(ExitBarrier.UNCLEARABLE, unclearable, "The barrier holds each unclearable reason");
    }

    /** Exhaustive without a default: a reason added to the derivation does not compile until it is decided. */
    private static boolean sweepClears(FreshnessVerdict.Reason reason) {
        return switch (reason) {
            case TREE_MODIFIED_SINCE_BUILD, LAST_BUILD_FAILED, NO_SUCCESSFUL_BUILD, MISSING_MODULE_BUILD -> true;
            case UNRECOGNIZED_BUILD_NOTATION, LEDGER_UNREADABLE, WORKTREE_SHA_UNAVAILABLE -> false;
        };
    }

    @Test
    @DisplayName("the dirty route writes remediation_cause exit_barrier into the status, a pass writes none")
    void settleWritesTheCause(@TempDir Path base) {
        var plan = new ReplanFixtures(base);
        var dirty = evaluate(input(completed("TASK-001")).build(), modified(ExecuteTestData.path()), FRESH);

        plan.committed(transaction -> {
            ExitBarrier.settle(plan.scope(), transaction, dirty);
            return null;
        });

        assertEquals(RemediationCause.EXIT_BARRIER, plan.status().remediationCause(),
                "The status holds the cause exit_barrier");
    }
}
