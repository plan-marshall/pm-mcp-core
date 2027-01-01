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

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.build.GateJobs;
import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.core.store.ScopeTransaction;

/**
 * The fates of the per-deliverable build of {@code execute.deliverable-build}. Every end of the build is one of four
 * fates: {@link Fate#GREEN} for {@code succeeded}, {@link Fate#RED} for {@code failed}, {@link Fate#CANCELLED} for
 * {@code cancelled}, and {@link Fate#INDETERMINATE} for every end without a verdict ({@code failed_unparsed},
 * {@code refused}, {@code timed_out}, {@code killed}, {@code indeterminate}).
 * <p>
 * The end is the outcome of the build job and the end state the build scope decided on its own
 * ({@code DeliverableBuildScope}): a scope that builds nothing ends without a job, and a scope that leaves a changed
 * path unclaimed ends {@code indeterminate} also when the build of the claimed modules is green.
 * <p>
 * The job runtime writes the {@code kind=build} row of a build job, and the proof of a red that is the baseline's
 * alone. {@link #settle} reads, for each required module, the latest row of the gate and build system that covers it
 * and writes a row only to hand in what the ledger lacks: the row of a job that did not succeed and left none. It writes none for a job that succeeded, because the runtime
 * withholds that row on purpose where the run does not prove the gate, and none for an end without a job, because a
 * row certifies a build and none ran. A failed build whose red a proof of the same tree covers is green. Every other
 * fate but green then enters the remediation: the status member {@code remediation_cause} is set to
 * {@code deliverable}; a green build leaves it as it is.
 *
 * @since 0.1
 */
@UtilityClass
public class DeliverableBuildFate {

    /** The fate of a deliverable build. */
    public enum Fate {
        /** The build passed: the route continues to the re-planning checkpoint. */
        GREEN("green"),
        /** The build failed with a parsed verdict. */
        RED("red"),
        /** The build was cancelled. */
        CANCELLED("cancelled"),
        /** The build ended without a verdict, or a changed path of the deliverable has no route. */
        INDETERMINATE("indeterminate");

        private final String wireName;

        Fate(String wireName) {
            this.wireName = wireName;
        }

        /** @return the fate in lower case */
        public String wireName() {
            return wireName;
        }
    }

    /**
     * The end of a deliverable build.
     *
     * @param deliverableId      the deliverable
     * @param jobOutcome         the outcome of the build job; {@code null} when no job ran
     * @param jobId              the id of the build job; {@code null} when no job ran
     * @param scopeEndState      the end state the build scope decided on its own ({@code succeeded},
     *                           {@code indeterminate}, {@code refused}); {@code null} when the job decides alone
     * @param gateKind           the verification verb of the build, as the ledger names gates; {@code null} when no
     *                           job ran, and then no row can be written
     * @param buildSystem        the build system that ran the gate; {@code null} when no gate ran
     * @param modules            the modules the build was scoped to; empty for the whole tree
     * @param worktreeSha        the working-tree hash the build ran against, or {@code unavailable}
     * @param worktreeShaFailure why the hash is unavailable; {@code null} when it was measured
     * @param at                 the instant of the transition
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Input(String deliverableId, @Nullable Outcome jobOutcome, @Nullable String jobId,
    @Nullable String scopeEndState, @Nullable String gateKind, @Nullable String buildSystem,
    @Nullable List<String> modules, String worktreeSha, @Nullable WorktreeShaFailure worktreeShaFailure,
    Instant at) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if neither a job outcome nor a scope end state is given, the scope end state
         *                                  is no end state of a build, or a gate kind is given without its build system
         */
        public Input {
            Objects.requireNonNull(deliverableId, "deliverableId");
            Objects.requireNonNull(worktreeSha, "worktreeSha");
            Objects.requireNonNull(at, "at");
            modules = modules == null ? List.of() : List.copyOf(modules);
            if (jobOutcome == null && scopeEndState == null) {
                throw new IllegalArgumentException("A build ends with a job outcome or a scope end state");
            }
            if (scopeEndState != null && Outcome.fromWireName(scopeEndState).isEmpty()) {
                throw new IllegalArgumentException("No end state of a build: " + scopeEndState);
            }
            if (gateKind != null && buildSystem == null) {
                throw new IllegalArgumentException("A gate kind carries its build system");
            }
        }

