/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.domain;

import java.util.Objects;
import org.jspecify.annotations.Nullable;

/**
 * One derived candidate edge of an Axis-C resolver, before the merge decides whether it is admissible (Domain
 * Extensions § Edge Derivation Merge, rule 8).
 * <p>
 * The record is the producer's raw value and validates nothing: the merge drops a malformed candidate with a
 * {@code merge: } note on the producer's report rather than aborting, so a missing endpoint is representable here and
 * never throws. {@link #detail()} is the producer's own free text about the edge, for example the file a cross-reference
 * was read from; the merge keeps it under the producing resolver.
 *
 * @param fromModule the module the edge starts at; {@code null} for a malformed candidate
 * @param toModule   the module the edge points at; {@code null} for a malformed candidate
 * @param detail     the producer's detail of the edge; {@code null} where it states none
 * @since 0.1
 */
public record RawEdge(@Nullable String fromModule, @Nullable String toModule, @Nullable String detail) {

    /**
     * @param fromModule the module the edge starts at
     * @param toModule   the module the edge points at
     * @return the edge without a producer detail
     * @throws NullPointerException if an endpoint is {@code null}
     */
    public static RawEdge of(String fromModule, String toModule) {
        return new RawEdge(Objects.requireNonNull(fromModule, "fromModule"),
                Objects.requireNonNull(toModule, "toModule"), null);
    }
}
