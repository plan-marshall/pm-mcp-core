/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.spi;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One row of the bounds of the awaiting primitives: the primitives of one group, the events they wait for, and where
 * the bound of the wait comes from (PM-WF-8).
 *
 * @param group the primitive group the row is for; primitives that wait alike share one row. A blank group is
 *        accepted, because the check asks only that the group of a registered primitive has a row
 * @param awaitedEvents the events the group waits for
 * @param bounds the sources the bound of the wait comes from; one or more in a valid row, and none is the violation
 *        {@code ROW_WITHOUT_SOURCE}
 * @param hold the hold a {@link BoundSource#STALL_WATCHED} row shows the scope as; {@code null} when the row names
 *        none, which only a {@code STALL_WATCHED} row must not do
 * @param atBound the text of what happens when the bound is reached; free text, and a blank text is accepted
 * @since 0.1
 */
@Builder
public record AwaitingBounds(String group, Set<AwaitedEvent> awaitedEvents, List<AwaitingBound> bounds,
@Nullable String hold, String atBound) {

    /**
     * @throws NullPointerException if the group, the events, the bounds or the text is {@code null}
     */
    public AwaitingBounds {
        Objects.requireNonNull(group, "group");
        awaitedEvents = Set.copyOf(Objects.requireNonNull(awaitedEvents, "awaitedEvents"));
        bounds = List.copyOf(Objects.requireNonNull(bounds, "bounds"));
        Objects.requireNonNull(atBound, "atBound");
    }
}
