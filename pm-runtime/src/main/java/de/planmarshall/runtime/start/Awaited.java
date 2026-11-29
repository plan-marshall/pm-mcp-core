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

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What the scope of a hold awaits, as the hold record of the State Catalogue lists it
 * (doc/specification/state-catalogue/01-conventions-generic-conditions.adoc, Holds and Their Acts): the kind of the
 * awaited object, the one id whose object that kind gives, the instant the wait began, the bound or the expected
 * duration and the last observed change.
 * <p>
 * The hold {@code stalled} does not populate it: the detector leaves it absent on every hold it opens, because the
 * scope it holds stalled awaits nothing. The hold {@code overdue} of this package is the first to, and the bound it
 * records is the member a later plan fills from the awaiting primitives' bound table; this shape carries that member
 * and looks up nothing.
 *
 * @param kind               the kind of the awaited object
 * @param id                 the id of that object
 * @param since              the instant the wait began
 * @param duration           the bound or the expected duration; {@code null} where none is known
 * @param lastObservedChange the instant of the last observed change, the specification's {@code last_change};
 *                           {@code null} where none was observed
 * @since 0.1
 */
@Builder
public record Awaited(Kind kind, String id, Instant since, @Nullable Duration duration,
        @Nullable Instant lastObservedChange) {

    /** @throws NullPointerException if the kind, the id or the instant the wait began is {@code null} */
    public Awaited {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(since, "since");
    }

    /**
     * The kind of the object the one {@link #id} of an awaited identifies, a closed set of four: a job, a queue task, a
     * wait or a lease.
     *
     * @since 0.1
     */
    public enum Kind {
        /** A job the scope started and observes. */
        JOB("job"),
        /** A queue task the scope offered. */
        TASK("task"),
        /** A wait the scope holds, such as a CI, merge-queue or review-bot wait. */
        WAIT("wait"),
        /** A lease the scope holds. */
        LEASE("lease");

        private final String wireName;

        Kind(String wireName) {
            this.wireName = wireName;
        }

        /** @return the name of the kind in a record */
        public String wireName() {
            return wireName;
        }
    }
}
