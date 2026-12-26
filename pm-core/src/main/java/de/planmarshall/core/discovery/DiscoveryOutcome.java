/*
 * Copyright © 2026-present Oliver Wolff
 *
 * SPDX-License-Identifier: LicenseRef-Proprietary
 *
 * All rights reserved. This file is part of plan-marshall-mcp, which is proprietary software.
 * No right to use, copy, modify or distribute this file is granted; see the LICENSE.md file at
 * the root of this repository.
 */
package de.planmarshall.core.discovery;

import java.util.List;
import java.util.Objects;

import de.planmarshall.core.store.ConfinementOutcome;

/**
 * The outcome of a discovery crawl (R09: a refused project path is a value).
 * <p>
 * The crawl either discovers the modules of the confined project root, or it refuses the root through the
 * confinement check of {@code core.store} and names the path it refused. A refusal is the {@link ConfinementOutcome}
 * value, never a checked exception.
 *
 * @since 0.1
 */
public sealed interface DiscoveryOutcome permits DiscoveryOutcome.Discovered, DiscoveryOutcome.Refused {

    /**
     * The project root is confined and crawled.
     *
     * @param snapshot the structural snapshot, never {@code null}
     * @param files    the paths of the project's files that a technology of the vocabulary claims by a glob, whatever
     *                 module they lie in, relative to the crawled project root as the module paths of the snapshot are,
     *                 also where that root is nested in a repository: the input of the project's detected kit
     *                 ({@link de.planmarshall.core.kit.DetectedKit#of}). The crawl leaves out what it does not read
     *                 for a descriptor either, follows no link and keeps a bounded number per technology, the files
     *                 nearest to the root first
     */
    record Discovered(ModuleDiscoverySnapshot snapshot, List<String> files) implements DiscoveryOutcome {

        /**
         * @throws NullPointerException if a component is {@code null}
         */
        public Discovered {
            Objects.requireNonNull(snapshot, "snapshot");
            files = List.copyOf(Objects.requireNonNull(files, "files"));
        }
    }

    /**
     * The project root lies outside the workspace and is refused.
     *
     * @param path    the path as the caller passed it, never {@code null}
     * @param refusal the confinement refusal, never {@code null}
     */
    record Refused(String path, ConfinementOutcome.Rejected refusal) implements DiscoveryOutcome {

        /**
         * @param path    the refused path
         * @param refusal the confinement refusal
         */
        public Refused {
            Objects.requireNonNull(path, "path");
            Objects.requireNonNull(refusal, "refusal");
        }

        /**
         * @return the closed outcome code, {@link ConfinementOutcome#PATH_TRAVERSAL_REJECTED}
         */
        public String code() {
            return refusal.code();
        }
    }
}
