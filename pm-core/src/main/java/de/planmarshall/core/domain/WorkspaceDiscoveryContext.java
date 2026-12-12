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

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * What an Axis-C resolver reads of a workspace (Domain Extensions § Sealed Java Interfaces for Axes A–D; § Edge
 * Derivation Merge, rule 5).
 * <p>
 * The context is the repository root and the discovered facts of its modules. It carries the facts of
 * {@link DiscoveredModuleFacts} and never the discovery snapshot of {@code core.discovery}: that package imports this
 * one, and the reverse import would make a cycle. A resolver reads the root when it has to reach the files the facts
 * only name, and the facts for the module identity and the declared dependencies.
 *
 * @param repositoryRoot the absolute root of the workspace the resolvers read
 * @param modules        the discovered facts of the workspace's modules, in discovery order
 * @since 0.1
 */
public record WorkspaceDiscoveryContext(Path repositoryRoot, List<DiscoveredModuleFacts> modules) {

    /**
     * @throws NullPointerException if the root or the modules are {@code null}
     */
    public WorkspaceDiscoveryContext {
        Objects.requireNonNull(repositoryRoot, "repositoryRoot");
        modules = List.copyOf(Objects.requireNonNull(modules, "modules"));
    }
}
