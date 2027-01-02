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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline;
import de.planmarshall.core.store.ChangeLedgerRecord.Baseline.ProofSource;
import de.planmarshall.core.store.ChangeLedgerRecord.Expect;
import de.planmarshall.core.store.ChangeLedgerRecord.ExpectResult;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;

/**
 * The {@code baseline_red} row of {@code change-ledger.jsonl} (Store Schemas § Change Ledger Record; Job Runtime § Gate
 * Honesty Verification, item 4): the server's proof that a red gate is red only through failures already present on
 * the base, bound to the gate's {@code worktree_sha}, merge base, base commit, proof source and the digest of the
 * accepted diagnostics.
 * <p>
 * A row is written only for a red whose every failure is baseline-only and which a baseline failure explains — an
 * error-severity baseline diagnostic that is no test-count summary and names what failed,
 * or an unchanged-module coverage debt where the caller supplies the fact that coverage is the gate's only failure
 * ({@link #explainsRed(BaselineVerdict, boolean)}): a mixed or plan-caused red returns no row, and a warnings-only
 * baseline without debt returns none. A diagnostic names what failed ({@link BuildToolLines#namesWhatFailed(Diagnostic)})
 * by its file, its failing test or its unresolved artifact. Every other line without a file says that the build failed
 * and not what failed, so a red whose baseline holds such lines alone is not explained: the plan and the base can fail
 * in one task over different findings the parser did not file. The verdict cannot establish
 * that fact itself: an error the parser did not file leaves the baseline and plan-caused lists as empty as a build
 * whose only failure is the coverage threshold, and only the caller knows which failure of the gate is the coverage
 * one. Without the supplied fact no row rests on debt alone. Beside the fact, a warning that is also on the base does
 * not withhold the row, because a warning is no failure of the gate; an error-severity test-count summary on the
 * baseline does, because a failed test count contradicts the fact. A fail-closed verdict reports no debt and attributes
 * every coverage failure to the plan, so it writes no {@code baseline_red} row. A red that rests on the debt carries
 * {@link ProofSource#BASELINE_DEBT_ONLY} instead of a base proof, because the coverage comparison is the proof it
 * rests on, and it accepts the fingerprints of the debt alone, never those of the baseline warnings. The digest is the
 * lower-case SHA-256 of the sorted distinct fingerprints joined by line feeds, so the row's {@code fingerprints} and
 * its digest state one value.
 *
 * @since 0.1
 */
@UtilityClass
public class BaselineRedRow {

    /**
     * The provenance of a {@code baseline_red} row: the red gate, the gate's tree and module scope, and the base proof
     * the row is bound to.
     *
     * @param gateKind    the red gate notation
     * @param worktreeSha the gate's {@code worktree_sha}
     * @param modules     the module scope of the run
     * @param buildSystem the build system that ran the gate; {@code null} for a {@code ci_check} gate
     * @param mergeBase   the 40-hex merge base
     * @param baseCommit  the 40-hex base commit the proof rests on: the commit whose result proved the failures, or
     *                    for a debt-only row the commit the coverage comparison was taken against
     * @param proofSource where the proof came from
     * @param recordedAt  the instant the row is recorded
     * @since 0.1
     */
    @Builder
    public record RowSpec(String gateKind, String worktreeSha, List<String> modules, @Nullable String buildSystem,
    String mergeBase, String baseCommit, ProofSource proofSource, Instant recordedAt) {

        /**
         * Validates the members and freezes the module list.
         *
         * @throws NullPointerException if a required member is null
         */
        public RowSpec {
            Objects.requireNonNull(gateKind, "gateKind");
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
            Objects.requireNonNull(mergeBase, "mergeBase");
            Objects.requireNonNull(baseCommit, "baseCommit");
            Objects.requireNonNull(proofSource, "proofSource");
            Objects.requireNonNull(recordedAt, "recordedAt");
        }
    }

