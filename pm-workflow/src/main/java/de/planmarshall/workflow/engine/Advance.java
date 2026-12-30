/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;


import org.jspecify.annotations.Nullable;

import de.planmarshall.core.id.CorrelationId;
import de.planmarshall.core.spi.CommandSettlement;
import de.planmarshall.core.spi.Provenance;
import de.planmarshall.core.store.PlanHistory;
import de.planmarshall.core.store.ScopeTransaction;
import de.planmarshall.core.store.WorkflowStatus;

/**
 * The state of one advance that every part of it shares: the status it changes, the transaction and the plan's history
 * it writes into, its cause, its correlation id and the settlements of the primitives it ran.
 *
 * @since 0.1
 */
final class Advance {

    private WorkflowStatus status;

    /** The plan's history the advance appends to, and the transaction that writes it; {@code null} for none. */
    private final @Nullable PlanHistory history;

    private final @Nullable ScopeTransaction transaction;

    /** The cause of this advance, which every command it runs carries; {@code null} for an advance that runs none. */
    private final @Nullable Provenance provenance;

    /** The correlation id of this advance, shared by every frame it pushes and every command it runs. */
    private final CorrelationId correlationId;

    /** The settlements of the primitives this advance ran, in run order; the step of the advance copies them. */
    private final List<CommandSettlement> settlements = new ArrayList<>();

    /**
     * @param status        the status of the scope as the advance starts from it
     * @param history       the plan's history the advance appends to; {@code null} for none
     * @param transaction   the transaction of the advance; {@code null} for none
     * @param provenance    the cause of the advance; {@code null} for an advance that runs no primitive
     * @param correlationId the correlation id of the advance
     */
    Advance(WorkflowStatus status, @Nullable PlanHistory history, @Nullable ScopeTransaction transaction,
            @Nullable Provenance provenance, CorrelationId correlationId) {
        this.status = Objects.requireNonNull(status, "status");
        this.history = history;
        this.transaction = transaction;
        this.provenance = provenance;
        this.correlationId = Objects.requireNonNull(correlationId, "correlationId");
    }

    /** @return the status as the advance has changed it so far */
    WorkflowStatus status() {
        return status;
    }

    /** @param changed the status after a change of the advance */
    void status(WorkflowStatus changed) {
        this.status = Objects.requireNonNull(changed, "changed");
    }

    /** @return the plan's history the advance appends to; empty for none */
    Optional<PlanHistory> history() {
        return Optional.ofNullable(history);
    }

    /** @return the transaction of the advance; empty for none */
    Optional<ScopeTransaction> transaction() {
        return Optional.ofNullable(transaction);
    }

    /** @return the cause of the advance; empty for an advance that runs no primitive */
    Optional<Provenance> provenance() {
        return Optional.ofNullable(provenance);
    }

    /** @return the correlation id of the advance */
    CorrelationId correlationId() {
        return correlationId;
    }

    /** @return the settlements of the primitives the advance ran so far, in run order; a settlement is added here */
    List<CommandSettlement> settlements() {
        return settlements;
    }
}
