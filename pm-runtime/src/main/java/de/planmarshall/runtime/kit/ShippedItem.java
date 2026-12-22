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

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

import de.planmarshall.core.kit.KitItem;

/**
 * One item of the release (PM-SKILL-6): trusted with it, neither fetched nor screened, and never written to the
 * registry's file.
 *
 * @param item      the item with its labels and its job
 * @param digests   the SHA-256 per file
 * @param reference whether the item is looked up ({@code use: reference}) instead of followed
 * @since 0.1
 */
public record ShippedItem(KitItem item, Map<String, String> digests, boolean reference) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public ShippedItem {
        Objects.requireNonNull(item, "item");
        digests = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(digests, "digests")));
    }

    /** @return the item's id */
    public String id() {
        return item.id();
    }
}
