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

import de.planmarshall.core.queue.QueueTaskRecord.Scope;

/**
 * Whether the scope of a task is under the integrity hold (State Catalogue § Conditions, {@code integrity_breach}).
 * <p>
 * While the scope's stored {@code pending_condition} is an {@code integrity_breach}, every task call of that scope is
 * refused {@code integrity_held} and no task of the scope is offered. The hold is the condition's: this port only reads
 * it, and the raising and the clearing belong to the plans that own the digest checks and the operator's acts.
 * The task protocol asks this port inside the queue transaction, so an implementation must read a snapshot without
 * taking another lock: a scope lock taken there would invert the lock order (the scope lock is taken before the queue
 * lock, never after it), the rule {@link PlanPause} states for the same reason.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ScopeIntegrityHold {

    /** A hold state in which no scope is held. */
    ScopeIntegrityHold NEVER = scope -> false;

    /**
     * @param scope the scope of the task
     * @return whether the scope's condition is an {@code integrity_breach}
     */
    boolean isHeld(Scope scope);
}
