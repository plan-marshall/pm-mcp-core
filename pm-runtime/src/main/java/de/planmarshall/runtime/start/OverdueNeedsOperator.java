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

import java.util.List;
import java.util.Objects;

import de.planmarshall.core.service.NeedsOperatorSource;
import de.planmarshall.core.store.AuditRecord;

/**
 * The {@link NeedsOperatorSource} implementation of the hold kind {@code overdue} (PLAN-CL-19 D2; PLAN-CL-24's port):
 * it contributes one item per overdue hold while at least one stands and none without one, with the local-API address
 * of the first held scope as the entry's address. The holds are read from the detector's open episodes on read; the
 * composer of the operator summary is PLAN-CL-24's.
 *
 * @since 0.1
 */
public final class OverdueNeedsOperator implements NeedsOperatorSource {

    /**
     * The source of the currently overdue holds, in the order the contribution reports them.
     */
    @FunctionalInterface
    public interface HoldSource {

        /**
         * @return the holds of the currently overdue episodes; empty when none stands
         */
        List<Hold> overdueHolds();
    }

    private static final Kind OWNED_KIND = Kind.OVERDUE;

    private final HoldSource source;

    /**
     * @param source the source of the currently overdue holds
     * @throws NullPointerException if the source is {@code null}
     */
    public OverdueNeedsOperator(HoldSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    @Override
    public List<Kind> ownedKinds() {
        return List.of(OWNED_KIND);
    }

    /**
     * @return one entry for the kind {@code overdue} while a hold stands, with the count of holds and the address of the
     *         first; an empty list when no hold stands
     */
    @Override
    public List<Entry> contributions() {
        var holds = List.copyOf(Objects.requireNonNull(source.overdueHolds(), "overdueHolds"));
        if (holds.isEmpty()) {
            return List.of();
        }
        return List.of(Entry.builder().kind(OWNED_KIND).count(holds.size()).address(address(holds.getFirst()))
                .since(NeedsOperatorSource.oldest(holds.stream().map(Hold::since).toList()).orElse(null))
                .build());
    }

    private static String address(Hold hold) {
        var scope = hold.scopeType() == AuditRecord.Scope.EPIC ? "epics" : "plans";
        return "/api/v1/" + scope + "/" + hold.scopeId() + "/holds/" + hold.holdId();
    }
}
