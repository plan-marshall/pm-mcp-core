/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.guard;

import de.planmarshall.core.store.GrantLog;

/**
 * The control of {@link PrimitiveGrantIndependenceArchTest}: a class that reaches the grant store, which the rule must
 * report. It is no primitive and is used by no test but the control.
 */
final class GrantStoreCallerFixture {

    private GrantStoreCallerFixture() {
    }

    /** @return the type of the grant store, so that the class depends on it; a constant of it would be inlined */
    static Class<?> storeType() {
        return GrantLog.class;
    }
}
