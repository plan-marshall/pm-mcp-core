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

import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Objects;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.log.CoreLogMessages.WARN;
import de.planmarshall.core.service.AuditSink;
import de.planmarshall.core.service.LockManager;
import de.planmarshall.core.service.LockTransaction;
import de.planmarshall.core.spi.SleepSpans;
import de.planmarshall.core.store.AuditRecord;
import de.planmarshall.core.store.HoldWaitRows;
import de.planmarshall.core.store.JournalRecovery;
import de.planmarshall.core.store.JournalScope;
import de.planmarshall.core.store.MetricsStore;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.start.StalledScopeDetector.EndedStall;

/**
 * The writer of the {@code stalled} wait rows of one project (ADR {@code core-store/178}). A stall is derived on read
 * and kept in no store, so its row is written when the detector sees it end: from the last progress before the stall to
 * the progress that ended it.
 * <p>
 * An epic has no wait rows. The end of a plan writes the row of the stall it ends, so an ended or archived plan gets
 * none here. A stall the runtime was restarted in, and that ended before the detector read it again, is known to
 * nobody and has no row; its time stays with the wait or the state it lay over.
 *
 * @since 0.1
 */
public final class StallWaitRows {

    private static final CuiLogger LOGGER = new CuiLogger(StallWaitRows.class);

    private final Path base;
    private final String projectId;
    private final LockManager locks;
    private final AuditSink audit;
    private final Clock clock;
    private final SleepSpans sleepSpans;

    /**
     * @param base       the base directory of the runtime
     * @param projectId  the project the stalled plans belong to
     * @param locks      the lock manager of the runtime
     * @param audit      where the records of a recovery and of the transaction are handed over
     * @param clock      the clock of the transaction ids
     * @param sleepSpans the sleep spans the runtime observed, which are cut out of the row
     * @throws NullPointerException if an argument is {@code null}
     */
    public StallWaitRows(Path base, String projectId, LockManager locks, AuditSink audit, Clock clock,
            SleepSpans sleepSpans) {
        this.base = Objects.requireNonNull(base, "base");
        this.projectId = Objects.requireNonNull(projectId, "projectId");
        this.locks = Objects.requireNonNull(locks, "locks");
        this.audit = Objects.requireNonNull(audit, "audit");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.sleepSpans = Objects.requireNonNull(sleepSpans, "sleepSpans");
    }

    /**
     * Writes the row of an ended stall, once: the detector announces a release again when its announcement failed, and
     * a stall whose row is there is left alone. A plan whose stores cannot take the row loses it with a log record.
     *
     * @param ended the ended stall
     */
    void record(EndedStall ended) {
        Objects.requireNonNull(ended, "ended");
        var hold = ended.hold();
        if (hold.scopeType() != AuditRecord.Scope.PLAN) {
            return;
        }
        var scope = JournalScope.plan(base, projectId, hold.scopeId());
        var statuses = new WorkflowStatusStore(scope);
        if (!Files.exists(statuses.store(), LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (var lock = locks.openTransaction()) {
            lock.acquire(scope.lockKey());
            var recovered = JournalRecovery.recover(lock, scope, audit);
            if (recovered instanceof JournalRecovery.InvariantViolation
                    || Files.exists(scope.journalFile(), LinkOption.NOFOLLOW_LINKS)) {
                LOGGER.warn(WARN.HOLD_WAIT_UNRECORDED, WaitReason.STALLED.wireName(), scope.scopeId(),
                        "the journal of the plan is not closed");
            } else if (statuses.read().filter(status -> status.activity().isPresent()).isPresent()) {
                append(lock, scope, ended);
            }
        } catch (StoreRefusal | UncheckedIOException e) {
            // the report of the release does not wait for the row
            LOGGER.warn(e, WARN.HOLD_WAIT_UNRECORDED, WaitReason.STALLED.wireName(), scope.scopeId(), e.getMessage());
        }
    }

    private void append(LockTransaction lock, JournalScope scope, EndedStall ended) {
        var rows = HoldWaitRows.of(scope, WaitReason.STALLED, ended.phase(), ended.hold().since(), ended.endedAt(),
                sleepSpans.spans());
        var metrics = new MetricsStore(scope);
        if (rows.isEmpty() || isRecorded(metrics, ended)) {
            return;
        }
        var write = ScopeTransaction.open(lock, scope, audit, clock);
        metrics.append(write, rows);
        write.commit();
    }

    /** No two stalls of a plan overlap, so a row that begins within this one is a row of this one. */
    private static boolean isRecorded(MetricsStore metrics, EndedStall ended) {
        return metrics.snapshot().waitRows().stream().anyMatch(row -> row.waitReason() == WaitReason.STALLED
                && !row.startedAt().isBefore(ended.hold().since()) && row.startedAt().isBefore(ended.endedAt()));
    }
}
