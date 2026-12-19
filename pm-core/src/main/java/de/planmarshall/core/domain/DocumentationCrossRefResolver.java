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
 * The {@code documentation} Axis-C resolver (Domain Extensions § Four-Axis Domain Architecture; § Server-Owned Module
 * Discovery): the module edges from the cross-references of the discovered documentation modules' documents.
 * <p>
 * The resolver reads the documentation modules' corpora ({@code .adoc} and {@code .md} documents) and their
 * {@link DiscoveredModuleFacts#componentRefs()}, resolves each cross-reference's relative target and anchor (both the
 * exact GitHub slug and the collapsed slug form) by reading the target documents under the context's repository root,
 * derives the edge to the target module, and records every dropped reference with its source file, locator and target.
 * A reference to a module outside the discovered set is emitted as the candidate edge and dropped by
 * {@code DerivationMerge} with its own note; a target no discovered module owns is dropped with a resolver note. The
 * resolver reads no file outside the repository root and starts no subprocess.
 *
 * @since 0.1
 */
public final class DocumentationCrossRefResolver implements EdgeDerivationAxis {

    /** The stable resolver id of this resolver. */
    public static final String RESOLVER_ID = "documentation";

    private static final String BUILD_SYSTEM = "documentation";

    @Override
    public String resolverId() {
        return RESOLVER_ID;
    }

    @Override
    public boolean mayDeriveEdgesFor(DiscoveredModuleFacts module) {
        return module.hasBuildSystem(BUILD_SYSTEM);
    }

    @Override
    public ResolverExecutionResult deriveEdges(WorkspaceDiscoveryContext context) throws ResolverException {
        Objects.requireNonNull(context, "context");
        var modules = context.modules();
        var documentationModules = modules.stream().filter(module -> module.hasBuildSystem(RESOLVER_ID)).toList();
        if (documentationModules.isEmpty()) {
            return ResolverSupport.notRun(RESOLVER_ID, NonRunReason.ABSENT,
                    "no documentation module is discovered");
        }
        var root = context.repositoryRoot();
        var documents = new ArrayList<CrossRefDocuments.Document>();
        var staticEdges = new ArrayList<CrossRefDocuments.StaticEdge>();
        var staticNotes = new ArrayList<String>();
        for (var module : documentationModules) {
            var moduleDocuments = CrossRefDocuments.documentationDocuments(root, module);
            if (moduleDocuments.isEmpty()) {
                return ResolverSupport.notRun(RESOLVER_ID, NonRunReason.ABSENT,
                        DiagnosticText.sanitize("the documentation module directory of " + module.moduleId()
                                + " is missing or escapes the repository root"));
            }
            documents.addAll(moduleDocuments.get());
            if (moduleDocuments.get().isEmpty()) {
                addComponentReferences(module, modules, staticEdges, staticNotes);
            }
        }
        return CrossRefDocuments.resolve(RESOLVER_ID, root, modules, List.copyOf(documents),
                List.copyOf(staticEdges), List.copyOf(staticNotes));
    }

    private static void addComponentReferences(DiscoveredModuleFacts module, List<DiscoveredModuleFacts> modules,
            List<CrossRefDocuments.StaticEdge> staticEdges, List<String> staticNotes) {
        for (var reference : module.componentRefs()) {
            var target = normalizeTarget(reference);
            if (!target.isEmpty()) {
                var targetModule = CrossRefDocuments.moduleOf(modules, target);
                if (targetModule.isEmpty()) {
                    staticNotes.add(DiagnosticText.sanitize("component_refs: dropped reference " + target
                            + " (no module owns the target)"));
                } else if (!targetModule.get().equals(module.moduleId())) {
                    staticEdges.add(new CrossRefDocuments.StaticEdge(module.moduleId(), targetModule.get(),
                            "component_refs: " + target, target));
                }
            }
        }
    }

    private static String normalizeTarget(String reference) {
        var target = reference.strip();
        while (target.startsWith("./")) {
            target = target.substring(2);
        }
        return target;
    }
}
