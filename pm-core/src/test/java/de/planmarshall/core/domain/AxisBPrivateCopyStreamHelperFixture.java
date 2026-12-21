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

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Negative control of the Axis-B route-precedence guard: a helper class of the axis package that re-implements the
 * longest-then-alphabetical rule in a stream pipeline through {@code BuildMapRoute.claims}, which the guard must
 * refuse.
 */
final class AxisBPrivateCopyStreamHelperFixture {

    private AxisBPrivateCopyStreamHelperFixture() {
    }

    static Optional<BuildMapRoute> claiming(List<BuildMapRoute> routes, String path) {
        return routes.stream()
                .filter(route -> route.claims(path))
                .min(Comparator.comparingInt((BuildMapRoute route) -> route.glob().length()).reversed()
                        .thenComparing(BuildMapRoute::glob)
                        .thenComparing(route -> route.role().wire()));
    }
}
