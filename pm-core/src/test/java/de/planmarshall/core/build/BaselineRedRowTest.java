/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.build;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.build.BaselineVerdictEngine.CoverageFailure;
import de.planmarshall.core.build.FreshnessVerdict.AssuranceVerdict;
import de.planmarshall.core.build.FreshnessVerdict.Basis;
import de.planmarshall.core.build.FreshnessVerdict.Reason;
import de.planmarshall.core.build.FreshnessVerdict.Status;
import de.planmarshall.core.discovery.BuildMap;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline.ProofSource;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JsonlStoreFile;
import de.planmarshall.core.store.RecordingLockManager;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;

/**
 * The {@code baseline_red} row and the freshness acceptance against the real change ledger (Job Runtime § Gate Honesty
 * Verification, item 4).
 */
@EnableGeneratorController
@DisplayName("Baseline red row")
class BaselineRedRowTest {

    /** Contract: a worktree hash is 64 lower-case hex digits; the value behind the shape is drawn. */
    private static String digest() {
        return "%064x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    /** Contract: a commit id is 40 lower-case hex digits; the value behind the shape is drawn. */
    private static String commit() {
        return "%040x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    private static Instant instant() {
        return Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
    }

    private static BaselineRedRow.RowSpec spec(String gateKind, String worktreeSha, List<String> modules,
            String mergeBase, String baseCommit, ProofSource proofSource, Instant recordedAt) {
        return BaselineRedRow.RowSpec.builder().gateKind(gateKind).worktreeSha(worktreeSha).modules(modules)
                .buildSystem("maven").mergeBase(mergeBase).baseCommit(baseCommit).proofSource(proofSource)
                .recordedAt(recordedAt).build();
    }

    /** Contract fixture path: the diagnostic's source file is a fixed literal, not test data. */
    private static Diagnostic diagnostic(String file, String message) {
        return new Diagnostic(file, null, null, message, Category.COMPILATION_ERROR, Severity.ERROR, null);
    }

    /** Contract fixture: a warning the build prints at a fixed source position, not test data. */
    private static Diagnostic warning() {
        return new Diagnostic("src/App.java", 10, null, "deprecated api", Category.DEPRECATION_WARNING,
                Severity.WARNING, null);
    }

    /** The fingerprint a {@code baseline_red} row records for one coverage-debt finding. */
    private static String debtFingerprint(BaselineVerdict.BaselineDebt debt) {
        return FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "coverage", debt.module(), debt.message());
    }

