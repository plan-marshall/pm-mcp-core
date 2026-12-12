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

import de.planmarshall.core.domain.ResolverException;
import de.planmarshall.core.domain.ResolverExecutionResult;
import de.planmarshall.core.domain.WorkspaceDiscoveryContext;

/**
 * One Axis-C resolver as the edge derivation merge invokes it (Domain Extensions § Edge Derivation Merge, rules 1 and 5).
 * <p>
 * The interface is the merge's seam, not the axis: {@link de.planmarshall.core.domain.EdgeDerivationAxis} is the contract
 * a resolver implements, while this call carries the resolver id beside the invocation, so a producer that has to fail
 * can be supplied as a call without implementing an axis. That is also why the type is unsealed — the merge's failing
 * fixture is a call, and it survives the sealing of the eight resolvers in PLAN-AR-06 unchanged. The dispatch that runs
 * an axis adapts it to this call.
 *
 * @since 0.1
 */
public interface ResolverCall {

    /**
     * @return the stable, unique resolver id the call reports under
     */
    String resolverId();

    /**
     * @param context the workspace the resolver reads
     * @return the resolver's report
     * @throws ResolverException when the derivation fails; the merge reports it as an {@code ERROR} and continues
     */
    ResolverExecutionResult deriveEdges(WorkspaceDiscoveryContext context) throws ResolverException;
}
