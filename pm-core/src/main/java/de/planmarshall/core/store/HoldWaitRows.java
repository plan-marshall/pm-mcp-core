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

import de.cuioss.tools.logging.CuiLogger;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.planmarshall.core.log.CoreLogMessages.WARN;

/**
 * The {@code wait} rows of a condition hold and of a stall, added by whatever ends the hold (ADR
 * {@code core-store/178}).
 * <p>
 * A row is only added to metrics that match their recorded digest. An append writes the whole store and records its
 * digest anew, so over an edited file it would hide the edit from the check that has to find it.
 *
 * @since 0.1
 */
@UtilityClass
public final class HoldWaitRows {

    /** The cause of a lost row where an append would hide an edit of the metrics. */
    public static final String EDITED = "the metrics differ from their recorded digest";

    private static final CuiLogger LOGGER = new CuiLogger(HoldWaitRows.class);

    /**
     * Adds the rows of one ended hold to the transaction that carries its end. Where the metrics cannot take them
     * nothing is added and the loss is logged: a hold ends whether its time is recorded or not. A scope that is no
     * plan, a phase the metrics do not know and a hold shorter than a millisecond add nothing either.
     *
     * @param transaction the open transaction of the held scope, which holds no change of the metrics yet
     * @param reason      the wait reason of the hold
     * @param phase       the phase the scope was held in, by its wire name
     * @param since       the instant the hold opened
     * @param endedAt     the instant it ended
     * @param sleepSpans  the sleep spans the runtime observed
     * @return the added rows, in time order
     */
    public static List<WaitRow> append(ScopeTransaction transaction, WaitReason reason, String phase, Instant since,
            Instant endedAt, List<SleepSpan> sleepSpans) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(reason, "reason");
        var scope = transaction.scope();
        var known = MetricsRow.Phase.fromWireName(Objects.requireNonNull(phase, "phase"));
        if (scope.type() != JournalScopeType.PLAN || known.isEmpty()) {
            return List.of();
        }
        try {
            // before the rows are cut: the caller may have taken their begin from the rows of an edited file
            if (isEdited(scope)) {
                LOGGER.warn(WARN.HOLD_WAIT_UNRECORDED, reason.wireName(), scope.scopeId(), EDITED);
                return List.of();
            }
            var rows = PauseSlices.rows(reason, known.get(), since, endedAt, sleepSpans);
            if (!rows.isEmpty()) {
                new MetricsStore(scope).append(transaction, rows);
            }
            return rows;
        } catch (StoreRefusal | UncheckedIOException | JournalScope.SymbolicLinkRefusal e) {
            LOGGER.warn(e, WARN.HOLD_WAIT_UNRECORDED, reason.wireName(), scope.scopeId(), e.getMessage());
            return List.of();
        }
    }

    /**
     * @param scope the scope of a plan
     * @return whether its metrics differ from their recorded digest, so that an append would record the edit as genuine
     * @throws StoreRefusal                     if the sidecar is unreadable or of another format version
     * @throws UncheckedIOException             if the metrics or the sidecar cannot be read
     * @throws JournalScope.SymbolicLinkRefusal if the metrics are reached through a symbolic link
     */
    public static boolean isEdited(JournalScope scope) {
        return ScopeIntegrity.snapshot(scope, new MetricsStore(scope).storePath())
                .integrity() == StoreIntegrity.DIGEST_UNVERIFIED;
    }

    /**
     * The instant the row of a stall begins at. A stall counts from the last progress, so one that was released without
     * progress and found again opens at the same instant; its second row continues where the first one ended, behind
     * the sleep that part ended with.
     *
     * @param rows  the wait rows of the plan
     * @param since the last progress before the stall
     * @return the end of what is recorded of the stall, else the instant itself
     */
    public static Instant stalledSince(List<WaitRow> rows, Instant since) {
        var until = rows.stream().filter(row -> isOfStall(row, since)).map(HoldWaitRows::endOf)
                .max(Comparator.naturalOrder()).orElse(since);
        var sleeps = rows.stream().filter(row -> row.waitReason() == WaitReason.ASLEEP)
                .sorted(Comparator.comparing(WaitRow::startedAt)).toList();
        for (var sleep : sleeps) {
            if (!sleep.startedAt().isAfter(until) && endOf(sleep).isAfter(until)) {
                until = endOf(sleep);
            }
        }
        return until;
    }

    /**
     * @param row   a wait row of the plan
     * @param since the last progress of the plan
     * @return whether the row records a part of the stall that counts from this progress
     */
    public static boolean isOfStall(WaitRow row, Instant since) {
        // a row keeps milliseconds, the instant of the status can be finer
        return row.waitReason() == WaitReason.STALLED && row.startedAt().toEpochMilli() >= since.toEpochMilli();
    }

    private static Instant endOf(WaitRow row) {
        return row.startedAt().plusMillis(row.durationMs());
    }
}
