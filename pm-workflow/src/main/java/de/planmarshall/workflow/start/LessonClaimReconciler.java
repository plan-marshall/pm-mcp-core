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

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.CrossScopeReconciler;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.LessonId;
import de.planmarshall.core.store.LessonResolution;
import de.planmarshall.core.store.LessonStore;
import de.planmarshall.core.store.OrderedWrite;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.workflow.log.WorkflowLogMessages;

/**
 * The recovery of the lesson claim of {@code start.create-scope} (Store Schemas § Writes Outside the Scope): a
 * non-terminal plan created from a lesson whose lesson is unclaimed claims it, with the plan's creation instant. A
 * lesson another plan claimed is left and recorded, never taken; a lesson this plan holds already, and a terminal
 * plan, are left as they are.
 * <p>
 * The claim goes through the shipped {@link LessonStore#claim} with its refusals as they are, in a transaction of the
 * lesson store under its lock, which owes the reconciliation's audit record before it commits.
 *
 * @since 0.1
 */
public final class LessonClaimReconciler implements CrossScopeReconciler {

    private static final CuiLogger LOGGER = new CuiLogger(LessonClaimReconciler.class);

    private final Path base;
    private final String projectId;
    private final Clock clock;

    /**
     * @param base      the base directory of the runtime
     * @param projectId the project whose plans are reconciled
     * @param clock     the clock of the lesson store's transaction
     */
    public LessonClaimReconciler(Path base, String projectId, Clock clock) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public List<Reconciliation> reconcile(LockManager lockManager, AuditSink auditSink) {
        Objects.requireNonNull(lockManager, "lockManager");
        Objects.requireNonNull(auditSink, "auditSink");
        var lessons = JournalScope.lessons(base, projectId);
        var applied = new ArrayList<Reconciliation>();
        for (var plan : CreateScopeFacts.livePlans(base, projectId, lockManager)) {
            var claimed = plan.terminal() ? Optional.<LessonId>empty() : lessonOf(lockManager, plan.planId());
            if (claimed.isEmpty()) {
                continue;
            }
            var lessonId = claimed.get();
            var scope = JournalScope.plan(base, projectId, plan.planId());
            try (var transaction = lockManager.openTransaction()) {
                // The plan lock first, the order of the lock levels: the plan is read again under the lock the claim
                // is made under, so a plan that became terminal since its lesson was read is left
                transaction.acquire(scope.lockKey());
                transaction.acquire(lessons.lockKey());
                if (CreateScopeFacts.running(scope)) {
                    claim(transaction, plan, lessonId, auditSink).ifPresent(applied::add);
                }
            }
        }
        return List.copyOf(applied);
    }

    /** Claims the lesson for the plan in a transaction of the lesson store, or leaves and logs a refused claim. */
    private Optional<Reconciliation> claim(LockTransaction transaction, CreateScopeFacts.LivePlan plan,
            LessonId lessonId, AuditSink auditSink) {
        var lessons = JournalScope.lessons(base, projectId);
        var reconciliation = new Reconciliation(CreateScopeFacts.LESSON_CLAIM, LessonStore.storePath(lessonId));
        var write = ScopeTransaction.open(transaction, lessons, auditSink, clock);
        var outcome = new LessonStore(lessons).claim(write, lessonId, plan.planId(), plan.createdAt());
        if (outcome instanceof LessonResolution.Claimed) {
            OrderedWrite.oweReconciled(write, reconciliation);
            write.commit();
            return Optional.of(reconciliation);
        }
        if (outcome instanceof LessonResolution.Unavailable unavailable
                && !plan.planId().equals(unavailable.claimingPlan())) {
            LOGGER.warn(WorkflowLogMessages.WARN.LESSON_CLAIM_LEFT, plan.planId(), lessonId.value(),
                    CreateScopeSequence.describe(unavailable));
        }
        return Optional.empty();
    }

    /** Reads the lesson a plan was created from, under the plan's lock. */
    private Optional<LessonId> lessonOf(LockManager lockManager, String planId) {
        var scope = JournalScope.plan(base, projectId, planId);
        try (var transaction = lockManager.openTransaction()) {
            transaction.acquire(scope.lockKey());
            return CreateScopeFacts.lessonOf(scope);
        }
    }
}
