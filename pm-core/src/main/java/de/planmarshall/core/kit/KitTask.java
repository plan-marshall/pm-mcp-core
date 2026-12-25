/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Objects;

/**
 * A task as the selection reads it (PM-SKILL-6): its deliverable's labels and what it does.
 *
 * @param taskId   the task's id
 * @param labels   the labels of its deliverable
 * @param activity what the task does
 * @since 0.1
 */
public record KitTask(String taskId, DeliverableLabels labels, TaskActivity activity) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public KitTask {
        Objects.requireNonNull(taskId, "taskId");
        Objects.requireNonNull(labels, "labels");
        Objects.requireNonNull(activity, "activity");
    }
}
