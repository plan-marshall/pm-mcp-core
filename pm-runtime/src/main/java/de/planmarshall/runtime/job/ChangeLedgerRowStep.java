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

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BaselineRedRow;
import de.planmarshall.core.build.BaselineVerdict;
import de.planmarshall.core.build.BaselineVerdictEngine;
import de.planmarshall.core.build.BaselineVerdictEngine.CoverageFailure;
import de.planmarshall.core.build.BuildRowMembers;
import de.planmarshall.core.build.Category;
import de.planmarshall.core.build.ChangedLineSet;
import de.planmarshall.core.build.CoverageLineRecords;
import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.core.build.DiagnosticPaths;
import de.planmarshall.core.build.FailureFingerprint;
import de.planmarshall.core.build.FootprintLabels;
import de.planmarshall.core.build.GateCoverage;
import de.planmarshall.core.build.GateFacts;
import de.planmarshall.core.build.GateFactsWriter;
import de.planmarshall.core.build.ParsedBuild;
import de.planmarshall.core.build.SideStateFilter;
import de.planmarshall.core.build.TestCounts;
import de.planmarshall.core.build.UncoveredChanges;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
import de.planmarshall.core.domain.CanonicalBuildVerb;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline.ProofSource;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.JobRecord;
import de.planmarshall.core.store.JobRecord.Fate;
import de.planmarshall.core.store.JobRecordStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JsonlStoreFile;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;

/**
 * The {@code CHANGE_LEDGER_ROW} settlement step of runtime.job (Job Runtime § Gate Honesty Verification, item 4): the
 * server rule that applies the honesty checks and stamps the change-ledger row of a gate job.
 * <p>
 * The step is registered through the replacement seam of
 * {@link JobSettlement#of(JobRecordStore, LockManager, java.util.Map)} by the assembly, which also supplies the
 * {@link GateInputs} adapter over the job's parsed build, footprint, coverage, side state and proof sources. The step
 * applies the examined-population check of {@link FootprintLabels}, the side-state filter, the uncovered-changes join
 * and the baseline verdict engine, persists the {@code gate_facts} in the job record, and stamps exactly one row: a
 * passing whole-tree gate with complete coverage gets its fresh {@code build} row once (never twice), an all-baseline
 * red gets its {@code baseline_red} row for the same {@code worktree_sha} and completes done with the degraded
 * assurance verdict, and a red that is not provably baseline-only, or whose measured failing tests no baseline-proven
 * test diagnostic covers, records its plan-caused remainder and a failed {@code build} row for the same
 * {@code worktree_sha} and gate without a baseline row. Only a normally completed {@code FAILED} gate reaches the
 * baseline verdict; every other non-succeeded fate ({@code FAILED_UNPARSED}, {@code TIMED_OUT}, {@code CANCELLED},
 * {@code KILLED}, {@code INDETERMINATE}, {@code REFUSED}) records a non-fresh {@code build} row carrying that outcome
 * and no baseline attribution. If persisting {@code gate_facts} fails, a non-succeeded fate still records its build
 * row before the step returns {@link Outcome.Failed}. A store failure it can name is a {@link Outcome.Failed}.
 *
 * @since 0.1
 */
public final class ChangeLedgerRowStep implements SettlementStep {

    private static final String STAMPED = "stamped";
    private static final String ALREADY_PRESENT = "already present";
    private static final String BUILD_ROW = "; build row ";
    private static final String FOR = " for ";
    private static final Set<String> NON_SOURCE_FILE_NAMES = Set.of("pom.xml", "package.json", "pyproject.toml",
            "Dockerfile", "Containerfile");
    private static final Set<String> NON_SOURCE_SUFFIXES = Set.of(".adoc", ".md", ".txt", ".rst", ".yml", ".yaml",
            ".json", ".toml", ".xml", ".properties");
    private static final BuildLogParsers PARSERS = BuildLogParsers.compiled();
    private static final BuildSystemRecords BUILD_SYSTEMS = BuildSystemRecords.compiled();

    private final JobRecordStore records;
    private final LockManager lockManager;
    private final ChangeLedger ledger;
    private final JournalScope ledgerScope;
    private final AuditSink auditSink;
    private final Clock clock;
    private final GateInputs inputs;

