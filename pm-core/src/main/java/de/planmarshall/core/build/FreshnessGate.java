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

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.FreshnessVerdict.Basis;
import de.planmarshall.core.build.FreshnessVerdict.Reason;
import de.planmarshall.core.build.FreshnessVerdict.Status;
import de.planmarshall.core.discovery.RoutePrecedence;
import de.planmarshall.core.domain.BuildClass;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Expect;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;

/**
 * Pure derivation of the Worktree Freshness Gate (Phase Workflows § Worktree Freshness Gate).
 * <p>
 * All inputs — ledger rows, live {@code worktree_sha}, build-map precedence, committed diff paths since a build's
 * {@code head}, and currently dirty paths — arrive as values or through seams; no {@code git} process or store is
 * touched here.
 * <p>
 * For each required build notation, the gate examines the latest {@code build} row of that notation (excluding
 * {@code expect == red} rows):
 * <ul>
 * <li>If its outcome is not {@link Outcome#SUCCEEDED}, the gate is {@link Status#STALE} with
 * {@link Reason#LAST_BUILD_FAILED} and never falls back to an earlier succeeded row.</li>
 * <li>If its {@code worktree_sha} is {@code unavailable}, the gate is {@link Status#UNDECIDABLE}.</li>
 * <li>If its {@code worktree_sha} and {@code worktree_sha_version} match the live tree, the notation is
 * {@link Status#FRESH} with {@link Basis#WORKTREE_SHA_MATCH}.</li>
 * <li>Otherwise, the union of {@code git diff --name-only <head>..HEAD}, paths dirty now, and paths dirty at build time
 * is classified through {@link RoutePrecedence}. When every path is routed {@link BuildClass#NONE}, the notation is
 * {@link Status#FRESH} with {@link Basis#BUILD_NEUTRAL_SINCE_BUILD}; otherwise it is {@link Status#STALE} with
 * {@link Reason#TREE_MODIFIED_SINCE_BUILD} naming the non-build-neutral paths. An unclaimed path is not build-neutral
 * and makes the gate stale.</li>
 * </ul>
 *
 * @since 0.1
 */
@UtilityClass
public class FreshnessGate {

    /**
     * All inputs required to evaluate the freshness gate without touching git or disk.
     *
     * @param ledgerReadable      whether the change ledger was read cleanly
     * @param ledgerRows          the parsed change-ledger rows in ledger order
     * @param registeredNotations the build notations registered by the project
     * @param requiredNotations   the build notations required for the plan's realized footprint
     * @param requiredModules     per notation, the required modules with their build system that the rows must cover;
     *                            an entry with an empty set requires whole-tree rows, one whole-tree row of every
     *                            build system named in {@code buildSystems}, and a notation with no entry requires
     *                            whole-tree rows too because the footprint scope is unknown
     * @param buildSystems        the project's build systems; a whole-tree requirement asks for one whole-tree row of
     *                            every one of them, and an empty set names none
     * @param buildNotNecessary   whether the build decision over the realized footprint is {@code not_necessary}
     * @param liveWorktreeSha     the current working-tree digest, or {@code unavailable}
     * @param routePrecedence     the project's build-map precedence classifier
     * @param diffPathsSinceHead  seam returning {@code git diff --name-only <head>..HEAD} paths for a build's {@code head}
     * @param dirtyPathsNow       the paths git status currently reports as changed or untracked
     * @since 0.1
     */
    @Builder
    public record Input(
    boolean ledgerReadable,
    List<ChangeLedgerRecord> ledgerRows,
    Set<String> registeredNotations,
    Set<String> requiredNotations,
    Map<String, Set<GateJobs.RequiredModule>> requiredModules,
    Set<String> buildSystems,
    boolean buildNotNecessary,
    String liveWorktreeSha,
    RoutePrecedence routePrecedence,
    Function<String, List<String>> diffPathsSinceHead,
    List<String> dirtyPathsNow) {

        /**
         * Validates and copies the input collections.
         *
         * @throws NullPointerException if any component is {@code null}
         */
        public Input {
            ledgerRows = List.copyOf(Objects.requireNonNull(ledgerRows, "ledgerRows"));
            registeredNotations = Set.copyOf(Objects.requireNonNull(registeredNotations, "registeredNotations"));
            requiredNotations = Set.copyOf(Objects.requireNonNull(requiredNotations, "requiredNotations"));
            Objects.requireNonNull(requiredModules, "requiredModules");
            var modules = new LinkedHashMap<String, Set<GateJobs.RequiredModule>>();
            requiredModules.forEach((notation, modulePaths) -> modules.put(
                    Objects.requireNonNull(notation, "notation"), Set.copyOf(modulePaths)));
            requiredModules = Collections.unmodifiableMap(modules);
            buildSystems = Set.copyOf(Objects.requireNonNull(buildSystems, "buildSystems"));
            Objects.requireNonNull(liveWorktreeSha, "liveWorktreeSha");
            Objects.requireNonNull(routePrecedence, "routePrecedence");
            Objects.requireNonNull(diffPathsSinceHead, "diffPathsSinceHead");
            dirtyPathsNow = List.copyOf(Objects.requireNonNull(dirtyPathsNow, "dirtyPathsNow"));
        }
    }

