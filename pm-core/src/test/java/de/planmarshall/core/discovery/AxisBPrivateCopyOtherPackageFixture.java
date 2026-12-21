/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.List;
import java.util.Optional;

import de.planmarshall.core.domain.BuildMapRoute;

/**
 * Negative control of the Axis-B route-precedence guard: a class in {@code core.discovery} (outside the axis package)
 * that keeps a private copy of the longest-then-alphabetical rule through {@code BuildMapRoute.claims}, which the
 * widened guard must refuse.
 */
public final class AxisBPrivateCopyOtherPackageFixture {

    private AxisBPrivateCopyOtherPackageFixture() {
    }

    public static Optional<BuildMapRoute> claiming(List<BuildMapRoute> routes, String path) {
        BuildMapRoute best = null;
        for (var route : routes) {
            if (!route.claims(path)) {
                continue;
            }
            if (best == null || route.glob().length() > best.glob().length()
                    || route.glob().length() == best.glob().length()
                    && route.glob().compareTo(best.glob()) < 0) {
                best = route;
            }
        }
        return Optional.ofNullable(best);
    }
}