    /**
     * Supplies the gate inputs of a settled job; empty for a job that stamps no change-ledger row.
     *
     * @since 0.1
     */
    @FunctionalInterface
    public interface GateInputs {

        /**
         * @param job the settled job record
         * @return the gate inputs of the job, or empty when the job stamps no change-ledger row
         */
        Optional<GateInput> forJob(JobRecord job);
    }

    /**
     * Everything the step reads for one gate job, supplied by the assembly's adapter over the stores and the worktree.
     *
     * @param gateKind                 the gate notation the row proves
     * @param worktreeSha              the gate's working-tree digest
     * @param worktreeRoot             the root of the worktree the diagnostics were read in
     * @param baseWorktreeRoot         the root of the baseline worktree the base diagnostics were read in, or
     *                                 {@code null} when they share the plan worktree root (or are already relative)
     * @param proofSource              the proof source of a proof-backed baseline-red row; a fail-closed debt-only
     *                                 row carries {@code baseline_debt_only} instead
     * @param mergeBase                the 40-hex merge base
     * @param baseCommit               the 40-hex base commit whose result proved the failures
     * @param baseDiagnostics          the base run's diagnostics, or {@code null} when the base result could not be
     *                                 obtained (fail-closed)
     * @param parsedBuild              the parsed build output of the job
     * @param baseFacts                the gate facts derived before the settlement's own refinements
     * @param footprintModules         the footprint modules whose labels the population check resolves
     * @param discoveredModules        the discovered modules whose directories anchor the artifact pattern table
     * @param ignoredPaths             the worktree's ignored paths, filtered into the side state
     * @param coverageLineRecords      the line-level coverage records for the uncovered-changes join
     * @param changedLines             the plan's changed lines
     * @param routePrecedence          the build-map precedence classifying changed files as production or test source
     * @param coverageReportModifiedAt the coverage report's modification instant, or {@code null} when no report was
     *                                 read
     * @param coverageFailures         the plan run's coverage threshold failures
     * @param derived                  the build-row members of the run
     * @since 0.1
     */
    @Builder
    public record GateInput(
    String gateKind,
    String worktreeSha,
    Path worktreeRoot,
    @Nullable Path baseWorktreeRoot,
    ProofSource proofSource,
    String mergeBase,
    String baseCommit,
    @Nullable List<Diagnostic> baseDiagnostics,
    ParsedBuild parsedBuild,
    GateFacts baseFacts,
    List<FootprintLabels.ModuleInput> footprintModules,
    List<DiscoveredModuleFacts> discoveredModules,
    List<String> ignoredPaths,
    CoverageLineRecords coverageLineRecords,
    ChangedLineSet changedLines,
    RoutePrecedence routePrecedence,
    @Nullable Instant coverageReportModifiedAt,
    List<CoverageFailure> coverageFailures,
    BuildRowMembers.Derived derived) {

        /**
         * Validates the required members and freezes the lists.
         *
         * @throws NullPointerException if a required member is null
         */
        public GateInput {
            Objects.requireNonNull(gateKind, "gateKind");
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            Objects.requireNonNull(worktreeRoot, "worktreeRoot");
            Objects.requireNonNull(proofSource, "proofSource");
            Objects.requireNonNull(mergeBase, "mergeBase");
            Objects.requireNonNull(baseCommit, "baseCommit");
            Objects.requireNonNull(parsedBuild, "parsedBuild");
            Objects.requireNonNull(baseFacts, "baseFacts");
            footprintModules = List.copyOf(Objects.requireNonNull(footprintModules, "footprintModules"));
            discoveredModules = List.copyOf(Objects.requireNonNull(discoveredModules, "discoveredModules"));
            ignoredPaths = List.copyOf(Objects.requireNonNull(ignoredPaths, "ignoredPaths"));
            Objects.requireNonNull(coverageLineRecords, "coverageLineRecords");
            Objects.requireNonNull(changedLines, "changedLines");
            Objects.requireNonNull(routePrecedence, "routePrecedence");
            coverageFailures = List.copyOf(Objects.requireNonNull(coverageFailures, "coverageFailures"));
            Objects.requireNonNull(derived, "derived");
            if (baseDiagnostics != null) {
                baseDiagnostics = List.copyOf(baseDiagnostics);
            }
        }
    }

