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

/**
 * The layer of a kit item, in delivery order: the layer {@code general} (the ecosystem {@code general} and no
 * technology, or an item that names no ecosystem and no technology), the layer of an ecosystem (an ecosystem and no
 * technology), and the layer of a technology (Kits § General Practices and Reference Material).
 *
 * @since 0.1
 */
public enum KitLayer {

    /** The item applies across ecosystems: the ecosystem {@code general} (or no ecosystem) without a technology. */
    GENERAL,

    /** The item belongs to an ecosystem without naming a technology. */
    ECOSYSTEM,

    /** The item names at least one technology. */
    TECHNOLOGY
}
