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

/**
 * One process unit the project loads, as the published configuration view reports it (Store Schemas 07 § Published
 * View).
 *
 * @param unit            the unit's identifier
 * @param file            the file the unit was read from
 * @param digest          the SHA-256 of the unit's content
 * @param origin          the level in force ({@code default}, {@code machine} or {@code project})
 * @param defaultRevision the default revision the copy was taken from; {@code null} when it names none
 * @param verification    {@code verified} or {@code refused}
 * @param findings        the findings of the unit's verification
 * @since 0.1
 */
@Builder
public record ConfigUnit(String unit, String file, String digest, String origin, @Nullable String defaultRevision,
String verification, List<ConfigFinding> findings) {

    /**
     * @throws NullPointerException if a required component is {@code null}
     */
    public ConfigUnit {
        Objects.requireNonNull(unit, "unit");
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(digest, "digest");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(verification, "verification");
        findings = List.copyOf(findings);
    }
}