        /**
         * @return the end state of the build: the scope's own when it is not {@code succeeded}, whatever the job
         *         answers, else the job's
         */
        Outcome end() {
            var scope = scopeEndState == null ? null : Outcome.fromWireName(scopeEndState).orElseThrow();
            if (jobOutcome == null) {
                return Objects.requireNonNull(scope, "scopeEndState");
            }
            return scope != null && scope != Outcome.SUCCEEDED ? scope : jobOutcome;
        }
    }

    /**
     * @param outcome the end state of a build
     * @return its fate
     * @throws NullPointerException if the outcome is {@code null}
     */
    public static Fate of(Outcome outcome) {
        return switch (Objects.requireNonNull(outcome, "outcome")) {
            case SUCCEEDED -> Fate.GREEN;
            case FAILED -> Fate.RED;
            case CANCELLED -> Fate.CANCELLED;
            case FAILED_UNPARSED, REFUSED, TIMED_OUT, KILLED, INDETERMINATE -> Fate.INDETERMINATE;
        };
    }

    /**
     * Whether a re-run of the build settles the remediation of the deliverable: a {@code retry} of
     * {@code remediation.build-failure} is {@code resolved} only when {@link #settle} answered green for it. A re-run
     * that passes while the scope leaves a changed path unclaimed is not, because no build covered that path; a failed
     * one whose red a baseline-red proof covers is.
     *
     * @param rerun the fate {@link #settle} gave the re-run
     * @return whether the remediation may end {@code resolved}
     * @throws NullPointerException if the fate is {@code null}
     */
    public static boolean resolves(Fate rerun) {
        return Objects.requireNonNull(rerun, "rerun") == Fate.GREEN;
    }

    /**
     * Settles the end of a deliverable build in the transaction of its transition: the row the ledger lacks and, for
     * every fate but green, the remediation cause {@code deliverable}.
     *
     * @param scope       the plan scope
     * @param transaction the scope transaction of the transition
     * @param input       the end of the build
     * @return the fate of the build; green for a failed build whose red a baseline-red proof of the same tree covers
     * @throws NullPointerException  if an argument is {@code null}
     * @throws IllegalStateException if a fate that is not green meets a plan without a status
     */
    public static Fate settle(JournalScope scope, ScopeTransaction transaction, Input input) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(input, "input");
        var ledger = new ChangeLedger(scope);
        var latest = GateRows.readable(ledger);
        var proven = input.gateKind() != null && input.buildSystem() != null
                && GateRows.allBaselineRed(latest, input.gateKind(), input.worktreeSha(), input.modules(),
                input.buildSystem());
        if (proven && input.end() == Outcome.FAILED) {
            return Fate.GREEN;
        }
        var jobOutcome = input.jobOutcome();
        if (jobOutcome != null && owesRow(jobOutcome, proven, latest, input)) {
            ledger.append(transaction, ChangeLedgerRecord.builder().kind(Kind.BUILD)
                    .worktreeSha(input.worktreeSha()).worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                    .worktreeShaFailure(input.worktreeShaFailure()).gateKind(input.gateKind())
                    .buildSystem(input.buildSystem()).outcome(jobOutcome).jobId(input.jobId())
                    .modules(input.modules()).deliverableId(input.deliverableId()).recordedAt(input.at()).build());
        }
        var fate = of(input.end());
        if (fate != Fate.GREEN) {
            RemediationEntry.write(scope, transaction, RemediationCause.DELIVERABLE);
        }
        return fate;
    }

    /**
     * Whether the ledger lacks the row of the job: the job did not succeed, the gate has a name, and for no required
     * module is the latest row of the gate and build system for the tree the job's own row (the same end, covering
     * that module); a proof that a failed row would hide keeps a failed job from owing one.
     */
    private static boolean owesRow(Outcome jobOutcome, boolean proven, List<ChangeLedgerRecord> rows, Input input) {
        if (jobOutcome == Outcome.SUCCEEDED || input.gateKind() == null) {
            return false;
        }
        if (proven) {
            return jobOutcome != Outcome.FAILED;
        }
        var required = input.modules().stream()
                .map(module -> new GateJobs.RequiredModule(module,
                        Objects.requireNonNull(input.buildSystem(), "buildSystem")))
                .toList();
        var latest = GateRows.latestRows(rows, input.gateKind(), input.worktreeSha(), required,
                Set.of(Objects.requireNonNull(input.buildSystem(), "buildSystem")));
        return latest.map(found -> found.stream().noneMatch(row -> row.outcome() == jobOutcome)).orElse(true);
    }
}
