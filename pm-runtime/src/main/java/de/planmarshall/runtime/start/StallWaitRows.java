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

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Stream;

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
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.PlanHistoryLine;
import de.planmarshall.core.store.PlanPauseRecord;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.StoreRefusal;
import de.planmarshall.core.store.WaitReason;
import de.planmarshall.core.store.WaitRow;
import de.planmarshall.core.store.WorkflowStatus;
import de.planmarshall.core.store.WorkflowStatusStore;
import de.planmarshall.runtime.start.StalledScopeDetector.EndedStall;

/**
 * The writer of the {@code stalled} wait rows of one project (ADR {@code core-store/178}). A stall is derived on read
 * and kept in no store, so its row is written when the detector sees it end: from the last progress before the stall to
 * the first thing the plan recorded after it.
 * <p>
 * An epic has no wait rows. The end of a plan writes the row of the stall it ends, so an ended or archived plan gets
 * none here. A stall no read found, one that ended before the first read after a restart, and one whose plan went on
 * and ended before the next read have no row; their time stays with the wait or the state they lay over.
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
     * Writes the row of an ended stall. The detector announces a release again when its announcement failed; the row
     * then continues where the recorded one ended, which leaves nothing to write. A plan whose stores cannot be read
     * or whose lock cannot be taken loses the row with a log record, and the report of the release is written all the
     * same.
     *
     * @param ended the ended stall
     */
    void write(EndedStall ended) {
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
                return;
            }
            var status = statuses.read().filter(stored -> stored.activity().isPresent());
            if (status.isPresent()) {
                append(lock, scope, status.get(), ended);
            }
        } catch (StoreRefusal | UncheckedIOException | JournalScope.SymbolicLinkRefusal | IllegalStateException e) {
            LOGGER.warn(e, WARN.HOLD_WAIT_UNRECORDED, WaitReason.STALLED.wireName(), scope.scopeId(), e.getMessage());
        }
    }

    private void append(LockTransaction lock, JournalScope scope, WorkflowStatus status, EndedStall ended) {
        var lines = new PlanHistory(scope).read().records();
        var rows = new MetricsStore(scope).snapshot().waitRows();
        var phase = lines.stream().filter(line -> !line.at().isAfter(ended.foundAt()))
                .map(PlanHistoryLine::phase).filter(Objects::nonNull)
                .reduce((_, later) -> later).orElse(status.phase());
        var write = ScopeTransaction.open(lock, scope, audit, clock);
        var added = HoldWaitRows.append(write, WaitReason.STALLED, phase,
                HoldWaitRows.stalledSince(rows, ended.hold().since()), endOf(ended, status, lines, rows),
                sleepSpans.spans());
        if (!added.isEmpty()) {
            write.commit();
        }
    }

    /**
     * The first thing the plan recorded after the stall was found ended it. The status names only its last progress,
     * and between two reads of the detector a plan can work, pause and stall again.
     */
    private static Instant endOf(EndedStall ended, WorkflowStatus status, List<PlanHistoryLine> lines,
            List<WaitRow> rows) {
        return Stream.of(lines.stream().map(PlanHistoryLine::at),
                rows.stream().filter(row -> row.waitReason() != WaitReason.ASLEEP).map(WaitRow::startedAt),
                status.pauseRecord().map(PlanPauseRecord::requestedAt).stream(),
                status.condition().map(WorkflowStatus.PendingCondition::raisedAt).stream())
                .flatMap(Function.identity())
                .filter(recorded -> recorded.isAfter(ended.foundAt()) && recorded.isBefore(ended.endedAt()))
                .min(Comparator.naturalOrder())
                .orElse(ended.endedAt());
    }
}
