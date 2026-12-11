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

import java.util.List;
import java.util.Objects;

/**
 * What one Axis-D attributor answers (Domain Extensions § Sealed Java Interfaces for Axes A–D; § Path Attribution Merge
 * &amp; Collision Rejection, rules 2 and 5).
 * <p>
 * The set carries the attributor's claims and its own notes on the claims it suppressed. The merge keeps those notes
 * and appends its own {@code merge: } notes, so a suppression of the attributor is always distinguishable from a drop of
 * the merge.
 *
 * @param claims the constant ownership claims the attributor submits
 * @param notes  the attributor's own suppression notes
 * @since 0.1
 */
public record PathClaimSet(List<PathOwnershipClaim> claims, List<String> notes) {

    /**
     * @throws NullPointerException if the claims or the notes are {@code null}
     */
    public PathClaimSet {
        claims = List.copyOf(Objects.requireNonNull(claims, "claims"));
        notes = List.copyOf(Objects.requireNonNull(notes, "notes"));
    }

    /**
     * @return the empty claim set of an attributor that claims nothing
     */
    public static PathClaimSet empty() {
        return new PathClaimSet(List.of(), List.of());
    }
}
