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

import java.util.List;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.store.ReportChannel;
import de.planmarshall.core.store.ReportEvent;
import de.planmarshall.core.store.ReportId;
import de.planmarshall.core.store.ReportJournal;

/**
 * The one marking act {@link ReportService} calls, which is {@link ReportJournal#markRead}. The journal appends nothing
 * for a report that is read already, so its events cannot show a second call of the act; behind this port a test counts
 * the calls themselves.
 *
 * @since 0.1
 */
@FunctionalInterface
interface ReportMarking {

    /**
     * @param transaction a transaction that holds the lock of the journal
     * @param auditSink   where the record of a tail repair is handed over
     * @param reportIds   the reports to mark read
     * @param channel     the channel the operator marked them in
     * @param deviceId    the paired web device; {@code null} outside the web channel
     * @return the {@code read} event that was appended; empty when every named report was read already
     */
    Optional<ReportEvent> markRead(LockTransaction transaction, AuditSink auditSink, List<ReportId> reportIds,
            ReportChannel channel, @Nullable String deviceId);
}
