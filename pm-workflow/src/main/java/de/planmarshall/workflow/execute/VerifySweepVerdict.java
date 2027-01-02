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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.workflow.plan.VerificationScope;

/**
 * The verdict of the verify sweep of {@code execute.verify-sweep}: the exit of the state from the fates of the
 * sweep's constituents (its verification steps).
 * <ul>
 * <li>{@link Exit#CANCELLED}: the sweep itself was cancelled by the server or the operator.</li>
 * <li>{@link Exit#ALL_GREEN}: no constituent is charged to the plan, the tree is the one the sweep ran against, and
 * at least one constituent ran or the handed-in scope decision says that the realized change builds nothing.</li>
 * <li>{@link Exit#RED_INTERACTION}: every constituent charged to the plan failed with a verdict although it passed
 * in every per-deliverable build, the plan has at least two commits after the merge base, and the relocation
 * override was not applied. Each constituent is green alone and the sweep is red.</li>
 * <li>{@link Exit#RED}: every other case, a sweep of a stale tree included, and a sweep without a constituent for
 * which no scope decision says that nothing is to be built.</li>
 * </ul>
 * An empty list of constituents alone proves nothing: it is what a plan without a change a module builds has, and also
 * what a sweep nobody ran has. Only the scope decision tells them apart
 * ({@link VerificationScope.Decision#buildsNothing()}: known, no module, no path left unclaimed). Without one, and with
 * any other decision, the empty sweep is red.
 * <p>
 * A constituent that ended without a verdict ({@code failed_unparsed}, {@code refused}, {@code cancelled},
 * {@code timed_out}, {@code killed}, {@code indeterminate}) is red and charged to the plan; it is never green and
 * never an interaction. A constituent that failed with a verdict is not charged to the plan when its failures are
 * the baseline's: the {@link BaselineRedSource} says so, and without a source or without its proof the recorded
 * {@code baseline_red} row does: for each module of the step, or for the whole tree when it names none, the latest row
 * of the step's gate and build system that covers it is a proof of the working-tree hash the sweep ran against. Such a
 * constituent is listed, the assurance verdict is {@value #DEGRADED} and triage is required.
 *
 * @since 0.1
 */
@UtilityClass
public class VerifySweepVerdict {

    /** The assurance verdict of a sweep no baseline failure passed. */
    public static final String FULL = "full";

    /** The assurance verdict of a sweep that a baseline failure passed. */
    public static final String DEGRADED = "degraded";

    /** The fewest commits after the merge base an interaction of commits needs. */
    public static final int INTERACTION_COMMITS = 2;

    /** The exit of {@code execute.verify-sweep}. */
    public enum Exit {
        /** To {@code execute.exit-barrier}. */
        ALL_GREEN("all_green"),
        /** To {@code execute.localise-sweep}. */
        RED_INTERACTION("red_interaction"),
        /** To {@code execute.remediate-build} with the cause {@code sweep}. */
        RED("red"),
        /** To {@code execute.remediate-build} with the cause {@code sweep}. */
        CANCELLED("cancelled");

        private final String wireName;

        Exit(String wireName) {
            this.wireName = wireName;
        }

        /** @return the exit as the state catalogue spells it */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * One verification step of the sweep.
     *
     * @param gateKind             the step, as the ledger names gates
     * @param buildSystem          the build system that ran the step
     * @param outcome              how its build ended
     * @param passedPerDeliverable whether the step also ran in every per-deliverable build and passed there
     * @param modules              the modules its build was scoped to; empty for the whole tree
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Constituent(String gateKind, String buildSystem, Outcome outcome, boolean passedPerDeliverable,
    List<String> modules) {

        /** @throws NullPointerException if a component is {@code null} */
        public Constituent {
            Objects.requireNonNull(gateKind, "gateKind");
            Objects.requireNonNull(buildSystem, "buildSystem");
            Objects.requireNonNull(outcome, "outcome");
            modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
        }
    }

    /**
     * What the verdict reads.
     *
     * @param constituents          the steps of the sweep, in their order
     * @param cancelled             whether the sweep was cancelled by the server or the operator
     * @param staleTree             whether the tree changed since the sweep ran against it
     * @param commitsAfterMergeBase the plan's commits after the merge base
     * @param relocationOverride    whether the relocation override widened the sweep to the whole tree
     * @param worktreeSha           the working-tree hash the sweep ran against
     * @param ledger                the rows of the change ledger, read by the caller
     * @param scope                 the scope decision over the realized footprint the sweep was built from
     *                              ({@link VerificationScope#ofRealized}), which says why a sweep has no constituent;
     *                              {@code null} when the caller has none. It is read for a sweep without a constituent
     *                              alone
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Input(List<Constituent> constituents, boolean cancelled, boolean staleTree,
    int commitsAfterMergeBase, boolean relocationOverride, String worktreeSha, List<ChangeLedgerRecord> ledger,
    VerificationScope.@Nullable Decision scope) {

        /** @throws NullPointerException if a component other than the scope is {@code null} */
        public Input {
            constituents = List.copyOf(Objects.requireNonNull(constituents, "constituents"));
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            ledger = List.copyOf(Objects.requireNonNull(ledger, "ledger"));
        }
    }

