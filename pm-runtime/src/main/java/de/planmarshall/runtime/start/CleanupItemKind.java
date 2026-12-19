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

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

import de.planmarshall.core.store.CleanupEvent;

/**
 * The kinds of work history the cleanup of the machine handles (Timeouts &amp; Budgets § One Cleanup): the archived
 * plans, the archived epics' machine stores, the logs of ended work, the read reports and the machine stores of
 * unenrolled projects. Each runtime kind names the one {@link CleanupEvent.Kind} the cleanup journal records for it, so
 * the due check, the job formation and the deletion engine share one closed list.
 *
 * @since 0.1
 */
public enum CleanupItemKind {

    /** An archived plan; its directory is replaced by a tombstone after its usage aggregate row is written. */
    PLAN(CleanupEvent.Kind.PLAN),
    /** An archived epic's machine store; its directory is replaced by a tombstone after its usage aggregate row. */
    EPIC(CleanupEvent.Kind.EPIC),
    /**
     * The raw logs of ended jobs in the project and machine job stores, the worker logs of archived plans included; a
     * job record stays with its plan.
     */
    JOB_LOG(CleanupEvent.Kind.JOB_LOG),
    /** A read report; unread reports are never removed. */
    REPORT(CleanupEvent.Kind.REPORT),
    /** The machine store of an unenrolled project, whole. */
    UNENROLLED_PROJECT(CleanupEvent.Kind.UNENROLLED_PROJECT);

    private final CleanupEvent.Kind kind;

    CleanupItemKind(CleanupEvent.Kind kind) {
        this.kind = kind;
    }

    /** @return the kind of the cleanup journal */
    public CleanupEvent.Kind kind() {
        return kind;
    }

    /**
     * @param kind a kind of the cleanup journal
     * @return the runtime kind of that journal kind; empty for no kind
     */
    public static Optional<CleanupItemKind> of(CleanupEvent.Kind kind) {
        Objects.requireNonNull(kind, "kind");
        return Arrays.stream(values()).filter(value -> value.kind == kind).findFirst();
    }
}
