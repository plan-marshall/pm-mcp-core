/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

import lombok.Builder;

/**
 * The retention periods the residue steps read, in days (Timeouts &amp; Budgets § Retention &amp; Rotation): the
 * workspace scope's technical rows, the ended queue task and job records, the retired lesson bodies, and the quiet
 * window of the {@code arch-constraint} lessons. A value of {@code 0} means that the kind is due at once: the
 * compiled floors of the retention keys are {@code 0}.
 * <p>
 * The values come from the project's resolved cleanup settings ({@code CleanupSettings}), each with the source it was
 * resolved from; the step never reads a configuration file itself.
 *
 * @param workspaceRowsDays       the days the workspace scope's technical rows are kept
 * @param taskRecordsDays         the days ended queue task and job records are kept
 * @param retiredLessonBodiesDays the days a retired lesson body is kept
 * @param archConstraintQuietDays the quiet window of the {@code arch-constraint} lessons, in days
 * @since 0.1
 */
@Builder
public record SweepRetention(int workspaceRowsDays, int taskRecordsDays, int retiredLessonBodiesDays,
int archConstraintQuietDays) {

    /**
     * @throws IllegalArgumentException if a period is negative
     */
    public SweepRetention {
        requireNonNegative(workspaceRowsDays, "workspace_rows_days");
        requireNonNegative(taskRecordsDays, "task_records_days");
        requireNonNegative(retiredLessonBodiesDays, "retired_lesson_bodies_days");
        requireNonNegative(archConstraintQuietDays, "arch_constraint_quiet_days");
    }

    private static void requireNonNegative(int days, String key) {
        if (days < 0) {
            throw new IllegalArgumentException("The retention period '%s' is 0 days or more: %d".formatted(key, days));
        }
    }
}
