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
import java.util.Optional;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.spi.CaptureRefPort;
import de.planmarshall.core.store.CrossScopeReconciler;
import de.planmarshall.core.store.JournalScope;

/**
 * The recovery of the capture ref of {@code start.create-scope} (Store Schemas § Writes Outside the Scope): a
 * non-terminal plan from local changes whose capture ref {@code refs/pm-mcp/captures/<plan_id>} is missing gets it
 * re-created at its recorded {@code captured_changes.snapshot_sha}. A terminal plan is never reconciled, and a ref that
 * is there is left as it is.
 * <p>
 * The ref is no journaled store, so the reconciliation's audit record is appended before the ref is written, under the
 * plan lock, which also guards the sequence's own write of the ref.
 *
 * @since 0.1
 */
public final class CaptureRefReconciler implements CrossScopeReconciler {

    private static final String REF_PREFIX = "refs/pm-mcp/captures/";

    private final Path base;
    private final String projectId;
    private final CaptureRefPort captureRefs;
    private final Clock clock;

    /**
     * @param base        the base directory of the runtime
     * @param projectId   the project whose plans are reconciled
     * @param captureRefs the capture-ref git port
     * @param clock       the clock the audit record's id is drawn from
     */
    public CaptureRefReconciler(Path base, String projectId, CaptureRefPort captureRefs, Clock clock) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.captureRefs = Objects.requireNonNull(captureRefs, "captureRefs");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<Reconciliation> reconcile(LockManager lockManager, AuditSink auditSink) {
        Objects.requireNonNull(lockManager, "lockManager");
        Objects.requireNonNull(auditSink, "auditSink");
        var applied = new ArrayList<Reconciliation>();
        for (var plan : CreateScopeFacts.livePlans(base, projectId, lockManager)) {
            if (plan.terminal()) {
                continue;
            }
            var scope = JournalScope.plan(base, projectId, plan.planId());
            var reconciliation = new Reconciliation(CreateScopeFacts.CAPTURE_REF, REF_PREFIX + plan.planId());
            try (var transaction = lockManager.openTransaction()) {
                transaction.acquire(scope.lockKey());
                // Read under the lock the write is made under: the plan is still running, and this is its SHA
                var snapshotSha = CreateScopeFacts.running(scope) ? CreateScopeFacts.snapshotSha(scope)
                        : Optional.<String>empty();
                if (snapshotSha.isPresent() && !captureRefs.exists(plan.planId())) {
                    CreateScopeFacts.appendRecord(auditSink, clock, reconciliation);
                    captureRefs.write(plan.planId(), snapshotSha.get());
                    applied.add(reconciliation);
                }
            }
        }
        return List.copyOf(applied);
    }
}
