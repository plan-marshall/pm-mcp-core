/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.store;

import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Where a report to the operator came from (PM-WF-21): the machine itself, a project, a plan of a project, or an epic of
 * a project. The project is {@code null} only for a report of the machine; a plan and an epic are mutually exclusive,
 * and each names the project it belongs to.
 *
 * @param projectId the project the report came from; {@code null} for a report of the machine itself
 * @param epicId    the epic of the report; {@code null} unless the report is an epic's
 * @param planId    the plan of the report; {@code null} unless the report is a plan's
 * @since 0.1
 */
public record ReportFrom(@Nullable String projectId, @Nullable String epicId, @Nullable String planId) {

    /** The grammar of a project, plan or epic id, the schema file's pattern character for character. */
    static final Pattern IDENTIFIER = Pattern.compile("^[a-z0-9][a-z0-9-]{1,62}[a-z0-9]$");

    /**
     * @throws IllegalArgumentException if a named id is outside the grammar, a report without a project names a plan or
     *                                  an epic, or a report names a plan and an epic at once
     */
    public ReportFrom {
        requireIdentifier(projectId, "project_id");
        requireIdentifier(epicId, "epic_id");
        requireIdentifier(planId, "plan_id");
        if (projectId == null && (epicId != null || planId != null)) {
            throw new IllegalArgumentException("A report without a project names no plan and no epic");
        }
        if (epicId != null && planId != null) {
            throw new IllegalArgumentException("A report names a plan or an epic, never both");
        }
    }

    /** @return the origin of a report of the machine itself */
    public static ReportFrom machine() {
        return new ReportFrom(null, null, null);
    }

    /**
     * @param projectId the project
     * @return the origin of a report of the project
     */
    public static ReportFrom project(String projectId) {
        return new ReportFrom(projectId, null, null);
    }

    /**
     * @param projectId the project
     * @param planId    the plan of the project
     * @return the origin of a report of the plan
     */
    public static ReportFrom plan(String projectId, String planId) {
        return new ReportFrom(projectId, null, planId);
    }

    /**
     * @param projectId the project
     * @param epicId    the epic of the project
     * @return the origin of a report of the epic
     */
    public static ReportFrom epic(String projectId, String epicId) {
        return new ReportFrom(projectId, epicId, null);
    }

    /** @return whether the report is the machine's own */
    public boolean machineOrigin() {
        return projectId == null;
    }

    private static void requireIdentifier(@Nullable String value, String name) {
        if (value != null && !IDENTIFIER.matcher(value).matches()) {
            throw new IllegalArgumentException("Not a %s: %s".formatted(name, value));
        }
    }
}
