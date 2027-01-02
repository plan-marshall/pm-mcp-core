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
import static org.easymock.EasyMock.createStrictMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.replay;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiFunction;
import java.util.stream.Stream;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.execute.DeliverableBuildFate.Fate;
import de.planmarshall.workflow.execute.DeliverableBuildFate.Input;
import de.planmarshall.workflow.plan.BuildMapRouting;
import de.planmarshall.workflow.plan.DeliverableBuildScope;
import de.planmarshall.workflow.testing.generators.WorkflowGenerators;

/**
 * The fates of the per-deliverable build ({@link DeliverableBuildFate}): every end of the build maps to one of four
 * fates, only a job that did not succeed and left no {@code kind=build} row gets one here, and every fate but green
 * enters the remediation with the cause {@code deliverable}.
 */
@EnableGeneratorController
@DisplayName("Deliverable build fates")
class DeliverableBuildFateTest {

    @TempDir
    Path base;

    private ReplanFixtures plan;

    @BeforeEach
    void createPlan() {
        plan = new ReplanFixtures(base);
    }

    // module-tests is a gate kind of the build notation
    private static final String GATE = "module-tests";

    private String module;

    private Input.InputBuilder input(Outcome outcome) {
        module = ExecuteTestData.text();
        return Input.builder().deliverableId("D1").jobOutcome(outcome).jobId(ExecuteTestData.buildJobId())
                .gateKind(GATE).buildSystem("maven").modules(List.of(module))
                .worktreeSha(ExecuteTestData.worktreeSha()).at(AT);
    }

    private Fate settle(Input input) {
        return plan.committed(transaction -> DeliverableBuildFate.settle(plan.scope(), transaction, input));
    }

    private List<ChangeLedgerRecord> buildRows() {
        return ExecuteTestData.rows(new ChangeLedger(plan.scope())).stream()
                .filter(row -> row.kind() == Kind.BUILD).toList();
    }

    private static ChangeLedgerRecord.ChangeLedgerRecordBuilder row(String worktreeSha, Outcome outcome) {
        return ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(worktreeSha)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(GATE).buildSystem("maven")
                .outcome(outcome).recordedAt(AT);
    }

    private void append(ChangeLedgerRecord written) {
        plan.committed(transaction -> {
            new ChangeLedger(plan.scope()).append(transaction, written);
            return null;
        });
    }

    /** The fate the state catalogue gives each end of a build job. */
    private static Fate expected(Outcome outcome) {
        return switch (outcome) {
            case SUCCEEDED -> Fate.GREEN;
            case FAILED -> Fate.RED;
            case CANCELLED -> Fate.CANCELLED;
            case FAILED_UNPARSED, REFUSED, TIMED_OUT, KILLED, INDETERMINATE -> Fate.INDETERMINATE;
        };
    }

    @ParameterizedTest(name = "a job that ends {0}")
    @EnumSource(Outcome.class)
    @DisplayName("each end of the build job has its fate and its cause, and a job that did not succeed its row")
    void everyEndOfTheJobIsSettled(Outcome end) {
        var given = input(end).build();

        var fate = settle(given);

        var rows = buildRows();
        var green = end == Outcome.SUCCEEDED;
        assertAll("The settled build",
                () -> assertEquals(expected(end), fate, "The end state maps to its fate"),
                () -> assertEquals(green ? 0 : 1, rows.size(), "Only a job that did not succeed owes a row"),
                () -> assertEquals(green ? List.of() : List.of(end), rows.stream().map(ChangeLedgerRecord::outcome)
                        .toList(), "The row carries the end state"),
                () -> assertEquals(green ? List.of() : List.of(given.jobId()), rows.stream()
                        .map(ChangeLedgerRecord::jobId).toList(), "The row names the build job"),
                () -> assertEquals(green ? null : RemediationCause.DELIVERABLE,
                        plan.status().remediationCause(), "Only a fate that is not green sets the cause"));
    }

    @Test
    @DisplayName("the row the job runtime wrote, which carries no job id, is read and never written a second time")
    void rowOfTheJobIsNotWrittenTwice() {
        var given = input(Outcome.FAILED).build();
        var written = row(given.worktreeSha(), Outcome.FAILED).modules(List.of(module)).build();
        append(written);

        var fate = settle(given);

        assertAll("The build whose job wrote its row",
                () -> assertEquals(Fate.RED, fate, "A failed build is red"),
                () -> assertEquals(List.of(written), buildRows(), "The ledger holds the job's row alone"),
                () -> assertEquals(RemediationCause.DELIVERABLE, plan.status().remediationCause(),
                        "A red build sets the cause deliverable"));
    }

