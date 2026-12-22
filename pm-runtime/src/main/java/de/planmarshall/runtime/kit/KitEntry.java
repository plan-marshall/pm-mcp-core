/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.kit;

/**
 * One entry of the registry's document: a registered item, or the operator's decision about an item of the release.
 *
 * @since 0.1
 */
sealed interface KitEntry {

    /**
     * @param item the registered item
     * @since 0.1
     */
    record Registered(KitItemRecord item) implements KitEntry {
    }

    /**
     * @param override the decision about the shipped item
     * @since 0.1
     */
    record Shipped(ShippedOverride override) implements KitEntry {
    }
}
