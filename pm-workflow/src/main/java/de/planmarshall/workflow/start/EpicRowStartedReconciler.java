/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.start;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.spi.EpicLedgerResolverPort;
import de.planmarshall.core.store.CrossScopeReconciler;
import de.planmarshall.core.store.EpicQueueStore;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LockKey;

/**
 * The recovery of the epic queue row of {@code start.create-scope} (Store Schemas § Writes Outside the Scope): a
 * non-terminal plan with {@code origin.epic_id} whose epic queue row is still unstarted ({@code started_at: null})
 * sets the row {@code running} with the plan's creation instant as {@code started_at}. A row with {@code started_at}
 * set is left alone, whatever its status, and so is a plan whose epic holds no row of it. This reconciler is the
 * single owner of the start-crash recovery of the row.
 * <p>
 * The row is a file of the git-tracked ledger and no journaled store, so the reconciliation's audit record is appended
 * before the row is written, under the epic lock.
 *
 * @since 0.1
 */
public final class EpicRowStartedReconciler implements CrossScopeReconciler {

    private final Path base;
    private final String projectId;
    private final EpicLedgerResolverPort ledgers;
    private final Clock clock;

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose plans are reconciled
     * @param ledgers   the resolver of the epic ledger directories
     * @param clock     the clock the audit record's id is drawn from
     */
    public EpicRowStartedReconciler(Path base, String projectId, EpicLedgerResolverPort ledgers, Clock clock) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.ledgers = Objects.requireNonNull(ledgers, "ledgers");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<Reconciliation> reconcile(LockManager lockManager, AuditSink auditSink) {
        Objects.requireNonNull(lockManager, "lockManager");
        Objects.requireNonNull(auditSink, "auditSink");
        var applied = new ArrayList<Reconciliation>();
        for (var plan : CreateScopeFacts.livePlans(base, projectId, lockManager)) {
            var epicId = plan.epicId();
            if (plan.terminal() || epicId == null) {
                continue;
            }
            var epicLock = LockKey.epic(base, projectId, epicId);
            var store = new EpicQueueStore(ledgers.ledgerDirectory(epicId), epicLock, lockManager);
            var reconciliation = new Reconciliation(CreateScopeFacts.EPIC_ROW,
                    "epics/" + epicId + "/queue/" + plan.planId() + EpicQueueStore.FILE_SUFFIX);
            var scope = JournalScope.plan(base, projectId, plan.planId());
            try (var transaction = lockManager.openTransaction()) {
                // The plan lock first, the order of the lock levels: the plan is read again under the lock the row
                // is written under, so a plan that became terminal since the list was read is left
                transaction.acquire(scope.lockKey());
                transaction.acquire(epicLock);
                if (CreateScopeFacts.running(scope) && CreateScopeFacts.startRow(store, plan.planId(), plan.createdAt(),
                        () -> CreateScopeFacts.appendRecord(auditSink, clock, reconciliation))) {
                    applied.add(reconciliation);
                }
            }
        }
        return List.copyOf(applied);
    }
}
