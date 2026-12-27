/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.report;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import de.planmarshall.core.queue.QueueTaskRecord;
import de.planmarshall.core.store.SleepSpan;
import de.planmarshall.workflow.plan.StateWaits;

/**
 * The records behind a plan's {@link de.planmarshall.workflow.plan.PlanTime} that do not lie in the plan's directory.
 *
 * @param sleepSpans the sleep spans the runtime observed
 * @param queueTasks reads the queue task records of a plan by its id; empty where they are gone
 * @param stateWaits reads what the states of a plan wait for, by the plan's directory, live or archived
 * @since 0.1
 */
public record TimeSources(List<SleepSpan> sleepSpans, Function<String, List<QueueTaskRecord>> queueTasks,
Function<Path, StateWaits> stateWaits) {

    /** @throws NullPointerException if a component is {@code null}; copies the sleep spans */
    public TimeSources {
        sleepSpans = List.copyOf(Objects.requireNonNull(sleepSpans, "sleepSpans"));
        Objects.requireNonNull(queueTasks, "queueTasks");
        Objects.requireNonNull(stateWaits, "stateWaits");
    }
}
