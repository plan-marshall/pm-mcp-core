/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify, or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.worker;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;

import de.planmarshall.core.role.RoleArtifact;
import de.planmarshall.core.store.ChangeLedgerRecord;

/**
 * The task facts the runtime needs to evaluate the off-track signals of a worker's activity (Model Work § A Worker Off
 * Track): the attempt the worker serves, the role whose thresholds apply, the signals already raised on that attempt
 * and the build rows of the current plan task.
 * <p>
 * The provisions live in the workflow module and in the envelope's records; the assembly adapts them, so the runtime
 * never reads a queue record or the change ledger itself.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface WorkerTaskActivity {

    /**
     * @param queueTaskId the queue task the worker holds
     * @return the task's facts, or empty when the task is unknown or closed
     */
    Optional<TaskActivity> facts(String queueTaskId);

    /**
     * The facts of one served task.
     *
     * @param attempt       the attempt the worker serves
     * @param role          the role of the task
     * @param alreadyRaised the signals the task record holds for the attempt
     * @param builds        the build rows of the current plan task, oldest first; empty outside an envelope task
     * @since 0.1
     */
    @Builder
    record TaskActivity(int attempt, RoleArtifact role, Set<RoleArtifact.OffTrackSignal> alreadyRaised,
    List<ChangeLedgerRecord> builds) {

        /**
         * @throws NullPointerException if the build list is {@code null}
         */
        public TaskActivity {
            Objects.requireNonNull(builds, "builds");
        }
    }
}