    @Test
    @DisplayName("a failed build whose red a baseline-red proof of the same tree covers is green and enters no remediation")
    void baselineRedProofPasses() {
        var given = input(Outcome.FAILED).build();
        append(ExecuteTestData.baselineRow(GATE, given.worktreeSha(), AT));

        var fate = settle(given);

        assertAll("The build that is red through the baseline alone",
                () -> assertEquals(Fate.GREEN, fate, "The baseline-only red passes"),
                () -> assertEquals(List.of(), buildRows(), "No failed row hides the proof"),
                () -> assertNull(plan.status().remediationCause(), "No remediation is entered"));
    }

    @Test
    @DisplayName("a proof of the tree does not turn an unclaimed path or a cancelled build green")
    void proofCoversOnlyAFailedEnd() {
        var unclaimed = input(Outcome.FAILED).scopeEndState("indeterminate").build();
        append(ExecuteTestData.baselineRow(GATE, unclaimed.worktreeSha(), AT));

        var fate = settle(unclaimed);
        var cancelled = settle(unclaimed.toBuilder().scopeEndState(null).jobOutcome(Outcome.CANCELLED).build());

        assertAll("The limits of the proof",
                () -> assertEquals(Fate.INDETERMINATE, fate, "The unclaimed path keeps the end indeterminate"),
                () -> assertEquals(Fate.CANCELLED, cancelled, "A cancelled build stays cancelled"),
                () -> assertEquals(List.of(Outcome.CANCELLED), buildRows().stream().map(ChangeLedgerRecord::outcome)
                        .toList(), "Only the cancelled job owes a row beside the proof"));
    }

    static Stream<Arguments> foreignRows() {
        return Stream.of(
                Arguments.of("a row of another tree", (BiFunction<Input, String, ChangeLedgerRecord>) (given,
                        other) -> row(ExecuteTestData.worktreeSha(), Outcome.FAILED).build()),
                Arguments.of("a row of another end", (BiFunction<Input, String, ChangeLedgerRecord>) (given,
                        other) -> row(given.worktreeSha(), Outcome.TIMED_OUT).build()),
                Arguments.of("a row scoped to another module", (BiFunction<Input, String, ChangeLedgerRecord>) (given,
                        other) -> row(given.worktreeSha(), Outcome.FAILED).modules(List.of(other)).build()));
    }

    @ParameterizedTest(name = "{0} is not the build's row")
    @MethodSource("foreignRows")
    @DisplayName("a row of another tree, another end or another module is not the build's row")
    void otherRowsAreNotTheBuildsRow(String name, BiFunction<Input, String, ChangeLedgerRecord> foreign) {
        var given = input(Outcome.FAILED).build();
        append(foreign.apply(given, ExecuteTestData.text()));

        settle(given);

        assertEquals(2, buildRows().size(), "The failed job wrote its own row");
    }

    @Test
    @DisplayName("a row of the whole tree covers the modules of the build")
    void wholeTreeRowCoversAModuleScope() {
        var given = input(Outcome.FAILED).build();
        append(row(given.worktreeSha(), Outcome.FAILED).build());

        settle(given);

        assertEquals(1, buildRows().size(), "No second row is written");
    }

    @Test
    @DisplayName("a fallback row is owed when one required module's latest row carries another outcome")
    void fallbackRowOwedForMixedLatestOutcomes() {
        var first = ExecuteTestData.text();
        var second = ExecuteTestData.text();
        var given = input(Outcome.FAILED).modules(List.of(first, second)).build();
        append(row(given.worktreeSha(), Outcome.FAILED).modules(List.of(first)).build());
        append(row(given.worktreeSha(), Outcome.SUCCEEDED).modules(List.of(second)).build());

        settle(given);

        assertEquals(3, buildRows().size(), "the failed job owes its own row");
    }

    @Test
    @DisplayName("the red row of one module behind a green whole tree is not the row of a failed whole-tree job")
    void redModuleIsNotTheRowOfAWholeTreeJob() {
        var given = input(Outcome.FAILED).modules(List.of()).build();
        append(row(given.worktreeSha(), Outcome.SUCCEEDED).build());
        append(row(given.worktreeSha(), Outcome.FAILED).modules(List.of(module)).build());

        settle(given);

        assertAll("the row of the whole-tree job",
                () -> assertEquals(3, buildRows().size(), "the failed job owes its own row"),
                () -> assertEquals(given.jobId(), buildRows().getLast().jobId(), "the last row names the job"));
    }

