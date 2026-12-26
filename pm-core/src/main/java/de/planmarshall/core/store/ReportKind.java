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
import org.jspecify.annotations.Nullable;

/**
 * The closed catalogue of the reports to the operator (PM-WF-21): the fifteen kinds the schema's {@code kind}
 * enumeration declares, each with the name it has in the document, the subject key its text is rendered under, the
 * closed kind of its detail and the transition that owns it. {@code epic.overlap_found} is not a kind of the catalogue.
 * <p>
 * <b>The subject key</b> is {@code report.subject.} and the kind with {@code .} written {@code _}, so the text of a kind
 * is one message of the server's catalogue and no key is spelled twice.
 * <p>
 * <b>The owner transition</b> is the plan of the epic that writes the kind after its own transaction committed. Thirteen
 * of the fifteen are written by the plan that owns their transition; {@code plan.hold_released} is written by
 * PLAN-CL-17 for a hold released by an act and by this plan for a stall that clears by itself, and
 * {@code project.onboarded} has no producer in this epic, so it is owed outside (its entry in the register of
 * PLAN-CL-01).
 *
 * @since 0.1
 */
public enum ReportKind {
    /** A plan started; PLAN-CL-82 writes it in the {@code start.create-scope} transaction. */
    PLAN_STARTED("plan.started", ReportDetailKind.PLAN, "PLAN-CL-82"),
    /** A plan ended; PLAN-CL-16 writes it with the plan's completion report as the detail. */
    PLAN_ENDED("plan.ended", ReportDetailKind.COMPLETION_REPORT, "PLAN-CL-16"),
    /** A plan was revised; PLAN-CL-43 writes it. */
    PLAN_REVISED("plan.revised", ReportDetailKind.PLAN, "PLAN-CL-43"),
    /** A plan's hold was released; PLAN-CL-17 writes the release by an act, this plan the stall that clears. */
    PLAN_HOLD_RELEASED("plan.hold_released", ReportDetailKind.NONE, "PLAN-CL-17"),
    /** An epic became launchable; PLAN-CL-08 writes it. */
    EPIC_LAUNCHABLE("epic.launchable", ReportDetailKind.EPIC, "PLAN-CL-08"),
    /** An epic's plans wait on each other; PLAN-CL-08 writes it. */
    EPIC_WAITS_OVERLAP("epic.waits_overlap", ReportDetailKind.EPIC, "PLAN-CL-08"),
    /** An epic's re-cut was applied; PLAN-CL-10 writes it. */
    EPIC_RECUT_APPLIED("epic.recut_applied", ReportDetailKind.EPIC, "PLAN-CL-10"),
    /** An epic reached its through point; PLAN-CL-09 writes it. */
    EPIC_THROUGH("epic.through", ReportDetailKind.EPIC, "PLAN-CL-09"),
    /** An epic ended; PLAN-CL-09 writes it. */
    EPIC_ENDED("epic.ended", ReportDetailKind.EPIC, "PLAN-CL-09"),
    /** A project was onboarded; it has no producer in this epic and is owed outside (PLAN-CL-01). */
    PROJECT_ONBOARDED("project.onboarded", ReportDetailKind.NONE, "outside"),
    /** A project was released; the release of the project writes it once its ends are complete. */
    PROJECT_RELEASED("project.released", ReportDetailKind.NONE, "PLAN-CL-13"),
    /** A source was flagged; PLAN-CL-60 writes it. */
    SOURCE_FLAGGED("source.flagged", ReportDetailKind.NONE, "PLAN-CL-60"),
    /** A decision was closed elsewhere; PLAN-CL-37 writes it. */
    DECISION_CLOSED_ELSEWHERE("decision.closed_elsewhere", ReportDetailKind.NONE, "PLAN-CL-37"),
    /** A task went off track; PLAN-CL-46 writes it with the task's activity journal as the detail. */
    TASK_OFF_TRACK("task.off_track", ReportDetailKind.TASK_ACTIVITY, "PLAN-CL-46"),
    /** The cleanup is due; PLAN-CL-31 writes it with the cleanup job's record as the detail. */
    SYSTEM_CLEANUP_DUE("system.cleanup_due", ReportDetailKind.CLEANUP_JOB, "PLAN-CL-31");

    /** The prefix every subject key of the catalogue carries. */
    public static final String SUBJECT_PREFIX = "report.subject.";

    /** The prefix every body key of the catalogue carries. */
    public static final String BODY_PREFIX = "report.body.";

    private final String wireName;
    private final ReportDetailKind detailKind;
    private final String owner;

    ReportKind(String wireName, ReportDetailKind detailKind, String owner) {
        this.wireName = wireName;
        this.detailKind = detailKind;
        this.owner = owner;
    }

    /** @return the name of the kind in the schema file and the document */
    public String wireName() {
        return wireName;
    }

    /** @return the key of the subject text, {@code report.subject.} and the kind with {@code .} as {@code _} */
    public String subjectKey() {
        return SUBJECT_PREFIX + wireName.replace('.', '_');
    }

    /** @return the key of the body text, {@code report.body.} and the kind with {@code .} as {@code _} */
    public String bodyKey() {
        return BODY_PREFIX + wireName.replace('.', '_');
    }

    /** @return the closed kind of the detail a report of this kind carries */
    public ReportDetailKind detailKind() {
        return detailKind;
    }

    /** @return the plan of the epic that owns the transition writing this kind, or {@code outside} */
    public String owner() {
        return owner;
    }

    /**
     * The detail a report of this kind carries: the path for a kind with a detail, {@code null} for a kind with none.
     *
     * @param path the local-API path of the record the report is about
     * @return the path, or {@code null} where the kind carries no detail
     */
    public @Nullable String detailPath(@Nullable String path) {
        return detailKind == ReportDetailKind.NONE ? null : path;
    }

    /**
     * @param wireName a value of the schema file
     * @return the kind; empty for an undeclared value
     */
    public static Optional<ReportKind> of(String wireName) {
        Objects.requireNonNull(wireName, "wireName");
        return Arrays.stream(values()).filter(kind -> kind.wireName.equals(wireName)).findFirst();
    }
}
