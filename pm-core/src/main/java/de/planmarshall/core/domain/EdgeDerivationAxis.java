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

import java.util.List;

/**
 * Axis C: the directed module dependency edges one resolver derives (Domain Extensions § Sealed Java Interfaces for
 * Axes A–D).
 * <p>
 * A resolver is invoked by its {@link #resolverId()} and never by a file pattern; {@link #deriveEdges(
 * WorkspaceDiscoveryContext)} answers its {@link ResolverExecutionResult}, and a derivation that fails throws
 * {@link ResolverException} so the edge derivation merge can report it as {@link ResolverStatus#ERROR} while the sibling
 * resolvers still contribute.
 * <p>
 * The interface is sealed with its eight permitted resolvers of Domain Extensions § Four-Axis Domain Architecture:
 * {@link MavenEdgeResolver}, {@link GradleEdgeResolver}, {@link NpmEdgeResolver}, {@link PyprojectEdgeResolver},
 * {@link MarkdownCrossRefResolver}, {@link DocumentationCrossRefResolver}, {@link LspSymbolEdgeResolver} and
 * {@link ProjectScriptEdgeResolver}. The merges invoke a producer through the unsealed {@code ResolverCall}, so a
 * failing-producer fixture never implements this sealed axis; see ADR core-domain/004.
 *
 * @since 0.1
 */
public sealed interface EdgeDerivationAxis
        permits MavenEdgeResolver, GradleEdgeResolver, NpmEdgeResolver, PyprojectEdgeResolver,
        MarkdownCrossRefResolver, DocumentationCrossRefResolver, LspSymbolEdgeResolver, ProjectScriptEdgeResolver {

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

    /**
     * States the scope of the resolver, derived from the resolver's own applicability: whether it can contribute an edge
     * incident to the given module. The default applies to resolvers that filter the workspace modules by the build
     * system whose name is their resolver id; a resolver over a wider corpus overrides it.
     *
     * @param module the discovered module facts
     * @return whether the resolver can contribute an edge incident to the module
     */
    default boolean mayDeriveEdgesFor(DiscoveredModuleFacts module) {
        return module.hasBuildSystem(resolverId());
    }

    /**
     * @return whether a {@link ResolverStatus#NOT_RUN} report with {@link NonRunReason#ABSENT} proves that the resolver
     *         has no possible edge in this workspace because its prerequisite is not configured, rather than that an
     *         applicable module's prerequisite is missing
     */
    default boolean absentIsClean() {
        return false;
    }

    /**
     * @return the eight Axis-C resolvers, one instance per permitted type
     */
    static List<EdgeDerivationAxis> all() {
        return List.of(new DocumentationCrossRefResolver(), new GradleEdgeResolver(), new LspSymbolEdgeResolver(),
                new MarkdownCrossRefResolver(), new MavenEdgeResolver(), new NpmEdgeResolver(),
                new ProjectScriptEdgeResolver(), new PyprojectEdgeResolver());
    }
}
