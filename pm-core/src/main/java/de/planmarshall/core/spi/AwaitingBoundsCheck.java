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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.experimental.UtilityClass;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.spi.BoundViolation.Reason;

/**
 * The check that every awaiting primitive of a registry has a group, that the group has a row, and that the row is
 * bounded (PM-WF-8), which also inspects every row no registered primitive uses.
 * <p>
 * It reads the primitives through {@link PrimitiveRegistry#ids()} and {@link PrimitiveRegistry#find(String)} and the
 * event through {@link Primitive#awaitedEvent()}; it changes neither the primitive nor the registry. Every violation is
 * returned as a {@link BoundViolation} value, the precedent of the content validators (ADR {@code core-spi/002}), so a
 * caller names its cause instead of catching an exception. The primitives that await {@link AwaitedEvent#NONE} need no
 * group and no row; the other primitives of the registry are the authority on which rows are needed.
 * <p>
 * A row's own shape is checked once per group however many primitives share it, so one row without a source is one
 * violation. Every row of the table is checked, whether a registered primitive uses it or not: a well-formed row no
 * primitive uses stays no violation, and the rows the registry does not use are checked after the registry's
 * primitives, in the order the rows were passed. The check is the one the assembly owes as a registry test over its
 * registered primitives; what it does not do is know the rows themselves — those are the assembly's declaration.
 *
 * @since 0.1
 */
@UtilityClass
public class AwaitingBoundsCheck {

    /**
     * @param registry the primitives of an assembly
     * @param table the bounds of the awaiting primitives of that assembly
     * @param groupByPrimitiveId the group each registered primitive belongs to
     * @return the violations, in the order of the registry, the row's own violations before the primitive's event check;
     *         then the rows no registered primitive uses, in the order the rows were passed; empty when every row is
     *         well formed and every awaiting primitive is bounded
     */
    public static List<BoundViolation> check(PrimitiveRegistry registry, AwaitingBoundsTable table,
            Map<String, String> groupByPrimitiveId) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(groupByPrimitiveId, "groupByPrimitiveId");
        var violations = new ArrayList<BoundViolation>();
        var inspectedGroups = new HashSet<String>();
        for (String id : registry.ids()) {
            violations.addAll(violationsOf(id, registry, table, groupByPrimitiveId, inspectedGroups));
        }
        for (String group : table.groups()) {
            if (!inspectedGroups.contains(group)) {
                addRowViolations(violations, group, table.find(group)
                        .orElseThrow(() -> new IllegalStateException("the table lists the group '" + group
                                + "' and holds no row for it")));
            }
        }
        return List.copyOf(violations);
    }

    private static List<BoundViolation> violationsOf(String id, PrimitiveRegistry registry, AwaitingBoundsTable table,
            Map<String, String> groupByPrimitiveId, Set<String> inspectedGroups) {
        var primitive = registry.find(id).orElseThrow(() -> new IllegalStateException(
                "the registry lists the id '" + id + "' and holds no primitive for it"));
        if (primitive.awaitedEvent() == AwaitedEvent.NONE) {
            return List.of();
        }
        var group = groupByPrimitiveId.get(id);
        if (group == null) {
            return List.of(new BoundViolation(id, Reason.AWAITING_PRIMITIVE_WITHOUT_GROUP));
        }
        var row = table.find(group);
        if (row.isEmpty()) {
            return List.of(new BoundViolation(id, Reason.GROUP_WITHOUT_ROW));
        }
        var bounds = row.get();
        var found = new ArrayList<BoundViolation>();
        if (inspectedGroups.add(group)) {
            addRowViolations(found, group, bounds);
        }
        if (!bounds.awaitedEvents().contains(primitive.awaitedEvent())) {
            found.add(new BoundViolation(id, Reason.EVENT_OUTSIDE_ROW));
        }
        return List.copyOf(found);
    }

    private static void addRowViolations(List<BoundViolation> violations, String group, AwaitingBounds bounds) {
        if (bounds.bounds().isEmpty()) {
            violations.add(new BoundViolation(group, Reason.ROW_WITHOUT_SOURCE));
        }
        var stallWatched = bounds.bounds().stream()
                .anyMatch(bound -> bound.source() == BoundSource.STALL_WATCHED);
        if (stallWatched && isAbsent(bounds.hold())) {
            violations.add(new BoundViolation(group, Reason.STALL_WATCHED_WITHOUT_HOLD));
        }
        var unnamed = bounds.bounds().stream()
                .anyMatch(bound -> bound.source().requiresName() && isAbsent(bound.name()));
        if (unnamed) {
            violations.add(new BoundViolation(group, Reason.NAMED_SOURCE_WITHOUT_NAME));
        }
    }

    /**
     * A blank text names nothing, so it is as absent as a {@code null}.
     */
    private static boolean isAbsent(@Nullable String text) {
        return text == null || text.isBlank();
    }
}
