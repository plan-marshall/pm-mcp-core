/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.runtime.start;

/**
 * The closed set of heartbeats of the runtime's self-watch
 * (doc/specification/runtime-lifecycle/01-startup-recovery-drain.adoc, Runtime Self-Watch): the drive loop's and the
 * periodic sweep's. Each heartbeat is judged only by its own stamps, so a sweep that keeps running never hides a blocked
 * drive loop.
 *
 * @since 0.1
 * @see RuntimeSelfWatch
 */
public enum HeartbeatName {

    /** The assembly's drive loop, stamped once per pass through the seam of {@link RuntimeSelfWatch}. */
    DRIVE_LOOP,

    /** The periodic sweep, stamped on every tick of its schedule. */
    PERIODIC_SWEEP
}
