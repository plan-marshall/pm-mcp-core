/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.store.IntegrityBreachRaise;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.ScopeIntegrity;
import de.planmarshall.core.store.StoreRefusal;

/**
 * Step 5 of the per-project recovery ({@link RecoveryStep.Name#JOURNAL_ROLL_FORWARD}): the interrupted transaction
 * journals of the project are rolled forward. For each scope of the project ({@link ProjectScopes}: the plan, epic
 * and workspace scopes and the lesson store) it opens a transaction on the {@link LockManager}, acquires the key of
 * the scope and calls {@link JournalRecovery#recover}; the rolled-forward stores are then verified under the same
 * lock and every mismatch raises its {@code store_tampered} cause of the condition {@code integrity_breach} on the
 * scope (PLAN-CL-17 D5), which a scope without a status document does not take.
 * <p>
 * A rolled-forward journal and a scope with nothing to recover are reported. A store the locked verification of
 * {@link ScopeIntegrity#verifyAll} finds mismatching raises its {@code store_tampered} cause itself (PLAN-CL-17 D5)
 * in the same transaction, and the report names the raised store. An
 * {@link JournalRecovery.InvariantViolation} and a {@link StoreRefusal} modify no store and are failures of that
 * scope; the step goes on with the next scope, and its outcome is then a failure that lists every failed scope, which
 * stops the recovery of the project before the cross-scope reconciliation.
 *
 * @since 0.1
 */
public final class JournalRollForwardStep implements RecoveryStep {

    private final ProjectScopes scopes;
    private final LockManager lockManager;
    private final AuditSink auditSink;
    private final Clock clock;

    /**
     * The journal scopes of a project; the per-project machine store package fills this seam.
     */
    @FunctionalInterface
    public interface ProjectScopes {

        /** The seam while no machine store lists the scopes of a project: there is none. */
        ProjectScopes NONE = _ -> List.of();

        /**
         * @param projectId the id of the project being recovered
         * @return the journal scopes of the project
         */
        List<JournalScope> scopes(String projectId);
    }

    /**
     * @param scopes      the journal scopes of a project
     * @param lockManager the lock manager the transactions are opened on
     * @param auditSink   where the records of a roll-forward are handed over
     */
    public JournalRollForwardStep(ProjectScopes scopes, LockManager lockManager, AuditSink auditSink) {
        this(scopes, lockManager, auditSink, Clock.systemUTC());
    }

    /**
     * @param scopes      the journal scopes of a project
     * @param lockManager the lock manager the transactions are opened on
     * @param auditSink   where the records of a roll-forward are handed over
     * @param clock       the clock of the raise transactions
     */
    public JournalRollForwardStep(ProjectScopes scopes, LockManager lockManager, AuditSink auditSink, Clock clock) {
        this.scopes = Objects.requireNonNull(scopes, "scopes");
        this.lockManager = Objects.requireNonNull(lockManager, "lockManager");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Name name() {
        return Name.JOURNAL_ROLL_FORWARD;
    }

    /**
     * Recovers every scope of the project.
     *
     * @param projectId the id of the enrolled project
     * @return the report of every scope; a failure listing the failed scopes, and the others, if a scope failed
     */
    @Override
    public Outcome run(String projectId) {
        var reports = new ArrayList<String>();
        var failures = new ArrayList<String>();
        for (var scope : scopes.scopes(projectId)) {
            var label = label(scope);
            try {
                var recovered = recover(scope);
                if (recovered.journalOpen()) {
                    failures.add(label + ": journal left for retry, owed audit records were not delivered");
                    continue;
                }
                var outcome = scopeReport(label, recovered);
                if (recovered.outcome() instanceof JournalRecovery.InvariantViolation) {
                    failures.add(outcome);
                } else {
                    reports.add(outcome);
                }
            } catch (StoreRefusal e) {
                failures.add(label + ": store refused (" + e.outcome() + ")");
            } catch (UncheckedIOException e) {
                failures.add(label + ": " + e.getMessage());
            }
        }
        if (!failures.isEmpty()) {
            var all = new ArrayList<>(failures);
            all.addAll(reports);
            return new Outcome.Failed(String.join("; ", all));
        }
        return new Outcome.Done(reports.isEmpty() ? "no journal scope" : String.join("; ", reports));
    }

    /** @return the report sentence of a recovered scope, naming the raised stores where any were raised */
    private static String scopeReport(String label, Recovered recovered) {
        var raised = recovered.raisedStores().isEmpty() ? ""
                : ", integrity_breach raised for " + recovered.raisedStores();
        return switch (recovered.outcome()) {
            case JournalRecovery.RolledForward(var journal, var applied) -> label + ": rolled forward "
                    + journal.transactionId().value() + ", applied " + applied + raised;
            case JournalRecovery.NothingToRecover(var deleted) -> label + ": nothing to recover"
                    + (deleted.isEmpty() ? "" : ", " + deleted.size() + " staged files deleted") + raised;
            case JournalRecovery.InvariantViolation(var journal, var stores) -> label + ": invariant violation in "
                    + stores + ", journal " + journal.transactionId().value() + " left in place";
        };
    }

    /**
     * The recovery of one scope, whether its journal stayed open because owed audit records were not delivered, and
     * the stores whose mismatch raised a cause under its lock.
     */
    private record Recovered(JournalRecovery.Outcome outcome, List<String> raisedStores, boolean journalOpen) {

        private Recovered(JournalRecovery.Outcome outcome, List<String> raisedStores) {
            this(outcome, raisedStores, false);
        }
    }

    private Recovered recover(JournalScope scope) {
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            var outcome = JournalRecovery.recover(transaction, scope, auditSink);
            if (outcome instanceof JournalRecovery.InvariantViolation) {
                return new Recovered(outcome, List.of());
            }
            if (Files.exists(scope.journalFile(), LinkOption.NOFOLLOW_LINKS)) {
                return new Recovered(outcome, List.of(), true);
            }
            var raised = new ArrayList<String>();
            for (var verification : ScopeIntegrity.verifyAll(transaction, scope, auditSink)) {
                if (verification instanceof ScopeIntegrity.Mismatch mismatch
                        && IntegrityBreachRaise.raise(transaction, scope, auditSink, clock,
                        IntegrityBreachRaise.storeTampered(mismatch), clock.instant())) {
                    raised.add(mismatch.store());
                }
            }
            return new Recovered(outcome, raised);
        }
    }

    private static String label(JournalScope scope) {
        return scope.type().wireName() + (scope.scopeId() == null ? "" : " " + scope.scopeId());
    }
}
