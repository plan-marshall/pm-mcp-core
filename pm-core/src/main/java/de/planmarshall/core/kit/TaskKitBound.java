/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.kit;

import java.util.Comparator;
import java.util.Optional;
import lombok.experimental.UtilityClass;

/**
 * The bound on the bytes of a task's kit (PM-SKILL-6): the text of its skills, a reference counted by its section index,
 * and the resident schemas of its tools. A kit above it is a finding and is never cut.
 *
 * @since 0.1
 */
@UtilityClass
public class TaskKitBound {

    /** The most bytes a task's kit holds; provisional until it is calibrated against the harnesses. */
    public static final long BYTES = 131_072;

    /**
     * @param kit the kit of a task
     * @return the finding that names every item and asks for the deliverable to be split; empty within the bound
     */
    public static Optional<KitFinding> check(TaskKit kit) {
        var bytes = kit.countedBytes();
        if (bytes <= BYTES) {
            return Optional.empty();
        }
        var items = kit.selections().stream()
                .map(selection -> new KitFinding.ItemBytes(selection.id(), selection.countedBytes()))
                .sorted(Comparator.comparingLong(KitFinding.ItemBytes::bytes).reversed()
                        .thenComparing(KitFinding.ItemBytes::id))
                .toList();
        return Optional.of(KitFinding.KitAboveBound.builder().deliverable(kit.deliverable()).taskId(kit.taskId())
                .bytes(bytes).bound(BYTES).items(items).build());
    }
}