    /**
     * The sorted distinct failure fingerprints of the accepted diagnostics.
     *
     * @param diagnostics the accepted diagnostics
     * @return the fingerprints, sorted and distinct
     */
    public static List<String> fingerprintsOf(List<Diagnostic> diagnostics) {
        Objects.requireNonNull(diagnostics, "diagnostics");
        var fingerprints = new TreeSet<String>();
        for (Diagnostic diagnostic : diagnostics) {
            fingerprints.add(FailureFingerprint.of(diagnostic));
        }
        return List.copyOf(fingerprints);
    }

    /**
     * Computes the diagnostics digest over the sorted distinct fingerprints.
     *
     * @param fingerprints the accepted fingerprints
     * @return the lower-case SHA-256 of the sorted distinct fingerprints joined by line feeds
     */
    public static String diagnosticsDigest(List<String> fingerprints) {
        Objects.requireNonNull(fingerprints, "fingerprints");
        var sorted = new TreeSet<>(fingerprints);
        var framed = String.join("\n", sorted);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(framed.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("the runtime does not provide SHA-256", e);
        }
    }

    /**
     * Builds the {@code baseline_red} row for an all-baseline red gate.
     *
     * @param spec         the row provenance: gate, tree, module scope, merge base, base commit, proof source and
     *                     recorded instant
     * @param accepted     the accepted baseline diagnostics, non-empty
     * @param baselineDebt the accepted baseline coverage-debt findings
     * @return the row
     * @throws IllegalArgumentException if no accepted diagnostic or debt is present
     */
    public static ChangeLedgerRecord row(RowSpec spec, List<Diagnostic> accepted,
            List<BaselineVerdict.BaselineDebt> baselineDebt) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(accepted, "accepted");
        Objects.requireNonNull(baselineDebt, "baselineDebt");
        var fingerprints = new TreeSet<>(fingerprintsOf(accepted));
        for (var debt : baselineDebt) {
            fingerprints.add(FailureFingerprint.of(FailureFingerprint.BUILD_CLASS, "coverage",
                    debt.module(), debt.message()));
        }
        if (fingerprints.isEmpty()) {
            throw new IllegalArgumentException("a baseline_red row names at least one accepted fingerprint");
        }
        var acceptedFingerprints = List.copyOf(fingerprints);
        var baseline = new Baseline(spec.gateKind(), spec.mergeBase(), spec.baseCommit(), spec.proofSource(),
                diagnosticsDigest(acceptedFingerprints), acceptedFingerprints);
        return ChangeLedgerRecord.builder().kind(Kind.BASELINE_RED).worktreeSha(spec.worktreeSha())
                .worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION).gateKind(spec.gateKind())
                .buildSystem(spec.buildSystem()).modules(spec.modules()).outcome(Outcome.FAILED).expect(Expect.RED)
                .expectResult(ExpectResult.EXPECTED_RED).baseline(baseline).recordedAt(spec.recordedAt()).build();
    }

    /**
     * Whether the verdict carries a failure that explains the red: at least one error-severity baseline diagnostic that
     * is no test-count summary and names what failed ({@link BuildToolLines#namesWhatFailed(Diagnostic)}), or an
     * unchanged-module coverage debt beside the supplied fact that coverage is the gate's only failure. Debt explains
     * the red only when the verdict holds no plan-caused diagnostic, no plan-caused coverage failure and no
     * error-severity baseline diagnostic. A warning that is also on the base does not matter, because a
     * warning is no failure of the gate, while an error-severity test-count summary on the baseline withholds the
     * explanation, because a failed test count contradicts the fact, and so does an error-severity line that
     * names nothing. A warnings-only baseline without debt explains nothing, and neither does an empty baseline or one
     * of lines that name nothing. Debt alone explains nothing: parsed diagnostics or measured test
     * counts say that the build ran, not why it failed, so the fact is the caller's to supply and its absence fails
     * closed. A red that an error-severity baseline diagnostic explains does not need the fact.
     *
     * @param verdict             the baseline verdict of the red gate
     * @param coverageOnlyFailure whether the caller established that the coverage threshold is the gate's only
     *                            failure; {@code false} when it did not or could not
     * @return whether a baseline failure explains the red
     */
    public static boolean explainsRed(BaselineVerdict verdict, boolean coverageOnlyFailure) {
        Objects.requireNonNull(verdict, "verdict");
        return explainedByBaselineError(verdict) || explainedByDebt(verdict, coverageOnlyFailure);
    }

    /**
     * Whether the baseline of a verdict holds an error-severity line that says that the build failed and not what
     * failed. A caller that found the red unexplained reads it to say why: the base failed too, but its lines do not
     * say over what. A test-count summary is none of these lines, because it says that tests failed.
     *
     * @param verdict the baseline verdict of the red gate
     * @return whether an error-severity baseline diagnostic is no test-count summary and names nothing that failed
     */
    public static boolean holdsUnnamedFailure(BaselineVerdict verdict) {
        return verdict.baseline().stream().anyMatch(diagnostic -> diagnostic.severity() == Severity.ERROR
                && !TestCountSummaries.isSummary(diagnostic)
                && !BuildToolLines.namesWhatFailed(diagnostic));
    }

    private static boolean explainedByBaselineError(BaselineVerdict verdict) {
        return verdict.baseline().stream()
                .anyMatch(diagnostic -> diagnostic.severity() == Severity.ERROR
                        && !TestCountSummaries.isSummary(diagnostic)
                        && BuildToolLines.namesWhatFailed(diagnostic));
    }

    private static boolean explainedByDebt(BaselineVerdict verdict, boolean coverageOnlyFailure) {
        return coverageOnlyFailure
                && verdict.planCaused().isEmpty()
                && verdict.planCausedCoverageFailures().isEmpty()
                && !verdict.baselineDebt().isEmpty()
                && verdict.baseline().stream().noneMatch(diagnostic -> diagnostic.severity() == Severity.ERROR);
    }

    /**
     * Returns the row to write for a verdict, or empty when the red is mixed, plan-caused or not provable (no explaining
     * failure, or no accepted diagnostic or debt). A red that an error-severity baseline diagnostic explains keeps the
     * proof source of the spec and accepts every baseline diagnostic and every debt finding. A red that rests on the
     * debt, written only beside the supplied fact that coverage is the gate's only failure, carries
     * {@link ProofSource#BASELINE_DEBT_ONLY} as its proof source, because the coverage comparison is the proof it rests
     * on rather than a base failure, and its fingerprints and digest are those of the debt alone: a warning that is
     * also on the base is no accepted failure.
     *
     * @param spec                the row provenance: gate, tree, module scope, merge base, base commit, proof source
     *                            and recorded instant
     * @param verdict             the baseline verdict of the red gate
     * @param coverageOnlyFailure whether the caller established that the coverage threshold is the gate's only
     *                            failure; {@code false} when it did not or could not
     * @return the row, or empty when no baseline-only red is proven
     */
    public static Optional<ChangeLedgerRecord> fromVerdict(RowSpec spec, BaselineVerdict verdict,
            boolean coverageOnlyFailure) {
        Objects.requireNonNull(spec, "spec");
        Objects.requireNonNull(verdict, "verdict");
        if (!verdict.planCaused().isEmpty()
                || !verdict.planCausedCoverageFailures().isEmpty()
                || !explainsRed(verdict, coverageOnlyFailure)) {
            return Optional.empty();
        }
        if (explainedByBaselineError(verdict)) {
            return Optional.of(row(spec, verdict.baseline(), verdict.baselineDebt()));
        }
        var debtSpec = new RowSpec(spec.gateKind(), spec.worktreeSha(), spec.modules(), spec.buildSystem(),
                spec.mergeBase(), spec.baseCommit(), ProofSource.BASELINE_DEBT_ONLY, spec.recordedAt());
        return Optional.of(row(debtSpec, List.of(), verdict.baselineDebt()));
    }
}
