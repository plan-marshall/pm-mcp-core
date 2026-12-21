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

/**
 * Negative control of the Axis-B route-precedence guard: a class of the axis package that holds a method reference to
 * {@code BuildMapRoute::claims}, which the guard must refuse.
 */
final class AxisBPrivateCopyMethodRefFixture {

    private AxisBPrivateCopyMethodRefFixture() {
    }

    @FunctionalInterface
    interface RouteClaim {

        boolean claims(BuildMapRoute route, String path);
    }

    static RouteClaim claimReference() {
        return BuildMapRoute::claims;
    }
}
