/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.architecture;

import de.planmarshall.core.domain.AttributorException;
import de.planmarshall.core.domain.PathClaimSet;

/**
 * One Axis-D attributor as the path attribution merge invokes it (Domain Extensions § Path Attribution Merge &amp;
 * Collision Rejection, rules 2, 3 and 5).
 * <p>
 * The interface is the merge's seam, not the axis: {@link de.planmarshall.core.domain.PathOwnershipAxis} is sealed with
 * its one declarative implementation, while this call carries the attributor id beside the invocation, so a producer that
 * has to fail can be supplied as a call without implementing the sealed axis. The dispatch that runs an attributor
 * adapts it to this call.
 *
 * @since 0.1
 */
public interface AttributorCall {

    /**
     * @return the attributor id, the {@code domain_id} of the declaring domain
     */
    String attributorId();

    /**
     * @return the attributor's claim set
     * @throws AttributorException when the attributor cannot produce its claims; the merge reports it and continues
     */
    PathClaimSet claimPaths() throws AttributorException;
}
