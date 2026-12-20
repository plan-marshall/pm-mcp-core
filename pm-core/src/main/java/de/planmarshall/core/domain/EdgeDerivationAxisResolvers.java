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
 * The holder of the eight Axis-C resolver instances: one instance per sealed permit of {@link EdgeDerivationAxis},
 * listed once in resolver-id order without reflection, so no query constructs the resolvers again.
 */
final class EdgeDerivationAxisResolvers {

    static final List<EdgeDerivationAxis> ALL = List.of(
            new DocumentationCrossRefResolver(),
            new GradleEdgeResolver(),
            new LspSymbolEdgeResolver(),
            new MarkdownCrossRefResolver(),
            new MavenEdgeResolver(),
            new NpmEdgeResolver(),
            new ProjectScriptEdgeResolver(),
            new PyprojectEdgeResolver());

    private EdgeDerivationAxisResolvers() {
    }
}
