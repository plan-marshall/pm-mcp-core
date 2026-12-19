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

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The port through which the plan's timeline reads the hold and condition intervals owned by other modules
 * (Runtime &amp; Interaction Model Specification § The Plan's Timeline): the hold records of PLAN-CL-17 and
 * PLAN-CL-19, wired by the assembly from {@code pm-runtime}. The port is declared in the foundation because
 * {@code pm-workflow} may not depend on {@code pm-runtime}. An absent source answers an empty list.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface HoldIntervals {

    /** An absent source: no hold or condition interval is reported. */
    HoldIntervals NONE = request -> List.of();

    /**
     * @param request the plan whose intervals are read
     * @return the hold and condition intervals of the plan, in the order they opened; empty when none exists
     */
    List<HoldInterval> read(ReadRequest request);

    /**
     * The scope and plan whose intervals are read.
     *
     * @param planId the plan id
     * @since 0.1
     */
    record ReadRequest(String planId) {

        /** @throws NullPointerException if the plan id is {@code null}; a blank id is refused */
        public ReadRequest {
            Objects.requireNonNull(planId, "planId");
            if (planId.isBlank()) {
                throw new IllegalArgumentException("the plan id must not be blank");
            }
        }
    }

    /**
     * One opened interval of a condition or a hold.
     *
     * @param id        the stable id of the interval's subject
     * @param kind      the kind of the subject: {@code condition} or {@code hold}
     * @param nodeId    the node id the interval belongs to; {@code null} when it names none
     * @param openedAt  the instant the interval opened
     * @param closedAt  the instant the interval closed; {@code null} while it is open
     * @param reason    the reason or state the interval names; {@code null} when none is recorded
     * @since 0.1
     */
    @Builder
    record HoldInterval(String id, String kind, @Nullable String nodeId, Instant openedAt,
            @Nullable Instant closedAt, @Nullable String reason) {

        /**
         * @throws NullPointerException     if the id, the kind or the opening instant is {@code null}
         * @throws IllegalArgumentException if the id or kind is blank, or the interval closes before it opens
         */
        public HoldInterval {
            Objects.requireNonNull(id, "id");
            Objects.requireNonNull(kind, "kind");
            Objects.requireNonNull(openedAt, "openedAt");
            if (id.isBlank() || kind.isBlank()) {
                throw new IllegalArgumentException("the interval id and kind must not be blank");
            }
            if (closedAt != null && closedAt.isBefore(openedAt)) {
                throw new IllegalArgumentException(
                        "the interval '%s' closes before it opens: %s < %s".formatted(id, closedAt, openedAt));
            }
        }
    }
}
