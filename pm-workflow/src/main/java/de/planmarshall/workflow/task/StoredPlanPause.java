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

import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;

/**
 * The {@link PlanPause} port over the plan's stored {@code pause} record (PM-WF-23; Runtime Lifecycle § Pausing and
 * Starting a Plan).
 * <p>
 * Every read resolves the plan's status store from the runtime base and the project, exactly as the operator's act
 * does, and reads it through {@link WorkflowStatusStore#read()}, which takes no lock: it answers from the snapshot the
 * store holds at that moment. The scope lock is never taken here, and it cannot be: the task protocol asks the port
 * inside the queue transaction, which holds the queue lock, while the scope lock is taken before the queue lock and
 * never after it ({@link PlanPause}).
 * <p>
 * The answer is {@link WorkflowStatus.Activity#PAUSED} alone. A pausing plan still runs until the point its pause names,
 * so its tasks stay offerable and the engine's pause points decide when the plan holds; only a pause that reached its
 * point takes the plan's tasks out of the offer. A plan with no status document and a terminal plan answer
 * {@code false}; a status the reader refuses answers {@code true}: the gate fails closed (the operator's decision of
 * PLAN-CL-17 D6, 2026-12-16), so a plan whose pause record cannot be read offers no task until the document reads
 * again, the same direction {@link StoredScopeIntegrityHold} takes for the integrity hold.
 * <p>
 * The implementation belongs to the assembly's wiring: {@code plan-marshall-mcp} replaces {@link PlanPause#NEVER} with
 * it when it builds the task protocol.
 *
 * @since 0.1
 */
public final class StoredPlanPause implements PlanPause {

    private final Path base;
    private final String projectId;

    /**
     * @param base      the base directory of the runtime, below which the plan stores lie
     * @param projectId the project whose plan the port is asked about
     * @throws NullPointerException if an argument is {@code null}
     */
    public StoredPlanPause(Path base, String projectId) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
    }

    /**
     * Reads the plan's status without a lock and answers whether it is paused.
     *
     * @param planId the plan
     * @return {@code true} for the activity {@code PAUSED} and for a status document the reader refuses;
     *         {@code false} for a running or pausing plan and a plan without a status document
     * @throws NullPointerException if the plan is {@code null}
     */
    @Override
    public boolean isPaused(String planId) {
        Objects.requireNonNull(planId, "planId");
        var store = new WorkflowStatusStore(JournalScope.plan(base, projectId, planId));
        try {
            return store.read()
                    .flatMap(WorkflowStatus::activity)
                    .filter(activity -> activity == WorkflowStatus.Activity.PAUSED)
                    .isPresent();
        } catch (StoreRefusal | UncheckedIOException _) {
            // fail closed (PLAN-CL-17 D6, the operator's decision): an unreadable status pauses, an absent does not
            return true;
        }
    }
}
