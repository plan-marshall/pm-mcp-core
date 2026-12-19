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
 * The {@code gradle} Axis-C resolver (Domain Extensions § Four-Axis Domain Architecture; § Server-Owned Module
 * Discovery): the module edges from the parsed output of the Gradle discovery job, never from a parse of the build
 * files.
 * <p>
 * The resolver joins each module's {@link DiscoveryJobOutput#moduleDependencies()} (Gradle project paths such as
 * {@code :lib}) against the discovered modules' Gradle coordinate, normalized to the same project path. A module whose
 * discovery output is absent or did not run reports {@code NOT_RUN} with its reason.
 *
 * @since 0.1
 */
public final class GradleEdgeResolver implements EdgeDerivationAxis {

    /** The stable resolver id of this resolver. */
    public static final String RESOLVER_ID = "gradle";

    private static final String BUILD_SYSTEM = "gradle";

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
        var modules = context.modules();
        return BuildSystemEdgeResolvers.deriveFromJobOutput(context, RESOLVER_ID, RESOLVER_ID,
                module -> BuildSystemEdgeResolvers.gradleCoordinateKey(module, modules, RESOLVER_ID),
                (source, dependency) -> BuildSystemEdgeResolvers.gradleDependencyKey(source, dependency, modules,
                        RESOLVER_ID));
    }
}
