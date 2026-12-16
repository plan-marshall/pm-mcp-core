/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.task;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Objects;

import de.planmarshall.core.queue.QueueTaskRecord.Scope;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * The {@link ScopeIntegrityHold} port over the scope's stored {@code pending_condition} (State Catalogue § Conditions,
 * {@code integrity_breach}).
 * <p>
 * Every read resolves the scope's status store from the runtime base, the project and the scope of the task, exactly as
 * the readers of the plan and the epic do, and reads it through {@link WorkflowStatusStore#read()}, which takes no
 * lock: it answers from the snapshot the store holds at that moment. The scope lock is never taken here, and it cannot
 * be: the task protocol asks the port inside the queue transaction, which holds the queue lock ({@link PlanPause}).
 * <p>
 * The answer is the condition kind {@code integrity_breach} alone, and it is asked of every scope type a task can
 * belong to, because the condition holds a plan, an epic, the workspace of the project and the machine scope alike. The
 * other condition kinds leave the scope's tasks offerable: their self-remedy runs while the scope works. A scope with
 * no status document and an ended scope answer {@code false}; a status the reader refuses answers {@code true}: the
 * gate fails closed (PLAN-CL-17 D6), because an unreadable status is exactly the damaged or tampered store the
 * {@code integrity_breach} condition exists for, and no task of such a scope is offered until the document reads
 * again. {@link StoredPlanPause} takes the same direction for the pause.
 * <p>
 * The implementation belongs to the assembly's wiring: {@code plan-marshall-mcp} replaces
 * {@link ScopeIntegrityHold#NEVER} with it when it builds the task protocol.
 *
 * @since 0.1
 */
public final class StoredScopeIntegrityHold implements ScopeIntegrityHold {

    /**
     * The condition kind of the scope's integrity hold: the wire name the status store persists (Store Schemas
     * § Workflow State Store). It is the contract the reader compares, not a fixture value.
     */
    static final String INTEGRITY_BREACH = "integrity_breach";

    private final Path base;
    private final String projectId;

    /**
     * @param base      the base directory of the runtime, below which the scope stores lie
     * @param projectId the project whose scopes the port is asked about
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoredScopeIntegrityHold(Path base, String projectId) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
    }

    /**
     * Reads the scope's status without a lock and answers whether it carries an {@code integrity_breach}.
     *
     * @param scope the scope of the task
     * @return {@code true} for the condition kind {@code integrity_breach} and for a status document the reader
     *         refuses; {@code false} for another condition, for a scope without a condition and without a status
     *         document
     * @throws NullPointerException if the scope is {@code null}
     */
    @Override
    public boolean isHeld(Scope scope) {
        Objects.requireNonNull(scope, "scope");
        var store = new WorkflowStatusStore(journalOf(scope));
        try {
            return store.read().flatMap(WorkflowStatus::condition)
                    .filter(held -> INTEGRITY_BREACH.equals(held.kind())).isPresent();
        } catch (StoreRefusal | UncheckedIOException _) {
            // fail closed (PLAN-CL-17 D6): an unreadable status is held, only an absent one holds nothing
            return true;
        }
    }

    /**
     * @param scope the scope of the task
     * @return the scope of its status store; the workspace and the machine scope carry no scope id and are named by
     *         their type alone
     */
    private JournalScope journalOf(Scope scope) {
        return switch (scope.type()) {
            case PLAN -> JournalScope.plan(base, projectId, Objects.requireNonNull(scope.id(), "planId"));
            case EPIC -> JournalScope.epic(base, projectId, Objects.requireNonNull(scope.id(), "epicId"));
            case WORKSPACE -> JournalScope.workspace(base, projectId);
            case MACHINE -> JournalScope.machine(base);
        };
    }
}
