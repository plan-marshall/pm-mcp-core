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

import java.util.List;

/**
 * The port to the items of the release (PM-SKILL-6), read again on every read of the registry. The assembly serves it
 * from its shipped descriptors.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface ShippedItems {

    /** @return the items the release ships, each id once */
    List<ShippedItem> items();
}
