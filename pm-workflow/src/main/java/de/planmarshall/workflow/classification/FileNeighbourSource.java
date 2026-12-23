/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.workflow.classification;

import java.util.Objects;
import java.util.Set;

/**
 * The port the light gate reads the one-hop neighbours of a file through (Phase Workflows § Light Gate, item 2): the
 * file-level neighbours resource {@code pm://architecture/files/{+path}/neighbours} over the module graph, the same for
 * every language. The port names paths only, so the gate compiles against no type of the architecture queries; the
 * caller wires the resource. No import scan of a source language contributes a neighbour.
 *
 * @since 0.1
 */
@FunctionalInterface
public interface FileNeighbourSource {

    /**
     * @param path a repository-relative path the accepted outline names
     * @return the resolved one-hop neighbours of the path, or why they cannot be resolved
     */
    Neighbours neighbours(String path);

    /** The answer for one file. */
    sealed interface Neighbours permits Resolved, Indeterminate {
    }

    /**
     * The resolved one-hop neighbours of a file: its paired test or production file, its owning module's descriptor
     * and the descriptors of the modules adjacent to the owning module.
     *
     * @param paths the neighbour paths; may hold the file itself or other affected files, which the gate removes
     * @since 0.1
     */
    record Resolved(Set<String> paths) implements Neighbours {

        /**
         * @throws NullPointerException if the set or a path is {@code null}
         */
        public Resolved {
            paths = Set.copyOf(Objects.requireNonNull(paths, "paths"));
        }
    }

    /**
     * The neighbours of a file cannot be resolved: the architecture inventory is absent, the file is not attributed
     * to a module, or the resource answers {@code indeterminate} or an error.
     *
     * @param reason why the neighbours cannot be resolved
     * @since 0.1
     */
    record Indeterminate(String reason) implements Neighbours {

        /**
         * @throws NullPointerException     if the reason is {@code null}
         * @throws IllegalArgumentException if the reason is blank
         */
        public Indeterminate {
            if (Objects.requireNonNull(reason, "reason").isBlank()) {
                throw new IllegalArgumentException("An indeterminate neighbour answer names its reason");
            }
        }
    }
}