    /**
     * @param records     the job records of the job's store
     * @param lockManager the lock manager of the runtime
     * @param ledger      the change ledger of the ledger scope
     * @param ledgerScope the scope whose lock the ledger append holds
     * @param auditSink   where the append's audit record is delivered
     * @param clock       the clock of the row's instant
     * @param inputs      the gate inputs of a settled job
     * @throws NullPointerException if a component is {@code null}
     */
    public ChangeLedgerRowStep(JobRecordStore records, LockManager lockManager, ChangeLedger ledger,
            JournalScope ledgerScope, AuditSink auditSink, Clock clock, GateInputs inputs) {
        this.records = Objects.requireNonNull(records, "records");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.ledgerScope = Objects.requireNonNull(ledgerScope, "ledgerScope");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.inputs = Objects.requireNonNull(inputs, "inputs");
    }

    @Override
    public Name name() {
        return Name.CHANGE_LEDGER_ROW;
    }

    @Override
    public Outcome run(Settled settled) {
        var job = Objects.requireNonNull(settled, "settled").job();
        Optional<GateInput> maybeInput;
        try {
            maybeInput = Objects.requireNonNull(inputs.forJob(job), "gateInputs");
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            return new Outcome.Failed("the gate inputs of %s could not be read: %s"
                    .formatted(job.jobId(), e.getMessage()));
        }
        if (maybeInput.isEmpty()) {
            return new Outcome.Done("no change-ledger row for this job");
        }
        var input = maybeInput.get();
        try {
            var facts = deriveFacts(job, input);
            try (var transaction = lockManager.openTransaction()) {
                records.writeGateFacts(transaction, job.jobId(), GateFactsWriter.write(facts));
            }
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            return recordAfterFactsFailure(job, input, e);
        }
        return stampByFate(job, input);
    }

    private Outcome stampByFate(JobRecord job, GateInput input) {
        try {
            return switch (job.fate()) {
                case SUCCEEDED -> stampPassing(input);
                case FAILED -> stampRed(job, input);
                case FAILED_UNPARSED, TIMED_OUT, CANCELLED, KILLED, INDETERMINATE, REFUSED ->
                    stampInterrupted(input, job.fate());
            };
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            return recordAfterStampFailure(job, input, e);
        }
    }

    private Outcome recordAfterFactsFailure(JobRecord job, GateInput input, RuntimeException failure) {
        var message = "gate_facts of %s could not be persisted: %s".formatted(job.jobId(), failure.getMessage());
        return recordRowAfterFailure(job, input, message);
    }

    private Outcome recordAfterStampFailure(JobRecord job, GateInput input, RuntimeException failure) {
        var message = "the change-ledger row of %s failed: %s".formatted(job.jobId(), failure.getMessage());
        return recordRowAfterFailure(job, input, message);
    }

    private Outcome recordRowAfterFailure(JobRecord job, GateInput input, String message) {
        if (job.fate() == Fate.SUCCEEDED) {
            return new Outcome.Failed(message);
        }
        try {
            var append = appendGateRowNow(input, outcomeOf(job.fate()));
            var report = new StringBuilder(message)
                    .append(BUILD_ROW)
                    .append(append.stamped() ? STAMPED : ALREADY_PRESENT)
                    .append(" recorded for ")
                    .append(input.gateKind());
            var refusal = append.refusal();
            if (refusal != null) {
                report.append("; the change ledger holds a refused row at line ")
                        .append(append.refusedLine())
                        .append(": ")
                        .append(refusal.getMessage());
            }
            return new Outcome.Failed(report.toString());
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException rowFailure) {
            return new Outcome.Failed(message + BUILD_ROW + "could not be recorded: " + rowFailure.getMessage());
        }
    }

