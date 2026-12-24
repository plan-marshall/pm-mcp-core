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
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.util.List;


import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.workflow.engine.ReplanFixtures;
import de.planmarshall.workflow.execute.DeliverableBuildFate.Fate;
import de.planmarshall.workflow.execute.DeliverableBuildFate.Input;

/**
 * The fates of the per-deliverable build ({@link DeliverableBuildFate}): every end of the build maps to one of four
 * fates, has its one {@code kind=build} row in the change ledger, and every fate but green enters the remediation
 * with the cause {@code deliverable}.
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

    private static Outcome outcome(String wireName) {
        return Outcome.fromWireName(wireName).orElseThrow();
    }

    // module-tests is a gate kind of the build notation
    private static final String GATE = "module-tests";

    private Input.InputBuilder input(Outcome outcome) {
        return Input.builder().deliverableId("D1").jobOutcome(outcome).jobId(ExecuteTestData.buildJobId())
                .modules(List.of(ExecuteTestData.text())).worktreeSha(ExecuteTestData.worktreeSha()).at(AT);
    }

    private Fate settle(Input input) {
        return plan.committed(transaction -> DeliverableBuildFate.settle(plan.scope(), transaction, input));
    }

    private List<ChangeLedgerRecord> buildRows() {
        return ExecuteTestData.rows(new ChangeLedger(plan.scope())).stream()
                .filter(row -> row.kind() == Kind.BUILD).toList();
    }

    @ParameterizedTest(name = "{0} is {1}")
    // the end states of a build job and the four fates are the contract of the state catalogue
    @CsvSource({"succeeded,GREEN", "failed,RED", "cancelled,CANCELLED", "failed_unparsed,INDETERMINATE",
            "refused,INDETERMINATE", "timed_out,INDETERMINATE", "killed,INDETERMINATE",
            "indeterminate,INDETERMINATE"})
    @DisplayName("each end of the build has its fate, its one build row and its remediation cause")
    void everyFateWritesItsRecord(String endState, Fate expected) {
        var given = input(outcome(endState)).build();

        var fate = settle(given);

        var rows = buildRows();
        assertAll("The settled build",
                () -> assertEquals(expected, fate, "The end state maps to its fate"),
                () -> assertEquals(1, rows.size(), "The build has exactly one ledger row"),
                () -> assertEquals(outcome(endState), rows.getFirst().outcome(), "The row carries the end state"),
                () -> assertEquals(given.jobId(), rows.getFirst().jobId(), "The row names the build job"),
                () -> assertEquals("D1", rows.getFirst().deliverableId(), "The row names the deliverable"),
                () -> assertEquals(expected == Fate.GREEN ? null : RemediationCause.DELIVERABLE,
                        plan.status().remediationCause(), "Only a fate that is not green sets the cause"));
    }

    @Test
    @DisplayName("the row the job runtime wrote, which carries no job id, is read and never written a second time")
    void rowOfTheJobIsNotWrittenTwice() {
        var given = input(Outcome.FAILED).build();
        var written = row(Kind.BUILD, given.worktreeSha()).outcome(Outcome.FAILED).build();
        append(written);

        var fate = settle(given);

        assertAll("The build whose job wrote its row",
                () -> assertEquals(Fate.RED, fate, "A failed build is red"),
                () -> assertEquals(List.of(written), buildRows(), "The ledger holds the job's row alone"),
                () -> assertEquals(RemediationCause.DELIVERABLE, plan.status().remediationCause(),
                        "A red build sets the cause deliverable"));
    }

    @Test
    @DisplayName("a baseline-red proof of the same tree stands for the failed build, and no failed row hides it")
    void baselineRedProofIsNotOverwritten() {
        var given = input(Outcome.FAILED).gateKind(GATE).build();
        append(ExecuteTestData.baselineRow(GATE, given.worktreeSha(), AT));

        var fate = settle(given);

        assertAll("The build that is red through the baseline",
                () -> assertEquals(Fate.RED, fate, "The failed build is still red"),
                () -> assertEquals(List.of(), buildRows(), "No build row follows the proof"));
    }

    @Test
    @DisplayName("a row of another tree or of another end is not the build's row")
    void otherRowsAreNotTheBuildsRow() {
        var given = input(Outcome.FAILED).build();
        append(row(Kind.BUILD, ExecuteTestData.worktreeSha()).outcome(Outcome.FAILED).build());

        settle(given);
        settle(given.toBuilder().jobOutcome(Outcome.SUCCEEDED).build());

        assertEquals(3, buildRows().size(), "Each of the two settles wrote its row");
    }

    private static ChangeLedgerRecord.ChangeLedgerRecordBuilder row(Kind kind, String worktreeSha) {
        return ChangeLedgerRecord.builder().kind(kind).worktreeSha(worktreeSha)
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).recordedAt(AT);
    }

    private void append(ChangeLedgerRecord written) {
        plan.committed(transaction -> {
            new ChangeLedger(plan.scope()).append(transaction, written);
            return null;
        });
    }

    @ParameterizedTest(name = "a scope that ends {0} without a build is {1}")
    // succeeded, indeterminate and refused are the end states the build scope decides without a job
    @CsvSource({"succeeded,GREEN", "indeterminate,INDETERMINATE", "refused,INDETERMINATE"})
    @DisplayName("a scope that ends without a build job has its fate and its row too")
    void scopeEndWithoutAJob(String endState, Fate expected) {
        var given = Input.builder().deliverableId("D2").scopeEndState(endState)
                .worktreeSha(ExecuteTestData.worktreeSha()).at(AT).build();

        var fate = settle(given);

        var rows = buildRows();
        assertAll("The build that ran no job",
                () -> assertEquals(expected, fate, "The scope's end maps to its fate"),
                () -> assertEquals(outcome(endState), rows.getFirst().outcome(), "The row carries the end state"),
                () -> assertNull(rows.getFirst().jobId(), "The row names no job"));
    }

    @Test
    @DisplayName("a green build of the claimed modules stays indeterminate while a changed path is unclaimed")
    void unclaimedPathKeepsAGreenBuildIndeterminate() {
        var given = input(Outcome.SUCCEEDED).scopeEndState("indeterminate").build();

        var fate = settle(given);

        assertAll("The green build beside an unclaimed path",
                () -> assertEquals(Fate.INDETERMINATE, fate, "The fate is indeterminate, not green"),
                () -> assertEquals(RemediationCause.DELIVERABLE, plan.status().remediationCause(),
                        "The cause deliverable is set"));
    }

    @Test
    @DisplayName("a build with neither a job outcome nor a scope end state is refused")
    void anEndIsRequired() {
        var incomplete = Input.builder().deliverableId("D1").worktreeSha(ExecuteTestData.worktreeSha()).at(AT);

        assertThrows(IllegalArgumentException.class, incomplete::build, "A build without an end is refused");
    }
}
