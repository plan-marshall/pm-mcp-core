/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.time.LocalDate;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One row of the machine's usage aggregate (Store Schemas § Machine Stores, Usage aggregate): what a plan used before
 * the cleanup deleted its metrics rows — one row written per deletion, per UTC day, project, model and role.
 * <p>
 * The rows are folded by their reader: the runtime's {@code ModelWindows} sums the rows of one day, project, model and
 * role, which is the figure the aggregate stands for. The row holds tokens only, never a cost, and a figure it could not
 * measure stays {@code unmeasured} — a {@code null} component — instead of {@code 0}. The port that answers these rows is
 * {@link UsageRows}.
 *
 * @param day              the UTC day the usage belongs to
 * @param projectId        the project
 * @param model            the model
 * @param role             the role the model served
 * @param calls            the model calls of the day
 * @param tokensIn         the input tokens; {@code null} when unmeasured
 * @param tokensOut        the output tokens; {@code null} when unmeasured
 * @param totalTokens      the total tokens; {@code null} when unmeasured
 * @param tasks            the tasks of the day
 * @param tasksUnmeasured  the tasks whose usage was unmeasured
 * @param totalIsFloor     whether the total is a lower bound because a task of the day is unmeasured
 * @since 0.1
 */
@Builder
public record UsageRow(LocalDate day, String projectId, String model, String role, long calls,
@Nullable Long tokensIn, @Nullable Long tokensOut, @Nullable Long totalTokens, long tasks,
long tasksUnmeasured, boolean totalIsFloor) {

    /**
     * @throws NullPointerException     if a component is {@code null}
     * @throws IllegalArgumentException if a count is negative
     */
    public UsageRow {
        Objects.requireNonNull(day, "day");
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(model, "model");
        Objects.requireNonNull(role, "role");
        if (calls < 0 || tasks < 0 || tasksUnmeasured < 0) {
            throw new IllegalArgumentException("A count of a usage row is not negative");
        }
        if (tasksUnmeasured > tasks) {
            throw new IllegalArgumentException("'tasks_unmeasured' exceeds 'tasks'");
        }
    }
}
