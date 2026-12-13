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
 * The closed catalogue of the reports to the operator (PM-WF-21): the fifteen kinds the schema's {@code kind}
 * enumeration declares, each with the name it has in the document. {@code epic.overlap_found} is not a kind of the
 * catalogue.
 *
 * @since 0.1
 */
public enum ReportKind {
    /** A plan started. */
    PLAN_STARTED("plan.started"),
    /** A plan ended. */
    PLAN_ENDED("plan.ended"),
    /** A plan was revised. */
    PLAN_REVISED("plan.revised"),
    /** A plan's hold was released. */
    PLAN_HOLD_RELEASED("plan.hold_released"),
    /** An epic became launchable. */
    EPIC_LAUNCHABLE("epic.launchable"),
    /** An epic's plans wait on each other. */
    EPIC_WAITS_OVERLAP("epic.waits_overlap"),
    /** An epic's re-cut was applied. */
    EPIC_RECUT_APPLIED("epic.recut_applied"),
    /** An epic reached its through point. */
    EPIC_THROUGH("epic.through"),
    /** An epic ended. */
    EPIC_ENDED("epic.ended"),
    /** A project was onboarded. */
    PROJECT_ONBOARDED("project.onboarded"),
    /** A project was released. */
    PROJECT_RELEASED("project.released"),
    /** A source was flagged. */
    SOURCE_FLAGGED("source.flagged"),
    /** A decision was closed elsewhere. */
    DECISION_CLOSED_ELSEWHERE("decision.closed_elsewhere"),
    /** A task went off track. */
    TASK_OFF_TRACK("task.off_track"),
    /** The cleanup is due. */
    SYSTEM_CLEANUP_DUE("system.cleanup_due");

    private final String wireName;

    ReportKind(String wireName) {
        this.wireName = wireName;
    }

    /** @return the name of the kind in the schema file and the document */
    public String wireName() {
        return wireName;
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
