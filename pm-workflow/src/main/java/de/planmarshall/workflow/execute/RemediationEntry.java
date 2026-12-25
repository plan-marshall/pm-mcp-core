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

import java.util.Objects;


import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.RemediationCause;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * Writes the status member {@code remediation_cause} in the transaction of the transition that enters a remediation
 * (PM-WF-2), for the states of this package: {@code sweep} for a verify sweep that ends red or cancelled and for every
 * end of the localisation. {@link DeliverableBuildFate#settle} writes {@code deliverable} and {@link ExitBarrier#settle}
 * writes {@code exit_barrier} through the same writer. {@link RouteBuildCause} and {@link RouteCommitCause} read the
 * member and clear it.
 *
 * @since 0.1
 */
@UtilityClass
public class RemediationEntry {

    /**
     * Writes what the end of {@code execute.verify-sweep} owes the status: the cause {@code sweep} for the exits
     * {@code red} and {@code cancelled}, which enter {@code execute.remediate-build}. Every other exit leaves the
     * status as it is.
     *
     * @param scope       the plan scope
     * @param transaction the scope transaction of the transition
     * @param verdict     the verdict of the sweep
     * @throws NullPointerException  if an argument is {@code null}
     * @throws IllegalStateException if a remediation is entered and the plan has no status
     */
    public static void sweepEnded(JournalScope scope, ScopeTransaction transaction,
            VerifySweepVerdict.Verdict verdict) {
        Objects.requireNonNull(verdict, "verdict");
        verdict.remediationCause().ifPresent(cause -> write(scope, transaction, cause));
    }

    /**
     * Writes the cause {@code sweep} at the end of {@code execute.localise-sweep}, whose every fate enters
     * {@code execute.remediate-build}.
     *
     * @param scope       the plan scope
     * @param transaction the scope transaction of the transition
     * @param culprit     what the localisation found; {@code null} when its job ended without a verdict
     * @return the fact {@code sweep_culprit} the remediation decision reads: the one of the localisation, and
     *         {@link LocaliseSweep.Fact#INDETERMINATE} for a job without a verdict
     * @throws NullPointerException  if the scope or the transaction is {@code null}
     * @throws IllegalStateException if the plan has no status
     */
    public static LocaliseSweep.Fact localised(JournalScope scope, ScopeTransaction transaction,
            LocaliseSweep.@Nullable Culprit culprit) {
        write(scope, transaction, RemediationCause.SWEEP);
        return culprit == null ? LocaliseSweep.Fact.INDETERMINATE : culprit.fact();
    }

    /**
     * @param scope       the plan scope
     * @param transaction the scope transaction of the transition
     * @param cause       the cause of the remediation the transition enters
     * @throws NullPointerException  if an argument is {@code null}
     * @throws IllegalStateException if the plan has no status
     */
    static void write(JournalScope scope, ScopeTransaction transaction, RemediationCause cause) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(cause, "cause");
        new WorkflowStatusStore(scope).update(transaction, status -> status.withRemediationCause(cause));
    }
}
