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

import org.jspecify.annotations.Nullable;

/**
 * One path-prefix ownership claim an Axis-D attributor returns (Domain Extensions § Sealed Java Interfaces for Axes A–D;
 * § Path Attribution Merge &amp; Collision Rejection, rule 2).
 * <p>
 * The claim is the attributor's raw value, and it is deliberately distinct from the descriptor's {@link PathClaim}:
 * the descriptor's claim is validated with its closed schema, while this one is the attributor's submission, and its
 * validity is a policy decision of the merge. The merge drops a malformed claim with a {@code merge: } note on the
 * producing report, so a missing member is representable here and never throws.
 *
 * @param pathPrefix   the repository-relative subtree the attributor claims; {@code null} for a malformed claim
 * @param targetModule the module id the subtree is attributed to; {@code null} for a malformed claim
 * @since 0.1
 */
public record PathOwnershipClaim(@Nullable String pathPrefix, @Nullable String targetModule) {
}
