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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The {@code markdown} Axis-C resolver (Domain Extensions § Four-Axis Domain Architecture; § Server-Owned Module
 * Discovery): the module edges from the cross-references of the markdown documents and of the plugin bundles.
 * <p>
 * The resolver reads the markdown documents of the discovered modules under the context's repository root and the
 * component references the plugin bundles declare, and resolves a cross-reference against its target file and, when it
 * carries an anchor, against the target document's headings through both the exact GitHub slug form (hyphens never
 * collapsed, so a spaced em dash becomes {@code --}) and the collapsed slug form. Every dropped reference is reported
 * with its source file, locator and target; a target no discovered module owns is dropped with a resolver note, while a
 * reference naming a module outside the discovered set is emitted for {@code DerivationMerge} to drop with its note.
 * Its overlap with {@code documentation} on {@code .md} documents is intended: where both resolvers find one edge, the
 * merge carries both ids. The resolver reads no file outside the repository root and starts no subprocess.
 *
 * @since 0.1
 */
public final class MarkdownCrossRefResolver implements EdgeDerivationAxis {

    /** The stable resolver id of this resolver. */
    public static final String RESOLVER_ID = "markdown";

    private static final String MARSHALL_PLUGIN = "marshall-plugin";

    @Override
    public String resolverId() {
        return RESOLVER_ID;
    }

    @Override
    public boolean mayDeriveEdgesFor(DiscoveredModuleFacts module) {
        return true;
    }

    @Override
    public ResolverExecutionResult deriveEdges(WorkspaceDiscoveryContext context) throws ResolverException {
        Objects.requireNonNull(context, "context");
        var modules = context.modules();
        if (modules.isEmpty()) {
            return ResolverSupport.notRun(RESOLVER_ID, NonRunReason.ABSENT, "no module is discovered");
        }
        var root = context.repositoryRoot();
        var documents = CrossRefDocuments.markdownDocuments(root, modules);
        if (documents.isEmpty()) {
            return ResolverSupport.notRun(RESOLVER_ID, NonRunReason.ABSENT,
                    DiagnosticText.sanitize("the repository root is not a directory: " + root));
        }
        var staticEdges = new ArrayList<CrossRefDocuments.StaticEdge>();
        for (var module : modules) {
            if (!module.hasBuildSystem(MARSHALL_PLUGIN)) {
                continue;
            }
            for (var reference : module.componentRefs()) {
                var target = reference.strip();
                if (target.isEmpty() || target.equals(module.moduleId())) {
                    continue;
                }
                staticEdges.add(new CrossRefDocuments.StaticEdge(module.moduleId(), target, "component_refs: " + target,
                        null));
            }
        }
        return CrossRefDocuments.resolve(RESOLVER_ID, root, modules, documents.get(), List.copyOf(staticEdges),
                List.of());
    }
}
