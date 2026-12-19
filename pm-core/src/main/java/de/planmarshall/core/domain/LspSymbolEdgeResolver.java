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
 * The {@code lsp} Axis-C resolver (Domain Extensions § Four-Axis Domain Architecture): it cannot derive symbol edges
 * until the language-server milestone, so it answers {@link ResolverStatus#NOT_RUN} with an explicit reason and zero
 * edges, never an empty list posing as a clean scan.
 *
 * @since 0.1
 */
public final class LspSymbolEdgeResolver implements EdgeDerivationAxis {

    /** The stable resolver id of this resolver. */
    public static final String RESOLVER_ID = "lsp";

    private static final String NOT_IMPLEMENTED_REASON =
            "the language-server milestone has not shipped; no language-server harvest is available";

    @Override
    public String resolverId() {
        return RESOLVER_ID;
    }

    @Override
    public boolean mayDeriveEdgesFor(DiscoveredModuleFacts module) {
        return false;
    }

    @Override
    public ResolverExecutionResult deriveEdges(WorkspaceDiscoveryContext context) {
        Objects.requireNonNull(context, "context");
        return ResolverSupport.notRun(RESOLVER_ID, NonRunReason.ABSENT, NOT_IMPLEMENTED_REASON);
    }
}
