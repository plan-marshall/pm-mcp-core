/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.job;

import static org.easymock.EasyMock.createMock;
import static org.easymock.EasyMock.expect;
import static org.easymock.EasyMock.expectLastCall;
import static org.easymock.EasyMock.replay;
import static org.easymock.EasyMock.verify;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.cuioss.test.generator.Generators;
import de.cuioss.test.generator.junit.EnableGeneratorController;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import de.planmarshall.core.build.BaselineVerdictEngine.CoverageFailure;
import de.planmarshall.core.build.BuildRowMembers;
import de.planmarshall.core.build.BuildStatus;
import de.planmarshall.core.build.Category;
import de.planmarshall.core.build.ChangedLineSet;
import de.planmarshall.core.build.CoverageLineRecords;
import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.core.build.EslintOutputParser;
import de.planmarshall.core.build.ExaminedPopulation;
import de.planmarshall.core.build.FailureFingerprint;
import de.planmarshall.core.build.FootprintLabels.ModuleInput;
import de.planmarshall.core.build.GateFacts;
import de.planmarshall.core.build.GradleOutputParser;
import de.planmarshall.core.build.JestOutputParser;
import de.planmarshall.core.build.MavenOutputParser;
import de.planmarshall.core.build.NpmTool;
import de.planmarshall.core.build.ParsedBuild;
import de.planmarshall.core.build.PyprojectOutputParser;
import de.planmarshall.core.build.Severity;
import de.planmarshall.core.build.TestCounts;
import de.planmarshall.core.build.TestScopeDivergence;
import de.planmarshall.core.build.TypeScriptOutputParser;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.discovery.BuildMap;
import de.planmarshall.core.discovery.BuildMapEntry;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.BuildMapRoute;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.InternalFaultException;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline.ProofSource;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.JobId;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.BudgetDerivation;
import de.planmarshall.core.store.JobRecord.Confinement;
import de.planmarshall.core.store.JobRecord.Execution;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecord.Scope;
import de.planmarshall.core.store.JobRecord.Status;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JsonlStoreFile;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.testing.generators.CoreGenerators;
import de.planmarshall.runtime.job.SettlementStep.Outcome;
import de.planmarshall.runtime.lock.FileLockManager;
import de.planmarshall.runtime.testing.generators.RuntimeGenerators;

/**
 * The {@code CHANGE_LEDGER_ROW} settlement step: the honesty checks, the persisted gate facts and the stamped
 * {@code build} or {@code baseline_red} row (Job Runtime § Gate Honesty Verification, item 4).
 */
@EnableGeneratorController
@DisplayName("Change ledger row settlement step")
class ChangeLedgerRowStepTest {

    /** Contract: the report text of a debt-only red whose input does not carry the only-failure fact. */
    private static final String ONLY_FAILURE_NOT_SHOWN = "coverage is not shown to be the gate's only failure";

    /** Contract: the report text of a red whose baseline diagnostics all name nothing that failed. */
    private static final String GENERIC_RESULT_LINES_ONLY = "say that the build failed and not what failed";

    /** Contract: the report text of a red whose log states a failure the parse filed no diagnostic for. */
    private static final String NOT_EVERY_FAILURE_FILED = "did not file a diagnostic for every failure the log states";

    /** Contract: the report text of a red with more measured failing tests than the baseline proves. */
    private static final String FAILING_TESTS_NOT_COVERED =
            "measured failing tests are not covered by baseline diagnostics";

    /** Contract: the report text of a red whose summary states more failing tests than the baseline proves. */
    private static final String SUMMARY_TESTS_NOT_COVERED =
            "the failing tests the test-count summaries state are not covered by baseline diagnostics";

    /** Recorded: the run times of the failing class and test of {@code maven-failure-epilogue.log} of pm-core. */
    private static final String RECORDED_CLASS_TIME = "0.031";

    private static final String RECORDED_TEST_TIME = "0.012";

    /** Recorded: what the stand-in check of the Gradle 9.8.1 run of 2026-12-24 printed and how long the run took. */
    private static final String RECORDED_FINDING = "[ant:checkstyle] [ERROR] /home/dev/probe/src/main/java/probe/Foo.java"
            + ":3:8: Unused import - java.util.List. [UnusedImport]";

    private static final String RECORDED_GRADLE_TIME = "4s";

    @TempDir
    Path base;

    private FileLockManager lockManager;
    private JobRecordStore records;
    private ChangeLedger ledger;
    private JournalScope ledgerScope;
    private AuditSink auditSink;
    private Clock clock;
    private String project;
    private String planId;
    private Scope scope;
    private JobId job;
    private Instant createdAt;
    private String gateKind;

    /** Contract: the budget key of the job, whose first part names the build system that ran. */
    private String budgetKey;

    @BeforeEach
    void createStores() throws Exception {
        project = "project-" + CoreGenerators.lowerCaseWords(3, 8).next();
        planId = RuntimeGenerators.planIds().next();
        scope = new Scope(Scope.Type.PLAN, planId);
        job = new JobId(RuntimeGenerators.jobIds(JobId.Kind.BUILD).next());
        createdAt = Instant.ofEpochSecond(Generators.longs(1_700_000_000L, 1_800_000_000L).next());
        gateKind = "quality-gate";
        budgetKey = "maven:verify";
        lockManager = new FileLockManager(_ -> {
        });
        records = JobRecordStore.ofProject(base, project);
        ledgerScope = JournalScope.plan(base, project, planId);
        Files.createDirectories(ledgerScope.journalFile().getParent());
        ledger = new ChangeLedger(ledgerScope);
        auditSink = _ -> {
        };
        clock = Clock.fixed(createdAt.plusSeconds(120), ZoneOffset.UTC);
    }

    private static String digest() {
        return "%064x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    private static String commit() {
        return "%040x".formatted(Generators.longs(0, Long.MAX_VALUE).next());
    }

    private JobRecord settled(Fate fate) {
        return JobRecord.builder().jobId(job).execution(Execution.PROCESS).scope(scope).budgetKey(budgetKey)
                .budgetSeconds(600)
                .budgetDerivation(new BudgetDerivation(BudgetDerivation.Kind.FLOOR_DEFAULT, null))
                .argvDigest(digest()).status(Status.ENDED).fate(fate).outcomeRow(7).confinement(Confinement.UNAVAILABLE)
                .egress(JobRecord.Egress.UNENFORCED)
                .createdAt(createdAt).spawnedAt(createdAt).endedAt(createdAt.plusSeconds(60)).childWallMs(59_000L)
                .exitCode(0L).clampedValues(List.of()).build();
    }

    private void seedRunningJob() {
        var ahead = settled(Fate.SUCCEEDED).toBuilder().status(Status.RUNNING).fate(null).outcomeRow(null)
                .endedAt(null).spawnedAt(null).childWallMs(null).exitCode(null).build();
        try (var transaction = lockManager.openTransaction()) {
            records.writeAhead(transaction, ahead);
        }
        var running = ahead.toBuilder().pid(1L).processStartedAt(createdAt).spawnedAt(createdAt).build();
        try (var transaction = lockManager.openTransaction()) {
            records.writePostSpawn(transaction, running);
        }
    }

    private static GateFacts baseFacts() {
        return GateFacts.derive(List.of("quality-gate"), List.of(), List.of(), Set.of("quality-gate"),
                Set.of("quality-gate"));
    }

    private static BuildRowMembers.Derived derived() {
        return BuildRowMembers.Derived.builder().head(commit()).dirtyPaths(List.of()).testFiles(List.of())
                .failedTests(List.of()).build();
    }

    /** Contract fixture: the diagnostic's source path is a fixed literal, not test data. */
    private static Diagnostic diagnostic() {
        return new Diagnostic("src/App.java", 10, null, "cannot find symbol", Category.COMPILATION_ERROR,
                Severity.ERROR, null);
    }

    /** Contract fixture: a warning the build prints at a fixed source position, not test data. */
    private static Diagnostic warning() {
        return new Diagnostic("src/App.java", 10, null, "deprecated api", Category.DEPRECATION_WARNING,
                Severity.WARNING, null);
    }

    private static DiscoveredModuleFacts discoveredModule(String path, String buildSystem, String descriptor) {
        return DiscoveredModuleFacts.builder().moduleId("mod-" + CoreGenerators.lowerCaseWords(3, 8).next())
                .path(path).declaredDependencies(List.of()).buildSystems(Set.of(buildSystem))
                .testDirectoryPresent(true).files(Set.of(descriptor)).coordinates(Map.of())
                .componentRefs(List.of()).descriptorHash(digest()).build();
    }

    private ChangeLedgerRowStep.GateInput.GateInputBuilder inputBuilder(ParsedBuild parsed) {
        return ChangeLedgerRowStep.GateInput.builder().gateKind(gateKind).worktreeSha(digest())
                .worktreeRoot(base).proofSource(ProofSource.CI_BASE_RESULT).mergeBase(commit()).baseCommit(commit())
                .parsedBuild(parsed).baseFacts(baseFacts())
                .footprintModules(List.of(ModuleInput.maven("mod/core", "Core Engine")))
                .discoveredModules(List.of(discoveredModule("mod/core", "maven", "pom.xml")))
                .ignoredPaths(List.of())
                .coverageLineRecords(new CoverageLineRecords(Map.of(), Set.of())).changedLines(ChangedLineSet.empty())
                .routePrecedence(new RoutePrecedence(new BuildMap(Map.of())))
                .coverageFailures(List.of()).derived(derived()).selection(wholeTree().build());
    }

    /** The selection of a run over the whole tree without a filter or a skip property. */
    private static TestScopeDivergence.Selection.SelectionBuilder wholeTree() {
        return TestScopeDivergence.Selection.builder().testFilters(List.of());
    }

    private static ParsedBuild passingBuild() {
        return MavenOutputParser.parse("""
                [INFO] Building Core Engine 1.0-SNAPSHOT
                [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                [INFO] BUILD SUCCESS
                """);
    }

    private static ParsedBuild failingBuild(List<Diagnostic> diagnostics) {
        return new ParsedBuild(diagnostics, BuildStatus.FAILURE, false, null, false, List.of(),
                ExaminedPopulation.of(List.of("Core Engine")));
    }

    private static ParsedBuild failedWithMeasuredFailures(List<Diagnostic> diagnostics, int failed) {
        return new ParsedBuild(diagnostics, BuildStatus.FAILURE, false,
                new TestCounts.Measured(0, failed, 0, failed, null), false, List.of(),
                ExaminedPopulation.of(List.of("Core Engine")));
    }

    private static ParsedBuild measuredFailingBuild(List<Diagnostic> diagnostics) {
        return new ParsedBuild(diagnostics, BuildStatus.FAILURE, false,
                new TestCounts.Measured(2, 0, 0, 2, null), false, List.of(),
                ExaminedPopulation.of(List.of("Core Engine")));
    }

    private Outcome settle(ChangeLedgerRowStep step, Fate fate) {
        seedRunningJob();
        var settlement = JobSettlement.of(records, lockManager, Map.of(SettlementStep.Name.CHANGE_LEDGER_ROW, step));
        var report = settlement.settle(new SettlementStep.Settled(settled(fate), null));
        return report.steps().stream().filter(entry -> entry.name() == SettlementStep.Name.CHANGE_LEDGER_ROW)
                .findFirst().orElseThrow().outcome();
    }

    private List<ChangeLedgerRecord> rows() {
        var rows = new ArrayList<ChangeLedgerRecord>();
        for (var entry : ledger.read()) {
            if (entry instanceof JsonlStoreFile.Accepted<ChangeLedgerRecord> accepted) {
                rows.add(accepted.value());
            }
        }
        return rows;
    }

