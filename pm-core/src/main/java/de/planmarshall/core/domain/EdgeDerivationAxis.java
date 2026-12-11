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
 * Axis C: the directed module dependency edges one resolver derives (Domain Extensions § Sealed Java Interfaces for
 * Axes A–D).
 * <p>
 * A resolver is invoked by its {@link #resolverId()} and never by a file pattern; {@link #deriveEdges(
 * WorkspaceDiscoveryContext)} answers its {@link ResolverExecutionResult}, and a derivation that fails throws
 * {@link ResolverException} so the edge derivation merge can report it as {@link ResolverStatus#ERROR} while the sibling
 * resolvers still contribute.
 * <p>
 * Unlike Axes A, B and D, this interface is not sealed yet: its eight permitted resolvers are the classes of PLAN-AR-06,
 * and a {@code permits} clause may name no class that does not exist. The sealing of the eight resolvers is that plan's
 * change; see ADR core-domain/004.
 *
 * @since 0.1
 */
public interface EdgeDerivationAxis {

    /**
     * @return the stable, unique resolver id, for example {@code maven} or {@code markdown}
     */
    String resolverId();

    /**
     * Derives the resolver's candidate edges.
     *
     * @param context the workspace the resolver reads
     * @return the resolver's report, with its edges, its non-run reason or its diagnostic
     * @throws ResolverException when the derivation fails; the merge reports it as {@link ResolverStatus#ERROR} and
     *                           continues with the sibling resolvers
     */
    ResolverExecutionResult deriveEdges(WorkspaceDiscoveryContext context) throws ResolverException;
}
