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

import java.util.Locale;
import java.util.Objects;

/**
 * The {@code npm} Axis-C resolver (Domain Extensions § Four-Axis Domain Architecture; § Server-Owned Module
 * Discovery): the module edges between the discovered npm workspace members from the dependencies their
 * {@code package.json} descriptors declare.
 * <p>
 * An npm package publishes its {@code package.json} name, and a declared dependency names the same string; the join is
 * case-folded and scoped to the modules discovered under the {@code npm} build system, so a name another ecosystem
 * publishes is never an edge. A module that declares no name publishes nothing and is never an edge target; a
 * dependency naming no module is external and produces neither an edge nor a note. A module dependency not declared by
 * the descriptor is no edge.
 *
 * @since 0.1
 */
public final class NpmEdgeResolver implements EdgeDerivationAxis {

    /** The stable resolver id of this resolver. */
    public static final String RESOLVER_ID = "npm";

    /** The build system whose edges this resolver derives. */
    public static final String BUILD_SYSTEM = "npm";

    @Override
    public String resolverId() {
        return RESOLVER_ID;
    }

    @Override
    public boolean mayDeriveEdgesFor(DiscoveredModuleFacts module) {
        return module.hasBuildSystem(BUILD_SYSTEM);
    }

    @Override
    public ResolverExecutionResult deriveEdges(WorkspaceDiscoveryContext context) {
        Objects.requireNonNull(context, "context");
        return BuildSystemEdgeResolvers.deriveFromDeclaredNames(context, RESOLVER_ID, RESOLVER_ID,
                NpmEdgeResolver::normalize, BuildSystemEdgeResolvers::npmDependencyName);
    }

    private static String normalize(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }
}