    private static ChangeLedgerRecord.Outcome outcomeOf(Fate fate) {
        return switch (fate) {
            case SUCCEEDED -> ChangeLedgerRecord.Outcome.SUCCEEDED;
            case FAILED -> ChangeLedgerRecord.Outcome.FAILED;
            case FAILED_UNPARSED -> ChangeLedgerRecord.Outcome.FAILED_UNPARSED;
            case TIMED_OUT -> ChangeLedgerRecord.Outcome.TIMED_OUT;
            case CANCELLED -> ChangeLedgerRecord.Outcome.CANCELLED;
            case KILLED -> ChangeLedgerRecord.Outcome.KILLED;
            case INDETERMINATE -> ChangeLedgerRecord.Outcome.INDETERMINATE;
            case REFUSED -> ChangeLedgerRecord.Outcome.REFUSED;
        };
    }

    private static GateFacts deriveFacts(JobRecord job, GateInput input) {
        var staleReport = input.coverageReportModifiedAt() != null
                && input.coverageReportModifiedAt().isBefore(jobStarted(job));
        Predicate<String> requiresCoverage = path -> requiresCoverage(path, input.routePrecedence());
        var uncovered = UncoveredChanges.join(input.coverageLineRecords(), input.changedLines(),
                input.worktreeRoot(), staleReport, requiresCoverage);
        var moduleDirectories = BUILD_SYSTEMS.moduleDirectories(input.discoveredModules());
        long outsideRoot = input.parsedBuild().diagnostics().stream()
                .filter(diagnostic -> DiagnosticPaths.relativize(diagnostic, input.worktreeRoot()).pathOutsideRoot())
                .count();
        return input.baseFacts()
                .withSkippedTests(input.parsedBuild().skippedTests())
                .withSideState(SideStateFilter.filter(input.ignoredPaths(), moduleDirectories))
                .withUncoveredChanges(uncovered)
                .withDiagnosticPathsOutsideRoot(Math.toIntExact(outsideRoot));
    }

    private static boolean requiresCoverage(String path, RoutePrecedence routePrecedence) {
        return routePrecedence.classify(path)
                .map(claim -> claim.entry().role() == BuildMapRole.PRODUCTION
                        || claim.entry().role() == BuildMapRole.TEST)
                .orElseGet(() -> !isKnownNonSource(path));
    }

    private static boolean isKnownNonSource(String path) {
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        if (NON_SOURCE_FILE_NAMES.contains(name)) {
            return true;
        }
        return NON_SOURCE_SUFFIXES.stream().anyMatch(name::endsWith);
    }

    private static Instant jobStarted(JobRecord job) {
        var spawnedAt = job.spawnedAt();
        return spawnedAt != null ? spawnedAt : job.createdAt();
    }

    private static @Nullable String populationProblem(GateInput input, boolean testEvidenceRequired) {
        var population = FootprintLabels.evaluate(input.parsedBuild().examinedPopulation(),
                input.footprintModules());
        boolean testEvidence = !testEvidenceRequired || !CanonicalBuildVerb.MODULE_TESTS.wire().equals(input.gateKind())
                || (input.parsedBuild().testCounts() instanceof TestCounts.Measured
                && !input.parsedBuild().noTestsRan());
        if (!population.passed()) {
            return "population " + population.verdict();
        }
        return testEvidence ? null : "no measured test execution";
    }

    private static @Nullable ChangeLedgerRecord latestGateRow(List<ChangeLedgerRecord> rows, String gateKind) {
        ChangeLedgerRecord latest = null;
        for (var row : rows) {
            if ((row.kind() == Kind.BUILD || row.kind() == Kind.BASELINE_RED)
                    && gateKind.equals(row.gateKind())) {
                latest = row;
            }
        }
        return latest;
    }

    private static boolean covers(ChangeLedgerRecord row, List<String> incomingModules) {
        if (row.modules().isEmpty()) {
            return true;
        }
        return !incomingModules.isEmpty() && row.modules().containsAll(incomingModules);
    }

    private record LedgerSnapshot(List<ChangeLedgerRecord> rows, @Nullable StoreRefusal refusal, long refusedLine) {
    }