    /**
     * Evaluates the freshness gate for the given inputs.
     *
     * @param input the pure freshness gate inputs
     * @return the freshness verdict
     * @throws NullPointerException if {@code input} is {@code null}
     */
    public static FreshnessVerdict evaluate(Input input) {
        Objects.requireNonNull(input, "input");
        if (!input.ledgerReadable()) {
            return FreshnessVerdict.stale(Reason.LEDGER_UNREADABLE);
        }
        if (hasUnrecognizedBuildNotation(input.ledgerRows(), input.registeredNotations())) {
            return FreshnessVerdict.stale(Reason.UNRECOGNIZED_BUILD_NOTATION);
        }
        if (!ChangeLedgerRecord.isMeasuredDigest(input.liveWorktreeSha())) {
            return FreshnessVerdict.undecidable();
        }
        if (input.buildNotNecessary() || input.requiredNotations().isEmpty()) {
            return FreshnessVerdict.exempt();
        }
        return evaluateRequired(input);
    }

    /**
     * Whether the build map classifies the given repository-relative path as build-neutral ({@link BuildClass#NONE}).
     * An unclaimed path is never build-neutral.
     *
     * @param path            the repository-relative path
     * @param routePrecedence the build-map precedence classifier
     * @return {@code true} only when the winning route exists and has {@link BuildClass#NONE}
     */
    public static boolean isBuildNeutral(String path, RoutePrecedence routePrecedence) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(routePrecedence, "routePrecedence");
        return routePrecedence.classify(path)
                .map(claim -> claim.entry().buildClass() == BuildClass.NONE)
                .orElse(false);
    }

    private static FreshnessVerdict evaluateRequired(Input input) {
        var evaluation = new RequiredEvaluation(anySucceededBuild(input.ledgerRows()));
        for (String notation : new TreeSet<>(input.requiredNotations())) {
            Optional<FreshnessVerdict> undecidable = evaluateNotation(input, notation, evaluation);
            if (undecidable.isPresent()) {
                return undecidable.get();
            }
        }
        return evaluation.verdict();
    }

    private static Optional<FreshnessVerdict> evaluateNotation(Input input, String notation,
            RequiredEvaluation evaluation) {
        var required = input.requiredModules().getOrDefault(notation, Set.of());
        var jobs = GateJobs.jobs(required, input.buildSystems());
        if (jobs.isEmpty()) {
            evaluation.recordMissingNotation();
            return Optional.empty();
        }
        for (var job : jobs) {
            Optional<FreshnessVerdict> undecidable = evaluateJob(input, notation, job, evaluation);
            if (undecidable.isPresent()) {
                return undecidable;
            }
        }
        return Optional.empty();
    }

    private static Optional<FreshnessVerdict> evaluateJob(Input input, String notation, GateJobs.Job job,
            RequiredEvaluation evaluation) {
        for (@Nullable String module : jobUnits(job)) {
            FreshnessVerdict verdict = evaluateUnit(input, notation, job.buildSystem(), module,
                    evaluation.anyBuildSucceeded());
            if (verdict.status() == Status.UNDECIDABLE) {
                return Optional.of(verdict);
            }
            evaluation.recordVerdict(verdict, job.buildSystem());
        }
        return Optional.empty();
    }

    private static List<@Nullable String> jobUnits(GateJobs.Job job) {
        if (job.modules().isEmpty()) {
            return Collections.singletonList(null);
        }
        return List.copyOf(new TreeSet<>(job.modules()));
    }

    private static final class RequiredEvaluation {

        private final boolean anyBuildSucceeded;
        private final Set<String> modifyingPaths = new TreeSet<>();
        private final TreeMap<String, TreeSet<String>> missingModules = new TreeMap<>();
        @Nullable
        private Reason nonDeltaReason;
        private Basis aggregatedBasis = Basis.WORKTREE_SHA_MATCH;

        private RequiredEvaluation(boolean anyBuildSucceeded) {
            this.anyBuildSucceeded = anyBuildSucceeded;
        }

        private boolean anyBuildSucceeded() {
            return anyBuildSucceeded;
        }

        private void recordMissingNotation() {
            nonDeltaReason = higherPriority(nonDeltaReason, Reason.MISSING_MODULE_BUILD);
            missingModules.putIfAbsent("", new TreeSet<>());
        }

        private void recordVerdict(FreshnessVerdict verdict, String buildSystem) {
            if (verdict.status() != Status.STALE) {
                recordBasis(verdict.basis());
                return;
            }
            recordStale(verdict, buildSystem);
        }

        private void recordBasis(Basis basis) {
            if (basis == Basis.BASELINE_RED) {
                aggregatedBasis = Basis.BASELINE_RED;
            } else if (basis == Basis.BUILD_NEUTRAL_SINCE_BUILD && aggregatedBasis != Basis.BASELINE_RED) {
                aggregatedBasis = Basis.BUILD_NEUTRAL_SINCE_BUILD;
            }
        }

        private void recordStale(FreshnessVerdict verdict, String buildSystem) {
            Reason reason = Objects.requireNonNull(verdict.reason(), "stale verdict reason");
            if (reason == Reason.TREE_MODIFIED_SINCE_BUILD) {
                modifyingPaths.addAll(verdict.modifyingPaths());
                return;
            }
            if (reason == Reason.MISSING_MODULE_BUILD) {
                var missing = verdict.missingJob();
                missingModules.computeIfAbsent(buildSystem, _ -> new TreeSet<>())
                        .addAll(missing == null ? Set.of() : missing.modules());
            }
            nonDeltaReason = higherPriority(nonDeltaReason, reason);
        }

        private FreshnessVerdict verdict() {
            if (nonDeltaReason != null) {
                if (nonDeltaReason == Reason.MISSING_MODULE_BUILD) {
                    var job = missingJob(missingModules);
                    return job != null ? FreshnessVerdict.staleMissingModuleBuild(job)
                            : FreshnessVerdict.stale(Reason.MISSING_MODULE_BUILD);
                }
                return FreshnessVerdict.stale(nonDeltaReason);
            }
            return modifyingPaths.isEmpty()
                    ? FreshnessVerdict.fresh(aggregatedBasis)
                    : FreshnessVerdict.treeModified(List.copyOf(modifyingPaths));
        }

        private static GateJobs.@Nullable Job missingJob(TreeMap<String, TreeSet<String>> missingModules) {
            if (missingModules.isEmpty()) {
                return null;
            }
            var entry = missingModules.firstEntry();
            if (entry.getKey().isEmpty()) {
                return null;
            }
            return new GateJobs.Job(entry.getKey(), Set.copyOf(entry.getValue()));
        }

        private static Reason higherPriority(@Nullable Reason current, Reason candidate) {
            if (current == null) {
                return candidate;
            }
            return priority(candidate) < priority(current) ? candidate : current;
        }

        private static int priority(Reason reason) {
            return switch (reason) {
                case LEDGER_UNREADABLE -> 0;
                case UNRECOGNIZED_BUILD_NOTATION -> 1;
                case LAST_BUILD_FAILED -> 2;
                case NO_SUCCESSFUL_BUILD -> 3;
                case MISSING_MODULE_BUILD -> 4;
                case TREE_MODIFIED_SINCE_BUILD -> 5;
                case WORKTREE_SHA_UNAVAILABLE -> 6;
            };
        }
    }

    private static FreshnessVerdict evaluateUnit(Input input, String notation, String buildSystem,
            @Nullable String module, boolean anyBuildSucceeded) {
        Optional<ChangeLedgerRecord> latestOpt = latestCoveringRow(input.ledgerRows(), notation, buildSystem,
                module);
        if (latestOpt.isEmpty()) {
            var missing = new GateJobs.Job(buildSystem, module == null ? Set.of() : Set.of(module));
            return anyBuildSucceeded || hasGateRow(input.ledgerRows(), notation, buildSystem)
                    ? FreshnessVerdict.staleMissingModuleBuild(missing)
                    : FreshnessVerdict.stale(Reason.NO_SUCCESSFUL_BUILD);
        }
        ChangeLedgerRecord latest = latestOpt.get();
        if (latest.kind() == Kind.BASELINE_RED) {
            return evaluateBaselineRed(input, latest);
        }
        if (latest.outcome() != Outcome.SUCCEEDED) {
            return FreshnessVerdict.stale(Reason.LAST_BUILD_FAILED);
        }
        if (!ChangeLedgerRecord.isMeasuredDigest(latest.worktreeSha())) {
            return FreshnessVerdict.undecidable();
        }
        if (latest.worktreeShaVersion() == ChangeLedgerRecord.WORKTREE_SHA_VERSION
                && latest.worktreeSha().equals(input.liveWorktreeSha())) {
            return FreshnessVerdict.fresh(Basis.WORKTREE_SHA_MATCH);
        }
        return evaluateBuildNeutral(input, latest);
    }

    private static FreshnessVerdict evaluateBaselineRed(Input input, ChangeLedgerRecord latest) {
        if (latest.baseline() == null || latest.gateKind() == null
                || !latest.gateKind().equals(latest.baseline().gateKind())) {
            return FreshnessVerdict.stale(Reason.LAST_BUILD_FAILED);
        }
        if (!ChangeLedgerRecord.isMeasuredDigest(latest.worktreeSha())) {
            return FreshnessVerdict.undecidable();
        }
        if (latest.worktreeShaVersion() == ChangeLedgerRecord.WORKTREE_SHA_VERSION
                && latest.worktreeSha().equals(input.liveWorktreeSha())) {
            return FreshnessVerdict.fresh(Basis.BASELINE_RED);
        }
        return FreshnessVerdict.stale(Reason.LAST_BUILD_FAILED);
    }

    private static FreshnessVerdict evaluateBuildNeutral(Input input, ChangeLedgerRecord latest) {
        String head = latest.head();
        if (head == null) {
            return FreshnessVerdict.stale(Reason.NO_SUCCESSFUL_BUILD);
        }
        List<String> diffPaths = Objects.requireNonNull(
                input.diffPathsSinceHead().apply(head), "diffPathsSinceHead");
        List<String> modifying = nonBuildNeutralPaths(
                union(diffPaths, input.dirtyPathsNow(), latest.dirtyPaths()),
                input.routePrecedence());
        return modifying.isEmpty()
                ? FreshnessVerdict.fresh(Basis.BUILD_NEUTRAL_SINCE_BUILD)
                : FreshnessVerdict.treeModified(modifying);
    }

    private static boolean hasUnrecognizedBuildNotation(List<ChangeLedgerRecord> rows, Set<String> registered) {
        for (ChangeLedgerRecord row : rows) {
            if ((row.kind() == Kind.BUILD || row.kind() == Kind.BASELINE_RED)
                    && (row.gateKind() == null || !registered.contains(row.gateKind()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean anySucceededBuild(List<ChangeLedgerRecord> rows) {
        for (ChangeLedgerRecord row : rows) {
            if ((isGateCandidate(row) && row.outcome() == Outcome.SUCCEEDED) || row.kind() == Kind.BASELINE_RED) {
                return true;
            }
        }
        return false;
    }

    private static Optional<ChangeLedgerRecord> latestCoveringRow(List<ChangeLedgerRecord> rows, String notation,
            String buildSystem, @Nullable String module) {
        @Nullable ChangeLedgerRecord latest = null;
        for (ChangeLedgerRecord row : rows) {
            boolean gateRow = isGateCandidate(row) || row.kind() == Kind.BASELINE_RED;
            if (gateRow && notation.equals(row.gateKind()) && buildSystem.equals(row.buildSystem())
                    && coversModule(row, module)) {
                latest = row;
            }
        }
        return Optional.ofNullable(latest);
    }

    private static boolean coversModule(ChangeLedgerRecord row, @Nullable String module) {
        if (module == null) {
            return row.modules().isEmpty();
        }
        return row.modules().isEmpty() || row.modules().contains(module);
    }

    private static boolean isGateCandidate(ChangeLedgerRecord row) {
        return row.kind() == Kind.BUILD && row.expect() != Expect.RED;
    }

    private static Set<String> union(Collection<String> diffPaths, Collection<String> dirtyNow,
            Collection<String> dirtyThen) {
        var combined = new TreeSet<String>();
        addNonEmpty(combined, diffPaths);
        addNonEmpty(combined, dirtyNow);
        addNonEmpty(combined, dirtyThen);
        return combined;
    }

    private static void addNonEmpty(Set<String> target, Collection<String> source) {
        for (String path : source) {
            if (path != null && !path.isEmpty()) {
                target.add(path);
            }
        }
    }

    private static List<String> nonBuildNeutralPaths(Collection<String> paths, RoutePrecedence routePrecedence) {
        return paths.stream()
                .filter(path -> !isBuildNeutral(path, routePrecedence))
                .toList();
    }

    private static boolean hasGateRow(List<ChangeLedgerRecord> rows, String notation, String buildSystem) {
        for (var row : rows) {
            if ((isGateCandidate(row) || row.kind() == Kind.BASELINE_RED) && notation.equals(row.gateKind())
                    && buildSystem.equals(row.buildSystem())) {
                return true;
            }
        }
        return false;
    }
}