    /**
     * The verdict of a sweep.
     *
     * @param exit             the exit of the state
     * @param assuranceVerdict {@value #DEGRADED} when a baseline failure passed, else {@value #FULL}
     * @param triageRequired   whether a failure is left for triage: a red sweep, and a baseline failure
     * @param charged          the steps charged to the plan, in the sweep's order
     * @param baselineRed      the steps red only through failures of the base, charged to nobody
     * @since 0.1
     */
    @Builder
    public record Verdict(Exit exit, String assuranceVerdict, boolean triageRequired, List<String> charged,
    List<String> baselineRed) {

        /** @return the remediation cause the exit writes: {@code sweep} for red and cancelled, else none */
        public Optional<RemediationCause> remediationCause() {
            return exit == Exit.RED || exit == Exit.CANCELLED ? Optional.of(RemediationCause.SWEEP)
                    : Optional.empty();
        }
    }

    /**
     * @param input    the sweep
     * @param baseline the source of the baseline-red proof; {@code null} when none is wired, and then the recorded
     *                 {@code baseline_red} row decides
     * @return the verdict
     * @throws NullPointerException if the input is {@code null}
     */
    public static Verdict of(Input input, @Nullable BaselineRedSource baseline) {
        Objects.requireNonNull(input, "input");
        var charged = new ArrayList<Constituent>();
        var baselineRed = new ArrayList<String>();
        for (var constituent : input.constituents()) {
            if (constituent.outcome() == Outcome.SUCCEEDED) {
                continue;
            }
            if (constituent.outcome() == Outcome.FAILED && baselineOnly(constituent, input, baseline)) {
                baselineRed.add(constituent.gateKind());
            } else {
                charged.add(constituent);
            }
        }
        var exit = exit(input, charged);
        return Verdict.builder().exit(exit).assuranceVerdict(baselineRed.isEmpty() ? FULL : DEGRADED)
                .triageRequired(exit == Exit.RED || exit == Exit.RED_INTERACTION || !baselineRed.isEmpty())
                .charged(charged.stream().map(Constituent::gateKind).toList())
                .baselineRed(List.copyOf(baselineRed)).build();
    }

    private static Exit exit(Input input, List<Constituent> charged) {
        if (input.cancelled()) {
            return Exit.CANCELLED;
        }
        if (charged.isEmpty()) {
            var nothingRan = input.constituents().isEmpty() && !nothingToBuild(input.scope());
            return input.staleTree() || nothingRan ? Exit.RED : Exit.ALL_GREEN;
        }
        var interaction = !input.staleTree() && !input.relocationOverride()
                && input.commitsAfterMergeBase() >= INTERACTION_COMMITS && charged.stream().allMatch(
                constituent -> constituent.outcome() == Outcome.FAILED && constituent.passedPerDeliverable());
        return interaction ? Exit.RED_INTERACTION : Exit.RED;
    }

    private static boolean nothingToBuild(VerificationScope.@Nullable Decision scope) {
        return scope != null && scope.buildsNothing();
    }

    private static boolean baselineOnly(Constituent constituent, Input input, @Nullable BaselineRedSource baseline) {
        var proof = baseline == null ? BaselineRedSource.Proof.NOT_PROVEN
                : baseline.proof(constituent.gateKind(), input.worktreeSha());
        return switch (proof) {
            case BASELINE_ONLY -> true;
            case PLAN_CAUSED -> false;
            case NOT_PROVEN -> recordedBaselineRed(constituent, input);
        };
    }

    /**
     * The fallback: for each module of the step, or for the whole tree, the latest row of the gate and build system that
     * covers it, a build row or a proof, is a baseline-red proof of the measured tree the sweep ran against. A build
     * row after the proof ends it, whatever tree it was recorded for. Behind a proof of the whole tree that is a row of
     * the whole tree or a red row of any module; a green row of one module leaves the proof as it is.
     */
    private static boolean recordedBaselineRed(Constituent constituent, Input input) {
        return GateRows.allBaselineRed(input.ledger(), constituent.gateKind(), input.worktreeSha(),
                constituent.modules(), constituent.buildSystem());
    }
}