    private static LedgerSnapshot snapshot(List<JsonlStoreFile.Entry<ChangeLedgerRecord>> entries) {
        var rows = new ArrayList<ChangeLedgerRecord>();
        @Nullable StoreRefusal refusal = null;
        long refusedLine = 0L;
        for (var entry : entries) {
            if (entry instanceof JsonlStoreFile.Accepted<ChangeLedgerRecord> accepted) {
                rows.add(accepted.value());
            } else if (entry instanceof JsonlStoreFile.Refused<ChangeLedgerRecord>(var line, var entryRefusal)
                    && refusal == null) {
                refusal = entryRefusal;
                refusedLine = line;
            }
        }
        return new LedgerSnapshot(List.copyOf(rows), refusal, refusedLine);
    }

    private Outcome stampPassing(GateInput input) {
        var problem = populationProblem(input, true);
        if (problem != null) {
            return new Outcome.Done("gate_facts persisted; gate not fresh: " + problem);
        }
        if (input.baseFacts().gateCoverage() != GateCoverage.COMPLETE) {
            return new Outcome.Done("gate_facts persisted; gate not fresh: gate coverage "
                    + input.baseFacts().gateCoverage());
        }
        var derived = input.derived();
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(ledgerScope.lockKey());
            var snapshot = snapshot(ledger.read(transaction));
            if (snapshot.refusal() != null) {
                return refusalOutcome(input, transaction, snapshot, Fate.SUCCEEDED);
            }
            var latest = latestGateRow(snapshot.rows(), input.gateKind());
            boolean alreadyStamped = latest != null && latest.kind() == Kind.BUILD
                    && ChangeLedgerRecord.Outcome.SUCCEEDED.equals(latest.outcome())
                    && input.worktreeSha().equals(latest.worktreeSha())
                    && Objects.equals(derived.head(), latest.head())
                    && covers(latest, derived.modules());
            if (alreadyStamped) {
                return new Outcome.Done("gate_facts persisted; fresh row already stamped for " + input.gateKind());
            }
            appendIn(transaction, buildGateRow(input, ChangeLedgerRecord.Outcome.SUCCEEDED));
            return new Outcome.Done("gate_facts persisted; fresh build row stamped for " + input.gateKind()
                    + " (assurance_verdict: full)");
        }
    }

    private Outcome stampRed(JobRecord job, GateInput input) {
        var problem = populationProblem(input, false);
        if (problem != null) {
            return stampFailedGateRow(input, "gate_facts persisted; failed build row ",
                    "; baseline attribution withheld from the ledger: " + problem);
        }
        var verdict = evaluateVerdict(input);
        var factsText = String.join("; ", verdict.facts());
        boolean unattributedTests = unattributedFailingTests(input, verdict);
        boolean measuredRed = !input.parsedBuild().diagnostics().isEmpty()
                || input.parsedBuild().testCounts() != null;
        boolean explainsRed = BaselineRedRow.explainsRed(verdict, measuredRed);
        if (!verdict.planCaused().isEmpty() || !verdict.planCausedCoverageFailures().isEmpty()) {
            var remainder = verdict.planCaused().stream()
                    .map(FailureFingerprint::of).sorted().toList();
            var coverageModules = verdict.planCausedCoverageFailures().stream()
                    .map(BaselineVerdictEngine.CoverageFailure::module).distinct().sorted().toList();
            return stampFailedGateRow(input, "gate_facts persisted; plan-caused red recorded without a "
                    + "baseline_red row: failed build row ",
                    "; plan-caused diagnostics: " + verdict.planCaused().size() + " " + remainder
                            + ", plan-caused coverage failures: " + verdict.planCausedCoverageFailures().size() + " "
                            + coverageModules + ", " + baselineDebtReport(verdict) + "; " + factsText);
        }
        if (unattributedTests) {
            return stampFailedGateRow(input, "gate_facts persisted; measured failing tests are not covered by "
                    + "baseline diagnostics; failed build row ",
                    " recorded without a baseline_red row; " + factsText);
        }
        if (!explainsRed) {
            return stampFailedGateRow(input, "gate_facts persisted; no error-severity baseline diagnostic explains the "
                    + "red; failed build row ", " recorded without a baseline_red row; " + factsText);
        }
        var modules = input.derived().modules();
        boolean baselineProofDurable = false;
        try {
            try (var transaction = lockManager.openTransaction()) {
                transaction.acquire(ledgerScope.lockKey());
                var snapshot = snapshot(ledger.read(transaction));
                if (snapshot.refusal() != null) {
                    return refusalOutcome(input, transaction, snapshot, Fate.FAILED);
                }
                var latest = latestGateRow(snapshot.rows(), input.gateKind());
                boolean alreadyStamped = latest != null && latest.kind() == Kind.BASELINE_RED
                        && input.worktreeSha().equals(latest.worktreeSha()) && covers(latest, modules);
                Optional<ChangeLedgerRecord> maybeRow = alreadyStamped ? Optional.empty()
                        : BaselineRedRow.fromVerdict(BaselineRedRow.RowSpec.builder()
                        .gateKind(input.gateKind()).worktreeSha(input.worktreeSha()).modules(modules)
                        .mergeBase(input.mergeBase()).baseCommit(input.baseCommit())
                        .proofSource(input.proofSource()).recordedAt(Instant.now(clock)).build(), verdict,
                        measuredRed);
                if (maybeRow.isPresent()) {
                    appendIn(transaction, maybeRow.get());
                }
                baselineProofDurable = alreadyStamped || maybeRow.isPresent();
                return new Outcome.Done("gate_facts persisted; baseline_red row "
                        + (maybeRow.isPresent() ? STAMPED : ALREADY_PRESENT) + FOR + input.gateKind()
                        + " at " + input.worktreeSha() + "; assurance_verdict: degraded; baseline diagnostics: "
                        + verdict.baseline().size() + "; " + baselineDebtReport(verdict) + "; " + factsText);
            }
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            if (baselineProofDurable) {
                return new Outcome.Failed(
                        "the change-ledger row of %s failed; the baseline_red row remains authoritative: %s"
                                .formatted(job.jobId(), e.getMessage()));
            }
            throw e;
        }
    }

    private Outcome stampFailedGateRow(GateInput input, String prefix, String suffix) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(ledgerScope.lockKey());
            var snapshot = snapshot(ledger.read(transaction));
            if (snapshot.refusal() != null) {
                return refusalOutcome(input, transaction, snapshot, Fate.FAILED);
            }
            var latest = latestGateRow(snapshot.rows(), input.gateKind());
            if (alreadyStampedGateRow(latest, input, ChangeLedgerRecord.Outcome.FAILED)) {
                return new Outcome.Done(prefix + ALREADY_PRESENT + suffix);
            }
            appendIn(transaction, buildGateRow(input, ChangeLedgerRecord.Outcome.FAILED));
            return new Outcome.Done(prefix + STAMPED + suffix);
        }
    }

    private Outcome stampInterrupted(GateInput input, Fate fate) {
        var outcome = outcomeOf(fate);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(ledgerScope.lockKey());
            var snapshot = snapshot(ledger.read(transaction));
            if (snapshot.refusal() != null) {
                return refusalOutcome(input, transaction, snapshot, fate);
            }
            var latest = latestGateRow(snapshot.rows(), input.gateKind());
            boolean alreadyStamped = alreadyStampedGateRow(latest, input, outcome);
            if (!alreadyStamped) {
                appendIn(transaction, buildGateRow(input, outcome));
            }
            return new Outcome.Done("gate_facts persisted; interrupted gate recorded without baseline attribution: "
                    + fate.wireName() + BUILD_ROW + (alreadyStamped ? ALREADY_PRESENT : STAMPED) + FOR
                    + input.gateKind() + " at " + input.worktreeSha());
        }
    }

    private Outcome refusalOutcome(GateInput input, LockTransaction transaction, LedgerSnapshot snapshot, Fate fate) {
        var reason = "the change ledger holds a refused row at line %d: %s"
                .formatted(snapshot.refusedLine(), snapshot.refusal().getMessage());
        if (fate == Fate.SUCCEEDED) {
            return new Outcome.Failed(reason);
        }
        var outcome = outcomeOf(fate);
        var latest = latestGateRow(snapshot.rows(), input.gateKind());
        if (alreadyStampedGateRow(latest, input, outcome)) {
            return new Outcome.Failed(reason + BUILD_ROW + ALREADY_PRESENT + FOR + input.gateKind());
        }
        try {
            appendIn(transaction, buildGateRow(input, outcome));
            return new Outcome.Failed(reason + BUILD_ROW + STAMPED + FOR + input.gateKind());
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException rowFailure) {
            return new Outcome.Failed(reason + BUILD_ROW + "could not be recorded: "
                    + rowFailure.getMessage());
        }
    }

    private record RecoveryAppend(boolean stamped, @Nullable StoreRefusal refusal, long refusedLine) {
    }

    private RecoveryAppend appendGateRowNow(GateInput input, ChangeLedgerRecord.Outcome outcome) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(ledgerScope.lockKey());
            var snapshot = snapshot(ledger.read(transaction));
            var latest = latestGateRow(snapshot.rows(), input.gateKind());
            if (alreadyStampedGateRow(latest, input, outcome)) {
                return new RecoveryAppend(false, snapshot.refusal(), snapshot.refusedLine());
            }
            appendIn(transaction, buildGateRow(input, outcome));
            return new RecoveryAppend(true, snapshot.refusal(), snapshot.refusedLine());
        }
    }

    private static boolean alreadyStampedGateRow(@Nullable ChangeLedgerRecord latest, GateInput input,
            ChangeLedgerRecord.Outcome outcome) {
        if (latest == null || latest.kind() != Kind.BUILD || !outcome.equals(latest.outcome())
                || !input.worktreeSha().equals(latest.worktreeSha())) {
            return false;
        }
        var derived = input.derived();
        return Objects.equals(derived.head(), latest.head()) && covers(latest, derived.modules());
    }

    private ChangeLedgerRecord buildGateRow(GateInput input, ChangeLedgerRecord.Outcome outcome) {
        var derived = input.derived();
        return ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(input.worktreeSha())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(input.gateKind())
                .outcome(outcome).head(derived.head()).dirtyPaths(derived.dirtyPaths())
                .testFiles(derived.testFiles()).failedTests(derived.failedTests()).modules(derived.modules())
                .recordedAt(Instant.now(clock)).build();
    }

    private void appendIn(LockTransaction transaction, ChangeLedgerRecord row) {
        var scopeTransaction = ScopeTransaction.open(transaction, ledgerScope, auditSink, clock);
        ledger.append(scopeTransaction, row);
        scopeTransaction.commit();
    }

    private static BaselineVerdict evaluateVerdict(GateInput input) {
        var planDiagnostics = input.parsedBuild().diagnostics().stream()
                .map(diagnostic -> DiagnosticPaths.relativize(diagnostic, input.worktreeRoot()).diagnostic())
                .toList();
        var baseRoot = input.baseWorktreeRoot() != null ? input.baseWorktreeRoot() : input.worktreeRoot();
        @Nullable List<Diagnostic> baseDiagnostics = input.baseDiagnostics() == null ? null
                : input.baseDiagnostics().stream()
                .map(diagnostic -> DiagnosticPaths.relativize(diagnostic, baseRoot).diagnostic())
                .toList();
        return BaselineVerdictEngine.evaluate(BaselineVerdictEngine.BaselineInput.builder()
                .planDiagnostics(planDiagnostics)
                .baseDiagnostics(baseDiagnostics)
                .coverageFailures(input.coverageFailures())
                .build());
    }

    private static boolean unattributedFailingTests(GateInput input, BaselineVerdict verdict) {
        if (!(input.parsedBuild().testCounts() instanceof TestCounts.Measured measured) || measured.failed() <= 0) {
            return false;
        }
        long provenBaselineTests = verdict.baseline().stream()
                .filter(diagnostic -> diagnostic.category() == Category.TEST_FAILURE)
                .filter(diagnostic -> !isTestCountSummary(diagnostic))
                .count();
        return provenBaselineTests < measured.failed();
    }

    private static boolean isTestCountSummary(Diagnostic diagnostic) {
        return PARSERS.isTestCountSummary(diagnostic);
    }

    private static String baselineDebtReport(BaselineVerdict verdict) {
        var debtModules = verdict.baselineDebt().stream().map(BaselineVerdict.BaselineDebt::module).toList();
        return "baseline_debt: " + verdict.baselineDebt().size() + " " + debtModules;
    }

}
