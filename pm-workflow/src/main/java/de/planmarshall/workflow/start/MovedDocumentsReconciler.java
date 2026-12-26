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
import de.planmarshall.core.store.CrossScopeReconciler;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.MovedDocuments;
import de.planmarshall.core.store.MovedDocumentsCompletion;
import de.planmarshall.core.store.PendingEntryStore;

/**
 * Completes the document moves of a start that stopped between the commit of the new plan and the deletion of the
 * originals: the record moved with the sources, so the plan itself says what is left to delete. A plan that ended and was
 * archived before that is not completed: its originals stay where they are, beside the copies the archive holds. A record
 * that was edited or cannot be read is logged and holds up no other plan.
 * <p>
 * The originals git tracks are not this reconciler's: they stay in the plan's record. After a restart the caller of the
 * short landing asks {@link MovedDocumentsCompletion#complete} for their removal request, which verifies the record and
 * that the entry is gone; {@link MovedDocuments#removal()} alone checks neither.
 *
 * @since 0.1
 */
public final class MovedDocumentsReconciler implements CrossScopeReconciler {

    private final Path base;
    private final String projectId;
    private final Clock clock;

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose plans are reconciled
     * @param clock     the clock of the plan's transaction
     */
    public MovedDocumentsReconciler(Path base, String projectId, Clock clock) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<Reconciliation> reconcile(LockManager lockManager, AuditSink auditSink) {
        Objects.requireNonNull(lockManager, "lockManager");
        Objects.requireNonNull(auditSink, "auditSink");
        var workspace = JournalScope.workspace(base, projectId);
        var completion = new MovedDocumentsCompletion(workspace, auditSink, clock);
        var applied = new ArrayList<Reconciliation>();
        for (var plan : CreateScopeFacts.livePlans(base, projectId, lockManager)) {
            var scope = JournalScope.plan(base, projectId, plan.planId());
            try (var transaction = lockManager.openTransaction()) {
                transaction.acquire(workspace.lockKey());
                transaction.acquire(scope.lockKey());
                // The completing transaction owes the record of the reconciliation, so no stop comes between the two
                var reconciliation = new Reconciliation(CreateScopeFacts.MOVED_DOCUMENTS, MovedDocuments.FILE_NAME);
                var outcome = completion.complete(transaction, scope, scope.resolve(PendingEntryStore.SOURCES),
                        reconciliation);
                if (outcome instanceof MovedDocumentsCompletion.Completed completed
                        && !(completed.gone().isEmpty() && completed.kept().isEmpty())) {
                    applied.add(reconciliation);
                }
            }
        }
        return List.copyOf(applied);
    }
}
