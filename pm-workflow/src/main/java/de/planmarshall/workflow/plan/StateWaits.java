/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.plan;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.AwaitedEvent;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.WaitReason;

/**
 * What the states of a plan wait for: the lookup {@link PlanTime} asks for every state the history entered, so that time
 * in a wait nobody recorded is told apart from time in which the runtime worked.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface StateWaits {

    /**
     * @param entered the history line that entered the state
     * @return what the state waits for
     */
    StateWait of(PlanHistoryLine entered);

    /**
     * What one state waits for.
     *
     * @param waits       whether the plan rests in the state until something outside its own step happens
     * @param reason      the reason of the wait; {@code null} for a state that does not wait and for a wait whose
     *                    reason the state does not tell
     * @param severalJobs whether the state runs several jobs, one after the other: the engine records no row for
     *                    such a state, and a row another writer adds covers one of its jobs
     * @since 0.1
     */
    record StateWait(boolean waits, @Nullable WaitReason reason, boolean severalJobs) {

        /** A state the runtime passes by its own work. */
        public static final StateWait NONE = new StateWait(false, null, false);

        /** A state that waits, or may wait, for something it does not name. */
        public static final StateWait UNKNOWN = new StateWait(true, null, false);

        /**
         * @throws IllegalArgumentException if a state that does not wait names a reason or is said to run several jobs
         */
        public StateWait {
            if (!waits && reason != null) {
                throw new IllegalArgumentException("a state that does not wait has no wait reason: " + reason);
            }
            if (!waits && severalJobs) {
                throw new IllegalArgumentException("a state that does not wait runs no jobs to wait for");
            }
        }

        /**
         * @param reason the reason the jobs of the state share; {@code null} when the job that runs tells it
         * @return the state that runs several jobs and waits for each
         */
        public static StateWait ofSeveralJobs(@Nullable WaitReason reason) {
            return new StateWait(true, reason, true);
        }

        /**
         * @param reason the reason of the wait
         * @return the state that waits for it
         */
        public static StateWait forReason(WaitReason reason) {
            return new StateWait(true, Objects.requireNonNull(reason, "reason"), false);
        }
    }

    /**
     * The waits of a plan's states, read from the composed units of the version each line names.
     * <p>
     * The behaviour of a state decides as the engine does when it leaves it. A job state the engine records no wait for
     * is named by the state catalogue's own waits, else by the group of its primitive ({@code build.}, {@code git.},
     * {@code ci.}); a state neither names, and one whose unit cannot be read, is {@link StateWait#UNKNOWN}, never
     * {@link StateWait#NONE}. A unit is parsed once per lookup, so a lookup serves one read and one thread.
     *
     * @param units   the composed units of the plan
     * @param awaited the event the primitive of an id awaits; empty for an id nothing registered
     * @return the lookup
     */
    static StateWaits over(InstanceUnits units, Function<String, Optional<AwaitedEvent>> awaited) {
        return CatalogueWaits.over(units, awaited);
    }
}
