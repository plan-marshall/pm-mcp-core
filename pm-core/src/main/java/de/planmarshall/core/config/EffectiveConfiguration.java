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

import java.util.List;
import java.util.Objects;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

import de.planmarshall.core.catalogue.Catalogue;

/**
 * The published read model of {@code pm://project/config} (Store Schemas 07 § Published View): the configuration hash,
 * every effective value with its source, the process units the project loads, the effective catalogues and every
 * finding with its location.
 *
 * @param configHash the SHA-256 over the canonical serialization of the effective configuration
 * @param entries    every effective value with its source, in key order
 * @param units      the process units the project loads
 * @param findings   every finding with its file and pointer or line
 * @param catalogues the effective catalogues with their digests, records, provenance and refused entries
 * @since 0.1
 */
@Builder
public record EffectiveConfiguration(String configHash, List<EffectiveEntry> entries, List<ConfigUnit> units,
List<ConfigFinding> findings, @Nullable List<Catalogue> catalogues) {

    /**
     * @throws NullPointerException if a component is {@code null}
     */
    public EffectiveConfiguration {
        Objects.requireNonNull(configHash, "configHash");
        entries = List.copyOf(entries);
        units = List.copyOf(units);
        findings = List.copyOf(findings);
        catalogues = catalogues == null ? List.of() : List.copyOf(catalogues);
    }
}
