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
import java.util.Optional;

/**
 * Negative control of the Axis-B route-precedence guard: a class that calls the shared rule and keeps a private copy of
 * the longest-then-alphabetical rule beside the call, which the guard must refuse.
 */
final class AxisBPrivateCopyFixture {

    private AxisBPrivateCopyFixture() {
    }

    static Optional<BuildMapRoute> claiming(List<BuildMapRoute> routes, String path) {
        RoutePrecedenceRule.claiming(routes, path);
        return privateCopy(routes, path);
    }

    private static Optional<BuildMapRoute> privateCopy(List<BuildMapRoute> routes, String path) {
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
