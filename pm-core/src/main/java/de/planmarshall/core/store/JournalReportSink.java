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

import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.ReportSink;

/**
 * The report journal as the port a transition hands its report over to (PM-WF-21): the implementation of
 * {@link ReportSink} over {@link ReportJournal}.
 * <p>
 * The sink opens its own transaction on the leaf lock of the journal, because a transition calls it after its own
 * transaction committed and outside it. The leaf lock is the last lock of any transaction ({@link LockOrder}), so
 * nothing is acquired after it.
 *
 * @since 0.1
 */
public final class JournalReportSink implements ReportSink {

    private final ReportJournal journal;
    private final LockManager locks;
    private final AuditSink auditSink;

    /**
     * @param journal   the report journal
     * @param locks     the lock manager of the runtime
     * @param auditSink where the record of a tail repair of the journal is handed over
     */
    public JournalReportSink(ReportJournal journal, LockManager locks, AuditSink auditSink) {
        this.journal = Objects.requireNonNull(journal, "journal");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.auditSink = Objects.requireNonNull(auditSink, "auditSink");
    }

    @Override
    public ReportEvent report(ReportKind kind, ReportFrom from, Map<String, String> subjectArgs,
            Map<String, String> bodyArgs, @Nullable String detail) {
        try (var transaction = locks.openTransaction()) {
            transaction.acquire(journal.lockKey());
            return journal.append(transaction, auditSink, kind, from, subjectArgs, bodyArgs, detail);
        }
    }
}
