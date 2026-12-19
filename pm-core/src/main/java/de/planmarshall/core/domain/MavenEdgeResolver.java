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

import java.util.Objects;

/**
 * The {@code maven} Axis-C resolver (Domain Extensions § Four-Axis Domain Architecture; § Server-Owned Module
 * Discovery): the module edges from the parsed output of the Maven discovery job, never from a parse of the build
 * files.
 * <p>
 * The resolver joins each module's {@link DiscoveryJobOutput#moduleDependencies()} against the discovered modules'
 * {@link DiscoveredModuleFacts#coordinate(String)} values, matching on {@code groupId:artifactId}. A coordinate claimed
 * by two modules yields no edge and a reported collision; a module whose discovery output is absent or did not run
 * reports {@code NOT_RUN} with its reason and never an empty list.
 *
 * @since 0.1
 */
public final class MavenEdgeResolver implements EdgeDerivationAxis {

    /** The stable resolver id of this resolver. */
    public static final String RESOLVER_ID = "maven";

    private static final String BUILD_SYSTEM = "maven";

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
        return BuildSystemEdgeResolvers.deriveFromJobOutput(context, RESOLVER_ID, RESOLVER_ID,
                module -> module.coordinate(RESOLVER_ID),
                (module, dependency) -> BuildSystemEdgeResolvers.mavenDependencyKey(dependency));
    }
}
