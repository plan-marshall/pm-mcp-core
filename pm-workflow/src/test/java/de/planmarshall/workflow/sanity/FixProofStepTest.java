/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.sanity;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.ChangeLedgerRecord.TestFile;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.SourceClaim;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.store.SanityTeamFiles;
import de.planmarshall.workflow.sanity.SanityRun.GitInput;
import de.planmarshall.workflow.sanity.SanityRun.Input;
import de.planmarshall.workflow.sanity.SanityRun.LedgerInput;

/**
 * The {@code fix-proof} step over the change ledger (Phase Workflows § Sanity Check, Steps, {@code fix-proof}): a red
 * run before the last green run proves the fix when a failed test of a listed test file has an unchanged diff digest; a
 * test changed between the runs, no red run, a red run of another test and a red run after the green one each leave a
 * {@code fix_red_missing} item; an unreadable ledger is {@code indeterminate}.
 */
@EnableGeneratorController
@DisplayName("The fix-proof sanity-check step")
class FixProofStepTest {

    private static final String TEST_FILE = "src/test/java/de/example/FooTest.java";
    private static final String OTHER_FILE = "src/test/java/de/example/OtherTest.java";
    // Digests are the contract's 64 lower-case hex shape.
    private static final String DIGEST_A = "a".repeat(64);
    private static final String DIGEST_B = "b".repeat(64);

    private static IntentRecord intent(CriterionKind fixKind, VerifiedBy fixVerifiedBy) {
        var criteria = List.of(
                Criterion.builder().id("AC-1").text("The reported defect is gone now").kind(fixKind)
                        .verifiedBy(fixVerifiedBy).build(),
                Criterion.builder().id("AC-2").text("The unchanged behaviour stays").kind(CriterionKind.UNCHANGED)
                        .verifiedBy(VerifiedBy.TEST).build());
        return IntentRecord.builder().why("A reported defect needs its fix proven")
                .goal("The fixed behaviour holds").criteria(criteria)
                .currentBehaviour(fixKind == CriterionKind.FIX
                        ? "WHEN bad input arrives THEN THE system refuses it" : null)
                .nonGoals(List.of()).constraints(List.of()).choices(List.of()).assumptions(List.of())
                .openQuestions(List.of()).deferred(List.of())
                .sourceClaims(List.of(new SourceClaim("the reported defect", "AC-1", null))).build();
    }

    private static ChangeLedgerRecord buildRow(Outcome outcome, List<TestFile> testFiles, List<String> failedTests) {
        return ChangeLedgerRecord.builder().kind(ChangeLedgerRecord.Kind.BUILD).worktreeSha("0".repeat(64))
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).outcome(outcome).testFiles(testFiles)
                .failedTests(failedTests).recordedAt(Instant.EPOCH).build();
    }

    private static SanityRun.Input input(IntentRecord intent, List<ChangeLedgerRecord> rows) {
        return Input.builder().git(new GitInput(List.of(), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(new LedgerInput(rows, null)).intent(intent).redactionValues(List.of()).build();
    }

    @Test
    @DisplayName("a red run before the green one proves the fix when the test digest is unchanged")
    void redRunBeforeGreenProvesFix() {
        var rows = List.of(
                buildRow(Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST), rows));

        assertAll("The proving red run closes the criterion",
                () -> assertEquals(SanityStepResult.State.CLEAN, result.state(), "the proving red run closes it"),
                () -> assertTrue(result.items().isEmpty(), "no fix_red_missing item remains"));
    }

    @Test
    @DisplayName("a test changed between the runs does not prove the fix")
    void changedTestBetweenRunsDoesNotProve() {
        var rows = List.of(
                buildRow(Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_B)), List.of()));

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST), rows));

        assertAll("The changed test leaves the item open",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(), "the changed test does not prove"),
                () -> assertEquals(FixProofStep.KIND_FIX_RED_MISSING, result.items().getFirst().kind(),
                        "the item kind is fix_red_missing"),
                () -> assertTrue(result.items().getFirst().key().contains("AC-1"),
                        "the item is keyed by the criterion"),
                () -> assertTrue(result.items().getFirst().evidence().contains("AC-1"),
                        "the evidence names the criterion"));
    }

    @Test
    @DisplayName("no red run leaves a fix_red_missing item")
    void noRedRunGivesItem() {
        var rows = List.of(buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST), rows));

        assertEquals(SanityStepResult.State.ITEMS, result.state(), "no red run leaves the item open");
    }

    @Test
    @DisplayName("a red run of another test does not prove the fix")
    void redRunOfAnotherTestDoesNotProve() {
        var rows = List.of(
                buildRow(Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(OTHER_FILE + ":the other test failed")),
                buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST), rows));

        assertEquals(SanityStepResult.State.ITEMS, result.state(), "a red run of another test proves nothing");
    }

    @Test
    @DisplayName("a red run after the last green run or an unparsed failure proves nothing")
    void redAfterGreenOrUnparsedProvesNothing() {
        var afterGreen = List.of(
                buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()),
                buildRow(Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")));
        var unparsed = List.of(
                buildRow(Outcome.FAILED_UNPARSED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));

        var afterGreenResult = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST), afterGreen));
        var unparsedResult = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST), unparsed));

        assertAll("Neither red run proves the fix",
                () -> assertEquals(SanityStepResult.State.ITEMS, afterGreenResult.state(),
                        "a red run after the last green proves nothing"),
                () -> assertEquals(SanityStepResult.State.ITEMS, unparsedResult.state(),
                        "a failed_unparsed run proves nothing"));
    }

    @Test
    @DisplayName("an unreadable change ledger is indeterminate")
    void unreadableLedgerIsIndeterminate() {
        var input = Input.builder().git(new GitInput(List.of(), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(LedgerInput.unreadable("ledger unreadable"))
                .intent(intent(CriterionKind.FIX, VerifiedBy.TEST)).redactionValues(List.of()).build();

        var result = new FixProofStep().run(input);

        assertAll("The unreadable ledger is indeterminate",
                () -> assertEquals(SanityStepResult.State.INDETERMINATE, result.state(),
                        "an unreadable ledger is indeterminate"),
                () -> assertEquals("ledger unreadable", result.cause(), "the cause names the ledger failure"));
    }

    @Test
    @DisplayName("a new criterion or a fix verified by inspection owes no red run")
    void nonTestFixCriteriaOweNothing() {
        var rows = List.of(buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));
        var newCriterion = new FixProofStep().run(input(intent(CriterionKind.NEW, VerifiedBy.TEST), rows));
        var inspection = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.INSPECTION), rows));

        assertAll("Non-test-fix criteria owe nothing",
                () -> assertEquals(SanityStepResult.State.CLEAN, newCriterion.state(),
                        "a new criterion owes no red run"),
                () -> assertEquals(SanityStepResult.State.CLEAN, inspection.state(),
                        "an inspected fix owes no red run"));
    }
}
