/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.util.Set;


import lombok.experimental.UtilityClass;

/**
 * The rebase-to-merge critical section of the finalize phase (Phase Workflows § Merge Path; Runtime Lifecycle § Pausing
 * and Starting a Plan): the section's non-waiting states, which a pause at {@code now} drains. A pause never leaves a
 * merge half done, so the engine drains these states and holds when the plan leaves the section, and the operator's pause
 * act neither withdraws a task nor cancels a job while the plan stands in one of them. The set is the section's
 * non-waiting part and not the states that hold the merge mutex: {@code finalize.merge-gate} runs its checks and sanity
 * run before it requests the lease, and a failed sync re-enters it after the lease is released.
 * <p>
 * The set is the explicit, non-waiting part of the section — {@code merge-sync}, {@code merge-barrier},
 * {@code merge-dispatch} and {@code merge-gate} — and not a naming prefix: the section's waits
 * ({@code merge-evidence-wait}, {@code merge-queue-wait}, {@code merge-queue-exit}, {@code merge-refused} and
 * {@code merge-lease-interrupted}) release the mutex, so a plan paused in one of them holds at once and routes no
 * event. A unit that names its merge states otherwise declares no section, and a pause holds at once as at any other
 * state.
 *
 * @since 0.1
 */
@UtilityClass
public class MergeSection {

    /** The merge path's states that hold the mutex and run the rebase or the merge to its end. */
    public static final Set<String> STATES = Set.of("finalize.merge-sync", "finalize.merge-barrier",
            "finalize.merge-dispatch", "finalize.merge-gate");

    /**
     * @param stateId a state id
     * @return whether the state is one of the merge section's non-waiting states
     */
    public static boolean drains(String stateId) {
        return STATES.contains(stateId);
    }
}
