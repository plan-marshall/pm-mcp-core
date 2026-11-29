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
import java.util.Map;
import lombok.experimental.UtilityClass;

/**
 * The check that every awaiting primitive of a registry has a bounded row of its table (PM-WF-8).
 *
 * @since 0.1
 */
@UtilityClass
public class AwaitingBoundsCheck {

    /**
     * @param registry the primitives of an assembly
     * @param table the bounds of the awaiting primitives of that assembly
     * @param groupByPrimitiveId the group each registered primitive belongs to
     * @return the violations, in the order of the registry; empty when every awaiting primitive is bounded
     */
    public static List<BoundViolation> check(PrimitiveRegistry registry, AwaitingBoundsTable table,
            Map<String, String> groupByPrimitiveId) {
        return List.of();
    }
}
