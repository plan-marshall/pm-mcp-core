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


import lombok.Builder;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.ChangeLedger;
import de.planmarshall.core.store.ChangeLedgerRecord;
import de.planmarshall.core.store.ChangeLedgerRecord.Kind;
import de.planmarshall.core.store.ChangeLedgerRecord.Outcome;
import de.planmarshall.core.store.ChangeLedgerRecord.WorktreeShaFailure;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.JsonlStoreFile;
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
 * {@link #settle} sees to it that the build has exactly one {@code kind=build} row in the change ledger. The job
 * runtime writes the row of a build job; the row of that job is read here and never written a second time. A build
 * that ran no job, or whose job left no row, gets its row here. Every fate but green then enters the remediation: the
 * status member {@code remediation_cause} is set to {@code deliverable}; a green build leaves it as it is.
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
     * @param gateKind           the verification verb of the build, as the ledger names gates; may be {@code null}
     * @param modules            the modules the build was scoped to; empty for the whole tree
     * @param worktreeSha        the working-tree hash the build ran against, or {@code unavailable}
     * @param worktreeShaFailure why the hash is unavailable; {@code null} when it was measured
     * @param at                 the instant of the transition
     * @since 0.1
     */
    @Builder(toBuilder = true)
    public record Input(String deliverableId, @Nullable Outcome jobOutcome, @Nullable String jobId,
    @Nullable String scopeEndState, @Nullable String gateKind, @Nullable List<String> modules, String worktreeSha,
    @Nullable WorktreeShaFailure worktreeShaFailure, Instant at) {

        /**
         * @throws NullPointerException     if a required component is {@code null}
         * @throws IllegalArgumentException if neither a job outcome nor a scope end state is given, or the scope end
         *                                  state is no end state of a build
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
        }

        /** @return the end state of the build: the scope's own when it is not {@code succeeded}, else the job's */
        Outcome end() {
            var scope = scopeEndState == null ? null : Outcome.fromWireName(scopeEndState).orElseThrow();
            if (jobOutcome == null) {
                return Objects.requireNonNull(scope, "scopeEndState");
            }
            return jobOutcome == Outcome.SUCCEEDED && scope != null ? scope : jobOutcome;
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
     * Settles the end of a deliverable build in the transaction of its transition: the build's one ledger row and,
     * for every fate but green, the remediation cause {@code deliverable}.
     *
     * @param scope       the plan scope
     * @param transaction the scope transaction of the transition
     * @param input       the end of the build
     * @return the fate of the build
     * @throws NullPointerException  if an argument is {@code null}
     * @throws IllegalStateException if a fate that is not green meets a plan without a status
     */
    public static Fate settle(JournalScope scope, ScopeTransaction transaction, Input input) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(input, "input");
        var ledger = new ChangeLedger(scope);
        var jobId = input.jobId();
        if (!written(ledger, input)) {
            ledger.append(transaction, ChangeLedgerRecord.builder().kind(Kind.BUILD)
                    .worktreeSha(input.worktreeSha()).worktreeShaVersion(ChangeLedgerRecord.WORKTREE_SHA_VERSION)
                    .worktreeShaFailure(input.worktreeShaFailure()).gateKind(input.gateKind())
                    .outcome(input.end()).jobId(jobId).modules(input.modules())
                    .deliverableId(input.deliverableId()).recordedAt(input.at()).build());
        }
        var fate = of(input.end());
        if (fate != Fate.GREEN) {
            RemediationEntry.write(scope, transaction, RemediationCause.DELIVERABLE);
        }
        return fate;
    }

    /**
     * Whether the build has its row already: the latest row of the gate, a build row or a baseline-red proof, was
     * recorded for the same measured tree with the same end. The row the job runtime writes carries no job id, so
     * the tree and the end identify it; a proof of a baseline-only red stands for a failed build.
     */
    private static boolean written(ChangeLedger ledger, Input input) {
        @Nullable ChangeLedgerRecord latest = null;
        for (var entry : ledger.read()) {
            if (entry instanceof JsonlStoreFile.Accepted<ChangeLedgerRecord>(var _, var row)
                    && (row.kind() == Kind.BUILD || row.kind() == Kind.BASELINE_RED)
                    && Objects.equals(input.gateKind(), row.gateKind())) {
                latest = row;
            }
        }
        if (latest == null || !ChangeLedgerRecord.isMeasuredDigest(input.worktreeSha())
                || !input.worktreeSha().equals(latest.worktreeSha())) {
            return false;
        }
        return latest.kind() == Kind.BASELINE_RED ? input.end() == Outcome.FAILED
                : input.end() == latest.outcome();
    }
}
