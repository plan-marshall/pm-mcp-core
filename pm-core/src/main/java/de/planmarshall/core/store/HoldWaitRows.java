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

import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import lombok.experimental.UtilityClass;

import de.cuioss.tools.logging.CuiLogger;
import de.planmarshall.core.log.CoreLogMessages.WARN;

/**
 * The {@code wait} rows of a hold that ended outside the workflow engine: the condition a breach replaces and the stall
 * the runtime saw end (ADR {@code core-store/178}).
 * <p>
 * A row is only added to metrics that match their recorded digest. An append writes the whole store and records its
 * digest anew, so over an edited file it would hide the edit from the check that has to find it.
 *
 * @since 0.1
 */
@UtilityClass
public final class HoldWaitRows {

    private static final CuiLogger LOGGER = new CuiLogger(HoldWaitRows.class);

    /**
     * The rows of one ended hold. The caller holds the key of the scope, has rolled its journal forward, and appends
     * the rows in the transaction that carries the end. Where the metrics cannot take them the answer is empty and the
     * loss is logged: a hold ends whether its time is recorded or not.
     *
     * @param scope      the held scope
     * @param reason     the wait reason of the hold
     * @param phase      the phase the scope was held in, by its wire name
     * @param since      the instant the hold opened
     * @param endedAt    the instant it ended
     * @param sleepSpans the sleep spans the runtime observed
     * @return the rows in time order; empty for a scope that is no plan, a phase the metrics do not know and a hold
     *         shorter than a millisecond as well
     */
    public static List<WaitRow> of(JournalScope scope, WaitReason reason, String phase, Instant since,
            Instant endedAt, List<SleepSpan> sleepSpans) {
        Objects.requireNonNull(scope, "scope");
        Objects.requireNonNull(reason, "reason");
        var known = MetricsRow.Phase.fromWireName(Objects.requireNonNull(phase, "phase"));
        if (scope.type() != JournalScopeType.PLAN || known.isEmpty()) {
            return List.of();
        }
        try {
            var metrics = new MetricsStore(scope);
            if (ScopeIntegrity.snapshot(scope, metrics.storePath()).integrity() == StoreIntegrity.DIGEST_UNVERIFIED) {
                LOGGER.warn(WARN.HOLD_WAIT_UNRECORDED, reason.wireName(), scope.scopeId(),
                        "the metrics differ from their recorded digest");
                return List.of();
            }
            // an unreadable document is found here, before the caller's transaction depends on it
            metrics.snapshot();
        } catch (StoreRefusal | UncheckedIOException | JournalScope.SymbolicLinkRefusal e) {
            LOGGER.warn(e, WARN.HOLD_WAIT_UNRECORDED, reason.wireName(), scope.scopeId(), e.getMessage());
            return List.of();
        }
        return PauseSlices.rows(reason, known.get(), since, endedAt, sleepSpans);
    }
}