    private void appendRow(ChangeLedgerRecord row) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(ledgerScope.lockKey());
            var scopeTransaction = ScopeTransaction.open(transaction, ledgerScope, auditSink, clock);
            ledger.append(scopeTransaction, row);
            scopeTransaction.commit();
        }
    }

    private ChangeLedgerRowStep step(ChangeLedgerRowStep.GateInput input) {
        return new ChangeLedgerRowStep(records, lockManager, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(input));
    }

    @Test
    @DisplayName("an all-baseline red writes its baseline_red row for the same worktree_sha and completes done with degraded")
    void allBaselineRedWritesRowAndDegrades() {
        var failure = diagnostic();
        var input = inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        var stored = records.read(job).orElseThrow();
        assertAll("all-baseline red",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains("assurance_verdict: degraded"),
                        "the report names the degraded assurance verdict"),
                () -> assertEquals(1, rows.size(), "one baseline_red row is written"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"),
                () -> assertEquals(input.worktreeSha(), rows.getFirst().worktreeSha(),
                        "the row carries the gate's worktree_sha"),
                () -> assertNotNull(stored.gateFacts(), "gate_facts is persisted in the job record"),
                () -> assertTrue(stored.gateFacts().contains("\"side_state\""), "gate_facts carries side_state"),
                () -> assertTrue(stored.gateFacts().contains("\"uncovered_changes\""),
                        "gate_facts carries uncovered_changes"));
    }

    @Test
    @DisplayName("a gate that never started is no baseline red, whatever its log and the base have in common")
    void gateWithoutProcessIsNoBaselineRed() {
        var failure = diagnostic();
        var input = inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure)).build();
        seedRunningJob();
        var neverStarted = settled(Fate.FAILED).toBuilder().spawnedAt(null).childWallMs(null).exitCode(null)
                .build();

        step(input).run(new SettlementStep.Settled(neverStarted, null));

        var rows = rows();
        assertAll("gate without a process",
                () -> assertEquals(1, rows.size(), "exactly one row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "nothing is accepted as the failure of the base"));
    }

    @Test
    @DisplayName("a warnings-only baseline does not explain a red and records a failed build row")
    void warningsOnlyBaselineWritesFailedRow() {
        var warning = new Diagnostic("src/App.java", 10, null, "deprecated api", Category.DEPRECATION_WARNING,
                Severity.WARNING, null);
        var input = inputBuilder(failingBuild(List.of(warning))).baseDiagnostics(List.of(warning)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("warnings-only baseline",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("no error-severity baseline diagnostic explains the red"),
                        "the report names the missing baseline error"),
                () -> assertFalse(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("plan-caused diagnostics: 0"),
                        "a warnings-only baseline is not reported as plan-caused"));
    }

    @Test
    @DisplayName("a debt-only red with the supplied only-failure fact stamps baseline_red and names its proof")
    void debtOnlyRedStampsBaselineRedRow() {
        var input = inputBuilder(measuredFailingBuild(List.of())).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).coverageOnlyFailure(true).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("debt-only red",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one baseline_red row is written"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"),
                () -> assertEquals(input.mergeBase(), rows.getFirst().baseline().mergeBase(),
                        "the row names its merge base"),
                () -> assertEquals(input.baseCommit(), rows.getFirst().baseline().baseCommit(),
                        "the row names its base commit"),
                () -> assertEquals(ProofSource.BASELINE_DEBT_ONLY, rows.getFirst().baseline().proofSource(),
                        "the row names its proof source"));
    }

    @Test
    @DisplayName("measured passing tests beside coverage debt without the supplied fact record a failed build row")
    void debtWithoutTheOnlyFailureFactRecordsFailedRow() {
        var input = inputBuilder(measuredFailingBuild(List.of())).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("debt without the only-failure fact",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains(ONLY_FAILURE_NOT_SHOWN),
                        "the report names the missing only-failure fact"));
    }

    @Test
    @DisplayName("a warning Maven prints on the plan and on the base beside debt stamps the debt-only row")
    void baselineWarningBesideDebtStampsDebtOnlyRow() {
        // Contract: a Maven log whose only printed finding is a warning; the gate fails without an [ERROR] line.
        var parsed = MavenOutputParser.parse("""
                [INFO] Building Core Engine 1.0-SNAPSHOT
                [WARNING] src/App.java:[10,5] deprecated api
                [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                [INFO] BUILD FAILURE
                """);
        var input = inputBuilder(parsed).baseDiagnostics(parsed.diagnostics())
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).coverageOnlyFailure(true).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        var warningFingerprint = FailureFingerprint.of(parsed.diagnostics().getFirst());
        assertAll("base warning beside debt",
                () -> assertEquals(List.of(Severity.WARNING),
                        parsed.diagnostics().stream().map(Diagnostic::severity).toList(),
                        "the parser files the printed warning"),
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "exactly one row is written"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"),
                () -> assertEquals(ProofSource.BASELINE_DEBT_ONLY, rows.getFirst().baseline().proofSource(),
                        "the row rests on the coverage debt alone"),
                () -> assertEquals(1, rows.getFirst().baseline().fingerprints().size(),
                        "the row accepts one debt fingerprint"),
                () -> assertFalse(rows.getFirst().baseline().fingerprints().contains(warningFingerprint),
                        "the warning is no accepted failure"),
                // Contract: the report names the diagnostics of the base and what the row accepts of them.
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("baseline diagnostics: 1; fingerprints accepted by the row: 1;"),
                        "the report counts what the row accepts"));
    }

    @Test
    @DisplayName("a baseline warning beside debt without the supplied fact records a failed build row")
    void baselineWarningBesideDebtWithoutTheFactRecordsFailedRow() {
        var warning = warning();
        var input = inputBuilder(measuredFailingBuild(List.of(warning))).baseDiagnostics(List.of(warning))
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("base warning beside debt without the fact",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains(ONLY_FAILURE_NOT_SHOWN),
                        "the report names the missing only-failure fact"));
    }

    @Test
    @DisplayName("a warning the base does not show beside debt is plan-caused and records a failed build row")
    void planCausedWarningBesideDebtRecordsFailedRow() {
        var input = inputBuilder(measuredFailingBuild(List.of(warning()))).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).coverageOnlyFailure(true).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("plan-caused warning beside debt",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("plan-caused diagnostics: 1"),
                        "the report counts the plan-caused warning"));
    }

    @Test
    @DisplayName("an error-severity test-count summary on the base beside debt records a failed build row")
    void errorSummaryOnBaseBesideDebtRecordsFailedRow() {
        // Contract: the summary line Maven prints for a failed test run.
        var summary = new Diagnostic(null, null, null, "Tests run: 5, Failures: 1, Errors: 0, Skipped: 0",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failingBuild(List.of(summary))).baseDiagnostics(List.of(summary))
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).coverageOnlyFailure(true).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("error summary beside debt",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"));
    }

    @Test
    @DisplayName("a red a baseline error explains keeps its proof source and the fingerprints of error, warning and debt")
    void errorBaselineBesideWarningKeepsProofAndFingerprints() {
        var error = diagnostic();
        var warning = warning();
        var input = inputBuilder(failingBuild(List.of(error, warning))).baseDiagnostics(List.of(error, warning))
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).coverageOnlyFailure(true).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("error baseline beside a warning and debt",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one baseline_red row is written"),
                () -> assertEquals(ProofSource.CI_BASE_RESULT, rows.getFirst().baseline().proofSource(),
                        "the proof-backed row keeps its proof source"),
                () -> assertEquals(3, rows.getFirst().baseline().fingerprints().size(),
                        "the row keeps error, warning and debt"),
                () -> assertTrue(rows.getFirst().baseline().fingerprints()
                                .containsAll(List.of(FailureFingerprint.of(error), FailureFingerprint.of(warning))),
                        "the row names the error and the warning"));
    }

    @Test
    @DisplayName("a second settlement for the same baseline_red row does not stamp it twice")
    void baselineRedAlreadyStampedIsSuppressed() {
        var failure = diagnostic();
        var sha = digest();
        var input = inputBuilder(failingBuild(List.of(failure))).worktreeSha(sha).derived(derived())
                .baseDiagnostics(List.of(failure)).build();
        settle(step(input), Fate.FAILED);

        var rerun = step(input).run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("baseline_red already stamped",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, rerun, "the rerun completes done"),
                () -> assertEquals(1, rows.size(), "the baseline_red row is stamped only once"),
                () -> assertTrue(((SettlementStep.Outcome.Done) rerun).report().contains("already present"),
                        "the report says the row was already present"));
    }

    /** Contract fixture: a second compile failure at another fixed source position, not test data. */
    private static Diagnostic otherDiagnostic() {
        return new Diagnostic("src/Other.java", 5, null, "missing return statement", Category.COMPILATION_ERROR,
                Severity.ERROR, null);
    }

    @Test
    @DisplayName("a second red of the same gate and tree with other base failures appends a second baseline_red row")
    void otherFailuresOnTheSameTreeAppendSecondRow() {
        var first = diagnostic();
        var other = otherDiagnostic();
        var sha = digest();
        var derived = derived();
        var firstInput = inputBuilder(failingBuild(List.of(first))).worktreeSha(sha).derived(derived)
                .baseDiagnostics(List.of(first)).build();
        var otherInput = inputBuilder(failingBuild(List.of(other))).worktreeSha(sha).derived(derived)
                .baseDiagnostics(List.of(other)).build();
        settle(step(firstInput), Fate.FAILED);

        var rerun = step(otherInput).run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("other base failures on the same tree",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, rerun, "the rerun completes done"),
                () -> assertEquals(List.of(Kind.BASELINE_RED, Kind.BASELINE_RED),
                        rows.stream().map(ChangeLedgerRecord::kind).toList(), "two baseline_red rows are recorded"),
                () -> assertEquals(List.of(FailureFingerprint.of(first)),
                        rows.getFirst().baseline().fingerprints(), "the first row keeps its own failure"),
                () -> assertEquals(List.of(FailureFingerprint.of(other)),
                        rows.getLast().baseline().fingerprints(), "the second row accepts the other failure"),
                () -> assertTrue(((SettlementStep.Outcome.Done) rerun).report().contains("baseline_red row stamped"),
                        "the report says the second row was stamped"));
    }

    @Test
    @DisplayName("a second red whose failures are a subset of the latest row's appends nothing")
    void subsetOfTheLatestRowAppendsNothing() {
        var first = diagnostic();
        var other = otherDiagnostic();
        var sha = digest();
        var derived = derived();
        var bothInput = inputBuilder(failingBuild(List.of(first, other))).worktreeSha(sha).derived(derived)
                .baseDiagnostics(List.of(first, other)).build();
        var subsetInput = inputBuilder(failingBuild(List.of(other))).worktreeSha(sha).derived(derived)
                .baseDiagnostics(List.of(other)).build();
        settle(step(bothInput), Fate.FAILED);

        var rerun = step(subsetInput).run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("subset of the latest row",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, rerun, "the rerun completes done"),
                () -> assertEquals(1, rows.size(), "no second row is appended for a subset"),
                () -> assertEquals(2, rows.getFirst().baseline().fingerprints().size(),
                        "the one row holds both failures"),
                () -> assertTrue(((SettlementStep.Outcome.Done) rerun).report().contains("already present"),
                        "the report says the row was already present"),
                // Contract: the report counts the fingerprints of the row that stays in the ledger.
                () -> assertTrue(((SettlementStep.Outcome.Done) rerun).report()
                                .contains("fingerprints accepted by the row: 2;"),
                        "the report counts the row that stays"));
    }

    @Test
    @DisplayName("a debt-only red after a diagnostic red of the same tree appends its own baseline_red row")
    void debtOnlyRedAfterDiagnosticRedAppendsItsRow() {
        var failure = diagnostic();
        var sha = digest();
        var derived = derived();
        var diagnosticInput = inputBuilder(failingBuild(List.of(failure))).worktreeSha(sha).derived(derived)
                .baseDiagnostics(List.of(failure)).build();
        var debtInput = inputBuilder(measuredFailingBuild(List.of())).worktreeSha(sha).derived(derived)
                .baseDiagnostics(List.of()).coverageFailures(List.of(new CoverageFailure("untouched", false)))
                .coverageOnlyFailure(true).build();
        settle(step(diagnosticInput), Fate.FAILED);

        var rerun = step(debtInput).run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("debt-only red after a diagnostic red",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, rerun, "the rerun completes done"),
                () -> assertEquals(2, rows.size(), "the debt-only red appends its row"),
                () -> assertEquals(ProofSource.CI_BASE_RESULT, rows.getFirst().baseline().proofSource(),
                        "the first row keeps its base proof"),
                () -> assertEquals(ProofSource.BASELINE_DEBT_ONLY, rows.getLast().baseline().proofSource(),
                        "the second row rests on the debt alone"),
                () -> assertFalse(rows.getFirst().baseline().fingerprints()
                                .containsAll(rows.getLast().baseline().fingerprints()),
                        "the first row does not hold the debt"));
    }

    @Test
    @DisplayName("a fault of the recovery append is kept as a suppressed exception of the first failure")
    void recoveryAppendFaultIsSuppressedOnTheFirstFailure() {
        var stampFault = new IllegalStateException(Generators.letterStrings(8, 16).next());
        var recoveryFault = new IllegalStateException(Generators.letterStrings(17, 24).next());
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();
        seedRunningJob();
        LockManager flaky = faultingAfterGateFacts(stampFault, recoveryFault);
        var step = new ChangeLedgerRowStep(records, flaky, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(input));

        var outcome = step.run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var failed = assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports a failed outcome");
        assertAll("recovery append fault",
                () -> assertSame(stampFault, failed.cause(), "the first failure stays the cause"),
                () -> assertEquals(List.of(recoveryFault), List.of(stampFault.getSuppressed()),
                        "the recovery fault is suppressed on the cause"),
                () -> assertTrue(failed.reason().contains("could not be recorded: " + recoveryFault.getMessage()),
                        "the report carries the recovery fault text"),
                () -> assertTrue(rows().isEmpty(), "no row is recorded when both appends fail"),
                () -> verify(flaky));
    }

    @Test
    @DisplayName("the same exception thrown by the stamp and by the recovery append is not suppressed on itself")
    void sameFaultTwiceIsNotSuppressedOnItself() {
        var fault = new IllegalStateException(Generators.letterStrings(8, 16).next());
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();
        seedRunningJob();
        LockManager flaky = faultingAfterGateFacts(fault, fault);
        var step = new ChangeLedgerRowStep(records, flaky, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(input));

        var outcome = step.run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var failed = assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports a failed outcome");
        assertAll("same fault twice",
                () -> assertSame(fault, failed.cause(), "the fault stays the cause"),
                () -> assertEquals(0, fault.getSuppressed().length, "the fault is not suppressed on itself"),
                () -> assertTrue(failed.reason().contains("could not be recorded: " + fault.getMessage()),
                        "the report carries the recovery fault text"),
                () -> verify(flaky));
    }

    /**
     * A lock manager whose first transaction (the gate facts) is the real one, whose second (the stamp) throws the
     * first fault and whose third (the recovery append) throws the second.
     */
    private LockManager faultingAfterGateFacts(RuntimeException stampFault, RuntimeException recoveryFault) {
        var calls = new AtomicInteger();
        LockManager flaky = createMock(LockManager.class);
        expect(flaky.openTransaction()).andAnswer(() -> switch (calls.getAndIncrement()) {
            case 0 -> lockManager.openTransaction();
            case 1 -> throw stampFault;
            default -> throw recoveryFault;
        }).times(3);
        replay(flaky);
        return flaky;
    }

    @Test
    @DisplayName("a second settlement for the same module-scoped red does not stamp its failed row twice")
    void moduleScopedRedAlreadyStampedIsSuppressed() {
        var planOnly = new Diagnostic("src/Other.java", 5, null, "new failure", Category.COMPILATION_ERROR,
                Severity.ERROR, null);
        var scoped = BuildRowMembers.Derived.builder().head(derived().head()).dirtyPaths(List.of())
                .testFiles(List.of()).failedTests(List.of()).modules(List.of("mod/core")).build();
        var input = inputBuilder(failingBuild(List.of(planOnly))).derived(scoped).baseDiagnostics(null).build();
        var first = settle(step(input), Fate.FAILED);

        var rerun = step(input).run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("module-scoped red already stamped",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, first, "the first settle completes done"),
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, rerun, "the rerun completes done"),
                () -> assertEquals(1, rows.size(), "the failed row is stamped only once"),
                () -> assertTrue(((SettlementStep.Outcome.Done) rerun).report().contains("already present"),
                        "the report says the row was already present"));
    }

    @Test
    @DisplayName("a diagnostic file with a NUL character still records the red failed row")
    void nulPathDiagnosticStillRecordsFailedRow() {
        var nulFile = "/outside-root/A\u0000B.java";
        var diagnostic = new Diagnostic(nulFile, 1, null, "cannot find symbol", Category.COMPILATION_ERROR,
                Severity.ERROR, null);
        var input = inputBuilder(failingBuild(List.of(diagnostic))).baseDiagnostics(null).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("NUL diagnostic path",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"));
    }

    @Test
    @DisplayName("a diagnostic path outside the worktree root is counted in the gate facts")
    void outsideRootDiagnosticIsCountedInGateFacts() {
        var diagnostic = new Diagnostic("/outside-root/Other.java", 3, null, "cannot find symbol",
                Category.COMPILATION_ERROR, Severity.ERROR, null);
        var input = inputBuilder(failingBuild(List.of(diagnostic))).baseDiagnostics(null).build();

        settle(step(input), Fate.FAILED);

        var facts = records.read(job).orElseThrow().gateFacts();
        assertTrue(facts.contains("\"diagnostic_paths_outside_root\":1"),
                "the gate facts count the outside-root diagnostic");
    }

    @Test
    @DisplayName("a relative diagnostic path counts zero outside-root diagnostics")
    void insideRootDiagnosticCountsZero() {
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();

        settle(step(input), Fate.FAILED);

        var facts = records.read(job).orElseThrow().gateFacts();
        assertTrue(facts.contains("\"diagnostic_paths_outside_root\":0"),
                "the gate facts count zero outside-root diagnostics");
    }

    static Stream<Arguments> moduleFamilies() {
        return Stream.of(
                Arguments.of("maven", ModuleInput.maven("mod/core", "Core Engine"), "mod/core/build/out.txt"),
                Arguments.of("gradle", ModuleInput.gradle("subprojects/app-core", ":subprojects:app-core"),
                        "subprojects/app-core/build/out.txt"),
                Arguments.of("jest", ModuleInput.jest("packages/web", "packages/web/web.test.ts"),
                        "packages/web/build/out.txt"),
                Arguments.of("pytest", ModuleInput.pytest("services/api", "tests/test_api.py"),
                        "services/api/build/out.txt"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("moduleFamilies")
    @DisplayName("the side-state filter drops a module build output directory per build system")
    void sideStateDropsBuildOutputPerModuleFamily(String family, ModuleInput module, String ignoredBuildOutput) {
        var buildSystem = switch (family) {
            case "maven" -> "maven";
            case "gradle" -> "gradle";
            case "jest" -> "npm";
            default -> "pyproject";
        };
        var input = inputBuilder(passingBuild()).footprintModules(List.of(module))
                .discoveredModules(List.of(discoveredModule("mod/core", "maven", "pom.xml"),
                        discoveredModule(module.modulePath(), buildSystem, "descriptor")))
                .ignoredPaths(List.of(ignoredBuildOutput, "docs/build/local.cfg")).build();

        var outcome = settle(step(input), Fate.TIMED_OUT);

        var facts = records.read(job).orElseThrow().gateFacts();
        assertAll("module build output dropped",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertFalse(facts.contains(ignoredBuildOutput),
                        "module build output is not recorded as side state"),
                () -> assertTrue(facts.contains("docs/build/local.cfg"),
                        "a non-module build directory is recorded as side state"));
    }

    @Test
    @DisplayName("an unclaimed non-source file needs no coverage entry, and a claimed source still does")
    void unclaimedNonSourceFilesNeedNoCoverage() {
        var changed = ChangedLineSet.of(Map.of(
                "scripts/run.sh", Set.of(1),
                "build.gradle.kts", Set.of(1),
                "settings.gradle", Set.of(1),
                "docs/logo.png", Set.of(1),
                ".gitignore", Set.of(1),
                "LICENSE", Set.of(1)));
        var input = inputBuilder(passingBuild()).changedLines(changed).build();
        var route = new BuildMapEntry(new BuildMapRoute("src/*.java", BuildMapRole.PRODUCTION), BuildClass.COMPILE);
        var claimed = inputBuilder(passingBuild())
                .changedLines(ChangedLineSet.of(Map.of("src/Main.java", Set.of(1))))
                .routePrecedence(new RoutePrecedence(new BuildMap(Map.of("java", List.of(route)))))
                .build();

        settle(step(input), Fate.TIMED_OUT);
        var facts = records.read(job).orElseThrow().gateFacts();
        var claimedOutcome = step(claimed).run(new SettlementStep.Settled(settled(Fate.TIMED_OUT), null));
        var claimedFacts = records.read(job).orElseThrow().gateFacts();

        assertAll("unclaimed non-source files",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, claimedOutcome, "the claimed run completes"),
                () -> assertFalse(facts.contains("file_not_reported"),
                        "unclaimed non-source files require no coverage entry"),
                () -> assertTrue(claimedFacts.contains("file_not_reported"),
                        "a claimed production source still requires a coverage entry"));
    }

    @Test
    @DisplayName("every refused ledger line is named, not only the first")
    void multipleRefusedLedgerLinesAreAllNamed() throws Exception {
        Files.createDirectories(ledger.store().getParent());
        Files.writeString(ledger.store(), "{broken\n{\"format_version\":2}\n");
        var input = inputBuilder(passingBuild()).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        var failed = assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome,
                "the green stamp reports the refused rows");
        assertTrue(failed.reason().contains("lines 1, 2"), "every refused line is named");
    }

    @Test
    @DisplayName("a gate-inputs fault keeps its cause on the failed outcome")
    void gateInputsFaultKeepsCause() {
        var failure = new IllegalStateException("gate inputs fault");
        seedRunningJob();
        var step = new ChangeLedgerRowStep(records, lockManager, ledger, ledgerScope, auditSink, clock,
                _ -> {
                    throw failure;
                });

        var outcome = step.run(new SettlementStep.Settled(settled(Fate.SUCCEEDED), null));

        var failed = assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports a failed outcome");
        assertSame(failure, failed.cause(), "the failed outcome keeps the cause");
    }

    @Test
    @DisplayName("a derive-facts fault keeps its cause and records the red row")
    void deriveFactsFaultKeepsCause() {
        var failure = new IllegalStateException("changed lines fault");
        ChangedLineSet throwing = createMock(ChangedLineSet.class);
        expect(throwing.changedLinesByFile()).andThrow(failure);
        replay(throwing);
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).changedLines(throwing).build();

        var outcome = settle(step(input), Fate.FAILED);

        var failed = assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports a failed outcome");
        assertAll("derive-facts fault",
                () -> assertSame(failure, failed.cause(), "the failed outcome keeps the cause"),
                () -> assertTrue(failed.reason().contains("gate_facts"), "the report names the facts failure"),
                () -> assertFalse(rows().isEmpty(), "the failed build row is still recorded"),
                () -> verify(throwing));
    }

    @Test
    @DisplayName("an evaluate-verdict fault keeps its cause through the stamp failure path")
    void evaluateVerdictFaultKeepsCause() {
        var failure = new IllegalStateException("root fault");
        Path root = createMock(Path.class);
        expect(root.normalize()).andThrow(failure);
        replay(root);
        var input = inputBuilder(failingBuild(List.of())).worktreeRoot(root)
                .baseDiagnostics(List.of(diagnostic())).build();

        var outcome = settle(step(input), Fate.FAILED);

        var failed = assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports a failed outcome");
        assertAll("evaluate-verdict fault",
                () -> assertSame(failure, failed.cause(), "the failed outcome keeps the cause"),
                () -> assertTrue(failed.reason().contains("change-ledger row"), "the report names the row failure"),
                () -> verify(root));
    }

    @Test
    @DisplayName("a population-check fault of a red run keeps its cause and still records the failed build row")
    void populationCheckFaultKeepsCauseAndRecordsRow() {
        var failure = new IllegalStateException(Generators.letterStrings(8, 16).next());
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(List.of()).build();
        ChangeLedgerRowStep.PopulationEvaluator throwing = createMock(ChangeLedgerRowStep.PopulationEvaluator.class);
        expect(throwing.evaluate(input.parsedBuild().examinedPopulation(), input.footprintModules()))
                .andThrow(failure);
        replay(throwing);
        var step = new ChangeLedgerRowStep(records, lockManager, ledger, ledgerScope, auditSink, clock,
                new ChangeLedgerRowStep.GateReading(_ -> Optional.of(input), throwing));

        var outcome = settle(step, Fate.FAILED);

        var failed = assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports a failed outcome");
        var rows = rows();
        assertAll("population-check fault of a red run",
                () -> assertSame(failure, failed.cause(), "the failed outcome keeps the cause"),
                () -> assertTrue(failed.reason().contains("change-ledger row"), "the report names the row failure"),
                () -> assertTrue(failed.reason().contains(failure.getMessage()), "the report carries the fault text"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertEquals(input.worktreeSha(), rows.getFirst().worktreeSha(),
                        "the row carries the gate's worktree_sha"),
                () -> verify(throwing));
    }

    @Test
    @DisplayName("a population-check fault of a passing run keeps its cause and stamps no row")
    void populationCheckFaultOfPassingRunStampsNoRow() {
        var failure = new IllegalStateException(Generators.letterStrings(8, 16).next());
        var input = inputBuilder(passingBuild()).build();
        ChangeLedgerRowStep.PopulationEvaluator throwing = createMock(ChangeLedgerRowStep.PopulationEvaluator.class);
        expect(throwing.evaluate(input.parsedBuild().examinedPopulation(), input.footprintModules()))
                .andThrow(failure);
        replay(throwing);
        var step = new ChangeLedgerRowStep(records, lockManager, ledger, ledgerScope, auditSink, clock,
                new ChangeLedgerRowStep.GateReading(_ -> Optional.of(input), throwing));

        var outcome = settle(step, Fate.SUCCEEDED);

        var failed = assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports a failed outcome");
        assertAll("population-check fault of a passing run",
                () -> assertSame(failure, failed.cause(), "the failed outcome keeps the cause"),
                () -> assertTrue(rows().isEmpty(), "a faulted passing gate stamps no fresh row"),
                () -> verify(throwing));
    }

    @Test
    @DisplayName("a build output of a discovered module outside the footprint is side state, an undiscovered directory is recorded")
    void moduleOutsideFootprintBuildOutputIsSideState() {
        var input = inputBuilder(passingBuild())
                .discoveredModules(List.of(discoveredModule("mod/core", "maven", "pom.xml"),
                        discoveredModule("outside", "gradle", "build.gradle.kts")))
                .ignoredPaths(List.of("outside/build/secret.txt", "mod/core/build/dropped.txt",
                        "unknown/build/kept.txt"))
                .build();

        settle(step(input), Fate.TIMED_OUT);

        var facts = records.read(job).orElseThrow().gateFacts();
        assertAll("discovered module side state",
                () -> assertFalse(facts.contains("outside/build/secret.txt"),
                        "a discovered module outside the footprint is build output"),
                () -> assertFalse(facts.contains("mod/core/build/dropped.txt"),
                        "footprint module build output is dropped"),
                () -> assertTrue(facts.contains("unknown/build/kept.txt"),
                        "an undiscovered directory's build output stays side state"));
    }

    static Stream<Arguments> discoveredBuildSystems() {
        return BuildSystemRecords.compiled().records().stream()
                .map(buildSystem -> Arguments.of(buildSystem.buildSystemId(),
                        buildSystem.classifyGlobs().getFirst().glob()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("discoveredBuildSystems")
    @DisplayName("the module-path rule of every build system drops a discovered module's build output")
    void discoveredModuleSideStateDropsBuildOutputPerBuildSystem(String family, String descriptor) {
        var input = inputBuilder(passingBuild())
                .discoveredModules(List.of(discoveredModule("mod/core", "maven", "pom.xml"),
                        discoveredModule("outside", family, descriptor)))
                .ignoredPaths(List.of("outside/build/secret.txt")).build();

        settle(step(input), Fate.TIMED_OUT);

        var facts = records.read(job).orElseThrow().gateFacts();
        assertFalse(facts.contains("outside/build/secret.txt"),
                "discovered module build output is dropped");
    }

    /** The stamping paths of the step: the fate that reaches each and the kind of the row it stamps. */
    enum StampPath {
        /** A passing gate stamps its fresh build row. */
        PASSING(Fate.SUCCEEDED, Kind.BUILD),
        /** A plan-caused red stamps its failed build row. */
        PLAN_CAUSED_RED(Fate.FAILED, Kind.BUILD),
        /** An all-baseline red stamps its baseline_red row. */
        BASELINE_RED(Fate.FAILED, Kind.BASELINE_RED),
        /** A timed-out gate records its build row without baseline attribution. */
        INTERRUPTED(Fate.TIMED_OUT, Kind.BUILD);

        private final Fate fate;
        private final Kind kind;

        StampPath(Fate fate, Kind kind) {
            this.fate = fate;
            this.kind = kind;
        }
    }

    private ChangeLedgerRowStep.GateInput inputOf(StampPath path) {
        var failure = diagnostic();
        return switch (path) {
            case PASSING, INTERRUPTED -> inputBuilder(passingBuild()).build();
            case PLAN_CAUSED_RED -> inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of()).build();
            case BASELINE_RED -> inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure)).build();
        };
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(StampPath.class)
    @DisplayName("two concurrent settlements for the same gate tree and head stamp one row on every stamping path")
    void concurrentSettlementsStampOnce(StampPath path) throws Exception {
        var input = inputOf(path);
        seedRunningJob();
        var firstEnteredAppend = new CountDownLatch(1);
        var secondFinished = new CountDownLatch(1);
        var calls = new AtomicInteger();
        LockManager coordinated = createMock(LockManager.class);
        expect(coordinated.openTransaction()).andAnswer(() -> {
            if ("first-settlement".equals(Thread.currentThread().getName()) && calls.getAndIncrement() == 1) {
                firstEnteredAppend.countDown();
                try {
                    secondFinished.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException _) {
                    Thread.currentThread().interrupt();
                }
            }
            return lockManager.openTransaction();
        }).times(2);
        replay(coordinated);
        var first = new ChangeLedgerRowStep(records, coordinated, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(input));
        var second = new ChangeLedgerRowStep(records, lockManager, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(input));
        var firstOutcome = new AtomicReference<Outcome>();
        var secondOutcome = new AtomicReference<Outcome>();
        var firstThread = new Thread(
                () -> firstOutcome.set(first.run(new SettlementStep.Settled(settled(path.fate), null))),
                "first-settlement");
        firstThread.start();
        var reached = firstEnteredAppend.await(10, TimeUnit.SECONDS);
        secondOutcome.set(second.run(new SettlementStep.Settled(settled(path.fate), null)));
        secondFinished.countDown();
        firstThread.join(10_000);

        var rows = rows();
        assertAll("concurrent settlements on the path " + path,
                () -> assertTrue(reached, "the first settlement reached its append"),
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, secondOutcome.get(),
                        "the second settlement completes done"),
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, firstOutcome.get(),
                        "the first settlement completes done"),
                () -> assertEquals(1, rows.size(), "one row is stamped for the same gate tree and head"),
                () -> assertEquals(path.kind, rows.getFirst().kind(), "the stamped row has the kind of its path"),
                () -> assertTrue(((SettlementStep.Outcome.Done) firstOutcome.get()).report().contains("already"),
                        "the later settlement reports the row as present"),
                () -> verify(coordinated));
    }

    @Test
    @DisplayName("an unreadable ledger tail is reported instead of read as a partial view")
    void unreadableLedgerTailIsReported() throws Exception {
        Files.createDirectories(ledger.store().getParent());
        Files.writeString(ledger.store(), "{broken\n");
        var input = inputBuilder(passingBuild()).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        assertAll("unreadable ledger tail",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome,
                        "the step reports the unreadable ledger"),
                () -> assertTrue(((SettlementStep.Outcome.Failed) outcome).reason().contains("refused"),
                        "the report names the refused ledger row"));
    }

    @Test
    @DisplayName("a red run with an unreadable ledger tail still records its failed build row")
    void redRunWithUnreadableLedgerTailRecordsFailedRow() throws Exception {
        Files.createDirectories(ledger.store().getParent());
        Files.writeString(ledger.store(), "{broken\n");
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("red run with unreadable ledger tail",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome,
                        "the step reports the refused ledger row"),
                () -> assertEquals(1, rows.size(), "the failed build row is still recorded"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the recorded row carries the failed outcome"));
    }

    @Test
    @DisplayName("an adapter NullPointerException returns a failed outcome instead of escaping")
    void adapterFaultIsReported() {
        var failing = new ChangeLedgerRowStep(records, lockManager, ledger, ledgerScope, auditSink, clock,
                _ -> {
                    throw new NullPointerException("adapter fault");
                });

        var outcome = failing.run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        assertAll("adapter fault",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports failed"),
                () -> assertTrue(((SettlementStep.Outcome.Failed) outcome).reason().contains("adapter fault"),
                        "the report names the adapter fault"));
    }

    @Test
    @DisplayName("an InternalFaultException on gate facts still records the red failed row")
    void internalFaultRecordsFailedRow() {
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();
        seedRunningJob();
        var calls = new AtomicInteger();
        LockManager flaky = createMock(LockManager.class);
        expect(flaky.openTransaction()).andAnswer(() -> {
            if (calls.getAndIncrement() == 0) {
                throw new InternalFaultException(InternalFaultException.Reason.UNRESOLVED_NAME, "lock fault",
                        Map.of());
            }
            return lockManager.openTransaction();
        }).times(2);
        replay(flaky);
        var step = new ChangeLedgerRowStep(records, flaky, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(input));

        var outcome = step.run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("internal fault",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports failed"),
                () -> assertEquals(1, rows.size(), "the failed build row is recorded"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"));
    }

    @Test
    @DisplayName("a lock manager fault on the append still records the red failed row")
    void lockManagerFaultOnAppendRecordsFailedRow() {
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();
        seedRunningJob();
        var calls = new AtomicInteger();
        LockManager flaky = createMock(LockManager.class);
        expect(flaky.openTransaction()).andAnswer(() -> {
            if (calls.getAndIncrement() == 1) {
                throw new IllegalStateException("lock manager fault");
            }
            return lockManager.openTransaction();
        }).times(3);
        replay(flaky);
        var step = new ChangeLedgerRowStep(records, flaky, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(input));

        var outcome = step.run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("lock manager fault",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports failed"),
                () -> assertEquals(1, rows.size(), "the failed build row is recorded"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"));
    }

    @Test
    @DisplayName("an unclaimed changed script file needs no coverage entry")
    void unclaimedChangedFileNeedsNoCoverage() {
        var input = inputBuilder(passingBuild())
                .changedLines(ChangedLineSet.of(Map.of("scripts/tool.sh", Set.of(3)))).build();

        settle(step(input), Fate.TIMED_OUT);

        var facts = records.read(job).orElseThrow().gateFacts();
        assertAll("unclaimed changed file",
                () -> assertTrue(facts.contains("\"status\":\"derived\""),
                        "an unclaimed changed file is no source by the build map"),
                () -> assertFalse(facts.contains("scripts/tool.sh"),
                        "the unclaimed file is not named as unresolved"));
    }

    @Test
    @DisplayName("an unclaimed documentation change requires no coverage entry")
    void unclaimedDocumentationNeedsNoCoverage() {
        var input = inputBuilder(passingBuild())
                .changedLines(ChangedLineSet.of(Map.of("README.md", Set.of(1), "docs/README.md", Set.of(2))))
                .build();

        settle(step(input), Fate.TIMED_OUT);

        var facts = records.read(job).orElseThrow().gateFacts();
        assertAll("unclaimed documentation",
                () -> assertTrue(facts.contains("\"status\":\"derived\""),
                        "documentation-only changes derive no uncovered lines"),
                () -> assertFalse(facts.contains("file_not_reported"),
                        "documentation is no report requirement"));
    }

    @Test
    @DisplayName("an interrupted fate with a refused ledger tail still records its outcome row")
    void interruptedFateWithRefusedLedgerTailRecordsRow() throws Exception {
        Files.createDirectories(ledger.store().getParent());
        Files.writeString(ledger.store(), "{broken\n");
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();

        var outcome = settle(step(input), Fate.TIMED_OUT);

        var rows = rows();
        assertAll("interrupted with refused ledger tail",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome,
                        "the step reports the refused ledger row"),
                () -> assertEquals(1, rows.size(), "the timed-out build row is recorded"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.TIMED_OUT, rows.getFirst().outcome(),
                        "the row carries the timed-out outcome"));
    }

    @Test
    @DisplayName("a repeated red run with a refused ledger tail stamps its failed row once")
    void repeatedRedRunWithRefusedLedgerTailStampsOnce() throws Exception {
        Files.createDirectories(ledger.store().getParent());
        Files.writeString(ledger.store(), "{broken\n");
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();
        seedRunningJob();

        var first = step(input).run(new SettlementStep.Settled(settled(Fate.FAILED), null));
        var second = step(input).run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("repeated red with refused ledger tail",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, first, "the first run reports refused"),
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, second, "the second run reports refused"),
                () -> assertEquals(1, rows.size(), "the failed row is stamped only once"),
                () -> assertTrue(((SettlementStep.Outcome.Failed) second).reason().contains("already present"),
                        "the second run reports the row already present"));
    }

    @Test
    @DisplayName("unmeasured test counts beside debt without the supplied fact record a failed build row")
    void unmeasuredCountsWithDebtRecordFailedRow() {
        var unmeasured = new ParsedBuild(List.of(), BuildStatus.FAILURE, false, TestCounts.unmeasured(), false,
                List.of(), ExaminedPopulation.of(List.of("Core Engine")));
        var input = inputBuilder(unmeasured).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("unmeasured counts beside debt",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains(ONLY_FAILURE_NOT_SHOWN),
                        "the report names the missing only-failure fact"));
    }

    @Test
    @DisplayName("the supplied only-failure fact decides a debt-only red also where no test count was measured")
    void suppliedFactDecidesWithoutMeasuredCounts() {
        var unmeasured = new ParsedBuild(List.of(), BuildStatus.FAILURE, false, TestCounts.unmeasured(), false,
                List.of(), ExaminedPopulation.of(List.of("Core Engine")));
        var input = inputBuilder(unmeasured).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).coverageOnlyFailure(true).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("unmeasured counts beside debt with the fact",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one baseline_red row is written"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"),
                () -> assertEquals(ProofSource.BASELINE_DEBT_ONLY, rows.getFirst().baseline().proofSource(),
                        "the row rests on the coverage debt alone"));
    }

    @Test
    @DisplayName("a fail-closed unchanged-module coverage failure is plan-caused and records a failed build row")
    void failClosedUnchangedCoverageRecordsFailedRow() {
        var input = inputBuilder(failingBuild(List.of())).baseDiagnostics(null)
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("fail-closed coverage red",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"));
    }

    @Test
    @DisplayName("an unparsed error beside coverage debt without the supplied fact records a failed build row")
    void unparsedErrorBesideCoverageDebtRecordsFailedRow() {
        var input = inputBuilder(failingBuild(List.of())).baseDiagnostics(List.of())
                .coverageFailures(List.of(new CoverageFailure("untouched", false))).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("unparsed error beside debt",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains(ONLY_FAILURE_NOT_SHOWN),
                        "the report names the missing only-failure fact"));
    }

    @Test
    @DisplayName("a lock-release fault after baseline_red commits keeps the baseline proof authoritative")
    void lockReleaseFaultAfterBaselineRedKeepsProof() {
        var failure = diagnostic();
        var input = inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure)).build();
        seedRunningJob();
        var calls = new AtomicInteger();
        LockTransaction stampTransaction = createMock(LockTransaction.class);
        stampTransaction.acquire(ledgerScope.lockKey());
        expectLastCall().once();
        expect(stampTransaction.holds(ledgerScope.lockKey())).andReturn(true).anyTimes();
        stampTransaction.close();
        expectLastCall().andThrow(new UncheckedIOException("release fault", new IOException("release fault")));
        replay(stampTransaction);
        LockManager flaky = createMock(LockManager.class);
        expect(flaky.openTransaction()).andAnswer(() -> {
            if (calls.getAndIncrement() == 0) {
                return lockManager.openTransaction();
            }
            return stampTransaction;
        }).times(2);
        replay(flaky);
        var step = new ChangeLedgerRowStep(records, flaky, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(input));

        var outcome = step.run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("release fault after baseline_red",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports failed"),
                () -> assertTrue(((SettlementStep.Outcome.Failed) outcome).reason().contains("release fault"),
                        "the report names the release fault"),
                () -> assertTrue(((SettlementStep.Outcome.Failed) outcome).reason().contains("baseline_red"),
                        "the report keeps the baseline proof authoritative"),
                () -> assertEquals(1, rows.size(), "one baseline_red row is recorded"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the baseline_red row stays authoritative"),
                () -> verify(flaky, stampTransaction));
    }

    @Test
    @DisplayName("a gate-facts fault with a refused ledger tail reports the refused line during recovery")
    void factsFailureWithRefusedLedgerTailReportsRefusal() throws Exception {
        Files.createDirectories(ledger.store().getParent());
        Files.writeString(ledger.store(), "{broken\n");
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();
        seedRunningJob();
        var calls = new AtomicInteger();
        LockManager flaky = createMock(LockManager.class);
        expect(flaky.openTransaction()).andAnswer(() -> {
            if (calls.getAndIncrement() == 0) {
                throw new InternalFaultException(InternalFaultException.Reason.UNRESOLVED_NAME, "lock fault",
                        Map.of());
            }
            return lockManager.openTransaction();
        }).times(2);
        replay(flaky);
        var step = new ChangeLedgerRowStep(records, flaky, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(input));

        var outcome = step.run(new SettlementStep.Settled(settled(Fate.TIMED_OUT), null));

        var rows = rows();
        assertAll("facts fault with refused ledger tail",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports failed"),
                () -> assertTrue(((SettlementStep.Outcome.Failed) outcome).reason().contains("gate_facts"),
                        "the report keeps the facts error"),
                () -> assertTrue(((SettlementStep.Outcome.Failed) outcome).reason().contains("refused row at line 1"),
                        "the report names the refused line"),
                () -> assertEquals(1, rows.size(), "the timed-out row is recorded"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.TIMED_OUT, rows.getFirst().outcome(),
                        "the row carries the timed-out outcome"));
    }

    @Test
    @DisplayName("a failure present on the base is baseline and one baseline_debt finding per module is reported")
    void baselineFailureAndDebtPerModule() {
        var failure = diagnostic();
        var input = inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure))
                .coverageFailures(List.of(new CoverageFailure("untouched", false),
                        new CoverageFailure("untouched", false)))
                .build();

        var outcome = settle(step(input), Fate.FAILED);

        assertAll("baseline debt",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains("baseline diagnostics: 1"),
                        "the matching failure is baseline"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains("baseline_debt: 1"),
                        "one debt finding per module"));
    }

    @Test
    @DisplayName("a failed run records its failed build row even when gate facts cannot be written")
    void failedFactsWriteStillRecordsFailedRow() {
        var input = inputBuilder(passingBuild()).derived(derived()).build();
        appendRow(ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(input.worktreeSha())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(input.gateKind())
                .buildSystem("maven")
                .outcome(ChangeLedgerRecord.Outcome.SUCCEEDED).head(input.derived().head())
                .dirtyPaths(List.of()).testFiles(List.of()).failedTests(List.of()).modules(List.of())
                .recordedAt(clock.instant()).build());

        var outcome = step(input).run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        var rows = rows();
        assertAll("failed facts write",
                () -> assertInstanceOf(SettlementStep.Outcome.Failed.class, outcome, "the step reports failed"),
                () -> assertTrue(((SettlementStep.Outcome.Failed) outcome).reason().contains("could not be persisted"),
                        "the report names the gate-facts failure"),
                () -> assertEquals(2, rows.size(), "the failed row is appended after the earlier success"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getLast().outcome(),
                        "the latest row carries the failed outcome"));
    }

    @Test
    @DisplayName("an interrupted status run records non-fresh evidence without baseline attribution")
    void interruptedFateRecordsNonFreshRow() {
        var failure = diagnostic();
        var input = inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure)).build();

        var outcome = settle(step(input), Fate.TIMED_OUT);

        var rows = rows();
        assertAll("interrupted fate",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one non-fresh build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.TIMED_OUT, rows.getFirst().outcome(),
                        "the row carries the timed-out outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("interrupted gate recorded without baseline attribution"),
                        "the report names the interrupted gate"));
    }

    @Test
    @DisplayName("measured failing tests without baseline-proven test diagnostics withhold baseline_red")
    void unattributedFailingTestsWithholdBaselineRed() {
        var compileFailure = diagnostic();
        var input = inputBuilder(failedWithMeasuredFailures(List.of(compileFailure), 1))
                .baseDiagnostics(List.of(compileFailure)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("unattributed failing tests",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the recorded row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("measured failing tests are not covered by baseline diagnostics"),
                        "the report names the unattributed failing tests"));
    }

    @Test
    @DisplayName("a count-summary diagnostic on the base does not cover measured failing tests")
    void countSummaryDiagnosticDoesNotCoverFailingTests() {
        var summary = new Diagnostic(null, null, null, "Tests run: 5, Failures: 1, Errors: 0, Skipped: 0",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failedWithMeasuredFailures(List.of(summary), 1))
                .baseDiagnostics(List.of(summary)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("count summary is not a failing-test proof",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the recorded row is a failed build row"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("measured failing tests are not covered by baseline diagnostics"),
                        "the report names the uncovered failing tests"));
    }

    @Test
    @DisplayName("measured failing tests proven on the base keep the baseline_red row")
    void baselineProvenFailingTestsWriteBaselineRed() {
        var failedTest = new Diagnostic("src/AppTest.java", 12, null, "expected: <true> but was: <false>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failedWithMeasuredFailures(List.of(failedTest), 1))
                .baseDiagnostics(List.of(failedTest)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("baseline-proven failing tests",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one baseline_red row is written"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("assurance_verdict: degraded"),
                        "the report names the degraded assurance verdict"));
    }

    @Test
    @DisplayName("a red not provably baseline-only is plan-caused and records a failed build row, never baseline_red")
    void planCausedRedWritesFailedBuildRow() {
        var onBase = diagnostic();
        var planOnly = new Diagnostic("src/Other.java", 5, null, "new failure", Category.COMPILATION_ERROR,
                Severity.ERROR, null);
        var input = inputBuilder(new ParsedBuild(List.of(onBase, planOnly),
                BuildStatus.FAILURE, false, null, false, List.of(),
                ExaminedPopulation.of(List.of("Core Engine"))))
                .baseDiagnostics(List.of(onBase)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("plan-caused red",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertEquals(input.worktreeSha(), rows.getFirst().worktreeSha(),
                        "the failed row carries the gate's worktree_sha"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains("plan-caused"),
                        "the report records the plan-caused remainder"));
    }

    @Test
    @DisplayName("an unobtainable base result attributes every diagnostic to the plan and records a failed row")
    void unobtainableBaseIsFailClosed() {
        var input = inputBuilder(failingBuild(List.of(diagnostic()))).baseDiagnostics(null).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("fail-closed base",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains("could not be obtained"),
                        "the facts say the base could not be obtained"));
    }

    @Test
    @DisplayName("a later passing run stamps its fresh row over the earlier failed build row")
    void laterPassingRunReplacesFailedEvidence() {
        var sha = digest();
        var derived = derived();
        var planOnly = new Diagnostic("src/Other.java", 5, null, "new failure", Category.COMPILATION_ERROR,
                Severity.ERROR, null);
        var failedInput = inputBuilder(failingBuild(List.of(planOnly)))
                .worktreeSha(sha).derived(derived).baseDiagnostics(null).build();
        settle(step(failedInput), Fate.FAILED);

        var passingInput = inputBuilder(passingBuild()).worktreeSha(sha).derived(derived).build();
        var outcome = step(passingInput).run(new SettlementStep.Settled(settled(Fate.SUCCEEDED), null));

        var rows = rows();
        assertAll("later passing run",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(2, rows.size(), "the passing run appends its fresh row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the earlier failed row stays in the ledger"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.SUCCEEDED, rows.getLast().outcome(),
                        "the latest row is the succeeded fresh row"));
    }

    @Test
    @DisplayName("a failed gate whose population does not attribute baseline debt still records a failed row")
    void failedGateWithPopulationProblemRecordsFailedRow() {
        var input = inputBuilder(failingBuild(List.of(diagnostic())))
                .footprintModules(List.of(ModuleInput.maven("mod/core", null))).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("population problem red",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("baseline attribution withheld from the ledger"),
                        "the report says baseline attribution was withheld"));
    }

    @Test
    @DisplayName("a successful run with UNKNOWN gate coverage stamps no fresh row")
    void unknownGateCoverageStampsNoFreshRow() {
        var facts = GateFacts.derive(List.of(), List.of(), List.of(), null, null);
        var input = inputBuilder(passingBuild()).baseFacts(facts).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        assertAll("unknown gate coverage",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("gate coverage UNKNOWN"),
                        "the report names the unknown gate coverage"),
                () -> assertTrue(rows().isEmpty(), "no fresh row is stamped without complete coverage"));
    }

    @Test
    @DisplayName("a successful run with PARTIAL gate coverage stamps no fresh row")
    void partialGateCoverageStampsNoFreshRow() {
        var facts = GateFacts.derive(List.of(),
                List.of(new GateFacts.DegradedDimension("tests", "scope degraded")), List.of(),
                Set.of("quality-gate"), Set.of("quality-gate"));
        var input = inputBuilder(passingBuild()).baseFacts(facts).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        assertAll("partial gate coverage",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report()
                                .contains("gate coverage PARTIAL"),
                        "the report names the partial gate coverage"),
                () -> assertTrue(rows().isEmpty(), "no fresh row is stamped for a partial gate"));
    }

    @Test
    @DisplayName("a passing whole-tree gate stamps its fresh row once, never two")
    void passingGateStampsFreshRowOnce() {
        var input = inputBuilder(passingBuild()).ignoredPaths(List.of("secret.txt")).build();
        var step = step(input);
        seedRunningJob();
        var settlement = JobSettlement.of(records, lockManager, Map.of(SettlementStep.Name.CHANGE_LEDGER_ROW, step));
        settlement.settle(new SettlementStep.Settled(settled(Fate.SUCCEEDED), null));

        var rerun = step.run(new SettlementStep.Settled(settled(Fate.SUCCEEDED), null));

        var rows = rows();
        assertAll("fresh row once",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, rerun, "the rerun completes done"),
                () -> assertEquals(1, rows.size(), "only one fresh row is stamped"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the stamped row is a build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.SUCCEEDED, rows.getFirst().outcome(),
                        "the stamped row is a passing build row"),
                () -> assertTrue(records.read(job).orElseThrow().gateFacts().contains("secret.txt"),
                        "the persisted side state records the ignored path"));
    }

    @Test
    @DisplayName("a fresh row records the module scope of the run")
    void freshRowRecordsModuleScope() {
        var scoped = BuildRowMembers.Derived.builder().head(derived().head()).dirtyPaths(List.of())
                .testFiles(List.of()).failedTests(List.of()).modules(List.of("mod/core")).build();
        var input = inputBuilder(passingBuild()).derived(scoped).build();

        settle(step(input), Fate.SUCCEEDED);

        var rows = rows();
        assertAll("module scope",
                () -> assertEquals(1, rows.size(), "one fresh row is stamped"),
                () -> assertEquals(List.of("mod/core"), rows.getFirst().modules(),
                        "the fresh row records the module scope"));
    }

    @Test
    @DisplayName("a lint-only log with a measured population does not satisfy a module-tests gate")
    void lintOnlyLogDoesNotSatisfyModuleTestsGate() {
        gateKind = "module-tests";
        var lintParsed = new ParsedBuild(List.of(), BuildStatus.SUCCESS, true, null,
                false, List.of(), ExaminedPopulation.of(List.of("Core Engine")));
        var input = inputBuilder(lintParsed).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        assertAll("lint-only log",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertTrue(((SettlementStep.Outcome.Done) outcome).report().contains("no measured test execution"),
                        "the report states that test execution was not measured"),
                () -> assertTrue(rows().isEmpty(),
                        "no fresh row without measured test evidence"));
    }

    @Test
    @DisplayName("the settlement reaches PASS through mapped footprint labels and refuses an unmapped label")
    void populationReachesPassThroughMappedLabels() {
        var mapped = inputBuilder(passingBuild()).build();
        var unmapped = inputBuilder(passingBuild())
                .footprintModules(List.of(ModuleInput.maven("mod/core", null))).build();

        var mappedOutcome = settle(step(mapped), Fate.SUCCEEDED);
        var mappedRows = rows();
        var unmappedOutcome = new ChangeLedgerRowStep(records, lockManager, ledger, ledgerScope, auditSink, clock,
                _ -> Optional.of(unmapped)).run(new SettlementStep.Settled(settled(Fate.SUCCEEDED), null));

        assertAll("mapped footprint label",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, mappedOutcome, "mapped gate completes done"),
                () -> assertEquals(1, mappedRows.size(), "mapped label passes population and stamps fresh row"),
                () -> assertEquals(Kind.BUILD, mappedRows.getFirst().kind(), "the row is a fresh build row"),
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, unmappedOutcome, "unmapped gate completes done without a row"),
                () -> assertEquals(1, rows().size(), "an unmapped footprint label stamps no fresh row"));
    }

    /**
     * Contract: the lines Maven 3.9 and surefire 3.5.2 print for one failing test, as recorded for module {@code b} in
     * {@code maven-failure-epilogue.log} of pm-core, under the module banner this fixture's footprint names.
     */
    private static ParsedBuild failingMavenRun(String classTime, String testTime, int testsRun) {
        return MavenOutputParser.parse("""
                [INFO] Building Core Engine 1.0-SNAPSHOT
                [INFO] Running probe.b.BTest
                [ERROR] Tests run: %3$d, Failures: 1, Errors: 0, Skipped: 0, Time elapsed: %1$s s <<< FAILURE! \
                -- in probe.b.BTest
                [ERROR] probe.b.BTest.fails -- Time elapsed: %2$s s  <<< FAILURE!
                org.opentest4j.AssertionFailedError: expected: <1> but was: <2>
                [INFO] Results:
                [ERROR] Failures:
                [ERROR]   BTest.fails:10 expected: <1> but was: <2>
                [ERROR] Tests run: %3$d, Failures: 1, Errors: 0, Skipped: 0
                [INFO] BUILD FAILURE
                [ERROR] Failed to execute goal org.apache.maven.plugins:maven-surefire-plugin:3.5.2:test \
                (default-test) on project b: There are test failures.
                """.formatted(classTime, testTime, testsRun));
    }

    /** A run time the recorded Maven lines do not hold: theirs are below a tenth of a second. */
    private static String otherMavenTime() {
        return "0." + Generators.integers(100, 999).next();
    }

    /**
     * Contract: the lines Gradle 9.8.1 printed on 2026-12-24 for a task that fails after it printed a finding of its
     * own, a check the Gradle parser has no pattern for; the path of the build file is left out.
     */
    private static ParsedBuild failingGradleCheck(String finding, String runTime) {
        return GradleOutputParser.parse("""
                > Task :compileJava

                > Task :styleCheck FAILED
                %s

                FAILURE: Build failed with an exception.

                * What went wrong:
                Execution failed for task ':styleCheck' (registered in build file 'build.gradle').
                > Checkstyle rule violations were found. See the report at: \
                file:///home/dev/probe/build/reports/checkstyle/main.html

                BUILD FAILED in %s
                2 actionable tasks: 2 executed
                """.formatted(finding, runTime));
    }

    /** Contract: the lines of the compile failure recorded in {@code gradle-failure-real.log} of pm-core. */
    private static ParsedBuild failingGradleCompile(String runTime) {
        return GradleOutputParser.parse("""
                > Task :compileJava FAILED

                /Users/dev/project/src/main/java/com/example/api/GenshinService.java:45: error: cannot find symbol
                    private Logger logger = LoggerFactory.getLogger(GenshinService.class);
                            ^
                  symbol:   class Logger
                  location: class com.example.api.GenshinService
                1 error

                FAILURE: Build failed with an exception.

                * What went wrong:
                Execution failed for task ':compileJava'.
                > Compilation failed; see the compiler error output for details.

                BUILD FAILED in %s
                1 actionable task: 1 executed
                """.formatted(runTime));
    }

    private ChangeLedgerRowStep.GateInput.GateInputBuilder gradleInputBuilder(ParsedBuild parsed) {
        budgetKey = "gradle:verify";
        return inputBuilder(parsed).footprintModules(List.of(ModuleInput.gradle(":")))
                .discoveredModules(List.of(discoveredModule(".", "gradle", "build.gradle")));
    }

    private static String report(Outcome outcome) {
        return assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done").report();
    }

    @Test
    @DisplayName("the same failing Maven test with other run times and more passing tests gets its baseline_red row")
    void sameMavenFailureInASecondRunIsBaselineRed() {
        var baseRun = failingMavenRun(RECORDED_CLASS_TIME, RECORDED_TEST_TIME, 1);
        var plan = failingMavenRun(otherMavenTime(), otherMavenTime(), 1 + Generators.integers(1, 40).next());
        var input = inputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("the second run of one failing Maven test",
                () -> assertEquals(1, assertInstanceOf(TestCounts.Measured.class, plan.testCounts(),
                        "the second run measured its tests").failed(), "the second run measured one failing test"),
                () -> assertEquals(1, rows.size(), "one row is written for the red"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"),
                () -> assertEquals(input.worktreeSha(), rows.getFirst().worktreeSha(),
                        "the row carries the gate's worktree_sha"),
                () -> assertTrue(report(outcome).contains("assurance_verdict: degraded"),
                        "the report names the degraded assurance verdict"));
    }

    @Test
    @DisplayName("a second failing Maven test beside the old one is plan-caused and records a failed build row")
    void secondFailingMavenTestIsPlanCaused() {
        var baseRun = failingMavenRun(RECORDED_CLASS_TIME, RECORDED_TEST_TIME, 1);
        var second = new Diagnostic(null, null, null, "probe.b.BTest.failsToo -- Time elapsed: 0.014 s  <<< FAILURE!",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var planDiagnostics = new ArrayList<>(baseRun.diagnostics());
        planDiagnostics.add(second);
        var input = inputBuilder(failedWithMeasuredFailures(planDiagnostics, 2))
                .baseDiagnostics(baseRun.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("the second failing Maven test",
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(report(outcome).contains("plan-caused diagnostics: 1 [" + FailureFingerprint.of(second)),
                        "the report names the new failing test"));
    }

    // Contract: the run time the base recorded and two other forms Gradle prints a run time in.
    @ParameterizedTest(name = "BUILD FAILED in {0}")
    @ValueSource(strings = {RECORDED_GRADLE_TIME, "504ms", "1m 12s"})
    @DisplayName("a Gradle task that fails on both sides over findings the parser does not know gets no baseline_red row")
    void sameFailingGradleTaskWithUnknownFindingsIsNoBaselineRed(String planRunTime) {
        var baseRun = failingGradleCheck(RECORDED_FINDING, RECORDED_GRADLE_TIME);
        var plan = failingGradleCheck("[ant:checkstyle] [ERROR] /home/dev/probe/src/main/java/probe/Bar.java:7: "
                + "Line is longer than 120 characters (found 131). [LineLength]", planRunTime);
        var input = gradleInputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("the task that fails on both sides",
                () -> assertEquals(List.of("FAILURE: Build failed with an exception.",
                                "Execution failed for task ':styleCheck' (registered in build file 'build.gradle').",
                                "BUILD FAILED in " + planRunTime),
                        plan.diagnostics().stream().map(Diagnostic::message).toList(),
                        "the filed lines name nothing that failed"),
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(report(outcome).contains(GENERIC_RESULT_LINES_ONLY),
                        "the report says the lines explain no red"));
    }

    @Test
    @DisplayName("a located Gradle compile error beside lines that name nothing keeps the baseline_red row in a second run")
    void locatedGradleErrorBesideGenericLinesIsBaselineRed() {
        var baseRun = failingGradleCompile("5s");
        var plan = failingGradleCompile(Generators.integers(1, 59).next() + "m " + Generators.integers(6, 59).next()
                + "s");
        var input = gradleInputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("the located error beside lines that name nothing",
                () -> assertEquals(4, plan.diagnostics().size(), "the located error and three lines that name nothing"),
                () -> assertEquals(1, rows.size(), "one row is written for the red"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"),
                () -> assertTrue(report(outcome).contains("fingerprints accepted by the row: 4"),
                        "the row accepts the lines that name nothing"));
    }

    @Test
    @DisplayName("two matching lines of one old failing test do not cover a second failing test without filed lines")
    void twoLinesOfOneTestDoNotCoverASecondFailingTest() {
        var header = new Diagnostic(null, null, null, "probe.b.BTest.fails -- Time elapsed: 0.012 s  <<< FAILURE!",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var located = new Diagnostic("BTest.java", 10, null, "BTest.fails:10 expected: <1> but was: <2>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failedWithMeasuredFailures(List.of(header, located), 2))
                .baseDiagnostics(List.of(header, located)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("one test with two lines beside an unfiled second test",
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(report(outcome).contains(FAILING_TESTS_NOT_COVERED),
                        "the report names the uncovered failing test"));
    }

    // Contract: the two lines surefire prints for one failing test, under its class and again under "Failures:", as
    // recorded in maven-failure-real.log.
    @Test
    @DisplayName("the place of one old failing test printed twice does not cover a second failing test")
    void onePlacePrintedTwiceDoesNotCoverASecondFailingTest() {
        var underTheClass = new Diagnostic("HttpSecurityValidatorTest.java", 34, null,
                "de.cuioss.http.security.core.HttpSecurityValidatorTest.testValidation:34 expected: <true> but was: <false>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var underFailures = new Diagnostic("HttpSecurityValidatorTest.java", 34, null,
                "HttpSecurityValidatorTest.testValidation:34 expected: <true> but was: <false>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failedWithMeasuredFailures(List.of(underTheClass, underFailures), 2))
                .baseDiagnostics(List.of(underTheClass, underFailures)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("one place printed twice beside an unfiled second test",
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(report(outcome).contains(FAILING_TESTS_NOT_COVERED),
                        "the report names the uncovered failing test"));
    }

    // Contract: the diagnostics pytest files for two failing tests of one file, without a line, as recorded in
    // pyproject-pytest-failures.txt and pyproject-errors-and-failed.txt.
    @Test
    @DisplayName("two old failing tests of one file without a line are two tests by their messages")
    void twoFailuresOfOneFileWithoutALineCoverTwoFailingTests() {
        var first = new Diagnostic("test/test_main.py", null, null, "AssertionError: assert 1 == 2",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var second = new Diagnostic("test/test_main.py", null, null, "Test test_helper failed",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failedWithMeasuredFailures(List.of(first, second), 2))
                .baseDiagnostics(List.of(first, second)).build();

        settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("two tests of one file without a line",
                () -> assertEquals(1, rows.size(), "one row is written for the red"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"));
    }

    // Contract: the diagnostic the TAP parser files for a "not ok" line without a location, as recorded in
    // npm-tap-failure.txt; such a line can be a suite, so it names no test.
    @Test
    @DisplayName("a test failure without a file that names no test in a closed form proves no failing test")
    void fileLessTestFailureOutsideTheClosedFormsProvesNoTest() {
        var notOk = new Diagnostic(null, null, null, "validator", Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failedWithMeasuredFailures(List.of(notOk), 1))
                .baseDiagnostics(List.of(notOk)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("a file-less failure that names no test",
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertTrue(report(outcome).contains(FAILING_TESTS_NOT_COVERED),
                        "the report names the uncovered failing test"));
    }

    @Test
    @DisplayName("two old failing tests with one located line each cover two measured failing tests")
    void twoLocatedLinesCoverTwoFailingTests() {
        var first = new Diagnostic("BTest.java", 10, null, "BTest.fails:10 expected: <1> but was: <2>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var second = new Diagnostic("BTest.java", 21, null, "BTest.failsToo:21 expected: <3> but was: <4>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failedWithMeasuredFailures(List.of(first, second), 2))
                .baseDiagnostics(List.of(first, second)).build();

        settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("two tests with one located line each",
                () -> assertEquals(1, rows.size(), "one row is written for the red"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"));
    }

    @Test
    @DisplayName("without measured counts, a summary's failing count above the baseline-proven tests records a failed row")
    void summaryFailingCountAboveProvenTestsIsNotCovered() {
        var located = new Diagnostic("BTest.java", 10, null, "BTest.fails:10 expected: <1> but was: <2>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        // Contract: the summary line Maven prints, with two failing tests on both sides.
        var baseSummary = new Diagnostic(null, null, null, "Tests run: 5, Failures: 1, Errors: 1, Skipped: 0",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var planSummary = new Diagnostic(null, null, null, "Tests run: " + (5 + Generators.integers(1, 40).next())
                + ", Failures: 2, Errors: 0, Skipped: 0", Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failingBuild(List.of(located, planSummary)))
                .baseDiagnostics(List.of(located, baseSummary)).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("two failing tests of a summary beside one proven test",
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(report(outcome).contains(SUMMARY_TESTS_NOT_COVERED),
                        "the report names the summary's failing tests"));
    }

    // Contract: the class lines surefire prints for two test classes with one failing test each, in a log without a
    // totals line, so the parser measures no count.
    @Test
    @DisplayName("without measured counts, the summaries of two classes ask for two baseline-proven tests")
    void summariesOfTwoClassesAreAddedUp() {
        var located = new Diagnostic("ATest.java", 10, null, "ATest.fails:10 expected: <1> but was: <2>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var later = 1 + Generators.integers(1, 40).next();
        var input = inputBuilder(failingBuild(List.of(located, classSummary(later, "probe.a.ATest"),
                classSummary(later, "probe.b.BTest"))))
                .baseDiagnostics(List.of(located, classSummary(1, "probe.a.ATest"),
                        classSummary(1, "probe.b.BTest"))).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("one failing test in each of two classes beside one proven test",
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(report(outcome).contains(SUMMARY_TESTS_NOT_COVERED),
                        "the report names the summaries' failing tests"));
    }

    // Contract: what a cut log can keep, the class line of one execution and the totals line of another, each with one
    // failing test; the parser measures no count for a cut log.
    @Test
    @DisplayName("without measured counts, a class summary beside a summary of a whole run asks for both")
    void classSummaryBesideAWholeRunIsAddedUp() {
        var located = new Diagnostic("ATest.java", 10, null, "ATest.fails:10 expected: <1> but was: <2>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var totals = new Diagnostic(null, null, null, "Tests run: 6, Failures: 1, Errors: 0, Skipped: 0",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var diagnostics = List.of(located, classSummary(1, "probe.a.ATest"), totals);
        var input = inputBuilder(failingBuild(diagnostics)).baseDiagnostics(diagnostics).build();

        var outcome = settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("a class summary and a whole-run summary beside one proven test",
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertTrue(report(outcome).contains(SUMMARY_TESTS_NOT_COVERED),
                        "the report names the summaries' failing tests"));
    }

    private static Diagnostic classSummary(int testsRun, String testClass) {
        return new Diagnostic(null, null, null, "Tests run: " + testsRun + ", Failures: 1, Errors: 0, Skipped: 0, "
                + "Time elapsed: 0.031 s <<< FAILURE! -- in " + testClass, Category.TEST_FAILURE, Severity.ERROR, null);
    }

    @Test
    @DisplayName("without measured counts, a summary's failing count the baseline proves keeps the baseline_red row")
    void summaryFailingCountWithinProvenTestsIsBaselineRed() {
        var located = new Diagnostic("BTest.java", 10, null, "BTest.fails:10 expected: <1> but was: <2>",
                Category.TEST_FAILURE, Severity.ERROR, null);
        // Contract: the summary line Maven prints, with one failing test on both sides.
        var baseSummary = new Diagnostic(null, null, null, "Tests run: 5, Failures: 1, Errors: 0, Skipped: 0",
                Category.TEST_FAILURE, Severity.ERROR, null);
        var planSummary = new Diagnostic(null, null, null, "Tests run: " + (5 + Generators.integers(1, 40).next())
                + ", Failures: 1, Errors: 0, Skipped: 0", Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failingBuild(List.of(located, planSummary)))
                .baseDiagnostics(List.of(located, baseSummary)).build();

        settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("one failing test of a summary beside one proven test",
                () -> assertEquals(1, rows.size(), "one row is written for the red"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"));
    }

    /**
     * Contract: the lines Maven 3.9 and surefire 3.5.2 print for one test that ends with an exception. The form is
     * that of {@code maven-failure-epilogue.log} of pm-core with the result marker and the section of an erroring test;
     * no log below {@code ported/build} records an erroring test.
     */
    private static ParsedBuild erroringMavenRun(String classTime, String testTime, int testsRun) {
        return MavenOutputParser.parse("""
                [INFO] Building Core Engine 1.0-SNAPSHOT
                [INFO] Running probe.b.BTest
                [ERROR] Tests run: %3$d, Failures: 0, Errors: 1, Skipped: 0, Time elapsed: %1$s s <<< ERROR! \
                -- in probe.b.BTest
                [ERROR] probe.b.BTest.breaks -- Time elapsed: %2$s s  <<< ERROR!
                java.lang.IllegalStateException: no connection
                [INFO] Results:
                [ERROR] Errors:
                [ERROR]   BTest.breaks:14 » IllegalState no connection
                [ERROR] Tests run: %3$d, Failures: 0, Errors: 1, Skipped: 0
                [INFO] BUILD FAILURE
                [ERROR] Failed to execute goal org.apache.maven.plugins:maven-surefire-plugin:3.5.2:test \
                (default-test) on project b: There are test failures.
                """.formatted(classTime, testTime, testsRun));
    }

    @Test
    @DisplayName("the same erroring Maven test of a second run is proven by its own line and gets its baseline_red row")
    void sameErroringMavenTestInASecondRunIsBaselineRed() {
        var baseRun = erroringMavenRun(RECORDED_CLASS_TIME, RECORDED_TEST_TIME, 1);
        var plan = erroringMavenRun(otherMavenTime(), otherMavenTime(), 1 + Generators.integers(1, 40).next());
        var input = inputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("the second run of one erroring Maven test",
                () -> assertEquals(1, assertInstanceOf(TestCounts.Measured.class, plan.testCounts(),
                        "the second run measured its tests").failed(), "the erroring test is a failing test"),
                () -> assertTrue(plan.diagnostics().stream()
                                .noneMatch(diagnostic -> diagnostic.file() != null
                                        && diagnostic.category() == Category.TEST_FAILURE),
                        "the parser filed no located test failure"),
                () -> assertEquals(1, rows.size(), "one row is written for the red"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"));
    }

    /** Contract: the located compile error recorded in {@code gradle-failure-real.log} of pm-core, which is filed. */
    private static final String OLD_COMPILE_ERROR = """
            /Users/dev/project/src/main/java/com/example/api/GenshinService.java:45: error: cannot find symbol
                private Logger logger = LoggerFactory.getLogger(GenshinService.class);
                        ^
              symbol:   class Logger
              location: class com.example.api.GenshinService
            """;

    /** Contract: a compile error javac prints whose text is in no pattern of the Gradle parser, so it is not filed. */
    private static final String UNFILED_COMPILE_ERROR = """
            /Users/dev/project/src/main/java/com/example/api/Repository.java:12: error: missing return statement
                }
                ^
            """;

    /** Contract: the test lines recorded in {@code gradle-test-failure-real.log} of pm-core, without the frames. */
    private static final String OLD_FAILING_TESTS = """
            GenshinServiceTest > testGetCharacterById() FAILED
                org.opentest4j.AssertionFailedError: expected: <Diluc> but was: <null>

            GenshinServiceTest > testCalculateDamage() FAILED
                java.lang.NullPointerException: Cannot invoke method on null object

            5 tests completed, 2 failed
            """;

    /**
     * Contract: the lines Gradle 9.8.1 prints around the output of its failed tasks, as recorded on 2026-12-24 with
     * {@code --continue}: one section and one report block per task.
     */
    private static ParsedBuild failingGradleTasks(Map<String, String> outputByTask) {
        var log = new StringBuilder();
        outputByTask.forEach((task, output) -> log.append("> Task ").append(task).append(" FAILED\n").append(output)
                .append('\n'));
        log.append(outputByTask.size() == 1 ? "FAILURE: Build failed with an exception.\n\n"
                : "FAILURE: Build completed with " + outputByTask.size() + " failures.\n\n");
        var number = 0;
        for (var task : outputByTask.keySet()) {
            number++;
            if (outputByTask.size() > 1) {
                log.append(number).append(": Task failed with an exception.\n-----------\n");
            }
            log.append("* What went wrong:\nExecution failed for task '").append(task).append("'.\n\n");
        }
        return GradleOutputParser.parse(log.append("BUILD FAILED in 9s\n").toString());
    }

    private static Map<String, String> tasks(String... tasksAndOutputs) {
        var tasks = new LinkedHashMap<String, String>();
        for (var index = 0; index < tasksAndOutputs.length; index += 2) {
            tasks.put(tasksAndOutputs[index], tasksAndOutputs[index + 1]);
        }
        return tasks;
    }

    private void assertFailedRowWithoutProof(Outcome outcome, String reason) {
        var rows = rows();
        assertAll("the failed row of a red the base does not explain",
                () -> assertEquals(1, rows.size(), "one failed build row is recorded"),
                () -> assertEquals(Kind.BUILD, rows.getFirst().kind(), "the row is a failed build row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.FAILED, rows.getFirst().outcome(),
                        "the row carries the failed outcome"),
                () -> assertNull(rows.getFirst().baseline(), "no baseline proof is recorded"),
                () -> assertTrue(report(outcome).contains(reason), "the report says why the base explains no red"));
    }

    // Contract: the two lines Gradle 9.8.1 printed on 2026-12-24 with --continue and with --stacktrace.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "1: Task failed with an exception.",
            "org.gradle.api.tasks.TaskExecutionException: Execution failed for task ':x'."})
    @DisplayName("a line that names no failure explains no red, whatever its form")
    void lineThatNamesNoFailureExplainsNoRed(String line) {
        var unnamed = new Diagnostic(null, null, null, line, Category.TEST_FAILURE, Severity.ERROR, null);
        var input = inputBuilder(failingBuild(List.of(unnamed))).baseDiagnostics(List.of(unnamed)).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, GENERIC_RESULT_LINES_ONLY);
    }

    @Test
    @DisplayName("an old compile error beside a new one the parser does not file gets no baseline_red row")
    void unfiledCompileErrorBesideAnOldOneIsNoBaselineRed() {
        var baseRun = failingGradleTasks(tasks(":compileJava", OLD_COMPILE_ERROR + "1 error\n"));
        var plan = failingGradleTasks(tasks(":compileJava",
                OLD_COMPILE_ERROR + UNFILED_COMPILE_ERROR + "2 errors\n"));
        var input = gradleInputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, NOT_EVERY_FAILURE_FILED);
    }

    @Test
    @DisplayName("an unfiled compile error of a second task of a --continue build gets no baseline_red row")
    void unfiledCompileErrorOfASecondTaskIsNoBaselineRed() {
        var baseRun = failingGradleTasks(tasks(":app:compileJava", OLD_COMPILE_ERROR + "1 error\n",
                ":lib:compileJava", OLD_COMPILE_ERROR.replace("GenshinService.java", "Library.java") + "1 error\n"));
        var plan = failingGradleTasks(tasks(":app:compileJava", OLD_COMPILE_ERROR + "1 error\n",
                ":lib:compileJava", UNFILED_COMPILE_ERROR + "1 error\n"));
        var input = gradleInputBuilder(plan).footprintModules(List.of(ModuleInput.gradle("app")))
                .baseDiagnostics(baseRun.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, NOT_EVERY_FAILURE_FILED);
    }

    @Test
    @DisplayName("old failing tests beside a failing task whose findings are not filed get no baseline_red row")
    void unfiledTaskBesideOldFailingTestsIsNoBaselineRed() {
        var baseRun = failingGradleTasks(tasks(":test", OLD_FAILING_TESTS, ":styleCheck", RECORDED_FINDING + "\n"));
        var plan = failingGradleTasks(tasks(":test", OLD_FAILING_TESTS, ":styleCheck",
                RECORDED_FINDING.replace("Foo.java", "Bar.java") + "\n"));
        var input = gradleInputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, NOT_EVERY_FAILURE_FILED);
    }

    @Test
    @DisplayName("old compile errors and old failing tests that are all filed keep their baseline_red row")
    void filedGradleFailuresOfTwoTasksAreBaselineRed() {
        var failures = tasks(":compileIntegrationJava", OLD_COMPILE_ERROR + "1 error\n", ":test", OLD_FAILING_TESTS);
        var baseRun = failingGradleTasks(failures);
        var plan = failingGradleTasks(failures);
        var input = gradleInputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("two failed tasks whose failures are all filed",
                () -> assertEquals(1, rows.size(), "one row is written for the red"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"));
    }

    @Test
    @DisplayName("the recorded Gradle compile failure with two errors on both sides keeps its baseline_red row")
    void recordedGradleCompileFailureIsBaselineRed() {
        // Contract: the two located errors, the warning and the count lines of gradle-failure-real.log of pm-core.
        var output = OLD_COMPILE_ERROR + """

                /Users/dev/project/src/main/java/com/example/api/GenshinService.java:50: error: incompatible types: \
                String cannot be converted to int
                    int count = "abc";
                                ^
                /Users/dev/project/src/main/java/com/example/api/Repository.java:78: warning: [deprecation] \
                oldMethod() in BaseRepository has been deprecated
                2 errors
                1 warning
                """;
        var baseRun = failingGradleTasks(tasks(":compileJava", output));
        var plan = failingGradleTasks(tasks(":compileJava", output));
        var input = gradleInputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        settle(step(input), Fate.FAILED);

        var rows = rows();
        assertAll("the recorded compile failure on both sides",
                () -> assertEquals(1, rows.size(), "one row is written for the red"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"));
    }

    /** Contract: the lines Maven and surefire print for a module with one failing test, with its count line. */
    private static String mavenFailingTest(String test, int testsRun) {
        return """
                [INFO] --- surefire:3.7.0:test (default-test) @ %3$s ---
                [ERROR] probe.%1$s -- Time elapsed: 0.087 s <<< FAILURE!
                org.opentest4j.AssertionFailedError: expected: <1> but was: <2>
                [ERROR] Tests run: %2$d, Failures: 1, Errors: 0, Skipped: 0
                """.formatted(test, testsRun, test.substring(0, test.indexOf('.')));
    }

    /**
     * Contract: the goal lines Maven printed under --fail-at-end for modules that fail in one goal, as recorded on
     * 2026-12-23 (surefire) and 2026-12-25 (the compiler); they are equal in their first 100 characters.
     */
    private static ParsedBuild failingMavenModules(String goal, String ending, String failures, String... projects) {
        var log = new StringBuilder("[INFO] Building Core Engine 1.0-SNAPSHOT\n").append(failures)
                .append("[INFO] BUILD FAILURE\n");
        for (var project : projects) {
            log.append("[ERROR] Failed to execute goal org.apache.maven.plugins:").append(goal).append(" on project ")
                    .append(project).append(": ").append(ending).append('\n');
        }
        return MavenOutputParser.parse(log.toString());
    }

    private static final String SUREFIRE_GOAL = "maven-surefire-plugin:3.7.0:test (default-test)";

    private static final String TEST_FAILURES = "There are test failures.";

    private void assertBaselineRedRow() {
        var rows = rows();
        assertAll("the row of a red the base explains",
                () -> assertEquals(1, rows.size(), "one row is written for the red"),
                () -> assertEquals(Kind.BASELINE_RED, rows.getFirst().kind(), "the row is a baseline_red row"));
    }

    @Test
    @DisplayName("the same failing tests of two Maven modules on both sides get a baseline_red row")
    void failingTestsOfTwoMavenModulesAreBaselineRed() {
        var failures = mavenFailingTest("a.ATest.fails", 13) + mavenFailingTest("b.BTest.fails", 17);
        var baseRun = failingMavenModules(SUREFIRE_GOAL, TEST_FAILURES, failures, "a", "b");
        var plan = failingMavenModules(SUREFIRE_GOAL, TEST_FAILURES, failures, "a", "b");
        var input = inputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    @Test
    @DisplayName("the same compile errors of two Maven modules on both sides get a baseline_red row")
    void compileErrorsOfTwoMavenModulesAreBaselineRed() {
        var goal = "maven-compiler-plugin:3.16.0:compile (default-compile)";
        var failures = """
                [ERROR] /w/a/src/main/java/p/A.java:[1,39] cannot find symbol
                [ERROR] /w/b/src/main/java/p/B.java:[1,51] cannot find symbol
                """;
        var baseRun = failingMavenModules(goal, "Compilation failure", failures, "a", "b");
        var plan = failingMavenModules(goal, "Compilation failure", failures, "a", "b");
        var input = inputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    @Test
    @DisplayName("a second Maven module that fails on the plan side alone with a new test gets no baseline_red row")
    void newFailingTestOfASecondMavenModuleIsNoBaselineRed() {
        var old = mavenFailingTest("a.ATest.fails", 13);
        var baseRun = failingMavenModules(SUREFIRE_GOAL, TEST_FAILURES, old, "a");
        var plan = failingMavenModules(SUREFIRE_GOAL, TEST_FAILURES, old + mavenFailingTest("b.BTest.fails", 17), "a", "b");
        var input = inputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, "plan-caused diagnostics: ");
    }

    @Test
    @DisplayName("a second Maven module whose test process crashed gets no baseline_red row")
    void crashedTestProcessOfASecondMavenModuleIsNoBaselineRed() {
        var crash = "The forked VM terminated without properly saying goodbye. VM crash or System.exit called?";
        var old = mavenFailingTest("a.ATest.fails", 13);
        var baseRun = failingMavenModules(SUREFIRE_GOAL, TEST_FAILURES, old, "a");
        var plan = failingMavenModules(SUREFIRE_GOAL, TEST_FAILURES, old
                + "[ERROR] Failed to execute goal org.apache.maven.plugins:" + SUREFIRE_GOAL + " on project a: "
                + TEST_FAILURES + "\n[ERROR] Failed to execute goal org.apache.maven.plugins:" + SUREFIRE_GOAL
                + " on project b: " + crash + "\n");
        var input = inputBuilder(plan).baseDiagnostics(baseRun.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, "plan-caused diagnostics: ");
    }

    /** Contract: the two failing tests recorded in {@code npm-jest-test-failure.log} of pm-core, without the source. */
    private static final String JEST_FAILURES = """
             FAIL  src/components/__tests__/Button.test.tsx
              ● Button › should call onClick when clicked

                expect(received).toHaveBeenCalledTimes(expected)
                at Object.<anonymous> (src/components/__tests__/Button.test.tsx:17:25)

             FAIL  src/utils/__tests__/validator.test.ts
              ● validator › should validate email format

                expect(received).toBe(expected) // Object.is equality
                at Object.<anonymous> (src/utils/__tests__/validator.test.ts:13:43)

             PASS  src/services/__tests__/api.test.ts

            """;

    /** Contract: the summary recorded in {@code npm-jest-test-failure.log} of pm-core. */
    private static final String JEST_SUMMARY = """
            Test Suites: 2 failed, 1 passed, 3 total
            Tests:       2 failed, 5 passed, 7 total
            """;

    private ChangeLedgerRowStep.GateInput npmInput(ParsedBuild parsed, ParsedBuild base) {
        budgetKey = "npm:" + gateKind;
        return inputBuilder(parsed).footprintModules(List.of(ModuleInput.jest("web", "src/app.test.ts")))
                .discoveredModules(List.of(discoveredModule("web", "npm", "web/package.json")))
                .baseDiagnostics(base.diagnostics()).build();
    }

    @Test
    @DisplayName("the recorded Jest failure on both sides gets a baseline_red row")
    void recordedJestFailureIsBaselineRed() {
        var baseRun = JestOutputParser.parse(JEST_FAILURES + JEST_SUMMARY);
        var plan = JestOutputParser.parse(JEST_FAILURES + JEST_SUMMARY);
        var input = npmInput(plan, baseRun);

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    // Contract: what Jest prints for a failure that leaves no block of its own.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "Jest: \"global\" coverage threshold for lines (80%) not met: 75%",
            "Test Suites: 1 failed, 1 total",
            "✖ 1 problem (1 error, 0 warnings)"})
    @DisplayName("an old Jest failure beside one the parser does not file gets no baseline_red row")
    void unfiledFailureBesideOldJestFailuresIsNoBaselineRed(String unfiled) {
        var baseRun = JestOutputParser.parse(JEST_FAILURES + JEST_SUMMARY);
        var plan = JestOutputParser.parse(JEST_FAILURES + unfiled + "\n\n" + JEST_SUMMARY);
        var input = npmInput(plan, baseRun);

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, NOT_EVERY_FAILURE_FILED);
    }

    /**
     * Recorded: what Jest 30.5.2 printed when {@code afterAll} threw: it prints {@code ● Console} and then
     * {@code ● Test suite failed to run} inside one {@code FAIL} suite although its tests ran.
     */
    private static final String CONSOLE_BEFORE_SUITE_FAILURE = """
            FAIL src/a.test.js
              ● Console

                console.log
                  hello

                  at Object.log (src/a.test.js:1:9)

              ● Test suite failed to run

                Error: afterAll failed

                  at Object.afterAll (src/a.test.js:5:13)

            Test Suites: 1 failed, 1 total
            Tests:       1 passed, 1 total
            """;

    @Test
    @DisplayName("a suite whose afterAll throws is not examined although its tests ran; it gives no baseline_red row")
    void consoleBeforeSuiteFailureIsNoBaselineRed() {
        var baseRun = JestOutputParser.parse(CONSOLE_BEFORE_SUITE_FAILURE);
        var plan = JestOutputParser.parse(CONSOLE_BEFORE_SUITE_FAILURE);
        var input = moduleTestsInput(plan, baseRun);

        var outcome = settle(step(input), Fate.FAILED);

        assertAll("the suite that failed to run",
                () -> assertEquals(new TestCounts.Measured(1, 0, 0, 1, null), plan.testCounts(),
                        "the log states that one test ran"),
                () -> assertEquals(ExaminedPopulation.Unknown.INSTANCE, plan.examinedPopulation(),
                        "a suite that failed to run is not examined"),
                () -> assertFailedRowWithoutProof(outcome, "population UNKNOWN"));
    }

    /**
     * Recorded: the log of {@code npm test --workspace web} of npm 11.21.3 with Jest 30.5.2 on 2026-12-27, without the
     * source Jest prints below a failure and with the directory of the probe shortened.
     */
    private static final String NPM_WORKSPACE_TEST = """

            > web@1.0.0 test
            > jest

            FAIL src/a.test.js
              ● adds

                expect(received).toBe(expected) // Object.is equality

                Expected: 3
                Received: 2

                  at Object.toBe (src/a.test.js:1:36)

            FAIL src/c.test.js
              ● also fails

                expect(received).toBe(expected) // Object.is equality

                Expected: 3
                Received: 2

                  at Object.toBe (src/c.test.js:1:38)

            Test Suites: 2 failed, 1 passed, 3 total
            Tests:       2 failed, 1 todo, 2 passed, 5 total
            Snapshots:   0 total
            Time:        1.304 s
            Ran all test suites.
            npm error Lifecycle script `test` failed with error:
            npm error code 1
            npm error path /home/dev/probe/packages/web
            npm error workspace web@1.0.0
            npm error location /home/dev/probe/packages/web
            npm error command failed
            npm error command sh -c jest
            """;

    private ChangeLedgerRowStep.GateInput moduleTestsInput(ParsedBuild parsed, ParsedBuild base) {
        gateKind = "module-tests";
        budgetKey = "npm:module-tests@web";
        return inputBuilder(parsed).footprintModules(List.of(ModuleInput.jest("web", "src/app.test.js")))
                .discoveredModules(List.of(discoveredModule("web", "npm", "web/package.json")))
                .derived(derivedOf("web")).selection(wholeTree().moduleScope("web").build())
                .baseDiagnostics(base.diagnostics()).build();
    }

    @Test
    @DisplayName("the recorded red of the shipped npm module test on both sides gets a baseline_red row")
    void recordedNpmModuleTestIsBaselineRed() {
        var baseRun = JestOutputParser.parse(NPM_WORKSPACE_TEST);
        var plan = JestOutputParser.parse(NPM_WORKSPACE_TEST);
        var input = moduleTestsInput(plan, baseRun);

        settle(step(input), Fate.FAILED);

        assertAll("the recorded red of npm test --workspace",
                () -> assertEquals(Optional.of(NpmTool.JEST), NpmTool.of(NPM_WORKSPACE_TEST),
                        "the log is handed to the Jest parser as before"),
                () -> assertEquals(TestCounts.from(2, 2, 1, null), plan.testCounts(), "the red run is measured"),
                this::assertBaselineRedRow);
    }

    // Contract: the controls of the recorded log, a second block of npm and a dependency npm could not resolve.
    @ParameterizedTest(name = "{index}")
    @ValueSource(strings = {
            "npm error Lifecycle script `test` failed with error:\nnpm error code 1\n",
            "npm error code ERESOLVE\nnpm error ERESOLVE unable to resolve dependency tree\n"})
    @DisplayName("an npm error that no failing Jest run stands for leaves the red of the module test a failed row")
    void npmErrorWithoutItsJestRunIsNoBaselineRed(String npmError) {
        var baseRun = JestOutputParser.parse(NPM_WORKSPACE_TEST);
        var plan = JestOutputParser.parse(NPM_WORKSPACE_TEST + npmError);
        var input = moduleTestsInput(plan, baseRun);

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, NOT_EVERY_FAILURE_FILED);
    }

    // Recorded: the Tests: line of Jest 30.5.2 on 2026-12-27 for a passing run that holds a to-do test.
    @Test
    @DisplayName("a passing npm module test with a todo test gets its fresh row")
    void passingNpmModuleTestWithATodoIsFresh() {
        var passing = JestOutputParser.parse("""
                PASS src/a.test.js
                PASS src/b.test.js
                Test Suites: 2 passed, 2 total
                Tests:       1 todo, 3 passed, 4 total
                """);
        var input = moduleTestsInput(passing, passing);

        settle(step(input), Fate.SUCCEEDED);

        var rows = rows();
        assertAll("the fresh row of a run with a todo test",
                () -> assertEquals(TestCounts.from(3, 0, 1, null), passing.testCounts(), "the passing run is measured"),
                () -> assertEquals(1, rows.size(), "the passing run stamps its row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.SUCCEEDED, rows.getFirst().outcome(),
                        "the row is the fresh row of the gate"));
    }

    // Recorded: the header Jest 30.5.2 printed on 2026-12-27 for a suite that ran longer than five seconds.
    @Test
    @DisplayName("the same failure of a slow Jest suite with two run times gets a baseline_red row")
    void slowJestSuiteWithAnotherRunTimeIsBaselineRed() {
        var log = """
                FAIL slow/s.test.js (5.444 s)
                  ● slow fail

                    expect(received).toBe(expected) // Object.is equality
                      at Object.toBe (slow/s.test.js:1:95)

                Test Suites: 1 failed, 1 total
                Tests:       1 failed, 1 total
                """;
        var baseRun = JestOutputParser.parse(log);
        var plan = JestOutputParser.parse(log.replace("5.444 s", "6.102 s"));
        budgetKey = "npm:verify";
        var input = inputBuilder(plan).gateKind("verify")
                .footprintModules(List.of(ModuleInput.jest("web", "slow/s.test.js")))
                .discoveredModules(List.of(discoveredModule("web", "npm", "web/package.json")))
                .baseDiagnostics(baseRun.diagnostics()).build();

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    static Stream<Arguments> npmLogsWithoutAPopulation() {
        return Stream.of(
                // Contract: the three errors and the count line recorded in npm-typescript-error-real.log of pm-core.
                Arguments.of("TypeScript", TypeScriptOutputParser.parse("""
                        packages/ui/src/components/Button.tsx(15,3): error TS2741: Property 'onClick' is missing.
                        packages/core/src/utils/validator.ts(42,10): error TS2322: Type 'null' is not assignable.
                        packages/core/src/index.ts(5,1): error TS2307: Cannot find module './missing'.

                        Found 3 errors in 3 files.
                        """)),
                // Contract: a file and the summary as the stylish formatter prints them.
                Arguments.of("ESLint", EslintOutputParser.parse("""
                        /home/dev/sample-app/src/App.tsx
                           8:1   error    'React' must be in scope when using JSX  react/react-in-jsx-scope
                          45:10  error    img elements must have an alt prop       jsx-a11y/alt-text

                        ✖ 2 problems (2 errors, 0 warnings)
                        """).build()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("npmLogsWithoutAPopulation")
    @DisplayName("a completely filed red of a tool that names no module is not explained under a gate that claims tests")
    void redWithoutAnExaminedPopulationIsNoBaselineRed(String tool, ParsedBuild parsed) {
        gateKind = "verify";
        var input = npmInput(parsed, parsed);

        var outcome = settle(step(input), Fate.FAILED);

        assertTrue(parsed.everyFailureFiled(), "the parser files every failure of the log");
        assertFailedRowWithoutProof(outcome, "population UNKNOWN");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("npmLogsWithoutAPopulation")
    @DisplayName("the same completely filed red of ESLint or TypeScript under the quality gate gets a baseline_red row")
    void redOfAGateWithoutTestsIsBaselineRedByTheScopeOfTheCommand(String tool, ParsedBuild parsed) {
        var input = npmInput(parsed, parsed);

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    @Test
    @DisplayName("a quality gate scoped to the one module its row names gets its baseline_red row")
    void scopedQualityGateTheRowStatesIsBaselineRed() {
        budgetKey = "npm:quality-gate@web";
        var parsed = eslintRed();
        var input = inputBuilder(parsed).footprintModules(List.of(ModuleInput.jest("web", null)))
                .discoveredModules(List.of(discoveredModule("web", "npm", "web/package.json")))
                .derived(derivedOf("web")).selection(wholeTree().moduleScope("web").build())
                .baseDiagnostics(parsed.diagnostics()).build();

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    /** Contract: a file and the summary as the stylish formatter of ESLint prints them. */
    private static ParsedBuild eslintRed() {
        return EslintOutputParser.parse("""
                /home/dev/sample-app/src/App.tsx
                   8:1   error    'React' must be in scope when using JSX  react/react-in-jsx-scope
                  45:10  error    img elements must have an alt prop       jsx-a11y/alt-text

                ✖ 2 problems (2 errors, 0 warnings)
                """).build();
    }

    @Test
    @DisplayName("a new ESLint finding beside an old one is plan-caused under the quality gate")
    void newFindingOfAGateWithoutTestsIsPlanCaused() {
        var baseRun = eslintRed();
        // Contract: the same file with a third row and its summary.
        var plan = EslintOutputParser.parse("""
                /home/dev/sample-app/src/App.tsx
                   8:1   error    'React' must be in scope when using JSX  react/react-in-jsx-scope
                  45:10  error    img elements must have an alt prop       jsx-a11y/alt-text
                  51:3   error    'state' is assigned a value but never used  no-unused-vars

                ✖ 3 problems (3 errors, 0 warnings)
                """).build();
        var input = npmInput(plan, baseRun);

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, "plan-caused diagnostics: 1");
    }

    // Contract: the scopes and footprints for which the command of a gate without tests does not cover the footprint,
    // each with the word of the report that names why.
    static Stream<Arguments> uncoveredQualityGates() {
        var web = ModuleInput.jest("web", "src/app.test.ts");
        return Stream.of(
                Arguments.of("a command scoped to another module", List.of(web), "api", derivedOf("api"),
                        "population MISSING_MODULES"),
                Arguments.of("a command scoped to one of two modules", List.of(web, ModuleInput.jest("api", null)),
                        "web", derivedOf("web"), "population MISSING_MODULES"),
                Arguments.of("a scope the row does not state", List.of(web), "web", derivedOf(),
                        "do not state that scope"),
                Arguments.of("a scope beside another module in the row", List.of(web), "web", derivedOf("web", "api"),
                        "do not state that scope"));
    }

    @Test
    @DisplayName("an npm run is asked for the npm modules alone, not the Maven module of the footprint")
    void npmRunIsNotAskedForTheMavenModules() {
        budgetKey = "npm:quality-gate";
        var input = inputBuilder(passingBuild())
                .footprintModules(List.of(ModuleInput.maven("mod/core", "Core Engine"),
                        ModuleInput.jest("web", "src/app.test.ts")))
                .discoveredModules(List.of(discoveredModule("wire", "npm", "wire/package.json")))
                .build();

        settle(step(input), Fate.SUCCEEDED);

        var rows = rows();
        assertAll("the npm run's own part",
                () -> assertEquals(1, rows.size(), "the npm run stamps its row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.SUCCEEDED, rows.getFirst().outcome(),
                        "the row is the fresh row of the npm run"),
                () -> assertEquals("npm", rows.getFirst().buildSystem(), "the row names the npm build system"));
    }

    @Test
    @DisplayName("two jobs of one gate at one tree each keep their row")
    void twoJobsOfOneGateKeepTheirRows() {
        var tree = digest();
        var shared = derived();
        var mavenInput = inputBuilder(passingBuild()).worktreeSha(tree).derived(shared)
                .footprintModules(List.of(ModuleInput.maven("mod/core", "Core Engine"))).build();
        var npmInput = inputBuilder(passingBuild()).worktreeSha(tree).derived(shared)
                .footprintModules(List.of(ModuleInput.jest("web", "src/app.test.ts"))).build();
        seedRunningJob();

        budgetKey = "maven:quality-gate";
        step(mavenInput).run(new SettlementStep.Settled(settled(Fate.SUCCEEDED), null));
        budgetKey = "npm:quality-gate";
        step(npmInput).run(new SettlementStep.Settled(settled(Fate.SUCCEEDED), null));

        var rows = rows();
        assertAll("one row per build system",
                () -> assertEquals(2, rows.size(), "two jobs of one gate leave two rows"),
                () -> assertEquals(List.of("maven", "npm"),
                        rows.stream().map(ChangeLedgerRecord::buildSystem).toList(),
                        "each row names its own build system"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("uncoveredQualityGates")
    @DisplayName("a red quality gate whose command does not cover the footprint stays a failed build row")
    void qualityGateThatDoesNotCoverTheFootprintIsNoBaselineRed(String name, List<ModuleInput> footprint,
            @Nullable String moduleScope, BuildRowMembers.Derived derived, String reason) {
        budgetKey = "npm:quality-gate";
        var parsed = eslintRed();
        var input = inputBuilder(parsed).footprintModules(footprint)
                .discoveredModules(List.of(discoveredModule("web", "npm", "web/package.json")))
                .derived(derived).selection(wholeTree().moduleScope(moduleScope).build())
                .baseDiagnostics(parsed.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, reason);
    }

    /**
     * Recorded: the findings ruff 0.17.8 printed below {@code src} on 2026-12-27 for
     * {@code python -m ruff check . --output-format=concise}, with their count.
     */
    private static final String RUFF_RED = """
            src/main.py:1:1: I001 [*] Import block is un-sorted or un-formatted
            src/main.py:1:8: F401 [*] `os` imported but unused
            src/main.py:2:8: F401 [*] `sys` imported but unused
            Found 3 errors.
            [*] 3 fixable with `--fix`.
            """;

    private ChangeLedgerRowStep.GateInput pythonQualityGate(ParsedBuild parsed, ParsedBuild base) {
        budgetKey = "pyproject:quality-gate";
        return inputBuilder(parsed).footprintModules(List.of(ModuleInput.pytest("lib", "tests/test_main.py")))
                .discoveredModules(List.of(discoveredModule("lib", "pyproject", "lib/pyproject.toml")))
                .baseDiagnostics(base.diagnostics()).build();
    }

    @Test
    @DisplayName("the same red of ruff below src gets a baseline_red row for a module whose tests are below tests")
    void ruffRedBelowTheSourceFolderIsBaselineRed() {
        var parsed = PyprojectOutputParser.parse(RUFF_RED);
        var input = pythonQualityGate(parsed, parsed);

        settle(step(input), Fate.FAILED);

        assertAll("the red of the shipped Python quality gate",
                () -> assertTrue(parsed.everyFailureFiled(), "the parser files every finding of ruff"),
                this::assertBaselineRedRow);
    }

    @Test
    @DisplayName("a new finding of ruff beside the old ones is plan-caused under the quality gate")
    void newRuffFindingIsPlanCaused() {
        var baseRun = PyprojectOutputParser.parse(RUFF_RED);
        var plan = PyprojectOutputParser.parse("src/new.py:3:1: E501 Line too long (120 > 88)\n"
                + RUFF_RED.replace("Found 3 errors.", "Found 4 errors."));
        var input = pythonQualityGate(plan, baseRun);

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, "plan-caused diagnostics: 1");
    }

    // Recorded: the line ruff 0.17.8 printed on 2026-12-27 for a tree without a finding.
    @Test
    @DisplayName("a passing Python quality gate gets its fresh row")
    void passingPythonQualityGateIsFresh() {
        var parsed = PyprojectOutputParser.parse("All checks passed!\n");
        var input = pythonQualityGate(parsed, parsed);

        settle(step(input), Fate.SUCCEEDED);

        var rows = rows();
        assertAll("the fresh row of a gate without tests",
                () -> assertEquals(1, rows.size(), "the passing gate stamps its row"),
                () -> assertEquals(ChangeLedgerRecord.Outcome.SUCCEEDED, rows.getFirst().outcome(),
                        "the row is the fresh row of the gate"));
    }

    @Test
    @DisplayName("a passing Python quality gate scoped to a module its row does not state gets no fresh row")
    void passingScopedQualityGateWithoutItsScopeInTheRowIsNotFresh() {
        budgetKey = "pyproject:quality-gate@lib";
        var parsed = PyprojectOutputParser.parse("All checks passed!\n");
        var input = inputBuilder(parsed).footprintModules(List.of(ModuleInput.pytest("lib", "tests/test_main.py")))
                .discoveredModules(List.of(discoveredModule("lib", "pyproject", "lib/pyproject.toml")))
                .selection(wholeTree().moduleScope("lib").build()).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        assertAll("a scope the row does not state",
                () -> assertTrue(rows().isEmpty(), "the row would claim more than the run covered"),
                () -> assertTrue(report(outcome).contains("do not state that scope"), "the report names the scope"));
    }

    /** Contract: a failing test, its place and the summary as pytest prints them. */
    private static final String PYTEST_RED = """
            FAILED src/test_main.py::test_foo - assert False
            ============ 1 failed, 5 passed in 2.10s ============
            """;

    /** Contract: the errors and the count line as mypy prints them. */
    private static final String MYPY_RED = """
            src/main.py:10: error: Incompatible types in assignment
            src/utils.py:25: error: Missing return statement
            Found 2 errors in 2 files (checked 5 source files)
            """;

    private ChangeLedgerRowStep.GateInput pythonInput(ParsedBuild parsed, ParsedBuild base) {
        budgetKey = "pyproject:" + gateKind;
        return inputBuilder(parsed).footprintModules(List.of(ModuleInput.pytest("lib", "src/test_main.py")))
                .discoveredModules(List.of(discoveredModule("lib", "pyproject", "lib/pyproject.toml")))
                .baseDiagnostics(base.diagnostics()).build();
    }

    @ParameterizedTest(name = "{index}")
    @ValueSource(strings = {PYTEST_RED, MYPY_RED + PYTEST_RED})
    @DisplayName("the same red of pytest, alone and beside mypy, gets a baseline_red row")
    void samePythonRedIsBaselineRed(String log) {
        var baseRun = PyprojectOutputParser.parse(log);
        var plan = PyprojectOutputParser.parse(log);
        var input = pythonInput(plan, baseRun);

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    @Test
    @DisplayName("a new failing test beside an old one gets no baseline_red row in a Python project")
    void newFailingPytestTestIsNoBaselineRed() {
        var baseRun = PyprojectOutputParser.parse(PYTEST_RED);
        var plan = PyprojectOutputParser.parse("FAILED src/test_main.py::test_new - assert 1 == 2\n"
                + PYTEST_RED.replace("1 failed", "2 failed"));
        var input = pythonInput(plan, baseRun);

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, "plan-caused diagnostics: 1");
    }

    // Contract: what ruff, mypy, pytest and pytest-cov print for a failure that is not filed.
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "Found 1 error.",
            "Found 1 error in 1 file (checked 5 source files)",
            "INTERNALERROR> Traceback (most recent call last):",
            "FAIL Required test coverage of 80% not reached. Total coverage: 75.00%"})
    @DisplayName("an old pytest failure beside one the parser does not file gets no baseline_red row")
    void unfiledFailureBesideAnOldPytestFailureIsNoBaselineRed(String unfiled) {
        var baseRun = PyprojectOutputParser.parse(PYTEST_RED);
        var plan = PyprojectOutputParser.parse(PYTEST_RED + unfiled + "\n");
        var input = pythonInput(plan, baseRun);

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, NOT_EVERY_FAILURE_FILED);
    }

    // Recorded: what pytest 9.2.0 printed on 2026-12-27 for a conftest.py it could not load, and nothing else.
    @Test
    @DisplayName("an old mypy error beside a pytest that dies in conftest.py on the plan's side gets a failed row")
    void pytestThatDiesInConftestIsNoBaselineRed() {
        var baseRun = PyprojectOutputParser.parse(MYPY_RED);
        var plan = PyprojectOutputParser.parse(MYPY_RED + """
                ImportError while loading conftest '/home/dev/probe/conftest.py'.
                conftest.py:1: in <module>
                    import nothere
                E   ModuleNotFoundError: No module named 'nothere'
                """);
        var input = pythonInput(plan, baseRun);

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, NOT_EVERY_FAILURE_FILED);
    }

    // Contract: the budget keys of a quality gate of each build system that is not npm, one no catalogue knows among
    // them, each with what its tool prints for a run that ended well.
    static Stream<Arguments> passingGatesOfOtherBuildSystems() {
        return Stream.of(
                Arguments.of("maven:quality-gate", passingBuild()),
                Arguments.of("gradle:quality-gate", GradleOutputParser.parse("""
                        > Task :app:compileJava

                        BUILD SUCCESSFUL in 4s
                        """)),
                Arguments.of("pyproject:quality-gate", PyprojectOutputParser.parse("All checks passed!\n")),
                Arguments.of("cargo:quality-gate", passingBuild()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("passingGatesOfOtherBuildSystems")
    @DisplayName("a passing quality gate of another build system gets its row from its own log or command scope")
    void passingGateOfAnotherBuildSystemGetsItsRow(String key, ParsedBuild parsed) {
        budgetKey = key;
        var input = inputBuilder(parsed).footprintModules(List.of(ModuleInput.jest("web", "src/app.test.ts")))
                .discoveredModules(List.of(discoveredModule("web", "npm", "web/package.json"))).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        var rows = rows();
        assertAll("a gate whose own build system has no module in the footprint",
                () -> assertTrue(report(outcome).contains("fresh build row stamped"),
                        "the step reports the fresh row"),
                () -> assertEquals(1, rows.size(), "the run gets its row"),
                () -> assertEquals(key.substring(0, key.indexOf(':')), rows.getFirst().buildSystem(),
                        "the row names the run's own build system"));
    }

    @Test
    @DisplayName("a red Maven quality gate over a footprint without a Maven module gets its baseline_red row")
    void redMavenGateOverNpmModulesIsBaselineRed() {
        budgetKey = "maven:quality-gate";
        var failure = diagnostic();
        var input = inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure))
                .footprintModules(List.of(ModuleInput.jest("web", "src/app.test.ts")))
                .discoveredModules(List.of(discoveredModule("web", "npm", "web/package.json"))).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertAll("the maven red over an npm-only footprint",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows().size(), "the baseline_red row is stamped"),
                () -> assertEquals(Kind.BASELINE_RED, rows().getFirst().kind(),
                        "the row is a baseline_red row of the maven run"));
    }

    @Test
    @DisplayName("a red npm quality gate over a footprint without an npm module gets its baseline_red row")
    void redNpmGateOverPythonModulesIsBaselineRed() {
        budgetKey = "npm:quality-gate";
        var parsed = eslintRed();
        var input = inputBuilder(parsed).baseDiagnostics(parsed.diagnostics())
                .footprintModules(List.of(ModuleInput.pytest("lib", "tests/test_main.py")))
                .discoveredModules(List.of(discoveredModule("lib", "pyproject", "lib/pyproject.toml"))).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertAll("the npm red over a Python-only footprint",
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertEquals(1, rows().size(), "the baseline_red row is stamped"),
                () -> assertEquals(Kind.BASELINE_RED, rows().getFirst().kind(),
                        "the row is a baseline_red row of the npm run"));
    }

    // Contract: a suite header of Jest, whose first path segment is the label of the footprint module.
    @Test
    @DisplayName("a passing quality gate scoped to another module gets no row, also where its log names the module")
    void passingGateScopedToAnotherModuleIsNotFresh() {
        budgetKey = "npm:quality-gate@api";
        var parsed = JestOutputParser.parse("PASS src/app.test.ts\nTests:       1 passed, 1 total\n");
        var input = inputBuilder(parsed).footprintModules(List.of(ModuleInput.jest("web", "src/app.test.ts")))
                .discoveredModules(List.of(discoveredModule("web", "npm", "web/package.json")))
                .derived(derivedOf("api")).selection(wholeTree().moduleScope("api").build()).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        assertAll("the scope of the command before the log",
                () -> assertEquals(ExaminedPopulation.of(List.of("src")), parsed.examinedPopulation(),
                        "the log names the label of the footprint module"),
                () -> assertTrue(rows().isEmpty(), "the command did not cover the footprint"),
                () -> assertTrue(report(outcome).contains("population MISSING_MODULES"),
                        "the report names the uncovered module"));
    }

    /**
     * Recorded: what npm 11.21.3 printed on 2026-12-28 before it ran a script that chains two tools, and the red of
     * ESLint 10.17.0 that ended the chain, with the directory of the probe shortened.
     */
    private static final String STOPPED_LINT = """

            > web@1.0.0 lint
            > eslint . && tsc --noEmit


            /home/dev/probe/packages/web/src/lint.js
              1:7  error  'unused' is assigned a value but never used  no-unused-vars

            ✖ 1 problem (1 error, 0 warnings)

            """;

    @Test
    @DisplayName("an old ESLint red that kept the type check from running gets no baseline_red row")
    void eslintRedThatEndedItsChainIsNoBaselineRed() {
        var parsed = EslintOutputParser.parse(STOPPED_LINT).build();
        var input = npmInput(parsed, parsed);

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, NOT_EVERY_FAILURE_FILED);
    }

    // Recorded: the error TypeScript 7.1.2 printed on 2026-12-28 behind the same command line.
    @Test
    @DisplayName("an old red of the type check that ended the same chain gets its baseline_red row")
    void redOfTheLastLinkIsBaselineRed() {
        var parsed = TypeScriptOutputParser.parse("""

                > web@1.0.0 lint
                > eslint . && tsc --noEmit

                src/t.ts(1,7): error TS2322: Type 'string' is not assignable to type 'number'.
                """);
        var input = npmInput(parsed, parsed);

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    @Test
    @DisplayName("an old Jest red that kept the type check from running gets no baseline_red row")
    void jestRedThatEndedItsChainIsNoBaselineRed() {
        var parsed = JestOutputParser.parse(NPM_WORKSPACE_TEST.replace("> jest\n", "> jest && tsc --noEmit\n"));
        var input = moduleTestsInput(parsed, parsed);

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, NOT_EVERY_FAILURE_FILED);
    }

    @Test
    @DisplayName("an old Jest red behind a build that ended well gets its baseline_red row")
    void jestRedBehindItsBuildIsBaselineRed() {
        var parsed = JestOutputParser.parse(NPM_WORKSPACE_TEST.replace("> jest\n", """
                > npm run build && jest


                > web@1.0.0 build
                > tsc --noEmit
                """));
        var input = moduleTestsInput(parsed, parsed);

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    /** Recorded: the block Jest 30.5.2 printed on 2026-12-28 for a suite that writes to the console. */
    private static final String CONSOLE_BLOCK = """
              ● Console

                console.warn
                  side effect

                  at Object.warn (src/a.test.js:1:29)

            """;

    @Test
    @DisplayName("the same failing test beside other console output on the plan's side gets its baseline_red row")
    void otherConsoleOutputIsNoFailureOfThePlan() {
        var baseRun = JestOutputParser.parse(NPM_WORKSPACE_TEST);
        var plan = JestOutputParser.parse(NPM_WORKSPACE_TEST.replace("  ● adds\n", CONSOLE_BLOCK + "  ● adds\n"));
        var input = moduleTestsInput(plan, baseRun);

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    /** Contract: the words of the report for a run that may not have reached every module. */
    private static final String STOPPED_EARLY = "may have ended before it reached every module";

    /** Contract: the module of the footprint, as the selection and the row name it. */
    private static final String MODIFIED_MODULE = "mod/core";

    private static BuildRowMembers.Derived derivedOf(String... modules) {
        return BuildRowMembers.Derived.builder().head(commit()).dirtyPaths(List.of()).testFiles(List.of())
                .failedTests(List.of()).modules(List.of(modules)).build();
    }

    // Contract: the notations of the gates that claim tests, each with a selection that leaves tests out and the word
    // of the report that names it.
    static Stream<Arguments> selectionsThatLeaveTestsOut() {
        return Stream.of("module-tests", "verify", "coverage", "integration-tests", "e2e").flatMap(gate -> Stream.of(
                Arguments.of(gate, "a test filter", wholeTree().testFilters(List.of("SomeTest")).build(), "SomeTest"),
                Arguments.of(gate, "a skipped-test property", wholeTree().skipTests(true).build(),
                        "skipped-test property"),
                Arguments.of(gate, "a switched-off test compilation", wholeTree().skipTestCompilation(true).build(),
                        "skipped-test property")));
    }

    @Test
    @DisplayName("the gates of the selection cases are the verbs that claim tests")
    void selectionCasesCoverEveryTestVerb() {
        var gates = Set.copyOf(selectionsThatLeaveTestsOut().map(arguments -> (String) arguments.get()[0]).toList());

        assertEquals(BuildLogParsers.TEST_VERBS, gates, "the cases cover exactly the verbs of TEST_VERBS");
    }

    @ParameterizedTest(name = "{0} with {1}")
    @MethodSource("selectionsThatLeaveTestsOut")
    @DisplayName("a passing gate whose selection left tests of a modified module out stamps no row")
    void passingRunWithoutItsTestsStampsNoRow(String gate, String name, TestScopeDivergence.Selection selection,
            String reason) {
        gateKind = gate;
        var input = inputBuilder(passingBuild()).selection(selection).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        assertAll(name,
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertTrue(rows().isEmpty(), "no fresh row is stamped for tests that did not run"),
                () -> assertTrue(report(outcome).contains(reason), "the report names what left the tests out"),
                () -> assertTrue(report(outcome).contains(MODIFIED_MODULE), "the report names the modified module"));
    }

    @ParameterizedTest(name = "{0} with {1}")
    @MethodSource("selectionsThatLeaveTestsOut")
    @DisplayName("a failing gate whose selection left tests of a modified module out gets a failed row and no proof")
    void failingRunWithoutItsTestsIsNoBaselineRed(String gate, String name, TestScopeDivergence.Selection selection,
            String reason) {
        gateKind = gate;
        var failure = diagnostic();
        var input = inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure)).selection(selection)
                .build();

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, reason);
    }

    private static ParsedBuild measuredPassingBuild() {
        return new ParsedBuild(List.of(), BuildStatus.SUCCESS, true, new TestCounts.Measured(2, 0, 0, 2, null), false,
                List.of(), ExaminedPopulation.of(List.of("Core Engine")));
    }

    private ChangeLedgerRowStep.GateInput.GateInputBuilder npmFootprint(ParsedBuild parsed) {
        return inputBuilder(parsed).footprintModules(List.of(ModuleInput.jest("web", "src/app.test.ts")))
                .discoveredModules(List.of(discoveredModule("web", "npm", "web/package.json")));
    }

    @ParameterizedTest(name = "{0} with {1}")
    @MethodSource("selectionsThatLeaveTestsOut")
    @DisplayName("a passing Maven run over npm modules alone gets a row only where no selection left tests out")
    void passingForeignRunWithoutItsTestsStampsNoRow(String gate, String name, TestScopeDivergence.Selection selection,
            String reason) {
        gateKind = gate;
        budgetKey = "maven:" + gate;
        var parsed = measuredPassingBuild();
        var leftOut = npmFootprint(parsed).selection(selection).build();
        var whole = npmFootprint(parsed).build();

        var outcome = settle(step(leftOut), Fate.SUCCEEDED);
        var rowsOfTheRestrictedRun = rows();
        step(whole).run(new SettlementStep.Settled(settled(Fate.SUCCEEDED), null));

        assertAll(name,
                () -> assertInstanceOf(SettlementStep.Outcome.Done.class, outcome, "the step completes done"),
                () -> assertTrue(rowsOfTheRestrictedRun.isEmpty(), "no row claims the tests that did not run"),
                () -> assertTrue(report(outcome).contains(reason), "the report names what left the tests out"),
                () -> assertEquals(1, rows().size(), "the same run without the selection leaves its row"));
    }

    @ParameterizedTest(name = "{0} with {1}")
    @MethodSource("selectionsThatLeaveTestsOut")
    @DisplayName("a failing Maven run over npm modules alone whose selection left tests out gets no proof")
    void failingForeignRunWithoutItsTestsIsNoBaselineRed(String gate, String name,
            TestScopeDivergence.Selection selection, String reason) {
        gateKind = gate;
        budgetKey = "maven:" + gate;
        var failure = diagnostic();
        var input = npmFootprint(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure))
                .selection(selection).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertFailedRowWithoutProof(outcome, reason);
    }

    /** Contract: the reactor of a Maven build with one located compile error, and the row of the module behind it. */
    private static ParsedBuild redReactor(String outcomeOfTheLastModule) {
        return MavenOutputParser.parse("""
                [INFO] Building Core Engine 1.0-SNAPSHOT                                  [1/2]
                [INFO] --- compiler:3.14.0:compile (default-compile) @ core-engine ---
                [INFO] Compiling 3 source files with javac
                [ERROR] COMPILATION ERROR :
                [ERROR] /src/App.java:[10,5] cannot find symbol
                [INFO] Reactor Summary for Engine 1.0-SNAPSHOT:
                [INFO]
                [INFO] Core Engine ........................................ FAILURE [  1.212 s]
                [INFO] Runtime ............................................ %s
                [INFO] BUILD FAILURE
                """.formatted(outcomeOfTheLastModule));
    }

    @Test
    @DisplayName("an old Maven red over npm modules alone is a proof only where the reactor reached every module")
    void foreignRedOfAStoppedReactorIsNoBaselineRed() {
        budgetKey = "maven:quality-gate";
        var stopped = redReactor("SKIPPED");
        var whole = redReactor("SUCCESS [  2.001 s]");

        var outcome = settle(step(npmFootprint(stopped).baseDiagnostics(stopped.diagnostics()).build()), Fate.FAILED);
        var rowsOfTheStoppedRun = rows();
        step(npmFootprint(whole).baseDiagnostics(whole.diagnostics()).build())
                .run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        assertAll("the red of a build system without a module in the footprint",
                () -> assertTrue(stopped.everyFailureFiled(), "the log of the stopped reactor files its failure"),
                () -> assertEquals(List.of(Kind.BUILD),
                        rowsOfTheStoppedRun.stream().map(ChangeLedgerRecord::kind).toList(),
                        "the stopped run gets a failed row and no proof"),
                () -> assertTrue(report(outcome).contains(STOPPED_EARLY), "the report names the early end"),
                () -> assertEquals(Kind.BASELINE_RED, rows().getLast().kind(),
                        "the run that reached every module gets its proof"));
    }

    @Test
    @DisplayName("an old Gradle red over npm modules alone is no proof, because Gradle ends at its first failed task")
    void foreignRedOfGradleIsNoBaselineRed() {
        budgetKey = "gradle:quality-gate";
        var parsed = failingGradleTasks(tasks(":app:compileJava", OLD_COMPILE_ERROR + "1 error\n"));
        var input = npmFootprint(parsed).baseDiagnostics(parsed.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertAll("the red of a Gradle build",
                () -> assertTrue(parsed.everyFailureFiled(), "the log files the failure of its one failed task"),
                () -> assertFailedRowWithoutProof(outcome, STOPPED_EARLY));
    }

    // Contract: what pytest prints for a file it could not collect; it runs no test then.
    @Test
    @DisplayName("an old pytest red over npm modules alone that ended at the collection is no proof")
    void foreignRedOfAnInterruptedPytestIsNoBaselineRed() {
        gateKind = "module-tests";
        budgetKey = "pyproject:module-tests";
        var parsed = PyprojectOutputParser.parse("""
                ERROR test/test_api.py
                !!!!!!!!!!!!!!!!!!!! Interrupted: 1 error during collection !!!!!!!!!!!!!!!!!!!!
                1 error in 0.12s
                """);
        var input = npmFootprint(parsed).baseDiagnostics(parsed.diagnostics()).build();

        var outcome = settle(step(input), Fate.FAILED);

        assertAll("the red of an interrupted run",
                () -> assertTrue(parsed.everyFailureFiled(), "the log files the error it states"),
                () -> assertFailedRowWithoutProof(outcome, STOPPED_EARLY));
    }

    // Contract: lines of passing runs that read like an early end, as Maven, a build started by a test and a script
    // print them.
    static Stream<Arguments> passingRunsThatQuoteAnEarlyEnd() {
        return Stream.of(
                Arguments.of("a line of a plugin behind a first reactor", "maven", MavenOutputParser.parse("""
                        [INFO] Building Core Engine 1.0-SNAPSHOT
                        [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                        [INFO] Reactor Summary for Engine 1.0-SNAPSHOT:
                        [INFO] Core Engine ........................................ SUCCESS [  1.2 s]
                        [INFO] BUILD SUCCESS
                        [INFO] licence check ...................................... SKIPPED
                        [INFO] BUILD SUCCESS
                        """)),
                Arguments.of("a build that a test started and that was to fail", "maven", MavenOutputParser.parse("""
                        [INFO] Building Core Engine 1.0-SNAPSHOT
                        [INFO] Reactor Summary for Fixture 1.0:
                        [INFO] first .............................................. FAILURE [  0.1 s]
                        [INFO] second ............................................. SKIPPED
                        [INFO] BUILD FAILURE
                        [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                        [INFO] BUILD SUCCESS
                        """)),
                Arguments.of("a note of a script", "pyproject",
                        PyprojectOutputParser.parse("!!! note: the cache is cold\nAll checks passed!\n")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("passingRunsThatQuoteAnEarlyEnd")
    @DisplayName("a passing run over npm modules alone did not stop early, whatever its log quotes")
    void passingForeignRunDidNotStopEarly(String name, String buildSystem, ParsedBuild parsed) {
        budgetKey = buildSystem + ":quality-gate";

        settle(step(npmFootprint(parsed).build()), Fate.SUCCEEDED);

        assertAll(name,
                () -> assertTrue(parsed.mayHaveStoppedEarly(), "the log alone reads like an early end"),
                () -> assertEquals(List.of(List.of()), rows().stream().map(ChangeLedgerRecord::modules).toList(),
                        "the run reached its end and gets its row"));
    }

    @Test
    @DisplayName("a Maven quality gate scoped to a module over npm modules alone gets no row that hides the scope")
    void foreignRunOfAnUnstatedScopeStampsNoRow() {
        budgetKey = "maven:quality-gate";
        var oneModule = wholeTree().moduleScope(MODIFIED_MODULE).build();
        var hidden = npmFootprint(passingBuild()).selection(oneModule).build();
        var stated = npmFootprint(passingBuild()).selection(oneModule).derived(derivedOf(MODIFIED_MODULE)).build();

        var outcome = settle(step(hidden), Fate.SUCCEEDED);
        var rowsOfTheHiddenScope = rows();
        step(stated).run(new SettlementStep.Settled(settled(Fate.SUCCEEDED), null));

        assertAll("the scope of a run without a module in the footprint",
                () -> assertTrue(rowsOfTheHiddenScope.isEmpty(), "no row claims the whole tree for one module"),
                () -> assertTrue(report(outcome).contains(MODIFIED_MODULE), "the report names the scope of the run"),
                () -> assertEquals(List.of(List.of(MODIFIED_MODULE)),
                        rows().stream().map(ChangeLedgerRecord::modules).toList(),
                        "the run whose row states the scope gets it"));
    }

    @Test
    @DisplayName("an old red of a stopped reactor that examined the footprint module keeps its baseline_red row")
    void stoppedReactorThatExaminedTheFootprintIsBaselineRed() {
        budgetKey = "maven:quality-gate";
        var parsed = redReactor("SKIPPED");
        var input = inputBuilder(parsed).baseDiagnostics(parsed.diagnostics()).build();

        settle(step(input), Fate.FAILED);

        assertBaselineRedRow();
    }

    @Test
    @DisplayName("a gate that claims no tests is stamped whatever the selection of its run")
    void gateWithoutTestsIgnoresTheSelection() {
        var input = inputBuilder(passingBuild()).selection(wholeTree().skipTests(true).build()).build();

        settle(step(input), Fate.SUCCEEDED);

        assertEquals(1, rows().size(), "the quality gate runs no tests to leave out");
    }

    @Test
    @DisplayName("a run scoped to the module its row names is stamped, also beside another modified module")
    void scopeTheRowStatesIsNoDivergence() {
        gateKind = "verify";
        // Contract: a run scoped with -pl and -am, whose log names the module it builds beside the one it is scoped to.
        var parsed = MavenOutputParser.parse("""
                [INFO] Building Other Module 1.0-SNAPSHOT
                [INFO] Building Core Engine 1.0-SNAPSHOT
                [INFO] Tests run: 2, Failures: 0, Errors: 0, Skipped: 0
                [INFO] BUILD SUCCESS
                """);
        var input = inputBuilder(parsed).derived(derivedOf(MODIFIED_MODULE))
                .footprintModules(List.of(ModuleInput.maven(MODIFIED_MODULE, "Core Engine"),
                        ModuleInput.maven("mod/other", "Other Module")))
                .selection(wholeTree().moduleScope(MODIFIED_MODULE).build()).build();

        settle(step(input), Fate.SUCCEEDED);

        var rows = rows();
        assertAll("the row of a scoped run",
                () -> assertEquals(1, rows.size(), "the scoped run stamps its row"),
                () -> assertEquals(List.of(MODIFIED_MODULE), rows.getFirst().modules(), "the row states the scope"));
    }

    @Test
    @DisplayName("a run scoped to the module its row names is still not stamped when a filter left tests out")
    void statedScopeDoesNotCoverAFilter() {
        gateKind = "verify";
        var input = inputBuilder(passingBuild()).derived(derivedOf(MODIFIED_MODULE))
                .selection(wholeTree().moduleScope(MODIFIED_MODULE).testFilters(List.of("SomeTest")).build()).build();

        settle(step(input), Fate.SUCCEEDED);

        assertTrue(rows().isEmpty(), "the stated scope does not state the filter");
    }

    // Contract: the modules a row names that do not state a run scoped to mod/core or to mod/other, for a gate that
    // claims tests and for one that claims none.
    static Stream<Arguments> unstatedScopes() {
        return Stream.of("verify", "quality-gate").flatMap(gate -> Stream.of(
                Arguments.of("a whole-tree row", gate, derivedOf(), MODIFIED_MODULE),
                Arguments.of("a row of two modules", gate, derivedOf(MODIFIED_MODULE, "mod/other"), MODIFIED_MODULE),
                Arguments.of("a row of another module", gate, derivedOf(MODIFIED_MODULE), "mod/other")));
    }

    @ParameterizedTest(name = "{1}: {0}")
    @MethodSource("unstatedScopes")
    @DisplayName("a run scoped to one module is not stamped under a row that does not state that scope")
    void scopeTheRowDoesNotStateIsADivergence(String name, String gate, BuildRowMembers.Derived derived,
            String moduleScope) {
        gateKind = gate;
        budgetKey = "maven:" + gate;
        var input = inputBuilder(passingBuild()).derived(derived)
                .selection(wholeTree().moduleScope(moduleScope).build()).build();

        var outcome = settle(step(input), Fate.SUCCEEDED);

        assertAll(name,
                () -> assertTrue(rows().isEmpty(), "the row would claim more than the run covered"),
                () -> assertTrue(report(outcome).contains(moduleScope), "the report names the scope of the run"));
    }

    @Test
    @DisplayName("a whole-tree run without a filter keeps its fresh row and its baseline_red row")
    void wholeTreeRunIsStampedAsBefore() {
        gateKind = "verify";
        var failure = diagnostic();
        var passing = inputBuilder(passingBuild()).build();
        var failing = inputBuilder(failingBuild(List.of(failure))).baseDiagnostics(List.of(failure)).build();

        settle(step(passing), Fate.SUCCEEDED);
        step(failing).run(new SettlementStep.Settled(settled(Fate.FAILED), null));

        assertEquals(List.of(Kind.BUILD, Kind.BASELINE_RED), rows().stream().map(ChangeLedgerRecord::kind).toList(),
                "both rows of the whole-tree runs are written");
    }

    @Test
    @DisplayName("an input without a selection is refused")
    void inputWithoutASelectionIsRefused() {
        var builder = inputBuilder(passingBuild()).selection(null);

        var refusal = assertThrows(NullPointerException.class, builder::build, "an unknown selection is refused");

        assertEquals("selection", refusal.getMessage(), "the refusal names the missing member");
    }
}
