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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.List;
import java.util.Map;


import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import de.cuioss.test.generator.junit.EnableGeneratorController;
import de.planmarshall.core.build.BuildRowMembers;
import de.planmarshall.core.build.BuildStatus;
import de.planmarshall.core.build.Category;
import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.core.build.ExaminedPopulation;
import de.planmarshall.core.build.ParsedBuild;
import de.planmarshall.core.build.Severity;
import de.planmarshall.core.discovery.BuildMap;
import de.planmarshall.core.discovery.BuildMapEntry;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.ChangeLedgerRecord.TestFile;
import de.planmarshall.core.store.IntentRecord;
import de.planmarshall.core.store.IntentRecord.Criterion;
import de.planmarshall.core.store.IntentRecord.CriterionKind;
import de.planmarshall.core.store.IntentRecord.SourceClaim;
import de.planmarshall.core.store.IntentRecord.VerifiedBy;
import de.planmarshall.core.store.OutlineRecord;
import de.planmarshall.core.store.SanityTeamFiles;
import de.planmarshall.workflow.sanity.SanityRun.GitInput;
import de.planmarshall.workflow.sanity.SanityRun.Input;
import de.planmarshall.workflow.sanity.SanityRun.LedgerInput;

/**
 * The {@code fix-proof} step over the change ledger (Phase Workflows § Sanity Check, Steps, {@code fix-proof}): a red
 * run before the last green run proves a criterion when it belongs to a deliverable whose {@code satisfies} names the
 * criterion and a failed test of a listed test file has an unchanged diff digest; a test changed between the runs, no
 * red run, a red run of another test, a red run of another criterion's deliverable and a red run after the green one
 * each leave a {@code fix_red_missing} item; an unreadable ledger or a missing intent or outline is
 * {@code indeterminate}.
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
        return intentOf(criteria, fixKind == CriterionKind.FIX);
    }

    private static IntentRecord twoFixCriteria() {
        var criteria = List.of(
                Criterion.builder().id("AC-1").text("The first defect is gone now").kind(CriterionKind.FIX)
                        .verifiedBy(VerifiedBy.TEST).build(),
                Criterion.builder().id("AC-3").text("The second defect is gone now").kind(CriterionKind.FIX)
                        .verifiedBy(VerifiedBy.TEST).build(),
                Criterion.builder().id("AC-2").text("The unchanged behaviour stays").kind(CriterionKind.UNCHANGED)
                        .verifiedBy(VerifiedBy.TEST).build());
        return intentOf(criteria, true);
    }

    private static IntentRecord intentOf(List<Criterion> criteria, boolean carriesFix) {
        return IntentRecord.builder().why("A reported defect needs its fix proven")
                .goal("The fixed behaviour holds").criteria(criteria)
                .currentBehaviour(carriesFix ? "WHEN bad input arrives THEN THE system refuses it" : null)
                .nonGoals(List.of()).constraints(List.of()).choices(List.of()).assumptions(List.of())
                .openQuestions(List.of()).deferred(List.of())
                .sourceClaims(List.of(new SourceClaim("the reported defect", "AC-1", null))).build();
    }

    private static OutlineRecord.Deliverable deliverable(int number, String satisfies) {
        return OutlineRecord.Deliverable.builder().number(number).title("The deliverable title")
                .intentGloss("does the deliverable work").changeType(OutlineRecord.ChangeType.FEATURE)
                .executionMode(OutlineRecord.ExecutionMode.AUTOMATED).domain("core").module("pm-core")
                .depends(List.of()).designNotes(null).profiles(List.of(OutlineRecord.Profile.IMPLEMENTATION))
                .affectedFiles(List.of()).changePerFile("changes the behaviour of the file").verification(List.of())
                .satisfies(List.of(satisfies)).build();
    }

    private static OutlineRecord outline(OutlineRecord.Deliverable... deliverables) {
        return new OutlineRecord("A summary of the solution text", null, List.of(deliverables));
    }

    private static ChangeLedgerRecord buildRow(@Nullable String deliverableId, Outcome outcome,
            List<TestFile> testFiles, List<String> failedTests) {
        return ChangeLedgerRecord.builder().kind(ChangeLedgerRecord.Kind.BUILD).worktreeSha("0".repeat(64))
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).outcome(outcome).testFiles(testFiles)
                .failedTests(failedTests).deliverableId(deliverableId).recordedAt(Instant.EPOCH).build();
    }

    private static ChangeLedgerRecord buildRow(Outcome outcome, List<TestFile> testFiles, List<String> failedTests) {
        return buildRow("D1", outcome, testFiles, failedTests);
    }

    private static SanityRun.Input input(@Nullable IntentRecord intent, @Nullable OutlineRecord outline,
            List<ChangeLedgerRecord> rows) {
        return Input.builder().git(new GitInput(List.of(), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(new LedgerInput(rows, null)).intent(intent).outline(outline).redactionValues(List.of())
                .build();
    }

    @Test
    @DisplayName("a red run before the green one proves the fix when the test digest is unchanged")
    void redRunBeforeGreenProvesFix() {
        var rows = List.of(
                buildRow(Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST),
                outline(deliverable(1, "AC-1")), rows));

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

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST),
                outline(deliverable(1, "AC-1")), rows));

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

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST),
                outline(deliverable(1, "AC-1")), rows));

        assertEquals(SanityStepResult.State.ITEMS, result.state(), "no red run leaves the item open");
    }

    @Test
    @DisplayName("a red run of another test does not prove the fix")
    void redRunOfAnotherTestDoesNotProve() {
        var rows = List.of(
                buildRow(Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(OTHER_FILE + ":the other test failed")),
                buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST),
                outline(deliverable(1, "AC-1")), rows));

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
        var outline = outline(deliverable(1, "AC-1"));
        var intent = intent(CriterionKind.FIX, VerifiedBy.TEST);

        var afterGreenResult = new FixProofStep().run(input(intent, outline, afterGreen));
        var unparsedResult = new FixProofStep().run(input(intent, outline, unparsed));

        assertAll("Neither red run proves the fix",
                () -> assertEquals(SanityStepResult.State.ITEMS, afterGreenResult.state(),
                        "a red run after the last green proves nothing"),
                () -> assertEquals(SanityStepResult.State.ITEMS, unparsedResult.state(),
                        "a failed_unparsed run proves nothing"));
    }

    @Test
    @DisplayName("another fix criterion's deliverable does not prove the criterion")
    void anotherCriteriaRedRunDoesNotProve() {
        var rows = List.of(
                buildRow("D1", Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow("D2", Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));
        var outline = outline(deliverable(1, "AC-1"), deliverable(2, "AC-3"));

        var result = new FixProofStep().run(input(twoFixCriteria(), outline, rows));

        assertAll("Only the other criterion stays open",
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(),
                        "only the other criterion stays open"),
                () -> assertEquals(1, result.items().size(), "AC-1 is closed by deliverable one"),
                () -> assertFalse(result.items().getFirst().key().contains("AC-1"),
                        "AC-1 is closed by deliverable one"),
                () -> assertTrue(result.items().getFirst().key().contains("AC-3"),
                        "AC-3 has no proving red run"));
    }

    @Test
    @DisplayName("a red run of a deliverable that does not satisfy the criterion or names none proves nothing")
    void deliverableNotSatisfyingDoesNotProve() {
        var rows = List.of(
                buildRow("D1", Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));
        List<ChangeLedgerRecord> noDeliverableRows = List.of(
                buildRow((String) null, Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));
        var wrongDeliverable = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST),
                outline(deliverable(1, "AC-2")), rows));
        var noDeliverable = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST),
                outline(deliverable(1, "AC-1")), noDeliverableRows));

        assertAll("Both non-qualifying runs prove nothing",
                () -> assertEquals(SanityStepResult.State.ITEMS, wrongDeliverable.state(),
                        "a deliverable that does not satisfy proves nothing"),
                () -> assertEquals(SanityStepResult.State.ITEMS, noDeliverable.state(),
                        "a row without a deliverable proves nothing"));
    }

    @Test
    @DisplayName("the deliverable id forms D-1 and 1 resolve, a negative id proves nothing")
    void deliverableIdFormsAreAccepted() {
        var intent = intent(CriterionKind.FIX, VerifiedBy.TEST);
        var outline = outline(deliverable(1, "AC-1"));
        var withDash = new FixProofStep().run(input(intent, outline, List.of(
                buildRow("D-1", Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow("D-1", Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()))));
        var plain = new FixProofStep().run(input(intent, outline, List.of(
                buildRow("1", Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow("1", Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()))));
        var negative = new FixProofStep().run(input(intent, outline, List.of(
                buildRow("-1", Outcome.FAILED, List.of(new TestFile(TEST_FILE, DIGEST_A)),
                        List.of(TEST_FILE + ":expected 1 but was 2")),
                buildRow("-1", Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()))));

        assertAll("The deliverable id forms are decided",
                () -> assertEquals(SanityStepResult.State.CLEAN, withDash.state(), "the D-1 deliverable id proves it"),
                () -> assertEquals(SanityStepResult.State.CLEAN, plain.state(), "the plain deliverable id proves it"),
                () -> assertEquals(SanityStepResult.State.ITEMS, negative.state(), "a negative id proves nothing"));
    }

    @Test
    @DisplayName("an unreadable change ledger is indeterminate")
    void unreadableLedgerIsIndeterminate() {
        var input = Input.builder().git(new GitInput(List.of(), List.of(), null))
                .baseline(SanityTeamFiles.Dependencies.empty()).markers(SanityTeamFiles.Markers.empty())
                .ledger(LedgerInput.unreadable("ledger unreadable"))
                .intent(intent(CriterionKind.FIX, VerifiedBy.TEST)).outline(outline(deliverable(1, "AC-1")))
                .redactionValues(List.of()).build();

        var result = new FixProofStep().run(input);

        assertAll("The unreadable ledger is indeterminate",
                () -> assertEquals(SanityStepResult.State.INDETERMINATE, result.state(),
                        "an unreadable ledger is indeterminate"),
                () -> assertEquals("ledger unreadable", result.cause(), "the cause names the ledger failure"));
    }

    @Test
    @DisplayName("a missing intent or outline record is indeterminate")
    void missingIntentOrOutlineIsIndeterminate() {
        List<ChangeLedgerRecord> rows = List.of();
        var intent = intent(CriterionKind.FIX, VerifiedBy.TEST);
        var outline = outline(deliverable(1, "AC-1"));

        var missingIntent = new FixProofStep().run(input(null, outline, rows));
        var missingOutline = new FixProofStep().run(input(intent, null, rows));

        assertAll("A missing record is indeterminate",
                () -> assertEquals(SanityStepResult.State.INDETERMINATE, missingIntent.state(),
                        "a missing intent is indeterminate"),
                () -> assertEquals(SanityStepResult.State.INDETERMINATE, missingOutline.state(),
                        "a missing outline is indeterminate"),
                () -> assertTrue(missingIntent.cause().contains("intent"),
                        "the cause names the missing record"));
    }

    @Test
    @DisplayName("a surefire diagnostic naming a simple class file proves the fix through its row")
    void surefireSimpleClassNameIdentityProvesFix() {
        var path = "pm-core/src/test/java/de/planmarshall/core/build/FooTest.java";
        var diff = "@@ -1 +1 @@\n+assertTrue(true);\n";
        var parsed = ParsedBuild.builder()
                .diagnostics(List.of(Diagnostic.builder().file("FooTest.java")
                        .message("de.planmarshall.core.build.FooTest.fails:42 expected: <a> but was: <b>")
                        .category(Category.TEST_FAILURE).severity(Severity.ERROR).build()))
                .status(BuildStatus.FAILURE).successMarker(false).noTestsRan(false).skippedTests(List.of())
                .examinedPopulation(ExaminedPopulation.unknown()).build();
        var precedence = new RoutePrecedence(new BuildMap(Map.of("java", List.of(
                new BuildMapEntry(new BuildMapRoute("*/src/test/*", BuildMapRole.TEST), BuildClass.MODULE_TESTS)))));
        var derived = BuildRowMembers.derive("8888888888888888888888888888888888888888", List.of(), Map.of(path, diff),
                precedence, parsed);
        var rows = List.of(
                ChangeLedgerRecord.builder().kind(ChangeLedgerRecord.Kind.BUILD).worktreeSha("0".repeat(64))
                        .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).outcome(Outcome.FAILED)
                        .testFiles(derived.testFiles()).failedTests(derived.failedTests()).deliverableId("D1")
                        .recordedAt(Instant.EPOCH).build(),
                ChangeLedgerRecord.builder().kind(ChangeLedgerRecord.Kind.BUILD).worktreeSha("0".repeat(64))
                        .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).outcome(Outcome.SUCCEEDED)
                        .testFiles(derived.testFiles()).failedTests(List.of()).deliverableId("D1")
                        .recordedAt(Instant.EPOCH).build());

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST),
                outline(deliverable(1, "AC-1")), rows));

        assertAll("The surefire diagnostic proves the fix",
                () -> assertEquals(List.of(path + ":de.planmarshall.core.build.FooTest.fails:42 expected: <a> but was: <b>"),
                        derived.failedTests(), "the identity carries the repository-relative test path"),
                () -> assertEquals(SanityStepResult.State.CLEAN, result.state(),
                        "the row derived from surefire output proves the fix"));
    }

    @Test
    @DisplayName("a failure of a same-named class in another package does not prove the fix")
    void sameSimpleNameOtherPackageDoesNotProve() {
        var path = "pm-core/src/test/java/a/FooTest.java";
        var parsed = ParsedBuild.builder()
                .diagnostics(List.of(Diagnostic.builder().file("FooTest.java")
                        .message("b.FooTest.fails:42 expected: <a> but was: <b>")
                        .category(Category.TEST_FAILURE).severity(Severity.ERROR).build()))
                .status(BuildStatus.FAILURE).successMarker(false).noTestsRan(false).skippedTests(List.of())
                .examinedPopulation(ExaminedPopulation.unknown()).build();
        var precedence = new RoutePrecedence(new BuildMap(Map.of("java", List.of(
                new BuildMapEntry(new BuildMapRoute("*/src/test/*", BuildMapRole.TEST), BuildClass.MODULE_TESTS)))));
        var derived = BuildRowMembers.derive("9999999999999999999999999999999999999999", List.of(),
                Map.of(path, "@@ -1 +1 @@\n+assertTrue(true);\n"), precedence, parsed);
        var rows = List.of(
                ChangeLedgerRecord.builder().kind(ChangeLedgerRecord.Kind.BUILD).worktreeSha("0".repeat(64))
                        .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).outcome(Outcome.FAILED)
                        .testFiles(derived.testFiles()).failedTests(derived.failedTests()).deliverableId("D1")
                        .recordedAt(Instant.EPOCH).build(),
                ChangeLedgerRecord.builder().kind(ChangeLedgerRecord.Kind.BUILD).worktreeSha("0".repeat(64))
                        .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).outcome(Outcome.SUCCEEDED)
                        .testFiles(derived.testFiles()).failedTests(List.of()).deliverableId("D1")
                        .recordedAt(Instant.EPOCH).build());

        var result = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.TEST),
                outline(deliverable(1, "AC-1")), rows));

        assertAll("An unrelated same-named test does not prove the fix",
                () -> assertEquals(List.of("FooTest.java:b.FooTest.fails:42 expected: <a> but was: <b>"),
                        derived.failedTests(), "the unrelated class keeps its simple name"),
                () -> assertEquals(SanityStepResult.State.ITEMS, result.state(),
                        "the unrelated failure leaves fix_red_missing"));
    }

    @Test
    @DisplayName("a located test failure whose message mentions another class keeps its explicit path")
    void explicitDiagnosticPathWinsOverMessage() {
        var declared = "tests/test_a.js";
        var changed = "src/test/java/b/FooTest.java";
        var parsed = ParsedBuild.builder()
                .diagnostics(List.of(Diagnostic.builder().file(declared)
                        .message("expected b.FooTest.fails:42 mismatch").category(Category.TEST_FAILURE)
                        .severity(Severity.ERROR).build()))
                .status(BuildStatus.FAILURE).successMarker(false).noTestsRan(false).skippedTests(List.of())
                .examinedPopulation(ExaminedPopulation.unknown()).build();
        var precedence = new RoutePrecedence(new BuildMap(Map.of("java", List.of(
                new BuildMapEntry(new BuildMapRoute("*/src/test/*", BuildMapRole.TEST), BuildClass.MODULE_TESTS)))));
        var derived = BuildRowMembers.derive("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", List.of(),
                Map.of(changed, "@@ -1 +1 @@\n+assertTrue(true);\n"), precedence, parsed);

        assertEquals(List.of(declared + ":expected b.FooTest.fails:42 mismatch"), derived.failedTests(),
                "the explicit diagnostic path is preserved");
    }

    @Test
    @DisplayName("a new criterion or a fix verified by inspection owes no red run")
    void nonTestFixCriteriaOweNothing() {
        var rows = List.of(buildRow(Outcome.SUCCEEDED, List.of(new TestFile(TEST_FILE, DIGEST_A)), List.of()));
        var outline = outline(deliverable(1, "AC-1"));
        var newCriterion = new FixProofStep().run(input(intent(CriterionKind.NEW, VerifiedBy.TEST), outline, rows));
        var inspection = new FixProofStep().run(input(intent(CriterionKind.FIX, VerifiedBy.INSPECTION), outline,
                rows));

        assertAll("Non-test-fix criteria owe nothing",
                () -> assertEquals(SanityStepResult.State.CLEAN, newCriterion.state(),
                        "a new criterion owes no red run"),
                () -> assertEquals(SanityStepResult.State.CLEAN, inspection.state(),
                        "an inspected fix owes no red run"));
    }
}
