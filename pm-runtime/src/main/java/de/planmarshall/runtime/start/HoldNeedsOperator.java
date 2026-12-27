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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.service.NeedsOperatorSource;
import de.planmarshall.core.store.AuditRecord;

/**
 * The {@link NeedsOperatorSource} implementation for the five hold kinds of PLAN-CL-17 ({@code integrity_hold},
 * {@code stalled}, {@code condition}, {@code held} and {@code landing_failed}). It contributes one item per hold of
 * each kind while at least one stands, with the local-API address of the first hold of that kind; the kind
 * {@code overdue} is contributed by {@link OverdueNeedsOperator} and is ignored here. A cleared hold is absent from
 * the source and contributes nothing.
 *
 * @since 0.1
 */
public final class HoldNeedsOperator implements NeedsOperatorSource {

    /**
     * The source of the holds that currently stand.
     */
    @FunctionalInterface
    public interface HoldSource {

        /**
         * @return the holds that currently stand; empty when none stands
         */
        List<Hold> currentHolds();
    }

    private static final List<Kind> OWNED_KINDS = Arrays.stream(HoldKind.values())
            .map(HoldNeedsOperator::kindOf).filter(Objects::nonNull).toList();

    private final HoldSource source;

    /**
     * @param source the source of the currently standing holds
     * @throws NullPointerException if the source is {@code null}
     */
    public HoldNeedsOperator(HoldSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    @Override
    public List<Kind> ownedKinds() {
        return OWNED_KINDS;
    }

    /**
     * @return one entry per hold kind that has at least one standing hold, in the closed order of the kinds
     */
    @Override
    public List<Entry> contributions() {
        var holds = List.copyOf(Objects.requireNonNull(source.currentHolds(), "currentHolds"));
        var grouped = new EnumMap<Kind, List<Hold>>(Kind.class);
        for (var hold : holds) {
            var kind = kindOf(Objects.requireNonNull(hold, "hold").kind());
            if (kind != null) {
                grouped.computeIfAbsent(kind, ignored -> new ArrayList<>()).add(hold);
            }
        }
        var entries = new ArrayList<Entry>();
        for (var kind : Kind.values()) {
            var ofKind = grouped.get(kind);
            if (ofKind != null && !ofKind.isEmpty()) {
                entries.add(Entry.builder().kind(kind).count(ofKind.size()).address(address(ofKind.getFirst()))
                        .since(NeedsOperatorSource.oldest(ofKind.stream().map(Hold::since).toList()).orElse(null))
                        .build());
            }
        }
        return List.copyOf(entries);
    }

    private static @Nullable Kind kindOf(HoldKind holdKind) {
        return switch (holdKind) {
            case INTEGRITY_HOLD -> Kind.INTEGRITY_HOLD;
            case STALLED -> Kind.STALLED;
            case CONDITION -> Kind.CONDITION;
            case HELD -> Kind.HELD;
            case LANDING_FAILED -> Kind.LANDING_FAILED;
            case OVERDUE -> null;
        };
    }

    private static String address(Hold hold) {
        var scope = hold.scopeType() == AuditRecord.Scope.EPIC ? "epics" : "plans";
        return "/api/v1/" + scope + "/" + hold.scopeId() + "/holds/" + hold.holdId();
    }
}
