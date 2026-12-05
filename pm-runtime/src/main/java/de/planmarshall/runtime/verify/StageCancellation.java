/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.verify;

/**
 * The cancel request of one verification run (PM-CLIENT-5, Harness Profiles § Profile Verification): the runner asks it
 * before every stage, cancels the running job when it is raised, starts nothing after it and removes the run's probe
 * workspace in its {@code finally} whatever the request says.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface StageCancellation {

    /** @return whether the run was asked to stop */
    boolean cancelled();

    /** @return the request that is never raised */
    static StageCancellation none() {
        return () -> false;
    }
}
