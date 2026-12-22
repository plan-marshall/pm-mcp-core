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

import org.jspecify.annotations.Nullable;

/**
 * The licence an item was found under (PM-SKILL-6).
 *
 * @param name         the licence's name, or {@code null} where the source names none
 * @param notice       the notice to keep, or {@code null}
 * @param reservedName a name the licence forbids to use, or {@code null}
 * @since 0.1
 */
public record KitLicence(@Nullable String name, @Nullable String notice, @Nullable String reservedName) {
}
