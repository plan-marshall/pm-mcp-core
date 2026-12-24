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
import java.util.regex.Pattern;

/**
 * The {@code pyproject} Axis-C resolver (Domain Extensions § Four-Axis Domain Architecture; § Server-Owned Module
 * Discovery): the module edges between the discovered Python workspace members from the dependencies their
 * {@code pyproject.toml} descriptors declare.
 * <p>
 * The join compares distribution names in PEP 503 normalised form (case-insensitive, runs of {@code -}, {@code _} and
 * {@code .} folded to one {@code -}) and is scoped to the modules discovered under the {@code pyproject} build system.
 * Python imports are no edge: only a dependency the descriptor declares can produce one, and a dependency naming no
 * module is external and produces neither an edge nor a note.
 *
 * @since 0.1
 */
public final class PyprojectEdgeResolver implements EdgeDerivationAxis {

    /** The stable resolver id of this resolver. */
    public static final String RESOLVER_ID = "pyproject";

    /** The build system whose edges this resolver derives. */
    public static final String BUILD_SYSTEM = "pyproject";

    private static final Pattern PEP_503_SEPARATORS = Pattern.compile("[-_.]+");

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
                PyprojectEdgeResolver::normalize, BuildSystemEdgeResolvers::pyprojectDependencyName);
    }

    private static String normalize(String name) {
        return PEP_503_SEPARATORS.matcher(name.strip().toLowerCase(Locale.ROOT)).replaceAll("-");
    }
}