    @Test
    @DisplayName("a proof of one module is not the row of a failed job that ran another module too")
    void proofIsNotTheRowOfAFailedJob() {
        var first = ExecuteTestData.text();
        var second = ExecuteTestData.text();
        var given = input(Outcome.FAILED).modules(List.of(first, second)).build();
        append(row(given.worktreeSha(), Outcome.FAILED).modules(List.of(second)).build());
        // a proof the job runtime writes carries the outcome failed, as the row of a failed job does
        append(ExecuteTestData.baselineRow(GATE, given.worktreeSha(), AT).toBuilder().outcome(Outcome.FAILED)
                .modules(List.of(first)).build());

        settle(given);

        assertEquals(2, buildRows().size(), "the failed job owes its own row");
    }

    @ParameterizedTest(name = "a scope that ends {0} without a build is {1}")
    // succeeded, indeterminate and refused are the end states the build scope decides without a job
    @CsvSource({"succeeded,GREEN", "indeterminate,INDETERMINATE", "refused,INDETERMINATE"})
    @DisplayName("a scope that ends without a build job has its fate and its cause, and no build row certifies it")
    void scopeEndWithoutAJob(String endState, Fate expected) {
        var given = Input.builder().deliverableId("D2").scopeEndState(endState)
                .worktreeSha(ExecuteTestData.worktreeSha()).at(AT).build();

        var fate = settle(given);

        assertAll("The build that ran no job",
                () -> assertEquals(expected, fate, "The scope's end maps to its fate"),
                () -> assertEquals(List.of(), buildRows(), "No row is written for a build that did not run"),
                () -> assertEquals(expected == Fate.GREEN ? null : RemediationCause.DELIVERABLE,
                        plan.status().remediationCause(), "Only a fate that is not green sets the cause"));
    }

    @ParameterizedTest(name = "a job that ends {0} beside an unclaimed path")
    @EnumSource(value = Outcome.class, names = {"SUCCEEDED", "FAILED"})
    @DisplayName("a changed path no route claims keeps the end indeterminate whatever the build answers")
    void unclaimedPathKeepsTheEndIndeterminate(Outcome job) {
        var given = input(job).scopeEndState("indeterminate").build();

        var fate = settle(given);

        assertAll("The build beside an unclaimed path",
                () -> assertEquals(Fate.INDETERMINATE, fate, "The fate is indeterminate"),
                () -> assertEquals(RemediationCause.DELIVERABLE, plan.status().remediationCause(),
                        "The cause deliverable is set"));
    }

    @ParameterizedTest(name = "a build that ends {0}")
    @EnumSource(value = Outcome.class, names = {"SUCCEEDED", "FAILED"})
    @DisplayName("a stray path the remediation deleted again leaves the deliverable the end of its build")
    void deletedStrayPathLeavesTheEndOfTheBuild(Outcome job) {
        var claimed = ExecuteTestData.text();
        var stray = "stray/" + ExecuteTestData.text();
        BuildMapRouting routing = createStrictMock(BuildMapRouting.class);
        expect(routing.route(claimed)).andStubReturn(new BuildMapRouting.Module(ExecuteTestData.text()));
        expect(routing.route(stray)).andStubReturn(new BuildMapRouting.Unclaimed());
        replay(routing);
        var change = ChangeLedgerRecord.builder().kind(Kind.CHANGE).worktreeSha(ExecuteTestData.worktreeSha())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).deliverableId("D1").recordedAt(AT)
                .commitSha(WorkflowGenerators.commitShas().next())
                .changeOrigin(ChangeLedgerRecord.ChangeOrigin.PLAN_CHANGE).changedPaths(List.of(claimed, stray))
                .build();
        var scope = DeliverableBuildScope.of("D1", List.of(change), List.of(stray), List.of(claimed), routing);

        var fate = settle(input(job).scopeEndState(scope.endState()).build());

        assertAll("The remediated deliverable",
                () -> assertTrue(scope.runsBuild(), "The build of the claimed module runs"),
                () -> assertEquals(expected(job), fate, "The state ends with the end of the build"));
    }

    @Test
    @DisplayName("a build with neither a job outcome nor a scope end state is refused")
    void anEndIsRequired() {
        var incomplete = Input.builder().deliverableId("D1").worktreeSha(ExecuteTestData.worktreeSha()).at(AT);

        assertThrows(IllegalArgumentException.class, incomplete::build, "A build without an end is refused");
    }
}
