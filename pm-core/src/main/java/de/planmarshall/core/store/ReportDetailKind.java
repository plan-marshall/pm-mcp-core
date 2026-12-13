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

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * What the detail of a report to the operator is (PM-WF-21): a completion report, a plan's store, an epic's store, a
 * cleanup job's record, a task's activity journal, or nothing. The set is closed, and every
 * {@link ReportKind#detailKind()} names one member of it, so a client knows from the kind alone what the detail path of
 * a report points at before it reads the path.
 *
 * @since 0.1
 */
public enum ReportDetailKind {
    /** The plan's completion report. */
    COMPLETION_REPORT("completion_report"),
    /** The plan's store. */
    PLAN("plan"),
    /** The epic's store. */
    EPIC("epic"),
    /** The cleanup job's record. */
    CLEANUP_JOB("cleanup_job"),
    /** A task's activity journal. */
    TASK_ACTIVITY("task_activity"),
    /** The report has no detail. */
    NONE("none");

    private final String wireName;

    ReportDetailKind(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the detail kind in a representation */
    public String wireName() {
        return wireName;
    }

    /**
     * @param wireName a name of a detail kind
     * @return the kind; empty for an undeclared name
     */
    public static Optional<ReportDetailKind> of(String wireName) {
        Objects.requireNonNull(wireName, "wireName");
        return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
    }
}
