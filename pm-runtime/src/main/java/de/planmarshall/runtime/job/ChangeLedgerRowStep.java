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
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.BaselineRedRow;
import de.planmarshall.core.build.BaselineVerdict;
import de.planmarshall.core.build.BaselineVerdictEngine;
import de.planmarshall.core.build.BaselineVerdictEngine.CoverageFailure;
import de.planmarshall.core.build.BuildRowMembers;
import de.planmarshall.core.build.BuildToolLines;
import de.planmarshall.core.build.ChangedLineSet;
import de.planmarshall.core.build.CoverageLineRecords;
import de.planmarshall.core.build.Diagnostic;
import de.planmarshall.core.build.DiagnosticPaths;
import de.planmarshall.core.build.ExaminedPopulation;
import de.planmarshall.core.build.FailureFingerprint;
import de.planmarshall.core.build.FootprintLabels;
import de.planmarshall.core.build.GateCoverage;
import de.planmarshall.core.build.GateFacts;
import de.planmarshall.core.build.GateFactsWriter;
import de.planmarshall.core.build.ParsedBuild;
import de.planmarshall.core.build.PopulationCheck;
import de.planmarshall.core.build.SideStateFilter;
import de.planmarshall.core.build.TestCountSummaries;
import de.planmarshall.core.build.TestCounts;
import de.planmarshall.core.build.TestScopeDivergence;
import de.planmarshall.core.build.UncoveredChanges;
import de.planmarshall.core.buildsystem.BuildSystemRecords;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.domain.BuildMapRole;
import de.planmarshall.core.domain.CanonicalBuildVerb;
import de.planmarshall.core.domain.DiscoveredModuleFacts;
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
 * asks {@link TestScopeDivergence} whether the test selection of a gate that claims tests left tests of a modified
 * module out, applies the examined-population check of {@link FootprintLabels} (for a gate that claims no tests, run by
 * npm over npm modules alone or by pyproject over Python modules alone, by the scope of the command, else by the modules
 * the log names), the
 * side-state filter, the uncovered-changes join
 * and the baseline verdict engine, persists the {@code gate_facts} in the job record, and stamps exactly one row: a
 * passing whole-tree gate with complete coverage gets its fresh {@code build} row once (never twice), an all-baseline
 * red gets its {@code baseline_red} row for the same {@code worktree_sha} and completes done with the degraded
 * assurance verdict, a run whose selection left such tests out gets no fresh row and, where it failed, a failed
 * {@code build} row instead of a {@code baseline_red} one, and a red that is not provably baseline-only, or that holds more failing tests than the baseline
 * proves, counted by test and not by line, records its plan-caused remainder and a failed {@code build} row for the
 * same {@code worktree_sha} and gate without a baseline row. A red whose baseline diagnostics say that the build failed
 * and not what failed ({@code BUILD FAILED}, {@code Failed to execute goal}) is not explained either, because the
 * plan and the base can fail in one task over different findings; and neither is one whose parse did not file a
 * diagnostic for every failure the log states ({@link ParsedBuild#everyFailureFiled()}), because the failure that is
 * missing can be the plan's. A red whose verdict holds coverage debt and no error-severity
 * baseline diagnostic is baseline-only only when {@link GateInput#coverageOnlyFailure()} says that coverage is the
 * gate's only failure; without that fact it records a failed {@code build} row and the report says so. A warning that
 * is also on the base does not change either result, because a warning is no failure of the gate: the row of such a
 * red rests on the debt alone ({@code baseline_debt_only}) and accepts no fingerprint of a warning. A
 * {@code baseline_red} row is already present only when the latest row of the gate and build system is one of the same
 * {@code worktree_sha} that covers the modules and holds every fingerprint the new row would accept; a red of the same
 * tree with another base failure appends its own row in the same lock transaction, because the merge barrier reads the
 * union of the rows. Only a normally completed {@code FAILED} gate reaches the baseline verdict; every other
 * non-succeeded fate ({@code FAILED_UNPARSED}, {@code TIMED_OUT}, {@code CANCELLED}, {@code KILLED},
 * {@code INDETERMINATE}, {@code REFUSED}) records a non-fresh {@code build} row carrying that outcome and no baseline
 * attribution. If persisting {@code gate_facts} fails, a non-succeeded fate still records its build row before the
 * step returns {@link Outcome.Failed}. A store failure it can name is a {@link Outcome.Failed}.
 *
 * @since 0.1
 */
public final class ChangeLedgerRowStep implements SettlementStep {

    private static final String STAMPED = "stamped";
    private static final String ALREADY_PRESENT = "already present";
    private static final String BUILD_ROW = "; build row ";
    private static final String FOR = " for ";
    private static final String WITHOUT_BASELINE_RED_ROW = " recorded without a baseline_red row; ";
    /** The gates that claim tests, by their notation: the verbs the adapter of the build logs knows as such. */
    private static final Set<String> TEST_GATES = BuildLogParsers.TEST_VERBS;
    private static final BuildSystemRecords BUILD_SYSTEMS = BuildSystemRecords.compiled();

    private final JobRecordStore records;
    private final LockManager lockManager;
    private final ChangeLedger ledger;
    private final JournalScope ledgerScope;
    private final AuditSink auditSink;
    private final Clock clock;
    private final GateInputs inputs;
    private final PopulationEvaluator populationEvaluator;

    /**
     * The examined-population check of a gate, {@link FootprintLabels#evaluate(ExaminedPopulation, Collection)} in
     * production. It is a member of the step because no input of a {@link GateInput} can make that check throw, so a
     * test of the step's failure path replaces it to raise the fault.
     *
     * @since 0.1
     */
    @FunctionalInterface
    interface PopulationEvaluator {

        /**
         * @param examined the examined population the parser extracted
         * @param modules  the footprint modules whose labels the check resolves
         * @return the result of the population check
         */
        PopulationCheck.Result evaluate(ExaminedPopulation examined, Collection<FootprintLabels.ModuleInput> modules);
    }

    /**
     * The two things the step reads a gate through: the adapter that supplies the gate inputs of a settled job and
     * the examined-population check. They are one argument of the package-private constructor so that a test can
     * replace the check without a constructor of more than seven parameters.
     *
     * @param inputs              the gate inputs of a settled job
     * @param populationEvaluator the examined-population check the step applies
     * @since 0.1
     */
    record GateReading(GateInputs inputs, PopulationEvaluator populationEvaluator) {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        GateReading {
            Objects.requireNonNull(inputs, "inputs");
            Objects.requireNonNull(populationEvaluator, "populationEvaluator");
        }
    }

    /**
     * Supplies the gate inputs of a settled job; empty for a job that stamps no change-ledger row. A runtime fault of
     * an implementation becomes the cause of the failed step, and the runner logs that cause with its whole cause
     * chain and its suppressed faults ({@code PM_RUNTIME-207}): an implementation keeps every secret out of the
     * messages of the faults it throws and of the faults it wraps.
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
     * @param proofSource              the proof source of a proof-backed baseline-red row; a debt-only row carries
     *                                 {@code baseline_debt_only} instead
     * @param mergeBase                the 40-hex merge base
     * @param baseCommit               the 40-hex base commit the proof rests on: the commit whose result proved the
     *                                 failures, or for a debt-only row the commit the coverage comparison was taken
     *                                 against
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
     * @param coverageOnlyFailure      whether the adapter established that the coverage threshold is the gate's only
     *                                 failure; only the adapter knows which failure of the gate is the coverage one
     *                                 ({@link BaselineVerdictEngine.BaselineInput}), so the step never derives it and
     *                                 never second-guesses it. The adapter establishes it positively (the failing
     *                                 goal or check of the gate is the coverage one), never from the absence of other
     *                                 parsed failures or from measured test counts. A builder that does not set it
     *                                 leaves it {@code false}, which fails closed: no {@code baseline_red} row then
     *                                 rests on coverage debt alone
     * @param derived                  the build-row members of the run
     * @param selection                the test selection of the invocation: its module scope, its test filters and
     *                                 whether a property switched the test execution or the test compilation off. The
     *                                 module scope is named as {@link BuildRowMembers.Derived#modules()} names the
     *                                 modules of the row, because the two are compared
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
    boolean coverageOnlyFailure,
    BuildRowMembers.Derived derived,
    TestScopeDivergence.Selection selection) {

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
            Objects.requireNonNull(selection, "selection");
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
        this(records, lockManager, ledger, ledgerScope, auditSink, clock,
                new GateReading(inputs, FootprintLabels::evaluate));
    }

    /**
     * @param records     the job records of the job's store
     * @param lockManager the lock manager of the runtime
     * @param ledger      the change ledger of the ledger scope
     * @param ledgerScope the scope whose lock the ledger append holds
     * @param auditSink   where the append's audit record is delivered
     * @param clock       the clock of the row's instant
     * @param reading     the gate inputs of a settled job and the examined-population check the step applies
     * @throws NullPointerException if a component is {@code null}
     */
    ChangeLedgerRowStep(JobRecordStore records, LockManager lockManager, ChangeLedger ledger,
            JournalScope ledgerScope, AuditSink auditSink, Clock clock, GateReading reading) {
        Objects.requireNonNull(reading, "reading");
        this.populationEvaluator = reading.populationEvaluator();
        this.records = Objects.requireNonNull(records, "records");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
        this.ledgerScope = Objects.requireNonNull(ledgerScope, "ledgerScope");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.inputs = reading.inputs();
    }

    @Override
    public Name name() {
        return Name.CHANGE_LEDGER_ROW;
    }

    @Override
    @SuppressWarnings("java:S1181") // last-resort handlers recorded in ADR 035 class (c); gate-input and gate-fact seam faults yield a Failed outcome
    public Outcome run(Settled settled) {
        var job = Objects.requireNonNull(settled, "settled").job();
        Optional<GateInput> maybeInput;
        try {
            maybeInput = Objects.requireNonNull(inputs.forJob(job), "gateInputs");
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            return new Outcome.Failed("the gate inputs of %s could not be read: %s"
                    .formatted(job.jobId(), e.getMessage()), e);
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

    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); a fault is reported and the failed row is recorded only when the recovery append succeeds
    private Outcome stampByFate(JobRecord job, GateInput input) {
        try {
            return switch (job.fate()) {
                case SUCCEEDED -> stampPassing(job, input);
                case FAILED -> job.spawnedAt() == null ? stampInterrupted(job, input, job.fate()) : stampRed(job, input);
                case FAILED_UNPARSED, TIMED_OUT, CANCELLED, KILLED, INDETERMINATE, REFUSED ->
                    stampInterrupted(job, input, job.fate());
            };
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            return recordAfterStampFailure(job, input, e);
        }
    }

    private Outcome recordAfterFactsFailure(JobRecord job, GateInput input, RuntimeException failure) {
        var message = "gate_facts of %s could not be persisted: %s".formatted(job.jobId(), failure.getMessage());
        return recordRowAfterFailure(job, input, message, failure);
    }

    private Outcome recordAfterStampFailure(JobRecord job, GateInput input, RuntimeException failure) {
        var message = "the change-ledger row of %s failed: %s".formatted(job.jobId(), failure.getMessage());
        return recordRowAfterFailure(job, input, message, failure);
    }

    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); the recovery append fault is kept as a suppressed exception of the first failure, never thrown
    private Outcome recordRowAfterFailure(JobRecord job, GateInput input, String message, RuntimeException failure) {
        if (job.fate() == Fate.SUCCEEDED) {
            return new Outcome.Failed(message, failure);
        }
        try {
            var append = appendGateRowNow(input, outcomeOf(job.fate()), BuildOutputParser.buildSystem(job));
            var report = new StringBuilder(message)
                    .append(BUILD_ROW)
                    .append(append.stamped() ? STAMPED : ALREADY_PRESENT)
                    .append(" recorded for ")
                    .append(input.gateKind());
            if (append.refusalReport() != null) {
                report.append("; ").append(append.refusalReport());
            }
            return new Outcome.Failed(report.toString(), failure);
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException rowFailure) {
            if (rowFailure != failure) {
                failure.addSuppressed(rowFailure);
            }
            return new Outcome.Failed(message + BUILD_ROW + "could not be recorded: " + rowFailure.getMessage(),
                    failure);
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
                .orElse(false);
    }

    private static Instant jobStarted(JobRecord job) {
        var spawnedAt = job.spawnedAt();
        return spawnedAt != null ? spawnedAt : job.createdAt();
    }

    /**
     * Why the examined population withholds the row, or {@code null} where it does not. A gate that claims tests, and
     * every gate over a footprint of Maven or Gradle modules or of more than one family, is asked for the modules its
     * log names. For a gate that claims no tests over modules of the npm family alone, or of the Python family alone,
     * the scope of the command decides where the build system of the job is the one of that family
     * ({@link FootprintLabels#isCommandScoped(String, Collection)}): a command without a module covers every module of
     * the footprint, and one scoped to a module covers that module, and only where the row states that scope. A command
     * of another build system looked at no such module, so its log is asked, and one that names none withholds the row.
     * For the rest of it see {@link #uncoveredPopulation(JobRecord, GateInput, List)}.
     */
    private @Nullable String populationProblem(JobRecord job, GateInput input, boolean testEvidenceRequired) {
        var buildSystem = BuildOutputParser.buildSystem(job);
        var modules = modulesOf(input.footprintModules(), buildSystem);
        var uncovered = uncoveredPopulation(job, input, modules);
        if (uncovered.isPresent()) {
            return uncovered.get();
        }
        boolean testEvidence = !testEvidenceRequired || !CanonicalBuildVerb.MODULE_TESTS.wire().equals(input.gateKind())
                || (input.parsedBuild().testCounts() instanceof TestCounts.Measured
                && !input.parsedBuild().noTestsRan());
        return testEvidence ? null : "no measured test execution";
    }

    /**
     * What the run did not cover, by the scope of its command or by its log. A run scoped to a module gets no row that
     * does not state the scope. Where the footprint has no module of the run's own build system, no module of it can be
     * missing in the log, so a red run that may have ended before it reached every module
     * ({@link ParsedBuild#mayHaveStoppedEarly()}) gets no row either. A passing run reached its end, whatever its log
     * quotes.
     */
    private Optional<String> uncoveredPopulation(JobRecord job, GateInput input,
            List<FootprintLabels.ModuleInput> modules) {
        var buildSystem = BuildOutputParser.buildSystem(job);
        boolean foreign = modules.isEmpty();
        if (foreign && job.fate() == Fate.FAILED && input.parsedBuild().mayHaveStoppedEarly()) {
            return Optional.of("the run may have ended before it reached every module");
        }
        boolean byCommand = !TEST_GATES.contains(input.gateKind())
                && (foreign ? FootprintLabels.isCommandScopedBuildSystem(buildSystem)
                : FootprintLabels.isCommandScoped(buildSystem, modules));
        var moduleScope = input.selection().moduleScope();
        if (moduleScope != null && !input.derived().modules().equals(List.of(moduleScope))) {
            return Optional.of(scopeNotStated(moduleScope));
        }
        if (foreign && byCommand) {
            return Optional.empty();
        }
        var population = byCommand
                ? FootprintLabels.evaluateCommandScope(buildSystem, moduleScope, modules)
                : populationEvaluator.evaluate(input.parsedBuild().examinedPopulation(), modules);
        return population.passed() ? Optional.empty() : Optional.of("population " + population.verdict());
    }

    /** The footprint modules of the run's own build system. */
    private static List<FootprintLabels.ModuleInput> modulesOf(List<FootprintLabels.ModuleInput> footprintModules,
            String buildSystem) {
        return footprintModules.stream()
                .filter(module -> module.buildFamily().buildSystem().equals(buildSystem))
                .toList();
    }

    private static @Nullable ChangeLedgerRecord latestGateRow(List<ChangeLedgerRecord> rows, String gateKind,
            String buildSystem) {
        ChangeLedgerRecord latest = null;
        for (var row : rows) {
            if ((row.kind() == Kind.BUILD || row.kind() == Kind.BASELINE_RED)
                    && gateKind.equals(row.gateKind()) && buildSystem.equals(row.buildSystem())) {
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

    private record RefusalRecord(long line, StoreRefusal refusal) {
    }

    private record LedgerSnapshot(List<ChangeLedgerRecord> rows, List<RefusalRecord> refusals) {

        boolean hasRefusal() {
            return !refusals.isEmpty();
        }

        String refusalReport() {
            if (refusals.size() == 1) {
                var only = refusals.getFirst();
                return "the change ledger holds a refused row at line %d: %s".formatted(only.line(),
                        only.refusal().getMessage());
            }
            var lines = refusals.stream().map(refusal -> Long.toString(refusal.line())).toList();
            var messages = refusals.stream().map(refusal -> refusal.refusal().getMessage()).toList();
            return "the change ledger holds refused rows at lines %s: %s".formatted(String.join(", ", lines),
                    String.join("; ", messages));
        }
    }

    private static LedgerSnapshot snapshot(List<JsonlStoreFile.Entry<ChangeLedgerRecord>> entries) {
        var rows = new ArrayList<ChangeLedgerRecord>();
        var refusals = new ArrayList<RefusalRecord>();
        for (var entry : entries) {
            if (entry instanceof JsonlStoreFile.Accepted<ChangeLedgerRecord> accepted) {
                rows.add(accepted.value());
            } else if (entry instanceof JsonlStoreFile.Refused<ChangeLedgerRecord>(long line, var refusal)) {
                refusals.add(new RefusalRecord(line, refusal));
            }
        }
        return new LedgerSnapshot(List.copyOf(rows), List.copyOf(refusals));
    }

    /**
     * Why the test selection of the invocation withholds the row the run would get, or empty where it does not. Only a
     * gate that claims tests is asked ({@link #TEST_GATES}), and {@link TestScopeDivergence#detectExclusion} decides for
     * the modules of the footprint.
     * <p>
     * A run scoped to one module is no divergence where its row names that module and no other: the row states the
     * scope, and the freshness gate reads it there. The scope is then left out of the question, while a filter and a
     * skip property are still asked for, because no member of the row states them. A scope the row does not state is a
     * divergence in every case, because the row would claim modules the run did not cover.
     * <p>
     * A footprint without a module of the run's own build system names no module whose tests could be missing. The row
     * of such a run still claims the tests of the gate, so a filter or a skip property alone withholds it.
     */
    private static Optional<String> leftOutTests(JobRecord job, GateInput input) {
        if (!TEST_GATES.contains(input.gateKind())) {
            return Optional.empty();
        }
        var selection = input.selection();
        var moduleScope = selection.moduleScope();
        boolean scopeStated = moduleScope == null || input.derived().modules().equals(List.of(moduleScope));
        var modifiedModules = modulesOf(input.footprintModules(), BuildOutputParser.buildSystem(job)).stream()
                .map(FootprintLabels.ModuleInput::modulePath)
                .collect(Collectors.toUnmodifiableSet());
        var asked = scopeStated ? new TestScopeDivergence.Selection(null, selection.testFilters(),
                selection.skipTests(), selection.skipTestCompilation()) : selection;
        var exclusion = modifiedModules.isEmpty() ? restrictedRun(asked)
                : Optional.ofNullable(TestScopeDivergence.detectExclusion(modifiedModules, asked).reason());
        return scopeStated ? exclusion : exclusion.or(() -> Optional.of(scopeNotStated(moduleScope)));
    }

    /** Why a selection left tests out where no module of the footprint is asked for, or empty where it did not. */
    private static Optional<String> restrictedRun(TestScopeDivergence.Selection selection) {
        if (selection.skipTests() || selection.skipTestCompilation()) {
            return Optional.of("a skipped-test property excluded the tests the gate claims");
        }
        return selection.testFilters().isEmpty() ? Optional.empty()
                : Optional.of("the test filter(s) " + String.join(", ", selection.testFilters())
                + " excluded tests the gate claims");
    }

    private static String scopeNotStated(String moduleScope) {
        return "the run was scoped to " + moduleScope + " and the modules of its row do not state that scope";
    }

    private Outcome stampPassing(JobRecord job, GateInput input) {
        var buildSystem = BuildOutputParser.buildSystem(job);
        var leftOut = leftOutTests(job, input);
        if (leftOut.isPresent()) {
            return new Outcome.Done("gate_facts persisted; gate not fresh: " + leftOut.get());
        }
        var problem = populationProblem(job, input, true);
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
            if (snapshot.hasRefusal()) {
                return refusalOutcome(input, buildSystem, transaction, snapshot, Fate.SUCCEEDED);
            }
            var latest = latestGateRow(snapshot.rows(), input.gateKind(), buildSystem);
            boolean alreadyStamped = latest != null && latest.kind() == Kind.BUILD
                    && ChangeLedgerRecord.Outcome.SUCCEEDED.equals(latest.outcome())
                    && input.worktreeSha().equals(latest.worktreeSha())
                    && Objects.equals(derived.head(), latest.head())
                    && covers(latest, derived.modules());
            if (alreadyStamped) {
                return new Outcome.Done("gate_facts persisted; fresh row already stamped for " + input.gateKind());
            }
            appendIn(transaction, buildGateRow(input, ChangeLedgerRecord.Outcome.SUCCEEDED, buildSystem));
            return new Outcome.Done("gate_facts persisted; fresh build row stamped for " + input.gateKind()
                    + " (assurance_verdict: full)");
        }
    }

    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); the baseline-red write keeps the durable proof or reports failure
    private Outcome stampRed(JobRecord job, GateInput input) {
        var buildSystem = BuildOutputParser.buildSystem(job);
        var problem = leftOutTests(job, input).orElse(populationProblem(job, input, false));
        if (problem != null) {
            return stampFailedGateRow(input, buildSystem, "gate_facts persisted; failed build row ",
                    "; baseline attribution withheld from the ledger: " + problem);
        }
        var verdict = evaluateVerdict(input);
        var factsText = String.join("; ", verdict.facts());
        var failedRow = failedRowOfUnexplainedRed(input, buildSystem, verdict, factsText);
        if (failedRow.isPresent()) {
            return failedRow.get();
        }
        boolean baselineProofDurable = false;
        try {
            try (var transaction = lockManager.openTransaction()) {
                transaction.acquire(ledgerScope.lockKey());
                var snapshot = snapshot(ledger.read(transaction));
                if (snapshot.hasRefusal()) {
                    return refusalOutcome(input, buildSystem, transaction, snapshot, Fate.FAILED);
                }
                var row = baselineRedRow(input, verdict, buildSystem);
                var present = presentBaselineRed(latestGateRow(snapshot.rows(), input.gateKind(), buildSystem),
                        input, row);
                if (present.isEmpty()) {
                    appendIn(transaction, row);
                }
                baselineProofDurable = true;
                return new Outcome.Done("gate_facts persisted; baseline_red row "
                        + (present.isPresent() ? ALREADY_PRESENT : STAMPED) + FOR + input.gateKind()
                        + " at " + input.worktreeSha() + "; assurance_verdict: degraded; baseline diagnostics: "
                        + verdict.baseline().size() + "; fingerprints accepted by the row: "
                        + acceptedFingerprints(present.orElse(row)).size() + "; " + baselineDebtReport(verdict)
                        + "; " + factsText);
            }
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException e) {
            if (baselineProofDurable) {
                return new Outcome.Failed(
                        "the change-ledger row of %s failed; the baseline_red row remains authoritative: %s"
                                .formatted(job.jobId(), e.getMessage()), e);
            }
            throw e;
        }
    }

    /**
     * The {@code baseline_red} row of an explained red. {@link #failedRowOfUnexplainedRed} has turned every red away
     * that {@link BaselineRedRow#fromVerdict} writes no row for, so an empty answer here is a fault of the step, and
     * it fails closed as one.
     */
    private ChangeLedgerRecord baselineRedRow(GateInput input, BaselineVerdict verdict, String buildSystem) {
        var spec = BaselineRedRow.RowSpec.builder()
                .gateKind(input.gateKind()).worktreeSha(input.worktreeSha()).modules(input.derived().modules())
                .buildSystem(buildSystem).mergeBase(input.mergeBase()).baseCommit(input.baseCommit())
                .proofSource(input.proofSource()).recordedAt(Instant.now(clock)).build();
        return BaselineRedRow.fromVerdict(spec, verdict, input.coverageOnlyFailure())
                .orElseThrow(() -> new IllegalStateException("an explained red has no baseline_red row"));
    }

    /**
     * The latest row of the gate and build system where it already is the {@code baseline_red} row of this red: one of the same
     * {@code worktree_sha} that covers the modules and accepts every failure the new row would accept; empty where
     * the new row has to be appended. The merge barrier reads the union of the fingerprints of the rows of a check and
     * tree, so a red with a failure the latest row does not name adds its own row; the fingerprints compared are
     * those of the row {@link BaselineRedRow#fromVerdict} built, never a second computation. The row returned is the
     * one that stays authoritative, so the report counts its fingerprints, which can be more than the new row's.
     */
    private static Optional<ChangeLedgerRecord> presentBaselineRed(@Nullable ChangeLedgerRecord latest,
            GateInput input, ChangeLedgerRecord row) {
        if (latest == null || latest.kind() != Kind.BASELINE_RED
                || !input.worktreeSha().equals(latest.worktreeSha()) || !covers(latest, input.derived().modules())
                || !acceptedFingerprints(latest).containsAll(acceptedFingerprints(row))) {
            return Optional.empty();
        }
        return Optional.of(latest);
    }

    private static List<String> acceptedFingerprints(ChangeLedgerRecord baselineRed) {
        return Objects.requireNonNull(baselineRed.baseline(), "the baseline of a baseline_red row").fingerprints();
    }

    /**
     * Records a failed {@code build} row for a red the baseline does not explain: a plan-caused failure, more failing
     * tests than the baseline proves, coverage debt without the supplied fact that coverage is the gate's only failure
     * (also where a warning of the base stands beside the debt), a baseline whose error-severity diagnostics say that
     * the build failed and not what failed, or neither debt nor an error-severity baseline diagnostic that explains
     * it. An error-severity test-count summary on the baseline explains no red and withholds the row of the debt
     * beside it, so that red is reported as the last of these cases; a line that names nothing withholds it too, and
     * that red is reported as the case before it.
     * <p>
     * A failure of the base explains the red only where the parse filed every failure of the run
     * ({@link ParsedBuild#everyFailureFiled()}); otherwise the row is a failed {@code build} row as well. A red that
     * rests on the coverage debt does not read that member: it holds no error-severity diagnostic, and its proof is the
     * supplied fact that coverage is the only failure.
     *
     * @return the outcome of the failed row, or empty where the baseline explains the red
     */
    private Optional<Outcome> failedRowOfUnexplainedRed(GateInput input, String buildSystem, BaselineVerdict verdict,
            String factsText) {
        if (!verdict.planCaused().isEmpty() || !verdict.planCausedCoverageFailures().isEmpty()) {
            var remainder = verdict.planCaused().stream()
                    .map(FailureFingerprint::of).sorted().toList();
            var coverageModules = verdict.planCausedCoverageFailures().stream()
                    .map(BaselineVerdictEngine.CoverageFailure::module).distinct().sorted().toList();
            return Optional.of(stampFailedGateRow(input, buildSystem,
                    "gate_facts persisted; plan-caused red recorded without a "
                            + "baseline_red row: failed build row ",
                    "; plan-caused diagnostics: " + verdict.planCaused().size() + " " + remainder
                            + ", plan-caused coverage failures: " + verdict.planCausedCoverageFailures().size() + " "
                            + coverageModules + ", " + baselineDebtReport(verdict) + "; " + factsText));
        }
        Optional<String> uncovered = unattributedFailingTests(input, verdict);
        if (uncovered.isPresent()) {
            return Optional.of(stampFailedGateRow(input, buildSystem, "gate_facts persisted; " + uncovered.get()
                    + " are not covered by baseline diagnostics; failed build row ",
                    WITHOUT_BASELINE_RED_ROW + factsText));
        }
        if (BaselineRedRow.explainsRed(verdict, false) && !input.parsedBuild().everyFailureFiled()) {
            return Optional.of(stampFailedGateRow(input, buildSystem,
                    "gate_facts persisted; the parser did not file a diagnostic "
                            + "for every failure the log states, so a failure of the baseline explains no red; failed build "
                            + "row ", WITHOUT_BASELINE_RED_ROW + factsText));
        }
        if (BaselineRedRow.explainsRed(verdict, input.coverageOnlyFailure())) {
            return Optional.empty();
        }
        if (BaselineRedRow.explainsRed(verdict, true)) {
            return Optional.of(stampFailedGateRow(input, buildSystem,
                    "gate_facts persisted; coverage is not shown to be the gate's "
                            + "only failure, so the baseline debt alone explains no red; failed build row ",
                    WITHOUT_BASELINE_RED_ROW + baselineDebtReport(verdict) + "; " + factsText));
        }
        if (BaselineRedRow.holdsUnnamedFailure(verdict)) {
            return Optional.of(stampFailedGateRow(input, buildSystem,
                    "gate_facts persisted; the error-severity baseline "
                            + "diagnostics say that the build failed and not what failed, so they explain no red; failed "
                            + "build row ", WITHOUT_BASELINE_RED_ROW + factsText));
        }
        return Optional.of(stampFailedGateRow(input, buildSystem,
                "gate_facts persisted; no error-severity baseline diagnostic "
                        + "explains the red; failed build row ", WITHOUT_BASELINE_RED_ROW + factsText));
    }

    private Outcome stampFailedGateRow(GateInput input, String buildSystem, String prefix, String suffix) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(ledgerScope.lockKey());
            var snapshot = snapshot(ledger.read(transaction));
            if (snapshot.hasRefusal()) {
                return refusalOutcome(input, buildSystem, transaction, snapshot, Fate.FAILED);
            }
            var latest = latestGateRow(snapshot.rows(), input.gateKind(), buildSystem);
            if (alreadyStampedGateRow(latest, input, ChangeLedgerRecord.Outcome.FAILED)) {
                return new Outcome.Done(prefix + ALREADY_PRESENT + suffix);
            }
            appendIn(transaction, buildGateRow(input, ChangeLedgerRecord.Outcome.FAILED, buildSystem));
            return new Outcome.Done(prefix + STAMPED + suffix);
        }
    }

    private Outcome stampInterrupted(JobRecord job, GateInput input, Fate fate) {
        var buildSystem = BuildOutputParser.buildSystem(job);
        var outcome = outcomeOf(fate);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(ledgerScope.lockKey());
            var snapshot = snapshot(ledger.read(transaction));
            if (snapshot.hasRefusal()) {
                return refusalOutcome(input, buildSystem, transaction, snapshot, fate);
            }
            var latest = latestGateRow(snapshot.rows(), input.gateKind(), buildSystem);
            boolean alreadyStamped = alreadyStampedGateRow(latest, input, outcome);
            if (!alreadyStamped) {
                appendIn(transaction, buildGateRow(input, outcome, buildSystem));
            }
            return new Outcome.Done("gate_facts persisted; interrupted gate recorded without baseline attribution: "
                    + fate.wireName() + BUILD_ROW + (alreadyStamped ? ALREADY_PRESENT : STAMPED) + FOR
                    + input.gateKind() + " at " + input.worktreeSha());
        }
    }

    @SuppressWarnings("java:S1181") // last-resort handler recorded in ADR 035 class (c); a refused ledger row already fails, the failed row is reported
    private Outcome refusalOutcome(GateInput input, String buildSystem, LockTransaction transaction,
            LedgerSnapshot snapshot, Fate fate) {
        var reason = snapshot.refusalReport();
        if (fate == Fate.SUCCEEDED) {
            return new Outcome.Failed(reason);
        }
        var outcome = outcomeOf(fate);
        var latest = latestGateRow(snapshot.rows(), input.gateKind(), buildSystem);
        if (alreadyStampedGateRow(latest, input, outcome)) {
            return new Outcome.Failed(reason + BUILD_ROW + ALREADY_PRESENT + FOR + input.gateKind());
        }
        try {
            appendIn(transaction, buildGateRow(input, outcome, buildSystem));
            return new Outcome.Failed(reason + BUILD_ROW + STAMPED + FOR + input.gateKind());
            // cui-rewrite:disable InvalidExceptionUsageRecipe
        } catch (RuntimeException rowFailure) {
            return new Outcome.Failed(reason + BUILD_ROW + "could not be recorded: "
                    + rowFailure.getMessage(), rowFailure);
        }
    }

    private record RecoveryAppend(boolean stamped, @Nullable String refusalReport) {
    }

    private RecoveryAppend appendGateRowNow(GateInput input, ChangeLedgerRecord.Outcome outcome, String buildSystem) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(ledgerScope.lockKey());
            var snapshot = snapshot(ledger.read(transaction));
            var latest = latestGateRow(snapshot.rows(), input.gateKind(), buildSystem);
            if (alreadyStampedGateRow(latest, input, outcome)) {
                return new RecoveryAppend(false, snapshot.hasRefusal() ? snapshot.refusalReport() : null);
            }
            appendIn(transaction, buildGateRow(input, outcome, buildSystem));
            return new RecoveryAppend(true, snapshot.hasRefusal() ? snapshot.refusalReport() : null);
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

    private ChangeLedgerRecord buildGateRow(GateInput input, ChangeLedgerRecord.Outcome outcome, String buildSystem) {
        var derived = input.derived();
        return ChangeLedgerRecord.builder().kind(Kind.BUILD).worktreeSha(input.worktreeSha())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(input.gateKind())
                .buildSystem(buildSystem).outcome(outcome).head(derived.head()).dirtyPaths(derived.dirtyPaths())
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

    /**
     * The failing tests of the run where the baseline proves fewer of them, as the report names them. The failing
     * tests of the run are the measured count; where the parser measured none, they are the failing tests its
     * test-count summaries state ({@link TestCountSummaries#statedFailing(List)}), so a summary the baseline match
     * accepted on its failing count is never the only word on them.
     *
     * @return what the report calls the uncovered failing tests, or empty where the baseline proves each of them
     */
    private static Optional<String> unattributedFailingTests(GateInput input, BaselineVerdict verdict) {
        boolean measured = input.parsedBuild().testCounts() instanceof TestCounts.Measured;
        long failing = input.parsedBuild().testCounts() instanceof TestCounts.Measured counts ? counts.failed()
                : TestCountSummaries.statedFailing(input.parsedBuild().diagnostics());
        if (failing <= 0 || provenBaselineTests(verdict) >= failing) {
            return Optional.empty();
        }
        return Optional.of(measured ? "measured failing tests" : "the failing tests the test-count summaries state");
    }

    /**
     * The failing tests the baseline proves, counted by test and not by line
     * ({@link BuildToolLines#failingTests(List)}).
     */
    private static long provenBaselineTests(BaselineVerdict verdict) {
        return BuildToolLines.failingTests(verdict.baseline());
    }

    private static String baselineDebtReport(BaselineVerdict verdict) {
        var debtModules = verdict.baselineDebt().stream().map(BaselineVerdict.BaselineDebt::module).toList();
        return "baseline_debt: " + verdict.baselineDebt().size() + " " + debtModules;
    }

}
