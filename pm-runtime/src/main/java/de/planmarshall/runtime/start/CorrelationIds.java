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

import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The correlation ids a hold carries, as the hold record of the State Catalogue lists them
 * (doc/specification/state-catalogue/01-conventions-generic-conditions.adoc, Holds and Their Acts): the transaction of
 * the scope's last transition, the job it awaits, the queue task it awaits and the worker generation it awaits.
 * <p>
 * An id applies only when the scope's status names the object it identifies, so every member is {@code @Nullable} and
 * a caller carries the shape only when at least one id applies: a hold whose scope names none carries no instance of
 * it. The hold {@code stalled} does not carry one — the detector leaves it absent on every hold it opens, whose scope
 * awaits nothing and whose status names no transaction of its last transition either. The hold {@code overdue} of this
 * package is the first to.
 * <p>
 * The {@code transactionId} of this shape is the transaction of the scope's last transition. The {@code transaction_id}
 * of an audit record of the stall or the overdue hold is the record's own id in the audit log, never this one, because
 * the reader of the log drops a record whose id it has seen; the other three ids are the record's details of the same
 * names.
 *
 * @param transactionId the transaction of the scope's last transition; {@code null} where the status names none
 * @param jobId         the job the scope awaits; {@code null} where it awaits none
 * @param queueTaskId   the queue task the scope awaits; {@code null} where it awaits none
 * @param generationId  the worker generation the scope awaits; {@code null} where it awaits none
 * @since 0.1
 */
@Builder
public record CorrelationIds(@Nullable String transactionId, @Nullable String jobId,
@Nullable String queueTaskId, @Nullable String generationId) {
}
