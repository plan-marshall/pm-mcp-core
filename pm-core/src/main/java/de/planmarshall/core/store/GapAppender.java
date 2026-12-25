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

import java.util.ArrayList;
import java.util.Objects;
import lombok.experimental.UtilityClass;

/**
 * The one appender of a gap record to the status document of a plan: every fallback, hand-back, refused merge, local
 * end and re-planning that records a gap appends through this type.
 * <p>
 * An append composes with the other changes of the status in the caller's {@link ScopeTransaction}: it reads the staged
 * status, or the stored one when none is staged, and stages it with the gap as the last of {@code gaps}. The gap and
 * the change it explains are therefore committed together or not at all.
 *
 * @since 0.1
 */
@UtilityClass
public final class GapAppender {

    /**
     * Appends one gap to the status document of the transaction's scope.
     *
     * @param transaction an open transaction of the plan's scope
     * @param gap         the gap
     * @throws IllegalArgumentException if the scope is not a plan
     * @throws IllegalStateException    if the scope has no status document or the transaction was committed
     */
    public static void append(ScopeTransaction transaction, GapRecord gap) {
        Objects.requireNonNull(transaction, "transaction");
        Objects.requireNonNull(gap, "gap");
        new WorkflowStatusStore(transaction.scope()).update(transaction, status -> {
            var gaps = new ArrayList<>(status.gaps());
            gaps.add(gap);
            return status.withGaps(gaps);
        });
    }
}