    private static ChangeLedgerRecord append(Path base, ChangeLedgerRecord row) throws Exception {
        var scope = JournalScope.plan(base,
                "project-" + CoreGenerators.lowerCaseWords(3, 8).next(),
                "plan-" + CoreGenerators.lowerCaseWords(3, 8).next());
        Files.createDirectories(scope.journalFile().getParent());
        var ledger = new ChangeLedger(scope);
        var locks = new RecordingLockManager();
        var clock = Clock.fixed(instant(), ZoneOffset.UTC);
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, scope, _ -> {
            }, clock);
            ledger.append(scopeTransaction, row);
            scopeTransaction.commit();
        }
        var entries = ledger.read();
        return switch (entries.getFirst()) {
            case JsonlStoreFile.Accepted<ChangeLedgerRecord> accepted -> accepted.value();
            case JsonlStoreFile.Refused<ChangeLedgerRecord> refused -> throw new AssertionError(refused.refusal());
        };
    }

    private static FreshnessVerdict evaluate(ChangeLedgerRecord row, String liveSha) {
        var input = FreshnessGate.Input.builder().ledgerReadable(true).ledgerRows(List.of(row))
                .registeredNotations(Set.of("verify")).requiredNotations(Set.of("verify")).requiredModules(Map.of())
                .buildSystems(Set.of("maven")).buildNotNecessary(false).liveWorktreeSha(liveSha)
                .routePrecedence(new RoutePrecedence(new BuildMap(Map.of())))
                .diffPathsSinceHead(_ -> List.of()).dirtyPathsNow(List.of()).build();
        return FreshnessGate.evaluate(input);
    }

    @Test
    @DisplayName("a baseline_red row makes a gate fresh only for its own worktree_sha, with the degraded verdict")
    void baselineRedAcceptsSameWorktreeShaOnly(@TempDir Path base) throws Exception {
        var worktreeSha = digest();
        var failed = diagnostic("src/App.java", "cannot find symbol");
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(failed)).baseDiagnostics(List.of(failed)).coverageFailures(List.of()).build());
        var row = BaselineRedRow.fromVerdict(
                spec("verify", worktreeSha, List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                verdict, false).orElseThrow();
        var stored = append(base, row);

        var sameTree = evaluate(stored, worktreeSha);
        var otherTree = evaluate(stored, digest());

        assertAll("baseline_red acceptance",
                () -> assertEquals(Kind.BASELINE_RED, stored.kind(), "the stored row is a baseline_red row"),
                () -> assertEquals(Status.FRESH, sameTree.status(), "same worktree_sha is fresh"),
                () -> assertEquals(Basis.BASELINE_RED, sameTree.basis(), "the basis names the baseline-red row"),
                () -> assertEquals(AssuranceVerdict.DEGRADED, sameTree.assuranceVerdict(),
                        "the baseline-red acceptance is degraded"),
                () -> assertNotEquals(Status.FRESH, otherTree.status(), "another worktree_sha is not fresh"),
                () -> assertEquals(Reason.LAST_BUILD_FAILED, otherTree.reason(),
                        "the other-tree red row does not pass the gate"));
    }

    @Test
    @DisplayName("a mixed or plan-caused red writes no baseline_red row")
    void mixedOrPlanCausedRedWritesNoRow() {
        var onBase = diagnostic("src/App.java", "cannot find symbol");
        var planOnly = diagnostic("src/Other.java", "new failure");
        var mixed = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(onBase, planOnly)).baseDiagnostics(List.of(onBase))
                .coverageFailures(List.of()).build());
        var planCaused = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(planOnly)).baseDiagnostics(List.of(onBase))
                .coverageFailures(List.of(new CoverageFailure("touched", true))).build());
        var failClosed = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(onBase)).baseDiagnostics(null)
                .coverageFailures(List.of()).build());

        assertAll("no row for a red not provably baseline-only",
                () -> assertTrue(BaselineRedRow.fromVerdict(
                        spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                        mixed, true).isEmpty(), "mixed red writes no row"),
                () -> assertTrue(BaselineRedRow.fromVerdict(
                        spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                        planCaused, true).isEmpty(), "plan-caused red writes no row"),
                () -> assertTrue(BaselineRedRow.fromVerdict(
                        spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                        failClosed, true).isEmpty(), "fail-closed red writes no row"));
    }

    @Test
    @DisplayName("a warnings-only baseline writes no baseline_red row, matched by an error-severity baseline")
    void warningsOnlyBaselineWritesNoRow() {
        var warning = new Diagnostic("src/App.java", 10, null, "deprecated api", Category.DEPRECATION_WARNING,
                Severity.WARNING, null);
        var error = diagnostic("src/App.java", "cannot find symbol");
        var warningsOnly = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(warning)).baseDiagnostics(List.of(warning))
                .coverageFailures(List.of()).build());
        var errorBaseline = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(error)).baseDiagnostics(List.of(error))
                .coverageFailures(List.of()).build());

        assertAll("baseline error requirement",
                () -> assertTrue(BaselineRedRow.fromVerdict(
                        spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                        warningsOnly, true).isEmpty(), "warnings-only baseline proves no red"),
                () -> assertTrue(BaselineRedRow.fromVerdict(
                        spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                        errorBaseline, false).isPresent(), "error-severity baseline proves the red"));
    }

    @Test
    @DisplayName("a fail-closed red with unchanged-module coverage debt is plan-caused and writes no row")
    void failClosedUnchangedCoverageWritesNoRow() {
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of()).baseDiagnostics(null)
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build());

        var row = BaselineRedRow.fromVerdict(
                spec("coverage", digest(), List.of("pm-core"), commit(), commit(),
                        ProofSource.LOCAL_MERGE_BASE_BUILD, instant()), verdict, true);

        assertAll("fail-closed coverage red",
                () -> assertTrue(verdict.failClosed(), "the verdict is fail-closed"),
                () -> assertEquals(List.of(new CoverageFailure("untouched", false)),
                        verdict.planCausedCoverageFailures(), "the coverage failure is plan-caused"),
                () -> assertTrue(verdict.baselineDebt().isEmpty(), "no debt is reported without base evidence"),
                () -> assertTrue(row.isEmpty(), "no baseline_red row is written without base evidence"));
    }

    @Test
    @DisplayName("a debt-only red is explained only beside the supplied fact that coverage is the only failure")
    void debtOnlyRedNeedsTheOnlyFailureFact() {
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of()).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build());
        var spec = spec("coverage", digest(), List.of(), commit(), commit(), ProofSource.LOCAL_MERGE_BASE_BUILD,
                instant());

        assertAll("debt-only explanation",
                () -> assertTrue(BaselineRedRow.explainsRed(verdict, true),
                        "debt beside the supplied fact explains the red"),
                () -> assertFalse(BaselineRedRow.explainsRed(verdict, false),
                        "debt without the supplied fact explains nothing"),
                () -> assertTrue(BaselineRedRow.fromVerdict(spec, verdict, true).isPresent(),
                        "the supplied fact lets the debt row be written"),
                () -> assertTrue(BaselineRedRow.fromVerdict(spec, verdict, false).isEmpty(),
                        "no row rests on debt alone without the fact"));
    }

    @Test
    @DisplayName("a red an error-severity baseline diagnostic explains needs no only-failure fact")
    void errorBaselineNeedsNoOnlyFailureFact() {
        var error = diagnostic("src/App.java", "cannot find symbol");
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(error)).baseDiagnostics(List.of(error))
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build());
        var spec = spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant());

        var row = BaselineRedRow.fromVerdict(spec, verdict, false);

        assertAll("error baseline without the fact",
                () -> assertTrue(BaselineRedRow.explainsRed(verdict, false),
                        "the baseline error explains the red by itself"),
                () -> assertTrue(row.isPresent(), "the proof-backed row is written without the fact"),
                () -> assertEquals(ProofSource.CI_BASE_RESULT, row.orElseThrow().baseline().proofSource(),
                        "the proof-backed row keeps its proof source"));
    }

    @Test
    @DisplayName("a baseline warning beside coverage debt does not withhold the debt-only row")
    void baselineWarningBesideDebtExplainsTheRed() {
        var warning = warning();
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(warning)).baseDiagnostics(List.of(warning))
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build());
        var spec = spec("coverage", digest(), List.of(), commit(), commit(), ProofSource.LOCAL_MERGE_BASE_BUILD,
                instant());
        var debtFingerprint = debtFingerprint(verdict.baselineDebt().getFirst());

        var row = BaselineRedRow.fromVerdict(spec, verdict, true);

        assertAll("warning beside debt",
                () -> assertEquals(List.of(warning), verdict.baseline(), "the warning is on the baseline"),
                () -> assertTrue(BaselineRedRow.explainsRed(verdict, true),
                        "debt beside a base warning explains the red"),
                () -> assertFalse(BaselineRedRow.explainsRed(verdict, false),
                        "the base warning does not replace the fact"),
                () -> assertTrue(BaselineRedRow.fromVerdict(spec, verdict, false).isEmpty(),
                        "no row rests on debt without the fact"),
                () -> assertTrue(row.isPresent(), "the debt-only row is written beside a warning"),
                () -> assertEquals(ProofSource.BASELINE_DEBT_ONLY, row.orElseThrow().baseline().proofSource(),
                        "the row rests on the coverage debt alone"),
                () -> assertEquals(List.of(debtFingerprint), row.orElseThrow().baseline().fingerprints(),
                        "the row accepts the debt, never the warning"),
                () -> assertEquals(BaselineRedRow.diagnosticsDigest(List.of(debtFingerprint)),
                        row.orElseThrow().baseline().diagnosticsDigest(), "the digest covers the debt alone"));
    }

    @Test
    @DisplayName("an error-severity test-count summary on the baseline beside debt still withholds the row")
    void errorSummaryOnBaselineBesideDebtWithholdsRow() {
        // Contract: the summary line Maven prints for a failed test run.
        var summary = new Diagnostic(null, null, null, "Tests run: 5, Failures: 1, Errors: 0, Skipped: 0",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(summary)).baseDiagnostics(List.of(summary))
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build());
        var spec = spec("coverage", digest(), List.of(), commit(), commit(), ProofSource.LOCAL_MERGE_BASE_BUILD,
                instant());

        assertAll("error summary beside debt",
                () -> assertEquals(1, verdict.baselineDebt().size(), "the verdict holds the coverage debt"),
                () -> assertFalse(BaselineRedRow.explainsRed(verdict, true),
                        "a failed test count contradicts the fact"),
                () -> assertTrue(BaselineRedRow.fromVerdict(spec, verdict, true).isEmpty(),
                        "no row beside an error-severity summary"));
    }

    @Test
    @DisplayName("a plan-caused warning beside coverage debt explains no red")
    void planCausedWarningBesideDebtExplainsNoRed() {
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(warning())).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build());
        var spec = spec("coverage", digest(), List.of(), commit(), commit(), ProofSource.LOCAL_MERGE_BASE_BUILD,
                instant());

        assertAll("plan-caused warning beside debt",
                () -> assertEquals(1, verdict.planCaused().size(), "the warning the base lacks is plan-caused"),
                () -> assertFalse(BaselineRedRow.explainsRed(verdict, true),
                        "a plan-caused warning withholds the debt"),
                () -> assertTrue(BaselineRedRow.fromVerdict(spec, verdict, true).isEmpty(),
                        "no row beside a plan-caused diagnostic"));
    }

    @Test
    @DisplayName("a plan-caused coverage failure beside coverage debt explains no red")
    void planCausedCoverageFailureBesideDebtExplainsNoRed() {
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of()).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false),
                        new CoverageFailure("touched", true))).build());

        assertAll("plan-caused coverage failure beside debt",
                () -> assertEquals(1, verdict.baselineDebt().size(), "the unchanged module is baseline debt"),
                () -> assertEquals(1, verdict.planCausedCoverageFailures().size(),
                        "the changed module's failure is plan-caused"),
                () -> assertFalse(BaselineRedRow.explainsRed(verdict, true),
                        "a plan-caused coverage failure withholds debt"));
    }

    @Test
    @DisplayName("a red a baseline error explains keeps its proof source and every baseline fingerprint")
    void errorBaselineBesideWarningKeepsProofAndFingerprints() {
        var error = diagnostic("src/App.java", "cannot find symbol");
        var warning = warning();
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(error, warning)).baseDiagnostics(List.of(error, warning))
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build());
        var spec = spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant());
        var expected = Stream.of(FailureFingerprint.of(error), FailureFingerprint.of(warning),
                debtFingerprint(verdict.baselineDebt().getFirst())).sorted().toList();

        var row = BaselineRedRow.fromVerdict(spec, verdict, true);

        assertAll("error baseline beside a warning and debt",
                () -> assertTrue(row.isPresent(), "the proof-backed row is written"),
                () -> assertEquals(ProofSource.CI_BASE_RESULT, row.orElseThrow().baseline().proofSource(),
                        "the proof-backed row keeps its proof source"),
                () -> assertEquals(expected, row.orElseThrow().baseline().fingerprints(),
                        "the row keeps error, warning and debt"));
    }

    @Test
    @DisplayName("Maven, Gradle, Jest and pytest summaries do not explain a baseline_red row")
    void nonMavenTestCountSummariesDoNotExplainRed() {
        var gradle = new Diagnostic(null, null, null, "5 tests completed, 2 failed",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var jest = new Diagnostic(null, null, null, "Tests: 1 failed, 2 total",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var pytest = new Diagnostic(null, null, null, "1 failed in 2.00s",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var gradleVerdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(gradle)).baseDiagnostics(List.of(gradle))
                .coverageFailures(List.of()).build());
        var jestVerdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(jest)).baseDiagnostics(List.of(jest))
                .coverageFailures(List.of()).build());
        var pytestVerdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(pytest)).baseDiagnostics(List.of(pytest))
                .coverageFailures(List.of()).build());

        assertAll("non-Maven summaries",
                () -> assertTrue(BaselineRedRow.fromVerdict(
                        spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                        gradleVerdict, true).isEmpty(), "a Gradle summary proves no red"),
                () -> assertTrue(BaselineRedRow.fromVerdict(
                        spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                        jestVerdict, true).isEmpty(), "a Jest summary proves no red"),
                () -> assertTrue(BaselineRedRow.fromVerdict(
                        spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                        pytestVerdict, true).isEmpty(), "a pytest summary proves no red"));
    }

    @Test
    @DisplayName("located error prose mentioning a pytest count still explains a baseline_red row")
    void pytestErrorProseExplainsRed() {
        var prose = new Diagnostic("tests/test_pool.py", null, null,
                "Connection pool exhausted: 1 failed acquisition in 2s",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(prose)).baseDiagnostics(List.of(prose))
                .coverageFailures(List.of()).build());

        var row = BaselineRedRow.fromVerdict(
                spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                verdict, false);

        assertTrue(row.isPresent(), "error prose is no test-count summary");
    }

    @Test
    @DisplayName("a coverage-debt-only red writes a baseline_red row and carries the module scope")
    void coverageDebtOnlyRedWritesScopedRow(@TempDir Path base) throws Exception {
        var worktreeSha = digest();
        var mergeBase = commit();
        var baseCommit = commit();
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of()).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false),
                        new CoverageFailure("untouched", false))).build());
        var row = BaselineRedRow.fromVerdict(
                spec("coverage", worktreeSha, List.of("pm-core"), mergeBase, baseCommit,
                        ProofSource.LOCAL_MERGE_BASE_BUILD, instant()),
                verdict, true).orElseThrow();
        var stored = append(base, row);

        assertAll("coverage-debt-only red",
                () -> assertEquals(Kind.BASELINE_RED, stored.kind(), "a baseline_red row is written"),
                () -> assertEquals(List.of("pm-core"), stored.modules(), "the row carries the module scope"),
                () -> assertEquals(1, stored.baseline().fingerprints().size(),
                        "one accepted debt fingerprint is recorded"),
                () -> assertEquals(mergeBase, stored.baseline().mergeBase(), "the row names its merge base"),
                () -> assertEquals(baseCommit, stored.baseline().baseCommit(), "the row names its base commit"),
                () -> assertEquals(ProofSource.BASELINE_DEBT_ONLY, stored.baseline().proofSource(),
                        "the row names the proof source it rests on"));
    }

    @Test
    @DisplayName("the row names the worktree_sha, merge base, base commit, proof source and digest")
    void rowCarriesProofFields() {
        var worktreeSha = digest();
        var mergeBase = commit();
        var baseCommit = commit();
        var first = diagnostic("src/App.java", "cannot find symbol");
        var second = diagnostic("src/Other.java", "second failure");

        var row = BaselineRedRow.row(
                spec("verify", worktreeSha, List.of(), mergeBase, baseCommit, ProofSource.LOCAL_MERGE_BASE_BUILD,
                        instant()),
                List.of(first, second), List.of());

        assertAll("proof fields",
                () -> assertEquals(worktreeSha, row.worktreeSha(), "the row carries the gate's worktree_sha"),
                () -> assertEquals("verify", row.gateKind(), "the row carries the gate kind"),
                () -> assertFalse(row.baseline().fingerprints().isEmpty(), "the row names accepted fingerprints"),
                () -> assertEquals(mergeBase, row.baseline().mergeBase(), "the row names the merge base"),
                () -> assertEquals(baseCommit, row.baseline().baseCommit(), "the row names the base commit"),
                () -> assertEquals(ProofSource.LOCAL_MERGE_BASE_BUILD, row.baseline().proofSource(),
                        "the row names the proof source"),
                () -> assertEquals(BaselineRedRow.diagnosticsDigest(row.baseline().fingerprints()),
                        row.baseline().diagnosticsDigest(), "the digest covers the accepted diagnostics"));
    }

    /** A file-less error line as the JVM parsers file the result lines of a failed build. */
    private static Diagnostic resultLine(String message) {
        return new Diagnostic(null, null, null, message, Category.TEST_FAILURE, Severity.ERROR, null);
    }

    private static BaselineVerdict allOnTheBase(List<Diagnostic> diagnostics) {
        return BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(diagnostics).baseDiagnostics(diagnostics).coverageFailures(List.of()).build());
    }

    // Contract: the result lines Gradle and Maven print for every failed build, as recorded in
    // gradle-test-failure.txt and maven-epilogue-maven3.txt and as Gradle 9.8.1 words the failed task and one of
    // several failed tasks; the last is a line without a file that no parser knows.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "FAILURE: Build failed with an exception.",
            "Execution failed for task ':test'.",
            "Execution failed for task ':styleCheck' (registered in build file 'build.gradle').",
            "1: Task failed with an exception.",
            "org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':x'.",
            "Connection pool exhausted: 1 failed acquisition in 2s",
            "BUILD FAILED in 15s",
            "BUILD FAILED",
            "Failed to execute goal org.apache.maven.plugins:maven-surefire-plugin:3.5.2:test (default-test) on project b: "
                    + "There are test failures."})
    @DisplayName("a line on the base that says only that the build failed explains no red")
    void lineThatNamesNothingExplainsNoRed(String message) {
        var verdict = allOnTheBase(List.of(resultLine(message)));

        assertAll("the result line",
                () -> assertEquals(1, verdict.baseline().size(), "the result line is on the base"),
                () -> assertFalse(BaselineRedRow.explainsRed(verdict, false), "a result line explains no red"),
                () -> assertTrue(BaselineRedRow.fromVerdict(
                        spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                        verdict, false).isEmpty(), "a result line writes no baseline_red row"));
    }

    @Test
    @DisplayName("a result line on the baseline beside debt withholds the debt-only row and is reported")
    void genericResultLineBesideDebtWithholdsRow() {
        // Contract: the banner Gradle prints for every failed build, as recorded in gradle-test-failure-real.log.
        var banner = resultLine("BUILD FAILED in 15s");
        var verdict = BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(List.of(banner)).baseDiagnostics(List.of(banner))
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build());
        var spec = spec("coverage", digest(), List.of(), commit(), commit(), ProofSource.LOCAL_MERGE_BASE_BUILD,
                instant());

        assertAll("result line beside debt",
                () -> assertFalse(verdict.baselineDebt().isEmpty(), "the unchanged module is baseline debt"),
                () -> assertFalse(BaselineRedRow.explainsRed(verdict, true),
                        "an error-severity line withholds the debt"),
                () -> assertTrue(BaselineRedRow.fromVerdict(spec, verdict, true).isEmpty(),
                        "no row is written beside the result line"),
                () -> assertTrue(BaselineRedRow.holdsUnnamedFailure(verdict),
                        "the verdict names the result line"),
                () -> assertFalse(BaselineRedRow.holdsUnnamedFailure(
                                allOnTheBase(List.of(diagnostic("src/App.java", "cannot find symbol")))),
                        "a located error is no result line"),
                () -> assertFalse(BaselineRedRow.holdsUnnamedFailure(allOnTheBase(List.of(new Diagnostic(null,
                                null, null, "BUILD FAILED in 15s", Category.TEST_FAILURE, Severity.WARNING, null)))),
                        "a warning is no error-severity result line"),
                () -> assertFalse(BaselineRedRow.holdsUnnamedFailure(
                                allOnTheBase(List.of(resultLine("5 tests completed, 2 failed")))),
                        "a test-count summary says that tests failed"),
                () -> assertThrows(NullPointerException.class, () -> BaselineRedRow.holdsUnnamedFailure(null),
                        "an absent verdict is refused"));
    }

    @Test
    @DisplayName("a located baseline error beside the result lines explains the red and accepts them all")
    void locatedErrorBesideGenericResultLinesExplainsRed() {
        var located = diagnostic("src/App.java", "cannot find symbol");
        var lines = List.of(located, resultLine("FAILURE: Build failed with an exception."),
                resultLine("Execution failed for task ':compileJava'."), resultLine("BUILD FAILED in 5s"));
        var verdict = allOnTheBase(lines);

        var row = BaselineRedRow.fromVerdict(
                spec("verify", digest(), List.of(), commit(), commit(), ProofSource.CI_BASE_RESULT, instant()),
                verdict, false);

        assertAll("the located error beside the result lines",
                () -> assertTrue(BaselineRedRow.explainsRed(verdict, false), "the located error explains the red"),
                () -> assertEquals(BaselineRedRow.fingerprintsOf(lines),
                        row.orElseThrow().baseline().fingerprints(), "the row accepts every baseline line"));
    }
}
