/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.config;

import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.profile.JsonNode;

/**
 * One effective configuration value and its origin (Store Schemas 07 § Effective Configuration and Sources).
 *
 * @param key       the effective key
 * @param value     the effective value
 * @param source    the level the value came from
 * @param file      the file of a {@code machine}, {@code team} or {@code project} value; {@code null} otherwise
 * @param factState the state of the derived fact of a {@code derived} value; {@code null} otherwise
 * @param overrides the source the value overrides; {@code null} when no lower level states a value
 * @since 0.1
 */
@Builder
public record EffectiveEntry(String key, JsonNode value, EffectiveConfigurationResolver.Source source,
@Nullable String file, @Nullable String factState, @Nullable String overrides) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public EffectiveEntry {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(source, "source");
    }
}
